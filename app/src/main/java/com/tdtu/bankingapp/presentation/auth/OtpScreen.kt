package com.tdtu.bankingapp.presentation.auth

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import dagger.hilt.android.qualifiers.ApplicationContext
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.core.content.ContextCompat
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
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
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.fragment.app.FragmentActivity
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.google.firebase.auth.FirebaseAuth
import com.tdtu.bankingapp.data.model.Account
import com.tdtu.bankingapp.data.model.AccountType
import com.tdtu.bankingapp.data.model.Transaction
import com.tdtu.bankingapp.data.model.User
import com.tdtu.bankingapp.domain.repository.AccountRepository
import com.tdtu.bankingapp.domain.repository.AuthRepository
import com.tdtu.bankingapp.presentation.theme.*
import com.tdtu.bankingapp.util.*
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.util.UUID
import javax.inject.Inject

enum class TwoFactorMethod { SENT_OTP, SMART_OTP_PIN }

data class OtpUiState(
    val user: User? = null,
    val isLoadingUser: Boolean = true,
    val isLoading: Boolean = false,
    val isSendingOtp: Boolean = false,
    val error: String? = null,
    val deliveryNotice: String? = null,
    val sentOtpExpiresAt: Long = 0L,
    val isCompleted: Boolean = false,
    val isHighValueVerified: Boolean = false
)

