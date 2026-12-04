package com.tdtu.bankingapp.presentation.account

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.*
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import com.tdtu.bankingapp.data.model.*
import com.tdtu.bankingapp.presentation.theme.*
import com.tdtu.bankingapp.util.TransactionAnalyticsHelper
import com.tdtu.bankingapp.util.maskAccountNumber
import com.tdtu.bankingapp.util.toVnd
import com.tdtu.bankingapp.util.toVndWords
import java.text.SimpleDateFormat
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AccountDetailScreen(
    accountId: String,
    onNavigateToTransfer: () -> Unit,
    onNavigateToHistory: () -> Unit,
    onNavigateToOtp: (Double, String) -> Unit,
    onBack: () -> Unit,
    viewModel: AccountViewModel = hiltViewModel()
) {
    val uiState by viewModel.uiState.collectAsState()
    var showDepositDialog by remember { mutableStateOf(false) }
    var showWithdrawDialog by remember { mutableStateOf(false) }
    var showMortgagePayDialog by remember { mutableStateOf<Boolean?>(null) } // false = 1 ky, true = tat toan
    var isBiWeeklyMortgage by remember { mutableStateOf(false) }

    LaunchedEffect(accountId) { viewModel.loadAccount(accountId) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Chi tiết tài khoản") },
                navigationIcon = {
                    IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, null) }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = BankBlue,
                    titleContentColor = Color.White, navigationIconContentColor = Color.White)
            )
        }
    ) { padding ->
        if (uiState.isLoading && uiState.account == null) {
            Box(Modifier.fillMaxSize().padding(padding), Alignment.Center) {
                CircularProgressIndicator()
            }
            return@Scaffold
        }

        val account = uiState.account ?: return@Scaffold

        LazyColumn(modifier = Modifier.fillMaxSize().padding(padding)) {
            item {
                val gradientColors = when (account.toAccountType()) {
                    AccountType.CHECKING -> listOf(BankBlueDark, BankBlue, BankBlueLight)
                    AccountType.SAVING -> listOf(Color(0xFF064E3B), Color(0xFF059669))
                    AccountType.MORTGAGE -> listOf(Color(0xFF4C1D95), Color(0xFF7C3AED))
                }
                Box(
                    modifier = Modifier.fillMaxWidth()
                        .background(Brush.verticalGradient(gradientColors))
                        .padding(24.dp)
                ) {
                    Column {
                        val typeName = when (account.toAccountType()) {
                            AccountType.CHECKING -> "Tài khoản thanh toán"
                            AccountType.SAVING -> "Tài khoản tiết kiệm"
                            AccountType.MORTGAGE -> "Tài khoản vay thế chấp"
                        }
                        Text(typeName, color = Color.White.copy(0.75f), fontSize = 13.sp)
                        Text(account.accountNumber,
                            color = Color.White, fontSize = 16.sp, letterSpacing = 1.5.sp, fontWeight = FontWeight.Medium)
                        Spacer(Modifier.height(8.dp))
                        Text(account.balance.toVnd(), fontSize = 32.sp,
                            fontWeight = FontWeight.ExtraBold, color = Color.White)

                        when (account.toAccountType()) {
                            AccountType.SAVING -> {
                                Spacer(Modifier.height(14.dp))
                                Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) {
                                    InfoChip("Lãi suất", "${account.interestRate}%/năm")
                                    InfoChip("Lãi/tháng", account.monthlyProfit().toVnd())
                                    InfoChip("Kỳ hạn", if (account.savingTermMonths > 0) "${account.savingTermMonths} tháng" else "12 tháng")
                                }
                            }
                            AccountType.MORTGAGE -> {
                                Spacer(Modifier.height(14.dp))
                                val dueAmount = if (isBiWeeklyMortgage) account.monthlyPayment / 2.0 else account.monthlyPayment
                                Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) {
                                    InfoChip(
                                        if (isBiWeeklyMortgage) "Trả mỗi 2 tuần" else "Trả hàng tháng",
                                        dueAmount.toVnd()
                                    )
                                    InfoChip("Lãi suất vay", "${account.loanInterestRate}%")
                                    InfoChip("Còn lại", "${account.remainingMonths} tháng")
                                }
                                Spacer(Modifier.height(10.dp))
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    FilterChip(
                                        selected = !isBiWeeklyMortgage,
                                        onClick = { isBiWeeklyMortgage = false },
                                        colors = FilterChipDefaults.filterChipColors(
                                            labelColor = Color.White,
                                            selectedContainerColor = BankGold,
                                            selectedLabelColor = BankBlueDark
                                        ),
                                        label = { Text("Hàng tháng", fontSize = 11.sp) }
                                    )
                                    FilterChip(
                                        selected = isBiWeeklyMortgage,
                                        onClick = { isBiWeeklyMortgage = true },
                                        colors = FilterChipDefaults.filterChipColors(
                                            labelColor = Color.White,
                                            selectedContainerColor = BankGold,
                                            selectedLabelColor = BankBlueDark
                                        ),
                                        label = { Text("Mỗi 2 tuần", fontSize = 11.sp) }
                                    )
                                }
                            }
                            else -> {}
                        }
                    }
                }
            }

            item {
                when (account.toAccountType()) {
                    AccountType.CHECKING -> {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(16.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            ActionButton("Nạp tiền", Icons.Default.Add, BankGreen,
                                Modifier.weight(1f)) { showDepositDialog = true }
                            ActionButton("Rút tiền", Icons.Default.Remove, BankRed,
                                Modifier.weight(1f)) { showWithdrawDialog = true }
                            ActionButton("Chuyển khoản", Icons.Default.SwapHoriz, BankBlue,
                                Modifier.weight(1f)) { onNavigateToTransfer() }
                        }
                    }
                    AccountType.SAVING -> {
                        Column(
                            modifier = Modifier.fillMaxWidth().padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                ActionButton("Nạp thêm", Icons.Default.Add, BankGreen,
                                    Modifier.weight(1f)) { showDepositDialog = true }
                                ActionButton("Rút tiền", Icons.Default.Remove, BankRed,
                                    Modifier.weight(1f)) { showWithdrawDialog = true }
                            }
                            SavingInterestCard(account = account)
                        }
                    }
                    AccountType.MORTGAGE -> {
                        val hasBalance = account.loanAmount > 0.0
                        Column(
                            modifier = Modifier.fillMaxWidth().padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                ActionButton(
                                    label = "Thanh toán 1 kỳ",
                                    icon = Icons.Default.Payments,
                                    color = if (hasBalance && account.remainingMonths > 0) BankGreen else Color.Gray,
                                    modifier = Modifier.weight(1f)
                                ) {
                                    if (hasBalance && account.remainingMonths > 0) {
                                        showMortgagePayDialog = false
                                    }
                                }
                                ActionButton(
                                    label = "Tất toán hết",
                                    icon = Icons.Default.CheckCircle,
                                    color = if (hasBalance) BankBlue else Color.Gray,
                                    modifier = Modifier.weight(1f)
                                ) {
                                    if (hasBalance) {
                                        showMortgagePayDialog = true
                                    }
                                }
                            }
                            MortgageBreakdownCard(account = account, isBiWeekly = isBiWeeklyMortgage)
                        }
                    }
                }
            }

            uiState.error?.let {
                item {
                    Card(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer)
                    ) {
                        Text(it, Modifier.padding(12.dp), color = MaterialTheme.colorScheme.onErrorContainer)
                    }
                }
            }

            item {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                    Arrangement.SpaceBetween, Alignment.CenterVertically
                ) {
                    Text("Lịch sử giao dịch", fontWeight = FontWeight.SemiBold)
                    TextButton(onClick = onNavigateToHistory) {
                        Icon(Icons.Default.PieChart, null, Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Thống kê & Biểu đồ")
                    }
                }
            }

            if (uiState.transactions.isEmpty()) {
                item {
                    Box(Modifier.fillMaxWidth().padding(32.dp), Alignment.Center) {
                        Text("Chưa có giao dịch nào",
                            color = MaterialTheme.colorScheme.onSurface.copy(0.5f))
                    }
                }
            } else {
                items(uiState.transactions.take(5)) { tx ->
                    TransactionItem(tx, accountId)
                }
            }
        }
    }

    if (showDepositDialog) {
        DepositGatewayDialog(
            onConfirm = { amount, gateway ->
                showDepositDialog = false
                if (viewModel.queueDeposit(accountId, amount, gateway)) {
                    onNavigateToOtp(amount, "Nạp tiền ($gateway)")
                }
            },
            onDismiss = { showDepositDialog = false }
        )
    }

    if (showWithdrawDialog) {
        AmountDialog("Rút tiền", "Nhập số tiền muốn rút",
            onConfirm = { amount ->
                showWithdrawDialog = false
                if (viewModel.queueWithdraw(accountId, amount)) {
                    onNavigateToOtp(amount, "Rút tiền mặt")
                }
            },
            onDismiss = { showWithdrawDialog = false }
        )
    }

    showMortgagePayDialog?.let { fullPayoff ->
        val mortgageAcc = uiState.account
        if (mortgageAcc != null) {
            val checkingAccounts = uiState.userAccounts.filter {
                it.toAccountType() == AccountType.CHECKING && it.isActive
            }
            MortgagePaymentDialog(
                mortgageAccount = mortgageAcc,
                checkingAccounts = checkingAccounts,
                fullPayoff = fullPayoff,
                onConfirm = { sourceCheckingId ->
                    showMortgagePayDialog = null
                    val queued = viewModel.queueMortgagePayment(mortgageAcc, sourceCheckingId, fullPayoff)
                    if (queued != null) {
                        onNavigateToOtp(queued.first, queued.second)
                    }
                },
                onDismiss = { showMortgagePayDialog = null }
            )
        }
    }
}

