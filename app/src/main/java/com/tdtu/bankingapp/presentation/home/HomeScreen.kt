package com.tdtu.bankingapp.presentation.home

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import com.tdtu.bankingapp.data.model.Account
import com.tdtu.bankingapp.data.model.AccountType
import com.tdtu.bankingapp.presentation.theme.*
import com.tdtu.bankingapp.presentation.transaction.HomeSpendingOverviewCard
import com.tdtu.bankingapp.util.DeepFaceEmbeddingHelper
import com.tdtu.bankingapp.util.QrBitmapHelper
import com.tdtu.bankingapp.util.TransactionAnalyticsHelper
import com.tdtu.bankingapp.util.maskAccountNumber
import com.tdtu.bankingapp.util.toVnd
import com.tdtu.bankingapp.util.toVndWords
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(
    onNavigateToAccount: (String) -> Unit,
    onNavigateToTransfer: (String) -> Unit,
    onNavigateToHistory: (String) -> Unit,
    onNavigateToUtilities: () -> Unit,
    onNavigateToMap: () -> Unit,
    onNavigateToChatbot: () -> Unit,
    onNavigateToProfile: () -> Unit,
    onNavigateToOtp: (Double, String) -> Unit,
    onLogout: () -> Unit,
    viewModel: HomeViewModel = hiltViewModel()
) {
    val user by viewModel.currentUser.collectAsState()
    val accounts by viewModel.accounts.collectAsState()
    val totalBalance by viewModel.totalBalance.collectAsState()
    val transactions by viewModel.transactions.collectAsState()
    val selectedStatsAccountId by viewModel.selectedStatsAccountId.collectAsState()
    val statusMessage by viewModel.statusMessage.collectAsState()

    val statsAccountIds = remember(accounts, selectedStatsAccountId) {
        if (selectedStatsAccountId == "ALL") {
            accounts.map { it.accountId }.toSet()
        } else {
            setOf(selectedStatsAccountId)
        }
    }
    val spendingStats = remember(transactions, statsAccountIds) {
        TransactionAnalyticsHelper.computeSpendingStats(transactions, statsAccountIds)
    }

    var showLogoutDialog by remember { mutableStateOf(false) }
    var hideBalance by remember { mutableStateOf(false) }
    var showQrDialog by remember { mutableStateOf(false) }
    var showCreateAccountDialog by remember { mutableStateOf(false) }
    var accountToDelete by remember { mutableStateOf<Account?>(null) }

    accountToDelete?.let { acc ->
        AlertDialog(
            onDismissRequest = { accountToDelete = null },
            title = { Text("Đóng & Xóa tài khoản?", fontWeight = FontWeight.Bold) },
            text = {
                Text("Thao tác xóa tài khoản ${acc.accountNumber} (số dư ${acc.balance.toVnd()}) bắt buộc phải xác thực 2FA. Bạn có muốn tiếp tục?")
            },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.queueDeleteAccount(acc)
                        accountToDelete = null
                        onNavigateToOtp(acc.balance, "Xóa TK ${acc.accountNumber}")
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = BankRed)
                ) { Text("Tiếp tục xác thực 2FA") }
            },
            dismissButton = {
                TextButton(onClick = { accountToDelete = null }) { Text("Hủy") }
            }
        )
    }

    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val clipboard = LocalClipboardManager.current

    LaunchedEffect(statusMessage) {
        statusMessage?.let { msg ->
            snackbarHostState.showSnackbar(msg)
            viewModel.clearStatusMessage()
        }
    }

    if (showCreateAccountDialog) {
        var newType by remember { mutableStateOf(AccountType.CHECKING) }
        AlertDialog(
            onDismissRequest = { showCreateAccountDialog = false },
            title = { Text("Mở tài khoản mới (2FA)", fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        "Chọn loại tài khoản muốn mở. Hệ thống yêu cầu xác thực 2FA trước khi cấp số tài khoản mới.",
                        fontSize = 13.sp, color = BankTextMuted
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(
                            selected = newType == AccountType.CHECKING,
                            onClick = { newType = AccountType.CHECKING },
                            label = { Text("Thanh toán") }
                        )
                        FilterChip(
                            selected = newType == AccountType.SAVING,
                            onClick = { newType = AccountType.SAVING },
                            label = { Text("Tiết kiệm (6.5%)") }
                        )
                    }
                }
            },
            confirmButton = {
                Button(onClick = {
                    val initBal = if (newType == AccountType.CHECKING) 5_000_000.0 else 0.0
                    viewModel.queueCreateAccount(newType, initBal)
                    showCreateAccountDialog = false
                    val label = if (newType == AccountType.CHECKING) "Mở TK Thanh toán" else "Mở TK Tiết kiệm"
                    onNavigateToOtp(initBal, label)
                }) { Text("Tiếp tục xác thực 2FA") }
            },
            dismissButton = {
                TextButton(onClick = { showCreateAccountDialog = false }) { Text("Hủy") }
            }
        )
    }

    if (showLogoutDialog) {
        AlertDialog(
            onDismissRequest = { showLogoutDialog = false },
            title = { Text("Đăng xuất", fontWeight = FontWeight.Bold) },
            text = { Text("Bạn có chắc muốn đăng xuất khỏi TDTU Banking?") },
            confirmButton = {
                Button(
                    onClick = { viewModel.logout(); onLogout() },
                    colors = ButtonDefaults.buttonColors(containerColor = BankRed)
                ) { Text("Đăng xuất") }
            },
            dismissButton = {
                TextButton(onClick = { showLogoutDialog = false }) { Text("Hủy") }
            }
        )
    }

    if (showQrDialog && accounts.isNotEmpty()) {
        val primaryAcc = accounts.first()
        val qrBitmap = remember(primaryAcc.accountNumber) {
            QrBitmapHelper.generate("TDTUBANK|${primaryAcc.accountNumber}|${user?.fullName ?: ""}")
        }
        AlertDialog(
            onDismissRequest = { showQrDialog = false },
            title = { Text("Mã QR Nhận Tiền (VietQR)", fontWeight = FontWeight.Bold) },
            text = {
                Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth()) {
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        border = BorderStroke(1.dp, BankCardBorder),
                        color = Color.White
                    ) {
                        qrBitmap?.let {
                            Image(
                                bitmap = it.asImageBitmap(),
                                contentDescription = "QR Code",
                                modifier = Modifier.size(200.dp).padding(12.dp)
                            )
                        }
                    }
                    Spacer(Modifier.height(12.dp))
                    Text(user?.fullName ?: "", fontWeight = FontWeight.Bold, fontSize = 16.sp)
                    Text("STK: ${primaryAcc.accountNumber} • TDTU Bank", fontSize = 13.sp, color = BankTextMuted)
                }
            },
            confirmButton = {
                TextButton(onClick = { showQrDialog = false }) { Text("Đóng") }
            }
        )
    }

    val openStatistics: () -> Unit = {
        if (accounts.isNotEmpty()) onNavigateToHistory(selectedStatsAccountId)
        else showCreateAccountDialog = true
    }

    RequestNotificationPermissionOnce()

    Scaffold(
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        snackbarHost = { SnackbarHost(snackbarHostState) },
        containerColor = MaterialTheme.colorScheme.background,
        bottomBar = {
            NavigationBar(containerColor = Color.White, tonalElevation = 8.dp) {
                NavigationBarItem(
                    selected = true,
                    onClick = {},
                    icon = { Icon(Icons.Default.Home, null) },
                    label = { Text("Trang chủ", fontSize = 10.sp) }
                )
                NavigationBarItem(
                    selected = false,
                    onClick = onNavigateToUtilities,
                    icon = { Icon(Icons.Default.GridView, null) },
                    label = { Text("Tiện ích", fontSize = 10.sp) }
                )
                NavigationBarItem(
                    selected = false,
                    onClick = onNavigateToMap,
                    icon = { Icon(Icons.Default.LocationOn, null) },
                    label = { Text("Chi nhánh", fontSize = 10.sp) }
                )
                NavigationBarItem(
                    selected = false,
                    onClick = onNavigateToChatbot,
                    icon = { Icon(Icons.Default.SmartToy, null) },
                    label = { Text("Trợ lý AI", fontSize = 10.sp) }
                )
                NavigationBarItem(
                    selected = false,
                    onClick = onNavigateToProfile,
                    icon = { Icon(Icons.Default.Person, null) },
                    label = { Text("Hồ sơ", fontSize = 10.sp) }
                )
            }
        }
    ) { paddingValues ->
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(bottom = paddingValues.calculateBottomPadding() + 24.dp)
        ) {
            // Full-bleed Edge-to-Edge Hero Header + Overlapping Quick Actions
            item {
                Box(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(Brush.verticalGradient(listOf(BankBlueDark, BankBlue, BankBlueLight)))
                                .statusBarsPadding()
                                .padding(start = 20.dp, end = 20.dp, top = 12.dp, bottom = 86.dp)
                        ) {
                            Column {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        modifier = Modifier.clickable { onNavigateToProfile() }
                                    ) {
                                        val initials = (user?.fullName ?: "KH")
                                            .split(" ")
                                            .filter { it.isNotBlank() }
                                            .takeLast(2)
                                            .joinToString("") { it.take(1).uppercase() }
                                            .ifEmpty { "KH" }
                                        Box(
                                            modifier = Modifier
                                                .size(42.dp)
                                                .clip(CircleShape)
                                                .background(BankGold),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Text(initials, color = BankBlueDark, fontWeight = FontWeight.ExtraBold, fontSize = 15.sp)
                                        }
                                        Spacer(Modifier.width(12.dp))
                                        Column {
                                            Text("Xin chào,", fontSize = 12.sp, color = Color.White.copy(0.75f))
                                            Text(
                                                user?.fullName ?: "Khách hàng",
                                                fontWeight = FontWeight.Bold,
                                                fontSize = 17.sp,
                                                color = Color.White
                                            )
                                        }
                                    }

                                    Row {
                                        NotificationBellAction(tint = Color.White)
                                        if (accounts.isNotEmpty()) {
                                            IconButton(onClick = { showQrDialog = true }) {
                                                Icon(Icons.Default.QrCode2, "Mã QR", tint = BankGold)
                                            }
                                        }
                                        IconButton(onClick = { showLogoutDialog = true }) {
                                            Icon(Icons.AutoMirrored.Filled.Logout, "Đăng xuất", tint = Color.White)
                                        }
                                    }
                                }

                                Spacer(Modifier.height(16.dp))

                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text("Tổng số dư khả dụng", fontSize = 12.sp, color = Color.White.copy(0.75f))
                                    Surface(
                                        color = Color.White.copy(alpha = 0.14f),
                                        shape = RoundedCornerShape(20.dp),
                                        modifier = Modifier.clickable { hideBalance = !hideBalance }
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Icon(
                                                if (hideBalance) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                                                null, tint = Color.White, modifier = Modifier.size(14.dp)
                                            )
                                            Spacer(Modifier.width(4.dp))
                                            Text(if (hideBalance) "Hiện" else "Ẩn", fontSize = 11.sp, color = Color.White)
                                        }
                                    }
                                }

                                Spacer(Modifier.height(4.dp))
                                Text(
                                    if (hideBalance) "•••••••• ₫" else totalBalance.toVnd(),
                                    fontSize = 31.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    color = Color.White,
                                    letterSpacing = (-0.5).sp
                                )
                                if (!hideBalance && totalBalance > 0.0) {
                                    Text(
                                        "Bằng chữ: ${totalBalance.toVndWords()}",
                                        fontSize = 11.sp,
                                        color = Color.White.copy(alpha = 0.8f)
                                    )
                                }

                                Spacer(Modifier.height(8.dp))
                                val vecSize = user?.faceVector?.size ?: 0
                                val minDeepSize = DeepFaceEmbeddingHelper.MIN_DEEP_HYBRID_SIZE
                                val hasFullEkyc = user?.isEkycVerified == true && vecSize >= minDeepSize
                                val hasLegacyEkyc = user?.isEkycVerified == true && vecSize in 1 until minDeepSize
                                Surface(
                                    color = if (hasFullEkyc) BankGreen.copy(0.22f) else BankGold.copy(0.22f),
                                    shape = RoundedCornerShape(20.dp),
                                    modifier = Modifier.clickable { onNavigateToProfile() }
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Icon(
                                            if (hasFullEkyc) Icons.Default.VerifiedUser else Icons.Default.Warning,
                                            null,
                                            tint = if (hasFullEkyc) BankGreen else BankGold,
                                            modifier = Modifier.size(13.dp)
                                        )
                                        Spacer(Modifier.width(5.dp))
                                        Text(
                                            when {
                                                hasFullEkyc -> {
                                                    val fpTag = if (user?.isFingerprintEnabled == true) " • Vân tay" else ""
                                                    "Deep AI eKYC$fpTag • Bảo mật 2FA"
                                                }
                                                hasLegacyEkyc -> "eKYC cũ ($vecSize chiều) — Nhấn nâng cấp Deep AI"
                                                else -> "Chưa hoàn tất eKYC khuôn mặt — Nhấn để xác thực"
                                            },
                                            fontSize = 11.sp,
                                            color = if (hasFullEkyc) Color(0xFFA7F3D0) else BankGold
                                        )
                                    }
                                }
                            }
                        }
                        Spacer(Modifier.height(58.dp))
                    }

                    // Overlapping Quick Actions Card
                    Card(
                        modifier = Modifier
                            .fillMaxWidth()
                            .align(Alignment.BottomCenter)
                            .padding(horizontal = 16.dp),
                        shape = RoundedCornerShape(20.dp),
                        elevation = CardDefaults.cardElevation(defaultElevation = 6.dp),
                        colors = CardDefaults.cardColors(containerColor = Color.White)
                    ) {
                        QuickActionsRow(
                            onTransfer = {
                                val first = accounts.firstOrNull { it.toAccountType() == AccountType.CHECKING }
                                    ?: accounts.firstOrNull()
                                if (first != null) onNavigateToTransfer(first.accountId)
                                else showCreateAccountDialog = true
                            },
                            onUtilities = onNavigateToUtilities,
                            onMap = onNavigateToMap,
                            onHistory = openStatistics
                        )
                    }
                }
            }

            // Accounts Section Moved First (Horizontal Tabs when multiple accounts)
            item {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(start = 18.dp, end = 12.dp, top = 14.dp, bottom = 4.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("Tài khoản & Thẻ của tôi", fontWeight = FontWeight.Bold, fontSize = 17.sp, color = BankBlueDark)
                        if (accounts.isNotEmpty()) {
                            Spacer(Modifier.width(8.dp))
                            Surface(
                                color = BankBlue.copy(alpha = 0.1f),
                                shape = RoundedCornerShape(10.dp)
                            ) {
                                Text(
                                    "${accounts.size}",
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = BankBlue,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                                )
                            }
                        }
                    }
                    TextButton(onClick = { showCreateAccountDialog = true }) {
                        Icon(Icons.Default.Add, null, Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Mở thêm TK")
                    }
                }
            }

            if (accounts.isEmpty()) {
                item {
                    Card(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp),
                        shape = RoundedCornerShape(18.dp),
                        colors = CardDefaults.cardColors(containerColor = Color.White),
                        border = BorderStroke(1.dp, BankCardBorder)
                    ) {
                        Column(
                            modifier = Modifier.fillMaxWidth().padding(28.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Icon(
                                Icons.Default.AccountBalanceWallet, null,
                                modifier = Modifier.size(48.dp), tint = BankBlue.copy(0.4f)
                            )
                            Spacer(Modifier.height(10.dp))
                            Text("Đang thiết lập hoặc chưa có tài khoản", fontWeight = FontWeight.SemiBold)
                            Text(
                                "Mở tài khoản mới với xác thực 2FA để giao dịch ngay",
                                fontSize = 12.sp, color = BankTextMuted
                            )
                            Spacer(Modifier.height(14.dp))
                            Button(
                                onClick = { showCreateAccountDialog = true },
                                shape = RoundedCornerShape(12.dp)
                            ) {
                                Icon(Icons.Default.Add, null, Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Mở tài khoản ngay")
                            }
                        }
                    }
                }
            } else if (accounts.size == 1) {
                item(key = accounts.first().accountId) {
                    val account = accounts.first()
                    AccountCard(
                        account = account,
                        hideBalance = hideBalance,
                        onCopyNumber = { num ->
                            clipboard.setText(AnnotatedString(num))
                            scope.launch { snackbarHostState.showSnackbar("Đã sao chép số tài khoản $num") }
                        },
                        onDeleteClick = { accountToDelete = account },
                        onClick = { onNavigateToAccount(account.accountId) }
                    )
                }
            } else {
                item {
                    val pagerState = rememberPagerState(initialPage = 0, pageCount = { accounts.size })
                    Column(modifier = Modifier.fillMaxWidth()) {
                        LazyRow(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 4.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            itemsIndexed(accounts, key = { _, acc -> acc.accountId }) { index, acc ->
                                val isSelected = pagerState.currentPage == index
                                val tabTitle = when (acc.toAccountType()) {
                                    AccountType.CHECKING -> "Thanh toán"
                                    AccountType.SAVING -> "Tiết kiệm"
                                    AccountType.MORTGAGE -> "Vay thế chấp"
                                }
                                val tabAccent = when (acc.toAccountType()) {
                                    AccountType.CHECKING -> BankBlue
                                    AccountType.SAVING -> BankGreen
                                    AccountType.MORTGAGE -> Color(0xFF7C3AED)
                                }
                                Surface(
                                    color = if (isSelected) tabAccent else Color.White,
                                    shape = RoundedCornerShape(14.dp),
                                    border = if (isSelected) null else BorderStroke(1.dp, BankCardBorder),
                                    shadowElevation = if (isSelected) 3.dp else 0.dp,
                                    modifier = Modifier.clickable {
                                        scope.launch { pagerState.animateScrollToPage(index) }
                                    }
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Box(
                                            Modifier
                                                .size(7.dp)
                                                .clip(CircleShape)
                                                .background(if (isSelected) BankGold else tabAccent)
                                        )
                                        Spacer(Modifier.width(6.dp))
                                        Text(
                                            "$tabTitle •${acc.accountNumber.takeLast(4)}",
                                            fontSize = 12.sp,
                                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                            color = if (isSelected) Color.White else BankBlueDark,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                            }
                        }

                        HorizontalPager(
                            state = pagerState,
                            modifier = Modifier.fillMaxWidth()
                        ) { page ->
                            val account = accounts[page]
                            AccountCard(
                                account = account,
                                hideBalance = hideBalance,
                                onCopyNumber = { num ->
                                    clipboard.setText(AnnotatedString(num))
                                    scope.launch { snackbarHostState.showSnackbar("Đã sao chép số tài khoản $num") }
                                },
                                onDeleteClick = { accountToDelete = account },
                                onClick = { onNavigateToAccount(account.accountId) }
                            )
                        }
                    }
                }
            }

            // Unified Statistics & Donut Chart Section
            item {
                Spacer(Modifier.height(10.dp))
                HomeSpendingOverviewCard(
                    stats = spendingStats,
                    accounts = accounts,
                    selectedAccountId = selectedStatsAccountId,
                    hideAmounts = hideBalance,
                    onSelectAccount = { viewModel.setSelectedStatsAccountId(it) },
                    onOpenDetails = openStatistics,
                    modifier = Modifier.padding(horizontal = 16.dp)
                )
            }

            // AI Chatbot Spotlight Banner
            item {
                Spacer(Modifier.height(14.dp))
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp)
                        .clickable { onNavigateToChatbot() },
                    shape = RoundedCornerShape(18.dp),
                    colors = CardDefaults.cardColors(containerColor = BankGoldSoft),
                    border = BorderStroke(1.dp, BankGold.copy(alpha = 0.45f))
                ) {
                    Row(
                        modifier = Modifier.padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .size(42.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(BankBlue),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(Icons.Default.AutoAwesome, null, tint = BankGold, modifier = Modifier.size(22.dp))
                        }
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text("Trợ lý Tài chính AI 24/7", fontWeight = FontWeight.Bold, fontSize = 14.sp, color = BankBlueDark)
                            Text("Hỏi số dư, xem giao dịch tháng & đi tới tính năng nhanh", fontSize = 11.sp, color = BankTextMuted)
                        }
                        Icon(Icons.Default.ChevronRight, null, tint = BankBlue)
                    }
                }
            }
        }
    }
}

