package com.tdtu.bankingapp.util

/** Wrapper để xử lý kết quả từ Repository một cách an toàn */
sealed class Result<out T> {
    data class Success<out T>(val data: T) : Result<T>()
    data class Error(val exception: Exception, val message: String = exception.message ?: "Unknown error") : Result<Nothing>()
    object Loading : Result<Nothing>()
}

/** Extension functions */
fun <T> Result<T>.isSuccess() = this is Result.Success
fun <T> Result<T>.isError() = this is Result.Error
fun <T> Result<T>.getOrNull() = if (this is Result.Success) data else null

/** Format currency VND */
fun Double.toVnd(): String = BankingFormatters.formatVnd(this)

/** Format VND currency amount in Vietnamese words */
fun Double.toVndWords(): String = BankingFormatters.amountToVietnameseWords(this)

/** Mask account number: show only last 4 digits */
fun String.maskAccountNumber(): String = BankingFormatters.maskAccountNumber(this)

/** Generate random OTP */
fun generateOtp(): String = BankingFormatters.generateOtp()
