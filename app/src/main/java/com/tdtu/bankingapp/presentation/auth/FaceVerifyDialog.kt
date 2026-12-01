package com.tdtu.bankingapp.presentation.auth

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.OptIn
import androidx.camera.core.CameraSelector
import androidx.camera.core.ExperimentalGetImage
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
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Face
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
import com.tdtu.bankingapp.util.FaceVectorHelper
import java.util.concurrent.Executors

@OptIn(ExperimentalGetImage::class)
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
    var statusText by remember { mutableStateOf("Đưa khuôn mặt vào khung tròn...") }
    var matched by remember { mutableStateOf(false) }

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted -> hasPermission = granted }

    LaunchedEffect(Unit) {
        if (enrolledVector.isNotEmpty() && !hasPermission) {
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
            if (enrolledVector.isEmpty()) {
                Column(
                    modifier = Modifier.fillMaxSize().padding(28.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    Icon(Icons.Default.Warning, null, tint = BankGold, modifier = Modifier.size(64.dp))
                    Spacer(Modifier.height(16.dp))
                    Text(
                        "Chưa có dữ liệu khuôn mặt eKYC",
                        color = Color.White,
                        fontWeight = FontWeight.Bold,
                        fontSize = 18.sp,
                        textAlign = TextAlign.Center
                    )
                    Spacer(Modifier.height(10.dp))
                    Text(
                        "Tài khoản chưa lưu ảnh & vector khuôn mặt hợp lệ trong hồ sơ eKYC. Vui lòng vào Hồ sơ -> Xác thực eKYC (hoặc nhờ Nhân viên hỗ trợ quét eKYC) trước khi thực hiện xác thực.",
                        color = Color.White.copy(0.78f),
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
                        .setPerformanceMode(FaceDetectorOptions.PERFORMANCE_MODE_FAST)
                        .setLandmarkMode(FaceDetectorOptions.LANDMARK_MODE_ALL)
                        .setClassificationMode(FaceDetectorOptions.CLASSIFICATION_MODE_ALL)
                        .build()
                    FaceDetection.getClient(opts)
                }

                DisposableEffect(Unit) {
                    onDispose {
                        cameraExecutor.shutdown()
                        faceDetector.close()
                    }
                }

                AndroidView(
                    factory = { ctx ->
                        val previewView = PreviewView(ctx)
                        val providerFuture = ProcessCameraProvider.getInstance(ctx)
                        providerFuture.addListener({
                            val provider = providerFuture.get()
                            val preview = Preview.Builder().build().also {
                                it.surfaceProvider = previewView.surfaceProvider
                            }
                            val analysis = ImageAnalysis.Builder()
                                .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                                .build()
                            analysis.setAnalyzer(cameraExecutor) { imageProxy ->
                                val mediaImage = imageProxy.image
                                if (mediaImage != null && !matched) {
                                    val input = InputImage.fromMediaImage(
                                        mediaImage,
                                        imageProxy.imageInfo.rotationDegrees
                                    )
                                    faceDetector.process(input)
                                        .addOnSuccessListener { faces ->
                                            val face = faces.firstOrNull()
                                            if (face == null) {
                                                statusText = "Không thấy khuôn mặt — giữ camera thẳng"
                                            } else {
                                                val leftEyeOpen = face.leftEyeOpenProbability ?: 1f
                                                val rightEyeOpen = face.rightEyeOpenProbability ?: 1f
                                                if (leftEyeOpen < 0.25f && rightEyeOpen < 0.25f) {
                                                    statusText = "Vui lòng mở mắt nhìn thẳng vào camera"
                                                } else {
                                                    val candidateVec = FaceVectorHelper.extractFaceVector(face)
                                                    if (candidateVec.isEmpty()) {
                                                        statusText = "Nhìn thẳng để nhận diện đủ mắt, mũi, miệng"
                                                    } else if (FaceVectorHelper.isFaceMatch(enrolledVector, candidateVec)) {
                                                        matched = true
                                                        statusText = "Khuôn mặt trùng khớp hồ sơ eKYC!"
                                                        onVerified()
                                                    } else {
                                                        statusText = "Khuôn mặt chưa khớp — điều chỉnh góc sáng"
                                                    }
                                                }
                                            }
                                        }
                                        .addOnCompleteListener { imageProxy.close() }
                                } else {
                                    imageProxy.close()
                                }
                            }
                            try {
                                provider.unbindAll()
                                val selector = if (provider.hasCamera(CameraSelector.DEFAULT_FRONT_CAMERA))
                                    CameraSelector.DEFAULT_FRONT_CAMERA else CameraSelector.DEFAULT_BACK_CAMERA
                                provider.bindToLifecycle(lifecycleOwner, selector, preview, analysis)
                            } catch (_: Exception) {}
                        }, ContextCompat.getMainExecutor(ctx))
                        previewView
                    },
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
                                "Xác thực khuôn mặt: $name",
                                color = BankGold,
                                fontWeight = FontWeight.Bold,
                                fontSize = 13.sp,
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp)
                            )
                        }
                        Spacer(Modifier.height(16.dp))
                    }
                    Box(
                        modifier = Modifier
                            .size(250.dp)
                            .clip(CircleShape)
                            .border(4.dp, if (matched) BankGreen else BankGold, CircleShape)
                    )
                    Spacer(Modifier.height(24.dp))
                    Surface(
                        color = Color.Black.copy(alpha = 0.7f),
                        shape = RoundedCornerShape(16.dp)
                    ) {
                        Row(
                            Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(Icons.Default.Face, null, tint = if (matched) BankGreen else BankGold)
                            Spacer(Modifier.width(8.dp))
                            Text(statusText, color = Color.White, fontSize = 13.sp, textAlign = TextAlign.Center)
                        }
                    }
                }
            } else {
                Column(
                    modifier = Modifier.fillMaxSize().padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    Text("Cần quyền Camera để xác thực khuôn mặt eKYC", color = Color.White, fontWeight = FontWeight.Bold)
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