@Composable
private fun QuickActionsRow(
    onTransfer: () -> Unit,
    onUtilities: () -> Unit,
    onMap: () -> Unit,
    onHistory: () -> Unit
) {
    val actions = listOf(
        Triple("Chuyển khoản", Icons.Default.SwapHoriz, BankAccentBlue) to onTransfer,
        Triple("Tiện ích", Icons.Default.GridView, Color(0xFF0EA5E9)) to onUtilities,
        Triple("Chi nhánh", Icons.Default.Map, BankGreen) to onMap,
        Triple("Thống kê", Icons.Default.PieChart, Color(0xFFF59E0B)) to onHistory,
    )
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 16.dp, horizontal = 8.dp),
        horizontalArrangement = Arrangement.SpaceAround
    ) {
        actions.forEach { (meta, action) ->
            val (label, icon, tint) = meta
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier
                    .clip(RoundedCornerShape(12.dp))
                    .clickable { action() }
                    .padding(horizontal = 8.dp, vertical = 4.dp)
            ) {
                Box(
                    modifier = Modifier.size(50.dp).clip(RoundedCornerShape(16.dp))
                        .background(tint.copy(alpha = 0.12f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(icon, null, tint = tint, modifier = Modifier.size(25.dp))
                }
                Spacer(Modifier.height(6.dp))
                Text(label, fontSize = 11.sp, fontWeight = FontWeight.Medium, color = MaterialTheme.colorScheme.onSurface)
            }
        }
    }
}

