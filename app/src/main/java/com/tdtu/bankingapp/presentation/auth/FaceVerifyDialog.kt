package com.tdtu.bankingapp.presentation.auth

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Cameraswitch
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Face
import androidx.compose.material.icons.filled.RemoveRedEye
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.face.FaceDetection
import com.google.mlkit.vision.face.FaceDetectorOptions
import com.tdtu.bankingapp.presentation.theme.BankBlue
import com.tdtu.bankingapp.presentation.theme.BankBlueDark
import com.tdtu.bankingapp.presentation.theme.BankGold
import com.tdtu.bankingapp.presentation.theme.BankGreen
import com.tdtu.bankingapp.presentation.theme.BankRed
import com.tdtu.bankingapp.util.DeepFaceEmbeddingHelper
import com.tdtu.bankingapp.util.FaceVectorHelper
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong
import kotlin.math.abs

private enum class VerifyStage {
    IDENTITY,
    BLINK_LIVENESS,
    VERIFIED
}

@Composable
fun FaceVerifyDialog(
    enrolledVector: List<Double>,
    expectedCustomerName: String? = null,
    onVerified: () -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    var hasPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
                PackageManager.PERMISSION_GRANTED
        )
    }
    var useFrontCamera by remember { mutableStateOf(true) }
    var stage by remember { mutableStateOf(VerifyStage.IDENTITY) }
    var blinkClosedSeen by remember { mutableStateOf(false) }
    var statusText by remember { mutableStateOf("Bước 1/2: Nhìn thẳng vào khung tròn để quét Deep AI...") }
    var isMismatch by remember { mutableStateOf(false) }
    var consecutiveMatches by remember { mutableIntStateOf(0) }

    val hasDeepEnrolledProfile = enrolledVector.size >= DeepFaceEmbeddingHelper.MIN_DEEP_HYBRID_SIZE

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted -> hasPermission = granted }

    LaunchedEffect(Unit) {
        if (hasDeepEnrolledProfile && !hasPermission) {
            permissionLauncher.launch(Manifest.permission.CAMERA)
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color(0xFF0A1142))
        ) {
            if (!hasDeepEnrolledProfile) {
                Column(
                    modifier = Modifier.fillMaxSize().padding(28.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    Icon(Icons.Default.Warning, null, tint = BankGold, modifier = Modifier.size(64.dp))
                    Spacer(Modifier.height(16.dp))
                    Text(
                        if (enrolledVector.isEmpty()) "Chưa có dữ liệu khuôn mặt eKYC"
                        else "Hồ sơ eKYC cũ chưa đạt chuẩn Deep AI",
                        color = Color.White,
                        fontWeight = FontWeight.Bold,
                        fontSize = 18.sp,
                        textAlign = TextAlign.Center
                    )
                    Spacer(Modifier.height(10.dp))
                    Text(
                        if (enrolledVector.isEmpty()) {
                            "Tài khoản chưa lưu dữ liệu khuôn mặt Deep AI MobileFaceNet (204 chiều). Vui lòng vào Hồ sơ -> Quét eKYC trước khi xác thực."
                        } else {
                            "Hồ sơ hiện tại chỉ có ${enrolledVector.size} điểm đo cũ (chuẩn Deep AI mới yêu cầu 204 chiều MobileFaceNet + Liveness). Vui lòng vào Hồ sơ -> Cập nhật eKYC để quét lại 1 lần."
                        },
                        color = Color.White.copy(0.82f),
                        fontSize = 13.sp,
                        textAlign = TextAlign.Center
                    )
                    Spacer(Modifier.height(22.dp))
                    Button(
                        onClick = onDismiss,
                        colors = ButtonDefaults.buttonColors(containerColor = BankGold)
                    ) {
                        Text("Đã hiểu, quay lại", color = BankBlueDark, fontWeight = FontWeight.Bold)
                    }
                }
            } else if (hasPermission) {
                val cameraExecutor = remember { Executors.newSingleThreadExecutor() }
                val faceDetector = remember {
                    val opts = FaceDetectorOptions.Builder()
                        .setPerformanceMode(FaceDetectorOptions.PERFORMANCE_MODE_ACCURATE)
                        .setLandmarkMode(FaceDetectorOptions.LANDMARK_MODE_ALL)
                        .setClassificationMode(FaceDetectorOptions.CLASSIFICATION_MODE_ALL)
                        .build()
                    FaceDetection.getClient(opts)
                }
                val lastAnalyzedAtMs = remember { AtomicLong(0L) }
                val verifiedDispatched = remember { AtomicBoolean(false) }

                DisposableEffect(Unit) {
                    onDispose {
                        try {
                            ProcessCameraProvider.getInstance(context).get().unbindAll()
                        } catch (_: Exception) {
                        }
                        cameraExecutor.shutdown()
                        faceDetector.close()
                    }
                }

                val previewView = remember {
                    PreviewView(context).apply {
                        implementationMode = PreviewView.ImplementationMode.COMPATIBLE
                        scaleType = PreviewView.ScaleType.FILL_CENTER
                    }
                }

                LaunchedEffect(useFrontCamera) {
                    stage = VerifyStage.IDENTITY
                    blinkClosedSeen = false
                    consecutiveMatches = 0
                    isMismatch = false
                    statusText = "Bước 1/2: Nhìn thẳng vào khung tròn để quét Deep AI..."

                    val providerFuture = ProcessCameraProvider.getInstance(context)
                    providerFuture.addListener({
                        val provider = providerFuture.get()
                        val preview = Preview.Builder().build().also {
                            it.surfaceProvider = previewView.surfaceProvider
                        }
                        val analysis = ImageAnalysis.Builder()
                            .setOutputImageFormat(ImageAnalysis.OUTPUT_IMAGE_FORMAT_RGBA_8888)
                            .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                            .build()

                        analysis.setAnalyzer(cameraExecutor) { imageProxy ->
                            val now = System.currentTimeMillis()
                            val currentStage = stage
                            val needDeepInference = currentStage == VerifyStage.IDENTITY || blinkClosedSeen
                            val minIntervalMs = if (needDeepInference) 200L else 45L

                            if (verifiedDispatched.get() || (now - lastAnalyzedAtMs.get() < minIntervalMs)) {
                                imageProxy.close()
                                return@setAnalyzer
                            }
                            lastAnalyzedAtMs.set(now)

                            val uprightBmp = try {
                                val raw = imageProxy.toBitmap()
                                val rot = imageProxy.imageInfo.rotationDegrees.toFloat()
                                val transformed = FaceVectorHelper.transformBitmap(raw, rot, false)
                                if (transformed !== raw) raw.recycle()
                                transformed
                            } catch (_: Exception) {
                                null
                            } finally {
                                imageProxy.close()
                            }

                            if (uprightBmp == null) return@setAnalyzer

                            faceDetector.process(InputImage.fromBitmap(uprightBmp, 0))
                                .addOnSuccessListener { faces ->
                                    if (verifiedDispatched.get()) return@addOnSuccessListener
                                    val face = faces.firstOrNull()
                                    if (face == null) {
                                        consecutiveMatches = 0
                                        blinkClosedSeen = false
                                        stage = VerifyStage.IDENTITY
                                        isMismatch = false
                                        statusText = "Không thấy khuôn mặt — giữ camera thẳng"
                                        return@addOnSuccessListener
                                    }

                                    val yaw = abs(face.headEulerAngleY)
                                    val roll = abs(face.headEulerAngleZ)
                                    val leftEyeProb = face.leftEyeOpenProbability
                                    val rightEyeProb = face.rightEyeOpenProbability

                                    when (stage) {
                                        VerifyStage.IDENTITY -> {
                                            if (yaw > 18f || roll > 18f) {
                                                consecutiveMatches = 0
                                                isMismatch = false
                                                statusText = "Bước 1/2: Hãy nhìn thẳng trực diện vào camera"
                                                return@addOnSuccessListener
                                            }
                                            if ((leftEyeProb ?: 1f) < 0.35f && (rightEyeProb ?: 1f) < 0.35f) {
                                                consecutiveMatches = 0
                                                isMismatch = false
                                                statusText = "Bước 1/2: Mở mắt rõ nhìn thẳng để quét Deep AI"
                                                return@addOnSuccessListener
                                            }

                                            val candidateVec = DeepFaceEmbeddingHelper.extractHybridFaceVector(
                                                context, uprightBmp, face
                                            )
                                            if (candidateVec.size < DeepFaceEmbeddingHelper.MIN_DEEP_HYBRID_SIZE) {
                                                consecutiveMatches = 0
                                                isMismatch = false
                                                statusText = "Chưa đủ điểm đặc trưng — giữ khuôn mặt đủ sáng"
                                                return@addOnSuccessListener
                                            }

                                            val score = FaceVectorHelper.computeMatchScorePercent(enrolledVector, candidateVec)
                                            if (FaceVectorHelper.isFaceMatch(enrolledVector, candidateVec)) {
                                                isMismatch = false
                                                val nextStreak = consecutiveMatches + 1
                                                consecutiveMatches = nextStreak
                                                if (nextStreak >= 2) {
                                                    stage = VerifyStage.BLINK_LIVENESS
                                                    blinkClosedSeen = false
                                                    statusText = "Bước 2/2 (Chống ảnh giả): Chớp mắt tự nhiên 1 lần!"
                                                } else {
                                                    statusText = "Bước 1/2: Khớp Deep AI ($score%) — giữ yên..."
                                                }
                                            } else {
                                                consecutiveMatches = 0
                                                isMismatch = true
                                                statusText = "Khuôn mặt KHÔNG khớp hồ sơ Deep AI (độ khớp $score%)"
                                            }
                                        }

                                        VerifyStage.BLINK_LIVENESS -> {
                                            if (yaw > 22f || roll > 22f) {
                                                statusText = "Bước 2/2: Giữ thẳng mặt và chớp mắt 1 lần"
                                                return@addOnSuccessListener
                                            }

                                            if (!blinkClosedSeen) {
                                                if (leftEyeProb != null && rightEyeProb != null &&
                                                    leftEyeProb < 0.32f && rightEyeProb < 0.32f
                                                ) {
                                                    blinkClosedSeen = true
                                                    statusText = "Đã nhận chớp mắt — Mở mắt nhìn thẳng để hoàn tất!"
                                                } else {
                                                    statusText = "Bước 2/2 (Liveness): Hãy CHỚP MẮT 1 lần trước camera"
                                                }
                                            } else if (leftEyeProb != null && rightEyeProb != null &&
                                                leftEyeProb >= 0.45f && rightEyeProb >= 0.45f
                                            ) {
                                                val confirmVec = DeepFaceEmbeddingHelper.extractHybridFaceVector(
                                                    context, uprightBmp, face
                                                )
                                                if (confirmVec.size >= DeepFaceEmbeddingHelper.MIN_DEEP_HYBRID_SIZE &&
                                                    FaceVectorHelper.isFaceMatch(enrolledVector, confirmVec)
                                                ) {
                                                    val finalScore = FaceVectorHelper.computeMatchScorePercent(
                                                        enrolledVector, confirmVec
                                                    )
                                                    if (verifiedDispatched.compareAndSet(false, true)) {
                                                        stage = VerifyStage.VERIFIED
                                                        isMismatch = false
                                                        statusText = "Xác thực Deep AI + Liveness thành công ($finalScore%)!"
                                                        onVerified()
                                                    }
                                                } else {
                                                    stage = VerifyStage.IDENTITY
                                                    blinkClosedSeen = false
                                                    consecutiveMatches = 0
                                                    isMismatch = true
                                                    statusText = "Khuôn mặt thay đổi hoặc không khớp sau chớp mắt — quét lại!"
                                                }
                                            }
                                        }

                                        VerifyStage.VERIFIED -> {}
                                    }
                                }
                        }

                        try {
                            provider.unbindAll()
                            val selector = if (useFrontCamera && provider.hasCamera(CameraSelector.DEFAULT_FRONT_CAMERA)) {
                                CameraSelector.DEFAULT_FRONT_CAMERA
                            } else {
                                CameraSelector.DEFAULT_BACK_CAMERA
                            }
                            provider.bindToLifecycle(lifecycleOwner, selector, preview, analysis)
                        } catch (_: Exception) {
                            statusText = "Không mở được camera xác thực"
                        }
                    }, ContextCompat.getMainExecutor(context))
                }

                AndroidView(
                    factory = { previewView },
                    modifier = Modifier.fillMaxSize()
                )

                Column(
                    modifier = Modifier.fillMaxSize().padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    expectedCustomerName?.let { name ->
                        Surface(
                            color = Color.Black.copy(alpha = 0.72f),
                            shape = RoundedCornerShape(14.dp)
                        ) {
                            Text(
                                "Xác thực Deep AI: $name",
                                color = BankGold,
                                fontWeight = FontWeight.Bold,
                                fontSize = 13.sp,
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp)
                            )
                        }
                        Spacer(Modifier.height(10.dp))
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        val step1Done = stage != VerifyStage.IDENTITY
                        Surface(
                            color = if (step1Done) BankGreen.copy(0.85f) else Color.Black.copy(0.7f),
                            shape = RoundedCornerShape(20.dp)
                        ) {
                            Row(
                                Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    if (step1Done) Icons.Default.CheckCircle else Icons.Default.Face,
                                    null, tint = Color.White, modifier = Modifier.size(13.dp)
                                )
                                Spacer(Modifier.width(4.dp))
                                Text("1. Deep AI 204D", color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                            }
                        }

                        val step2Done = stage == VerifyStage.VERIFIED
                        Surface(
                            color = when {
                                step2Done -> BankGreen.copy(0.85f)
                                stage == VerifyStage.BLINK_LIVENESS -> BankGold.copy(0.9f)
                                else -> Color.Black.copy(0.55f)
                            },
                            shape = RoundedCornerShape(20.dp)
                        ) {
                            Row(
                                Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    if (step2Done) Icons.Default.CheckCircle else Icons.Default.RemoveRedEye,
                                    null,
                                    tint = if (stage == VerifyStage.BLINK_LIVENESS) BankBlueDark else Color.White,
                                    modifier = Modifier.size(13.dp)
                                )
                                Spacer(Modifier.width(4.dp))
                                Text(
                                    "2. Liveness chớp mắt",
                                    color = if (stage == VerifyStage.BLINK_LIVENESS) BankBlueDark else Color.White,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                        }
                    }

                    Spacer(Modifier.height(16.dp))

                    Box(
                        modifier = Modifier
                            .size(250.dp)
                            .clip(CircleShape)
                            .border(
                                width = 4.dp,
                                color = when {
                                    stage == VerifyStage.VERIFIED -> BankGreen
                                    isMismatch -> BankRed
                                    stage == VerifyStage.BLINK_LIVENESS -> BankGreen
                                    else -> BankGold
                                },
                                shape = CircleShape
                            )
                    )
                    Spacer(Modifier.height(24.dp))
                    Surface(
                        color = if (isMismatch) Color(0xCC7F1D1D) else Color.Black.copy(alpha = 0.78f),
                        shape = RoundedCornerShape(16.dp)
                    ) {
                        Row(
                            Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                if (stage == VerifyStage.BLINK_LIVENESS) Icons.Default.RemoveRedEye else Icons.Default.Face,
                                null,
                                tint = when {
                                    stage == VerifyStage.VERIFIED || stage == VerifyStage.BLINK_LIVENESS -> BankGreen
                                    isMismatch -> Color(0xFFFCA5A5)
                                    else -> BankGold
                                }
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(
                                statusText,
                                color = Color.White,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Medium,
                                textAlign = TextAlign.Center
                            )
                        }
                    }
                }

                IconButton(
                    onClick = { useFrontCamera = !useFrontCamera },
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(16.dp)
                        .statusBarsPadding()
                        .background(Color.Black.copy(0.55f), CircleShape)
                ) {
                    Icon(Icons.Default.Cameraswitch, "Đổi camera", tint = Color.White)
                }
            } else {
                Column(
                    modifier = Modifier.fillMaxSize().padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    Text("Cần quyền Camera để xác thực khuôn mặt Deep AI", color = Color.White, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.height(12.dp))
                    Button(
                        onClick = { permissionLauncher.launch(Manifest.permission.CAMERA) },
                        colors = ButtonDefaults.buttonColors(containerColor = BankGold)
                    ) {
                        Text("Cấp quyền Camera", color = BankBlue)
                    }
                }
            }

            IconButton(
                onClick = onDismiss,
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(16.dp)
                    .statusBarsPadding()
                    .background(Color.Black.copy(0.5f), CircleShape)
            ) {
                Icon(Icons.Default.Close, "Đóng", tint = Color.White)
            }
        }
    }
}
