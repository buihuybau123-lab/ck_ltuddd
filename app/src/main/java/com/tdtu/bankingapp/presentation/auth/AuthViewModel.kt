package com.tdtu.bankingapp.presentation.auth

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tdtu.bankingapp.data.model.User
import com.tdtu.bankingapp.data.model.UserRole
import com.tdtu.bankingapp.domain.repository.AuthRepository
import com.tdtu.bankingapp.util.BankingNotificationHelper
import com.tdtu.bankingapp.util.Result
import com.tdtu.bankingapp.util.SessionSecurityManager
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import javax.inject.Inject

data class AuthUiState(
    val isLoading: Boolean = false,
    val error: String? = null,
    val resetNotice: String? = null,
    val isSuccess: Boolean = false,
    val user: User? = null
)

@HiltViewModel
class AuthViewModel @Inject constructor(
    @ApplicationContext private val appContext: Context,
    private val authRepository: AuthRepository,
    private val sessionSecurityManager: SessionSecurityManager
) : ViewModel() {

    private val _uiState = MutableStateFlow(AuthUiState())
    val uiState: StateFlow<AuthUiState> = _uiState.asStateFlow()

    val sessionNotice: StateFlow<String?> = sessionSecurityManager.signOutNotice

    val currentUser = authRepository.getCurrentUserFlow()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    fun login(email: String, password: String) {
        val cleanEmail = email.trim()
        sessionSecurityManager.clearSignOutNotice()
        viewModelScope.launch {
            _uiState.value = AuthUiState(isLoading = true)
            when (val result = authRepository.login(cleanEmail, password)) {
                is Result.Success -> {
                    sessionSecurityManager.markSessionUnlocked()
                    _uiState.value = AuthUiState(isSuccess = true, user = result.data)
                }
                is Result.Error -> _uiState.value = AuthUiState(error = result.message)
                else -> {}
            }
        }
    }

    fun clearSessionNotice() {
        sessionSecurityManager.clearSignOutNotice()
    }

    fun sendPasswordReset(email: String) {
        val cleanEmail = email.trim()
        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(isLoading = true, error = null, resetNotice = null)
            when (val res = authRepository.sendPasswordResetEmail(cleanEmail)) {
                is Result.Success -> _uiState.value = _uiState.value.copy(
                    isLoading = false,
                    resetNotice = "Đã gửi email đặt lại mật khẩu tới $cleanEmail. Vui lòng kiểm tra hộp thư (kể cả Spam)."
                )
                is Result.Error -> _uiState.value = _uiState.value.copy(
                    isLoading = false,
                    error = res.message
                )
                else -> {}
            }
        }
    }

    fun clearResetNotice() {
        _uiState.value = _uiState.value.copy(resetNotice = null)
    }

    fun register(
        email: String, password: String,
        fullName: String, phone: String
    ) {
        val cleanEmail = email.trim()
        val cleanName = fullName.trim()
        val cleanPhone = phone.trim()
        viewModelScope.launch {
            _uiState.value = AuthUiState(isLoading = true)
            val user = User().apply {
                this.fullName = cleanName
                this.email = cleanEmail
                phoneNumber = cleanPhone
                role = UserRole.CUSTOMER.name
            }
            when (val result = authRepository.register(cleanEmail, password, user)) {
                is Result.Success -> _uiState.value = AuthUiState(isSuccess = true, user = result.data)
                is Result.Error -> _uiState.value = AuthUiState(error = result.message)
                else -> {}
            }
        }
    }

    fun uploadFaceImage(uid: String, imageBytes: ByteArray, faceVector: List<Double> = emptyList()) {
        viewModelScope.launch {
            _uiState.value = AuthUiState(isLoading = true)
            when (val result = authRepository.uploadFaceImage(uid, imageBytes, faceVector)) {
                is Result.Success -> {
                    BankingNotificationHelper.notifyOperationSuccess(
                        appContext,
                        "Xác thực khuôn mặt eKYC thành công",
                        "Đã lưu ảnh & dữ liệu sinh trắc học (${faceVector.size} điểm) vào hồ sơ bảo mật."
                    )
                    _uiState.value = AuthUiState(isSuccess = true)
                }
                is Result.Error -> _uiState.value = AuthUiState(error = result.message)
                else -> {}
            }
        }
    }

    fun logout() {
        viewModelScope.launch { authRepository.logout() }
    }

    fun clearError() {
        _uiState.value = _uiState.value.copy(error = null)
    }
}
