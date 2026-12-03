package com.tdtu.bankingapp

import android.graphics.Color
import android.os.Bundle
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.window.DialogProperties
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.fragment.app.FragmentActivity
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.tdtu.bankingapp.presentation.navigation.BankingNavGraph
import com.tdtu.bankingapp.presentation.navigation.Screen
import com.tdtu.bankingapp.presentation.theme.BankingAppTheme
import com.tdtu.bankingapp.util.SessionNavEvent
import com.tdtu.bankingapp.util.SessionSecurityManager
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.delay
import javax.inject.Inject

@AndroidEntryPoint
class MainActivity : FragmentActivity() {

    @Inject
    lateinit var sessionSecurityManager: SessionSecurityManager

    override fun onCreate(savedInstanceState: Bundle?) {
        installSplashScreen()
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT)
        )
        setContent {
            BankingAppTheme {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = MaterialTheme.colorScheme.background
                ) {
                    val navController = rememberNavController()
                    val backStackEntry by navController.currentBackStackEntryAsState()
                    val currentRoute = backStackEntry?.destination?.route
                    val warningSeconds by sessionSecurityManager.warningSecondsLeft.collectAsState()

                    LaunchedEffect(currentRoute) {
                        sessionSecurityManager.setCurrentRoute(currentRoute)
                    }

                    LaunchedEffect(Unit) {
                        while (true) {
                            delay(1000L)
                            sessionSecurityManager.onForegroundTick()
                        }
                    }

                    LaunchedEffect(navController) {
                        sessionSecurityManager.navEvents.collect { event ->
                            val cur = navController.currentDestination?.route
                            when (event) {
                                is SessionNavEvent.LockToSessionCheck -> {
                                    if (cur?.startsWith("session_check") != true) {
                                        navController.navigate(Screen.SessionCheck.createLockedRoute()) {
                                            popUpTo(0) { inclusive = true }
                                            launchSingleTop = true
                                        }
                                    }
                                }
                                is SessionNavEvent.GoToLogin -> {
                                    if (cur != Screen.Login.route) {
                                        navController.navigate(Screen.Login.route) {
                                            popUpTo(0) { inclusive = true }
                                            launchSingleTop = true
                                        }
                                    }
                                }
                            }
                        }
                    }

                    BankingNavGraph(navController = navController)

                    warningSeconds?.let { secondsLeft ->
                        AlertDialog(
                            onDismissRequest = {},
                            properties = DialogProperties(
                                dismissOnBackPress = false,
                                dismissOnClickOutside = false
                            ),
                            title = { Text("Sắp hết phiên đăng nhập", fontWeight = FontWeight.Bold) },
                            text = {
                                Text(
                                    "Bạn đã không thao tác gần 10 phút. Ứng dụng sẽ tự động đăng xuất sau $secondsLeft giây để bảo vệ tài khoản."
                                )
                            },
                            confirmButton = {
                                Button(onClick = { sessionSecurityManager.extendSession() }) {
                                    Text("Tiếp tục sử dụng")
                                }
                            },
                            dismissButton = {
                                TextButton(onClick = { sessionSecurityManager.signOutNow() }) {
                                    Text("Đăng xuất ngay")
                                }
                            }
                        )
                    }
                }
            }
        }
    }

    override fun onStart() {
        super.onStart()
        sessionSecurityManager.onAppStarted()
    }

    override fun onStop() {
        super.onStop()
        sessionSecurityManager.onAppStopped()
    }

    override fun onUserInteraction() {
        super.onUserInteraction()
        sessionSecurityManager.onUserInteraction()
    }
}
