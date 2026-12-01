package com.tdtu.bankingapp.presentation.officer

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.*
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.tdtu.bankingapp.presentation.theme.*
import com.tdtu.bankingapp.util.BankingFormatters
import com.tdtu.bankingapp.util.TransactionAnalyticsHelper.OfficerBankStats
import com.tdtu.bankingapp.util.toVnd
import com.tdtu.bankingapp.util.toVndWords
import java.util.Locale

@Composable
fun OfficerStatisticsTab(
    stats: OfficerBankStats,
    onJumpToUnverifiedCustomers: () -> Unit,
    onJumpToAccounts: () -> Unit
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(10.dp)) {
                val ekycPct = if (stats.totalCustomers > 0) {
                    (stats.totalVerifiedEkycCount * 100.0 / stats.totalCustomers).toInt()
                } else 0
                OfficerKpiCard(
                    label = "Khách hàng",
                    value = "${stats.totalCustomers}",
                    subtitle = "${stats.totalVerifiedEkycCount} đã eKYC ($ekycPct%)",
                    icon = Icons.Default.People,
                    color = BankBlue,
                    modifier = Modifier.weight(1f)
                )
                OfficerKpiCard(
                    label = "Tài khoản mở",
                    value = "${stats.totalAccounts}",
                    subtitle = "${stats.checkingCount} TT • ${stats.savingCount} TK • ${stats.mortgageCount} Vay",
                    icon = Icons.Default.AccountBalanceWallet,
                    color = Color(0xFF0EA5E9),
                    modifier = Modifier.weight(1f)
                )
            }
        }
        item {
            Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(10.dp)) {
                OfficerKpiCard(
                    label = "Tổng tiền gửi",
                    value = BankingFormatters.formatShortVnd(stats.totalDepositsBalance),
                    subtitle = "Thanh toán + Tiết kiệm",
                    icon = Icons.Default.Savings,
                    color = BankGreen,
                    modifier = Modifier.weight(1f)
                )
                OfficerKpiCard(
                    label = "Dư nợ cho vay",
                    value = BankingFormatters.formatShortVnd(stats.totalLoanPrincipal),
                    subtitle = "LS TK TB: ${String.format(Locale.US, "%.1f", stats.averageSavingRate)}%/năm",
                    icon = Icons.Default.AccountBalance,
                    color = Color(0xFF7C3AED),
                    modifier = Modifier.weight(1f)
                )
            }
        }

        item {
            AccountPortfolioDonutCard(stats = stats, onJumpToAccounts = onJumpToAccounts)
        }

        item {
            EkycCoverageCard(stats = stats, onJumpToUnverifiedCustomers = onJumpToUnverifiedCustomers)
        }

        item {
            BankTransactionStatsCard(stats = stats)
        }
    }
}

