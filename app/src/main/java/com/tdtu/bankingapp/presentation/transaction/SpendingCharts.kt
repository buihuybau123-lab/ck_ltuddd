package com.tdtu.bankingapp.presentation.transaction

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CallMade
import androidx.compose.material.icons.filled.CallReceived
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.PieChart
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.tdtu.bankingapp.data.model.Account
import com.tdtu.bankingapp.data.model.AccountType
import com.tdtu.bankingapp.presentation.theme.*
import com.tdtu.bankingapp.util.BankingFormatters
import com.tdtu.bankingapp.util.TransactionAnalyticsHelper.SpendingStats
import com.tdtu.bankingapp.util.toVnd

@Composable
fun CashflowSummaryCard(
    stats: SpendingStats,
    modifier: Modifier = Modifier
) {
    val totalFlow = stats.totalIncoming + stats.totalOutgoing
    val inRatio = if (totalFlow == 0.0) 0.5f else (stats.totalIncoming / totalFlow).toFloat()

    Card(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = Color.White),
        elevation = CardDefaults.cardElevation(3.dp)
    ) {
        Column(Modifier.padding(16.dp)) {
            Text("Tổng quan Dòng tiền", fontWeight = FontWeight.Bold, fontSize = 15.sp)
            Spacer(Modifier.height(10.dp))
            Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) {
                Column {
                    Text("Tiền vào", fontSize = 11.sp, color = BankGreen)
                    Text("+${stats.totalIncoming.toVnd()}", fontWeight = FontWeight.Bold, color = BankGreen)
                }
                Column(horizontalAlignment = Alignment.End) {
                    Text("Tiền ra", fontSize = 11.sp, color = BankRed)
                    Text("-${stats.totalOutgoing.toVnd()}", fontWeight = FontWeight.Bold, color = BankRed)
                }
            }
            Spacer(Modifier.height(10.dp))
            LinearProgressIndicator(
                progress = { inRatio },
                modifier = Modifier.fillMaxWidth().height(8.dp).clip(RoundedCornerShape(4.dp)),
                color = BankGreen,
                trackColor = BankRed.copy(alpha = 0.7f)
            )
            HorizontalDivider(
                modifier = Modifier.padding(vertical = 12.dp),
                color = BankCardBorder.copy(alpha = 0.7f)
            )
            TransferBreakdownSection(stats = stats, hideAmounts = false)
        }
    }
}

