package com.tdtu.bankingapp.presentation.officer

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import android.content.Context
import com.google.firebase.Timestamp
import com.google.firebase.auth.FirebaseAuth
import com.tdtu.bankingapp.data.model.*
import com.tdtu.bankingapp.domain.repository.AccountRepository
import com.tdtu.bankingapp.domain.repository.AuthRepository
import com.tdtu.bankingapp.presentation.home.NotificationBellAction
import com.tdtu.bankingapp.presentation.home.RequestNotificationPermissionOnce
import com.tdtu.bankingapp.presentation.theme.*
import com.tdtu.bankingapp.util.BankingFormatters
import com.tdtu.bankingapp.util.BankingNotificationHelper
import com.tdtu.bankingapp.util.DeepFaceEmbeddingHelper
import com.tdtu.bankingapp.util.Result
import com.tdtu.bankingapp.util.TransactionAnalyticsHelper
import com.tdtu.bankingapp.util.toVnd
import com.tdtu.bankingapp.util.toVndWords
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import java.util.Calendar
import javax.inject.Inject

private enum class CustomerKycFilter(val label: String) {
    ALL("Tất cả"),
    VERIFIED("Đã eKYC"),
    NEEDS_EKYC("Cần eKYC")
}

private enum class OfficerAccountFilter(val label: String) {
    ALL("Tất cả"),
    CHECKING("Thanh toán"),
    SAVING("Tiết kiệm"),
    MORTGAGE("Vay"),
    CLOSED("Đã đóng")
}

private data class PendingOfficerVerification(
    val customer: User,
    val title: String,
    val detail: String,
    val isOtpOnlyForOnboarding: Boolean = false,
    val onVerifiedExecute: () -> Unit
)

data class OfficerUiState(
    val isLoading: Boolean = false,
    val isUploadingEkyc: Boolean = false,
    val customers: List<User> = emptyList(),
    val allAccounts: List<Account> = emptyList(),
    val transactions: List<Transaction> = emptyList(),
    val successMessage: String? = null,
    val error: String? = null
)

