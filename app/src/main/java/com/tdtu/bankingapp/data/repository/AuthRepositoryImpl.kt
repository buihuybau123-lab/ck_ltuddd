package com.tdtu.bankingapp.data.repository

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.Base64
import com.google.firebase.auth.EmailAuthProvider
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.SetOptions
import com.google.firebase.storage.FirebaseStorage
import com.tdtu.bankingapp.data.model.Account
import com.tdtu.bankingapp.data.model.AccountType
import com.tdtu.bankingapp.data.model.User
import com.tdtu.bankingapp.data.model.UserRole
import java.util.UUID
import com.tdtu.bankingapp.domain.repository.AuthRepository
import com.tdtu.bankingapp.util.BankingNotificationHelper
import com.tdtu.bankingapp.util.FaceVectorHelper
import com.tdtu.bankingapp.util.Result
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.tasks.await
import java.io.ByteArrayOutputStream
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class AuthRepositoryImpl @Inject constructor(
    private val auth: FirebaseAuth,
    private val firestore: FirebaseFirestore,
    private val storage: FirebaseStorage
) : AuthRepository {

    private val usersCollection = firestore.collection("users")

    override val currentUser: User?
        get() = null // Will be loaded from Firestore

    override fun isLoggedIn(): Boolean = auth.currentUser != null

    override suspend fun login(email: String, password: String): Result<User> {
        return try {
            val authResult = auth.signInWithEmailAndPassword(email, password).await()
            val uid = authResult.user?.uid ?: return Result.Error(Exception("Auth failed"))
            val userRes = getUserById(uid)
            if (userRes is Result.Error) {
                // Do not leave a FirebaseAuth session active if the Firestore profile is missing
                auth.signOut()
            }
            userRes
        } catch (e: Exception) {
            Result.Error(e)
        }
    }

    override suspend fun register(email: String, password: String, user: User): Result<User> {
        var createdAuthUser: com.google.firebase.auth.FirebaseUser? = null
        return try {
            val authResult = auth.createUserWithEmailAndPassword(email, password).await()
            createdAuthUser = authResult.user
            val uid = createdAuthUser?.uid ?: return Result.Error(Exception("Registration failed"))
            val newUser = User(user).apply { this.uid = uid }
            usersCollection.document(uid).set(newUser).await()

            // Auto-provision 1 default Checking account for every newly registered Customer
            if (newUser.toRole() == UserRole.CUSTOMER) {
                val accId = UUID.randomUUID().toString()
                val accNum = "0968${(100000000..999999999).random()}"
                val defaultAccount = Account().apply {
                    accountId = accId
                    userId = uid
                    accountNumber = accNum
                    type = AccountType.CHECKING.name
                    balance = 5_000_000.0
                }
                firestore.collection("accounts").document(accId).set(defaultAccount).await()
            }

            Result.Success(newUser)
        } catch (e: Exception) {
            // Rollback FirebaseAuth user if Firestore write fails so user is not left signed in
            try {
                createdAuthUser?.delete()?.await()
            } catch (_: Exception) {
                auth.signOut()
            }
            Result.Error(e)
        }
    }

    override suspend fun logout() {
        BankingNotificationHelper.clearHistory()
        auth.signOut()
    }

    override suspend fun getUserById(uid: String): Result<User> {
        return try {
            val doc = usersCollection.document(uid).get().await()
            val user = doc.toObject(User::class.java)
            if (user != null) Result.Success(user)
            else Result.Error(Exception("User not found"))
        } catch (e: Exception) {
            Result.Error(e)
        }
    }

    override suspend fun getAllCustomers(): Result<List<User>> {
        return try {
            val snap = usersCollection
                .whereEqualTo("role", UserRole.CUSTOMER.name)
                .get()
                .await()
            Result.Success(snap.toObjects(User::class.java))
        } catch (e: Exception) {
            Result.Error(e)
        }
    }

    override suspend fun updateUser(user: User): Result<Unit> {
        return try {
            usersCollection.document(user.uid).set(user).await()
            Result.Success(Unit)
        } catch (e: Exception) {
            Result.Error(e)
        }
    }

    override suspend fun uploadFaceImage(
        uid: String,
        imageBytes: ByteArray,
        faceVector: List<Double>
    ): Result<String> {
        return try {
            if (faceVector.isEmpty()) {
                return Result.Error(Exception("Không trích xuất được đặc trưng khuôn mặt hợp lệ"))
            }
            val url = try {
                val ref = storage.reference.child("ekyc/$uid/face.jpg")
                ref.putBytes(imageBytes).await()
                ref.downloadUrl.await().toString()
            } catch (_: Exception) {
                val bitmap = BitmapFactory.decodeByteArray(imageBytes, 0, imageBytes.size)
                    ?: throw Exception("Không thể đọc ảnh khuôn mặt")
                val cropped = FaceVectorHelper.centerCropSquare(bitmap, 240)
                val out = ByteArrayOutputStream()
                cropped.compress(Bitmap.CompressFormat.JPEG, 78, out)
                val base64 = Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP)
                "data:image/jpeg;base64,$base64"
            }
            val updates = mutableMapOf<String, Any>(
                "faceImageUrl" to url,
                "ekycVerified" to true,
                "faceVector" to faceVector
            )
            usersCollection.document(uid).set(updates, SetOptions.merge()).await()
            Result.Success(url)
        } catch (e: Exception) {
            Result.Error(e)
        }
    }

    override suspend fun saveSecuritySetup(
        uid: String,
        smartOtpPinHash: String
    ): Result<Unit> {
        return try {
            usersCollection.document(uid)
                .set(mapOf("smartOtpPinHash" to smartOtpPinHash), SetOptions.merge())
                .await()
            Result.Success(Unit)
        } catch (e: Exception) {
            Result.Error(e)
        }
    }

    override suspend fun updateFingerprintRegistration(
        uid: String,
        enabled: Boolean,
        publicKeyBase64: String
    ): Result<Unit> {
        return try {
            val updates = mapOf<String, Any>(
                "fingerprintEnabled" to enabled,
                "fingerprintRegisteredAt" to if (enabled) System.currentTimeMillis() else 0L,
                "fingerprintPublicKey" to if (enabled) publicKeyBase64 else ""
            )
            usersCollection.document(uid).set(updates, SetOptions.merge()).await()
            Result.Success(Unit)
        } catch (e: Exception) {
            Result.Error(e)
        }
    }

    override suspend fun changePassword(
        currentPassword: String,
        newPassword: String
    ): Result<Unit> {
        return try {
            val currentUser = auth.currentUser
                ?: return Result.Error(Exception("Phiên đăng nhập đã hết hạn"))
            val email = currentUser.email
                ?: return Result.Error(Exception("Không tìm thấy email tài khoản"))
            val credential = EmailAuthProvider.getCredential(email, currentPassword)
            currentUser.reauthenticate(credential).await()
            currentUser.updatePassword(newPassword).await()
            Result.Success(Unit)
        } catch (e: Exception) {
            Result.Error(e)
        }
    }

    override suspend fun verifyCurrentUserPassword(password: String): Result<Unit> {
        return try {
            val currentUser = auth.currentUser
                ?: return Result.Error(Exception("Phiên đăng nhập đã hết hạn"))
            val email = currentUser.email
                ?: return Result.Error(Exception("Không tìm thấy email tài khoản"))
            val credential = EmailAuthProvider.getCredential(email, password)
            currentUser.reauthenticate(credential).await()
            Result.Success(Unit)
        } catch (e: Exception) {
            Result.Error(Exception("Mật khẩu không đúng hoặc không thể xác thực: ${e.message}"))
        }
    }

    override fun getCurrentUserFlow(): Flow<User?> = callbackFlow {
        val uid = auth.currentUser?.uid
        if (uid == null) {
            trySend(null)
            close()
            return@callbackFlow
        }
        val listener = usersCollection.document(uid)
            .addSnapshotListener { snap, _ ->
                trySend(snap?.toObject(User::class.java))
            }
        awaitClose { listener.remove() }
    }
}