@HiltViewModel
class OtpViewModel @Inject constructor(
    @ApplicationContext private val appContext: Context,
    private val auth: FirebaseAuth,
    private val authRepository: AuthRepository,
    private val accountRepository: AccountRepository,
    private val pendingHolder: PendingTransactionHolder
) : ViewModel() {

    private val _uiState = MutableStateFlow(OtpUiState())
    val uiState: StateFlow<OtpUiState> = _uiState.asStateFlow()

    private var activeSentOtp: String = ""
    private val otpSessionKey = "otp_${UUID.randomUUID()}"

    val pendingAction: PendingAction? get() = pendingHolder.get()

    init {
        loadUserSecurity()
    }

    private fun loadUserSecurity() {
        val uid = auth.currentUser?.uid
        if (uid == null) {
            _uiState.value = _uiState.value.copy(isLoadingUser = false)
            return
        }
        BankingNotificationHelper.bindUserSession(appContext, uid)
        viewModelScope.launch {
            when (val res = authRepository.getUserById(uid)) {
                is Result.Success -> _uiState.value = _uiState.value.copy(
                    user = res.data,
                    isLoadingUser = false
                )
                is Result.Error -> _uiState.value = _uiState.value.copy(
                    isLoadingUser = false,
                    error = res.message
                )
                else -> {}
            }
        }
    }

    fun setupSmartOtpPin(pin: String) {
        val u = _uiState.value.user ?: return
        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(isLoading = true, error = null)
            val hash = SecurityCryptoHelper.hashTransactionPin(u.uid, pin)
            when (val res = authRepository.saveSecuritySetup(u.uid, hash)) {
                is Result.Success -> {
                    BankingNotificationHelper.notifyOperationSuccess(
                        appContext,
                        "Kích hoạt SmartOTP thành công",
                        "Đã thiết lập mã PIN SmartOTP 6 số để ký xác thực giao dịch 2FA."
                    )
                    _uiState.value = _uiState.value.copy(
                        isLoading = false,
                        user = User(u).apply { smartOtpPinHash = hash }
                    )
                }
                is Result.Error -> {
                    _uiState.value = _uiState.value.copy(isLoading = false, error = res.message)
                }
                else -> {}
            }
        }
    }

    fun markHighValueVerified() {
        _uiState.value = _uiState.value.copy(isHighValueVerified = true, error = null)
    }

    fun setError(msg: String) {
        _uiState.value = _uiState.value.copy(error = msg)
    }

    fun sendOutOfBandOtp(context: Context, amountText: String) {
        val now = System.currentTimeMillis()
        if (_uiState.value.isSendingOtp || now < _uiState.value.sentOtpExpiresAt) {
            return
        }
        if (!OtpDeliveryService.tryAcquireSendSlot(otpSessionKey, now, OtpDeliveryService.OTP_COOLDOWN_MS)) {
            return
        }
        val u = _uiState.value.user
        val otp = generateOtp()
        activeSentOtp = otp
        val expiresAt = now + OtpDeliveryService.OTP_COOLDOWN_MS
        _uiState.value = _uiState.value.copy(
            isSendingOtp = true,
            sentOtpExpiresAt = expiresAt,
            deliveryNotice = null,
            error = null
        )
        viewModelScope.launch {
            val res = OtpDeliveryHelper.deliverOtp(
                context = context,
                email = u?.email ?: "",
                otpCode = otp,
                amountText = amountText,
                allowDeviceNotification = true
            )
            if (res.isDelivered) {
                _uiState.value = _uiState.value.copy(
                    isSendingOtp = false,
                    deliveryNotice = res.notice,
                    sentOtpExpiresAt = expiresAt
                )
            } else {
                OtpDeliveryService.releaseSendSlot(otpSessionKey)
                activeSentOtp = ""
                _uiState.value = _uiState.value.copy(
                    isSendingOtp = false,
                    sentOtpExpiresAt = 0L,
                    error = res.notice
                )
            }
        }
    }

    fun verifyAndExecute(method: TwoFactorMethod, code: String) {
        val u = _uiState.value.user
        if (u == null) {
            setError("Không xác định được hồ sơ bảo mật người dùng")
            return
        }
        val otpSignature: String = when (method) {
            TwoFactorMethod.SENT_OTP -> {
                if (activeSentOtp.isBlank()) {
                    setError("Vui lòng bấm 'Gửi mã OTP' trước")
                    return
                }
                if (System.currentTimeMillis() > _uiState.value.sentOtpExpiresAt) {
                    setError("Mã OTP đã hết hạn (60s), vui lòng bấm gửi lại")
                    return
                }
                if (code != activeSentOtp) {
                    setError("Mã OTP không đúng")
                    return
                }
                code
            }
            TwoFactorMethod.SMART_OTP_PIN -> {
                if (!SecurityCryptoHelper.verifyTransactionPin(u.uid, code, u.smartOtpPinHash)) {
                    setError("Mã PIN SmartOTP không chính xác")
                    return
                }
                "SMARTOTP"
            }
        }
        executePendingTransaction(otpSignature)
    }

    private fun executePendingTransaction(otpSignature: String) {
        val action = pendingHolder.get()
        if (action == null) {
            _uiState.value = _uiState.value.copy(isCompleted = true)
            return
        }
        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(isLoading = true, error = null)
            val result: Result<Any> = when (action) {
                is PendingAction.Transfer -> accountRepository.performTransfer(
                    Transaction(action.transaction).apply { otp = otpSignature }
                )
                is PendingAction.Deposit -> accountRepository.deposit(
                    accountId = action.accountId,
                    amount = action.amount,
                    otp = otpSignature,
                    description = "Nạp tiền qua ${action.method}"
                )
                is PendingAction.Withdraw -> accountRepository.withdraw(
                    accountId = action.accountId,
                    amount = action.amount,
                    otp = otpSignature
                )
                is PendingAction.BillPayment -> accountRepository.payBill(
                    accountId = action.accountId,
                    bill = action.bill,
                    otp = otpSignature
                )
                is PendingAction.DeleteAccount -> accountRepository.deleteAccount(action.accountId)
            }
            when (result) {
                is Result.Success -> {
                    when (action) {
                        is PendingAction.Transfer -> {
                            val uid = auth.currentUser?.uid ?: ""
                            accountRepository.saveBeneficiary(
                                ownerUserId = uid,
                                accountNumber = action.transaction.toAccountNumber,
                                recipientName = action.transaction.receiverName.ifBlank { action.transaction.toAccountNumber },
                                bankName = action.transaction.toBankName
                            )
                            BankingNotificationHelper.notifyTransactionSuccess(appContext, action.transaction)
                        }
                        is PendingAction.Deposit -> {
                            BankingNotificationHelper.markRecentSelfDepositWindow(12_000L)
                            BankingNotificationHelper.notifyOperationSuccess(
                                appContext,
                                "Nạp tiền thành công",
                                "Đã cộng +${action.amount.toVnd()} (${action.amount.toVndWords()}) vào tài khoản qua ${action.method}."
                            )
                        }
                        is PendingAction.Withdraw -> BankingNotificationHelper.notifyOperationSuccess(
                            appContext,
                            "Rút tiền thành công",
                            "Đã rút -${action.amount.toVnd()} từ tài khoản."
                        )
                        is PendingAction.BillPayment -> BankingNotificationHelper.notifyOperationSuccess(
                            appContext,
                            "Thanh toán ${action.bill.provider} thành công",
                            "Số tiền -${action.bill.amount.toVnd()} • Mã KH/ĐT: ${action.bill.accountCode}."
                        )
                        is PendingAction.DeleteAccount -> BankingNotificationHelper.notifyOperationSuccess(
                            appContext,
                            "Đóng tài khoản thành công",
                            "Tài khoản ${action.accountNumber} đã được đóng khỏi hệ thống."
                        )
                    }
                    pendingHolder.clear()
                    _uiState.value = _uiState.value.copy(isLoading = false, isCompleted = true)
                }
                is Result.Error -> {
                    _uiState.value = _uiState.value.copy(isLoading = false, error = result.message)
                }
                else -> {}
            }
        }
    }

    fun cancelTransaction() {
        pendingHolder.clear()
    }
}

