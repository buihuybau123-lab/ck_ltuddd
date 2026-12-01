package com.tdtu.bankingapp.presentation.auth

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.face.FaceDetection
import com.google.mlkit.vision.face.FaceDetectorOptions
import com.tdtu.bankingapp.presentation.theme.*
import com.tdtu.bankingapp.util.DeepFaceEmbeddingHelper
import com.tdtu.bankingapp.util.FaceVectorHelper
import kotlin.math.abs

/**
 * Shared live CameraX face enrollment widget with:
 * - Front/back camera switcher
 * - Automatic rotation normalization
 * - Manual Rotate 90° and Flip Horizontal buttons before saving
 * - Strict 12-D frontal ML Kit landmark extraction
 */
@Composable
fun FaceEnrollmentCameraPanel(
    previewSize: Dp = 210.dp,
    darkSurface: Boolean = false,
    onResultChanged: (bytes: ByteArray?, vector: List<Double>, isValid: Boolean) -> Unit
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
    var capturedBitmap by remember { mutableStateOf<Bitmap?>(null) }
    var isAnalyzing by remember { mutableStateOf(false) }
    var faceValid by remember { mutableStateOf<Boolean?>(null) }
    var statusText by remember { mutableStateOf<String?>(null) }

    val imageCaptureRef = remember { mutableStateOf<ImageCapture?>(null) }

    val faceDetector = remember {
        val opts = FaceDetectorOptions.Builder()
            .setPerformanceMode(FaceDetectorOptions.PERFORMANCE_MODE_ACCURATE)
            .setLandmarkMode(FaceDetectorOptions.LANDMARK_MODE_ALL)
            .build()
        FaceDetection.getClient(opts)
    }

    DisposableEffect(Unit) {
        onDispose {
            try {
                ProcessCameraProvider.getInstance(context).get().unbindAll()
            } catch (_: Exception) {
            }
            faceDetector.close()
        }
    }

    val permLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted -> hasPermission = granted }

    LaunchedEffect(Unit) {
        if (!hasPermission) permLauncher.launch(Manifest.permission.CAMERA)
    }

    fun analyzeBitmap(bmp: Bitmap) {
        capturedBitmap = bmp
        isAnalyzing = true
        faceValid = null
        statusText = "Đang trích xuất đặc trưng Deep AI MobileFaceNet (204 chiều)..."
        onResultChanged(null, emptyList(), false)

        faceDetector.process(InputImage.fromBitmap(bmp, 0))
            .addOnSuccessListener { faces ->
                val first = faces.firstOrNull()
                if (first == null) {
                    isAnalyzing = false
                    faceValid = false
                    statusText = "Không phát hiện khuôn mặt. Hãy xoay/lật ảnh hoặc chụp lại rõ mặt!"
                    onResultChanged(null, emptyList(), false)
                } else if (abs(first.headEulerAngleY) > 24f || abs(first.headEulerAngleZ) > 24f) {
                    isAnalyzing = false
                    faceValid = false
                    statusText = "Khuôn mặt hơi nghiêng. Hãy thử 'Xoay 90°' hoặc giữ thẳng mặt!"
                    onResultChanged(null, emptyList(), false)
                } else if (first.boundingBox.width() < bmp.width * 0.14f) {
                    isAnalyzing = false
                    faceValid = false
                    statusText = "Khuôn mặt hơi nhỏ — hãy đưa camera lại gần hơn chút!"
                    onResultChanged(null, emptyList(), false)
                } else {
                    val vec = DeepFaceEmbeddingHelper.extractEnrollmentHybridVector(context, bmp, first)
                    isAnalyzing = false
                    if (vec.size < DeepFaceEmbeddingHelper.MIN_DEEP_HYBRID_SIZE) {
                        faceValid = false
                        statusText = "Chưa trích xuất đủ đặc trưng Deep AI — hãy chụp rõ mặt đủ sáng!"
                        onResultChanged(null, emptyList(), false)
                    } else {
                        faceValid = true
                        statusText = "Đã chuẩn hóa mẫu khuôn mặt đa tỉ lệ (${vec.size} chiều)"
                        val bytes = FaceVectorHelper.bitmapToJpegBytes(
                            FaceVectorHelper.centerCropSquare(bmp, 480),
                            88
                        )
                        onResultChanged(bytes, vec, true)
                    }
                }
            }
            .addOnFailureListener {
                isAnalyzing = false
                faceValid = false
                statusText = "Lỗi phân tích khuôn mặt. Vui lòng chụp lại."
                onResultChanged(null, emptyList(), false)
            }
    }

    val primaryTextColor = if (darkSurface) Color.White else BankBlueDark
    val mutedTextColor = if (darkSurface) Color.White.copy(0.75f) else BankTextMuted

    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Box(
            modifier = Modifier
                .size(previewSize)
                .clip(CircleShape)
                .background(Color(0xFF0F172A))
                .border(
                    width = 4.dp,
                    color = when (faceValid) {
                        true -> BankGreen
                        false -> BankRed
                        null -> BankGold
                    },
                    shape = CircleShape
                ),
            contentAlignment = Alignment.Center
        ) {
            val bmp = capturedBitmap
            when {
                bmp != null -> Image(
                    bitmap = bmp.asImageBitmap(),
                    contentDescription = "Ảnh khuôn mặt eKYC",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize().clip(CircleShape)
                )
                hasPermission -> key(useFrontCamera) {
                    AndroidView(
                        factory = { ctx ->
                            val previewView = PreviewView(ctx).apply {
                                implementationMode = PreviewView.ImplementationMode.COMPATIBLE
                                scaleType = PreviewView.ScaleType.FILL_CENTER
                            }
                            val future = ProcessCameraProvider.getInstance(ctx)
                            future.addListener({
                                val provider = future.get()
                                val preview = Preview.Builder().build().also {
                                    it.surfaceProvider = previewView.surfaceProvider
                                }
                                val imgCap = ImageCapture.Builder()
                                    .setCaptureMode(ImageCapture.CAPTURE_MODE_MINIMIZE_LATENCY)
                                    .build()
                                imageCaptureRef.value = imgCap
                                try {
                                    provider.unbindAll()
                                    val preferred = if (useFrontCamera) {
                                        CameraSelector.DEFAULT_FRONT_CAMERA
                                    } else {
                                        CameraSelector.DEFAULT_BACK_CAMERA
                                    }
                                    val selector = if (provider.hasCamera(preferred)) preferred else CameraSelector.DEFAULT_BACK_CAMERA
                                    provider.bindToLifecycle(lifecycleOwner, selector, preview, imgCap)
                                } catch (_: Exception) {
                                }
                            }, ContextCompat.getMainExecutor(ctx))
                            previewView
                        },
                        modifier = Modifier.fillMaxSize().clip(CircleShape)
                    )
                }
                else -> Icon(Icons.Default.VideocamOff, null, tint = Color.White.copy(0.5f), modifier = Modifier.size(48.dp))
            }
        }

        if (isAnalyzing) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp, color = BankGold)
                Spacer(Modifier.width(8.dp))
                Text(statusText ?: "", fontSize = 12.sp, color = if (darkSurface) BankGold else BankBlue)
            }
        } else if (statusText != null) {
            Text(
                statusText!!,
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                color = when (faceValid) {
                    true -> if (darkSurface) Color(0xFFA7F3D0) else BankGreen
                    false -> if (darkSurface) Color(0xFFFF8A80) else BankRed
                    null -> mutedTextColor
                },
                textAlign = TextAlign.Center
            )
        } else {
            Text(
                "Đưa khuôn mặt vào chính giữa khung tròn rồi bấm Chụp",
                fontSize = 12.sp,
                color = mutedTextColor,
                textAlign = TextAlign.Center
            )
        }

        // Camera controls & manual orientation correction buttons
        if (capturedBitmap == null) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    onClick = {
                        if (!hasPermission) {
                            permLauncher.launch(Manifest.permission.CAMERA)
                            return@Button
                        }
                        val cap = imageCaptureRef.value ?: return@Button
                        val executor = ContextCompat.getMainExecutor(context)
                        cap.takePicture(executor, object : ImageCapture.OnImageCapturedCallback() {
                            override fun onCaptureSuccess(image: ImageProxy) {
                                val buffer = image.planes[0].buffer
                                val bytes = ByteArray(buffer.remaining())
                                buffer.get(bytes)
                                val rot = image.imageInfo.rotationDegrees.toFloat()
                                image.close()
                                val raw = BitmapFactory.decodeByteArray(bytes, 0, bytes.size) ?: return
                                // Rotate upright per sensor degrees and un-mirror front camera if needed
                                val oriented = FaceVectorHelper.transformBitmap(raw, rot, false)
                                analyzeBitmap(oriented)
                            }

                            override fun onError(exception: ImageCaptureException) {
                                faceValid = false
                                statusText = "Chụp ảnh thất bại: ${exception.message}"
                            }
                        })
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = BankGold),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.weight(1f).height(46.dp)
                ) {
                    Icon(Icons.Default.CameraAlt, null, tint = BankBlueDark, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(
                        if (hasPermission) "Chụp ảnh" else "Cấp quyền Camera",
                        color = BankBlueDark,
                        fontWeight = FontWeight.Bold,
                        fontSize = 13.sp
                    )
                }

                if (hasPermission) {
                    OutlinedButton(
                        onClick = { useFrontCamera = !useFrontCamera },
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.height(46.dp)
                    ) {
                        Icon(Icons.Default.Cameraswitch, "Đổi camera", tint = primaryTextColor, modifier = Modifier.size(19.dp))
                    }
                }
            }
        } else {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                OutlinedButton(
                    onClick = {
                        capturedBitmap?.let { cur ->
                            analyzeBitmap(FaceVectorHelper.transformBitmap(cur, 90f, false))
                        }
                    },
                    shape = RoundedCornerShape(10.dp),
                    contentPadding = PaddingValues(horizontal = 8.dp),
                    modifier = Modifier.weight(1f).height(40.dp)
                ) {
                    Icon(Icons.Default.RotateRight, null, tint = primaryTextColor, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Xoay 90°", fontSize = 11.sp, color = primaryTextColor)
                }
                OutlinedButton(
                    onClick = {
                        capturedBitmap?.let { cur ->
                            analyzeBitmap(FaceVectorHelper.transformBitmap(cur, 0f, true))
                        }
                    },
                    shape = RoundedCornerShape(10.dp),
                    contentPadding = PaddingValues(horizontal = 8.dp),
                    modifier = Modifier.weight(1f).height(40.dp)
                ) {
                    Icon(Icons.Default.Flip, null, tint = primaryTextColor, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Lật ngang", fontSize = 11.sp, color = primaryTextColor)
                }
                OutlinedButton(
                    onClick = {
                        capturedBitmap = null
                        faceValid = null
                        statusText = null
                        onResultChanged(null, emptyList(), false)
                    },
                    shape = RoundedCornerShape(10.dp),
                    contentPadding = PaddingValues(horizontal = 8.dp),
                    modifier = Modifier.weight(1f).height(40.dp)
                ) {
                    Icon(Icons.Default.Refresh, null, tint = primaryTextColor, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Chụp lại", fontSize = 11.sp, color = primaryTextColor)
                }
            }
        }
    }
}
