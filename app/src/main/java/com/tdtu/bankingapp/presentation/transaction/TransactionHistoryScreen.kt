package com.tdtu.bankingapp.presentation.transaction

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ReceiptLong
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import com.tdtu.bankingapp.data.model.*
import com.tdtu.bankingapp.presentation.account.AccountViewModel
import com.tdtu.bankingapp.presentation.theme.*
import com.tdtu.bankingapp.util.TransactionAnalyticsHelper
import com.tdtu.bankingapp.util.toVnd
import java.text.SimpleDateFormat
import java.util.*

private enum class TxFilter(val label: String) {
    ALL("Tất cả"),
    TRANSFER("Chuyển trả / Nhận"),
    INCOMING("Tiền vào"),
    OUTGOING("Tiền ra"),
    DEPOSIT("Nạp tiền"),
    WITHDRAWAL("Rút tiền"),
    BILLS("Hóa đơn & ĐT")
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun TransactionHistoryScreen(
    accountId: String,
    onBack: () -> Unit,
    viewModel: AccountViewModel = hiltViewModel()
) {
    val uiState by viewModel.uiState.collectAsState()
    var filter by remember { mutableStateOf(TxFilter.ALL) }

    LaunchedEffect(accountId) {
        viewModel.loadStatisticsContext(accountId)
    }

    val scopeAccountIds = remember(uiState.userAccounts, uiState.selectedAccountScopeId) {
        if (uiState.selectedAccountScopeId == "ALL") {
            uiState.userAccounts.map { it.accountId }.toSet()
        } else {
            setOf(uiState.selectedAccountScopeId)
        }
    }

    val stats = remember(uiState.transactions, scopeAccountIds) {
        TransactionAnalyticsHelper.computeSpendingStats(uiState.transactions, scopeAccountIds)
    }

    val filteredTransactions = remember(uiState.transactions, filter, scopeAccountIds) {
        when (filter) {
            TxFilter.ALL -> uiState.transactions
            TxFilter.TRANSFER -> uiState.transactions.filter { it.toType() == TransactionType.TRANSFER }
            TxFilter.INCOMING -> uiState.transactions.filter { it.toAccountId in scopeAccountIds }
            TxFilter.OUTGOING -> uiState.transactions.filter { it.fromAccountId in scopeAccountIds }
            TxFilter.DEPOSIT -> uiState.transactions.filter { it.toType() == TransactionType.DEPOSIT }
            TxFilter.WITHDRAWAL -> uiState.transactions.filter { it.toType() == TransactionType.WITHDRAWAL }
            TxFilter.BILLS -> uiState.transactions.filter {
                it.toType() == TransactionType.BILL_PAYMENT || it.toType() == TransactionType.PHONE_TOPUP
            }
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Lịch sử & Phân tích Chi tiêu", color = Color.White) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, null, tint = Color.White)
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = BankBlue)
            )
        }
    ) { padding ->
        if (uiState.isLoading && uiState.transactions.isEmpty() && uiState.userAccounts.isEmpty()) {
            Box(Modifier.fillMaxSize().padding(padding), Alignment.Center) {
                CircularProgressIndicator()
            }
            return@Scaffold
        }

        LazyColumn(modifier = Modifier.fillMaxSize().padding(padding)) {
            // Unified Account Scope Selector matching HomeScreen
            if (uiState.userAccounts.size > 1) {
                item {
                    AccountScopeChipsRow(
                        accounts = uiState.userAccounts,
                        selectedAccountId = uiState.selectedAccountScopeId,
                        onSelect = { viewModel.selectStatisticsScope(it) },
                        modifier = Modifier.padding(horizontal = 16.dp).padding(top = 10.dp)
                    )
                }
            }

            item {
                CashflowSummaryCard(
                    stats = stats,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)
                )
            }

            item {
                SpendingDonutChartCard(
                    stats = stats,
                    modifier = Modifier.padding(horizontal = 16.dp).padding(bottom = 12.dp)
                )
            }

            // Transaction type filter chips
            item {
                LazyRow(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(TxFilter.entries) { option ->
                        FilterChip(
                            selected = filter == option,
                            onClick = { filter = option },
                            label = { Text(option.label, fontSize = 12.sp) }
                        )
                    }
                }
            }

            if (filteredTransactions.isEmpty()) {
                item {
                    Box(Modifier.fillMaxWidth().padding(32.dp), Alignment.Center) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Icon(
                                Icons.AutoMirrored.Filled.ReceiptLong, null,
                                modifier = Modifier.size(54.dp),
                                tint = MaterialTheme.colorScheme.onSurface.copy(0.3f)
                            )
                            Spacer(Modifier.height(8.dp))
                            Text(
                                if (uiState.transactions.isEmpty()) "Chưa có giao dịch nào"
                                else "Không có giao dịch thuộc bộ lọc '${filter.label}'",
                                color = MaterialTheme.colorScheme.onSurface.copy(0.5f)
                            )
                        }
                    }
                }
            }

            val grouped = filteredTransactions.groupBy { tx ->
                SimpleDateFormat("dd/MM/yyyy", Locale.getDefault())
                    .format(tx.timestamp.toDate())
            }
            grouped.forEach { (date, txList) ->
                stickyHeader {
                    Text(
                        text = date,
                        modifier = Modifier.fillMaxWidth()
                            .background(MaterialTheme.colorScheme.background)
                            .padding(horizontal = 16.dp, vertical = 8.dp),
                        fontSize = 12.sp, fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface.copy(0.5f)
                    )
                }
                items(txList, key = { it.txId.ifEmpty { "${it.timestamp.seconds}_${it.amount}" } }) { tx ->
                    val isOutgoing = tx.fromAccountId in scopeAccountIds
                    val isIncoming = tx.toAccountId in scopeAccountIds
                    val isSelfInternal = isOutgoing && isIncoming
                    val amountColor = when {
                        isSelfInternal -> BankAccentBlue
                        isOutgoing -> BankRed
                        else -> BankGreen
                    }
                    val sdf = SimpleDateFormat("HH:mm", Locale.getDefault())

                    ListItem(
                        headlineContent = {
                            Text(
                                tx.description.ifEmpty {
                                    when (tx.toType()) {
                                        TransactionType.TRANSFER -> when {
                                            isSelfInternal -> "Chuyển nội bộ (${tx.fromAccountNumber.takeLast(4)} → ${tx.toAccountNumber.takeLast(4)})"
                                            isOutgoing -> {
                                                val rec = tx.receiverName.ifEmpty { tx.toAccountNumber }
                                                "Chuyển tiền đến $rec"
                                            }
                                            else -> {
                                                val snd = tx.senderName.ifEmpty { tx.fromAccountNumber.ifEmpty { "tài khoản khác" } }
                                                "Nhận tiền từ $snd"
                                            }
                                        }
                                        TransactionType.DEPOSIT -> "Nạp tiền"
                                        TransactionType.WITHDRAWAL -> "Rút tiền"
                                        TransactionType.BILL_PAYMENT -> "Thanh toán hóa đơn"
                                        TransactionType.PHONE_TOPUP -> "Nạp điện thoại"
                                        else -> "Giao dịch"
                                    }
                                },
                                maxLines = 1
                            )
                        },
                        supportingContent = {
                            val typeTag = when (tx.toType()) {
                                TransactionType.TRANSFER -> "Chuyển khoản"
                                TransactionType.DEPOSIT -> "Nạp tiền"
                                TransactionType.WITHDRAWAL -> "Rút tiền"
                                TransactionType.BILL_PAYMENT -> "Hóa đơn"
                                TransactionType.PHONE_TOPUP -> "Nạp ĐT"
                                else -> "Khác"
                            }
                            Text("${sdf.format(tx.timestamp.toDate())} • $typeTag", fontSize = 11.sp)
                        },
                        leadingContent = {
                            Box(
                                Modifier.size(44.dp).clip(CircleShape)
                                    .background(amountColor.copy(0.1f)),
                                Alignment.Center
                            ) {
                                Icon(
                                    when {
                                        isSelfInternal -> Icons.Default.SwapHoriz
                                        isOutgoing -> Icons.Default.ArrowUpward
                                        else -> Icons.Default.ArrowDownward
                                    },
                                    null, tint = amountColor, modifier = Modifier.size(22.dp)
                                )
                            }
                        },
                        trailingContent = {
                            Column(horizontalAlignment = Alignment.End) {
                                val prefix = when {
                                    isSelfInternal -> ""
                                    isOutgoing -> "-"
                                    else -> "+"
                                }
                                Text("$prefix${tx.amount.toVnd()}", color = amountColor, fontWeight = FontWeight.SemiBold)
                                val statusText = when (tx.toStatus()) {
                                    TransactionStatus.SUCCESS -> "Thành công"
                                    TransactionStatus.PENDING -> "Đang xử lý"
                                    TransactionStatus.FAILED -> "Thất bại"
                                }
                                Text(
                                    statusText,
                                    fontSize = 10.sp,
                                    color = when (tx.toStatus()) {
                                        TransactionStatus.SUCCESS -> BankGreen
                                        TransactionStatus.PENDING -> BankGold
                                        TransactionStatus.FAILED -> BankRed
                                    }
                                )
                            }
                        }
                    )
                    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                }
            }
        }
    }
}
