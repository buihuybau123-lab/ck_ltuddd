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
import androidx.compose.material.icons.automirrored.filled.CallMade
import androidx.compose.material.icons.automirrored.filled.CallReceived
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
import com.tdtu.bankingapp.util.toVndWords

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
        border = BorderStroke(1.dp, BankCardBorder),
        elevation = CardDefaults.cardElevation(2.dp)
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("Tổng quan Dòng tiền", fontWeight = FontWeight.Bold, fontSize = 15.sp, color = BankBlueDark)

            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Surface(
                    modifier = Modifier.weight(1f),
                    color = Color(0xFFECFDF5),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Column(Modifier.padding(horizontal = 12.dp, vertical = 9.dp)) {
                        Text("Tiền vào", fontSize = 11.sp, color = BankTextMuted)
                        Spacer(Modifier.height(2.dp))
                        Text(
                            "+${stats.totalIncoming.toVnd()}",
                            fontSize = 14.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = BankGreen,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            softWrap = false
                        )
                    }
                }
                Surface(
                    modifier = Modifier.weight(1f),
                    color = Color(0xFFFEF2F2),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Column(Modifier.padding(horizontal = 12.dp, vertical = 9.dp)) {
                        Text("Tiền ra", fontSize = 11.sp, color = BankTextMuted)
                        Spacer(Modifier.height(2.dp))
                        Text(
                            "-${stats.totalOutgoing.toVnd()}",
                            fontSize = 14.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = BankRed,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            softWrap = false
                        )
                    }
                }
            }

            LinearProgressIndicator(
                progress = { inRatio },
                modifier = Modifier.fillMaxWidth().height(7.dp).clip(RoundedCornerShape(4.dp)),
                color = BankGreen,
                trackColor = BankRed.copy(alpha = 0.7f)
            )

            if (stats.totalIncoming > 0.0 || stats.totalOutgoing > 0.0) {
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    if (stats.totalIncoming > 0.0) {
                        Text(
                            "Vào bằng chữ: ${stats.totalIncoming.toVndWords()}",
                            fontSize = 11.sp,
                            color = BankTextMuted,
                            lineHeight = 15.sp
                        )
                    }
                    if (stats.totalOutgoing > 0.0) {
                        Text(
                            "Ra bằng chữ: ${stats.totalOutgoing.toVndWords()}",
                            fontSize = 11.sp,
                            color = BankTextMuted,
                            lineHeight = 15.sp
                        )
                    }
                }
            }

            HorizontalDivider(color = BankCardBorder.copy(alpha = 0.7f))
            TransferBreakdownSection(stats = stats, hideAmounts = false)
        }
    }
}

