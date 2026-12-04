package com.tdtu.bankingapp.presentation.home

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.fragment.app.FragmentActivity
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import coil.compose.AsyncImage
import com.tdtu.bankingapp.data.model.User
import com.tdtu.bankingapp.domain.repository.AuthRepository
import com.tdtu.bankingapp.presentation.auth.FaceVerifyDialog
import com.tdtu.bankingapp.presentation.auth.StrongPasswordMeter
import com.tdtu.bankingapp.presentation.theme.*
import com.tdtu.bankingapp.util.*
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import android.content.Context
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.*
import javax.inject.Inject

@HiltViewModel
class ProfileViewModel @Inject constructor(
    @ApplicationContext private val appContext: Context,
    private val authRepository: AuthRepository
) : ViewModel() {

    val currentUser: StateFlow<User?> = authRepository.getCurrentUserFlow()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    private val _statusMessage = MutableStateFlow<String?>(null)
    val statusMessage: StateFlow<String?> = _statusMessage.asStateFlow()

    private val _errorMessage = MutableStateFlow<String?>(null)
    val errorMessage: StateFlow<String?> = _errorMessage.asStateFlow()

    private val _isSaving = MutableStateFlow(false)
    val isSaving: StateFlow<Boolean> = _isSaving.asStateFlow()

    fun updateProfile(user: User) {
        val current = currentUser.value
        if (current != null && current.isEkycVerified && !current.nationalId.isNullOrBlank()
            && user.nationalId != current.nationalId) {
            _errorMessage.value = "CCCD/CMND đã định danh eKYC, vui lòng liên hệ Nhân viên ngân hàng nếu cần chỉnh sửa."
            return
        }
        val err = TransactionAnalyticsHelper.validateCustomerProfile(
            user.fullName,
            user.phoneNumber,
            user.nationalId
        )
        if (err != null) {
            _errorMessage.value = err
            return
        }
        viewModelScope.launch {
            _isSaving.value = true
            _errorMessage.value = null
            when (val res = authRepository.updateUser(user)) {
                is Result.Success -> {
                    _statusMessage.value = "Cập nhật thông tin thành công!"
                    BankingNotificationHelper.notifyOperationSuccess(
                        appContext,
                        "Cập nhật hồ sơ thành công",
                        "Đã lưu thông tin cá nhân mới cho ${user.fullName}."
                    )
                }
                is Result.Error -> _errorMessage.value = "Lỗi: ${res.message}"
                else -> {}
            }
            _isSaving.value = false
        }
    }

    fun recordSmartOtpFailure(user: User, onOutcome: (Int, Boolean) -> Unit) {
        viewModelScope.launch {
            when (val res = authRepository.recordSmartOtpPinFailure(user.uid, SecurityCryptoHelper.MAX_PIN_ATTEMPTS)) {
                is Result.Success -> onOutcome(res.data.first, res.data.second)
                else -> onOutcome(user.smartOtpFailedAttempts + 1, false)
            }
        }
    }

    fun saveSmartOtpPin(
        user: User,
        newPin: String,
        currentPin: String? = null,
        isChangeFlow: Boolean = false,
        onSuccess: () -> Unit = {}
    ) {
        val formatErr = SecurityCryptoHelper.validateSmartOtpPinFormat(
            newPin,
            if (isChangeFlow) currentPin else null
        )
        if (formatErr != null) {
            _errorMessage.value = formatErr
            return
        }
        if (isChangeFlow && !SecurityCryptoHelper.verifyTransactionPin(
                user.uid,
                currentPin.orEmpty(),
                user.smartOtpPinHash
            )
        ) {
            _errorMessage.value = "Mã PIN SmartOTP hiện tại không đúng"
            return
        }
        viewModelScope.launch {
            _isSaving.value = true
            _errorMessage.value = null
            val creds = SecurityCryptoHelper.enrollLocalSmartOtpDevice(appContext, user.uid)
            val hash = SecurityCryptoHelper.hashTransactionPin(user.uid, newPin)
            when (val res = authRepository.saveSecuritySetup(user.uid, hash, creds.deviceId)) {
                is Result.Success -> {
                    _statusMessage.value = "Đã kích hoạt SmartOTP Soft-Token gắn thiết bị này!"
                    BankingNotificationHelper.notifyOperationSuccess(
                        appContext,
                        "Cài đặt SmartOTP thành công",
                        "Đã gắn SmartOTP Soft-Token (HMAC-SHA256) với thiết bị hiện tại."
                    )
                    onSuccess()
                }
                is Result.Error -> _errorMessage.value = "Lỗi: ${res.message}"
                else -> {}
            }
            _isSaving.value = false
        }
    }

    fun setFingerprintEnabled(user: User, enabled: Boolean, publicKeyBase64: String = "") {
        viewModelScope.launch {
            _isSaving.value = true
            _errorMessage.value = null
            if (!enabled) {
                BiometricHelper.clearLocalFingerprintKey(user.uid)
            }
            when (val res = authRepository.updateFingerprintRegistration(user.uid, enabled, publicKeyBase64)) {
                is Result.Success -> {
                    val msg = if (enabled) {
                        "Đã đăng ký Vân tay mã hóa Keystore theo tài khoản!"
                    } else {
                        "Đã hủy liên kết mở khóa bằng Vân tay."
                    }
                    _statusMessage.value = msg
                    BankingNotificationHelper.notifyOperationSuccess(
                        appContext,
                        if (enabled) "Đăng ký Vân tay thành công" else "Hủy Vân tay thành công",
                        msg
                    )
                }
                is Result.Error -> _errorMessage.value = "Lỗi: ${res.message}"
                else -> {}
            }
            _isSaving.value = false
        }
    }

    fun changePassword(currentPassword: String, newPassword: String, onDone: () -> Unit) {
        viewModelScope.launch {
            _isSaving.value = true
            _errorMessage.value = null
            when (val res = authRepository.changePassword(currentPassword, newPassword)) {
                is Result.Success -> {
                    _statusMessage.value = "Đổi mật khẩu mạnh thành công!"
                    BankingNotificationHelper.notifyOperationSuccess(
                        appContext,
                        "Đổi mật khẩu thành công",
                        "Mật khẩu tài khoản đã được nâng cấp theo chuẩn mật khẩu mạnh."
                    )
                    onDone()
                }
                is Result.Error -> _errorMessage.value = "Đổi mật khẩu thất bại: ${res.message}"
                else -> {}
            }
            _isSaving.value = false
        }
    }

    fun setError(msg: String) { _errorMessage.value = msg }

    fun setStatusMessageForTest(msg: String) {
        _errorMessage.value = null
        _statusMessage.value = msg
    }

    fun clearMessages() {
        _statusMessage.value = null
        _errorMessage.value = null
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ProfileScreen(
    onNavigateToEkyc: () -> Unit,
    onBack: () -> Unit,
    viewModel: ProfileViewModel = hiltViewModel()
) {
    val context = LocalContext.current
    val user by viewModel.currentUser.collectAsState()
    val statusMessage by viewModel.statusMessage.collectAsState()
    val errorMessage by viewModel.errorMessage.collectAsState()
    val isSaving by viewModel.isSaving.collectAsState()

    var fullName by remember(user) { mutableStateOf(user?.fullName ?: "") }
    var phone by remember(user) { mutableStateOf(user?.phoneNumber ?: "") }
    var nationalId by remember(user) { mutableStateOf(user?.nationalId ?: "") }
    var address by remember(user) { mutableStateOf(user?.address ?: "") }
    var dob by remember(user) { mutableStateOf(user?.dateOfBirth ?: "") }

    var showPinDialog by remember { mutableStateOf(false) }
    var showChangePasswordDialog by remember { mutableStateOf(false) }
    var showFaceTestDialog by remember { mutableStateOf(false) }

    if (showFaceTestDialog && user != null) {
        FaceVerifyDialog(
            enrolledVector = user?.faceVector ?: emptyList(),
            expectedCustomerName = user?.fullName,
            onVerified = {
                showFaceTestDialog = false
                viewModel.setStatusMessageForTest("Xác thực khuôn mặt thành công! Hồ sơ eKYC đang hoạt động tốt.")
            },
            onDismiss = { showFaceTestDialog = false }
        )
    }

    if (showPinDialog && user != null) {
        val currentUserObj = user!!
        val hasRemotePin = currentUserObj.smartOtpPinHash.isNotBlank()
        val isDeviceBound = SecurityCryptoHelper.isSmartOtpBoundToThisDevice(
            context, currentUserObj.uid, currentUserObj.smartOtpDeviceId
        )
        val isChangeFlow = hasRemotePin && !currentUserObj.isSmartOtpLocked && isDeviceBound
        val scope = rememberCoroutineScope()
        val sessionKey = remember(currentUserObj.uid, isChangeFlow) { "pin_setup_${UUID.randomUUID()}" }

        var sentOtp by remember { mutableStateOf("") }
        var otpExpiresAt by remember { mutableLongStateOf(0L) }
        var secondsLeft by remember { mutableIntStateOf(0) }
        var isSendingOtp by remember { mutableStateOf(false) }
        var deliveryNotice by remember { mutableStateOf<String?>(null) }
        var otpInput by remember { mutableStateOf("") }
        var wrongOtpAttempts by remember { mutableIntStateOf(0) }

        var currentPin by remember { mutableStateOf("") }
        var newPin by remember { mutableStateOf("") }
        var confirmPin by remember { mutableStateOf("") }
        var pinErr by remember { mutableStateOf<String?>(null) }
        var checkingOldPin by remember { mutableStateOf(false) }

        LaunchedEffect(otpExpiresAt) {
            if (otpExpiresAt <= 0L) return@LaunchedEffect
            while (true) {
                val rem = ((otpExpiresAt - System.currentTimeMillis() + 999L) / 1000L).toInt()
                if (rem <= 0) {
                    secondsLeft = 0
                    break
                }
                secondsLeft = rem
                kotlinx.coroutines.delay(1000L)
            }
        }

        AlertDialog(
            onDismissRequest = { if (!checkingOldPin) showPinDialog = false },
            title = {
                Text(
                    when {
                        currentUserObj.isSmartOtpLocked -> "Mở khóa & Cài lại SmartOTP"
                        isChangeFlow -> "Đổi Mã PIN SmartOTP"
                        hasRemotePin -> "Kích hoạt SmartOTP trên máy này"
                        else -> "Kích hoạt SmartOTP Soft-Token"
                    },
                    fontWeight = FontWeight.Bold
                )
            },
            text = {
                Column(
                    Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        if (isChangeFlow) {
                            "Để đổi PIN SmartOTP, bắt buộc xác thực PIN hiện tại và mã OTP gửi về Email ${currentUserObj.email}."
                        } else {
                            "Kích hoạt SmartOTP Soft-Token gắn với thiết bị này (HMAC-SHA256). Bắt buộc xác thực qua OTP Email ${currentUserObj.email}."
                        },
                        fontSize = 12.sp, color = BankTextMuted
                    )

                    OutlinedButton(
                        enabled = !isSendingOtp && secondsLeft == 0,
                        onClick = {
                            val now = System.currentTimeMillis()
                            if (!OtpDeliveryService.tryAcquireSendSlot(sessionKey, now, OtpDeliveryService.OTP_COOLDOWN_MS)) {
                                return@OutlinedButton
                            }
                            isSendingOtp = true
                            pinErr = null
                            deliveryNotice = null
                            val otp = BankingFormatters.generateOtp()
                            sentOtp = otp
                            wrongOtpAttempts = 0
                            otpExpiresAt = now + OtpDeliveryService.OTP_COOLDOWN_MS
                            secondsLeft = 60
                            scope.launch {
                                val res = OtpDeliveryHelper.deliverOtp(
                                    email = currentUserObj.email,
                                    otpCode = otp,
                                    amountText = "Cài đặt / Đổi PIN SmartOTP"
                                )
                                isSendingOtp = false
                                if (res.isDelivered) {
                                    deliveryNotice = res.notice
                                } else {
                                    OtpDeliveryService.releaseSendSlot(sessionKey)
                                    sentOtp = ""
                                    otpExpiresAt = 0L
                                    secondsLeft = 0
                                    pinErr = res.notice
                                }
                            }
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        if (isSendingOtp) {
                            CircularProgressIndicator(Modifier.size(15.dp), strokeWidth = 2.dp)
                            Spacer(Modifier.width(6.dp))
                        }
                        Text(
                            when {
                                isSendingOtp -> "Đang gửi OTP về Email..."
                                secondsLeft > 0 -> "Đã gửi OTP Email (${secondsLeft}s)"
                                sentOtp.isEmpty() -> "Gửi mã OTP về Email"
                                else -> "Gửi lại mã OTP về Email"
                            },
                            fontSize = 12.sp
                        )
                    }

                    deliveryNotice?.let {
                        Text(it, fontSize = 11.sp, color = BankBlue)
                    }

                    OutlinedTextField(
                        value = otpInput,
                        onValueChange = { if (it.length <= 6) { otpInput = it.filter { c -> c.isDigit() }; pinErr = null } },
                        label = { Text("Mã OTP 6 số từ Email") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )

                    if (isChangeFlow) {
                        OutlinedTextField(
                            value = currentPin,
                            onValueChange = { if (it.length <= 6) { currentPin = it.filter { c -> c.isDigit() }; pinErr = null } },
                            label = { Text("Mã PIN SmartOTP hiện tại (6 số)") },
                            visualTransformation = PasswordVisualTransformation(),
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }

                    OutlinedTextField(
                        value = newPin,
                        onValueChange = { if (it.length <= 6) { newPin = it.filter { c -> c.isDigit() }; pinErr = null } },
                        label = { Text("Mã PIN SmartOTP mới (6 số)") },
                        visualTransformation = PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = confirmPin,
                        onValueChange = { if (it.length <= 6) { confirmPin = it.filter { c -> c.isDigit() }; pinErr = null } },
                        label = { Text("Xác nhận lại mã PIN mới") },
                        visualTransformation = PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                        isError = pinErr != null,
                        supportingText = pinErr?.let { { Text(it, color = BankRed) } } ?: {
                            Text("Tránh PIN đơn giản như 000000, 123456, 121212.", fontSize = 11.sp)
                        },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(
                    enabled = !checkingOldPin && !isSaving,
                    onClick = {
                        when {
                            sentOtp.isEmpty() -> pinErr = "Vui lòng bấm gửi mã OTP về Email trước"
                            System.currentTimeMillis() > otpExpiresAt -> pinErr = "Mã OTP Email đã hết hạn (60s), vui lòng gửi lại"
                            otpInput.length != 6 -> pinErr = "Vui lòng nhập đủ 6 số OTP từ Email"
                            otpInput != sentOtp -> {
                                wrongOtpAttempts += 1
                                val rem = OtpDeliveryService.MAX_OTP_WRONG_ATTEMPTS - wrongOtpAttempts
                                if (rem <= 0) {
                                    sentOtp = ""
                                    otpExpiresAt = 0L
                                    secondsLeft = 0
                                    otpInput = ""
                                    pinErr = "Nhập sai OTP Email quá 5 lần! Mã OTP đã hủy, vui lòng gửi lại."
                                } else {
                                    pinErr = "Mã OTP Email không đúng (còn $rem lần thử)"
                                }
                            }
                            isChangeFlow && !SecurityCryptoHelper.verifyTransactionPin(
                                currentUserObj.uid,
                                currentPin,
                                currentUserObj.smartOtpPinHash
                            ) -> {
                                checkingOldPin = true
                                viewModel.recordSmartOtpFailure(currentUserObj) { attempts, locked ->
                                    checkingOldPin = false
                                    if (locked) {
                                        showPinDialog = false
                                        viewModel.setError("Đã nhập sai PIN cũ $attempts lần. SmartOTP đã bị khóa, hãy mở khóa lại bằng OTP Email.")
                                    } else {
                                        val remPin = (SecurityCryptoHelper.MAX_PIN_ATTEMPTS - attempts).coerceAtLeast(1)
                                        pinErr = "Mã PIN hiện tại không đúng (còn $remPin lần thử trước khi khóa SmartOTP)"
                                    }
                                }
                            }
                            else -> {
                                val fmtErr = SecurityCryptoHelper.validateSmartOtpPinFormat(
                                    newPin,
                                    if (isChangeFlow) currentPin else null
                                )
                                when {
                                    fmtErr != null -> pinErr = fmtErr
                                    newPin != confirmPin -> pinErr = "Mã PIN mới xác nhận không khớp"
                                    else -> {
                                        viewModel.saveSmartOtpPin(
                                            user = currentUserObj,
                                            newPin = newPin,
                                            currentPin = if (isChangeFlow) currentPin else null,
                                            isChangeFlow = isChangeFlow,
                                            onSuccess = { showPinDialog = false }
                                        )
                                    }
                                }
                            }
                        }
                    }
                ) { Text("Xác nhận & Lưu") }
            },
            dismissButton = {
                TextButton(enabled = !checkingOldPin, onClick = { showPinDialog = false }) { Text("Hủy") }
            }
        )
    }

    if (showChangePasswordDialog) {
        var currentPwd by remember { mutableStateOf("") }
        var newPwd by remember { mutableStateOf("") }
        var confirmPwd by remember { mutableStateOf("") }
        var localErr by remember { mutableStateOf<String?>(null) }

        AlertDialog(
            onDismissRequest = { if (!isSaving) showChangePasswordDialog = false },
            title = { Text("Đổi mật khẩu mạnh", fontWeight = FontWeight.Bold) },
            text = {
                Column(
                    Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    OutlinedTextField(
                        value = currentPwd,
                        onValueChange = { currentPwd = it; localErr = null },
                        label = { Text("Mật khẩu hiện tại") },
                        visualTransformation = PasswordVisualTransformation(),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = newPwd,
                        onValueChange = { newPwd = it; localErr = null },
                        label = { Text("Mật khẩu mới") },
                        visualTransformation = PasswordVisualTransformation(),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    StrongPasswordMeter(password = newPwd)
                    OutlinedTextField(
                        value = confirmPwd,
                        onValueChange = { confirmPwd = it; localErr = null },
                        label = { Text("Xác nhận mật khẩu mới") },
                        visualTransformation = PasswordVisualTransformation(),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    localErr?.let { Text(it, color = BankRed, fontSize = 12.sp) }
                }
            },
            confirmButton = {
                Button(
                    enabled = !isSaving,
                    onClick = {
                        if (currentPwd.isBlank()) {
                            localErr = "Vui lòng nhập mật khẩu hiện tại"
                            return@Button
                        }
                        val err = PasswordStrengthHelper.validateStrongPassword(newPwd, confirmPwd)
                        if (err != null) {
                            localErr = err
                            return@Button
                        }
                        viewModel.changePassword(currentPwd, newPwd) {
                            showChangePasswordDialog = false
                        }
                    }
                ) {
                    if (isSaving) CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp, color = Color.White)
                    else Text("Cập nhật mật khẩu")
                }
            },
            dismissButton = {
                TextButton(onClick = { showChangePasswordDialog = false }, enabled = !isSaving) {
                    Text("Hủy")
                }
            }
        )
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Hồ sơ & Bảo mật 2FA", color = Color.White) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, null, tint = Color.White)
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = BankBlue)
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            val vecSize = user?.faceVector?.size ?: 0
            val hasFullFaceBio = user?.isEkycVerified == true && vecSize >= DeepFaceEmbeddingHelper.MIN_DEEP_HYBRID_SIZE
            val hasLegacyFaceBio = user?.isEkycVerified == true && vecSize in 1 until DeepFaceEmbeddingHelper.MIN_DEEP_HYBRID_SIZE
            val decodedFaceBmp = remember(user?.faceImageUrl) {
                FaceVectorHelper.decodeDataUriBitmap(user?.faceImageUrl)
            }

            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = BankBlue.copy(0.06f))
            ) {
                Row(
                    modifier = Modifier.padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier.size(64.dp).clip(CircleShape).background(BankBlue),
                        contentAlignment = Alignment.Center
                    ) {
                        when {
                            decodedFaceBmp != null -> Image(
                                bitmap = decodedFaceBmp.asImageBitmap(),
                                contentDescription = "Ảnh eKYC",
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize().clip(CircleShape)
                            )
                            user?.faceImageUrl?.startsWith("http") == true -> AsyncImage(
                                model = user?.faceImageUrl,
                                contentDescription = "Ảnh eKYC",
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize().clip(CircleShape)
                            )
                            else -> Icon(Icons.Default.Person, null, tint = Color.White, modifier = Modifier.size(32.dp))
                        }
                    }
                    Spacer(Modifier.width(14.dp))
                    Column(Modifier.weight(1f)) {
                        Text(user?.fullName ?: "Đang tải...", fontWeight = FontWeight.Bold, fontSize = 18.sp)
                        Text(user?.email ?: "", fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurface.copy(0.6f))
                        Spacer(Modifier.height(4.dp))
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                if (hasFullFaceBio) Icons.Default.VerifiedUser else Icons.Default.Warning,
                                null,
                                tint = if (hasFullFaceBio) BankGreen else Color(0xFFD97706),
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(Modifier.width(4.dp))
                            Text(
                                when {
                                    hasFullFaceBio -> "InsightFace ArcFace ($vecSize chiều)"
                                    hasLegacyFaceBio -> "eKYC cũ ($vecSize chiều) — cần nâng cấp Deep AI"
                                    user?.isEkycVerified == true -> "Thiếu dữ liệu khuôn mặt — cần chụp lại"
                                    else -> "Chưa xác thực khuôn mặt eKYC"
                                },
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Medium,
                                color = if (hasFullFaceBio) BankGreen else BankRed
                            )
                        }
                    }
                    Column(horizontalAlignment = Alignment.End) {
                        TextButton(onClick = onNavigateToEkyc) {
                            Text(if (hasFullFaceBio) "Cập nhật" else "Quét eKYC")
                        }
                        if (hasFullFaceBio) {
                            TextButton(onClick = { showFaceTestDialog = true }) {
                                Text("Quét thử", color = BankGreen, fontWeight = FontWeight.SemiBold)
                            }
                        }
                    }
                }
            }

            // Security Card: SmartOTP PIN + Fingerprint Registration + Strong Password
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = Color.White),
                elevation = CardDefaults.cardElevation(2.dp)
            ) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.Security, null, tint = BankBlue)
                        Spacer(Modifier.width(8.dp))
                        Text("Bảo mật Tài khoản & Sinh trắc học", fontWeight = FontWeight.Bold, fontSize = 15.sp)
                    }

                    val hasPin = user?.smartOtpPinHash?.isNotBlank() == true
                    val smartOtpLocked = user?.isSmartOtpLocked == true
                    val smartOtpBoundHere = user != null && SecurityCryptoHelper.isSmartOtpBoundToThisDevice(
                        context, user!!.uid, user!!.smartOtpDeviceId
                    )
                    Text(
                        when {
                            !hasPin -> "SmartOTP Soft-Token: Chưa kích hoạt (bắt buộc xác thực Email khi cài)"
                            smartOtpLocked -> "SmartOTP đang BỊ KHÓA do nhập sai PIN quá ${SecurityCryptoHelper.MAX_PIN_ATTEMPTS} lần — Bấm để mở khóa qua OTP Email"
                            !smartOtpBoundHere -> "SmartOTP đang gắn với thiết bị khác — Kích hoạt lại trên máy này qua OTP Email"
                            else -> "SmartOTP Soft-Token: Đã gắn thiết bị này (HMAC-SHA256) • Giao dịch >= 5TR kèm Khuôn mặt eKYC"
                        },
                        fontSize = 12.sp,
                        color = when {
                            smartOtpLocked -> BankRed
                            hasPin && smartOtpBoundHere -> BankGreen
                            hasPin -> Color(0xFFB45309)
                            else -> BankTextMuted
                        }
                    )
                    Button(
                        onClick = { showPinDialog = true },
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(10.dp)
                    ) {
                        Icon(Icons.Default.Pin, null, Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(
                            when {
                                !hasPin -> "Kích hoạt SmartOTP"
                                smartOtpLocked -> "Mở khóa & Cài lại SmartOTP"
                                !smartOtpBoundHere -> "Kích hoạt SmartOTP trên máy này"
                                else -> "Đổi PIN SmartOTP"
                            },
                            fontSize = 13.sp
                        )
                    }

                    HorizontalDivider(color = BankCardBorder)

                    // Fingerprint Registration Section
                    val fpEnabled = user?.isFingerprintEnabled == true
                    val fpHardwareOk = remember { BiometricHelper.isFingerprintHardwareAvailable(context) }
                    val fpRegTime = user?.fingerprintRegisteredAt ?: 0L
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            Icons.Default.Fingerprint,
                            null,
                            tint = if (fpEnabled) BankGreen else BankBlue,
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(Modifier.width(8.dp))
                        Column(Modifier.weight(1f)) {
                            Text("Đăng ký Vân tay mở khóa app", fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                            Text(
                                if (fpEnabled) {
                                    val dateStr = if (fpRegTime > 0L) {
                                        SimpleDateFormat("dd/MM/yyyy HH:mm", Locale.getDefault()).format(Date(fpRegTime))
                                    } else "Đã kích hoạt"
                                    "Đã đăng ký vân tay ($dateStr) — Dùng khi mở lại ứng dụng"
                                } else {
                                    BiometricHelper.getFingerprintStatusMessage(context)
                                },
                                fontSize = 11.sp,
                                color = if (fpEnabled) BankGreen else BankTextMuted
                            )
                        }
                    }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(
                            onClick = {
                                val u = user ?: return@OutlinedButton
                                if (fpEnabled) {
                                    viewModel.setFingerprintEnabled(u, false)
                                } else {
                                    val activity = context as? FragmentActivity
                                    if (activity == null) {
                                        viewModel.setError("Không thể mở cảm biến sinh trắc học")
                                        return@OutlinedButton
                                    }
                                    BiometricHelper.registerUserFingerprintKey(
                                        activity,
                                        u.uid,
                                        { pubKeyBase64 -> viewModel.setFingerprintEnabled(u, true, pubKeyBase64) },
                                        { err -> viewModel.setError(err) }
                                    )
                                }
                            },
                            enabled = user != null && !isSaving && (fpEnabled || fpHardwareOk),
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(10.dp)
                        ) {
                            Icon(Icons.Default.Fingerprint, null, Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(if (fpEnabled) "Hủy vân tay" else "Đăng ký Vân tay", fontSize = 12.sp)
                        }
                        OutlinedButton(
                            onClick = { showChangePasswordDialog = true },
                            enabled = user != null && !isSaving,
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(10.dp)
                        ) {
                            Icon(Icons.Default.Password, null, Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Đổi mật khẩu", fontSize = 12.sp)
                        }
                    }
                    Text(
                        "Bảo mật phiên: tự khóa mở lại sau 2 phút rời ứng dụng và tự đăng xuất sau 10 phút không hoạt động.",
                        fontSize = 11.sp,
                        color = BankTextMuted
                    )
                }
            }

            OutlinedTextField(
                value = fullName, onValueChange = { fullName = it },
                label = { Text("Họ và tên") },
                leadingIcon = { Icon(Icons.Default.Person, null) },
                singleLine = true, modifier = Modifier.fillMaxWidth()
            )
            OutlinedTextField(
                value = phone, onValueChange = { phone = it.filter { c -> c.isDigit() } },
                label = { Text("Số điện thoại") },
                leadingIcon = { Icon(Icons.Default.Phone, null) },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                singleLine = true, modifier = Modifier.fillMaxWidth()
            )
            val isIdLocked = user?.isEkycVerified == true && !user?.nationalId.isNullOrBlank()
            OutlinedTextField(
                value = nationalId,
                onValueChange = { if (!isIdLocked) nationalId = it.filter { c -> c.isDigit() } },
                readOnly = isIdLocked,
                label = { Text("CCCD / CMND") },
                leadingIcon = { Icon(Icons.Default.Badge, null) },
                supportingText = if (isIdLocked) {
                    { Text("Đã định danh eKYC — liên hệ Nhân viên ngân hàng tại quầy nếu cần thay đổi CCCD", fontSize = 11.sp) }
                } else null,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                singleLine = true, modifier = Modifier.fillMaxWidth()
            )
            OutlinedTextField(
                value = dob, onValueChange = { dob = it },
                label = { Text("Ngày sinh (DD/MM/YYYY)") },
                leadingIcon = { Icon(Icons.Default.Cake, null) },
                singleLine = true, modifier = Modifier.fillMaxWidth()
            )
            OutlinedTextField(
                value = address, onValueChange = { address = it },
                label = { Text("Địa chỉ") },
                leadingIcon = { Icon(Icons.Default.Home, null) },
                modifier = Modifier.fillMaxWidth()
            )

            statusMessage?.let {
                Card(colors = CardDefaults.cardColors(containerColor = BankGreen.copy(0.12f))) {
                    Text(it, Modifier.padding(12.dp), color = BankGreen, fontWeight = FontWeight.Medium)
                }
            }
            errorMessage?.let {
                Card(colors = CardDefaults.cardColors(containerColor = BankRed.copy(0.1f))) {
                    Text(it, Modifier.padding(12.dp), color = BankRed, fontWeight = FontWeight.Medium)
                }
            }

            Button(
                onClick = {
                    user?.let { cur ->
                        val updated = User(cur).apply {
                            this.fullName = fullName.trim()
                            this.phoneNumber = phone.trim()
                            this.nationalId = nationalId.trim()
                            this.dateOfBirth = dob.trim()
                            this.address = address.trim()
                        }
                        viewModel.updateProfile(updated)
                    }
                },
                enabled = !isSaving && user != null,
                modifier = Modifier.fillMaxWidth().height(50.dp),
                shape = RoundedCornerShape(12.dp)
            ) {
                if (isSaving) CircularProgressIndicator(Modifier.size(20.dp), color = Color.White)
                else Text("Lưu thay đổi", fontWeight = FontWeight.SemiBold)
            }
        }
    }
}
