package com.tdtu.bankingapp.presentation.auth

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.Bitmap
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.hilt.navigation.compose.hiltViewModel
import com.google.firebase.auth.FirebaseAuth
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.face.FaceDetection
import com.google.mlkit.vision.face.FaceDetectorOptions
import com.tdtu.bankingapp.presentation.theme.*
import com.tdtu.bankingapp.util.FaceVectorHelper
import java.io.File

@Composable
fun EkycScreen(
    onEkycComplete: () -> Unit,
    viewModel: AuthViewModel = hiltViewModel()
) {
    val context = LocalContext.current
    val uiState by viewModel.uiState.collectAsState()
    var capturedImageBytes by remember { mutableStateOf<ByteArray?>(null) }
    var capturedBitmap by remember { mutableStateOf<Bitmap?>(null) }
    var extractedVector by remember { mutableStateOf<List<Double>>(emptyList()) }
    var faceDetected by remember { mutableStateOf<Boolean?>(null) }
    var detectionMessage by remember { mutableStateOf<String?>(null) }
    var isAnalyzingFace by remember { mutableStateOf(false) }
    var cameraPermissionGranted by remember { mutableStateOf(false) }
    var tempFile by remember { mutableStateOf<File?>(null) }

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

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted -> cameraPermissionGranted = granted }

    val cameraLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.TakePicture()
    ) { success ->
        if (success) {
            tempFile?.let { file ->
                val bmp = FaceVectorHelper.decodeAndNormalizePhoto(file)
                if (bmp == null) {
                    faceDetected = false
                    detectionMessage = "Không đọc được ảnh chụp. Vui lòng chụp lại."
                    return@let
                }
                capturedBitmap = bmp
                capturedImageBytes = FaceVectorHelper.bitmapToJpegBytes(bmp, 85)
                isAnalyzingFace = true
                faceDetected = null
                detectionMessage = null

                val image = InputImage.fromBitmap(bmp, 0)
                faceDetector.process(image)
                    .addOnSuccessListener { faces ->
                        isAnalyzingFace = false
                        val firstFace = faces.firstOrNull()
                        if (firstFace == null) {
                            faceDetected = false
                            extractedVector = emptyList()
                            detectionMessage = "Không phát hiện khuôn mặt trong ảnh. Vui lòng chụp lại rõ mặt!"
                        } else {
                            val vec = FaceVectorHelper.extractFaceVector(firstFace)
                            if (vec.isEmpty()) {
                                faceDetected = false
                                extractedVector = emptyList()
                                detectionMessage = "Phát hiện khuôn mặt nhưng ảnh bị nghiêng hoặc thiếu sáng — hãy nhìn thẳng rõ mắt, mũi, miệng!"
                            } else {
                                faceDetected = true
                                extractedVector = vec
                                detectionMessage = "Đã trích xuất ${vec.size} điểm đặc trưng khuôn mặt hợp lệ (ML Kit eKYC)"
                            }
                        }
                    }
                    .addOnFailureListener {
                        isAnalyzingFace = false
                        faceDetected = false
                        extractedVector = emptyList()
                        detectionMessage = "Lỗi phân tích ảnh khuôn mặt. Vui lòng thử chụp lại."
                    }
            }
        }
    }

    LaunchedEffect(Unit) {
        cameraPermissionGranted = ContextCompat.checkSelfPermission(
            context, Manifest.permission.CAMERA
        ) == PackageManager.PERMISSION_GRANTED
        if (!cameraPermissionGranted) permissionLauncher.launch(Manifest.permission.CAMERA)
    }

    LaunchedEffect(uiState.isSuccess) {
        if (uiState.isSuccess) onEkycComplete()
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(BankBlue)
            .statusBarsPadding()
            .navigationBarsPadding()
            .verticalScroll(rememberScrollState())
            .padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Icon(Icons.Default.Face, null, tint = BankGold, modifier = Modifier.size(60.dp))
        Spacer(Modifier.height(16.dp))
        Text(
            "Xác thực danh tính (eKYC)",
            fontSize = 20.sp,
            fontWeight = FontWeight.Bold,
            color = Color.White
        )
        Text(
            "Chụp ảnh khuôn mặt để lưu hồ sơ sinh trắc học\nphục vụ xác thực giao dịch giá trị cao (>= 5 triệu ₫)",
            fontSize = 13.sp,
            color = Color.White.copy(0.75f),
            textAlign = TextAlign.Center
        )

        Spacer(Modifier.height(28.dp))

        Box(
            modifier = Modifier
                .size(220.dp)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.surfaceVariant)
                .border(
                    width = 4.dp,
                    color = when (faceDetected) {
                        true -> BankGreen
                        false -> BankRed
                        null -> BankGold
                    },
                    shape = CircleShape
                ),
            contentAlignment = Alignment.Center
        ) {
            capturedBitmap?.let { bmp ->
                Image(
                    bitmap = bmp.asImageBitmap(),
                    contentDescription = "Face photo",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize().clip(CircleShape)
                )
            } ?: Icon(
                Icons.Default.Person, null,
                modifier = Modifier.size(100.dp),
                tint = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        Spacer(Modifier.height(16.dp))

        if (isAnalyzingFace) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                CircularProgressIndicator(modifier = Modifier.size(18.dp), color = BankGold, strokeWidth = 2.dp)
                Spacer(Modifier.width(8.dp))
                Text("Đang trích xuất đặc trưng khuôn mặt...", color = BankGold, fontSize = 13.sp)
            }
        } else if (detectionMessage != null) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    if (faceDetected == true) Icons.Default.CheckCircle else Icons.Default.ErrorOutline,
                    null,
                    tint = if (faceDetected == true) BankGreen else Color(0xFFFF8A80),
                    modifier = Modifier.size(18.dp)
                )
                Spacer(Modifier.width(6.dp))
                Text(
                    detectionMessage!!,
                    color = if (faceDetected == true) Color(0xFFA7F3D0) else Color(0xFFFF8A80),
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    textAlign = TextAlign.Center
                )
            }
        }

        Spacer(Modifier.height(20.dp))

        Button(
            onClick = {
                if (!cameraPermissionGranted) {
                    permissionLauncher.launch(Manifest.permission.CAMERA)
                    return@Button
                }
                val file = File(context.cacheDir, "face_capture_${System.currentTimeMillis()}.jpg")
                tempFile = file
                val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
                cameraLauncher.launch(uri)
            },
            colors = ButtonDefaults.buttonColors(containerColor = BankGold),
            modifier = Modifier.fillMaxWidth().height(50.dp),
            shape = RoundedCornerShape(12.dp)
        ) {
            Icon(Icons.Default.CameraAlt, null, tint = BankBlueDark)
            Spacer(Modifier.width(8.dp))
            Text(
                if (cameraPermissionGranted) "Chụp ảnh khuôn mặt" else "Cấp quyền Camera",
                color = BankBlueDark,
                fontWeight = FontWeight.SemiBold
            )
        }

        if (capturedImageBytes != null && faceDetected == true && extractedVector.isNotEmpty()) {
            Spacer(Modifier.height(12.dp))
            Button(
                onClick = {
                    val uid = FirebaseAuth.getInstance().currentUser?.uid ?: return@Button
                    viewModel.uploadFaceImage(uid, capturedImageBytes!!, extractedVector)
                },
                enabled = !uiState.isLoading,
                colors = ButtonDefaults.buttonColors(containerColor = BankGreen),
                modifier = Modifier.fillMaxWidth().height(50.dp),
                shape = RoundedCornerShape(12.dp)
            ) {
                if (uiState.isLoading) CircularProgressIndicator(modifier = Modifier.size(20.dp), color = Color.White)
                else Text("Xác nhận & Lưu hồ sơ eKYC", fontWeight = FontWeight.SemiBold, color = Color.White)
            }
        }

        Spacer(Modifier.height(12.dp))
        TextButton(onClick = onEkycComplete) {
            Text("Bỏ qua, xác thực sau", color = Color.White.copy(0.65f))
        }

        uiState.error?.let {
            Spacer(Modifier.height(8.dp))
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer)) {
                Text(it, modifier = Modifier.padding(12.dp), color = MaterialTheme.colorScheme.onErrorContainer)
            }
        }
    }
}
