package com.tdtu.bankingapp.domain.repository

import com.tdtu.bankingapp.data.model.User
import com.tdtu.bankingapp.util.Result
import kotlinx.coroutines.flow.Flow

interface AuthRepository {
    val currentUser: User?
    fun isLoggedIn(): Boolean
    suspend fun login(email: String, password: String): Result<User>
    suspend fun register(email: String, password: String, user: User): Result<User>
    suspend fun logout()
    suspend fun getUserById(uid: String): Result<User>
    suspend fun getAllCustomers(): Result<List<User>>
    suspend fun updateUser(user: User): Result<Unit>
    suspend fun uploadFaceImage(uid: String, imageBytes: ByteArray, faceVector: List<Double> = emptyList()): Result<String>
    suspend fun saveSecuritySetup(uid: String, smartOtpPinHash: String, smartOtpDeviceId: String = ""): Result<Unit>
    suspend fun recordSmartOtpPinFailure(uid: String, maxAttempts: Int = 5): Result<Pair<Int, Boolean>>
    suspend fun resetSmartOtpPinFailures(uid: String): Result<Unit>
    suspend fun updateFingerprintRegistration(uid: String, enabled: Boolean, publicKeyBase64: String = ""): Result<Unit>
    suspend fun changePassword(currentPassword: String, newPassword: String): Result<Unit>
    suspend fun verifyCurrentUserPassword(password: String): Result<Unit>
    suspend fun sendPasswordResetEmail(email: String): Result<Unit>
    suspend fun setCustomerActiveStatus(uid: String, active: Boolean): Result<Unit>
    fun getCurrentUserFlow(): Flow<User?>
}