@Composable
private fun SavingInterestCard(account: Account) {
    val defaultTerm = if (account.savingTermMonths > 0) account.savingTermMonths else 12
    val actualBreakdown = TransactionAnalyticsHelper.calculateSavingInterest(
        account.balance, account.interestRate, defaultTerm
    )
    var showSimulator by remember { mutableStateOf(false) }
    var simAmountText by remember(account.balance) {
        mutableStateOf(account.balance.toLong().coerceAtLeast(0L).toString())
    }
    var simTermMonths by remember(defaultTerm) { mutableStateOf(defaultTerm) }
    val simPrincipal = simAmountText.toDoubleOrNull() ?: 0.0
    val simBreakdown = TransactionAnalyticsHelper.calculateSavingInterest(
        simPrincipal, account.interestRate, simTermMonths
    )
    val early30Days = TransactionAnalyticsHelper.calculateEarlyWithdrawalInterest(simPrincipal, 30)

    Card(
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = Color(0xFFECFDF5)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                Text("Ước tính lãi tiết kiệm (${account.interestRate}%/năm)",
                    fontWeight = FontWeight.Bold, fontSize = 13.sp, color = Color(0xFF065F46))
                TextButton(
                    onClick = { showSimulator = !showSimulator },
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)
                ) {
                    Text(if (showSimulator) "Thu gọn" else "Tính thử lãi", fontSize = 11.sp)
                }
            }
            DetailMoneyRow("Lãi nhận hàng tháng", actualBreakdown.monthlyInterest.toVnd(), BankGreen)
            DetailMoneyRow("Tổng lãi kỳ hạn $defaultTerm tháng", actualBreakdown.termTotalInterest.toVnd(), BankGreen)
            DetailMoneyRow("Tổng gốc + lãi đáo hạn", actualBreakdown.maturityTotal.toVnd(), Color(0xFF065F46))
            Text(
                "Rút trước hạn chỉ hưởng lãi không kỳ hạn ${TransactionAnalyticsHelper.DEMAND_SAVING_EARLY_ANNUAL_RATE}%/năm. Tài khoản tiết kiệm không chuyển khoản/trả hóa đơn trực tiếp.",
                fontSize = 11.sp, color = Color(0xFF047857)
            )
            if (showSimulator) {
                HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))
                OutlinedTextField(
                    value = simAmountText,
                    onValueChange = { simAmountText = it.filter { c -> c.isDigit() } },
                    label = { Text("Số tiền gửi dự kiến") },
                    suffix = { Text("₫") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(1, 3, 6, 12, 24).forEach { m ->
                        FilterChip(
                            selected = simTermMonths == m,
                            onClick = { simTermMonths = m },
                            label = { Text("${m}T", fontSize = 11.sp) }
                        )
                    }
                }
                DetailMoneyRow("Ước tính lãi $simTermMonths tháng", simBreakdown.termTotalInterest.toVnd(), BankGreen)
                DetailMoneyRow("Đáo hạn dự kiến", simBreakdown.maturityTotal.toVnd(), BankBlueDark)
                DetailMoneyRow("Nếu rút sớm sau 30 ngày (0.5%/năm)", early30Days.toVnd(), Color(0xFFB45309))
            }
        }
    }
}

