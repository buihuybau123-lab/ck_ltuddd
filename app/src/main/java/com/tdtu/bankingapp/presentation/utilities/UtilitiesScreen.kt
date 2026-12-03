package com.tdtu.bankingapp.presentation.utilities

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.*
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.*
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ReceiptLong
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.google.firebase.auth.FirebaseAuth
import com.tdtu.bankingapp.data.model.Account
import com.tdtu.bankingapp.data.model.AccountType
import com.tdtu.bankingapp.data.model.Bill
import com.tdtu.bankingapp.domain.repository.AccountRepository
import com.tdtu.bankingapp.presentation.theme.*
import com.tdtu.bankingapp.util.PendingAction
import com.tdtu.bankingapp.util.PendingTransactionHolder
import com.tdtu.bankingapp.util.toVnd
import com.tdtu.bankingapp.util.toVndWords
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Locale
import javax.inject.Inject
import kotlin.math.abs

data class UtilityItem(
    val id: String,
    val name: String,
    val icon: ImageVector,
    val color: Color,
    val category: String,
    val defaultProvider: String
)

@HiltViewModel
class UtilitiesViewModel @Inject constructor(
    private val auth: FirebaseAuth,
    private val accountRepository: AccountRepository,
    private val pendingHolder: PendingTransactionHolder
) : ViewModel() {

    private val _accounts = MutableStateFlow<List<Account>>(emptyList())
    val accounts: StateFlow<List<Account>> = _accounts.asStateFlow()

    private val _paidBills = MutableStateFlow<List<Bill>>(emptyList())
    val paidBills: StateFlow<List<Bill>> = _paidBills.asStateFlow()

    private val _error = MutableStateFlow<String?>(null)
    val error: StateFlow<String?> = _error.asStateFlow()

    init {
        val uid = auth.currentUser?.uid
        if (uid != null) {
            viewModelScope.launch {
                accountRepository.getAccountsByUserFlow(uid).collect { list ->
                    _accounts.value = list
                        .filter { it.toAccountType() != AccountType.MORTGAGE }
                        .sortedBy { it.toAccountType() != AccountType.CHECKING }
                }
            }
            viewModelScope.launch {
                accountRepository.getPaidBillsByUserFlow(uid).collect { bills ->
                    _paidBills.value = bills
                }
            }
        }
    }

    fun preparePayment(
        account: Account?,
        utility: UtilityItem,
        providerName: String,
        code: String,
        details: String,
        amount: Double
    ): Boolean {
        if (account == null) {
            _error.value = "Bạn chưa có tài khoản thanh toán để thực hiện giao dịch"
            return false
        }
        if (amount <= 0) {
            _error.value = "Số tiền thanh toán phải lớn hơn 0 ₫"
            return false
        }
        if (account.balance < amount) {
            _error.value = "Số dư tài khoản (${account.balance.toVnd()}) không đủ"
            return false
        }
        val uid = auth.currentUser?.uid ?: ""
        val billType = if (utility.id == "phone_topup") "PHONE_TOPUP" else utility.id.uppercase()
        val bill = Bill().apply {
            userId = uid
            type = billType
            provider = providerName.ifBlank { "${utility.name} - ${utility.defaultProvider}" }
            accountCode = code
            this.details = details
            this.amount = amount
        }
        pendingHolder.set(PendingAction.BillPayment(account.accountId, bill))
        _error.value = null
        return true
    }

    fun clearError() { _error.value = null }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun UtilitiesScreen(
    onNavigateToOtp: (Double, String) -> Unit,
    onBack: () -> Unit,
    viewModel: UtilitiesViewModel = hiltViewModel()
) {
    val accounts by viewModel.accounts.collectAsState()
    val paidBills by viewModel.paidBills.collectAsState()
    val error by viewModel.error.collectAsState()
    var selectedTab by remember { mutableIntStateOf(0) }
    var selectedUtility by remember { mutableStateOf<UtilityItem?>(null) }
    var showPaymentSheet by remember { mutableStateOf(false) }

    val utilities = listOf(
        UtilityItem("electric", "Điện", Icons.Default.ElectricalServices, Color(0xFFFF8F00), "Hóa đơn hàng tháng", "EVN TP.HCM"),
        UtilityItem("water", "Nước", Icons.Default.Water, Color(0xFF0288D1), "Hóa đơn hàng tháng", "Sawaco"),
        UtilityItem("phone_topup", "Nạp ĐT", Icons.Default.PhoneAndroid, Color(0xFF43A047), "Viễn thông", "Viettel"),
        UtilityItem("internet", "Internet", Icons.Default.Wifi, Color(0xFF7B1FA2), "Hóa đơn hàng tháng", "FPT Telecom"),
        UtilityItem("flight", "Vé máy bay", Icons.Default.Flight, Color(0xFF1565C0), "Đặt vé & Du lịch", "Vietnam Airlines"),
        UtilityItem("movie", "Vé phim", Icons.Default.Movie, Color(0xFFE53935), "Đặt vé & Du lịch", "CGV Cinemas"),
        UtilityItem("hotel", "Khách sạn", Icons.Default.Hotel, Color(0xFF00897B), "Đặt vé & Du lịch", "Agoda / Booking"),
        UtilityItem("shopping", "E-Commerce", Icons.Default.ShoppingCart, Color(0xFFFF5722), "Đặt vé & Du lịch", "Shopee / VNPay"),
        UtilityItem("insurance", "Bảo hiểm", Icons.Default.HealthAndSafety, Color(0xFF558B2F), "Tài chính & Giáo dục", "Bảo Việt"),
        UtilityItem("education", "Học phí TDTU", Icons.Default.School, Color(0xFF4527A0), "Tài chính & Giáo dục", "ĐH Tôn Đức Thắng"),
    )

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Tiện ích & Dịch vụ", color = Color.White) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, null, tint = Color.White)
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = BankBlue)
            )
        }
    ) { padding ->
        Column(modifier = Modifier.fillMaxSize().padding(padding)) {
            Box(
                modifier = Modifier.fillMaxWidth()
                    .background(BankBlue).padding(horizontal = 16.dp, vertical = 12.dp)
            ) {
                Column {
                    Text("Thanh toán hóa đơn, Nạp ĐT & Đặt vé", color = Color.White,
                        fontWeight = FontWeight.Bold, fontSize = 17.sp)
                    Text("Xác thực bảo mật 2FA • Cập nhật giao dịch tức thì", color = Color.White.copy(0.75f),
                        fontSize = 12.sp)
                }
            }

            TabRow(selectedTabIndex = selectedTab) {
                Tab(selected = selectedTab == 0, onClick = { selectedTab = 0 }, text = { Text("Dịch vụ") })
                Tab(
                    selected = selectedTab == 1,
                    onClick = { selectedTab = 1 },
                    text = { Text("Vé & Hóa đơn (${paidBills.size})") }
                )
            }

            error?.let {
                Card(
                    modifier = Modifier.fillMaxWidth().padding(16.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer)
                ) {
                    Text(it, Modifier.padding(12.dp), color = MaterialTheme.colorScheme.onErrorContainer)
                }
            }

            if (selectedTab == 0) {
                Column(modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
                    Spacer(Modifier.height(8.dp))
                    val categories = utilities.map { it.category }.distinct()
                    categories.forEach { category ->
                        Text(category, modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                            fontWeight = FontWeight.SemiBold, fontSize = 14.sp,
                            color = MaterialTheme.colorScheme.onSurface.copy(0.65f))

                        val catItems = utilities.filter { it.category == category }
                        val rows = (catItems.size + 3) / 4
                        LazyVerticalGrid(
                            columns = GridCells.Fixed(4),
                            modifier = Modifier.fillMaxWidth().height((rows * 96).dp),
                            contentPadding = PaddingValues(horizontal = 12.dp),
                            userScrollEnabled = false
                        ) {
                            items(catItems) { item ->
                                UtilityGridItem(item) {
                                    viewModel.clearError()
                                    selectedUtility = item
                                    showPaymentSheet = true
                                }
                            }
                        }
                    }
                    Spacer(Modifier.height(16.dp))
                }
            } else {
                if (paidBills.isEmpty()) {
                    Box(Modifier.fillMaxSize(), Alignment.Center) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Icon(Icons.AutoMirrored.Filled.ReceiptLong, null, Modifier.size(56.dp), tint = BankTextMuted.copy(0.4f))
                            Spacer(Modifier.height(8.dp))
                            Text("Chưa có hóa đơn hay vé nào đã thanh toán", color = BankTextMuted)
                        }
                    }
                } else {
                    val sdf = SimpleDateFormat("dd/MM/yyyy HH:mm", Locale.getDefault())
                    LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        items(paidBills) { bill ->
                            Card(
                                shape = RoundedCornerShape(14.dp),
                                colors = CardDefaults.cardColors(containerColor = Color.White),
                                elevation = CardDefaults.cardElevation(2.dp)
                            ) {
                                ListItem(
                                    headlineContent = { Text(bill.provider, fontWeight = FontWeight.Bold) },
                                    supportingContent = {
                                        Column {
                                            if (bill.details.isNotBlank()) Text(bill.details, fontSize = 12.sp)
                                            Text(
                                                "Mã: ${bill.accountCode} • ${bill.paidAt?.toDate()?.let { sdf.format(it) } ?: ""}",
                                                fontSize = 11.sp, color = BankTextMuted
                                            )
                                        }
                                    },
                                    leadingContent = {
                                        Icon(Icons.Default.CheckCircle, null, tint = BankGreen)
                                    },
                                    trailingContent = {
                                        Text(bill.amount.toVnd(), fontWeight = FontWeight.Bold, color = BankBlue)
                                    }
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    if (showPaymentSheet && selectedUtility != null) {
        InteractiveUtilitySheet(
            utility = selectedUtility!!,
            accounts = accounts,
            onDismiss = { showPaymentSheet = false },
            onConfirm = { account, provider, code, details, amount ->
                if (viewModel.preparePayment(account, selectedUtility!!, provider, code, details, amount)) {
                    showPaymentSheet = false
                    onNavigateToOtp(amount, "$provider ($code)")
                } else {
                    showPaymentSheet = false
                }
            }
        )
    }
}

@Composable
private fun UtilityGridItem(item: UtilityItem, onClick: () -> Unit) {
    Column(
        modifier = Modifier.padding(4.dp).clip(RoundedCornerShape(12.dp)).clickable { onClick() },
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(
            modifier = Modifier.size(56.dp).clip(RoundedCornerShape(16.dp))
                .background(item.color.copy(0.12f)),
            contentAlignment = Alignment.Center
        ) {
            Icon(item.icon, null, tint = item.color, modifier = Modifier.size(28.dp))
        }
        Spacer(Modifier.height(4.dp))
        Text(item.name, fontSize = 11.sp, maxLines = 1,
            color = MaterialTheme.colorScheme.onSurface)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun InteractiveUtilitySheet(
    utility: UtilityItem,
    accounts: List<Account>,
    onDismiss: () -> Unit,
    onConfirm: (account: Account?, provider: String, code: String, details: String, amount: Double) -> Unit
) {
    var selectedAccount by remember(accounts) { mutableStateOf(accounts.firstOrNull()) }

    // Common fields
    var codeInput by remember { mutableStateOf("") }
    var amountInput by remember { mutableStateOf("") }
    var providerName by remember { mutableStateOf(utility.defaultProvider) }
    var detailsSummary by remember { mutableStateOf("") }
    var billLookedUp by remember { mutableStateOf(false) }

    // Flight state
    var selectedRoute by remember { mutableStateOf("SGN → HAN (Khứ hồi)") }
    var selectedAirline by remember { mutableStateOf("Vietnam Airlines") }

    // Movie state
    var selectedMovie by remember { mutableStateOf("Lật Mặt 8 - Vòng Tay Nắng") }
    var ticketCount by remember { mutableIntStateOf(2) }

    // Hotel state
    var selectedHotel by remember { mutableStateOf("Vinpearl Resort Nha Trang") }
    var nights by remember { mutableIntStateOf(2) }

    // E-commerce state
    var selectedProduct by remember { mutableStateOf("Tai nghe Bluetooth Pro (Shopee)") }

    // Auto-calculate amounts for interactive booking utilities
    LaunchedEffect(utility.id, selectedRoute, selectedAirline, selectedMovie, ticketCount, selectedHotel, nights, selectedProduct) {
        when (utility.id) {
            "flight" -> {
                val base = when {
                    "HAN" in selectedRoute -> 2_150_000.0
                    "DAD" in selectedRoute -> 1_350_000.0
                    else -> 1_190_000.0
                }
                val mult = if (selectedAirline == "Vietnam Airlines") 1.25 else 1.0
                val price = (base * mult).toInt().toString()
                amountInput = price
                providerName = "Vé máy bay - $selectedAirline"
                detailsSummary = selectedRoute
                if (codeInput.isBlank()) codeInput = "VN${(1000..9999).random()}"
            }
            "movie" -> {
                val total = ticketCount * 95_000
                amountInput = total.toString()
                providerName = "CGV Cinemas"
                detailsSummary = "$selectedMovie • $ticketCount vé (Suất 19:30)"
                if (codeInput.isBlank()) codeInput = "CGV${(10000..99999).random()}"
            }
            "hotel" -> {
                val nightRate = if ("Vinpearl" in selectedHotel) 2_200_000 else 1_250_000
                amountInput = (nights * nightRate).toString()
                providerName = selectedHotel
                detailsSummary = "$nights đêm • Phòng Deluxe"
                if (codeInput.isBlank()) codeInput = "HTL${(10000..99999).random()}"
            }
            "shopping" -> {
                val price = when {
                    "Tai nghe" in selectedProduct -> "1290000"
                    "Bàn phím" in selectedProduct -> "1850000"
                    else -> "450000"
                }
                amountInput = price
                providerName = "E-Commerce VNPay"
                detailsSummary = selectedProduct
                if (codeInput.isBlank()) codeInput = "ORD${(100000..999999).random()}"
            }
            "education" -> {
                amountInput = "12500000"
                providerName = "Học phí ĐH Tôn Đức Thắng"
                detailsSummary = "Học kỳ I (2026-2027)"
            }
        }
    }

    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .padding(horizontal = 24.dp, vertical = 12.dp)
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding(),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier.size(48.dp).clip(RoundedCornerShape(12.dp))
                        .background(utility.color.copy(0.12f)),
                    Alignment.Center
                ) {
                    Icon(utility.icon, null, tint = utility.color)
                }
                Spacer(Modifier.width(12.dp))
                Column {
                    Text(utility.name, fontWeight = FontWeight.Bold, fontSize = 18.sp)
                    Text(providerName, fontSize = 12.sp, color = BankTextMuted)
                }
            }

            if (accounts.isNotEmpty()) {
                Text("Nguồn thanh toán:", fontSize = 12.sp, fontWeight = FontWeight.Medium)
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    accounts.forEach { acc ->
                        FilterChip(
                            selected = selectedAccount?.accountId == acc.accountId,
                            onClick = { selectedAccount = acc },
                            label = {
                                Text(
                                    "${if (acc.toAccountType() == AccountType.SAVING) "Tiết kiệm" else "Thanh toán"} (${acc.balance.toVnd()})",
                                    fontSize = 11.sp
                                )
                            }
                        )
                    }
                }
            } else {
                Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer)) {
                    Text(
                        "Bạn chưa có tài khoản ngân hàng. Vui lòng liên hệ Nhân viên ngân hàng tại chi nhánh để mở tài khoản trước khi thanh toán!",
                        Modifier.padding(12.dp), fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onErrorContainer
                    )
                }
            }

            // Utility-specific interactive UI
            when (utility.id) {
                "electric", "water", "internet", "insurance" -> {
                    OutlinedTextField(
                        value = codeInput,
                        onValueChange = { codeInput = it; billLookedUp = false },
                        label = { Text("Mã khách hàng (VD: PE01001234)") },
                        leadingIcon = { Icon(Icons.Default.Badge, null) },
                        trailingIcon = {
                            TextButton(onClick = {
                                val code = codeInput.ifBlank { "PE01001234" }
                                codeInput = code
                                val base = if (utility.id == "electric") 450_000 else if (utility.id == "water") 145_000 else 280_000
                                val extra = (abs(code.hashCode()) % 8) * 35_000
                                amountInput = (base + extra).toString()
                                detailsSummary = "Kỳ tháng 11/2026 • Hộ cá nhân"
                                billLookedUp = true
                            }) { Text("Tra cứu") }
                        },
                        singleLine = true, modifier = Modifier.fillMaxWidth()
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf("PE01001234" to "Mẫu 1", "PE09008899" to "Mẫu 2").forEach { (sample, label) ->
                            AssistChip(onClick = { codeInput = sample; billLookedUp = false }, label = { Text("$label: $sample", fontSize = 11.sp) })
                        }
                    }
                    if (billLookedUp) {
                        Surface(color = BankGreen.copy(0.1f), shape = RoundedCornerShape(10.dp)) {
                            Text(
                                "Tìm thấy hóa đơn $detailsSummary — Số tiền: ${(amountInput.toDoubleOrNull() ?: 0.0).toVnd()}",
                                Modifier.padding(10.dp), fontSize = 12.sp, color = BankGreen, fontWeight = FontWeight.Medium
                            )
                        }
                    }
                }

                "phone_topup" -> {
                    Text("Nhà mạng:", fontSize = 12.sp, fontWeight = FontWeight.Medium)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf("Viettel", "Mobifone", "Vinaphone").forEach { carrier ->
                            FilterChip(
                                selected = providerName == carrier,
                                onClick = { providerName = carrier; detailsSummary = "Nạp tiền trả trước $carrier" },
                                label = { Text(carrier, fontSize = 12.sp) }
                            )
                        }
                    }
                    OutlinedTextField(
                        value = codeInput,
                        onValueChange = { codeInput = it.filter { c -> c.isDigit() } },
                        label = { Text("Số điện thoại nhận tiền") },
                        leadingIcon = { Icon(Icons.Default.Phone, null) },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                        singleLine = true, modifier = Modifier.fillMaxWidth()
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf("0968123456" to "SĐT mẫu", "0901222333" to "SĐT 2").forEach { (p, lbl) ->
                            AssistChip(onClick = { codeInput = p }, label = { Text("$lbl ($p)", fontSize = 11.sp) })
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf("50000" to "50K", "100000" to "100K", "200000" to "200K", "500000" to "500K").forEach { (p, lbl) ->
                            AssistChip(onClick = { amountInput = p }, label = { Text(lbl) })
                        }
                    }
                }

                "flight" -> {
                    Text("Chọn chặng bay:", fontSize = 12.sp, fontWeight = FontWeight.Medium)
                    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf("SGN → HAN (Khứ hồi)", "SGN → DAD (Khứ hồi)", "SGN → PQC (Khứ hồi)").forEach { r ->
                            FilterChip(selected = selectedRoute == r, onClick = { selectedRoute = r }, label = { Text(r, fontSize = 11.sp) })
                        }
                    }
                    Text("Hãng hàng không:", fontSize = 12.sp, fontWeight = FontWeight.Medium)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf("Vietnam Airlines", "Vietjet Air").forEach { a ->
                            FilterChip(selected = selectedAirline == a, onClick = { selectedAirline = a }, label = { Text(a, fontSize = 12.sp) })
                        }
                    }
                    OutlinedTextField(
                        value = codeInput, onValueChange = { codeInput = it },
                        label = { Text("Mã đặt chỗ / Tên hành khách") }, singleLine = true, modifier = Modifier.fillMaxWidth()
                    )
                }

                "movie" -> {
                    Text("Chọn phim:", fontSize = 12.sp, fontWeight = FontWeight.Medium)
                    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf("Lật Mặt 8 - Vòng Tay Nắng", "Avengers: Secret Wars", "Dune: Messiah").forEach { m ->
                            FilterChip(selected = selectedMovie == m, onClick = { selectedMovie = m }, label = { Text(m, fontSize = 11.sp) })
                        }
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("Số lượng vé: $ticketCount vé (95K/vé)", modifier = Modifier.weight(1f), fontWeight = FontWeight.Medium)
                        IconButton(onClick = { if (ticketCount > 1) ticketCount-- }) { Icon(Icons.Default.Remove, null) }
                        IconButton(onClick = { if (ticketCount < 6) ticketCount++ }) { Icon(Icons.Default.Add, null) }
                    }
                }

                "hotel" -> {
                    Text("Chọn khách sạn:", fontSize = 12.sp, fontWeight = FontWeight.Medium)
                    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf("Vinpearl Resort Nha Trang", "Mường Thanh Luxury Đà Nẵng").forEach { h ->
                            FilterChip(selected = selectedHotel == h, onClick = { selectedHotel = h }, label = { Text(h, fontSize = 11.sp) })
                        }
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("Số đêm lưu trú: $nights đêm", modifier = Modifier.weight(1f), fontWeight = FontWeight.Medium)
                        IconButton(onClick = { if (nights > 1) nights-- }) { Icon(Icons.Default.Remove, null) }
                        IconButton(onClick = { if (nights < 10) nights++ }) { Icon(Icons.Default.Add, null) }
                    }
                }

                "shopping" -> {
                    Text("Chọn đơn hàng / sản phẩm:", fontSize = 12.sp, fontWeight = FontWeight.Medium)
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf(
                            "Tai nghe Bluetooth Pro (Shopee)",
                            "Bàn phím cơ Gaming (Lazada)",
                            "Giáo trình CNTT TDTU (Tiki)"
                        ).forEach { prod ->
                            FilterChip(
                                selected = selectedProduct == prod,
                                onClick = { selectedProduct = prod },
                                label = { Text(prod, fontSize = 12.sp) }
                            )
                        }
                    }
                }

                else -> {
                    OutlinedTextField(
                        value = codeInput, onValueChange = { codeInput = it },
                        label = { Text("Mã sinh viên / Mã thanh toán") },
                        leadingIcon = { Icon(Icons.Default.Badge, null) },
                        singleLine = true, modifier = Modifier.fillMaxWidth()
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf("52200123" to "MSSV mẫu 1", "52300456" to "MSSV mẫu 2").forEach { (sample, label) ->
                            AssistChip(onClick = { codeInput = sample }, label = { Text("$label: $sample", fontSize = 11.sp) })
                        }
                    }
                }
            }

            OutlinedTextField(
                value = amountInput,
                onValueChange = { amountInput = it.filter { c -> c.isDigit() } },
                label = { Text("Số tiền thanh toán") },
                suffix = { Text("₫") },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                singleLine = true, modifier = Modifier.fillMaxWidth()
            )
            val parsedUtilityAmt = amountInput.toDoubleOrNull() ?: 0.0
            if (parsedUtilityAmt > 0.0) {
                Text(
                    "Bằng chữ: ${parsedUtilityAmt.toVndWords()}",
                    fontSize = 12.sp,
                    color = BankBlue,
                    fontWeight = FontWeight.Medium
                )
            }

            Button(
                onClick = {
                    val amt = amountInput.toDoubleOrNull() ?: 0.0
                    val finalCode = codeInput.ifBlank { "TDTU-${System.currentTimeMillis() % 10000}" }
                    onConfirm(selectedAccount, providerName, finalCode, detailsSummary, amt)
                },
                enabled = selectedAccount != null && (amountInput.toDoubleOrNull() ?: 0.0) > 0,
                modifier = Modifier.fillMaxWidth().height(52.dp),
                shape = RoundedCornerShape(14.dp)
            ) {
                Text("Tiếp tục xác thực 2FA", fontWeight = FontWeight.Bold)
            }

            Spacer(Modifier.height(8.dp))
        }
    }
}
