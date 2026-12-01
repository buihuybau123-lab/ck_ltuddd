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
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.face.FaceDetection
import com.google.mlkit.vision.face.FaceDetectorOptions
import com.tdtu.bankingapp.data.model.Account
import com.tdtu.bankingapp.data.model.AccountType
import com.tdtu.bankingapp.data.model.User
import com.tdtu.bankingapp.presentation.auth.FaceVerifyDialog
import com.tdtu.bankingapp.presentation.theme.*
import com.tdtu.bankingapp.util.*
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.io.File

data class CreateAccountRequest(
    val customerId: String,
    val accountType: AccountType,
    val initialBalance: Double,
    val interestRate: Double,
    val termMonths: Int,
    val loanAmount: Double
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

    var otpInput by remember { mutableStateOf("") }
    var otpVerified by remember { mutableStateOf(false) }
    var showFaceVerify by remember { mutableStateOf(false) }
    var errorMsg by remember { mutableStateOf<String?>(null) }

    val hasFullEkyc = customer.isEkycVerified && customer.faceVector.isNotEmpty()

    LaunchedEffect(otpExpiresAt) {
        if (otpExpiresAt <= 0L) return@LaunchedEffect
        while (true) {
            val rem = ((otpExpiresAt - System.currentTimeMillis()) / 1000L).toInt()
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
                                enabled = !isSendingOtp,
                                onClick = {
                                    isSendingOtp = true
                                    errorMsg = null
                                    val code = generateOtp()
                                    activeOtp = code
                                    otpExpiresAt = System.currentTimeMillis() + 60_000L
                                    scope.launch {
                                        val notice = OtpDeliveryHelper.deliverOtp(
                                            context = context,
                                            email = customer.email,
                                            otpCode = code,
                                            amountText = "$actionTitle ($actionDetail)"
                                        )
                                        deliveryNotice = notice
                                        isSendingOtp = false
                                    }
                                },
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                if (isSendingOtp) {
                                    CircularProgressIndicator(Modifier.size(15.dp), strokeWidth = 2.dp)
                                    Spacer(Modifier.width(6.dp))
                                }
                                Text(
                                    if (activeOtp.isEmpty()) "Gửi mã OTP tới khách hàng"
                                    else "Gửi lại OTP ${if (secondsLeft > 0) "(${secondsLeft}s)" else ""}",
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
                                        System.currentTimeMillis() > otpExpiresAt -> errorMsg = "Mã OTP đã hết hạn (60s), vui lòng gửi lại"
                                        otpInput != activeOtp -> errorMsg = "Mã OTP không đúng"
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
                                        "Khách hàng chưa lưu dữ liệu khuôn mặt eKYC. Cần hỗ trợ quét & lưu khuôn mặt eKYC trước khi thực hiện thao tác này.",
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
    onDismiss: () -> Unit,
    onCreate: (CreateAccountRequest) -> Unit
) {
    var selectedType by remember { mutableStateOf(AccountType.CHECKING) }
    var initialBalanceText by remember { mutableStateOf("5000000") }
    var interestRateText by remember { mutableStateOf("6.5") }
    var savingTerm by remember { mutableIntStateOf(12) }
    var mortgageTerm by remember { mutableIntStateOf(120) }
    var loanAmountText by remember { mutableStateOf("200000000") }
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
                            label = { Text("Số dư giải ngân sẵn trên TK (₫)") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            modifier = Modifier.fillMaxWidth(),
                            singleLine = true
                        )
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
                val validationError = when (selectedType) {
                    AccountType.CHECKING -> if (parsedBalance < 0) "Số dư ban đầu không hợp lệ" else null
                    AccountType.SAVING -> when {
                        parsedBalance < 100_000.0 -> "TK Tiết kiệm cần gửi tối thiểu 100.000 ₫"
                        else -> TransactionAnalyticsHelper.validateInterestRate(parsedRate)
                    }
                    AccountType.MORTGAGE -> when {
                        parsedLoan < 1_000_000.0 -> "Số tiền vay tối thiểu 1.000.000 ₫"
                        else -> TransactionAnalyticsHelper.validateInterestRate(parsedRate)
                    }
                }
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
                        loanAmount = if (selectedType == AccountType.MORTGAGE) parsedLoan else 0.0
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
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Checkbox(checked = keepEkyc, onCheckedChange = { keepEkyc = it })
                                Text("Giữ trạng thái đã xác thực eKYC", fontSize = 12.sp)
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
                    isEkycVerified = if (customer.isEkycVerified) keepEkyc else false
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
    val context = LocalContext.current
    var capturedBytes by remember { mutableStateOf<ByteArray?>(null) }
    var capturedBmp by remember { mutableStateOf<Bitmap?>(null) }
    var extractedVector by remember { mutableStateOf<List<Double>>(emptyList()) }
    var faceDetected by remember { mutableStateOf<Boolean?>(null) }
    var isAnalyzing by remember { mutableStateOf(false) }
    var analysisError by remember { mutableStateOf<String?>(null) }
    var tempFile by remember { mutableStateOf<File?>(null) }
    var hasCameraPerm by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
                PackageManager.PERMISSION_GRANTED
        )
    }

    val faceDetector = remember {
        val opts = FaceDetectorOptions.Builder()
            .setPerformanceMode(FaceDetectorOptions.PERFORMANCE_MODE_ACCURATE)
            .setLandmarkMode(FaceDetectorOptions.LANDMARK_MODE_ALL)
            .build()
        FaceDetection.getClient(opts)
    }

    DisposableEffect(Unit) {
        onDispose { faceDetector.close() }
    }

    val permLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted -> hasCameraPerm = granted }

    val cameraLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.TakePicture()
    ) { success ->
        if (success) {
            tempFile?.let { file ->
                val bmp = FaceVectorHelper.decodeAndNormalizePhoto(file)
                if (bmp == null) {
                    faceDetected = false
                    analysisError = "Không đọc được ảnh chụp. Vui lòng chụp lại."
                    return@let
                }
                capturedBmp = bmp
                capturedBytes = FaceVectorHelper.bitmapToJpegBytes(bmp, 85)
                isAnalyzing = true
                faceDetected = null
                analysisError = null
                faceDetector.process(InputImage.fromBitmap(bmp, 0))
                    .addOnSuccessListener { faces ->
                        isAnalyzing = false
                        val first = faces.firstOrNull()
                        if (first == null) {
                            faceDetected = false
                            extractedVector = emptyList()
                            analysisError = "Không phát hiện khuôn mặt. Vui lòng chụp thẳng mặt đủ sáng."
                        } else {
                            val vec = FaceVectorHelper.extractFaceVector(first)
                            if (vec.isEmpty()) {
                                faceDetected = false
                                extractedVector = emptyList()
                                analysisError = "Chưa nhận diện đủ mắt/mũi/miệng — hãy chụp lại thẳng mặt!"
                            } else {
                                faceDetected = true
                                extractedVector = vec
                            }
                        }
                    }
                    .addOnFailureListener {
                        isAnalyzing = false
                        faceDetected = false
                        extractedVector = emptyList()
                        analysisError = "Lỗi phân tích ảnh khuôn mặt. Vui lòng chụp lại."
                    }
            }
        }
    }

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
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(160.dp)
                        .clip(CircleShape)
                        .background(Color(0xFFF1F5F9))
                        .border(
                            3.dp,
                            when (faceDetected) {
                                true -> BankGreen
                                false -> BankRed
                                null -> BankBlue
                            },
                            CircleShape
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    capturedBmp?.let { bmp ->
                        Image(
                            bitmap = bmp.asImageBitmap(),
                            contentDescription = "eKYC Face",
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize().clip(CircleShape)
                        )
                    } ?: Icon(Icons.Default.Face, null, Modifier.size(64.dp), tint = BankTextMuted)
                }

                when {
                    isAnalyzing -> Text("Đang trích xuất đặc trưng ML Kit...", fontSize = 12.sp, color = BankBlue)
                    faceDetected == true && extractedVector.isNotEmpty() -> Text(
                        "Nhận diện khuôn mặt hợp lệ (${extractedVector.size} đặc trưng)",
                        fontSize = 12.sp, color = BankGreen, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center
                    )
                    analysisError != null -> Text(
                        analysisError!!,
                        fontSize = 12.sp, color = BankRed, textAlign = TextAlign.Center
                    )
                    else -> Text(
                        "Chụp ảnh khuôn mặt khách hàng tại quầy để lưu hồ sơ eKYC và cho phép xác thực giao dịch >= 5 triệu ₫.",
                        fontSize = 12.sp, color = BankTextMuted, textAlign = TextAlign.Center
                    )
                }

                OutlinedButton(
                    onClick = {
                        if (!hasCameraPerm) {
                            permLauncher.launch(Manifest.permission.CAMERA)
                            return@OutlinedButton
                        }
                        val file = File(context.cacheDir, "officer_ekyc_${customer.uid}_${System.currentTimeMillis()}.jpg")
                        tempFile = file
                        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
                        cameraLauncher.launch(uri)
                    },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Default.CameraAlt, null, Modifier.size(17.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(if (hasCameraPerm) "Chụp ảnh khuôn mặt KH" else "Cấp quyền Camera")
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val bytes = capturedBytes ?: return@Button
                    onUploadBiometric(bytes, extractedVector)
                },
                enabled = capturedBytes != null && faceDetected == true && extractedVector.isNotEmpty() && !isAnalyzing && !isUploading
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
                OutlinedTextField(
                    value = amountText,
                    onValueChange = { amountText = it.filter { c -> c.isDigit() }; errorMsg = null },
                    label = { Text("Số tiền (₫)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true
                )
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
    val hasBalance = account.balance > 0.0
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Đóng tài khoản tại quầy?", fontWeight = FontWeight.Bold) },
        text = {
            Text(
                if (hasBalance) {
                    "Tài khoản ${account.accountNumber} ($ownerName) đang còn số dư ${account.balance.toVnd()}.\n\nHệ thống yêu cầu khách hàng xác thực OTP + Khuôn mặt và sẽ lập giao dịch rút tất toán toàn bộ số dư về 0 ₫ trước khi đóng tài khoản."
                } else {
                    "Xác nhận đóng tài khoản ${account.accountNumber} của $ownerName (số dư 0 ₫) sau khi khách hàng xác thực OTP + Khuôn mặt?"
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
    onSupportEkyc: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Column {
                Text(customer.fullName, fontWeight = FontWeight.Bold)
                Text("${customer.email} • ${customer.phoneNumber}", fontSize = 12.sp, color = BankTextMuted)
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
                                        },
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 12.sp,
                                        color = BankBlue
                                    )
                                    Text(acc.balance.toVnd(), fontWeight = FontWeight.Bold, fontSize = 12.sp)
                                }
                                Text("STK: ${acc.accountNumber}", fontSize = 11.sp, color = BankTextMuted)
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(onClick = onOpenNewAccount) { Text("Mở thêm TK") }
        },
        dismissButton = {
            Row {
                TextButton(onClick = onSupportEkyc) { Text("eKYC") }
                TextButton(onClick = onDismiss) { Text("Đóng") }
            }
        }
    )
}
