package com.tdtu.bankingapp.presentation.chatbot

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.*
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import com.tdtu.bankingapp.data.model.ChatMessage
import com.tdtu.bankingapp.presentation.theme.*

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChatbotScreen(
    onNavigateTo: (String) -> Unit,
    onBack: () -> Unit,
    viewModel: ChatbotViewModel = hiltViewModel()
) {
    val messages by viewModel.messages.collectAsState()
    val isTyping by viewModel.isTyping.collectAsState()
    val accountOptions by viewModel.accountOptions.collectAsState()
    val selectedAccountId by viewModel.selectedAccountId.collectAsState()
    val apiStatus by viewModel.apiStatus.collectAsState()

    var inputText by remember { mutableStateOf("") }
    val listState = rememberLazyListState()

    LaunchedEffect(messages.size, isTyping) {
        val total = messages.size + if (isTyping) 1 else 0
        if (total > 0) {
            listState.animateScrollToItem(total - 1)
        }
    }

    val suggestions = listOf(
        "Xem số dư & bằng chữ",
        "Thống kê chi tiêu tháng",
        "Chuyển khoản ngay",
        "Bảo mật & Vân tay",
        "Thanh toán hóa đơn",
        "Chi nhánh gần đây"
    )

    val statusDotColor = when {
        apiStatus.isConnected -> BankGreen
        apiStatus.isChecking -> BankGold
        else -> BankRed
    }
    val statusText = when {
        apiStatus.isConnected -> "Đã kết nối"
        apiStatus.isChecking -> "Đang kiểm tra..."
        else -> "Chưa kết nối"
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            Modifier.size(36.dp).clip(CircleShape).background(BankGold),
                            Alignment.Center
                        ) { Icon(Icons.Default.SmartToy, null, tint = BankBlue, modifier = Modifier.size(20.dp)) }
                        Spacer(Modifier.width(10.dp))
                        Column {
                            Text(
                                "TDTU Assistant",
                                color = Color.White,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 15.sp
                            )
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.clickable(enabled = !apiStatus.isChecking) {
                                    viewModel.retryApiConnection()
                                }
                            ) {
                                Box(
                                    Modifier
                                        .size(7.dp)
                                        .clip(CircleShape)
                                        .background(statusDotColor)
                                )
                                Spacer(Modifier.width(5.dp))
                                Text(
                                    statusText,
                                    color = Color.White.copy(alpha = 0.85f),
                                    fontSize = 11.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                },
                navigationIcon = {
                    IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, null, tint = Color.White) }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = BankBlue)
            )
        },
        bottomBar = {
            Column {
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(suggestions) { suggestion ->
                        SuggestionChip(
                            onClick = { viewModel.sendMessage(suggestion) },
                            label = { Text(suggestion, fontSize = 12.sp) }
                        )
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth().padding(8.dp)
                        .navigationBarsPadding(),
                    verticalAlignment = Alignment.Bottom
                ) {
                    OutlinedTextField(
                        value = inputText,
                        onValueChange = { inputText = it },
                        placeholder = { Text("Nhập câu hỏi tài chính...") },
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(24.dp),
                        maxLines = 4,
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                        keyboardActions = KeyboardActions(onSend = {
                            if (inputText.isNotBlank()) {
                                viewModel.sendMessage(inputText)
                                inputText = ""
                            }
                        })
                    )
                    Spacer(Modifier.width(8.dp))
                    FloatingActionButton(
                        onClick = {
                            if (inputText.isNotBlank()) {
                                viewModel.sendMessage(inputText)
                                inputText = ""
                            }
                        },
                        containerColor = BankBlue,
                        modifier = Modifier.size(48.dp)
                    ) {
                        Icon(Icons.AutoMirrored.Filled.Send, null, tint = Color.White)
                    }
                }
            }
        }
    ) { padding ->
        Column(modifier = Modifier.fillMaxSize().padding(padding)) {
            if (accountOptions.isNotEmpty()) {
                Surface(color = Color.White, shadowElevation = 1.dp) {
                    LazyRow(
                        modifier = Modifier.fillMaxWidth(),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        items(accountOptions, key = { it.accountId }) { opt ->
                            val isSelected = opt.accountId == selectedAccountId
                            FilterChip(
                                selected = isSelected,
                                onClick = { viewModel.selectAccount(opt.accountId) },
                                label = {
                                    Text(
                                        opt.shortLabel,
                                        fontSize = 12.sp,
                                        fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal
                                    )
                                },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = BankBlue,
                                    selectedLabelColor = Color.White
                                )
                            )
                        }
                    }
                }
                HorizontalDivider(color = BankCardBorder, thickness = 1.dp)
            }

            LazyColumn(
                state = listState,
                modifier = Modifier.weight(1f).fillMaxWidth(),
                contentPadding = PaddingValues(12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(messages, key = { it.id }) { message ->
                    ChatBubble(
                        message = message,
                        onDeepLinkClick = { link ->
                            val target = link
                                .removePrefix("banking://")
                                .removePrefix("route/")
                                .substringBefore("?")
                                .substringBefore("/")
                                .trim()
                                .lowercase()
                            val resolvedRoute = when (target) {
                                "transfer" -> if (selectedAccountId.isNotEmpty()) "transfer/$selectedAccountId" else "home"
                                "account" -> if (selectedAccountId.isNotEmpty()) "account/$selectedAccountId" else "home"
                                "history", "transaction_history" -> if (selectedAccountId.isNotEmpty()) "history/$selectedAccountId" else "history/ALL"
                                "utilities", "map", "home", "profile", "ekyc" -> target
                                else -> "home"
                            }
                            onNavigateTo(resolvedRoute)
                        }
                    )
                }

                if (isTyping) {
                    item {
                        Row(verticalAlignment = Alignment.Bottom) {
                            Box(
                                Modifier.size(32.dp).clip(CircleShape).background(BankBlue),
                                Alignment.Center
                            ) { Icon(Icons.Default.SmartToy, null, tint = Color.White, modifier = Modifier.size(16.dp)) }
                            Spacer(Modifier.width(8.dp))
                            Card(
                                shape = RoundedCornerShape(16.dp, 16.dp, 16.dp, 4.dp),
                                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
                            ) {
                                Row(Modifier.padding(12.dp, 10.dp), verticalAlignment = Alignment.CenterVertically) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(16.dp),
                                        strokeWidth = 2.dp, color = BankBlue
                                    )
                                    Spacer(Modifier.width(8.dp))
                                    Text(
                                        "Đang soạn trả lời...",
                                        fontSize = 12.sp,
                                        color = MaterialTheme.colorScheme.onSurface.copy(0.5f)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ChatBubble(message: ChatMessage, onDeepLinkClick: (String) -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = if (message.isFromUser) Arrangement.End else Arrangement.Start,
        verticalAlignment = Alignment.Bottom
    ) {
        if (!message.isFromUser) {
            Box(
                Modifier.size(32.dp).clip(CircleShape).background(BankBlue),
                Alignment.Center
            ) { Icon(Icons.Default.SmartToy, null, tint = Color.White, modifier = Modifier.size(16.dp)) }
            Spacer(Modifier.width(8.dp))
        }

        Column(horizontalAlignment = if (message.isFromUser) Alignment.End else Alignment.Start) {
            Card(
                shape = if (message.isFromUser)
                    RoundedCornerShape(16.dp, 16.dp, 4.dp, 16.dp)
                else
                    RoundedCornerShape(16.dp, 16.dp, 16.dp, 4.dp),
                colors = CardDefaults.cardColors(
                    containerColor = if (message.isFromUser) BankBlue
                    else MaterialTheme.colorScheme.surface
                ),
                modifier = Modifier.widthIn(max = 285.dp)
            ) {
                Text(
                    text = message.content,
                    modifier = Modifier.padding(12.dp),
                    color = if (message.isFromUser) Color.White
                    else MaterialTheme.colorScheme.onSurface,
                    fontSize = 14.sp
                )
            }

            message.deepLink?.let { link ->
                Spacer(Modifier.height(4.dp))
                OutlinedButton(
                    onClick = { onDeepLinkClick(link) },
                    border = BorderStroke(1.dp, BankBlue),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                    modifier = Modifier.height(32.dp)
                ) {
                    Icon(
                        Icons.AutoMirrored.Filled.OpenInNew, null,
                        modifier = Modifier.size(14.dp), tint = BankBlue
                    )
                    Spacer(Modifier.width(4.dp))
                    Text("Thực hiện ngay", fontSize = 12.sp, color = BankBlue)
                }
            }
        }
    }
}
