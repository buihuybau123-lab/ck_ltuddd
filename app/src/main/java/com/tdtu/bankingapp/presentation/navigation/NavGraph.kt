package com.tdtu.bankingapp.presentation.navigation

import androidx.compose.runtime.*
import androidx.navigation.*
import androidx.navigation.compose.*
import com.tdtu.bankingapp.presentation.auth.LoginScreen
import com.tdtu.bankingapp.presentation.auth.RegisterScreen
import com.tdtu.bankingapp.presentation.auth.EkycScreen
import com.tdtu.bankingapp.presentation.auth.OtpScreen
import com.tdtu.bankingapp.presentation.auth.SessionCheckScreen
import com.tdtu.bankingapp.presentation.home.HomeScreen
import com.tdtu.bankingapp.presentation.home.ProfileScreen
import com.tdtu.bankingapp.presentation.account.AccountDetailScreen
import com.tdtu.bankingapp.presentation.transaction.TransferScreen
import com.tdtu.bankingapp.presentation.transaction.TransactionHistoryScreen
import com.tdtu.bankingapp.presentation.utilities.UtilitiesScreen
import com.tdtu.bankingapp.presentation.map.MapScreen
import com.tdtu.bankingapp.presentation.chatbot.ChatbotScreen
import com.tdtu.bankingapp.presentation.officer.OfficerDashboardScreen

sealed class Screen(val route: String) {
    object SessionCheck : Screen("session_check?locked={locked}") {
        fun createLockedRoute() = "session_check?locked=true"
    }
    object Login : Screen("login")
    object Register : Screen("register")
    object Ekyc : Screen("ekyc")
    object Otp : Screen("otp/{amount}/{targetAccount}") {
        fun createRoute(amount: Double, targetAccount: String): String {
            val b64 = java.util.Base64.getUrlEncoder().withoutPadding()
                .encodeToString(targetAccount.toByteArray(Charsets.UTF_8))
            return "otp/${amount.toBigDecimal().toPlainString()}/$b64"
        }
    }
    object Home : Screen("home")
    object Profile : Screen("profile")
    object AccountDetail : Screen("account/{accountId}") {
        fun createRoute(accountId: String) = "account/$accountId"
    }
    object Transfer : Screen("transfer/{accountId}") {
        fun createRoute(accountId: String) = "transfer/$accountId"
    }
    object TransactionHistory : Screen("history/{accountId}") {
        fun createRoute(accountId: String) = "history/$accountId"
    }
    object Utilities : Screen("utilities")
    object Map : Screen("map")
    object Chatbot : Screen("chatbot")
    object OfficerDashboard : Screen("officer")
}