@Composable
fun TransferBreakdownSection(
    stats: SpendingStats,
    hideAmounts: Boolean
) {
    val otherOutCount = stats.withdrawCount + stats.billsTopupCount
    val otherOutAmount = stats.withdrawAmount + stats.billsTopupAmount

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.SwapHoriz, null, tint = BankBlue, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(5.dp))
                Text("Thống kê Chuyển khoản & GD", fontWeight = FontWeight.Bold, fontSize = 13.sp, color = BankBlueDark)
            }
            Surface(
                color = BankBlue.copy(alpha = 0.1f),
                shape = RoundedCornerShape(8.dp)
            ) {
                Text(
                    "${stats.transferTotalCount} GD CK",
                    fontSize = 10.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = BankBlue,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                )
            }
        }

        // Row 1: Chuyển trả / Chuyển đi vs Nhận chuyển khoản
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Surface(
                modifier = Modifier.weight(1f),
                color = Color(0xFFEEF2FF),
                shape = RoundedCornerShape(12.dp),
                border = BorderStroke(1.dp, BankBlue.copy(alpha = 0.18f))
            ) {
                Column(Modifier.padding(10.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.AutoMirrored.Filled.CallMade, null, tint = BankBlue, modifier = Modifier.size(13.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(
                            "Chuyển trả / đi",
                            fontSize = 11.sp,
                            color = BankBlueDark,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Spacer(Modifier.height(4.dp))
                    Text(
                        if (hideAmounts) "-•••••• ₫" else "-${stats.transferOutAmount.toVnd()}",
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = BankBlue,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        softWrap = false
                    )
                    Text("${stats.transferOutCount} giao dịch", fontSize = 10.sp, color = BankTextMuted)
                }
            }

            Surface(
                modifier = Modifier.weight(1f),
                color = Color(0xFFECFDF5),
                shape = RoundedCornerShape(12.dp),
                border = BorderStroke(1.dp, BankGreen.copy(alpha = 0.22f))
            ) {
                Column(Modifier.padding(10.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.AutoMirrored.Filled.CallReceived, null, tint = BankGreen, modifier = Modifier.size(13.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(
                            "Nhận chuyển khoản",
                            fontSize = 11.sp,
                            color = BankBlueDark,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Spacer(Modifier.height(4.dp))
                    Text(
                        if (hideAmounts) "+•••••• ₫" else "+${stats.transferInAmount.toVnd()}",
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = BankGreen,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        softWrap = false
                    )
                    Text("${stats.transferInCount} giao dịch", fontSize = 10.sp, color = BankTextMuted)
                }
            }
        }

        // Row 2: Nạp tiền vs Rút tiền & Hóa đơn/ĐT (2 equal wide columns -> zero cramped text wrap)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Surface(
                modifier = Modifier.weight(1f),
                color = Color(0xFFF0FDF4),
                shape = RoundedCornerShape(12.dp)
            ) {
                Column(Modifier.padding(10.dp)) {
                    Text(
                        "Nạp tiền",
                        fontSize = 11.sp,
                        color = BankBlueDark,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1
                    )
                    Spacer(Modifier.height(3.dp))
                    Text(
                        if (hideAmounts) "+•••••• ₫" else "+${stats.depositAmount.toVnd()}",
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.Bold,
                        color = BankGreen,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        softWrap = false
                    )
                    Text("${stats.depositCount} giao dịch", fontSize = 10.sp, color = BankTextMuted)
                }
            }

            Surface(
                modifier = Modifier.weight(1f),
                color = Color(0xFFFFFBEB),
                shape = RoundedCornerShape(12.dp)
            ) {
                Column(Modifier.padding(10.dp)) {
                    Text(
                        "Rút & Hóa đơn/ĐT",
                        fontSize = 11.sp,
                        color = BankBlueDark,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(Modifier.height(3.dp))
                    Text(
                        if (hideAmounts) "-•••••• ₫" else "-${otherOutAmount.toVnd()}",
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color(0xFFD97706),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        softWrap = false
                    )
                    Text(
                        "Rút ${stats.withdrawCount} • DV ${stats.billsTopupCount} ($otherOutCount GD)",
                        fontSize = 10.sp,
                        color = BankTextMuted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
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
        border = BorderStroke(1.dp, BankCardBorder),
        elevation = CardDefaults.cardElevation(2.dp)
    ) {
        Column(Modifier.padding(16.dp)) {
            Text("Phân tích Chi tiêu theo Danh mục", fontWeight = FontWeight.Bold, fontSize = 15.sp, color = BankBlueDark)
            Spacer(Modifier.height(14.dp))
            DonutChartWithLegend(
                stats = stats,
                hideAmounts = false,
                ringSize = 124.dp,
                strokeWidthDp = 16.dp,
                emptyDescription = "Chưa có giao dịch chi tiêu. Thực hiện Chuyển trả, Rút tiền hoặc Thanh toán Tiện ích để xem biểu đồ phân tích tự động."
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
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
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

            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Column(Modifier.weight(1f)) {
                    Text("Tiền vào", fontSize = 11.sp, color = BankTextMuted)
                    Text(
                        if (hideAmounts) "+•••••• ₫" else "+${stats.totalIncoming.toVnd()}",
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                        color = BankGreen,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        softWrap = false
                    )
                }
                Column(Modifier.weight(1f), horizontalAlignment = Alignment.End) {
                    Text("Tiền ra", fontSize = 11.sp, color = BankTextMuted)
                    Text(
                        if (hideAmounts) "-•••••• ₫" else "-${stats.totalOutgoing.toVnd()}",
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                        color = BankRed,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        softWrap = false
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
                ringSize = 118.dp,
                strokeWidthDp = 15.dp,
                emptyDescription = "Chưa có giao dịch chi tiêu. Thực hiện Chuyển trả hoặc Thanh toán để xem biểu đồ."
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
    val allCategories = stats.allCategoryTotals.ifEmpty { stats.categoryTotals }
    val activeCount = stats.categoryTotals.size
    val totalCatCount = allCategories.size.coerceAtLeast(6)

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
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
                        color = BankTextMuted,
                        maxLines = 1
                    )
                }
                Spacer(Modifier.width(14.dp))
                Text(
                    emptyDescription,
                    modifier = Modifier.weight(1f),
                    fontSize = 12.sp,
                    color = BankTextMuted,
                    lineHeight = 17.sp
                )
            }
        } else {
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
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier.padding(horizontal = 8.dp)
                    ) {
                        Text("Tổng chi", fontSize = 9.sp, color = BankTextMuted, maxLines = 1)
                        Text(
                            if (hideAmounts) "••••" else BankingFormatters.formatShortVnd(stats.totalOutgoing),
                            fontWeight = FontWeight.ExtraBold,
                            fontSize = 12.sp,
                            color = BankBlueDark,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            softWrap = false
                        )
                    }
                }

                Spacer(Modifier.width(14.dp))

                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                    Text("Tổng chi tiêu", fontSize = 11.sp, color = BankTextMuted)
                    Text(
                        if (hideAmounts) "•••••••• ₫" else stats.totalOutgoing.toVnd(),
                        fontSize = 15.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = BankBlueDark,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        softWrap = false
                    )
                    if (!hideAmounts) {
                        Text(
                            stats.totalOutgoing.toVndWords(),
                            fontSize = 10.5.sp,
                            color = BankTextMuted,
                            lineHeight = 14.sp,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Surface(
                        color = BankBlue.copy(alpha = 0.09f),
                        shape = RoundedCornerShape(8.dp)
                    ) {
                        Text(
                            "Phát sinh $activeCount/$totalCatCount danh mục",
                            fontSize = 10.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = BankBlue,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                        )
                    }
                }
            }
        }

        if (allCategories.isNotEmpty()) {
            HorizontalDivider(color = BankCardBorder.copy(alpha = 0.6f))
            Text(
                "Chi tiết đầy đủ danh mục (${allCategories.size})",
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold,
                color = BankBlueDark
            )
            Column(verticalArrangement = Arrangement.spacedBy(9.dp)) {
                allCategories.forEach { item ->
                    val ratio = if (stats.totalOutgoing > 0.0) {
                        (item.amount / stats.totalOutgoing).toFloat().coerceIn(0f, 1f)
                    } else 0f
                    val pct = (ratio * 100f).toInt()
                    val hasValue = item.amount > 0.0
                    val catColor = if (hasValue) Color(item.category.colorHex) else Color(0xFFCBD5E1)

                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.weight(1f)
                            ) {
                                Box(Modifier.size(8.dp).clip(CircleShape).background(catColor))
                                Spacer(Modifier.width(7.dp))
                                Text(
                                    item.category.label,
                                    fontSize = 12.sp,
                                    color = if (hasValue) BankBlueDark else BankTextMuted,
                                    fontWeight = if (hasValue) FontWeight.SemiBold else FontWeight.Normal,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Spacer(Modifier.width(8.dp))
                            Text(
                                if (hideAmounts) "•••• ₫" else item.amount.toVnd(),
                                fontSize = 12.sp,
                                fontWeight = if (hasValue) FontWeight.Bold else FontWeight.Normal,
                                color = if (hasValue) BankBlueDark else BankTextMuted,
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            LinearProgressIndicator(
                                progress = { ratio },
                                modifier = Modifier
                                    .weight(1f)
                                    .height(5.dp)
                                    .clip(RoundedCornerShape(3.dp)),
                                color = catColor,
                                trackColor = Color(0xFFF1F5F9)
                            )
                            Text(
                                "${item.count} GD • $pct%",
                                fontSize = 10.sp,
                                color = if (hasValue) BankTextMuted else Color(0xFF94A3B8),
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                    }
                }
            }
        }
    }
}