@HiltViewModel
class OfficerViewModel @Inject constructor(
    @ApplicationContext private val appContext: Context,
    private val authRepository: AuthRepository,
    private val accountRepository: AccountRepository
) : ViewModel() {
    private val _uiState = MutableStateFlow(OfficerUiState())
    val uiState: StateFlow<OfficerUiState> = _uiState.asStateFlow()

    init {
        loadOfficerData()
    }

    fun loadOfficerData() {
        BankingNotificationHelper.bindUserSession(appContext, FirebaseAuth.getInstance().currentUser?.uid)
        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(isLoading = true, error = null)
            coroutineScope {
                val custDeferred = async { authRepository.getAllCustomers() }
                val accDeferred = async { accountRepository.getAllAccounts() }
                val txDeferred = async { accountRepository.getAllTransactions() }

                val custRes = custDeferred.await()
                val accRes = accDeferred.await()
                val txRes = txDeferred.await()

                val err = (custRes as? Result.Error)?.message
                    ?: (accRes as? Result.Error)?.message
                    ?: (txRes as? Result.Error)?.message

                _uiState.value = _uiState.value.copy(
                    isLoading = false,
                    customers = (custRes as? Result.Success)?.data ?: _uiState.value.customers,
                    allAccounts = (accRes as? Result.Success)?.data?.sortedByDescending { it.resolveOpenedAtMillis() }
                        ?: _uiState.value.allAccounts,
                    transactions = (txRes as? Result.Success)?.data ?: _uiState.value.transactions,
                    error = err
                )
            }
        }
    }

    fun createAccountForCustomer(req: CreateAccountRequest) {
        val owner = _uiState.value.customers.firstOrNull { it.uid == req.customerId }
        if (owner == null) {
            _uiState.value = _uiState.value.copy(error = "Không tìm thấy thông tin khách hàng")
            return
        }
        val openErr = TransactionAnalyticsHelper.validateAccountOpeningRequest(
            owner,
            req.accountType,
            req.initialBalance,
            req.loanAmount,
            if (req.accountType == AccountType.CHECKING) null else req.interestRate,
            req.disbursementTargetCheckingId
        )
        if (openErr != null) {
            _uiState.value = _uiState.value.copy(error = openErr)
            return
        }
        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(isLoading = true, error = null)
            val startCal = Calendar.getInstance()
            val startTs = if (req.accountType == AccountType.SAVING) Timestamp(startCal.time) else null
            val maturityTs = if (req.accountType == AccountType.SAVING) {
                startCal.add(Calendar.MONTH, req.termMonths)
                Timestamp(startCal.time)
            } else null

            val monthlyPayment = if (req.accountType == AccountType.MORTGAGE && req.loanAmount > 0.0) {
                TransactionAnalyticsHelper.calculateMortgageMonthlyPayment(
                    req.loanAmount, req.interestRate, req.termMonths
                )
            } else 0.0

            val account = Account().apply {
                userId = req.customerId
                type = req.accountType.name
                balance = 0.0
                interestRate = req.interestRate
                savingTermMonths = if (req.accountType == AccountType.SAVING) req.termMonths else 0
                savingStartDate = startTs
                savingMaturityDate = maturityTs
                loanAmount = if (req.accountType == AccountType.MORTGAGE) req.loanAmount else 0.0
                loanInterestRate = if (req.accountType == AccountType.MORTGAGE) req.interestRate else 0.0
                this.monthlyPayment = monthlyPayment
                remainingMonths = if (req.accountType == AccountType.MORTGAGE) req.termMonths else 0
                createdAt = Timestamp.now()
            }

            when (val accResult = accountRepository.createAccount(account)) {
                is Result.Success -> {
                    val created = accResult.data
                    var fundingError: String? = null
                    if (req.initialBalance > 0.0) {
                        val targetAccountId = if (req.accountType == AccountType.MORTGAGE) {
                            req.disbursementTargetCheckingId
                        } else {
                            created.accountId
                        }
                        if (targetAccountId.isNotBlank()) {
                            val desc = if (req.accountType == AccountType.MORTGAGE) {
                                "Giải ngân hợp đồng vay ${created.accountNumber} về TK Thanh toán"
                            } else {
                                "Nạp tiền mở tài khoản tại quầy"
                            }
                            val depRes = accountRepository.deposit(
                                accountId = targetAccountId,
                                amount = req.initialBalance,
                                otp = "OFFICER_CUSTOMER_2FA",
                                description = desc
                            )
                            if (depRes is Result.Error) {
                                fundingError = depRes.message
                            }
                        }
                    }
                    if (fundingError != null) {
                        _uiState.value = _uiState.value.copy(
                            isLoading = false,
                            error = "Đã mở STK ${created.accountNumber}, nhưng bước giải ngân/nạp đầu thất bại: $fundingError"
                        )
                    } else {
                        _uiState.value = _uiState.value.copy(
                            isLoading = false,
                            successMessage = if (req.accountType == AccountType.MORTGAGE && req.initialBalance > 0.0) {
                                "Mở hợp đồng vay ${created.accountNumber} & giải ngân ${req.initialBalance.toVnd()} thành công!"
                            } else {
                                "Mở tài khoản thành công (Đã xác thực OTP & eKYC)! Số TK: ${created.accountNumber}"
                            }
                        )
                        BankingNotificationHelper.notifyOperationSuccess(
                            appContext,
                            "NV mở tài khoản thành công",
                            "STK ${created.accountNumber} (${req.accountType.name}) • Số dư/Giải ngân: ${req.initialBalance.toVnd()}"
                        )
                    }
                    loadOfficerData()
                }
                is Result.Error -> _uiState.value = _uiState.value.copy(
                    isLoading = false, error = accResult.message
                )
                else -> {}
            }
        }
    }

    fun updateCustomerInfo(user: User) {
        val dupErr = TransactionAnalyticsHelper.validateDuplicateCustomerIdentity(_uiState.value.customers, user)
        if (dupErr != null) {
            _uiState.value = _uiState.value.copy(error = dupErr)
            return
        }
        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(isLoading = true, error = null)
            when (val res = authRepository.updateUser(user)) {
                is Result.Success -> {
                    _uiState.value = _uiState.value.copy(
                        isLoading = false,
                        successMessage = "Đã cập nhật hồ sơ khách hàng ${user.fullName} (Xác thực KH hoàn tất)"
                    )
                    BankingNotificationHelper.notifyOperationSuccess(
                        appContext,
                        "Cập nhật hồ sơ KH thành công",
                        "Đã lưu thông tin mới cho khách hàng ${user.fullName}."
                    )
                    loadOfficerData()
                }
                is Result.Error -> _uiState.value = _uiState.value.copy(
                    isLoading = false, error = res.message
                )
                else -> {}
            }
        }
    }

    fun uploadCustomerEkycBiometric(
        customer: User,
        imageBytes: ByteArray,
        faceVector: List<Double>,
        onSuccess: () -> Unit = {}
    ) {
        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(isUploadingEkyc = true, error = null)
            when (val res = authRepository.uploadFaceImage(customer.uid, imageBytes, faceVector)) {
                is Result.Success -> {
                    _uiState.value = _uiState.value.copy(
                        isUploadingEkyc = false,
                        successMessage = "Đã hoàn tất eKYC sinh trắc học cho ${customer.fullName}"
                    )
                    BankingNotificationHelper.notifyOperationSuccess(
                        appContext,
                        "Hoàn tất eKYC cho khách hàng",
                        "Đã lưu ảnh & dữ liệu khuôn mặt cho ${customer.fullName}."
                    )
                    onSuccess()
                    loadOfficerData()
                }
                is Result.Error -> _uiState.value = _uiState.value.copy(
                    isUploadingEkyc = false, error = res.message
                )
                else -> {}
            }
        }
    }

    fun updateAccountInterestRate(account: Account, newRate: Double) {
        val owner = _uiState.value.customers.firstOrNull { it.uid == account.userId }
        if (owner != null && !owner.isActive) {
            _uiState.value = _uiState.value.copy(error = "Khách hàng ${owner.fullName} đang bị khóa, không thể điều chỉnh lãi suất.")
            return
        }
        if (!account.isActive || account.toAccountType() == AccountType.CHECKING) {
            _uiState.value = _uiState.value.copy(error = "Không thể điều chỉnh lãi suất cho tài khoản này.")
            return
        }
        if (account.toAccountType() == AccountType.MORTGAGE && account.loanAmount <= 0.0 && account.remainingMonths <= 0) {
            _uiState.value = _uiState.value.copy(error = "Khoản vay đã tất toán, không thể sửa lãi suất.")
            return
        }
        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(isLoading = true, error = null)
            val updated = Account(account).apply {
                interestRate = newRate
                if (account.toAccountType() == AccountType.MORTGAGE) {
                    val months = account.remainingMonths.coerceAtLeast(1)
                    loanInterestRate = newRate
                    monthlyPayment = TransactionAnalyticsHelper.calculateMortgageMonthlyPayment(
                        account.loanAmount, newRate, months
                    )
                }
            }

            when (val res = accountRepository.updateAccount(updated)) {
                is Result.Success -> {
                    _uiState.value = _uiState.value.copy(
                        isLoading = false,
                        successMessage = "Đã cập nhật lãi suất TK ${account.accountNumber} thành $newRate%/năm"
                    )
                    BankingNotificationHelper.notifyOperationSuccess(
                        appContext,
                        "Điều chỉnh lãi suất thành công",
                        "TK ${account.accountNumber} cập nhật lãi suất mới $newRate%/năm."
                    )
                    loadOfficerData()
                }
                is Result.Error -> _uiState.value = _uiState.value.copy(
                    isLoading = false, error = res.message
                )
                else -> {}
            }
        }
    }

    fun performCounterTransaction(account: Account, isDeposit: Boolean, amount: Double) {
        val owner = _uiState.value.customers.firstOrNull { it.uid == account.userId }
        if (owner != null && !owner.isActive) {
            _uiState.value = _uiState.value.copy(error = "Khách hàng ${owner.fullName} đang bị khóa, không thể nạp/rút tại quầy.")
            return
        }
        if (!account.isActive || account.toAccountType() == AccountType.MORTGAGE) {
            _uiState.value = _uiState.value.copy(error = "Tài khoản này không hỗ trợ nạp/rút tại quầy.")
            return
        }
        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(isLoading = true, error = null)
            val res = if (isDeposit) {
                accountRepository.deposit(
                    accountId = account.accountId,
                    amount = amount,
                    otp = "OFFICER_CUSTOMER_2FA",
                    description = "Nạp tiền tại quầy (Xác thực KH)"
                )
            } else {
                accountRepository.withdraw(
                    accountId = account.accountId,
                    amount = amount,
                    otp = "OFFICER_CUSTOMER_2FA",
                    description = "Rút tiền tại quầy (Xác thực KH)"
                )
            }
            when (res) {
                is Result.Success -> {
                    val title = if (isDeposit) "Nạp tiền tại quầy thành công" else "Rút tiền tại quầy thành công"
                    _uiState.value = _uiState.value.copy(
                        isLoading = false,
                        successMessage = "${if (isDeposit) "Nạp" else "Rút"} ${amount.toVnd()} thành công cho TK ${account.accountNumber}"
                    )
                    BankingNotificationHelper.notifyOperationSuccess(
                        appContext,
                        title,
                        "${if (isDeposit) "+" else "-"}${amount.toVnd()} (${amount.toVndWords()}) trên TK ${account.accountNumber}."
                    )
                    loadOfficerData()
                }
                is Result.Error -> _uiState.value = _uiState.value.copy(
                    isLoading = false, error = res.message
                )
                else -> {}
            }
        }
    }

    fun closeAccount(account: Account) {
        val closureErr = TransactionAnalyticsHelper.validateAccountClosure(account)
        if (closureErr != null) {
            _uiState.value = _uiState.value.copy(error = closureErr)
            return
        }
        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(isLoading = true, error = null)
            when (val closeRes = accountRepository.closeAccount(account.accountId, "OFFICER_CUSTOMER_2FA")) {
                is Result.Success -> {
                    _uiState.value = _uiState.value.copy(
                        isLoading = false,
                        successMessage = "Đã tất toán và đóng tài khoản ${account.accountNumber} (giữ lịch sử giao dịch)"
                    )
                    BankingNotificationHelper.notifyOperationSuccess(
                        appContext,
                        "Đóng tài khoản tại quầy thành công",
                        "Đã tất toán ${account.balance.toVnd()} và chuyển TK ${account.accountNumber} sang trạng thái đã đóng."
                    )
                    loadOfficerData()
                }
                is Result.Error -> _uiState.value = _uiState.value.copy(
                    isLoading = false, error = closeRes.message
                )
                else -> {}
            }
        }
    }

    fun toggleCustomerActiveStatus(customer: User, active: Boolean) {
        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(isLoading = true, error = null)
            when (val res = authRepository.setCustomerActiveStatus(customer.uid, active)) {
                is Result.Success -> {
                    val actionLabel = if (active) "Đã mở khóa" else "Đã khóa"
                    _uiState.value = _uiState.value.copy(
                        isLoading = false,
                        successMessage = "$actionLabel tài khoản khách hàng ${customer.fullName}"
                    )
                    BankingNotificationHelper.notifyOperationSuccess(
                        appContext,
                        "$actionLabel khách hàng",
                        "Tài khoản đăng nhập của ${customer.fullName} hiện đang ${if (active) "hoạt động" else "bị khóa"}."
                    )
                    loadOfficerData()
                }
                is Result.Error -> _uiState.value = _uiState.value.copy(
                    isLoading = false, error = res.message
                )
                else -> {}
            }
        }
    }

    fun creditSavingInterest(account: Account) {
        val owner = _uiState.value.customers.firstOrNull { it.uid == account.userId }
        if (owner != null && !owner.isActive) {
            _uiState.value = _uiState.value.copy(error = "Khách hàng ${owner.fullName} đang bị khóa, vui lòng mở khóa trước khi trả lãi.")
            return
        }
        val periodErr = TransactionAnalyticsHelper.validateSavingInterestCredit(account, System.currentTimeMillis())
        if (periodErr != null) {
            _uiState.value = _uiState.value.copy(error = periodErr)
            return
        }
        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(isLoading = true, error = null)
            when (val res = accountRepository.creditSavingInterest(account.accountId, "OFFICER_CUSTOMER_2FA")) {
                is Result.Success -> {
                    _uiState.value = _uiState.value.copy(
                        isLoading = false,
                        successMessage = "Đã cộng ${res.data.toVnd()} tiền lãi tiết kiệm vào TK ${account.accountNumber}"
                    )
                    BankingNotificationHelper.notifyOperationSuccess(
                        appContext,
                        "Chi trả lãi tiết kiệm thành công",
                        "+${res.data.toVnd()} đã được cộng vào TK ${account.accountNumber}."
                    )
                    loadOfficerData()
                }
                is Result.Error -> _uiState.value = _uiState.value.copy(
                    isLoading = false, error = res.message
                )
                else -> {}
            }
        }
    }

    fun logout() {
        viewModelScope.launch { authRepository.logout() }
    }

    fun setError(msg: String) { _uiState.value = _uiState.value.copy(successMessage = null, error = msg) }

    fun clearMessages() { _uiState.value = _uiState.value.copy(successMessage = null, error = null) }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun OfficerDashboardScreen(
    onLogout: () -> Unit,
    viewModel: OfficerViewModel = hiltViewModel()
) {
    val uiState by viewModel.uiState.collectAsState()
    var selectedTab by remember { mutableIntStateOf(0) }
    var customerSearch by remember { mutableStateOf("") }
    var kycFilter by remember { mutableStateOf(CustomerKycFilter.ALL) }
    var accountSearch by remember { mutableStateOf("") }
    var accountFilter by remember { mutableStateOf(OfficerAccountFilter.ALL) }

    var viewingCustomer by remember { mutableStateOf<User?>(null) }
    var customerForNewAccount by remember { mutableStateOf<User?>(null) }
    var editingCustomer by remember { mutableStateOf<User?>(null) }
    var customerForEkyc by remember { mutableStateOf<User?>(null) }
    var editingRateAccount by remember { mutableStateOf<Account?>(null) }
    var counterTxTarget by remember { mutableStateOf<Pair<Account, Boolean>?>(null) }
    var closingAccount by remember { mutableStateOf<Account?>(null) }
    var creditInterestAccount by remember { mutableStateOf<Account?>(null) }
    var lockTargetCustomer by remember { mutableStateOf<User?>(null) }
    var pendingVerify by remember { mutableStateOf<PendingOfficerVerification?>(null) }

    val stats = remember(uiState.customers, uiState.allAccounts, uiState.transactions) {
        TransactionAnalyticsHelper.computeOfficerBankStats(
            uiState.customers,
            uiState.allAccounts,
            uiState.transactions
        )
    }

    val customerMap = remember(uiState.customers) {
        uiState.customers.associateBy { it.uid }
    }

    LaunchedEffect(uiState.successMessage) {
        if (uiState.successMessage != null) {
            kotlinx.coroutines.delay(3500)
            viewModel.clearMessages()
        }
    }

    RequestNotificationPermissionOnce()

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text("Nhân viên ngân hàng", color = Color.White, fontWeight = FontWeight.Bold)
                        Text("Thống kê, eKYC, Tài khoản & Xác thực KH", color = Color.White.copy(0.75f), fontSize = 11.sp)
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = BankBlueDark),
                actions = {
                    NotificationBellAction(tint = Color.White)
                    IconButton(onClick = { viewModel.loadOfficerData() }) {
                        Icon(Icons.Default.Refresh, null, tint = Color.White)
                    }
                    IconButton(onClick = { viewModel.logout(); onLogout() }) {
                        Icon(Icons.AutoMirrored.Filled.Logout, null, tint = Color.White)
                    }
                }
            )
        }
    ) { padding ->
        Column(modifier = Modifier.fillMaxSize().padding(padding)) {
            uiState.successMessage?.let {
                Card(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp),
                    colors = CardDefaults.cardColors(containerColor = BankGreen.copy(0.12f))
                ) {
                    Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.CheckCircle, null, tint = BankGreen)
                        Spacer(Modifier.width(8.dp))
                        Text(it, color = BankGreen, fontSize = 13.sp, fontWeight = FontWeight.Medium)
                    }
                }
            }
            uiState.error?.let {
                Card(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer)
                ) {
                    Text(it, Modifier.padding(12.dp), color = MaterialTheme.colorScheme.onErrorContainer, fontSize = 13.sp)
                }
            }

            TabRow(selectedTabIndex = selectedTab) {
                Tab(selected = selectedTab == 0, onClick = { selectedTab = 0 }, text = { Text("Thống kê", fontSize = 13.sp) })
                Tab(selected = selectedTab == 1, onClick = { selectedTab = 1 }, text = { Text("Khách hàng", fontSize = 13.sp) })
                Tab(selected = selectedTab == 2, onClick = { selectedTab = 2 }, text = { Text("Tài khoản", fontSize = 13.sp) })
            }

            if (uiState.isLoading) {
                LinearProgressIndicator(Modifier.fillMaxWidth())
            }

            when (selectedTab) {
                0 -> OfficerStatisticsTab(
                    stats = stats,
                    onJumpToUnverifiedCustomers = {
                        kycFilter = CustomerKycFilter.NEEDS_EKYC
                        selectedTab = 1
                    },
                    onJumpToAccounts = { selectedTab = 2 }
                )

                1 -> {
                    val filteredCustomers = remember(uiState.customers, customerSearch, kycFilter) {
                        val q = customerSearch.trim().lowercase()
                        uiState.customers.filter { cust ->
                            val matchesSearch = q.isEmpty() ||
                                cust.fullName.lowercase().contains(q) ||
                                cust.email.lowercase().contains(q) ||
                                cust.phoneNumber.lowercase().contains(q) ||
                                cust.nationalId.lowercase().contains(q)
                            val hasFullBio = cust.isEkycVerified &&
                                cust.faceVector.size >= DeepFaceEmbeddingHelper.MIN_DEEP_HYBRID_SIZE
                            val matchesKyc = when (kycFilter) {
                                CustomerKycFilter.ALL -> true
                                CustomerKycFilter.VERIFIED -> hasFullBio
                                CustomerKycFilter.NEEDS_EKYC -> !hasFullBio
                            }
                            matchesSearch && matchesKyc
                        }
                    }

                    Column(Modifier.fillMaxSize()) {
                        OutlinedTextField(
                            value = customerSearch,
                            onValueChange = { customerSearch = it },
                            placeholder = { Text("Tìm tên, SĐT, email, CCCD...", fontSize = 13.sp) },
                            leadingIcon = { Icon(Icons.Default.Search, null, Modifier.size(19.dp)) },
                            singleLine = true,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp)
                        )
                        Row(
                            Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(bottom = 6.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            CustomerKycFilter.entries.forEach { opt ->
                                FilterChip(
                                    selected = kycFilter == opt,
                                    onClick = { kycFilter = opt },
                                    label = { Text(opt.label, fontSize = 12.sp) }
                                )
                            }
                        }

                        LazyColumn(Modifier.fillMaxSize()) {
                            if (filteredCustomers.isEmpty() && !uiState.isLoading) {
                                item {
                                    Box(Modifier.fillMaxWidth().padding(32.dp), Alignment.Center) {
                                        Text("Không có khách hàng phù hợp", color = BankTextMuted)
                                    }
                                }
                            }
                            items(filteredCustomers, key = { it.uid }) { cust ->
                                val custAccCount = uiState.allAccounts.count { it.userId == cust.uid && it.isActive }
                                val vecSize = cust.faceVector.size
                                val hasFullBio = cust.isEkycVerified && vecSize >= DeepFaceEmbeddingHelper.MIN_DEEP_HYBRID_SIZE
                                val hasLegacyBio = cust.isEkycVerified && vecSize in 1 until DeepFaceEmbeddingHelper.MIN_DEEP_HYBRID_SIZE
                                ListItem(
                                    modifier = Modifier.clickable { viewingCustomer = cust },
                                    headlineContent = {
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            Text(cust.fullName, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f, false))
                                            Spacer(Modifier.width(6.dp))
                                            Surface(
                                                color = when {
                                                    !cust.isActive -> Color(0xFFFEE2E2)
                                                    hasFullBio -> BankGreen.copy(0.12f)
                                                    hasLegacyBio -> Color(0xFFFEF3C7)
                                                    else -> Color(0xFFFEE2E2)
                                                },
                                                shape = RoundedCornerShape(8.dp)
                                            ) {
                                                Text(
                                                    when {
                                                        !cust.isActive -> "Đã khóa"
                                                        hasFullBio -> "Deep AI"
                                                        hasLegacyBio -> "eKYC cũ"
                                                        else -> "Cần eKYC"
                                                    },
                                                    fontSize = 10.sp,
                                                    fontWeight = FontWeight.SemiBold,
                                                    color = when {
                                                        !cust.isActive -> BankRed
                                                        hasFullBio -> BankGreen
                                                        hasLegacyBio -> Color(0xFFB45309)
                                                        else -> BankRed
                                                    },
                                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                                )
                                            }
                                        }
                                    },
                                    supportingContent = {
                                        Text(
                                            "${cust.email} • ${cust.phoneNumber}\n${if (cust.nationalId.isNotBlank()) "CCCD: ${cust.nationalId} • " else ""}$custAccCount tài khoản",
                                            fontSize = 11.sp
                                        )
                                    },
                                    leadingContent = {
                                        Icon(
                                            if (hasFullBio) Icons.Default.VerifiedUser else Icons.Default.Person,
                                            null,
                                            tint = if (hasFullBio) BankGreen else BankBlue
                                        )
                                    },
                                    trailingContent = {
                                        Row {
                                            IconButton(onClick = { editingCustomer = cust }) {
                                                Icon(Icons.Default.Edit, "Sửa hồ sơ", tint = BankBlue)
                                            }
                                            IconButton(
                                                onClick = {
                                                    if (!cust.isActive) {
                                                        viewModel.setError("Khách hàng ${cust.fullName} đang bị khóa. Vui lòng mở khóa trước khi hỗ trợ eKYC.")
                                                        return@IconButton
                                                    }
                                                    pendingVerify = PendingOfficerVerification(
                                                        customer = cust,
                                                        title = "Hỗ trợ đăng ký / cập nhật eKYC",
                                                        detail = "Xác nhận OTP trước khi lưu dữ liệu khuôn mặt cho ${cust.fullName}",
                                                        isOtpOnlyForOnboarding = true,
                                                        onVerifiedExecute = { customerForEkyc = cust }
                                                    )
                                                }
                                            ) {
                                                Icon(
                                                    Icons.Default.Face,
                                                    "Hỗ trợ eKYC",
                                                    tint = if (cust.isActive) Color(0xFFF59E0B) else BankTextMuted
                                                )
                                            }
                                            IconButton(
                                                onClick = {
                                                    when {
                                                        !cust.isActive -> viewModel.setError("Khách hàng ${cust.fullName} đang bị khóa. Hãy mở khóa trước khi mở tài khoản mới.")
                                                        cust.nationalId.isBlank() -> viewModel.setError("Khách hàng ${cust.fullName} chưa có CCCD/CMND. Hãy cập nhật CCCD trước khi mở TK.")
                                                        else -> customerForNewAccount = cust
                                                    }
                                                }
                                            ) {
                                                Icon(
                                                    Icons.Default.AddCard,
                                                    "Mở TK",
                                                    tint = if (cust.isActive && cust.nationalId.isNotBlank()) BankGreen else BankTextMuted
                                                )
                                            }
                                        }
                                    }
                                )
                                HorizontalDivider()
                            }
                        }
                    }
                }

                else -> {
                    val filteredAccounts = remember(uiState.allAccounts, accountSearch, accountFilter, customerMap) {
                        val q = accountSearch.trim().lowercase()
                        uiState.allAccounts.filter { acc ->
                            val owner = (customerMap[acc.userId]?.fullName ?: "").lowercase()
                            val matchesSearch = q.isEmpty() ||
                                acc.accountNumber.lowercase().contains(q) ||
                                owner.contains(q)
                            val matchesType = when (accountFilter) {
                                OfficerAccountFilter.ALL -> true
                                OfficerAccountFilter.CHECKING -> acc.isActive && acc.toAccountType() == AccountType.CHECKING
                                OfficerAccountFilter.SAVING -> acc.isActive && acc.toAccountType() == AccountType.SAVING
                                OfficerAccountFilter.MORTGAGE -> acc.isActive && acc.toAccountType() == AccountType.MORTGAGE
                                OfficerAccountFilter.CLOSED -> !acc.isActive
                            }
                            matchesSearch && matchesType
                        }
                    }

                    Column(Modifier.fillMaxSize()) {
                        OutlinedTextField(
                            value = accountSearch,
                            onValueChange = { accountSearch = it },
                            placeholder = { Text("Tìm số TK hoặc tên chủ TK...", fontSize = 13.sp) },
                            leadingIcon = { Icon(Icons.Default.Search, null, Modifier.size(19.dp)) },
                            singleLine = true,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp)
                        )
                        Row(
                            Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(bottom = 6.dp)
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            OfficerAccountFilter.entries.forEach { opt ->
                                FilterChip(
                                    selected = accountFilter == opt,
                                    onClick = { accountFilter = opt },
                                    label = { Text(opt.label, fontSize = 11.sp) }
                                )
                            }
                        }

                        LazyColumn(Modifier.fillMaxSize()) {
                            if (filteredAccounts.isEmpty() && !uiState.isLoading) {
                                item {
                                    Box(Modifier.fillMaxWidth().padding(32.dp), Alignment.Center) {
                                        Text("Không có tài khoản phù hợp", color = BankTextMuted)
                                    }
                                }
                            }
                            items(filteredAccounts, key = { it.accountId }) { acc ->
                                val owner = customerMap[acc.userId]
                                val ownerName = owner?.fullName ?: "Khách hàng"
                                val ownerLocked = owner != null && !owner.isActive
                                val accType = acc.toAccountType()
                                val typeColor = when {
                                    !acc.isActive -> BankTextMuted
                                    accType == AccountType.CHECKING -> BankBlue
                                    accType == AccountType.SAVING -> BankGreen
                                    else -> Color(0xFF7C3AED)
                                }
                                val typeLabel = when {
                                    !acc.isActive -> "ĐÃ ĐÓNG"
                                    accType == AccountType.CHECKING -> "Thanh toán"
                                    accType == AccountType.SAVING -> "Tiết kiệm (${acc.interestRate}%)"
                                    else -> "Vay (${acc.loanInterestRate}%)"
                                }

                                Card(
                                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp),
                                    shape = RoundedCornerShape(16.dp),
                                    colors = CardDefaults.cardColors(containerColor = Color.White),
                                    border = BorderStroke(1.dp, BankCardBorder),
                                    elevation = CardDefaults.cardElevation(1.dp)
                                ) {
                                    Column(Modifier.padding(14.dp)) {
                                        Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                                            Column(Modifier.weight(1f)) {
                                                Text("STK: ${acc.accountNumber}", fontWeight = FontWeight.Bold, fontSize = 14.sp)
                                                Text(
                                                    "Chủ TK: $ownerName" + if (ownerLocked) " (ĐÃ KHÓA)" else "",
                                                    fontSize = 12.sp,
                                                    color = if (ownerLocked) BankRed else BankTextMuted
                                                )
                                            }
                                            Surface(color = typeColor.copy(0.1f), shape = RoundedCornerShape(8.dp)) {
                                                Text(
                                                    typeLabel,
                                                    fontSize = 11.sp,
                                                    fontWeight = FontWeight.SemiBold,
                                                    color = typeColor,
                                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                                )
                                            }
                                        }

                                        Spacer(Modifier.height(8.dp))
                                        Text(
                                            when (accType) {
                                                AccountType.MORTGAGE ->
                                                    "Số dư TK: ${acc.balance.toVnd()} • Khoản vay: ${acc.loanAmount.toVnd()}\nTrả góp: ${acc.monthlyPayment.toVnd()}/tháng (${acc.remainingMonths}T)"
                                                AccountType.SAVING ->
                                                    "Số dư: ${acc.balance.toVnd()} • Lãi/tháng: ${acc.monthlyProfit().toVnd()}"
                                                AccountType.CHECKING ->
                                                    "Số dư khả dụng: ${acc.balance.toVnd()}"
                                            },
                                            fontSize = 12.sp,
                                            color = BankBlueDark
                                        )

                                        Spacer(Modifier.height(4.dp))
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            Icon(
                                                Icons.Default.CalendarToday,
                                                null,
                                                tint = BankTextMuted,
                                                modifier = Modifier.size(13.dp)
                                            )
                                            Spacer(Modifier.width(5.dp))
                                            Text(
                                                BankingFormatters.formatAccountActivityLine(
                                                    acc.resolveOpenedAtMillis(),
                                                    System.currentTimeMillis()
                                                ),
                                                fontSize = 11.sp,
                                                color = BankTextMuted,
                                                fontWeight = FontWeight.Medium
                                            )
                                        }

                                        Spacer(Modifier.height(8.dp))
                                        if (!acc.isActive) {
                                            Text(
                                                "Tài khoản đã tất toán & đóng — chỉ lưu để tra soát lịch sử.",
                                                fontSize = 11.sp, color = BankTextMuted
                                            )
                                        } else if (ownerLocked) {
                                            Text(
                                                "Chủ tài khoản đang bị khóa — mở khóa ở Tab Khách hàng trước khi giao dịch.",
                                                fontSize = 11.sp, color = BankRed
                                            )
                                        } else {
                                            FlowRow(
                                                Modifier.fillMaxWidth(),
                                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                                verticalArrangement = Arrangement.spacedBy(6.dp)
                                            ) {
                                                if (accType != AccountType.MORTGAGE) {
                                                    OutlinedButton(
                                                        onClick = { counterTxTarget = acc to true },
                                                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                                                        modifier = Modifier.height(34.dp)
                                                    ) {
                                                        Text(if (accType == AccountType.SAVING) "+ Nạp thêm" else "+ Nạp", fontSize = 11.sp, color = BankGreen)
                                                    }
                                                    OutlinedButton(
                                                        onClick = { counterTxTarget = acc to false },
                                                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                                                        modifier = Modifier.height(34.dp)
                                                    ) {
                                                        Text("- Rút", fontSize = 11.sp, color = BankRed)
                                                    }
                                                }
                                                if (accType == AccountType.SAVING) {
                                                    OutlinedButton(
                                                        onClick = { creditInterestAccount = acc },
                                                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                                                        modifier = Modifier.height(34.dp)
                                                    ) {
                                                        Text("+ Trả lãi", fontSize = 11.sp, color = BankBlue)
                                                    }
                                                }
                                                val canEditRate = (accType == AccountType.SAVING) ||
                                                    (accType == AccountType.MORTGAGE && (acc.loanAmount > 0.0 || acc.remainingMonths > 0))
                                                if (canEditRate) {
                                                    OutlinedButton(
                                                        onClick = { editingRateAccount = acc },
                                                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                                                        modifier = Modifier.height(34.dp)
                                                    ) {
                                                        Text("Sửa lãi suất", fontSize = 11.sp)
                                                    }
                                                }
                                                val canCloseAccount = TransactionAnalyticsHelper.validateAccountClosure(acc) == null
                                                IconButton(
                                                    onClick = { closingAccount = acc },
                                                    modifier = Modifier.size(34.dp)
                                                ) {
                                                    Icon(
                                                        Icons.Default.HighlightOff,
                                                        "Đóng TK",
                                                        tint = if (canCloseAccount) BankRed else BankTextMuted,
                                                        modifier = Modifier.size(18.dp)
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    viewingCustomer?.let { cust ->
        val custAccounts = uiState.allAccounts.filter { it.userId == cust.uid }
        CustomerAccountsSheetDialog(
            customer = cust,
            customerAccounts = custAccounts,
            onDismiss = { viewingCustomer = null },
            onOpenNewAccount = {
                viewingCustomer = null
                when {
                    !cust.isActive -> viewModel.setError("Khách hàng ${cust.fullName} đang bị khóa. Hãy mở khóa trước khi mở tài khoản mới.")
                    cust.nationalId.isBlank() -> viewModel.setError("Khách hàng ${cust.fullName} chưa có CCCD/CMND. Hãy cập nhật CCCD trước khi mở TK.")
                    else -> customerForNewAccount = cust
                }
            },
            onSupportEkyc = {
                viewingCustomer = null
                pendingVerify = PendingOfficerVerification(
                    customer = cust,
                    title = "Hỗ trợ đăng ký eKYC",
                    detail = "Xác nhận OTP trước khi chụp khuôn mặt cho ${cust.fullName}",
                    isOtpOnlyForOnboarding = true,
                    onVerifiedExecute = { customerForEkyc = cust }
                )
            },
            onToggleLock = {
                viewingCustomer = null
                lockTargetCustomer = cust
            }
        )
    }

    customerForNewAccount?.let { cust ->
        val custCheckingAccounts = uiState.allAccounts.filter {
            it.userId == cust.uid && it.isActive && it.toAccountType() == AccountType.CHECKING
        }
        CreateAccountForCustomerDialog(
            customer = cust,
            customerCheckingAccounts = custCheckingAccounts,
            onDismiss = { customerForNewAccount = null },
            onCreate = { req ->
                customerForNewAccount = null
                val typeLabel = when (req.accountType) {
                    AccountType.CHECKING -> "Thanh toán"
                    AccountType.SAVING -> "Tiết kiệm (${req.interestRate}%)"
                    AccountType.MORTGAGE -> "Vay (${req.interestRate}%)"
                }
                pendingVerify = PendingOfficerVerification(
                    customer = cust,
                    title = "Mở tài khoản $typeLabel",
                    detail = if (req.accountType == AccountType.MORTGAGE) {
                        "Vay gốc: ${req.loanAmount.toVnd()} • Giải ngân: ${req.initialBalance.toVnd()}"
                    } else {
                        "Số dư mở TK: ${req.initialBalance.toVnd()}"
                    },
                    onVerifiedExecute = { viewModel.createAccountForCustomer(req) }
                )
            }
        )
    }

    editingCustomer?.let { origCust ->
        EditCustomerDialog(
            customer = origCust,
            allCustomers = uiState.customers,
            onDismiss = { editingCustomer = null },
            onRequestEkycSupport = {
                editingCustomer = null
                pendingVerify = PendingOfficerVerification(
                    customer = origCust,
                    title = "Hỗ trợ cập nhật eKYC",
                    detail = "Xác nhận OTP trước khi chụp khuôn mặt cho ${origCust.fullName}",
                    isOtpOnlyForOnboarding = true,
                    onVerifiedExecute = { customerForEkyc = origCust }
                )
            },
            onSave = { updated ->
                editingCustomer = null
                pendingVerify = PendingOfficerVerification(
                    customer = origCust,
                    title = "Cập nhật hồ sơ khách hàng",
                    detail = "Sửa thông tin: ${updated.fullName} • ${updated.phoneNumber}",
                    onVerifiedExecute = { viewModel.updateCustomerInfo(updated) }
                )
            }
        )
    }

    customerForEkyc?.let { cust ->
        OfficerEkycSupportDialog(
            customer = cust,
            isUploading = uiState.isUploadingEkyc,
            onDismiss = { if (!uiState.isUploadingEkyc) customerForEkyc = null },
            onUploadBiometric = { bytes, vec ->
                viewModel.uploadCustomerEkycBiometric(cust, bytes, vec) {
                    customerForEkyc = null
                }
            }
        )
    }

    editingRateAccount?.let { acc ->
        val owner = customerMap[acc.userId]
        EditRateDialog(
            account = acc,
            ownerName = owner?.fullName ?: "Khách hàng",
            onDismiss = { editingRateAccount = null },
            onSave = { newRate ->
                editingRateAccount = null
                if (owner != null) {
                    pendingVerify = PendingOfficerVerification(
                        customer = owner,
                        title = "Điều chỉnh lãi suất TK ${acc.accountNumber}",
                        detail = "Lãi suất mới: $newRate%/năm",
                        onVerifiedExecute = { viewModel.updateAccountInterestRate(acc, newRate) }
                    )
                } else {
                    viewModel.updateAccountInterestRate(acc, newRate)
                }
            }
        )
    }

    counterTxTarget?.let { (acc, isDeposit) ->
        val owner = customerMap[acc.userId]
        CounterTransactionDialog(
            account = acc,
            ownerName = owner?.fullName ?: "Khách hàng",
            isDeposit = isDeposit,
            onDismiss = { counterTxTarget = null },
            onConfirm = { amount ->
                counterTxTarget = null
                val title = if (isDeposit) "Nạp tiền tại quầy" else "Rút tiền tại quầy"
                if (owner != null) {
                    pendingVerify = PendingOfficerVerification(
                        customer = owner,
                        title = "$title • STK ${acc.accountNumber}",
                        detail = "Số tiền: ${amount.toVnd()} (${amount.toVndWords()})",
                        onVerifiedExecute = { viewModel.performCounterTransaction(acc, isDeposit, amount) }
                    )
                } else {
                    viewModel.performCounterTransaction(acc, isDeposit, amount)
                }
            }
        )
    }

    closingAccount?.let { acc ->
        val owner = customerMap[acc.userId]
        CloseAccountConfirmDialog(
            account = acc,
            ownerName = owner?.fullName ?: "Khách hàng",
            onDismiss = { closingAccount = null },
            onConfirmClose = {
                closingAccount = null
                if (TransactionAnalyticsHelper.validateAccountClosure(acc) == null) {
                    if (owner != null) {
                        pendingVerify = PendingOfficerVerification(
                            customer = owner,
                            title = "Tất toán & Đóng TK ${acc.accountNumber}",
                            detail = "Số dư tất toán: ${acc.balance.toVnd()}",
                            onVerifiedExecute = { viewModel.closeAccount(acc) }
                        )
                    } else {
                        viewModel.closeAccount(acc)
                    }
                }
            }
        )
    }

    creditInterestAccount?.let { acc ->
        val owner = customerMap[acc.userId]
        CreditSavingInterestDialog(
            account = acc,
            ownerName = owner?.fullName ?: "Khách hàng",
            onDismiss = { creditInterestAccount = null },
            onConfirm = {
                creditInterestAccount = null
                viewModel.creditSavingInterest(acc)
            }
        )
    }

    lockTargetCustomer?.let { cust ->
        val willActivate = !cust.isActive
        AlertDialog(
            onDismissRequest = { lockTargetCustomer = null },
            title = { Text(if (willActivate) "Mở khóa khách hàng" else "Khóa tài khoản khách hàng") },
            text = {
                Text(
                    if (willActivate) {
                        "Xác nhận mở khóa đăng nhập cho khách hàng ${cust.fullName} (${cust.email})?"
                    } else {
                        "Khách hàng ${cust.fullName} sẽ không thể đăng nhập hoặc giao dịch cho tới khi được Nhân viên mở khóa. Tiếp tục?"
                    },
                    fontSize = 13.sp
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        lockTargetCustomer = null
                        viewModel.toggleCustomerActiveStatus(cust, willActivate)
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (willActivate) BankGreen else BankRed
                    )
                ) {
                    Text(if (willActivate) "Mở khóa" else "Khóa ngay")
                }
            },
            dismissButton = {
                TextButton(onClick = { lockTargetCustomer = null }) { Text("Hủy") }
            }
        )
    }

    pendingVerify?.let { gate ->
        OfficerCustomerVerifyDialog(
            customer = gate.customer,
            actionTitle = gate.title,
            actionDetail = gate.detail,
            isOtpOnlyForOnboarding = gate.isOtpOnlyForOnboarding,
            onDismiss = { pendingVerify = null },
            onRequestEnrollEkyc = {
                pendingVerify = null
                customerForEkyc = gate.customer
            },
            onAllVerified = {
                val exec = gate.onVerifiedExecute
                pendingVerify = null
                exec()
            }
        )
    }
}