@Composable
fun TransferBreakdownSection(
    stats: SpendingStats,
    hideAmounts: Boolean
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.SwapHoriz, null, tint = BankBlue, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(5.dp))
                Text("Thống kê Chuyển khoản", fontWeight = FontWeight.Bold, fontSize = 13.sp, color = BankBlueDark)
            }
            Surface(
                color = BankBlue.copy(alpha = 0.1f),
                shape = RoundedCornerShape(8.dp)
            ) {
                Text(
                    "${stats.transferTotalCount} giao dịch",
                    fontSize = 10.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = BankBlue,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                )
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Surface(
                modifier = Modifier.weight(1f),
                color = Color(0xFFEEF2FF),
                shape = RoundedCornerShape(12.dp),
                border = BorderStroke(1.dp, BankBlue.copy(alpha = 0.2f))
            ) {
                Column(Modifier.padding(10.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.CallMade, null, tint = BankBlue, modifier = Modifier.size(13.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Chuyển khoản đi", fontSize = 11.sp, color = BankBlueDark, fontWeight = FontWeight.SemiBold)
                    }
                    Spacer(Modifier.height(4.dp))
                    Text(
                        if (hideAmounts) "-•••••• ₫" else "-${stats.transferOutAmount.toVnd()}",
                        fontSize = 13.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = BankBlue
                    )
                    Text(
                        "${stats.transferOutCount} lần chuyển",
                        fontSize = 10.sp,
                        color = BankTextMuted
                    )
                }
            }

            Surface(
                modifier = Modifier.weight(1f),
                color = Color(0xFFECFDF5),
                shape = RoundedCornerShape(12.dp),
                border = BorderStroke(1.dp, BankGreen.copy(alpha = 0.25f))
            ) {
                Column(Modifier.padding(10.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.CallReceived, null, tint = BankGreen, modifier = Modifier.size(13.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Nhận chuyển khoản", fontSize = 11.sp, color = BankBlueDark, fontWeight = FontWeight.SemiBold)
                    }
                    Spacer(Modifier.height(4.dp))
                    Text(
                        if (hideAmounts) "+•••••• ₫" else "+${stats.transferInAmount.toVnd()}",
                        fontSize = 13.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = BankGreen
                    )
                    Text(
                        "${stats.transferInCount} lần nhận",
                        fontSize = 10.sp,
                        color = BankTextMuted
                    )
                }
            }
        }

        Text(
            if (hideAmounts) {
                "Nạp tiền: ${stats.depositCount} GD • Rút tiền: ${stats.withdrawCount} GD • Hóa đơn/ĐT: ${stats.billsTopupCount} GD"
            } else {
                "Nạp: ${stats.depositCount} (${stats.depositAmount.toVnd()}) • Rút: ${stats.withdrawCount} (${stats.withdrawAmount.toVnd()}) • Hóa đơn/ĐT: ${stats.billsTopupCount}"
            },
            fontSize = 11.sp,
            color = BankTextMuted,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
fun SpendingDonutChartCard(
    stats: SpendingStats,
    modifier: Modifier = Modifier
) {
    Card(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = Color.White),
        elevation = CardDefaults.cardElevation(3.dp)
    ) {
        Column(Modifier.padding(16.dp)) {
            Text("Phân tích Chi tiêu theo Danh mục", fontWeight = FontWeight.Bold, fontSize = 15.sp)
            Spacer(Modifier.height(14.dp))
            DonutChartWithLegend(
                stats = stats,
                hideAmounts = false,
                ringSize = 116.dp,
                strokeWidthDp = 22.dp,
                emptyDescription = "Chưa có giao dịch chi tiêu.\nThực hiện Chuyển khoản, Rút tiền hoặc Thanh toán Tiện ích để xem biểu đồ phân tích tự động."
            )
        }
    }
}

@Composable
fun AccountScopeChipsRow(
    accounts: List<Account>,
    selectedAccountId: String,
    onSelect: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    if (accounts.isEmpty()) return
    LazyRow(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        item {
            FilterChip(
                selected = selectedAccountId == "ALL",
                onClick = { onSelect("ALL") },
                label = { Text("Tất cả TK (${accounts.size})", fontSize = 11.sp) }
            )
        }
        items(accounts, key = { it.accountId }) { acc ->
            val shortType = when (acc.toAccountType()) {
                AccountType.CHECKING -> "TT"
                AccountType.SAVING -> "TK"
                AccountType.MORTGAGE -> "Vay"
            }
            FilterChip(
                selected = selectedAccountId == acc.accountId,
                onClick = { onSelect(acc.accountId) },
                label = { Text("$shortType •${acc.accountNumber.takeLast(4)}", fontSize = 11.sp) }
            )
        }
    }
}

@Composable
fun HomeSpendingOverviewCard(
    stats: SpendingStats,
    accounts: List<Account>,
    selectedAccountId: String,
    hideAmounts: Boolean,
    onSelectAccount: (String) -> Unit,
    onOpenDetails: () -> Unit,
    modifier: Modifier = Modifier
) {
    val totalFlow = stats.totalIncoming + stats.totalOutgoing
    val inRatio = if (totalFlow == 0.0) 0.5f else (stats.totalIncoming / totalFlow).toFloat()

    Card(
        modifier = modifier
            .fillMaxWidth()
            .clickable { onOpenDetails() },
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = Color.White),
        border = BorderStroke(1.dp, BankCardBorder),
        elevation = CardDefaults.cardElevation(defaultElevation = 3.dp)
    ) {
        Column(Modifier.padding(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier
                            .size(34.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(Color(0xFFF59E0B).copy(alpha = 0.14f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            Icons.Default.PieChart,
                            contentDescription = null,
                            tint = Color(0xFFD97706),
                            modifier = Modifier.size(19.dp)
                        )
                    }
                    Spacer(Modifier.width(10.dp))
                    Column {
                        Text("Thống kê Chi tiêu", fontWeight = FontWeight.Bold, fontSize = 15.sp, color = BankBlueDark)
                        val selectedAcc = accounts.find { it.accountId == selectedAccountId }
                        Text(
                            when {
                                accounts.isEmpty() -> "Chưa có tài khoản"
                                selectedAccountId == "ALL" && accounts.size > 1 -> "Tổng hợp ${accounts.size} tài khoản"
                                selectedAcc != null -> "TK •${selectedAcc.accountNumber.takeLast(4)}"
                                else -> "Dòng tiền & phân tích danh mục"
                            },
                            fontSize = 11.sp,
                            color = BankTextMuted
                        )
                    }
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .clip(RoundedCornerShape(12.dp))
                        .clickable { onOpenDetails() }
                        .padding(horizontal = 6.dp, vertical = 4.dp)
                ) {
                    Text("Chi tiết", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = BankAccentBlue)
                    Icon(Icons.Default.ChevronRight, null, tint = BankAccentBlue, modifier = Modifier.size(16.dp))
                }
            }

            if (accounts.size > 1) {
                Spacer(Modifier.height(6.dp))
                AccountScopeChipsRow(
                    accounts = accounts,
                    selectedAccountId = selectedAccountId,
                    onSelect = onSelectAccount
                )
            }

            Spacer(Modifier.height(10.dp))

            Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) {
                Column {
                    Text("Tiền vào", fontSize = 11.sp, color = BankTextMuted)
                    Text(
                        if (hideAmounts) "+•••••• ₫" else "+${stats.totalIncoming.toVnd()}",
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                        color = BankGreen
                    )
                }
                Column(horizontalAlignment = Alignment.End) {
                    Text("Tiền ra", fontSize = 11.sp, color = BankTextMuted)
                    Text(
                        if (hideAmounts) "-•••••• ₫" else "-${stats.totalOutgoing.toVnd()}",
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                        color = BankRed
                    )
                }
            }
            Spacer(Modifier.height(6.dp))
            LinearProgressIndicator(
                progress = { inRatio },
                modifier = Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(3.dp)),
                color = BankGreen,
                trackColor = BankRed.copy(alpha = 0.7f)
            )

            HorizontalDivider(
                modifier = Modifier.padding(vertical = 12.dp),
                color = BankCardBorder.copy(alpha = 0.7f)
            )

            TransferBreakdownSection(stats = stats, hideAmounts = hideAmounts)

            HorizontalDivider(
                modifier = Modifier.padding(vertical = 12.dp),
                color = BankCardBorder.copy(alpha = 0.7f)
            )

            DonutChartWithLegend(
                stats = stats,
                hideAmounts = hideAmounts,
                ringSize = 98.dp,
                strokeWidthDp = 18.dp,
                emptyDescription = "Chưa có giao dịch chi tiêu.\nThực hiện Chuyển khoản hoặc Thanh toán để xem biểu đồ."
            )
        }
    }
}