@Composable
private fun AccountCard(
    account: Account,
    hideBalance: Boolean,
    onCopyNumber: (String) -> Unit,
    onDeleteClick: () -> Unit,
    onClick: () -> Unit
) {
    val (gradient, icon) = when (account.toAccountType()) {
        AccountType.CHECKING -> Pair(
            listOf(Color(0xFF0F1B5C), Color(0xFF283593)), Icons.Default.CreditCard
        )
        AccountType.SAVING -> Pair(
            listOf(Color(0xFF064E3B), Color(0xFF059669)), Icons.Default.Savings
        )
        AccountType.MORTGAGE -> Pair(
            listOf(Color(0xFF4C1D95), Color(0xFF7C3AED)), Icons.Default.Home
        )
    }
    val typeName = when (account.toAccountType()) {
        AccountType.CHECKING -> "Tài khoản thanh toán"
        AccountType.SAVING -> "Tài khoản tiết kiệm"
        AccountType.MORTGAGE -> "Tài khoản vay thế chấp"
    }

    Card(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 7.dp)
            .clickable { onClick() },
        shape = RoundedCornerShape(20.dp),
        elevation = CardDefaults.cardElevation(6.dp)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .background(Brush.linearGradient(gradient))
        ) {
            Box(
                modifier = Modifier
                    .size(150.dp)
                    .align(Alignment.BottomEnd)
                    .offset(x = 40.dp, y = 40.dp)
                    .clip(CircleShape)
                    .background(Color.White.copy(alpha = 0.08f))
            )

            Column(modifier = Modifier.padding(20.dp)) {
                Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            modifier = Modifier
                                .size(28.dp, 20.dp)
                                .clip(RoundedCornerShape(4.dp))
                                .background(BankGold.copy(alpha = 0.85f))
                        )
                        Spacer(Modifier.width(10.dp))
                        Text(typeName, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = Color.White.copy(0.9f))
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(icon, null, tint = Color.White.copy(0.7f))
                        Spacer(Modifier.width(8.dp))
                        IconButton(
                            onClick = onDeleteClick,
                            modifier = Modifier.size(28.dp)
                        ) {
                            Icon(
                                Icons.Default.DeleteOutline,
                                contentDescription = "Xóa tài khoản",
                                tint = Color.White.copy(0.8f),
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }

                Spacer(Modifier.height(14.dp))

                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        if (hideBalance) account.accountNumber.maskAccountNumber() else account.accountNumber,
                        fontSize = 14.sp,
                        color = Color.White.copy(0.85f),
                        letterSpacing = 1.5.sp,
                        fontWeight = FontWeight.Medium
                    )
                    Spacer(Modifier.width(8.dp))
                    IconButton(
                        onClick = { onCopyNumber(account.accountNumber) },
                        modifier = Modifier.size(22.dp)
                    ) {
                        Icon(Icons.Default.ContentCopy, "Sao chép STK", tint = Color.White.copy(0.75f), modifier = Modifier.size(14.dp))
                    }
                }

                Spacer(Modifier.height(6.dp))
                Text(
                    if (hideBalance) "•••••••• ₫" else account.balance.toVnd(),
                    fontSize = 25.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = Color.White
                )
                if (!hideBalance && account.balance > 0.0) {
                    Text(
                        "Bằng chữ: ${account.balance.toVndWords()}",
                        fontSize = 11.sp,
                        color = Color.White.copy(alpha = 0.8f),
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                if (account.toAccountType() == AccountType.SAVING) {
                    Spacer(Modifier.height(8.dp))
                    Surface(color = Color.White.copy(0.15f), shape = RoundedCornerShape(8.dp)) {
                        Text(
                            "Lãi/tháng: ${account.monthlyProfit().toVnd()}  •  ${account.interestRate}%/năm",
                            fontSize = 11.sp, color = Color.White,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                        )
                    }
                }
                if (account.toAccountType() == AccountType.MORTGAGE) {
                    Spacer(Modifier.height(8.dp))
                    Surface(color = Color.White.copy(0.15f), shape = RoundedCornerShape(8.dp)) {
                        Text(
                            "Trả/tháng: ${account.monthlyPayment.toVnd()}  •  Còn ${account.remainingMonths} tháng",
                            fontSize = 11.sp, color = Color.White,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                        )
                    }
                }
            }
        }
    }
}
