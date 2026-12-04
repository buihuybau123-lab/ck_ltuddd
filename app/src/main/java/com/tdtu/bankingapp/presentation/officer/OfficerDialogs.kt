package com.tdtu.bankingapp.presentation.officer

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.Bitmap
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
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
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import coil.compose.AsyncImage
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.face.FaceDetection
import com.google.mlkit.vision.face.FaceDetectorOptions
import com.tdtu.bankingapp.data.model.Account
import com.tdtu.bankingapp.data.model.AccountType
import com.tdtu.bankingapp.data.model.User
import com.tdtu.bankingapp.presentation.auth.FaceEnrollmentCameraPanel
import com.tdtu.bankingapp.presentation.auth.FaceVerifyDialog
import com.tdtu.bankingapp.presentation.theme.*
import com.tdtu.bankingapp.util.*
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.io.File
import java.util.UUID

data class CreateAccountRequest(
    val customerId: String,
    val accountType: AccountType,
    val initialBalance: Double,
    val interestRate: Double,
    val termMonths: Int,
    val loanAmount: Double,
    val disbursementTargetCheckingId: String = ""
)

/**
 * 2-Step Customer Verification Gate required before any Officer action on a customer's account/profile:
 * Step 1: Out-of-band OTP delivered to the customer's registered email & verified
 * Step 2: Live ML Kit Face Biometric verification against the customer's stored eKYC faceVector
 */