@Composable
fun BankingNavGraph(navController: NavHostController) {
    NavHost(navController = navController, startDestination = Screen.SessionCheck.route) {

        composable(
            route = Screen.SessionCheck.route,
            arguments = listOf(navArgument("locked") { type = NavType.BoolType; defaultValue = false })
        ) { backStack ->
            val lockedByTimeout = backStack.arguments?.getBoolean("locked") ?: false
            SessionCheckScreen(
                lockedByTimeout = lockedByTimeout,
                onGoToLogin = {
                    navController.navigate(Screen.Login.route) {
                        popUpTo(0) { inclusive = true }
                    }
                },
                onUnlocked = { isOfficer ->
                    val dest = if (isOfficer) Screen.OfficerDashboard.route else Screen.Home.route
                    navController.navigate(dest) {
                        popUpTo(0) { inclusive = true }
                    }
                }
            )
        }

        composable(Screen.Login.route) {
            LoginScreen(
                onLoginSuccess = { isOfficer ->
                    if (isOfficer) navController.navigate(Screen.OfficerDashboard.route) {
                        popUpTo(Screen.Login.route) { inclusive = true }
                    } else navController.navigate(Screen.Home.route) {
                        popUpTo(Screen.Login.route) { inclusive = true }
                    }
                },
                onNavigateToRegister = { navController.navigate(Screen.Register.route) }
            )
        }

        composable(Screen.Register.route) {
            RegisterScreen(
                onRegisterSuccess = { navController.navigate(Screen.Ekyc.route) },
                onNavigateBack = { navController.popBackStack() }
            )
        }

        composable(Screen.Ekyc.route) {
            EkycScreen(
                onEkycComplete = {
                    navController.navigate(Screen.Home.route) {
                        popUpTo(0) { inclusive = true }
                    }
                }
            )
        }

        composable(
            route = Screen.Otp.route,
            arguments = listOf(
                navArgument("amount") { type = NavType.StringType },
                navArgument("targetAccount") { type = NavType.StringType }
            )
        ) { backStack ->
            val amount = backStack.arguments?.getString("amount")?.toDoubleOrNull() ?: 0.0
            val encodedTarget = backStack.arguments?.getString("targetAccount") ?: ""
            val targetAccount = try {
                String(java.util.Base64.getUrlDecoder().decode(encodedTarget), Charsets.UTF_8)
            } catch (_: Exception) { encodedTarget }
            OtpScreen(
                amount = amount,
                targetAccount = targetAccount,
                onVerified = { navController.popBackStack(Screen.Home.route, false) },
                onCancel = { navController.popBackStack() }
            )
        }

        composable(Screen.Home.route) {
            HomeScreen(
                onNavigateToAccount = { id -> navController.navigate(Screen.AccountDetail.createRoute(id)) },
                onNavigateToTransfer = { id -> navController.navigate(Screen.Transfer.createRoute(id)) },
                onNavigateToHistory = { id -> navController.navigate(Screen.TransactionHistory.createRoute(id)) },
                onNavigateToUtilities = { navController.navigate(Screen.Utilities.route) },
                onNavigateToMap = { navController.navigate(Screen.Map.route) },
                onNavigateToChatbot = { navController.navigate(Screen.Chatbot.route) },
                onNavigateToProfile = { navController.navigate(Screen.Profile.route) },
                onLogout = {
                    navController.navigate(Screen.Login.route) {
                        popUpTo(Screen.Home.route) { inclusive = true }
                    }
                }
            )
        }

        composable(Screen.Profile.route) {
            ProfileScreen(
                onNavigateToEkyc = { navController.navigate(Screen.Ekyc.route) },
                onBack = { navController.popBackStack() }
            )
        }

        composable(
            route = Screen.AccountDetail.route,
            arguments = listOf(navArgument("accountId") { type = NavType.StringType })
        ) { backStack ->
            val accountId = backStack.arguments?.getString("accountId") ?: ""
            AccountDetailScreen(
                accountId = accountId,
                onNavigateToTransfer = { navController.navigate(Screen.Transfer.createRoute(accountId)) },
                onNavigateToHistory = { navController.navigate(Screen.TransactionHistory.createRoute(accountId)) },
                onNavigateToOtp = { amt, target -> navController.navigate(Screen.Otp.createRoute(amt, target)) },
                onBack = { navController.popBackStack() }
            )
        }

        composable(
            route = Screen.Transfer.route,
            arguments = listOf(navArgument("accountId") { type = NavType.StringType })
        ) { backStack ->
            val accountId = backStack.arguments?.getString("accountId") ?: ""
            TransferScreen(
                sourceAccountId = accountId,
                onNavigateToOtp = { amount, target ->
                    navController.navigate(Screen.Otp.createRoute(amount, target))
                },
                onBack = { navController.popBackStack() }
            )
        }

        composable(
            route = Screen.TransactionHistory.route,
            arguments = listOf(navArgument("accountId") { type = NavType.StringType })
        ) { backStack ->
            val accountId = backStack.arguments?.getString("accountId") ?: ""
            TransactionHistoryScreen(
                accountId = accountId,
                onBack = { navController.popBackStack() }
            )
        }

        composable(Screen.Utilities.route) {
            UtilitiesScreen(
                onNavigateToOtp = { amt, target -> navController.navigate(Screen.Otp.createRoute(amt, target)) },
                onBack = { navController.popBackStack() }
            )
        }

        composable(Screen.Map.route) {
            MapScreen(onBack = { navController.popBackStack() })
        }

        composable(Screen.Chatbot.route) {
            ChatbotScreen(
                onNavigateTo = { route -> navController.navigate(route) },
                onBack = { navController.popBackStack() }
            )
        }

        composable(Screen.OfficerDashboard.route) {
            OfficerDashboardScreen(
                onLogout = {
                    navController.navigate(Screen.Login.route) {
                        popUpTo(Screen.OfficerDashboard.route) { inclusive = true }
                    }
                }
            )
        }
    }
}
