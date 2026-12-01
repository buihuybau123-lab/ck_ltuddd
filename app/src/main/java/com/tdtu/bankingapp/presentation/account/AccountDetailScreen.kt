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
    var showDeleteDialog by remember { mutableStateOf(false) }
    var isBiWeeklyMortgage by remember { mutableStateOf(false) }

    LaunchedEffect(accountId) { viewModel.loadAccount(accountId) }

    if (showDeleteDialog) {
        val acc = uiState.account
        AlertDialog(
            onDismissRequest = { showDeleteDialog = false },
            title = { Text("Đóng & Xóa tài khoản?") },
            text = { Text("Xóa tài khoản ${acc?.accountNumber ?: ""} yêu cầu xác thực 2FA. Bạn muốn tiếp tục?") },
            confirmButton = {
                Button(
                    onClick = {
                        showDeleteDialog = false
                        viewModel.queueDeleteAccount(accountId, acc?.accountNumber ?: "")
                        onNavigateToOtp(acc?.balance ?: 0.0, "Xóa TK ${acc?.accountNumber ?: accountId}")
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = BankRed)
                ) { Text("Tiếp tục xác thực 2FA") }
            },
            dismissButton = { TextButton(onClick = { showDeleteDialog = false }) { Text("Hủy") } }
        )
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Chi tiết tài khoản") },
                navigationIcon = {
                    IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, null) }
                },
                actions = {
                    IconButton(onClick = { showDeleteDialog = true }) {
                        Icon(Icons.Default.DeleteOutline, "Xóa tài khoản", tint = Color.White)
                    }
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
                viewModel.queueDeposit(accountId, amount, gateway)
                onNavigateToOtp(amount, "Nạp tiền ($gateway)")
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
