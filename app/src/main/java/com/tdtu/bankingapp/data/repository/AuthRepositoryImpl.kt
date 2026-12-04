package com.tdtu.bankingapp.data.repository

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.Base64
import com.google.firebase.auth.EmailAuthProvider
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseAuthException
import com.google.firebase.auth.FirebaseAuthUserCollisionException
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.SetOptions
import com.google.firebase.storage.FirebaseStorage
import com.tdtu.bankingapp.data.model.User
import com.tdtu.bankingapp.data.model.UserRole
import com.tdtu.bankingapp.domain.repository.AuthRepository
import com.tdtu.bankingapp.util.BankingNotificationHelper
import com.tdtu.bankingapp.util.FaceVectorHelper
import com.tdtu.bankingapp.util.Result
import com.tdtu.bankingapp.util.SessionTimeoutHelper
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.tasks.await
import java.io.ByteArrayOutputStream
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class AuthRepositoryImpl @Inject constructor(
    @ApplicationContext private val appContext: Context,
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
            val uid = authResult.user?.uid ?: return Result.Error(Exception("Đăng nhập thất bại"))
            val userRes = getUserById(uid)
            if (userRes is Result.Error) {
                // Do not leave a FirebaseAuth session active if the Firestore profile is missing
                auth.signOut()
                return userRes
            }
            val loadedUser = (userRes as Result.Success).data
            if (!loadedUser.isActive) {
                auth.signOut()
                return Result.Error(Exception("Tài khoản đã bị khóa. Vui lòng liên hệ nhân viên ngân hàng."))
            }
            BankingNotificationHelper.bindUserSession(appContext, uid)
            SessionTimeoutHelper.recordActiveWallTime(appContext, uid, System.currentTimeMillis())
            Result.Success(loadedUser)
        } catch (e: FirebaseAuthException) {
            val msg = when (e.errorCode) {
                "ERROR_USER_DISABLED" -> "Tài khoản này đã bị khóa trên hệ thống. Vui lòng liên hệ nhân viên ngân hàng."
                "ERROR_USER_NOT_FOUND" -> "Tài khoản không tồn tại."
                "ERROR_WRONG_PASSWORD", "ERROR_INVALID_CREDENTIAL" -> "Email hoặc mật khẩu không chính xác."
                "ERROR_INVALID_EMAIL" -> "Định dạng email không hợp lệ."
                else -> e.message ?: "Đăng nhập thất bại"
            }
            Result.Error(Exception(msg, e))
        } catch (e: Exception) {
            Result.Error(e)
        }
    }

    override suspend fun register(email: String, password: String, user: User): Result<User> {
        var createdAuthUser: com.google.firebase.auth.FirebaseUser? = null
        return try {
            val authResult = auth.createUserWithEmailAndPassword(email, password).await()
            createdAuthUser = authResult.user
            val uid = createdAuthUser?.uid ?: return Result.Error(Exception("Đăng ký thất bại"))
            val newUser = User(user).apply {
                this.uid = uid
                this.isActive = true
            }
            usersCollection.document(uid).set(newUser).await()

            BankingNotificationHelper.bindUserSession(appContext, uid)
            SessionTimeoutHelper.recordActiveWallTime(appContext, uid, System.currentTimeMillis())
            Result.Success(newUser)
        } catch (e: FirebaseAuthUserCollisionException) {
            Result.Error(
                Exception(
                    "Email này đã tồn tại trên hệ thống (hoặc tài khoản cũ đang bị khóa trong Firebase Auth — cần xóa hẳn user đó trong Authentication nếu muốn dùng lại email này).",
                    e
                )
            )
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
        val uid = auth.currentUser?.uid
        SessionTimeoutHelper.clearActiveWallTime(appContext, uid)
        BankingNotificationHelper.onUserLogout()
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
        smartOtpPinHash: String,
        smartOtpDeviceId: String
    ): Result<Unit> {
        return try {
            usersCollection.document(uid)
                .set(
                    mapOf(
                        "smartOtpPinHash" to smartOtpPinHash,
                        "smartOtpDeviceId" to smartOtpDeviceId,
                        "smartOtpFailedAttempts" to 0,
                        "smartOtpLocked" to false
                    ),
                    SetOptions.merge()
                )
                .await()
            Result.Success(Unit)
        } catch (e: Exception) {
            Result.Error(e)
        }
    }

    override suspend fun recordSmartOtpPinFailure(
        uid: String,
        maxAttempts: Int
    ): Result<Pair<Int, Boolean>> {
        return try {
            val docRef = usersCollection.document(uid)
            val outcome = firestore.runTransaction { tx ->
                val snap = tx.get(docRef)
                val current = (snap.getLong("smartOtpFailedAttempts") ?: 0L).toInt()
                val next = current + 1
                val locked = next >= maxAttempts
                tx.set(
                    docRef,
                    mapOf(
                        "smartOtpFailedAttempts" to next,
                        "smartOtpLocked" to locked
                    ),
                    SetOptions.merge()
                )
                next to locked
            }.await()
            Result.Success(outcome)
        } catch (e: Exception) {
            Result.Error(e)
        }
    }

    override suspend fun resetSmartOtpPinFailures(uid: String): Result<Unit> {
        return try {
            usersCollection.document(uid)
                .set(
                    mapOf(
                        "smartOtpFailedAttempts" to 0,
                        "smartOtpLocked" to false
                    ),
                    SetOptions.merge()
                )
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

    override suspend fun sendPasswordResetEmail(email: String): Result<Unit> {
        return try {
            val clean = email.trim()
            if (clean.isEmpty() || !clean.contains("@")) {
                return Result.Error(Exception("Vui lòng nhập địa chỉ email hợp lệ"))
            }
            auth.sendPasswordResetEmail(clean).await()
            Result.Success(Unit)
        } catch (e: Exception) {
            Result.Error(Exception("Không gửi được email đặt lại mật khẩu: ${e.message}", e))
        }
    }

    override suspend fun setCustomerActiveStatus(uid: String, active: Boolean): Result<Unit> {
        return try {
            usersCollection.document(uid)
                .set(mapOf("active" to active), SetOptions.merge())
                .await()
            Result.Success(Unit)
        } catch (e: Exception) {
            Result.Error(e)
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