@Composable
fun OtpScreen(
    amount: Double,
    targetAccount: String,
    onVerified: () -> Unit,
    onCancel: () -> Unit,
    viewModel: OtpViewModel = hiltViewModel()
) {
    val context = LocalContext.current
    val uiState by viewModel.uiState.collectAsState()
    var codeInput by remember { mutableStateOf("") }
    var setupPin by remember { mutableStateOf("") }
    var setupConfirmPin by remember { mutableStateOf("") }
    var method by remember { mutableStateOf(TwoFactorMethod.SENT_OTP) }
    var showFaceVerifyDialog by remember { mutableStateOf(false) }

    val notifPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { _ ->
        viewModel.sendOutOfBandOtp(context, amount.toVnd())
    }

    val isHighValue = amount >= 5_000_000.0
    val needsHighValueCheck = isHighValue && !uiState.isHighValueVerified

    if (showFaceVerifyDialog) {
        FaceVerifyDialog(
            enrolledVector = uiState.user?.faceVector ?: emptyList(),
            onVerified = {
                showFaceVerifyDialog = false
                viewModel.markHighValueVerified()
            },
            onDismiss = { showFaceVerifyDialog = false }
        )
    }

    if (uiState.isCompleted) {
        val nowStr = remember {
            java.text.SimpleDateFormat("dd/MM/yyyy HH:mm:ss", java.util.Locale.getDefault())
                .format(java.util.Date())
        }
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(Brush.verticalGradient(listOf(BankBlueDark, BankBlue)))
                .padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Icon(Icons.Default.CheckCircle, null, tint = BankGreen, modifier = Modifier.size(86.dp))
            Spacer(Modifier.height(16.dp))
            Text("Giao dịch thành công!", fontSize = 24.sp, fontWeight = FontWeight.Bold, color = Color.White)
            Spacer(Modifier.height(6.dp))
            Text("Đã xác thực 2FA & ghi nhận vào hệ thống", fontSize = 13.sp, color = BankGold)
            Spacer(Modifier.height(24.dp))
            Card(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(18.dp)) {
                Column(modifier = Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) {
                        Text("Số tiền", color = BankTextMuted)
                        Text(amount.toVnd(), fontWeight = FontWeight.Bold, color = BankBlue, fontSize = 18.sp)
                    }
                    if (amount > 0.0) {
                        Text(
                            "Bằng chữ: ${amount.toVndWords()}",
                            fontSize = 12.sp,
                            color = BankTextMuted
                        )
                    }
                    HorizontalDivider()
                    Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) {
                        Text("Chi tiết", color = BankTextMuted)
                        Text(targetAccount, fontWeight = FontWeight.Medium)
                    }
                    Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) {
                        Text("Thời gian", color = BankTextMuted)
                        Text(nowStr, fontSize = 13.sp)
                    }
                    Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) {
                        Text("Bảo mật", color = BankTextMuted)
                        Text("2FA Verified", color = BankGreen, fontWeight = FontWeight.SemiBold)
                    }
                }
            }
            Spacer(Modifier.height(28.dp))
            Button(
                onClick = onVerified,
                colors = ButtonDefaults.buttonColors(containerColor = BankGold),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth().height(52.dp)
            ) {
                Text("Hoàn tất", color = BankBlueDark, fontWeight = FontWeight.Bold, fontSize = 16.sp)
            }
        }
        return
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Brush.verticalGradient(listOf(BankBlueDark, BankBlue)))
            .verticalScroll(rememberScrollState())
            .padding(24.dp)
            .imePadding(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Icon(Icons.Default.Security, null, tint = BankGold, modifier = Modifier.size(56.dp))
        Spacer(Modifier.height(10.dp))
        Text("Xác thực 2 lớp (2FA)", fontSize = 22.sp, fontWeight = FontWeight.Bold, color = Color.White)
        Text(
            if (isHighValue) "Giao dịch giá trị cao (>= 5 triệu ₫)\nBắt buộc Sinh trắc học / Khuôn mặt eKYC + OTP"
            else "Xác thực giao dịch bằng mã OTP hoặc PIN SmartOTP",
            fontSize = 13.sp, color = Color.White.copy(0.75f), textAlign = TextAlign.Center
        )

        Spacer(Modifier.height(18.dp))

        Card(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(16.dp)) {
            Column(modifier = Modifier.padding(16.dp)) {
                Text("Chi tiết giao dịch", fontWeight = FontWeight.SemiBold, fontSize = 13.sp, color = BankTextMuted)
                Spacer(Modifier.height(8.dp))
                Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) {
                    Text("Số tiền")
                    Text(amount.toVnd(), fontWeight = FontWeight.Bold, color = BankBlue)
                }
                if (amount > 0.0) {
                    Text(
                        "Bằng chữ: ${amount.toVndWords()}",
                        fontSize = 11.sp,
                        color = BankTextMuted
                    )
                }
                Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) {
                    Text("Đối tượng")
                    Text(targetAccount, fontWeight = FontWeight.Medium)
                }
                if (isHighValue) {
                    Spacer(Modifier.height(8.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            if (uiState.isHighValueVerified) Icons.Default.VerifiedUser else Icons.Default.Face,
                            null,
                            tint = if (uiState.isHighValueVerified) BankGreen else BankRed,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            if (uiState.isHighValueVerified) "Đã xác thực khuôn mặt / sinh trắc học"
                            else "Chưa xác thực khuôn mặt / sinh trắc học",
                            fontSize = 12.sp,
                            color = if (uiState.isHighValueVerified) BankGreen else BankRed,
                            fontWeight = FontWeight.Medium
                        )
                    }
                }
            }
        }

        if (needsHighValueCheck) {
            Spacer(Modifier.height(12.dp))
            Button(
                onClick = { showFaceVerifyDialog = true },
                colors = ButtonDefaults.buttonColors(containerColor = BankGold),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth().height(48.dp)
            ) {
                Icon(Icons.Default.Face, null, tint = BankBlueDark, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text("Quét gương mặt xác thực sinh trắc học", color = BankBlueDark, fontWeight = FontWeight.Bold, fontSize = 13.sp)
            }
        }

        Spacer(Modifier.height(16.dp))

        if (uiState.isLoadingUser) {
            CircularProgressIndicator(color = BankGold)
        } else {
            // Method Selector: Nhận mã OTP vs SmartOTP PIN
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(
                    selected = method == TwoFactorMethod.SENT_OTP,
                    onClick = { method = TwoFactorMethod.SENT_OTP; codeInput = ""; viewModel.setError("") },
                    colors = FilterChipDefaults.filterChipColors(
                        labelColor = Color.White,
                        selectedContainerColor = BankGold,
                        selectedLabelColor = BankBlueDark
                    ),
                    label = { Text("Nhận OTP", fontSize = 12.sp, fontWeight = FontWeight.SemiBold) },
                    modifier = Modifier.weight(1f)
                )
                FilterChip(
                    selected = method == TwoFactorMethod.SMART_OTP_PIN,
                    onClick = { method = TwoFactorMethod.SMART_OTP_PIN; codeInput = ""; viewModel.setError("") },
                    colors = FilterChipDefaults.filterChipColors(
                        labelColor = Color.White,
                        selectedContainerColor = BankGold,
                        selectedLabelColor = BankBlueDark
                    ),
                    label = { Text("PIN SmartOTP", fontSize = 12.sp, fontWeight = FontWeight.SemiBold) },
                    modifier = Modifier.weight(1f)
                )
            }

            if (method == TwoFactorMethod.SMART_OTP_PIN && uiState.user?.smartOtpPinHash.isNullOrBlank()) {
                Spacer(Modifier.height(10.dp))
                Card(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(16.dp)) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text("Kích hoạt SmartOTP lần đầu", fontWeight = FontWeight.Bold, fontSize = 16.sp, color = BankBlue)
                        Text(
                            "Tạo Mã PIN SmartOTP 6 số bảo mật (mã hóa SHA-256). Dùng thay cho OTP khi không có mạng SMS.",
                            fontSize = 12.sp, color = BankTextMuted
                        )
                        OutlinedTextField(
                            value = setupPin,
                            onValueChange = { if (it.length <= 6) setupPin = it.filter { c -> c.isDigit() } },
                            label = { Text("Tạo mã PIN 6 số") },
                            visualTransformation = PasswordVisualTransformation(),
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                            singleLine = true, modifier = Modifier.fillMaxWidth()
                        )
                        OutlinedTextField(
                            value = setupConfirmPin,
                            onValueChange = { if (it.length <= 6) setupConfirmPin = it.filter { c -> c.isDigit() } },
                            label = { Text("Nhập lại mã PIN") },
                            visualTransformation = PasswordVisualTransformation(),
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                            singleLine = true, modifier = Modifier.fillMaxWidth()
                        )
                        uiState.error?.let { Text(it, color = BankRed, fontSize = 12.sp) }
                        Button(
                            onClick = {
                                if (setupPin.length == 6 && setupPin == setupConfirmPin) {
                                    viewModel.setupSmartOtpPin(setupPin)
                                } else {
                                    viewModel.setError("Mã PIN phải đủ 6 số và khớp nhau")
                                }
                            },
                            enabled = !uiState.isLoading && setupPin.length == 6,
                            modifier = Modifier.fillMaxWidth().height(48.dp)
                        ) { Text("Kích hoạt SmartOTP", fontWeight = FontWeight.Bold) }
                    }
                }
            } else {
                if (method == TwoFactorMethod.SENT_OTP) {
                    Spacer(Modifier.height(10.dp))
                    var otpCountdown by remember(uiState.sentOtpExpiresAt) {
                        mutableIntStateOf(
                            ((uiState.sentOtpExpiresAt - System.currentTimeMillis() + 999L) / 1000L)
                                .toInt().coerceAtLeast(0)
                        )
                    }
                    LaunchedEffect(uiState.sentOtpExpiresAt) {
                        while (otpCountdown > 0) {
                            delay(1000)
                            otpCountdown = ((uiState.sentOtpExpiresAt - System.currentTimeMillis() + 999L) / 1000L)
                                .toInt().coerceAtLeast(0)
                        }
                    }

                    OutlinedButton(
                        enabled = !uiState.isSendingOtp && otpCountdown == 0,
                        onClick = {
                            if (uiState.isSendingOtp || otpCountdown > 0) return@OutlinedButton
                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                                ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) !=
                                PackageManager.PERMISSION_GRANTED
                            ) {
                                notifPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                            } else {
                                viewModel.sendOutOfBandOtp(context, amount.toVnd())
                            }
                        },
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth().height(46.dp)
                    ) {
                        if (uiState.isSendingOtp) {
                            CircularProgressIndicator(Modifier.size(16.dp), color = BankGold, strokeWidth = 2.dp)
                        } else {
                            Icon(Icons.Default.NotificationsActive, null, tint = BankGold, modifier = Modifier.size(18.dp))
                        }
                        Spacer(Modifier.width(8.dp))
                        Text(
                            when {
                                uiState.isSendingOtp -> "Đang gửi mã OTP..."
                                otpCountdown > 0 -> "Đã gửi mã OTP • Chờ ${otpCountdown}s"
                                uiState.sentOtpExpiresAt == 0L -> "Gửi mã OTP về thiết bị / Email"
                                else -> "Gửi lại mã OTP mới"
                            },
                            color = if (!uiState.isSendingOtp && otpCountdown == 0) Color.White else Color.White.copy(alpha = 0.65f),
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 13.sp
                        )
                    }

                    uiState.deliveryNotice?.let { notice ->
                        Spacer(Modifier.height(8.dp))
                        Surface(
                            color = BankGold.copy(alpha = 0.16f),
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                notice,
                                modifier = Modifier.padding(10.dp),
                                color = BankGold, fontSize = 12.sp, textAlign = TextAlign.Center
                            )
                        }
                    }
                }

                Spacer(Modifier.height(10.dp))

                OutlinedTextField(
                    value = codeInput,
                    onValueChange = { if (it.length <= 6) codeInput = it.filter { c -> c.isDigit() } },
                    label = {
                        Text(
                            when (method) {
                                TwoFactorMethod.SENT_OTP -> "Nhập mã OTP 6 số vừa nhận"
                                TwoFactorMethod.SMART_OTP_PIN -> "Nhập Mã PIN SmartOTP (6 số)"
                            }
                        )
                    },
                    leadingIcon = { Icon(Icons.Default.Pin, null, tint = Color.White) },
                    visualTransformation = if (method == TwoFactorMethod.SMART_OTP_PIN)
                        PasswordVisualTransformation() else androidx.compose.ui.text.input.VisualTransformation.None,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                    singleLine = true,
                    isError = !uiState.error.isNullOrBlank(),
                    supportingText = uiState.error?.takeIf { it.isNotBlank() }?.let {
                        { Text(it, color = Color(0xFFFF8A80)) }
                    },
                    modifier = Modifier.fillMaxWidth(),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedTextColor = Color.White,
                        unfocusedTextColor = Color.White,
                        focusedBorderColor = BankGold,
                        unfocusedBorderColor = Color.White.copy(0.5f),
                        focusedLabelColor = BankGold,
                        unfocusedLabelColor = Color.White.copy(0.75f)
                    )
                )

                Spacer(Modifier.height(16.dp))

                Button(
                    onClick = {
                        if (needsHighValueCheck) {
                            viewModel.setError("Vui lòng hoàn tất xác thực Khuôn mặt / Vân tay trước")
                        } else {
                            viewModel.verifyAndExecute(method, codeInput)
                        }
                    },
                    enabled = codeInput.length == 6 && !uiState.isLoading,
                    colors = ButtonDefaults.buttonColors(containerColor = BankGold),
                    modifier = Modifier.fillMaxWidth().height(52.dp),
                    shape = RoundedCornerShape(14.dp)
                ) {
                    if (uiState.isLoading) {
                        CircularProgressIndicator(modifier = Modifier.size(20.dp), color = BankBlueDark)
                    } else {
                        Icon(Icons.Default.CheckCircle, null, tint = BankBlueDark)
                        Spacer(Modifier.width(8.dp))
                        Text("Xác nhận & Thực hiện", color = BankBlueDark, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }

        Spacer(Modifier.height(8.dp))
        TextButton(onClick = {
            viewModel.cancelTransaction()
            onCancel()
        }) {
            Text("Hủy giao dịch", color = Color.White.copy(0.7f))
        }
    }
}
