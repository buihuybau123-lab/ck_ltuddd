package com.tdtu.bankingapp.util

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

object OtpDeliveryHelper {
    suspend fun deliverOtp(
        context: Context,
        email: String,
        otpCode: String,
        amountText: String,
        allowDeviceNotification: Boolean = true
    ): OtpDeliveryService.OtpDeliveryResult = withContext(Dispatchers.IO) {
        OtpDeliveryService.deliverOtpBlocking(
            context,
            email,
            otpCode,
            amountText,
            allowDeviceNotification
        )
    }
}
