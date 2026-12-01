package com.tdtu.bankingapp.presentation.auth

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountBalance
import androidx.compose.material.icons.filled.Fingerprint
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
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
import com.tdtu.bankingapp.util.BiometricHelper
import com.tdtu.bankingapp.util.Result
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
    private val authRepository: AuthRepository
) : ViewModel() {

    private val _state = MutableStateFlow<SessionState>(SessionState.Checking)
    val state: StateFlow<SessionState> = _state.asStateFlow()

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
            when (val res = authRepository.getUserById(uid)) {
                is Result.Success -> _state.value = SessionState.RequireUnlock(res.data)
                is Result.Error -> {
                    authRepository.logout()
                    _state.value = SessionState.Unauthenticated
                }
                else -> {}
            }
        }
    }

    fun signOutAndGoToLogin() {
        viewModelScope.launch {
            authRepository.logout()
            _state.value = SessionState.Unauthenticated
        }
    }
}

@Composable
fun SessionCheckScreen(
    onGoToLogin: () -> Unit,
    onUnlocked: (isOfficer: Boolean) -> Unit,
    viewModel: SessionViewModel = hiltViewModel()
) {
    val state by viewModel.state.collectAsState()
    val context = LocalContext.current
    var errorMsg by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(state) {
        when (val s = state) {
            is SessionState.Unauthenticated -> onGoToLogin()
            is SessionState.RequireUnlock -> {
                val activity = context as? FragmentActivity
                if (activity != null && s.user.isFingerprintEnabled &&
                    BiometricHelper.isFingerprintHardwareAvailable(context)
                ) {
                    BiometricHelper.authenticateFingerprint(
                        activity,
                        "Mở khóa bằng Vân tay",
                        "Xin chào ${s.user.fullName}, quét vân tay đã đăng ký để tiếp tục",
                        "Dùng mật khẩu",
                        { onUnlocked(s.user.toRole() == UserRole.OFFICER) },
                        { err -> errorMsg = err }
                    )
                } else if (!s.user.isFingerprintEnabled) {
                    // User has not registered fingerprint quick-unlock yet
                    onUnlocked(s.user.toRole() == UserRole.OFFICER)
                }
            }
            else -> {}
        }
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
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    Icon(
                        if (s.user.isFingerprintEnabled) Icons.Default.Fingerprint else Icons.Default.Lock,
                        null, tint = BankGold, modifier = Modifier.size(64.dp)
                    )
                    Spacer(Modifier.height(16.dp))
                    Text(
                        "Xin chào, ${s.user.fullName}",
                        fontSize = 22.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color.White
                    )
                    Spacer(Modifier.height(8.dp))
                    Text(
                        if (s.user.isFingerprintEnabled) {
                            "Xác thực Vân tay đã đăng ký hoặc đăng nhập lại để mở khóa TDTU Banking."
                        } else {
                            "Bạn có thể đăng ký mở khóa bằng Vân tay trong mục Hồ sơ."
                        },
                        fontSize = 14.sp,
                        color = Color.White.copy(0.75f),
                        textAlign = TextAlign.Center
                    )

                    errorMsg?.let {
                        Spacer(Modifier.height(12.dp))
                        Text(it, color = Color(0xFFFF8A80), fontSize = 13.sp, textAlign = TextAlign.Center)
                    }

                    Spacer(Modifier.height(28.dp))

                    if (s.user.isFingerprintEnabled && BiometricHelper.isFingerprintHardwareAvailable(context)) {
                        Button(
                            onClick = {
                                val activity = context as? FragmentActivity ?: return@Button
                                BiometricHelper.authenticateFingerprint(
                                    activity,
                                    "Mở khóa bằng Vân tay",
                                    "Quét vân tay đã đăng ký",
                                    "Dùng mật khẩu",
                                    { onUnlocked(s.user.toRole() == UserRole.OFFICER) },
                                    { err -> errorMsg = err }
                                )
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = BankGold),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.fillMaxWidth().height(50.dp)
                        ) {
                            Icon(Icons.Default.Fingerprint, null, tint = BankBlue)
                            Spacer(Modifier.width(8.dp))
                            Text("Mở khóa bằng Vân tay", color = BankBlue, fontWeight = FontWeight.Bold)
                        }
                        Spacer(Modifier.height(12.dp))
                    } else if (BiometricHelper.canAuthenticate(context)) {
                        Button(
                            onClick = {
                                val activity = context as? FragmentActivity ?: return@Button
                                BiometricHelper.authenticate(
                                    activity,
                                    "Mở khóa TDTU Banking",
                                    "Xác thực thiết bị để tiếp tục",
                                    { onUnlocked(s.user.toRole() == UserRole.OFFICER) },
                                    { err -> errorMsg = err }
                                )
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = BankGold),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.fillMaxWidth().height(50.dp)
                        ) {
                            Icon(Icons.Default.Lock, null, tint = BankBlue)
                            Spacer(Modifier.width(8.dp))
                            Text("Mở khóa bằng mật khẩu thiết bị", color = BankBlue, fontWeight = FontWeight.Bold)
                        }
                        Spacer(Modifier.height(12.dp))
                    }

                    OutlinedButton(
                        onClick = { viewModel.signOutAndGoToLogin() },
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth().height(50.dp)
                    ) {
                        Text("Đăng nhập bằng mật khẩu", color = Color.White)
                    }
                }
            }
        }
    }
}
