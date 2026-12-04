package com.tdtu.bankingapp.presentation.transaction

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.google.firebase.auth.FirebaseAuth
import com.tdtu.bankingapp.data.model.*
import com.tdtu.bankingapp.domain.repository.AccountRepository
import com.tdtu.bankingapp.domain.repository.AuthRepository
import com.tdtu.bankingapp.presentation.theme.*
import com.tdtu.bankingapp.util.MockInterbankHelper
import com.tdtu.bankingapp.util.PendingAction
import com.tdtu.bankingapp.util.PendingTransactionHolder
import com.tdtu.bankingapp.util.Result
import com.tdtu.bankingapp.util.TransactionAnalyticsHelper
import com.tdtu.bankingapp.util.toVnd
import com.tdtu.bankingapp.util.toVndWords
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import javax.inject.Inject

data class TransferUiState(
    val sourceAccount: Account? = null,
    val senderName: String = "",
    val todayTransferred: Double = 0.0,
    val recipientName: String? = null,
    val recipientFound: Boolean? = null,
    val isInterbankDemo: Boolean = false,
    val isLookingUp: Boolean = false,
    val isLoading: Boolean = false,
    val error: String? = null,
    val readyForOtp: Pair<Double, String>? = null
)

@HiltViewModel
class TransferViewModel @Inject constructor(
    private val auth: FirebaseAuth,
    private val authRepository: AuthRepository,
    private val accountRepository: AccountRepository,
    private val pendingHolder: PendingTransactionHolder
) : ViewModel() {
    private val _uiState = MutableStateFlow(TransferUiState())
    val uiState: StateFlow<TransferUiState> = _uiState.asStateFlow()

    private val _beneficiaries = MutableStateFlow<List<Beneficiary>>(emptyList())
    val beneficiaries: StateFlow<List<Beneficiary>> = _beneficiaries.asStateFlow()

    private var lookupJob: Job? = null

    init {
        val uid = auth.currentUser?.uid
        if (uid != null) {
            viewModelScope.launch {
                accountRepository.getBeneficiariesFlow(uid).collect { list ->
                    _beneficiaries.value = list
                }
            }
        }
    }

    fun deleteBeneficiary(id: String) {
        viewModelScope.launch { accountRepository.deleteBeneficiary(id) }
    }

    fun loadSourceAccount(accountId: String) {
        viewModelScope.launch {
            val uid = auth.currentUser?.uid
            if (uid != null) {
                val uRes = authRepository.getUserById(uid)
                if (uRes is Result.Success) {
                    _uiState.value = _uiState.value.copy(senderName = uRes.data.fullName)
                }
            }
            when (val r = accountRepository.getAccountById(accountId)) {
                is Result.Success -> {
                    val todayTotal = accountRepository.getTodayOutgoingTransferTotal(accountId)
                    _uiState.value = _uiState.value.copy(
                        sourceAccount = r.data,
                        todayTransferred = todayTotal
                    )
                }
                is Result.Error -> _uiState.value = _uiState.value.copy(error = r.message)
                else -> {}
            }
        }
    }

    fun lookupRecipient(accountNumber: String, bankName: String) {
        lookupJob?.cancel()
        val clean = accountNumber.trim().replace(" ", "")
        if (bankName == MockInterbankHelper.INTERNAL_BANK_NAME) {
            if (clean.length < 10) {
                _uiState.value = _uiState.value.copy(
                    recipientName = null,
                    recipientFound = null,
                    isInterbankDemo = false,
                    isLookingUp = false
                )
                return
            }
            lookupJob = viewModelScope.launch {
                delay(350)
                _uiState.value = _uiState.value.copy(isLookingUp = true, isInterbankDemo = false, error = null)
                when (val res = accountRepository.lookupRecipientByAccountNumber(clean)) {
                    is Result.Success -> {
                        val found = res.data
                        _uiState.value = _uiState.value.copy(
                            isLookingUp = false,
                            recipientFound = found != null,
                            recipientName = found?.second,
                            isInterbankDemo = false
                        )
                    }
                    else -> {
                        _uiState.value = _uiState.value.copy(
                            isLookingUp = false,
                            recipientFound = false,
                            recipientName = null,
                            isInterbankDemo = false
                        )
                    }
                }
            }
        } else {
            if (clean.length < 8) {
                _uiState.value = _uiState.value.copy(
                    recipientName = null,
                    recipientFound = null,
                    isInterbankDemo = true,
                    isLookingUp = false
                )
                return
            }
            lookupJob = viewModelScope.launch {
                delay(280)
                _uiState.value = _uiState.value.copy(isLookingUp = true, isInterbankDemo = true, error = null)
                val found = MockInterbankHelper.lookupAccount(clean, bankName)
                _uiState.value = _uiState.value.copy(
                    isLookingUp = false,
                    recipientFound = found != null,
                    recipientName = found?.fullName,
                    isInterbankDemo = true
                )
            }
        }
    }

    /**
     * Validates permissions, daily limits, balance & destination account first, then queues PendingAction.Transfer
     * so that the transaction is ONLY persisted in Firestore after 2FA succeeds.
     */
    fun prepareTransfer(
        fromAccountId: String,
        toAccountNumber: String,
        amount: Double,
        description: String,
        bankName: String
    ) {
        val cleanTarget = toAccountNumber.trim().replace(" ", "")
        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(isLoading = true, error = null)

            val source = _uiState.value.sourceAccount
            val permErr = TransactionAnalyticsHelper.validateAccountTypePermission(source, "TRANSFER")
            if (permErr != null) {
                _uiState.value = _uiState.value.copy(isLoading = false, error = permErr)
                return@launch
            }
            val amtErr = TransactionAnalyticsHelper.validateTransactionAmount(amount)
            if (amtErr != null) {
                _uiState.value = _uiState.value.copy(isLoading = false, error = amtErr)
                return@launch
            }

            val fee = MockInterbankHelper.calculateFee(bankName)
            if (source!!.accountNumber == cleanTarget && bankName == MockInterbankHelper.INTERNAL_BANK_NAME) {
                _uiState.value = _uiState.value.copy(isLoading = false, error = "Không thể chuyển khoản cho chính tài khoản nguồn")
                return@launch
            }

            val freshToday = accountRepository.getTodayOutgoingTransferTotal(fromAccountId)
            val limitErr = TransactionAnalyticsHelper.validateDailyTransferLimit(freshToday, amount)
            if (limitErr != null) {
                _uiState.value = _uiState.value.copy(isLoading = false, todayTransferred = freshToday, error = limitErr)
                return@launch
            }

            if (source.balance < amount + fee) {
                _uiState.value = _uiState.value.copy(isLoading = false, error = "Số dư không đủ (cần ${(amount + fee).toVnd()})")
                return@launch
            }

            var targetAccountId = ""
            var receiverName = ""
            if (bankName == MockInterbankHelper.INTERNAL_BANK_NAME) {
                val lookup = when (val r = accountRepository.lookupRecipientByAccountNumber(cleanTarget)) {
                    is Result.Success -> r.data
                    else -> null
                }
                if (lookup == null) {
                    _uiState.value = _uiState.value.copy(
                        isLoading = false,
                        error = "Số tài khoản $cleanTarget không tồn tại hoặc đã bị khóa tại TDTU Bank"
                    )
                    return@launch
                }
                if (lookup.first.toAccountType() == AccountType.MORTGAGE) {
                    _uiState.value = _uiState.value.copy(
                        isLoading = false,
                        error = "Không thể chuyển khoản trực tiếp vào Tài khoản Vay thế chấp"
                    )
                    return@launch
                }
                targetAccountId = lookup.first.accountId
                receiverName = lookup.second
            } else {
                val interbankLookup = MockInterbankHelper.lookupAccount(cleanTarget, bankName)
                if (interbankLookup == null) {
                    _uiState.value = _uiState.value.copy(
                        isLoading = false,
                        error = "Số tài khoản $cleanTarget tại $bankName không hợp lệ (cần 8–16 chữ số)"
                    )
                    return@launch
                }
                receiverName = interbankLookup.fullName
            }

            val sender = _uiState.value.senderName.ifBlank { source.accountNumber }
            val tx = Transaction().apply {
                this.fromAccountId = fromAccountId
                fromAccountNumber = source.accountNumber
                senderName = sender
                toAccountId = targetAccountId
                this.toAccountNumber = cleanTarget
                this.receiverName = receiverName
                toBankName = bankName
                this.amount = amount
                this.fee = fee
                type = TransactionType.TRANSFER.name
                this.description = description.trim()
            }
            pendingHolder.set(PendingAction.Transfer(tx))
            _uiState.value = _uiState.value.copy(
                isLoading = false,
                todayTransferred = freshToday,
                readyForOtp = Pair(amount + fee, "$cleanTarget ($bankName)")
            )
        }
    }

    fun consumeOtpNavigation() {
        _uiState.value = _uiState.value.copy(readyForOtp = null)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TransferScreen(
    sourceAccountId: String,
    onNavigateToOtp: (Double, String) -> Unit,
    onBack: () -> Unit,
    viewModel: TransferViewModel = hiltViewModel()
) {
    val uiState by viewModel.uiState.collectAsState()
    val beneficiaries by viewModel.beneficiaries.collectAsState()
    var toAccountNumber by remember { mutableStateOf("") }
    var amount by remember { mutableStateOf("") }
    var description by remember { mutableStateOf("") }
    var selectedBank by remember { mutableStateOf("TDTU Bank") }
    var bankMenuExpanded by remember { mutableStateOf(false) }
    var showQrScanner by remember { mutableStateOf(false) }

    val banks = remember { MockInterbankHelper.getAllBankSelectorNames() }

    LaunchedEffect(sourceAccountId) { viewModel.loadSourceAccount(sourceAccountId) }

    LaunchedEffect(uiState.readyForOtp) {
        uiState.readyForOtp?.let { (amt, target) ->
            viewModel.consumeOtpNavigation()
            onNavigateToOtp(amt, target)
        }
    }

    if (showQrScanner) {
        QrScannerDialog(
            onQrScanned = { scannedAcc, scannedBank, _ ->
                showQrScanner = false
                selectedBank = scannedBank
                toAccountNumber = scannedAcc
                viewModel.lookupRecipient(scannedAcc, scannedBank)
            },
            onDismiss = { showQrScanner = false }
        )
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Chuyển khoản", color = Color.White) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, null, tint = Color.White)
                    }
                },
                actions = {
                    IconButton(onClick = { showQrScanner = true }) {
                        Icon(Icons.Default.QrCodeScanner, "Quét QR", tint = BankGold)
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = BankBlue)
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier.fillMaxSize().padding(padding)
                .verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            uiState.sourceAccount?.let { acc ->
                Card(colors = CardDefaults.cardColors(containerColor = BankBlue.copy(0.08f))) {
                    Row(Modifier.padding(16.dp).fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.AccountBalance, null, tint = BankBlue)
                        Spacer(Modifier.width(12.dp))
                        Column {
                            Text("Tài khoản nguồn", fontSize = 12.sp,
                                color = MaterialTheme.colorScheme.onSurface.copy(0.6f))
                            Text(acc.accountNumber, fontWeight = FontWeight.Medium)
                            Text(acc.balance.toVnd(), color = BankBlue, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }

            if (beneficiaries.isNotEmpty()) {
                Text("Người nhận gần đây (Chuyển nhanh)", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = BankBlueDark)
                LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    items(beneficiaries, key = { it.id }) { person ->
                        val initials = person.recipientName
                            .split(" ")
                            .filter { it.isNotBlank() }
                            .takeLast(2)
                            .joinToString("") { it.take(1).uppercase() }
                            .ifEmpty { "KH" }
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = Color.White,
                            border = BorderStroke(
                                1.dp,
                                if (toAccountNumber == person.accountNumber) BankBlue else BankCardBorder
                            ),
                            shadowElevation = 2.dp,
                            modifier = Modifier.clickable {
                                selectedBank = person.bankName
                                toAccountNumber = person.accountNumber
                                viewModel.lookupRecipient(person.accountNumber, person.bankName)
                            }
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(34.dp)
                                        .clip(CircleShape)
                                        .background(BankBlue.copy(alpha = 0.12f)),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(initials, fontWeight = FontWeight.Bold, fontSize = 12.sp, color = BankBlue)
                                }
                                Spacer(Modifier.width(8.dp))
                                Column {
                                    Text(person.recipientName, fontWeight = FontWeight.SemiBold, fontSize = 12.sp, maxLines = 1)
                                    Text(
                                        "${person.accountNumber.takeLast(4)} • ${person.bankName}",
                                        fontSize = 10.sp,
                                        color = BankTextMuted
                                    )
                                }
                                Spacer(Modifier.width(6.dp))
                                IconButton(
                                    onClick = { viewModel.deleteBeneficiary(person.id) },
                                    modifier = Modifier.size(18.dp)
                                ) {
                                    Icon(Icons.Default.Close, "Xóa", modifier = Modifier.size(13.dp), tint = BankTextMuted)
                                }
                            }
                        }
                    }
                }
            }

            ExposedDropdownMenuBox(expanded = bankMenuExpanded,
                onExpandedChange = { bankMenuExpanded = it }) {
                OutlinedTextField(
                    value = selectedBank, onValueChange = {},
                    readOnly = true, label = { Text("Ngân hàng nhận") },
                    leadingIcon = { Icon(Icons.Default.AccountBalance, null) },
                    trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(bankMenuExpanded) },
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth().menuAnchor(MenuAnchorType.PrimaryNotEditable)
                )
                ExposedDropdownMenu(expanded = bankMenuExpanded,
                    onDismissRequest = { bankMenuExpanded = false }) {
                    banks.forEach { bank ->
                        DropdownMenuItem(
                            text = { Text(bank) },
                            onClick = {
                                selectedBank = bank
                                bankMenuExpanded = false
                                viewModel.lookupRecipient(toAccountNumber, bank)
                            }
                        )
                    }
                }
            }

            val sampleAcc = MockInterbankHelper.getSampleAccountForBank(selectedBank)
            if (selectedBank != MockInterbankHelper.INTERNAL_BANK_NAME && sampleAcc != null) {
                Surface(
                    color = BankBlue.copy(alpha = 0.06f),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            "Chuyển nhanh NAPAS 24/7 (Mô phỏng)",
                            fontSize = 11.sp,
                            color = BankBlueDark,
                            fontWeight = FontWeight.Medium
                        )
                        AssistChip(
                            onClick = {
                                toAccountNumber = sampleAcc
                                viewModel.lookupRecipient(sampleAcc, selectedBank)
                            },
                            label = { Text("Dùng STK mẫu: $sampleAcc", fontSize = 11.sp) }
                        )
                    }
                }
            }

            OutlinedTextField(
                value = toAccountNumber,
                onValueChange = {
                    toAccountNumber = it
                    viewModel.lookupRecipient(it, selectedBank)
                },
                label = { Text("Số tài khoản nhận") },
                leadingIcon = { Icon(Icons.Default.CreditCard, null) },
                trailingIcon = {
                    IconButton(onClick = { showQrScanner = true }) {
                        Icon(Icons.Default.QrCodeScanner, "Quét QR", tint = BankBlue)
                    }
                },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                shape = RoundedCornerShape(14.dp),
                singleLine = true, modifier = Modifier.fillMaxWidth()
            )

            // Live Recipient Lookup Indicator (Internal Firestore + Mock NAPAS 24/7 Interbank)
            if (uiState.isLookingUp) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                    Spacer(Modifier.width(8.dp))
                    Text(
                        if (uiState.isInterbankDemo) "Đang tra cứu liên ngân hàng $selectedBank..."
                        else "Đang kiểm tra tài khoản người nhận...",
                        fontSize = 12.sp,
                        color = BankTextMuted
                    )
                }
            } else if (uiState.recipientFound == true && uiState.recipientName != null) {
                Surface(
                    color = BankGreen.copy(alpha = 0.12f),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.CheckCircle, null, tint = BankGreen, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Column {
                            Text(
                                if (uiState.isInterbankDemo) "Tài khoản $selectedBank (Mô phỏng NAPAS 24/7)"
                                else "Người nhận hợp lệ tại TDTU Bank",
                                fontSize = 11.sp,
                                color = BankGreen
                            )
                            Text(uiState.recipientName!!.uppercase(), fontWeight = FontWeight.Bold, color = BankBlueDark)
                        }
                    }
                }
            } else if (uiState.recipientFound == false) {
                Surface(
                    color = BankRed.copy(alpha = 0.1f),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(Modifier.padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.ErrorOutline, null, tint = BankRed, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(
                            if (selectedBank == MockInterbankHelper.INTERNAL_BANK_NAME)
                                "Số tài khoản không tồn tại hoặc đã bị khóa tại TDTU Bank"
                            else
                                "Số tài khoản không hợp lệ tại $selectedBank (cần 8–16 chữ số, khác dãy 0/9 lặp)",
                            fontSize = 12.sp,
                            color = BankRed
                        )
                    }
                }
            }

            OutlinedTextField(
                value = amount, onValueChange = { amount = it.filter { c -> c.isDigit() } },
                label = { Text("Số tiền") },
                leadingIcon = { Icon(Icons.Default.AttachMoney, null) },
                suffix = { Text("₫") },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                shape = RoundedCornerShape(14.dp),
                singleLine = true, modifier = Modifier.fillMaxWidth()
            )

            val parsedAmount = amount.toDoubleOrNull() ?: 0.0
            if (parsedAmount > 0.0) {
                Text(
                    "Bằng chữ: ${parsedAmount.toVndWords()}",
                    fontSize = 12.sp,
                    color = BankBlue,
                    fontWeight = FontWeight.Medium
                )
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("100000" to "100K", "500000" to "500K", "1000000" to "1TR", "5000000" to "5TR").forEach { (valStr, label) ->
                    AssistChip(
                        onClick = { amount = valStr },
                        label = { Text(label, fontSize = 12.sp, fontWeight = FontWeight.Medium) }
                    )
                }
            }

            if ((amount.toDoubleOrNull() ?: 0.0) >= 5_000_000.0) {
                Surface(
                    color = BankGoldSoft,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(Modifier.padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.Face, null, tint = BankBlue, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(
                            "Giao dịch >= 5 triệu ₫ yêu cầu xác thực Khuôn mặt / Sinh trắc học + 2FA",
                            fontSize = 12.sp, color = BankBlueDark, fontWeight = FontWeight.Medium
                        )
                    }
                }
            }

            OutlinedTextField(
                value = description, onValueChange = { description = it },
                label = { Text("Nội dung chuyển khoản") },
                leadingIcon = { Icon(Icons.Default.Description, null) },
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth(), maxLines = 3
            )

            val fee = MockInterbankHelper.calculateFee(selectedBank)
            val remainingDaily = (TransactionAnalyticsHelper.DAILY_TRANSFER_LIMIT_VND - uiState.todayTransferred).coerceAtLeast(0.0)
            Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) {
                Text("Hạn mức còn lại hôm nay:", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurface.copy(0.6f))
                Text("${remainingDaily.toVnd()} / 200.000.000 ₫", fontSize = 12.sp, fontWeight = FontWeight.Medium, color = BankBlueDark)
            }
            Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) {
                Text("Phí giao dịch:", color = MaterialTheme.colorScheme.onSurface.copy(0.6f))
                if (fee == 0.0) {
                    Text("Miễn phí", color = BankGreen, fontWeight = FontWeight.Bold)
                } else {
                    Text("${fee.toVnd()} (NAPAS 24/7)", color = BankRed, fontWeight = FontWeight.Medium)
                }
            }

            uiState.error?.let {
                Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer)) {
                    Text(it, Modifier.padding(12.dp), color = MaterialTheme.colorScheme.onErrorContainer)
                }
            }

            Button(
                onClick = {
                    val amt = amount.toDoubleOrNull() ?: 0.0
                    viewModel.prepareTransfer(sourceAccountId, toAccountNumber, amt, description, selectedBank)
                },
                enabled = !uiState.isLoading && toAccountNumber.isNotBlank()
                        && (amount.toDoubleOrNull() ?: 0.0) > 0,
                modifier = Modifier.fillMaxWidth().height(54.dp),
                shape = RoundedCornerShape(14.dp)
            ) {
                if (uiState.isLoading) CircularProgressIndicator(modifier = Modifier.size(20.dp), color = Color.White)
                else {
                    Icon(Icons.AutoMirrored.Filled.Send, null)
                    Spacer(Modifier.width(8.dp))
                    Text("Tiếp tục xác thực 2FA", fontWeight = FontWeight.Bold, fontSize = 16.sp)
                }
            }
        }
    }
}
