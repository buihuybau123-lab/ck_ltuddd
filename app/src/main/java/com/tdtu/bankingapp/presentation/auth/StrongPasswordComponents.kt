package com.tdtu.bankingapp.presentation.auth

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.RadioButtonUnchecked
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.tdtu.bankingapp.presentation.theme.BankGreen
import com.tdtu.bankingapp.presentation.theme.BankRed
import com.tdtu.bankingapp.presentation.theme.BankTextMuted
import com.tdtu.bankingapp.util.PasswordStrengthHelper

@Composable
fun StrongPasswordMeter(
    password: String,
    modifier: Modifier = Modifier
) {
    val result = PasswordStrengthHelper.evaluate(password)
    val barColor = when {
        result.score <= 2 -> BankRed
        result.score <= 4 -> Color(0xFFF59E0B)
        else -> BankGreen
    }

    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("Độ mạnh mật khẩu", fontSize = 11.sp, color = BankTextMuted)
            Text(
                result.levelLabel,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                color = if (password.isEmpty()) BankTextMuted else barColor
            )
        }
        LinearProgressIndicator(
            progress = { result.progress },
            modifier = Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(3.dp)),
            color = barColor,
            trackColor = Color(0xFFE2E8F0)
        )
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                CriteriaItem("≥ 8 ký tự", result.hasMinLength())
                CriteriaItem("Chữ hoa (A-Z)", result.hasUppercase())
                CriteriaItem("Chữ thường (a-z)", result.hasLowercase())
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                CriteriaItem("Chữ số (0-9)", result.hasDigit())
                CriteriaItem("Ký tự đặc biệt (@#$!)", result.hasSpecialChar())
            }
        }
    }
}

@Composable
private fun CriteriaItem(label: String, met: Boolean) {
    val tint = if (met) BankGreen else BankTextMuted
    Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(
            if (met) Icons.Default.CheckCircle else Icons.Default.RadioButtonUnchecked,
            contentDescription = null,
            tint = tint,
            modifier = Modifier.size(13.dp)
        )
        Spacer(Modifier.width(4.dp))
        Text(label, fontSize = 11.sp, color = tint, fontWeight = if (met) FontWeight.Medium else FontWeight.Normal)
    }
}
