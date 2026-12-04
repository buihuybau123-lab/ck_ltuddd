package com.tdtu.bankingapp.presentation.auth

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import androidx.compose.foundation.background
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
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
    val isHighValueVerified: Boolean = false,
    val wrongAttempts: Int = 0,
    val isSmartOtpLocked: Boolean = false,
    val isSmartOtpDeviceBound: Boolean = false,
    val unlockedPinForToken: String? = null,
    val smartOtpToken: SecurityCryptoHelper.SmartOtpToken? = null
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
                is Result.Success -> {
                    val user = res.data
                    val locked = user.isSmartOtpLocked ||
                        user.smartOtpFailedAttempts >= SecurityCryptoHelper.MAX_PIN_ATTEMPTS
                    val boundHere = SecurityCryptoHelper.isSmartOtpBoundToThisDevice(
                        appContext,
                        user.uid,
                        user.smartOtpDeviceId
                    )
                    _uiState.value = _uiState.value.copy(
                        user = user,
                        isLoadingUser = false,
                        isSmartOtpLocked = locked,
                        isSmartOtpDeviceBound = boundHere,
                        wrongAttempts = user.smartOtpFailedAttempts
                    )
                }
                is Result.Error -> _uiState.value = _uiState.value.copy(
                    isLoadingUser = false,
                    error = res.message
                )
                else -> {}
            }
        }
    }

    fun unlockSmartOtpAndGenerateToken(pin: String, amount: Double, targetAccount: String) {
        val u = _uiState.value.user ?: run {
            setError("Không xác định được hồ sơ bảo mật người dùng")
            return
        }
        if (_uiState.value.isSmartOtpLocked) {
            setError("SmartOTP đã bị khóa do nhập sai PIN quá ${SecurityCryptoHelper.MAX_PIN_ATTEMPTS} lần. Vui lòng dùng OTP Email hoặc vào Hồ sơ để mở khóa.")
            return
        }
        if (!_uiState.value.isSmartOtpDeviceBound) {
            setError("SmartOTP đang gắn với thiết bị khác. Vui lòng kích hoạt lại trên máy này trong mục Hồ sơ -> Bảo mật.")
            return
        }
        val creds = SecurityCryptoHelper.getLocalSmartOtpDevice(appContext, u.uid)
        if (creds == null) {
            setError("Không tìm thấy khóa Soft-Token trên thiết bị này. Vui lòng kích hoạt lại SmartOTP trong Hồ sơ.")
            return
        }
        if (!SecurityCryptoHelper.verifyTransactionPin(u.uid, pin, u.smartOtpPinHash)) {
            viewModelScope.launch {
                _uiState.value = _uiState.value.copy(isLoading = true, error = null)
                when (val failRes = authRepository.recordSmartOtpPinFailure(u.uid, SecurityCryptoHelper.MAX_PIN_ATTEMPTS)) {
                    is Result.Success -> {
                        val (attempts, locked) = failRes.data
                        val updatedUser = User(u).apply {
                            smartOtpFailedAttempts = attempts
                            isSmartOtpLocked = locked
                        }
                        val remaining = (SecurityCryptoHelper.MAX_PIN_ATTEMPTS - attempts).coerceAtLeast(0)
                        _uiState.value = _uiState.value.copy(
                            isLoading = false,
                            user = updatedUser,
                            wrongAttempts = attempts,
                            isSmartOtpLocked = locked,
                            error = if (locked) {
                                "Đã nhập sai PIN ${SecurityCryptoHelper.MAX_PIN_ATTEMPTS} lần! SmartOTP đã bị khóa vĩnh viễn cho tới khi bạn mở khóa qua OTP Email trong Hồ sơ."
                            } else {
                                "Mã PIN SmartOTP không đúng (còn $remaining lần thử)"
                            }
                        )
                    }
                    else -> {
                        val attempts = _uiState.value.wrongAttempts + 1
                        val locked = attempts >= SecurityCryptoHelper.MAX_PIN_ATTEMPTS
                        _uiState.value = _uiState.value.copy(
                            isLoading = false,
                            wrongAttempts = attempts,
                            isSmartOtpLocked = locked,
                            error = "Mã PIN SmartOTP không chính xác"
                        )
                    }
                }
            }
            return
        }

        viewModelScope.launch {
            authRepository.resetSmartOtpPinFailures(u.uid)
        }
        val token = SecurityCryptoHelper.generateDynamicSmartOtp(
            u.uid,
            creds.secretHex,
            pin,
            amount,
            targetAccount,
            System.currentTimeMillis() / 1000L
        )
        _uiState.value = _uiState.value.copy(
            error = null,
            wrongAttempts = 0,
            unlockedPinForToken = pin,
            smartOtpToken = token
        )
    }

    fun refreshSmartOtpToken(amount: Double, targetAccount: String) {
        val u = _uiState.value.user ?: return
        val unlockedPin = _uiState.value.unlockedPinForToken ?: return
        val creds = SecurityCryptoHelper.getLocalSmartOtpDevice(appContext, u.uid) ?: return
        val token = SecurityCryptoHelper.generateDynamicSmartOtp(
            u.uid,
            creds.secretHex,
            unlockedPin,
            amount,
            targetAccount,
            System.currentTimeMillis() / 1000L
        )
        _uiState.value = _uiState.value.copy(smartOtpToken = token)
    }

    fun markHighValueVerified() {
        _uiState.value = _uiState.value.copy(isHighValueVerified = true, error = null)
    }

    fun setError(msg: String) {
        _uiState.value = _uiState.value.copy(error = msg)
    }

    fun sendOutOfBandOtp(amountText: String) {
        val now = System.currentTimeMillis()
        if (_uiState.value.isSendingOtp || now < _uiState.value.sentOtpExpiresAt) {
            return
        }
        val email = _uiState.value.user?.email ?: ""
        if (!OtpDeliveryService.isValidEmailAddress(email)) {
            _uiState.value = _uiState.value.copy(
                error = "Tài khoản chưa có Email hợp lệ để nhận OTP. Vui lòng dùng tab 'PIN SmartOTP'."
            )
            return
        }
        if (!OtpDeliveryService.tryAcquireSendSlot(otpSessionKey, now, OtpDeliveryService.OTP_COOLDOWN_MS)) {
            return
        }
        val otp = generateOtp()
        activeSentOtp = otp
        val expiresAt = now + OtpDeliveryService.OTP_COOLDOWN_MS
        _uiState.value = _uiState.value.copy(
            isSendingOtp = true,
            sentOtpExpiresAt = expiresAt,
            deliveryNotice = null,
            error = null,
            wrongAttempts = 0
        )
        viewModelScope.launch {
            val res = OtpDeliveryHelper.deliverOtp(
                email = email,
                otpCode = otp,
                amountText = amountText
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

    fun verifyAndExecute(
        method: TwoFactorMethod,
        code: String,
        amount: Double = 0.0,
        targetAccount: String = ""
    ) {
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
                    val attempts = _uiState.value.wrongAttempts + 1
                    val maxAttempts = OtpDeliveryService.MAX_OTP_WRONG_ATTEMPTS
                    if (attempts >= maxAttempts) {
                        activeSentOtp = ""
                        _uiState.value = _uiState.value.copy(
                            wrongAttempts = attempts,
                            error = "Bạn đã nhập sai OTP $maxAttempts lần. Mã OTP hiện tại đã bị hủy để bảo mật, vui lòng gửi lại mã mới."
                        )
                    } else {
                        _uiState.value = _uiState.value.copy(
                            wrongAttempts = attempts,
                            error = "Mã OTP không đúng (còn ${maxAttempts - attempts} lần thử)"
                        )
                    }
                    return
                }
                code
            }
            TwoFactorMethod.SMART_OTP_PIN -> {
                if (_uiState.value.isSmartOtpLocked) {
                    setError("SmartOTP đang bị khóa do nhập sai PIN quá ${SecurityCryptoHelper.MAX_PIN_ATTEMPTS} lần.")
                    return
                }
                if (!_uiState.value.isSmartOtpDeviceBound) {
                    setError("SmartOTP không thuộc thiết bị này. Vui lòng dùng OTP Email hoặc kích hoạt lại trong Hồ sơ.")
                    return
                }
                val unlockedPin = _uiState.value.unlockedPinForToken
                if (unlockedPin == null) {
                    setError("Vui lòng nhập PIN mở khóa để sinh mã SmartOTP trước")
                    return
                }
                val creds = SecurityCryptoHelper.getLocalSmartOtpDevice(appContext, u.uid)
                if (creds == null) {
                    setError("Không tìm thấy Soft-Token trên thiết bị")
                    return
                }
                val epochNow = System.currentTimeMillis() / 1000L
                val validDynamicOtp = SecurityCryptoHelper.verifyDynamicSmartOtp(
                    u.uid,
                    creds.secretHex,
                    unlockedPin,
                    amount,
                    targetAccount,
                    code,
                    epochNow
                )
                if (!validDynamicOtp) {
                    setError("Mã SmartOTP động không khớp hoặc đã hết 30s, vui lòng nhập mã mới nhất đang hiển thị")
                    return
                }
                "SMARTOTP:$code"
            }
        }
        _uiState.value = _uiState.value.copy(wrongAttempts = 0)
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
                is PendingAction.PayMortgage -> accountRepository.payMortgageInstallment(
                    mortgageAccountId = action.mortgageAccountId,
                    sourceCheckingId = action.sourceCheckingId,
                    fullPayoff = action.fullPayoff,
                    otp = otpSignature
                )
            }
            when (result) {
                is Result.Success -> {
                    when (action) {
                        is PendingAction.Transfer -> {
                            val committedTx = (result.data as? Transaction) ?: action.transaction
                            val uid = auth.currentUser?.uid ?: ""
                            accountRepository.saveBeneficiary(
                                ownerUserId = uid,
                                accountNumber = committedTx.toAccountNumber,
                                recipientName = committedTx.receiverName.ifBlank { committedTx.toAccountNumber },
                                bankName = committedTx.toBankName
                            )
                            BankingNotificationHelper.notifyTransactionSuccess(appContext, committedTx)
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
                        is PendingAction.PayMortgage -> BankingNotificationHelper.notifyOperationSuccess(
                            appContext,
                            if (action.fullPayoff) "Tất toán khoản vay thành công" else "Thanh toán kỳ trả góp thành công",
                            "Đã thanh toán ${action.amount.toVnd()} cho TK vay ${action.mortgageAccountNumber}."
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
    val uiState by viewModel.uiState.collectAsState()
    var codeInput by remember { mutableStateOf("") }
    var pinUnlockInput by remember { mutableStateOf("") }
    var method by remember { mutableStateOf(TwoFactorMethod.SENT_OTP) }
    var showFaceVerifyDialog by remember { mutableStateOf(false) }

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
                    label = { Text("OTP qua Email", fontSize = 12.sp, fontWeight = FontWeight.SemiBold) },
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
                    label = { Text("SmartOTP", fontSize = 12.sp, fontWeight = FontWeight.SemiBold) },
                    modifier = Modifier.weight(1f)
                )
            }

            val smartOtpPinConfigured = uiState.user?.smartOtpPinHash?.isNotBlank() == true
            val canShowStandardInput = method == TwoFactorMethod.SENT_OTP ||
                (smartOtpPinConfigured && !uiState.isSmartOtpLocked && uiState.isSmartOtpDeviceBound && uiState.unlockedPinForToken != null)

            if (method == TwoFactorMethod.SMART_OTP_PIN && !smartOtpPinConfigured) {
                Spacer(Modifier.height(10.dp))
                Card(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(16.dp)) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Chưa kích hoạt SmartOTP", fontWeight = FontWeight.Bold, fontSize = 15.sp, color = BankBlueDark)
                        Text(
                            "Để đảm bảo chuẩn bảo mật 2FA, bạn không thể tự tạo PIN ngay tại màn hình chuyển khoản. Vui lòng dùng tab 'OTP qua Email' cho giao dịch này hoặc vào Hồ sơ -> Bảo mật để kích hoạt SmartOTP Soft-Token.",
                            fontSize = 12.sp, color = BankTextMuted
                        )
                    }
                }
            } else if (method == TwoFactorMethod.SMART_OTP_PIN && uiState.isSmartOtpLocked) {
                Spacer(Modifier.height(10.dp))
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer)
                ) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("SmartOTP đã bị khóa", fontWeight = FontWeight.Bold, fontSize = 15.sp, color = BankRed)
                        Text(
                            "Bạn đã nhập sai PIN SmartOTP quá ${SecurityCryptoHelper.MAX_PIN_ATTEMPTS} lần. Hãy dùng tab 'OTP qua Email' cho giao dịch này hoặc vào Hồ sơ -> Bảo mật để mở khóa lại bằng Email.",
                            fontSize = 12.sp, color = MaterialTheme.colorScheme.onErrorContainer
                        )
                    }
                }
            } else if (method == TwoFactorMethod.SMART_OTP_PIN && !uiState.isSmartOtpDeviceBound) {
                Spacer(Modifier.height(10.dp))
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(containerColor = Color(0xFFFFFBEB))
                ) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("SmartOTP gắn trên thiết bị khác", fontWeight = FontWeight.Bold, fontSize = 15.sp, color = Color(0xFF92400E))
                        Text(
                            "Soft-Token SmartOTP chỉ hoạt động trên đúng chiếc điện thoại đã kích hoạt để chống lộ PIN khi đăng nhập ở máy lạ. Vui lòng dùng 'OTP qua Email' hoặc vào Hồ sơ -> Bảo mật để kích hoạt lại trên máy này.",
                            fontSize = 12.sp, color = Color(0xFF78350F)
                        )
                    }
                }
            } else if (method == TwoFactorMethod.SMART_OTP_PIN && uiState.unlockedPinForToken == null) {
                Spacer(Modifier.height(10.dp))
                Card(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(16.dp)) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text("Bước 1: Mở khóa SmartOTP Soft-Token", fontWeight = FontWeight.Bold, fontSize = 15.sp, color = BankBlueDark)
                        Text(
                            "Nhập mã PIN 6 số để mở khóa Soft-Token gắn trên thiết bị này và sinh mã SmartOTP động (30s) cho giao dịch.",
                            fontSize = 12.sp, color = BankTextMuted
                        )
                        OutlinedTextField(
                            value = pinUnlockInput,
                            onValueChange = { if (it.length <= 6) pinUnlockInput = it.filter { c -> c.isDigit() } },
                            label = { Text("PIN mở khóa SmartOTP (6 số)") },
                            visualTransformation = PasswordVisualTransformation(),
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        uiState.error?.takeIf { it.isNotBlank() }?.let {
                            Text(it, color = BankRed, fontSize = 12.sp, fontWeight = FontWeight.Medium)
                        }
                        Button(
                            onClick = {
                                val entered = pinUnlockInput
                                pinUnlockInput = ""
                                viewModel.unlockSmartOtpAndGenerateToken(entered, amount, targetAccount)
                            },
                            enabled = pinUnlockInput.length == 6 && !uiState.isLoading,
                            colors = ButtonDefaults.buttonColors(containerColor = BankBlue),
                            modifier = Modifier.fillMaxWidth().height(48.dp)
                        ) {
                            Text("Mở khóa & Sinh mã SmartOTP", fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }

            if (canShowStandardInput) {
                if (method == TwoFactorMethod.SMART_OTP_PIN) {
                    LaunchedEffect(uiState.unlockedPinForToken, amount, targetAccount) {
                        while (uiState.unlockedPinForToken != null) {
                            delay(1000L)
                            viewModel.refreshSmartOtpToken(amount, targetAccount)
                        }
                    }
                    uiState.smartOtpToken?.let { token ->
                        Spacer(Modifier.height(10.dp))
                        Surface(
                            color = BankGold.copy(alpha = 0.18f),
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                Modifier.padding(14.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Text(
                                    "Mã SmartOTP động (gắn thiết bị & giao dịch này)",
                                    fontSize = 11.sp, color = Color.White.copy(alpha = 0.85f)
                                )
                                Text(
                                    token.spacedCode,
                                    fontSize = 26.sp, fontWeight = FontWeight.ExtraBold,
                                    color = BankGold, letterSpacing = 3.sp
                                )
                                Text(
                                    "Hết hạn sau ${token.remainingSeconds}s • Tự đổi mã theo chu kỳ 30s",
                                    fontSize = 11.sp, color = Color.White.copy(alpha = 0.8f)
                                )
                                TextButton(
                                    onClick = { codeInput = token.code },
                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 2.dp)
                                ) {
                                    Text("Điền mã SmartOTP vào ô xác nhận", color = BankGold, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                                }
                            }
                        }
                    }
                } else if (method == TwoFactorMethod.SENT_OTP) {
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
                            viewModel.sendOutOfBandOtp(amount.toVnd())
                        },
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth().height(46.dp)
                    ) {
                        if (uiState.isSendingOtp) {
                            CircularProgressIndicator(Modifier.size(16.dp), color = BankGold, strokeWidth = 2.dp)
                        } else {
                            Icon(Icons.Default.Email, null, tint = BankGold, modifier = Modifier.size(18.dp))
                        }
                        Spacer(Modifier.width(8.dp))
                        Text(
                            when {
                                uiState.isSendingOtp -> "Đang gửi mã OTP về Email..."
                                otpCountdown > 0 -> "Đã gửi OTP qua Email • Chờ ${otpCountdown}s"
                                uiState.sentOtpExpiresAt == 0L -> "Gửi mã OTP về Email"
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
                                TwoFactorMethod.SMART_OTP_PIN -> "Nhập mã SmartOTP 6 số vừa sinh"
                            }
                        )
                    },
                    leadingIcon = { Icon(Icons.Default.Pin, null, tint = Color.White) },
                    visualTransformation = androidx.compose.ui.text.input.VisualTransformation.None,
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
                            viewModel.verifyAndExecute(method, codeInput, amount, targetAccount)
                        }
                    },
                    enabled = codeInput.length == 6 && !uiState.isLoading &&
                        !(method == TwoFactorMethod.SMART_OTP_PIN && uiState.isSmartOtpLocked),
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