@Composable
private fun DonutChartWithLegend(
    stats: SpendingStats,
    hideAmounts: Boolean,
    ringSize: Dp,
    strokeWidthDp: Dp,
    emptyDescription: String
) {
    if (stats.categoryTotals.isEmpty() || stats.totalOutgoing <= 0.0) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier.size(ringSize),
                contentAlignment = Alignment.Center
            ) {
                Canvas(modifier = Modifier.size(ringSize - 8.dp)) {
                    val strokeWidth = strokeWidthDp.toPx()
                    val diameter = size.minDimension - strokeWidth
                    drawArc(
                        color = Color(0xFFE2E8F0),
                        startAngle = 0f,
                        sweepAngle = 360f,
                        useCenter = false,
                        topLeft = Offset(strokeWidth / 2f, strokeWidth / 2f),
                        size = Size(diameter, diameter),
                        style = Stroke(width = strokeWidth)
                    )
                }
                Text(
                    if (hideAmounts) "••••" else "0 ₫",
                    fontWeight = FontWeight.Bold,
                    fontSize = 12.sp,
                    color = BankTextMuted
                )
            }
            Spacer(Modifier.width(14.dp))
            Text(emptyDescription, fontSize = 12.sp, color = BankTextMuted, lineHeight = 17.sp)
        }
        return
    }

    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier.size(ringSize),
            contentAlignment = Alignment.Center
        ) {
            Canvas(modifier = Modifier.size(ringSize - 8.dp)) {
                val strokeWidth = strokeWidthDp.toPx()
                val diameter = size.minDimension - strokeWidth
                val topLeft = Offset(strokeWidth / 2f, strokeWidth / 2f)
                val arcSize = Size(diameter, diameter)
                var startAngle = -90f
                stats.categoryTotals.forEach { item ->
                    val sweep = (item.amount / stats.totalOutgoing).toFloat() * 360f
                    drawArc(
                        color = Color(item.category.colorHex),
                        startAngle = startAngle,
                        sweepAngle = (sweep - 2f).coerceAtLeast(2f),
                        useCenter = false,
                        topLeft = topLeft,
                        size = arcSize,
                        style = Stroke(width = strokeWidth, cap = StrokeCap.Butt)
                    )
                    startAngle += sweep
                }
            }
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text("Tổng chi", fontSize = 10.sp, color = BankTextMuted)
                Text(
                    if (hideAmounts) "••••" else BankingFormatters.formatCompactVnd(stats.totalOutgoing),
                    fontWeight = FontWeight.ExtraBold,
                    fontSize = 13.sp,
                    color = BankBlueDark
                )
            }
        }

        Spacer(Modifier.width(14.dp))

        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            stats.categoryTotals.forEach { item ->
                val pct = (item.amount / stats.totalOutgoing * 100.0).toInt()
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.weight(1f)
                    ) {
                        Box(
                            Modifier.size(9.dp).clip(CircleShape)
                                .background(Color(item.category.colorHex))
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            "${item.category.label} ($pct%)",
                            fontSize = 11.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Spacer(Modifier.width(6.dp))
                    Text(
                        if (hideAmounts) "•••• ₫" else item.amount.toVnd(),
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
        }
    }
}
