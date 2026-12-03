package com.tdtu.bankingapp.presentation.auth

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountBalance
import androidx.compose.material.icons.filled.Face
import androidx.compose.material.icons.filled.Fingerprint
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.fragment.app.FragmentActivity
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.google.firebase.auth.FirebaseAuth
import com.tdtu.bankingapp.data.model.User
import com.tdtu.bankingapp.data.model.UserRole
import com.tdtu.bankingapp.domain.repository.AuthRepository
import com.tdtu.bankingapp.presentation.theme.BankBlue
import com.tdtu.bankingapp.presentation.theme.BankBlueDark
import com.tdtu.bankingapp.presentation.theme.BankGold
import com.tdtu.bankingapp.presentation.theme.BankGreen
import com.tdtu.bankingapp.presentation.theme.BankRed
import com.tdtu.bankingapp.util.BiometricHelper
import com.tdtu.bankingapp.util.FaceVectorHelper
import com.tdtu.bankingapp.util.Result
import com.tdtu.bankingapp.util.SessionSecurityManager
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

sealed class SessionState {
    object Checking : SessionState()
    object Unauthenticated : SessionState()
    data class RequireUnlock(val user: User) : SessionState()
}

@HiltViewModel
class SessionViewModel @Inject constructor(
    private val auth: FirebaseAuth,
    private val authRepository: AuthRepository,
    private val sessionSecurityManager: SessionSecurityManager
) : ViewModel() {

    private val _state = MutableStateFlow<SessionState>(SessionState.Checking)
    val state: StateFlow<SessionState> = _state.asStateFlow()

    private val _isVerifyingPassword = MutableStateFlow(false)
    val isVerifyingPassword: StateFlow<Boolean> = _isVerifyingPassword.asStateFlow()

    private val _passwordError = MutableStateFlow<String?>(null)
    val passwordError: StateFlow<String?> = _passwordError.asStateFlow()

    init {
        verifySession()
    }

    private fun verifySession() {
        viewModelScope.launch {
            val uid = auth.currentUser?.uid
            if (uid == null) {
                _state.value = SessionState.Unauthenticated
                return@launch
            }
            if (sessionSecurityManager.checkOfflineSessionExpired(uid)) {
                authRepository.logout()
                _state.value = SessionState.Unauthenticated
                return@launch
            }
            when (val res = authRepository.getUserById(uid)) {
                is Result.Success -> {
                    if (!res.data.isActive) {
                        authRepository.logout()
                        _state.value = SessionState.Unauthenticated
                    } else {
                        _state.value = SessionState.RequireUnlock(res.data)
                    }
                }
                is Result.Error -> {
                    authRepository.logout()
                    _state.value = SessionState.Unauthenticated
                }
                else -> {}
            }
        }
    }

    fun unlockWithPassword(password: String, onSuccess: () -> Unit) {
        if (password.isBlank()) {
            _passwordError.value = "Vui lòng nhập mật khẩu"
            return
        }
        viewModelScope.launch {
            _isVerifyingPassword.value = true
            _passwordError.value = null
            when (val res = authRepository.verifyCurrentUserPassword(password)) {
                is Result.Success -> onSuccess()
                is Result.Error -> _passwordError.value = res.message
                else -> {}
            }
            _isVerifyingPassword.value = false
        }
    }

    fun clearPasswordError() {
        _passwordError.value = null
    }

    fun signOutAndGoToLogin() {
        viewModelScope.launch {
            authRepository.logout()
            _state.value = SessionState.Unauthenticated
        }
    }

    fun markUnlocked() {
        sessionSecurityManager.markSessionUnlocked()
    }

    fun checkExpiredAndLogoutIfNeeded(): Boolean {
        val uid = auth.currentUser?.uid ?: return false
        if (sessionSecurityManager.checkOfflineSessionExpired(uid)) {
            signOutAndGoToLogin()
            return true
        }
        return false
    }
}

