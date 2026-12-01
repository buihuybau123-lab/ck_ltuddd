package com.tdtu.bankingapp.presentation.theme

import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

// ── Premium Fintech Brand Palette ──
val BankBlue = Color(0xFF14216B)
val BankBlueDark = Color(0xFF0A1142)
val BankBlueLight = Color(0xFF2B3E9E)
val BankAccentBlue = Color(0xFF3D5AFE)
val BankGold = Color(0xFFF5B400)
val BankGoldSoft = Color(0xFFFFF4D6)
val BankGreen = Color(0xFF10B981)
val BankRed = Color(0xFFEF4444)
val BankGray = Color(0xFFF4F6FB)
val BankCardBorder = Color(0xFFE5E9F2)
val BankTextMuted = Color(0xFF64748B)

private val LightColorScheme = lightColorScheme(
    primary = BankBlue,
    onPrimary = Color.White,
    primaryContainer = BankBlueLight,
    secondary = BankGold,
    onSecondary = BankBlueDark,
    background = BankGray,
    surface = Color.White,
    surfaceVariant = Color(0xFFEDF1FA),
    error = BankRed,
    onBackground = Color(0xFF0F172A),
    onSurface = Color(0xFF0F172A),
    onSurfaceVariant = BankTextMuted,
    outline = BankCardBorder
)

private val BankingTypography = Typography(
    headlineMedium = TextStyle(fontWeight = FontWeight.Bold, fontSize = 24.sp, letterSpacing = (-0.5).sp),
    titleLarge = TextStyle(fontWeight = FontWeight.Bold, fontSize = 20.sp, letterSpacing = (-0.2).sp),
    titleMedium = TextStyle(fontWeight = FontWeight.SemiBold, fontSize = 16.sp),
    bodyMedium = TextStyle(fontSize = 14.sp, lineHeight = 20.sp),
    labelMedium = TextStyle(fontWeight = FontWeight.Medium, fontSize = 12.sp)
)

@Composable
fun BankingAppTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = LightColorScheme,
        typography = BankingTypography,
        content = content
    )
}
