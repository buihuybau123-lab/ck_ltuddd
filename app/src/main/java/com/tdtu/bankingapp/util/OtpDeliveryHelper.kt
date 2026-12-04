package com.tdtu.bankingapp.util

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

object OtpDeliveryHelper {
    suspend fun deliverOtp(
        email: String,
        otpCode: String,
        amountText: String
    ): OtpDeliveryService.OtpDeliveryResult = withContext(Dispatchers.IO) {
        OtpDeliveryService.deliverOtpBlocking(
            email,
            otpCode,
            amountText
        )
    }
}
