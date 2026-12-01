package com.tdtu.bankingapp.presentation.auth

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Face
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import com.google.firebase.auth.FirebaseAuth
import com.tdtu.bankingapp.presentation.theme.*
import com.tdtu.bankingapp.util.DeepFaceEmbeddingHelper

@Composable
fun EkycScreen(
    onEkycComplete: () -> Unit,
    viewModel: AuthViewModel = hiltViewModel()
) {
    val uiState by viewModel.uiState.collectAsState()
    var capturedImageBytes by remember { mutableStateOf<ByteArray?>(null) }
    var extractedVector by remember { mutableStateOf<List<Double>>(emptyList()) }
    var isCaptureValid by remember { mutableStateOf(false) }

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
        Icon(Icons.Default.Face, null, tint = BankGold, modifier = Modifier.size(56.dp))
        Spacer(Modifier.height(12.dp))
        Text(
            "Xác thực danh tính (eKYC)",
            fontSize = 20.sp,
            fontWeight = FontWeight.Bold,
            color = Color.White
        )
        Spacer(Modifier.height(4.dp))
        Text(
            "Chụp ảnh trực diện để lưu ảnh đại diện và mã hóa Deep AI MobileFaceNet (204 chiều).\nCó thể xoay hoặc lật ảnh nếu camera bị ngược.",
            fontSize = 13.sp,
            color = Color.White.copy(0.78f),
            textAlign = TextAlign.Center
        )

        Spacer(Modifier.height(22.dp))

        FaceEnrollmentCameraPanel(
            previewSize = 220.dp,
            darkSurface = true,
            onResultChanged = { bytes, vec, valid ->
                capturedImageBytes = bytes
                extractedVector = vec
                isCaptureValid = valid
            }
        )

        if (capturedImageBytes != null && isCaptureValid &&
            extractedVector.size >= DeepFaceEmbeddingHelper.MIN_DEEP_HYBRID_SIZE
        ) {
            Spacer(Modifier.height(14.dp))
            Button(
                onClick = {
                    val uid = FirebaseAuth.getInstance().currentUser?.uid ?: return@Button
                    viewModel.uploadFaceImage(uid, capturedImageBytes!!, extractedVector)
                },
                enabled = !uiState.isLoading,
                colors = ButtonDefaults.buttonColors(containerColor = BankGreen),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(50.dp),
                shape = RoundedCornerShape(12.dp)
            ) {
                if (uiState.isLoading) {
                    CircularProgressIndicator(modifier = Modifier.size(20.dp), color = Color.White)
                } else {
                    Text(
                        "Xác nhận & Lưu hồ sơ eKYC",
                        fontWeight = FontWeight.SemiBold,
                        color = Color.White
                    )
                }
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
