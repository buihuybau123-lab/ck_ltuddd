package com.tdtu.bankingapp.presentation.home

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.NotificationsNone
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.google.firebase.auth.FirebaseAuth
import com.tdtu.bankingapp.presentation.theme.*
import com.tdtu.bankingapp.util.BankingNotificationHelper

@Composable
fun RequestNotificationPermissionOnce() {
    val context = LocalContext.current
    val launcher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { _ -> }

    LaunchedEffect(Unit) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                context, Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) {
                launcher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
    }
}

@Composable
fun NotificationBellAction(
    tint: Color = Color.White
) {
    val context = LocalContext.current
    val currentUid = remember { FirebaseAuth.getInstance().currentUser?.uid }
    var notifications by remember { mutableStateOf(BankingNotificationHelper.getHistory()) }
    var unreadCount by remember { mutableIntStateOf(BankingNotificationHelper.getUnreadCount()) }
    var showDialog by remember { mutableStateOf(false) }

    LaunchedEffect(currentUid) {
        if (!currentUid.isNullOrBlank()) {
            BankingNotificationHelper.bindUserSession(context, currentUid)
            notifications = BankingNotificationHelper.getHistory()
            unreadCount = BankingNotificationHelper.getUnreadCount()
        }
    }

    DisposableEffect(Unit) {
        val listener = Runnable {
            notifications = BankingNotificationHelper.getHistory()
            unreadCount = BankingNotificationHelper.getUnreadCount()
        }
        BankingNotificationHelper.addListener(listener)
        onDispose { BankingNotificationHelper.removeListener(listener) }
    }

    IconButton(onClick = {
        showDialog = true
        BankingNotificationHelper.markAllRead()
    }) {
        BadgedBox(
            badge = {
                if (unreadCount > 0) {
                    Badge(containerColor = BankRed, contentColor = Color.White) {
                        Text(if (unreadCount > 9) "9+" else "$unreadCount", fontSize = 10.sp)
                    }
                }
            }
        ) {
            Icon(Icons.Default.Notifications, contentDescription = "Thông báo", tint = tint)
        }
    }

    if (showDialog) {
        AlertDialog(
            onDismissRequest = { showDialog = false },
            title = {
                Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                    Text("Thông báo Thao tác", fontWeight = FontWeight.Bold, fontSize = 18.sp)
                    if (notifications.isNotEmpty()) {
                        TextButton(onClick = { BankingNotificationHelper.clearHistory() }) {
                            Text("Xóa tất cả", fontSize = 12.sp)
                        }
                    }
                }
            },
            text = {
                if (notifications.isEmpty()) {
                    Column(
                        Modifier.fillMaxWidth().padding(vertical = 24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Icon(Icons.Default.NotificationsNone, null, Modifier.size(44.dp), tint = BankTextMuted)
                        Spacer(Modifier.height(8.dp))
                        Text("Chưa có thông báo giao dịch hay thao tác nào.", fontSize = 13.sp, color = BankTextMuted)
                    }
                } else {
                    LazyColumn(
                        modifier = Modifier.fillMaxWidth().heightIn(max = 360.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        items(notifications, key = { it.id }) { item ->
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = Color(0xFFF8FAFC),
                                border = BorderStroke(1.dp, BankCardBorder)
                            ) {
                                Row(
                                    Modifier.fillMaxWidth().padding(10.dp),
                                    verticalAlignment = Alignment.Top
                                ) {
                                    Box(
                                        Modifier.size(30.dp).clip(CircleShape).background(BankGreen.copy(0.12f)),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(Icons.Default.CheckCircle, null, tint = BankGreen, modifier = Modifier.size(17.dp))
                                    }
                                    Spacer(Modifier.width(10.dp))
                                    Column(Modifier.weight(1f)) {
                                        Text(item.title, fontWeight = FontWeight.Bold, fontSize = 13.sp, color = BankBlueDark)
                                        Text(item.message, fontSize = 12.sp, color = BankTextMuted)
                                        Spacer(Modifier.height(2.dp))
                                        Text(item.formattedTime, fontSize = 10.sp, color = BankBlue)
                                    }
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showDialog = false }) { Text("Đóng") }
            }
        )
    }
}