@Composable
private fun MortgageBreakdownCard(account: Account, isBiWeekly: Boolean) {
    val bd = TransactionAnalyticsHelper.calculateMortgageInstallmentBreakdown(account)
    Card(
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = Color(0xFFF5F3FF)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(
                "Phân bổ Gốc & Lãi kỳ này (${account.loanInterestRate}%/năm)",
                fontWeight = FontWeight.Bold, fontSize = 13.sp, color = Color(0xFF5B21B6)
            )
            DetailMoneyRow("Dư nợ gốc còn lại", bd.remainingPrincipal.toVnd(), Color(0xFF4C1D95))
            DetailMoneyRow("Tiền gốc kỳ này", bd.principalThisPeriod.toVnd(), BankBlueDark)
            DetailMoneyRow("Tiền lãi kỳ này", bd.interestThisPeriod.toVnd(), BankRed)
            HorizontalDivider(modifier = Modifier.padding(vertical = 2.dp))
            DetailMoneyRow("Tổng phải trả tháng này", bd.totalThisPeriod.toVnd(), Color(0xFF5B21B6))
            if (isBiWeekly) {
                DetailMoneyRow("Mỗi 2 tuần (ước tính)", bd.biWeeklyAmount.toVnd(), BankBlue)
            }
            DetailMoneyRow("Tổng tất toán toàn bộ", bd.payoffTotal.toVnd(), BankGreen)
            Text(
                "Khoản vay thế chấp chỉ thanh toán từ Tài khoản Thanh toán (Checking) sau khi xác thực OTP/SmartOTP.",
                fontSize = 11.sp, color = Color(0xFF6D28D9)
            )
        }
    }
}