@Composable
private fun OfficerKpiCard(
    label: String,
    value: String,
    subtitle: String,
    icon: ImageVector,
    color: Color,
    modifier: Modifier
) {
    Card(
        modifier = modifier,
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = Color.White),
        border = BorderStroke(1.dp, color.copy(alpha = 0.22f)),
        elevation = CardDefaults.cardElevation(2.dp)
    ) {
        Column(Modifier.padding(14.dp)) {
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(label, fontSize = 12.sp, fontWeight = FontWeight.Medium, color = BankTextMuted)
                Box(
                    Modifier.size(30.dp).clip(RoundedCornerShape(8.dp)).background(color.copy(0.12f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(icon, null, tint = color, modifier = Modifier.size(17.dp))
                }
            }
            Spacer(Modifier.height(6.dp))
            Text(
                value,
                fontWeight = FontWeight.ExtraBold,
                fontSize = 19.sp,
                color = color,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                softWrap = false
            )
            Spacer(Modifier.height(2.dp))
            Text(subtitle, fontSize = 11.sp, color = BankTextMuted, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
private fun AccountPortfolioDonutCard(
    stats: OfficerBankStats,
    onJumpToAccounts: () -> Unit
) {
    data class Segment(val label: String, val count: Int, val value: Double, val color: Color)

    val segments = listOf(
        Segment("Thanh toán", stats.checkingCount, stats.checkingBalance, Color(0xFF3D5AFE)),
        Segment("Tiết kiệm", stats.savingCount, stats.savingBalance, BankGreen),
        Segment("Vay thế chấp", stats.mortgageCount, stats.totalLoanPrincipal, Color(0xFF7C3AED))
    )
    val totalValue = segments.sumOf { it.value }
    val useCountFallback = totalValue <= 0.0 && stats.totalAccounts > 0
    val denom = if (useCountFallback) stats.totalAccounts.toDouble() else totalValue

    Card(
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = Color.White),
        elevation = CardDefaults.cardElevation(2.dp),
        border = BorderStroke(1.dp, BankCardBorder)
    ) {
        Column(Modifier.padding(16.dp)) {
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Cơ cấu Tài khoản & Nguồn vốn", fontWeight = FontWeight.Bold, fontSize = 15.sp, color = BankBlueDark)
                TextButton(onClick = onJumpToAccounts, contentPadding = PaddingValues(horizontal = 6.dp)) {
                    Text("Quản lý", fontSize = 12.sp)
                    Spacer(Modifier.width(2.dp))
                    Icon(Icons.AutoMirrored.Filled.ArrowForward, null, modifier = Modifier.size(14.dp))
                }
            }
            Spacer(Modifier.height(10.dp))

            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(116.dp), contentAlignment = Alignment.Center) {
                    Canvas(Modifier.size(108.dp)) {
                        val strokeWidth = 20.dp.toPx()
                        val diameter = size.minDimension - strokeWidth
                        val topLeft = Offset(strokeWidth / 2f, strokeWidth / 2f)
                        val arcSize = Size(diameter, diameter)

                        if (denom <= 0.0) {
                            drawArc(
                                color = Color(0xFFE2E8F0),
                                startAngle = 0f,
                                sweepAngle = 360f,
                                useCenter = false,
                                topLeft = topLeft,
                                size = arcSize,
                                style = Stroke(width = strokeWidth)
                            )
                        } else {
                            var startAngle = -90f
                            segments.forEach { seg ->
                                val weight = if (useCountFallback) seg.count.toDouble() else seg.value
                                if (weight > 0.0) {
                                    val sweep = (weight / denom).toFloat() * 360f
                                    drawArc(
                                        color = seg.color,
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
                        }
                    }
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text("Tổng TK", fontSize = 10.sp, color = BankTextMuted)
                        Text("${stats.totalAccounts}", fontWeight = FontWeight.ExtraBold, fontSize = 16.sp, color = BankBlueDark)
                    }
                }

                Spacer(Modifier.width(14.dp))

                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    segments.forEach { seg ->
                        val weight = if (useCountFallback) seg.count.toDouble() else seg.value
                        val pct = if (denom > 0.0) (weight * 100.0 / denom).toInt() else 0
                        Row(
                            Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                                Box(Modifier.size(9.dp).clip(CircleShape).background(seg.color))
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    "${seg.label} (${seg.count}) • $pct%",
                                    fontSize = 11.sp,
                                    maxLines = 1,
                                    overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
                                )
                            }
                            Spacer(Modifier.width(6.dp))
                            Text(
                                BankingFormatters.formatShortVnd(seg.value),
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = BankBlueDark,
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

@Composable
private fun EkycCoverageCard(
    stats: OfficerBankStats,
    onJumpToUnverifiedCustomers: () -> Unit
) {
    val total = stats.totalCustomers.coerceAtLeast(1)
    val bioRatio = stats.biometricVerifiedCount.toFloat() / total

    Card(
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = Color.White),
        elevation = CardDefaults.cardElevation(2.dp),
        border = BorderStroke(1.dp, BankCardBorder)
    ) {
        Column(Modifier.padding(16.dp)) {
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.VerifiedUser, null, tint = BankGreen, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Tỷ lệ eKYC Sinh trắc học", fontWeight = FontWeight.Bold, fontSize = 15.sp, color = BankBlueDark)
                }
                if (stats.unverifiedEkycCount > 0 || stats.flagOnlyEkycCount > 0) {
                    TextButton(onClick = onJumpToUnverifiedCustomers, contentPadding = PaddingValues(horizontal = 6.dp)) {
                        Text("Hỗ trợ ngay", fontSize = 12.sp)
                    }
                }
            }
            Spacer(Modifier.height(10.dp))
            LinearProgressIndicator(
                progress = { if (stats.totalCustomers == 0) 0f else bioRatio },
                modifier = Modifier.fillMaxWidth().height(9.dp).clip(RoundedCornerShape(5.dp)),
                color = BankGreen,
                trackColor = Color(0xFFE2E8F0)
            )
            Spacer(Modifier.height(10.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                EkycPill("Đủ Deep AI", stats.biometricVerifiedCount, BankGreen, Modifier.weight(1f))
                EkycPill("Thiếu ảnh", stats.flagOnlyEkycCount, Color(0xFFF59E0B), Modifier.weight(1f))
                EkycPill("Chưa eKYC", stats.unverifiedEkycCount, BankRed, Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun EkycPill(label: String, count: Int, color: Color, modifier: Modifier = Modifier) {
    Surface(modifier = modifier, color = color.copy(alpha = 0.1f), shape = RoundedCornerShape(10.dp)) {
        Text(
            "$label: $count",
            fontSize = 10.5.sp,
            fontWeight = FontWeight.SemiBold,
            color = color,
            textAlign = TextAlign.Center,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 5.dp)
        )
    }
}

@Composable
private fun BankTransactionStatsCard(stats: OfficerBankStats) {
    val maxVolume = stats.txSummaries.maxOfOrNull { it.volume }?.coerceAtLeast(1.0) ?: 1.0

    Card(
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = Color.White),
        elevation = CardDefaults.cardElevation(2.dp),
        border = BorderStroke(1.dp, BankCardBorder)
    ) {
        Column(Modifier.padding(16.dp)) {
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(Modifier.weight(1f)) {
                    Text("Lưu lượng Giao dịch Hệ thống", fontWeight = FontWeight.Bold, fontSize = 15.sp, color = BankBlueDark)
                    Text("${stats.successfulTxCount} giao dịch thành công", fontSize = 11.sp, color = BankTextMuted)
                }
                Spacer(Modifier.width(8.dp))
                Text(
                    stats.totalTxVolume.toVnd(),
                    fontWeight = FontWeight.ExtraBold,
                    fontSize = 14.sp,
                    color = BankBlue,
                    maxLines = 1,
                    softWrap = false
                )
            }
            if (stats.totalTxVolume > 0.0) {
                Spacer(Modifier.height(3.dp))
                Text(
                    "Bằng chữ: ${stats.totalTxVolume.toVndWords()}",
                    fontSize = 11.sp,
                    color = BankTextMuted
                )
            }
            Spacer(Modifier.height(12.dp))
            stats.txSummaries.forEach { item ->
                val itemColor = Color(item.colorHex)
                val ratio = if (maxVolume > 0.0) (item.volume / maxVolume).toFloat().coerceIn(0f, 1f) else 0f
                val pct = if (stats.totalTxVolume > 0.0) (item.volume * 100.0 / stats.totalTxVolume).toInt() else 0
                Column(Modifier.padding(vertical = 4.dp)) {
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            "${item.label} (${item.count} • $pct%)",
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.Medium,
                            modifier = Modifier.weight(1f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            item.volume.toVnd(),
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = itemColor,
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                    Spacer(Modifier.height(4.dp))
                    LinearProgressIndicator(
                        progress = { ratio },
                        modifier = Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(3.dp)),
                        color = itemColor,
                        trackColor = Color(0xFFF1F5F9)
                    )
                }
            }
        }
    }
}