@Composable
fun OfficerCustomerVerifyDialog(
    customer: User,
    actionTitle: String,
    actionDetail: String,
    isOtpOnlyForOnboarding: Boolean = false,
    onDismiss: () -> Unit,
    onRequestEnrollEkyc: () -> Unit,
    onAllVerified: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var activeOtp by remember { mutableStateOf("") }
    var otpExpiresAt by remember { mutableLongStateOf(0L) }
    var secondsLeft by remember { mutableIntStateOf(0) }
    var deliveryNotice by remember { mutableStateOf<String?>(null) }
    var isSendingOtp by remember { mutableStateOf(false) }
    val dialogSessionKey = remember(customer.uid, actionTitle) { "officer_${UUID.randomUUID()}" }

    var otpInput by remember { mutableStateOf("") }
    var wrongAttempts by remember { mutableIntStateOf(0) }
    var otpVerified by remember { mutableStateOf(false) }
    var showFaceVerify by remember { mutableStateOf(false) }
    var errorMsg by remember { mutableStateOf<String?>(null) }

    val hasFullEkyc = customer.isEkycVerified &&
        customer.faceVector.size >= DeepFaceEmbeddingHelper.MIN_DEEP_HYBRID_SIZE

    LaunchedEffect(otpExpiresAt) {
        if (otpExpiresAt <= 0L) return@LaunchedEffect
        while (true) {
            val rem = ((otpExpiresAt - System.currentTimeMillis() + 999L) / 1000L).toInt()
            if (rem <= 0) {
                secondsLeft = 0
                break
            }
            secondsLeft = rem
            delay(1000L)
        }
    }

    if (showFaceVerify) {
        FaceVerifyDialog(
            enrolledVector = customer.faceVector,
            expectedCustomerName = customer.fullName,
            onVerified = {
                showFaceVerify = false
                onAllVerified()
            },
            onDismiss = { showFaceVerify = false }
        )
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Column {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.VerifiedUser, null, tint = BankBlue, modifier = Modifier.size(20.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Xác thực từ Khách hàng", fontWeight = FontWeight.Bold, fontSize = 17.sp)
                }
                Text("${customer.fullName} • ${customer.email}", fontSize = 11.sp, color = BankTextMuted)
            }
        },
        text = {
            Column(
                Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Surface(
                    color = BankBlue.copy(0.06f),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(Modifier.padding(10.dp)) {
                        Text(actionTitle, fontWeight = FontWeight.Bold, fontSize = 13.sp, color = BankBlueDark)
                        Text(actionDetail, fontSize = 12.sp, color = BankTextMuted)
                    }
                }

                // Step 1: Customer OTP Confirmation
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, if (otpVerified) BankGreen.copy(0.4f) else BankCardBorder),
                    color = if (otpVerified) BankGreen.copy(0.06f) else Color.White
                ) {
                    Column(Modifier.fillMaxWidth().padding(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                            Text("Bước 1: Xác nhận mã OTP khách hàng", fontWeight = FontWeight.Bold, fontSize = 12.sp)
                            if (otpVerified) {
                                Icon(Icons.Default.CheckCircle, null, tint = BankGreen, modifier = Modifier.size(18.dp))
                            }
                        }

                        if (!otpVerified) {
                            OutlinedButton(
                                enabled = !isSendingOtp && secondsLeft == 0,
                                onClick = {
                                    val now = System.currentTimeMillis()
                                    if (isSendingOtp || secondsLeft > 0 || now < otpExpiresAt) return@OutlinedButton
                                    if (!OtpDeliveryService.tryAcquireSendSlot(dialogSessionKey, now, OtpDeliveryService.OTP_COOLDOWN_MS)) {
                                        return@OutlinedButton
                                    }
                                    isSendingOtp = true
                                    errorMsg = null
                                    deliveryNotice = null
                                    val code = generateOtp()
                                    activeOtp = code
                                    wrongAttempts = 0
                                    otpExpiresAt = now + OtpDeliveryService.OTP_COOLDOWN_MS
                                    secondsLeft = 60
                                    scope.launch {
                                        val res = OtpDeliveryHelper.deliverOtp(
                                            email = customer.email,
                                            otpCode = code,
                                            amountText = "$actionTitle ($actionDetail)"
                                        )
                                        isSendingOtp = false
                                        if (res.isDelivered) {
                                            deliveryNotice = res.notice
                                        } else {
                                            OtpDeliveryService.releaseSendSlot(dialogSessionKey)
                                            activeOtp = ""
                                            otpExpiresAt = 0L
                                            secondsLeft = 0
                                            errorMsg = res.notice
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
                                        isSendingOtp -> "Đang gửi OTP tới Email KH..."
                                        secondsLeft > 0 -> "Đã gửi OTP tới Email KH (${secondsLeft}s)"
                                        activeOtp.isEmpty() -> "Gửi mã OTP tới Email khách hàng"
                                        else -> "Gửi lại mã OTP tới Email KH"
                                    },
                                    fontSize = 12.sp
                                )
                            }

                            deliveryNotice?.let {
                                Text(it, fontSize = 11.sp, color = BankBlue)
                            }

                            OutlinedTextField(
                                value = otpInput,
                                onValueChange = { if (it.length <= 6) { otpInput = it.filter { c -> c.isDigit() }; errorMsg = null } },
                                label = { Text("Khách hàng nhập mã OTP 6 số") },
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )

                            Button(
                                onClick = {
                                    when {
                                        activeOtp.isEmpty() -> errorMsg = "Vui lòng bấm gửi mã OTP tới khách hàng trước"
                                        wrongAttempts >= OtpDeliveryService.MAX_OTP_WRONG_ATTEMPTS ->
                                            errorMsg = "Đã nhập sai OTP quá ${OtpDeliveryService.MAX_OTP_WRONG_ATTEMPTS} lần! Vui lòng gửi lại mã mới."
                                        System.currentTimeMillis() > otpExpiresAt -> errorMsg = "Mã OTP đã hết hạn (60s), vui lòng gửi lại"
                                        otpInput != activeOtp -> {
                                            wrongAttempts += 1
                                            val remaining = OtpDeliveryService.MAX_OTP_WRONG_ATTEMPTS - wrongAttempts
                                            if (remaining <= 0) {
                                                activeOtp = ""
                                                otpExpiresAt = 0L
                                                secondsLeft = 0
                                                otpInput = ""
                                                errorMsg = "Đã nhập sai OTP quá ${OtpDeliveryService.MAX_OTP_WRONG_ATTEMPTS} lần! Mã OTP đã bị hủy, vui lòng gửi lại mã mới."
                                            } else {
                                                errorMsg = "Mã OTP không đúng (Còn $remaining lần thử)"
                                            }
                                        }
                                        else -> {
                                            otpVerified = true
                                            errorMsg = null
                                            if (isOtpOnlyForOnboarding) {
                                                onAllVerified()
                                            }
                                        }
                                    }
                                },
                                enabled = otpInput.length == 6,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text("Xác nhận OTP bước 1", fontSize = 12.sp)
                            }
                        } else {
                            Text("Đã xác nhận mã OTP từ khách hàng.", fontSize = 12.sp, color = BankGreen, fontWeight = FontWeight.Medium)
                        }
                    }
                }

                // Step 2: Live Customer Face Biometric Match
                if (!isOtpOnlyForOnboarding) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, BankCardBorder),
                        color = if (otpVerified) Color.White else Color(0xFFF8FAFC)
                    ) {
                        Column(Modifier.fillMaxWidth().padding(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text("Bước 2: Xác thực sinh trắc học (Khuôn mặt eKYC)", fontWeight = FontWeight.Bold, fontSize = 12.sp)
                            when {
                                !otpVerified -> Text(
                                    "Hoàn tất Bước 1 (OTP) để mở khóa bước quét khuôn mặt khách hàng.",
                                    fontSize = 11.sp, color = BankTextMuted
                                )
                                !hasFullEkyc -> {
                                    Text(
                                        "Khách hàng chưa có dữ liệu khuôn mặt InsightFace ArcFace (524 chiều). Cần hỗ trợ quét & lưu eKYC trước khi thực hiện thao tác này.",
                                        fontSize = 11.sp, color = BankRed
                                    )
                                    OutlinedButton(
                                        onClick = onRequestEnrollEkyc,
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Icon(Icons.Default.Face, null, Modifier.size(16.dp))
                                        Spacer(Modifier.width(6.dp))
                                        Text("Hỗ trợ đăng ký eKYC ngay", fontSize = 12.sp)
                                    }
                                }
                                else -> {
                                    Button(
                                        onClick = { showFaceVerify = true },
                                        colors = ButtonDefaults.buttonColors(containerColor = BankGold),
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Icon(Icons.Default.Face, null, tint = BankBlueDark, modifier = Modifier.size(18.dp))
                                        Spacer(Modifier.width(6.dp))
                                        Text(
                                            "Quét khuôn mặt KH để hoàn tất",
                                            color = BankBlueDark,
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 12.sp
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                errorMsg?.let {
                    Text(it, color = BankRed, fontSize = 12.sp, fontWeight = FontWeight.Medium)
                }
            }
        },
        confirmButton = {},
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Hủy thao tác") }
        }
    )
}

@Composable
fun CreateAccountForCustomerDialog(
    customer: User,
    customerCheckingAccounts: List<Account>,
    onDismiss: () -> Unit,
    onCreate: (CreateAccountRequest) -> Unit
) {
    var selectedType by remember { mutableStateOf(AccountType.CHECKING) }
    var initialBalanceText by remember { mutableStateOf("5000000") }
    var interestRateText by remember { mutableStateOf("6.5") }
    var savingTerm by remember { mutableIntStateOf(12) }
    var mortgageTerm by remember { mutableIntStateOf(120) }
    var loanAmountText by remember { mutableStateOf("200000000") }
    var selectedDisburseCheckingId by remember(customerCheckingAccounts) {
        mutableStateOf(customerCheckingAccounts.firstOrNull()?.accountId ?: "")
    }
    var errorMsg by remember { mutableStateOf<String?>(null) }

    val parsedBalance = initialBalanceText.toDoubleOrNull() ?: 0.0
    val parsedRate = interestRateText.toDoubleOrNull()
    val parsedLoan = loanAmountText.toDoubleOrNull() ?: 0.0

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Column {
                Text("Mở tài khoản tại quầy", fontWeight = FontWeight.Bold, fontSize = 18.sp)
                Text("Khách hàng: ${customer.fullName}", fontSize = 12.sp, color = BankTextMuted)
            }
        },
        text = {
            Column(
                Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text("Loại tài khoản:", fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    AccountType.entries.forEach { type ->
                        FilterChip(
                            selected = selectedType == type,
                            onClick = {
                                selectedType = type
                                errorMsg = null
                                when (type) {
                                    AccountType.CHECKING -> initialBalanceText = "5000000"
                                    AccountType.SAVING -> {
                                        initialBalanceText = "10000000"
                                        interestRateText = "6.5"
                                    }
                                    AccountType.MORTGAGE -> {
                                        initialBalanceText = "0"
                                        interestRateText = "8.5"
                                    }
                                }
                            },
                            label = {
                                Text(
                                    when (type) {
                                        AccountType.CHECKING -> "Thanh toán"
                                        AccountType.SAVING -> "Tiết kiệm"
                                        AccountType.MORTGAGE -> "Vay thế chấp"
                                    },
                                    fontSize = 11.sp
                                )
                            }
                        )
                    }
                }

                when (selectedType) {
                    AccountType.CHECKING -> {
                        OutlinedTextField(
                            value = initialBalanceText,
                            onValueChange = { initialBalanceText = it.filter { c -> c.isDigit() }; errorMsg = null },
                            label = { Text("Số dư nạp mở tài khoản (₫)") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            modifier = Modifier.fillMaxWidth(),
                            singleLine = true
                        )
                        if (parsedBalance > 0.0) {
                            Text("Bằng chữ: ${parsedBalance.toVndWords()}", fontSize = 11.sp, color = BankBlue)
                        }
                        Text("Tài khoản thanh toán không áp dụng lãi suất (0%/năm).", fontSize = 11.sp, color = BankTextMuted)
                    }
                    AccountType.SAVING -> {
                        OutlinedTextField(
                            value = initialBalanceText,
                            onValueChange = { initialBalanceText = it.filter { c -> c.isDigit() }; errorMsg = null },
                            label = { Text("Số tiền gửi ban đầu (₫)") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            modifier = Modifier.fillMaxWidth(),
                            singleLine = true
                        )
                        if (parsedBalance > 0.0) {
                            Text("Bằng chữ: ${parsedBalance.toVndWords()}", fontSize = 11.sp, color = BankBlue)
                        }
                        OutlinedTextField(
                            value = interestRateText,
                            onValueChange = { interestRateText = it; errorMsg = null },
                            label = { Text("Lãi suất tiết kiệm (%/năm)") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            modifier = Modifier.fillMaxWidth(),
                            singleLine = true
                        )
                        Text("Kỳ hạn gửi:", fontSize = 12.sp, fontWeight = FontWeight.Medium)
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            listOf(3, 6, 12, 24).forEach { m ->
                                FilterChip(
                                    selected = savingTerm == m,
                                    onClick = { savingTerm = m },
                                    label = { Text("${m}T", fontSize = 11.sp) }
                                )
                            }
                        }
                        if (parsedBalance > 0 && parsedRate != null && parsedRate > 0) {
                            val estMonthly = parsedBalance * (parsedRate / 100.0) / 12.0
                            Surface(color = BankGreen.copy(0.08f), shape = RoundedCornerShape(10.dp)) {
                                Text(
                                    "Lãi dự kiến: ${estMonthly.toVnd()}/tháng",
                                    fontSize = 12.sp,
                                    color = BankGreen,
                                    fontWeight = FontWeight.SemiBold,
                                    modifier = Modifier.fillMaxWidth().padding(10.dp)
                                )
                            }
                        }
                    }
                    AccountType.MORTGAGE -> {
                        OutlinedTextField(
                            value = loanAmountText,
                            onValueChange = { loanAmountText = it.filter { c -> c.isDigit() }; errorMsg = null },
                            label = { Text("Số tiền vay gốc (₫)") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            modifier = Modifier.fillMaxWidth(),
                            singleLine = true
                        )
                        if (parsedLoan > 0.0) {
                            Text("Vay bằng chữ: ${parsedLoan.toVndWords()}", fontSize = 11.sp, color = BankBlue)
                        }
                        OutlinedTextField(
                            value = interestRateText,
                            onValueChange = { interestRateText = it; errorMsg = null },
                            label = { Text("Lãi suất vay (%/năm)") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            modifier = Modifier.fillMaxWidth(),
                            singleLine = true
                        )
                        Text("Kỳ hạn vay:", fontSize = 12.sp, fontWeight = FontWeight.Medium)
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            listOf(60, 120, 180, 240).forEach { m ->
                                FilterChip(
                                    selected = mortgageTerm == m,
                                    onClick = { mortgageTerm = m },
                                    label = { Text("${m / 12}N", fontSize = 11.sp) }
                                )
                            }
                        }
                        OutlinedTextField(
                            value = initialBalanceText,
                            onValueChange = { initialBalanceText = it.filter { c -> c.isDigit() }; errorMsg = null },
                            label = { Text("Giải ngân vào TK Thanh toán (₫)") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            modifier = Modifier.fillMaxWidth(),
                            singleLine = true
                        )
                        if (parsedBalance > 0.0) {
                            Text("Giải ngân: ${parsedBalance.toVndWords()}", fontSize = 11.sp, color = BankBlue)
                            if (customerCheckingAccounts.isEmpty()) {
                                Text(
                                    "Khách hàng chưa có TK Thanh toán (Checking) đang hoạt động. Mở TK Checking trước hoặc nhập 0 ₫ nếu giải ngân tiền mặt tại quầy.",
                                    fontSize = 11.sp, color = BankRed
                                )
                            } else {
                                Text("Chọn TK Checking nhận tiền giải ngân:", fontSize = 11.sp, fontWeight = FontWeight.Medium)
                                customerCheckingAccounts.forEach { ch ->
                                    Row(
                                        Modifier.fillMaxWidth()
                                            .clickable { selectedDisburseCheckingId = ch.accountId; errorMsg = null }
                                            .padding(vertical = 2.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        RadioButton(
                                            selected = selectedDisburseCheckingId == ch.accountId,
                                            onClick = { selectedDisburseCheckingId = ch.accountId; errorMsg = null }
                                        )
                                        Text(
                                            "${ch.accountNumber} (${ch.balance.toVnd()})",
                                            fontSize = 12.sp
                                        )
                                    }
                                }
                            }
                        } else {
                            Text(
                                "Tài khoản vay luôn ghi nợ gốc (${parsedLoan.toVnd()}) với số dư TK = 0 ₫.",
                                fontSize = 11.sp, color = BankTextMuted
                            )
                        }
                        if (parsedLoan > 0 && parsedRate != null && parsedRate > 0) {
                            val estMonthly = TransactionAnalyticsHelper.calculateMortgageMonthlyPayment(
                                parsedLoan, parsedRate, mortgageTerm
                            )
                            Surface(color = Color(0xFF7C3AED).copy(0.08f), shape = RoundedCornerShape(10.dp)) {
                                Text(
                                    "Trả ước tính: ${estMonthly.toVnd()}/tháng (${(estMonthly / 2.0).toVnd()}/2 tuần)",
                                    fontSize = 12.sp,
                                    color = Color(0xFF6D28D9),
                                    fontWeight = FontWeight.SemiBold,
                                    modifier = Modifier.fillMaxWidth().padding(10.dp)
                                )
                            }
                        }
                    }
                }

                errorMsg?.let { Text(it, color = BankRed, fontSize = 12.sp, fontWeight = FontWeight.Medium) }
            }
        },
        confirmButton = {
            Button(onClick = {
                val targetCheckingId = if (selectedType == AccountType.MORTGAGE && parsedBalance > 0.0) {
                    selectedDisburseCheckingId
                } else ""
                val validationError = TransactionAnalyticsHelper.validateAccountOpeningRequest(
                    customer,
                    selectedType,
                    parsedBalance,
                    if (selectedType == AccountType.MORTGAGE) parsedLoan else 0.0,
                    if (selectedType == AccountType.CHECKING) null else parsedRate,
                    targetCheckingId
                )
                if (validationError != null) {
                    errorMsg = validationError
                    return@Button
                }
                onCreate(
                    CreateAccountRequest(
                        customerId = customer.uid,
                        accountType = selectedType,
                        initialBalance = parsedBalance,
                        interestRate = if (selectedType == AccountType.CHECKING) 0.0 else (parsedRate ?: 6.5),
                        termMonths = when (selectedType) {
                            AccountType.CHECKING -> 0
                            AccountType.SAVING -> savingTerm
                            AccountType.MORTGAGE -> mortgageTerm
                        },
                        loanAmount = if (selectedType == AccountType.MORTGAGE) parsedLoan else 0.0,
                        disbursementTargetCheckingId = targetCheckingId
                    )
                )
            }) { Text("Tiếp tục xác thực KH") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Hủy") } }
    )
}

@Composable
fun EditCustomerDialog(
    customer: User,
    allCustomers: List<User>,
    onDismiss: () -> Unit,
    onRequestEkycSupport: () -> Unit,
    onSave: (User) -> Unit
) {
    var name by remember { mutableStateOf(customer.fullName) }
    var phone by remember { mutableStateOf(customer.phoneNumber) }
    var nationalId by remember { mutableStateOf(customer.nationalId) }
    var dob by remember { mutableStateOf(customer.dateOfBirth) }
    var address by remember { mutableStateOf(customer.address) }
    var keepEkyc by remember { mutableStateOf(customer.isEkycVerified) }
    var errorMsg by remember { mutableStateOf<String?>(null) }

    val hasBiometric = customer.faceVector.isNotEmpty() || customer.faceImageUrl.isNotBlank()
    val legalIdentityChanged = name.trim() != customer.fullName.trim() ||
        nationalId.trim() != customer.nationalId.trim()

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Cập nhật hồ sơ khách hàng", fontWeight = FontWeight.Bold) },
        text = {
            Column(
                Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(
                    name, { name = it; errorMsg = null },
                    label = { Text("Họ và tên *") }, singleLine = true, modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    phone, { phone = it.filter { c -> c.isDigit() }; errorMsg = null },
                    label = { Text("Số điện thoại *") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                    singleLine = true, modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    nationalId, { nationalId = it.filter { c -> c.isDigit() }; errorMsg = null },
                    label = { Text("Số CCCD / CMND") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true, modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    dob, { dob = it },
                    label = { Text("Ngày sinh (DD/MM/YYYY)") },
                    singleLine = true, modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    address, { address = it },
                    label = { Text("Địa chỉ") }, singleLine = true, modifier = Modifier.fillMaxWidth()
                )

                Surface(
                    color = if (customer.isEkycVerified && hasBiometric) BankGreen.copy(0.08f) else Color(0xFFFFFBEB),
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(
                        1.dp,
                        if (customer.isEkycVerified && hasBiometric) BankGreen.copy(0.3f) else Color(0xFFFDE68A)
                    )
                ) {
                    Column(Modifier.fillMaxWidth().padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            when {
                                customer.isEkycVerified && hasBiometric -> "eKYC hợp lệ • Đã lưu dữ liệu khuôn mặt"
                                customer.isEkycVerified -> "Cảnh báo: Thiếu vector khuôn mặt!"
                                else -> "Khách hàng chưa hoàn tất eKYC sinh trắc học"
                            },
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = if (customer.isEkycVerified && hasBiometric) BankGreen else Color(0xFFB45309)
                        )
                        OutlinedButton(
                            onClick = onRequestEkycSupport,
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(10.dp)
                        ) {
                            Icon(Icons.Default.Face, null, Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(
                                if (hasBiometric) "Chụp cập nhật lại eKYC" else "Hỗ trợ quét khuôn mặt eKYC",
                                fontSize = 12.sp
                            )
                        }
                        if (customer.isEkycVerified) {
                            if (legalIdentityChanged) {
                                Text(
                                    "Thay đổi Họ tên hoặc số CCCD sẽ hủy trạng thái eKYC hiện tại — khách cần quét lại khuôn mặt.",
                                    fontSize = 11.sp, color = BankRed, fontWeight = FontWeight.Medium
                                )
                            } else {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Checkbox(checked = keepEkyc, onCheckedChange = { keepEkyc = it })
                                    Text("Giữ trạng thái đã xác thực eKYC", fontSize = 12.sp)
                                }
                            }
                        }
                    }
                }

                errorMsg?.let { Text(it, color = BankRed, fontSize = 12.sp, fontWeight = FontWeight.Medium) }
            }
        },
        confirmButton = {
            Button(onClick = {
                val err = TransactionAnalyticsHelper.validateCustomerProfile(name, phone, nationalId)
                if (err != null) {
                    errorMsg = err
                    return@Button
                }
                val updated = User(customer).apply {
                    fullName = name.trim()
                    phoneNumber = phone.trim()
                    this.nationalId = nationalId.trim()
                    dateOfBirth = dob.trim()
                    this.address = address.trim()
                    isEkycVerified = if (customer.isEkycVerified && !legalIdentityChanged) keepEkyc else false
                }
                val dupErr = TransactionAnalyticsHelper.validateDuplicateCustomerIdentity(allCustomers, updated)
                if (dupErr != null) {
                    errorMsg = dupErr
                    return@Button
                }
                onSave(updated)
            }) { Text("Tiếp tục xác thực KH") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Hủy") } }
    )
}

@Composable
fun OfficerEkycSupportDialog(
    customer: User,
    isUploading: Boolean,
    onDismiss: () -> Unit,
    onUploadBiometric: (imageBytes: ByteArray, faceVector: List<Double>) -> Unit
) {
    var capturedBytes by remember { mutableStateOf<ByteArray?>(null) }
    var extractedVector by remember { mutableStateOf<List<Double>>(emptyList()) }
    var isCaptureValid by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Column {
                Text("Hỗ trợ eKYC sinh trắc học", fontWeight = FontWeight.Bold, fontSize = 17.sp)
                Text("Khách hàng: ${customer.fullName}", fontSize = 12.sp, color = BankTextMuted)
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                FaceEnrollmentCameraPanel(
                    previewSize = 175.dp,
                    darkSurface = false,
                    onResultChanged = { bytes, vec, valid ->
                        capturedBytes = bytes
                        extractedVector = vec
                        isCaptureValid = valid
                    }
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val bytes = capturedBytes ?: return@Button
                    onUploadBiometric(bytes, extractedVector)
                },
                enabled = capturedBytes != null && isCaptureValid &&
                    extractedVector.size >= DeepFaceEmbeddingHelper.MIN_DEEP_HYBRID_SIZE && !isUploading
            ) {
                if (isUploading) CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                else Text("Lưu hồ sơ eKYC")
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Đóng") } }
    )
}

@Composable
fun EditRateDialog(
    account: Account,
    ownerName: String,
    onDismiss: () -> Unit,
    onSave: (Double) -> Unit
) {
    val isMortgage = account.toAccountType() == AccountType.MORTGAGE
    val initialRate = if (isMortgage) account.loanInterestRate else account.interestRate
    var rateText by remember { mutableStateOf(initialRate.toString()) }
    var errorMsg by remember { mutableStateOf<String?>(null) }

    val parsedRate = rateText.toDoubleOrNull()

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Column {
                Text(
                    if (isMortgage) "Điều chỉnh lãi suất Vay" else "Điều chỉnh lãi suất Tiết kiệm",
                    fontWeight = FontWeight.Bold,
                    fontSize = 17.sp
                )
                Text("STK ${account.accountNumber} • $ownerName", fontSize = 12.sp, color = BankTextMuted)
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = rateText,
                    onValueChange = { rateText = it; errorMsg = null },
                    label = { Text("Lãi suất mới (%/năm)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true
                )
                if (parsedRate != null && parsedRate in 0.1..30.0) {
                    if (isMortgage) {
                        val months = account.remainingMonths.coerceAtLeast(1)
                        val newMonthly = TransactionAnalyticsHelper.calculateMortgageMonthlyPayment(
                            account.loanAmount, parsedRate, months
                        )
                        Text(
                            "Trả hàng tháng mới: ${newMonthly.toVnd()} (trước: ${account.monthlyPayment.toVnd()})",
                            fontSize = 12.sp, color = Color(0xFF6D28D9), fontWeight = FontWeight.Medium
                        )
                    } else {
                        val newProfit = account.balance * (parsedRate / 100.0) / 12.0
                        Text(
                            "Lãi dự kiến/tháng mới: ${newProfit.toVnd()}",
                            fontSize = 12.sp, color = BankGreen, fontWeight = FontWeight.Medium
                        )
                    }
                }
                errorMsg?.let { Text(it, color = BankRed, fontSize = 12.sp) }
            }
        },
        confirmButton = {
            Button(onClick = {
                val err = TransactionAnalyticsHelper.validateInterestRate(parsedRate)
                if (err != null) {
                    errorMsg = err
                    return@Button
                }
                onSave(parsedRate!!)
            }) { Text("Tiếp tục xác thực KH") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Hủy") } }
    )
}

@Composable
fun CounterTransactionDialog(
    account: Account,
    ownerName: String,
    isDeposit: Boolean,
    onDismiss: () -> Unit,
    onConfirm: (amount: Double) -> Unit
) {
    var amountText by remember { mutableStateOf("") }
    var errorMsg by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Column {
                Text(if (isDeposit) "Nạp tiền tại quầy" else "Rút tiền tại quầy", fontWeight = FontWeight.Bold)
                Text("STK ${account.accountNumber} • $ownerName", fontSize = 12.sp, color = BankTextMuted)
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Số dư hiện tại: ${account.balance.toVnd()}", fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                if (account.toAccountType() == AccountType.SAVING && !isDeposit) {
                    Text(
                        "Lưu ý: Rút trước hạn từ sổ Tiết kiệm áp dụng lãi suất không kỳ hạn ${TransactionAnalyticsHelper.DEMAND_SAVING_EARLY_ANNUAL_RATE}%/năm.",
                        fontSize = 11.sp, color = Color(0xFFB45309)
                    )
                }
                OutlinedTextField(
                    value = amountText,
                    onValueChange = { amountText = it.filter { c -> c.isDigit() }; errorMsg = null },
                    label = { Text("Số tiền (₫)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true
                )
                val parsedAmt = amountText.toDoubleOrNull() ?: 0.0
                if (parsedAmt > 0.0) {
                    Text("Bằng chữ: ${parsedAmt.toVndWords()}", fontSize = 11.sp, color = BankBlue, fontWeight = FontWeight.Medium)
                }
                errorMsg?.let { Text(it, color = BankRed, fontSize = 12.sp) }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val amt = amountText.toDoubleOrNull() ?: 0.0
                    when {
                        amt < 10_000.0 -> errorMsg = "Số tiền giao dịch tối thiểu 10.000 ₫"
                        !isDeposit && amt > account.balance -> errorMsg = "Số dư tài khoản không đủ để rút"
                        else -> onConfirm(amt)
                    }
                },
                colors = ButtonDefaults.buttonColors(containerColor = if (isDeposit) BankGreen else BankRed)
            ) { Text("Tiếp tục xác thực KH") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Hủy") } }
    )
}

@Composable
fun CloseAccountConfirmDialog(
    account: Account,
    ownerName: String,
    onDismiss: () -> Unit,
    onConfirmClose: () -> Unit
) {
    val blockReason = TransactionAnalyticsHelper.validateAccountClosure(account)
    val hasBalance = account.balance > 0.0
    if (blockReason != null) {
        AlertDialog(
            onDismissRequest = onDismiss,
            title = { Text("Không thể đóng tài khoản", fontWeight = FontWeight.Bold) },
            text = {
                Text(
                    if (account.toAccountType() == AccountType.MORTGAGE) {
                        "Tài khoản vay ${account.accountNumber} ($ownerName) hiện còn dư nợ ${account.loanAmount.toVnd()} (${account.remainingMonths} kỳ).\n\n$blockReason"
                    } else {
                        "Tài khoản ${account.accountNumber} ($ownerName): $blockReason"
                    }
                )
            },
            confirmButton = {
                TextButton(onClick = onDismiss) { Text("Đóng") }
            }
        )
        return
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Đóng tài khoản tại quầy?", fontWeight = FontWeight.Bold) },
        text = {
            Text(
                if (hasBalance) {
                    "Tài khoản ${account.accountNumber} ($ownerName) đang còn số dư ${account.balance.toVnd()}.\n\nHệ thống yêu cầu khách hàng xác thực OTP + Khuôn mặt, lập giao dịch rút tất toán toàn bộ số dư về 0 ₫ và chuyển tài khoản sang trạng thái ĐÃ ĐÓNG (vẫn lưu toàn bộ lịch sử giao dịch)."
                } else {
                    "Xác nhận chuyển tài khoản ${account.accountNumber} của $ownerName (số dư 0 ₫) sang trạng thái ĐÃ ĐÓNG (vẫn lưu toàn bộ lịch sử giao dịch) sau khi khách hàng xác thực OTP + Khuôn mặt?"
                }
            )
        },
        confirmButton = {
            Button(
                onClick = onConfirmClose,
                colors = ButtonDefaults.buttonColors(containerColor = BankRed)
            ) {
                Text("Tiếp tục xác thực KH")
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Hủy") } }
    )
}

@Composable
fun CustomerAccountsSheetDialog(
    customer: User,
    customerAccounts: List<Account>,
    onDismiss: () -> Unit,
    onOpenNewAccount: () -> Unit,
    onSupportEkyc: () -> Unit,
    onToggleLock: () -> Unit
) {
    val avatarBmp = remember(customer.faceImageUrl) {
        FaceVectorHelper.decodeDataUriBitmap(customer.faceImageUrl)
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier.size(42.dp).clip(CircleShape).background(BankBlue),
                    contentAlignment = Alignment.Center
                ) {
                    when {
                        avatarBmp != null -> Image(
                            bitmap = avatarBmp.asImageBitmap(),
                            contentDescription = "Avatar KH",
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize().clip(CircleShape)
                        )
                        customer.faceImageUrl.startsWith("http") -> AsyncImage(
                            model = customer.faceImageUrl,
                            contentDescription = "Avatar KH",
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize().clip(CircleShape)
                        )
                        else -> Icon(Icons.Default.Person, null, tint = Color.White, modifier = Modifier.size(22.dp))
                    }
                }
                Spacer(Modifier.width(10.dp))
                Column {
                    Text(customer.fullName, fontWeight = FontWeight.Bold)
                    Text("${customer.email} • ${customer.phoneNumber}", fontSize = 12.sp, color = BankTextMuted)
                }
            }
        },
        text = {
            Column(
                Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (customer.nationalId.isNotBlank()) {
                    Text("CCCD: ${customer.nationalId}", fontSize = 12.sp, color = BankTextMuted)
                }
                OutlinedButton(
                    onClick = onToggleLock,
                    border = BorderStroke(1.dp, if (customer.isActive) BankRed else BankGreen),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(
                        if (customer.isActive) Icons.Default.Lock else Icons.Default.LockOpen,
                        null,
                        tint = if (customer.isActive) BankRed else BankGreen,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        if (customer.isActive) "Khóa tài khoản đăng nhập KH" else "Mở khóa tài khoản KH",
                        fontSize = 12.sp,
                        color = if (customer.isActive) BankRed else BankGreen
                    )
                }
                Text("Danh sách tài khoản (${customerAccounts.size}):", fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                if (customerAccounts.isEmpty()) {
                    Text("Khách hàng chưa có tài khoản nào.", fontSize = 12.sp, color = BankTextMuted)
                } else {
                    customerAccounts.forEach { acc ->
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = Color(0xFFF8FAFC),
                            border = BorderStroke(1.dp, BankCardBorder)
                        ) {
                            Column(Modifier.fillMaxWidth().padding(10.dp)) {
                                Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) {
                                    Text(
                                        when (acc.toAccountType()) {
                                            AccountType.CHECKING -> "Thanh toán"
                                            AccountType.SAVING -> "Tiết kiệm (${acc.interestRate}%)"
                                            AccountType.MORTGAGE -> "Vay (${acc.loanInterestRate}%)"
                                        } + if (!acc.isActive) " • ĐÃ ĐÓNG" else "",
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 12.sp,
                                        color = if (acc.isActive) BankBlue else BankRed
                                    )
                                    Text(acc.balance.toVnd(), fontWeight = FontWeight.Bold, fontSize = 12.sp)
                                }
                                Text("STK: ${acc.accountNumber}", fontSize = 11.sp, color = BankTextMuted)
                                Text(
                                    BankingFormatters.formatAccountActivityLine(
                                        acc.resolveOpenedAtMillis(),
                                        System.currentTimeMillis()
                                    ),
                                    fontSize = 11.sp,
                                    color = BankTextMuted
                                )
                                if (acc.balance > 0.0) {
                                    Text("Bằng chữ: ${acc.balance.toVndWords()}", fontSize = 10.sp, color = BankTextMuted)
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = onOpenNewAccount,
                enabled = customer.isActive
            ) { Text("Mở thêm TK") }
        },
        dismissButton = {
            Row {
                TextButton(
                    onClick = onSupportEkyc,
                    enabled = customer.isActive
                ) { Text("eKYC") }
                TextButton(onClick = onDismiss) { Text("Đóng") }
            }
        }
    )
}

@Composable
fun CreditSavingInterestDialog(
    account: Account,
    ownerName: String,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit
) {
    val bd = TransactionAnalyticsHelper.calculateSavingInterest(
        account.balance,
        account.interestRate,
        if (account.savingTermMonths > 0) account.savingTermMonths else 12
    )
    val periodErr = TransactionAnalyticsHelper.validateSavingInterestCredit(account, System.currentTimeMillis())
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Chi trả lãi tiết kiệm (1 tháng)") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Khách hàng: $ownerName", fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                Text("STK Tiết kiệm: ${account.accountNumber}", fontSize = 12.sp, color = BankTextMuted)
                HorizontalDivider()
                Text("Số dư gốc hiện tại: ${account.balance.toVnd()}", fontSize = 12.sp)
                Text("Lãi suất áp dụng: ${account.interestRate}%/năm", fontSize = 12.sp)
                Text(
                    "Tiền lãi kỳ 1 tháng được cộng: +${bd.monthlyInterest.toVnd()}",
                    fontSize = 13.sp, fontWeight = FontWeight.Bold, color = BankGreen
                )
                Text(
                    "Số dư mới dự kiến: ${(account.balance + bd.monthlyInterest).toVnd()}",
                    fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = BankBlueDark
                )
                if (periodErr != null) {
                    Text(periodErr, fontSize = 12.sp, color = BankRed, fontWeight = FontWeight.Medium)
                }
            }
        },
        confirmButton = {
            Button(
                onClick = onConfirm,
                enabled = periodErr == null && bd.monthlyInterest > 0.0
            ) { Text("Chốt & Cộng lãi") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Hủy") } }
    )
}