@Composable
private fun DetailMoneyRow(label: String, value: String, valueColor: Color) {
    Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
        Text(label, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurface.copy(0.75f))
        Text(value, fontSize = 12.sp, fontWeight = FontWeight.Bold, color = valueColor)
    }
}

@Composable
private fun MortgagePaymentDialog(
    mortgageAccount: Account,
    checkingAccounts: List<Account>,
    fullPayoff: Boolean,
    onConfirm: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val bd = TransactionAnalyticsHelper.calculateMortgageInstallmentBreakdown(mortgageAccount)
    val payable = if (fullPayoff) bd.payoffTotal else bd.totalThisPeriod
    var selectedCheckingId by remember(checkingAccounts) {
        mutableStateOf(checkingAccounts.firstOrNull()?.accountId ?: "")
    }
    val selectedAcc = checkingAccounts.firstOrNull { it.accountId == selectedCheckingId }
    val sufficientBalance = (selectedAcc?.balance ?: 0.0) >= payable && payable > 0.0

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(if (fullPayoff) "Tất toán toàn bộ khoản vay" else "Thanh toán 1 kỳ vay")
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Hợp đồng vay: ${mortgageAccount.accountNumber}", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                DetailMoneyRow("Gốc thanh toán", if (fullPayoff) bd.remainingPrincipal.toVnd() else bd.principalThisPeriod.toVnd(), BankBlueDark)
                DetailMoneyRow("Lãi kỳ hiện tại", bd.interestThisPeriod.toVnd(), BankRed)
                DetailMoneyRow("Tổng cần thanh toán", payable.toVnd(), BankGreen)
                if (payable > 0.0) {
                    Text("Bằng chữ: ${payable.toVndWords()}", fontSize = 11.sp, color = BankBlue)
                }
                HorizontalDivider()
                Text("Chọn TK Thanh toán trích tiền:", fontSize = 12.sp, fontWeight = FontWeight.Medium)
                if (checkingAccounts.isEmpty()) {
                    Text(
                        "Bạn chưa có Tài khoản Thanh toán (Checking) đang hoạt động. Vui lòng liên hệ Nhân viên ngân hàng.",
                        fontSize = 12.sp, color = BankRed
                    )
                } else {
                    checkingAccounts.forEach { acc ->
                        Row(
                            Modifier.fillMaxWidth().clickable { selectedCheckingId = acc.accountId }
                                .padding(vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            RadioButton(
                                selected = selectedCheckingId == acc.accountId,
                                onClick = { selectedCheckingId = acc.accountId }
                            )
                            Column {
                                Text("Checking • ${acc.accountNumber.maskAccountNumber()}",
                                    fontSize = 12.sp, fontWeight = FontWeight.Medium)
                                Text("Số dư: ${acc.balance.toVnd()}",
                                    fontSize = 11.sp,
                                    color = if (acc.balance >= payable) BankGreen else BankRed)
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = { if (selectedCheckingId.isNotBlank() && sufficientBalance) onConfirm(selectedCheckingId) },
                enabled = selectedCheckingId.isNotBlank() && sufficientBalance
            ) {
                Text("Tiếp tục OTP")
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Hủy") } }
    )
}

@Composable
private fun InfoChip(label: String, value: String) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(label, fontSize = 10.sp, color = Color.White.copy(0.6f))
        Text(value, fontSize = 12.sp, color = Color.White, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
private fun ActionButton(
    label: String, icon: androidx.compose.ui.graphics.vector.ImageVector,
    color: Color, modifier: Modifier, onClick: () -> Unit
) {
    OutlinedButton(
        onClick = onClick, modifier = modifier,
        border = BorderStroke(1.dp, color),
        shape = RoundedCornerShape(10.dp),
        contentPadding = PaddingValues(8.dp)
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Icon(icon, null, tint = color, modifier = Modifier.size(20.dp))
            Text(label, fontSize = 11.sp, color = color)
        }
    }
}

@Composable
private fun TransactionItem(tx: Transaction, currentAccountId: String) {
    val isOutgoing = tx.fromAccountId == currentAccountId
    val amountColor = if (isOutgoing) BankRed else BankGreen
    val amountPrefix = if (isOutgoing) "-" else "+"
    val sdf = SimpleDateFormat("dd/MM/yyyy HH:mm", Locale.getDefault())

    ListItem(
        headlineContent = {
            Text(tx.description.ifEmpty {
                when (tx.toType()) {
                    TransactionType.TRANSFER -> if (isOutgoing) "Chuyển tiền đi" else "Nhận tiền"
                    TransactionType.DEPOSIT -> "Nạp tiền"
                    TransactionType.WITHDRAWAL -> "Rút tiền"
                    TransactionType.BILL_PAYMENT -> "Thanh toán hóa đơn"
                    TransactionType.PHONE_TOPUP -> "Nạp điện thoại"
                    else -> "Giao dịch"
                }
            })
        },
        supportingContent = { Text(sdf.format(tx.timestamp.toDate()), fontSize = 11.sp) },
        leadingContent = {
            Box(
                modifier = Modifier.size(40.dp).clip(CircleShape)
                    .background(amountColor.copy(0.1f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    if (isOutgoing) Icons.Default.ArrowUpward else Icons.Default.ArrowDownward,
                    null, tint = amountColor, modifier = Modifier.size(20.dp)
                )
            }
        },
        trailingContent = {
            Column(horizontalAlignment = Alignment.End) {
                Text("$amountPrefix${tx.amount.toVnd()}",
                    color = amountColor, fontWeight = FontWeight.SemiBold)
                Text("Thành công", fontSize = 11.sp, color = BankGreen)
            }
        }
    )
    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
}

@Composable
private fun DepositGatewayDialog(
    onConfirm: (Double, String) -> Unit,
    onDismiss: () -> Unit
) {
    var amountText by remember { mutableStateOf("") }
    var selectedGateway by remember { mutableStateOf("VNPay") }
    val gateways = listOf("VNPay", "Stripe Card", "ATM Nội địa")

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Nạp tiền qua Cổng thanh toán") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Chọn cổng thanh toán:", fontSize = 12.sp, fontWeight = FontWeight.Medium)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    gateways.forEach { gw ->
                        FilterChip(
                            selected = selectedGateway == gw,
                            onClick = { selectedGateway = gw },
                            label = { Text(gw, fontSize = 11.sp) }
                        )
                    }
                }
                OutlinedTextField(
                    value = amountText,
                    onValueChange = { amountText = it.filter { c -> c.isDigit() } },
                    label = { Text("Số tiền muốn nạp") },
                    suffix = { Text("₫") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true, modifier = Modifier.fillMaxWidth()
                )
                val parsedAmt = amountText.toDoubleOrNull() ?: 0.0
                if (parsedAmt > 0.0) {
                    Text(
                        "Bằng chữ: ${parsedAmt.toVndWords()}",
                        fontSize = 11.sp,
                        color = BankBlue,
                        fontWeight = FontWeight.Medium
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                val amount = amountText.toDoubleOrNull() ?: 0.0
                if (amount > 0) onConfirm(amount, selectedGateway)
            }) { Text("Tiếp tục OTP") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Hủy") } }
    )
}

@Composable
private fun AmountDialog(
    title: String, hint: String,
    onConfirm: (Double) -> Unit, onDismiss: () -> Unit
) {
    var amountText by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = amountText,
                    onValueChange = { amountText = it.filter { c -> c.isDigit() } },
                    label = { Text(hint) },
                    suffix = { Text("₫") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true, modifier = Modifier.fillMaxWidth()
                )
                val parsedAmt = amountText.toDoubleOrNull() ?: 0.0
                if (parsedAmt > 0.0) {
                    Text(
                        "Bằng chữ: ${parsedAmt.toVndWords()}",
                        fontSize = 11.sp,
                        color = BankBlue,
                        fontWeight = FontWeight.Medium
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                val amount = amountText.toDoubleOrNull() ?: 0.0
                if (amount > 0) onConfirm(amount)
            }) { Text("Tiếp tục OTP") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Hủy") } }
    )
}