@Composable
fun SessionCheckScreen(
    lockedByTimeout: Boolean = false,
    onGoToLogin: () -> Unit,
    onUnlocked: (isOfficer: Boolean) -> Unit,
    viewModel: SessionViewModel = hiltViewModel()
) {
    val state by viewModel.state.collectAsState()
    val isVerifyingPassword by viewModel.isVerifyingPassword.collectAsState()
    val passwordError by viewModel.passwordError.collectAsState()
    val context = LocalContext.current

    var errorMsg by remember { mutableStateOf<String?>(null) }
    var showFaceUnlock by remember { mutableStateOf(false) }
    var showPasswordDialog by remember { mutableStateOf(false) }
    var passwordInput by remember { mutableStateOf("") }
    var showPasswordPlain by remember { mutableStateOf(false) }

    fun completeUnlock(isOfficer: Boolean) {
        if (!viewModel.checkExpiredAndLogoutIfNeeded()) {
            viewModel.markUnlocked()
            onUnlocked(isOfficer)
        }
    }

    LaunchedEffect(state) {
        when (val s = state) {
            is SessionState.Unauthenticated -> onGoToLogin()
            is SessionState.RequireUnlock -> {
                val hasDeepFace = s.user.isEkycVerified && FaceVectorHelper.hasDeepProfile(s.user.faceVector)
                // Skip prompt on cold start only if not locked by timeout and no biometrics are registered
                if (!lockedByTimeout && !s.user.isFingerprintEnabled && !hasDeepFace) {
                    completeUnlock(s.user.toRole() == UserRole.OFFICER)
                }
            }
            else -> {}
        }
    }

    val currentUser = (state as? SessionState.RequireUnlock)?.user
    if (showFaceUnlock && currentUser != null) {
        FaceVerifyDialog(
            enrolledVector = currentUser.faceVector,
            expectedCustomerName = currentUser.fullName,
            onVerified = {
                showFaceUnlock = false
                completeUnlock(currentUser.toRole() == UserRole.OFFICER)
            },
            onDismiss = { showFaceUnlock = false }
        )
    }

    if (showPasswordDialog && currentUser != null) {
        AlertDialog(
            onDismissRequest = { if (!isVerifyingPassword) showPasswordDialog = false },
            title = { Text("Mở khóa bằng Mật khẩu", fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        "Tài khoản: ${currentUser.email}",
                        fontSize = 12.sp,
                        color = BankBlue
                    )
                    OutlinedTextField(
                        value = passwordInput,
                        onValueChange = {
                            passwordInput = it
                            viewModel.clearPasswordError()
                        },
                        label = { Text("Nhập mật khẩu") },
                        singleLine = true,
                        visualTransformation = if (showPasswordPlain) VisualTransformation.None else PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                        trailingIcon = {
                            IconButton(onClick = { showPasswordPlain = !showPasswordPlain }) {
                                Icon(
                                    if (showPasswordPlain) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                                    null
                                )
                            }
                        },
                        modifier = Modifier.fillMaxWidth()
                    )
                    passwordError?.let {
                        Text(it, color = BankRed, fontSize = 12.sp)
                    }
                }
            },
            confirmButton = {
                Button(
                    enabled = !isVerifyingPassword && passwordInput.isNotBlank(),
                    onClick = {
                        viewModel.unlockWithPassword(passwordInput) {
                            showPasswordDialog = false
                            completeUnlock(currentUser.toRole() == UserRole.OFFICER)
                        }
                    }
                ) {
                    if (isVerifyingPassword) {
                        CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp, color = Color.White)
                    } else {
                        Text("Đăng nhập vào app")
                    }
                }
            },
            dismissButton = {
                TextButton(
                    enabled = !isVerifyingPassword,
                    onClick = { showPasswordDialog = false }
                ) { Text("Hủy") }
            }
        )
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Brush.verticalGradient(listOf(BankBlue, BankBlueDark)))
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(24.dp),
        contentAlignment = Alignment.Center
    ) {
        when (val s = state) {
            is SessionState.Checking, is SessionState.Unauthenticated -> {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(Icons.Default.AccountBalance, null, tint = BankGold, modifier = Modifier.size(72.dp))
                    Spacer(Modifier.height(16.dp))
                    CircularProgressIndicator(color = BankGold)
                    Spacer(Modifier.height(12.dp))
                    Text("Đang kiểm tra phiên đăng nhập...", color = Color.White.copy(0.8f))
                }
            }
            is SessionState.RequireUnlock -> {
                val hasFace12 = s.user.isEkycVerified && FaceVectorHelper.hasDeepProfile(s.user.faceVector)
                val fpHardwareOk = BiometricHelper.isFingerprintHardwareAvailable(context)

                Column(
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    Icon(
                        when {
                            hasFace12 -> Icons.Default.Face
                            s.user.isFingerprintEnabled -> Icons.Default.Fingerprint
                            else -> Icons.Default.Lock
                        },
                        null, tint = BankGold, modifier = Modifier.size(64.dp)
                    )
                    Spacer(Modifier.height(14.dp))
                    Text(
                        "Xin chào, ${s.user.fullName}",
                        fontSize = 22.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color.White,
                        textAlign = TextAlign.Center
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        "Chọn phương thức bạn muốn để mở khóa TDTU Banking\n(không bắt buộc chỉ dùng vân tay — có thể dùng Khuôn mặt hoặc Mật khẩu).",
                        fontSize = 13.sp,
                        color = Color.White.copy(0.78f),
                        textAlign = TextAlign.Center
                    )

                    if (lockedByTimeout) {
                        Spacer(Modifier.height(10.dp))
                        Surface(
                            color = BankGold.copy(alpha = 0.2f),
                            shape = RoundedCornerShape(10.dp)
                        ) {
                            Text(
                                "Phiên làm việc đã tạm khóa để bảo mật sau khi rời ứng dụng. Quá 10 phút không hoạt động sẽ tự đăng xuất.",
                                color = BankGold,
                                fontSize = 11.sp,
                                textAlign = TextAlign.Center,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp)
                            )
                        }
                    }

                    errorMsg?.let {
                        Spacer(Modifier.height(12.dp))
                        Surface(
                            color = Color(0xCC7F1D1D),
                            shape = RoundedCornerShape(10.dp)
                        ) {
                            Text(
                                it,
                                color = Color(0xFFFCA5A5),
                                fontSize = 12.sp,
                                textAlign = TextAlign.Center,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                            )
                        }
                    }

                    Spacer(Modifier.height(24.dp))

                    if (hasFace12) {
                        Button(
                            onClick = {
                                errorMsg = null
                                showFaceUnlock = true
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = BankGreen),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.fillMaxWidth().height(50.dp)
                        ) {
                            Icon(Icons.Default.Face, null, tint = Color.White)
                            Spacer(Modifier.width(8.dp))
                            Text("Quét khuôn mặt để mở khóa", color = Color.White, fontWeight = FontWeight.Bold)
                        }
                        Spacer(Modifier.height(10.dp))
                    }

                    if (s.user.isFingerprintEnabled && fpHardwareOk) {
                        Button(
                            onClick = {
                                errorMsg = null
                                val activity = context as? FragmentActivity ?: return@Button
                                BiometricHelper.authenticateUserFingerprint(
                                    activity,
                                    s.user.uid,
                                    s.user.fingerprintPublicKey,
                                    "Mở khóa bằng Vân tay",
                                    "Quét đúng vân tay đã đăng ký hoặc bấm Dùng mật khẩu",
                                    "Dùng mật khẩu",
                                    { completeUnlock(s.user.toRole() == UserRole.OFFICER) },
                                    { err ->
                                        if (err.contains("mật khẩu", ignoreCase = true) ||
                                            err.contains("hủy", ignoreCase = true) ||
                                            err.contains("cancel", ignoreCase = true)
                                        ) {
                                            errorMsg = null
                                            passwordInput = ""
                                            viewModel.clearPasswordError()
                                            showPasswordDialog = true
                                        } else {
                                            errorMsg = err
                                        }
                                    }
                                )
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = BankGold),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.fillMaxWidth().height(50.dp)
                        ) {
                            Icon(Icons.Default.Fingerprint, null, tint = BankBlueDark)
                            Spacer(Modifier.width(8.dp))
                            Text("Mở khóa bằng Vân tay", color = BankBlueDark, fontWeight = FontWeight.Bold)
                        }
                        Spacer(Modifier.height(10.dp))
                    }

                    Button(
                        onClick = {
                            errorMsg = null
                            passwordInput = ""
                            viewModel.clearPasswordError()
                            showPasswordDialog = true
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = Color.White),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth().height(50.dp)
                    ) {
                        Icon(Icons.Default.Lock, null, tint = BankBlue)
                        Spacer(Modifier.width(8.dp))
                        Text("Đăng nhập / Mở khóa bằng Mật khẩu", color = BankBlue, fontWeight = FontWeight.Bold)
                    }

                    if (BiometricHelper.canAuthenticate(context) && !s.user.isFingerprintEnabled) {
                        Spacer(Modifier.height(10.dp))
                        OutlinedButton(
                            onClick = {
                                val activity = context as? FragmentActivity ?: return@OutlinedButton
                                BiometricHelper.authenticate(
                                    activity,
                                    "Mở khóa TDTU Banking",
                                    "Xác thực thiết bị để tiếp tục",
                                    { completeUnlock(s.user.toRole() == UserRole.OFFICER) },
                                    { err -> errorMsg = err }
                                )
                            },
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.fillMaxWidth().height(48.dp)
                        ) {
                            Icon(Icons.Default.Lock, null, tint = Color.White)
                            Spacer(Modifier.width(8.dp))
                            Text("Mở khóa bằng PIN / Khóa thiết bị", color = Color.White)
                        }
                    }

                    Spacer(Modifier.height(12.dp))
                    TextButton(onClick = { viewModel.signOutAndGoToLogin() }) {
                        Text("Chuyển / Đăng nhập tài khoản khác", color = Color.White.copy(0.8f))
                    }
                }
            }
        }
    }
}
