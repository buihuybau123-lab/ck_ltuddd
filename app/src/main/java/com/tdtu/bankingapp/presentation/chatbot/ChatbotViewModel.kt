package com.tdtu.bankingapp.presentation.chatbot

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.google.firebase.auth.FirebaseAuth
import com.tdtu.bankingapp.BuildConfig
import com.tdtu.bankingapp.data.model.Account
import com.tdtu.bankingapp.data.model.AccountType
import com.tdtu.bankingapp.data.model.ChatMessage
import com.tdtu.bankingapp.data.model.Transaction
import com.tdtu.bankingapp.domain.repository.AccountRepository
import com.tdtu.bankingapp.util.Result
import com.tdtu.bankingapp.util.TransactionAnalyticsHelper
import com.tdtu.bankingapp.util.toVnd
import com.tdtu.bankingapp.util.toVndWords
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID
import java.util.concurrent.TimeUnit
import javax.inject.Inject

/** Connection state shown in the Chatbot header without exposing internal API details. */
data class ChatbotApiStatus(
    val isConnected: Boolean = false,
    val isChecking: Boolean = true
)

@HiltViewModel
class ChatbotViewModel @Inject constructor(
    private val auth: FirebaseAuth,
    private val accountRepository: AccountRepository
) : ViewModel() {

    private val _messages = MutableStateFlow(
        listOf(
            ChatMessage(
                UUID.randomUUID().toString(),
                "Xin chào! Tôi là trợ lý AI của TDTU Banking. Tôi có thể giúp bạn:\n" +
                    "• Xem số dư từng tài khoản & bằng chữ\n" +
                    "• Thống kê chuyển trả, nhận tiền & 6 danh mục chi tiêu\n" +
                    "• Chuyển khoản, thanh toán hóa đơn & nạp tiền ĐT\n" +
                    "• Tìm chi nhánh gần nhất\n\nBạn cần hỗ trợ gì hôm nay?",
                false
            )
        )
    )
    val messages: StateFlow<List<ChatMessage>> = _messages.asStateFlow()

    private val _isTyping = MutableStateFlow(false)
    val isTyping: StateFlow<Boolean> = _isTyping.asStateFlow()

    private val _primaryAccountId = MutableStateFlow("")
    val primaryAccountId: StateFlow<String> = _primaryAccountId.asStateFlow()

    private val _apiStatus = MutableStateFlow(ChatbotApiStatus())
    val apiStatus: StateFlow<ChatbotApiStatus> = _apiStatus.asStateFlow()

    private var userContextSummary: String = ""
    private var detailedAccountsInfo: String = ""
    private var detailedStatsInfo: String = ""
    private var detailedRecentTxInfo: String = ""

    private val httpClient = OkHttpClient.Builder()
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .build()

    private val geminiModels = listOf(
        "gemini-2.5-flash",
        "gemini-flash-latest",
        "gemini-flash-lite-latest"
    )

    private var contextLoadJob: Job? = null

    init {
        contextLoadJob = loadUserBankingContext()
        checkApiConnection()
    }

    private fun checkApiConnection() {
        val apiKey = BuildConfig.GEMINI_API_KEY.trim()
        if (apiKey.isEmpty()) {
            _apiStatus.value = ChatbotApiStatus(isConnected = false, isChecking = false)
            return
        }
        _apiStatus.value = ChatbotApiStatus(isConnected = false, isChecking = true)
        viewModelScope.launch {
            val probePayload = JSONObject().apply {
                put("contents", JSONArray().apply {
                    put(JSONObject().apply {
                        put("role", "user")
                        put("parts", JSONArray().apply {
                            put(JSONObject().put("text", "OK"))
                        })
                    })
                })
                put("generationConfig", JSONObject().put("maxOutputTokens", 64))
            }.toString()

            val reply = callGeminiEndpoint(apiKey, probePayload)
            _apiStatus.value = ChatbotApiStatus(
                isConnected = reply != null,
                isChecking = false
            )
        }
    }

    private fun loadUserBankingContext(): Job? {
        val uid = auth.currentUser?.uid ?: return null
        return viewModelScope.launch {
            val accRes = accountRepository.getAccountsByUser(uid)
            if (accRes is Result.Success && accRes.data.isNotEmpty()) {
                val accounts = accRes.data
                val preferredPrimary = accounts.firstOrNull { it.toAccountType() == AccountType.CHECKING }
                    ?: accounts.first()
                _primaryAccountId.value = preferredPrimary.accountId

                val totalNum = accounts.sumOf { it.balance }
                val totalStr = "${totalNum.toVnd()} (${totalNum.toVndWords()})"

                // Aggregate transactions across ALL user accounts concurrently
                val allTransactions = coroutineScope {
                    accounts.map { acc ->
                        async {
                            when (val r = accountRepository.getTransactionHistory(acc.accountId)) {
                                is Result.Success -> r.data
                                else -> emptyList()
                            }
                        }
                    }.awaitAll()
                        .flatten()
                        .distinctBy { tx ->
                            tx.txId.ifBlank {
                                "${tx.timestamp.seconds}_${tx.fromAccountId}_${tx.toAccountId}_${tx.amount}_${tx.type}"
                            }
                        }
                        .sortedByDescending { it.timestamp }
                }

                val ownedIds = accounts.map { it.accountId }.toSet()
                val stats = TransactionAnalyticsHelper.computeSpendingStats(allTransactions, ownedIds)

                userContextSummary = "Tổng số dư khả dụng: $totalStr trên ${accounts.size} tài khoản; tổng ${allTransactions.size} giao dịch đã ghi nhận."
                detailedAccountsInfo = buildAccountsSummary(accounts)
                detailedStatsInfo = buildStatsSummary(stats)
                detailedRecentTxInfo = buildRecentTransactionsSummary(allTransactions, ownedIds)
            } else {
                userContextSummary = "Khách hàng hiện chưa mở tài khoản ngân hàng nào."
                detailedAccountsInfo = ""
                detailedStatsInfo = ""
                detailedRecentTxInfo = ""
            }
        }
    }

    private fun buildAccountsSummary(accounts: List<Account>): String {
        return accounts.joinToString("\n") { acc ->
            val typeLabel = when (acc.toAccountType()) {
                AccountType.SAVING -> "Tiết kiệm (LS ${acc.interestRate}%/năm, lãi ${acc.monthlyProfit().toVnd()}/tháng)"
                AccountType.MORTGAGE -> "Vay thế chấp (trả ${acc.monthlyPayment.toVnd()}/tháng hoặc ${(acc.monthlyPayment / 2.0).toVnd()}/2 tuần, còn ${acc.remainingMonths}T)"
                AccountType.CHECKING -> "Thanh toán"
            }
            "• $typeLabel [STK ${acc.accountNumber}]: ${acc.balance.toVnd()} (${acc.balance.toVndWords()})"
        }
    }

    private fun buildStatsSummary(stats: TransactionAnalyticsHelper.SpendingStats): String {
        val catLines = stats.allCategoryTotals
            .filter { it.amount > 0.0 }
            .joinToString(", ") { "${it.category.label}: ${it.amount.toVnd()} (${it.count} GD)" }
        return buildString {
            append("• Tiền vào: +${stats.totalIncoming.toVnd()} (${stats.totalIncoming.toVndWords()})\n")
            append("• Tiền ra: -${stats.totalOutgoing.toVnd()} (${stats.totalOutgoing.toVndWords()})\n")
            append("• Chuyển trả / đi: ${stats.transferOutCount} GD (-${stats.transferOutAmount.toVnd()}) | ")
            append("Nhận chuyển khoản: ${stats.transferInCount} GD (+${stats.transferInAmount.toVnd()})\n")
            append("• Nạp tiền: ${stats.depositCount} GD (+${stats.depositAmount.toVnd()}) | ")
            append("Rút tiền: ${stats.withdrawCount} GD (-${stats.withdrawAmount.toVnd()}) | ")
            append("Hóa đơn & ĐT: ${stats.billsTopupCount} GD (-${stats.billsTopupAmount.toVnd()})")
            if (catLines.isNotEmpty()) {
                append("\n• Theo danh mục chi tiêu: $catLines")
            }
        }
    }

    private fun buildRecentTransactionsSummary(
        transactions: List<Transaction>,
        ownedIds: Set<String>
    ): String {
        if (transactions.isEmpty()) return "Chưa có giao dịch nào."
        val sdf = SimpleDateFormat("dd/MM HH:mm", Locale.getDefault())
        return transactions.take(5).joinToString("\n") { tx ->
            val sign = when {
                tx.fromAccountId in ownedIds && tx.toAccountId in ownedIds -> ""
                tx.fromAccountId in ownedIds -> "-"
                else -> "+"
            }
            val desc = tx.description.ifBlank { tx.type }
            val dateStr = sdf.format(Date(tx.timestamp.toDate().time))
            "• [$dateStr] $desc: $sign${tx.amount.toVnd()}"
        }
    }

    private fun buildSystemPrompt(): String = """
        Bạn là trợ lý tài chính AI chính thức của TDTU Banking.
        Dữ liệu tài chính hiện tại của khách hàng:
        $userContextSummary
        ${if (detailedAccountsInfo.isNotEmpty()) "\nChi tiết tài khoản:\n$detailedAccountsInfo" else ""}
        ${if (detailedStatsInfo.isNotEmpty()) "\nThống kê dòng tiền & danh mục:\n$detailedStatsInfo" else ""}
        ${if (detailedRecentTxInfo.isNotEmpty()) "\n5 giao dịch gần nhất:\n$detailedRecentTxInfo" else ""}

        Quy tắc trả lời:
        - Trả lời chính xác bằng tiếng Việt dựa đúng trên số liệu ở trên, ngắn gọn (2-4 câu).
        - Nếu khách hỏi thực hiện tính năng, gắn đúng 1 thẻ điều hướng ở cuối câu theo mẫu: [deep_link:banking://route]
        Deep links hợp lệ:
        - banking://transfer → Chuyển khoản
        - banking://utilities → Thanh toán hóa đơn / nạp ĐT / đặt vé
        - banking://history → Lịch sử & Thống kê 6 danh mục chi tiêu
        - banking://map → Bản đồ chi nhánh & đường đi bộ
        - banking://home → Trang chủ & quản lý tài khoản
    """.trimIndent()

    fun sendMessage(userInput: String) {
        val trimmed = userInput.trim()
        if (trimmed.isEmpty()) return
        val userMsg = ChatMessage(UUID.randomUUID().toString(), trimmed, true)
        val priorHistory = _messages.value.takeLast(8)
        _messages.value = _messages.value + userMsg
        _isTyping.value = true

        viewModelScope.launch {
            contextLoadJob?.join()
            if (userContextSummary.isEmpty()) {
                val job = loadUserBankingContext()
                contextLoadJob = job
                job?.join()
            }
            val reply = getGeminiResponse(trimmed, priorHistory)
            _isTyping.value = false
            val (content, deepLink) = parseResponse(reply)
            _messages.value = _messages.value + ChatMessage(
                UUID.randomUUID().toString(),
                content,
                false,
                deepLink
            )
        }
    }

    /** Calls configured Gemini models in priority order and returns generated text, or null on failure. */
    private suspend fun callGeminiEndpoint(apiKey: String, payloadJson: String): String? =
        withContext(Dispatchers.IO) {
            val mediaType = "application/json; charset=utf-8".toMediaType()
            for (model in geminiModels) {
                try {
                    val url = "https://generativelanguage.googleapis.com/v1beta/models/$model:generateContent?key=$apiKey"
                    val req = Request.Builder()
                        .url(url)
                        .post(payloadJson.toRequestBody(mediaType))
                        .build()
                    httpClient.newCall(req).execute().use { resp ->
                        if (resp.isSuccessful) {
                            val rawBody = resp.body?.string().orEmpty()
                            val text = JSONObject(rawBody).optJSONArray("candidates")
                                ?.optJSONObject(0)
                                ?.optJSONObject("content")
                                ?.optJSONArray("parts")
                                ?.optJSONObject(0)
                                ?.optString("text")
                            if (!text.isNullOrBlank()) {
                                return@withContext text
                            }
                        }
                    }
                } catch (_: Exception) {
                    // Try next fallback model or fall back cleanly without exposing errors.
                }
            }
            null
        }

    private suspend fun getGeminiResponse(
        userInput: String,
        priorHistory: List<ChatMessage>
    ): String {
        val apiKey = BuildConfig.GEMINI_API_KEY.trim()
        if (apiKey.isEmpty()) {
            _apiStatus.value = ChatbotApiStatus(isConnected = false, isChecking = false)
            return getFallbackResponse(userInput)
        }

        val contentsArray = JSONArray().apply {
            for (msg in priorHistory.drop(1)) {
                put(JSONObject().apply {
                    put("role", if (msg.isFromUser) "user" else "model")
                    put("parts", JSONArray().apply {
                        put(JSONObject().put("text", msg.content))
                    })
                })
            }
            put(JSONObject().apply {
                put("role", "user")
                put("parts", JSONArray().apply {
                    put(JSONObject().put("text", userInput))
                })
            })
        }

        val payload = JSONObject().apply {
            put("systemInstruction", JSONObject().apply {
                put("parts", JSONArray().apply {
                    put(JSONObject().put("text", buildSystemPrompt()))
                })
            })
            put("contents", contentsArray)
            put("generationConfig", JSONObject().apply {
                put("temperature", 0.5)
                put("maxOutputTokens", 1024)
            })
        }.toString()

        val reply = callGeminiEndpoint(apiKey, payload)
        if (!reply.isNullOrBlank()) {
            _apiStatus.value = ChatbotApiStatus(isConnected = true, isChecking = false)
            return reply
        }

        _apiStatus.value = ChatbotApiStatus(isConnected = false, isChecking = false)
        return getFallbackResponse(userInput)
    }

    private fun parseResponse(raw: String): Pair<String, String?> {
        val linkRegex = Regex("\\[deep_link:(banking://[^\\]]+)\\]")
        val match = linkRegex.find(raw)
        val deepLink = match?.groupValues?.get(1)
        val cleanContent = raw.replace(linkRegex, "").trim()
        return Pair(cleanContent, deepLink)
    }

    private fun getFallbackResponse(input: String): String {
        val lower = input.lowercase(Locale.ROOT)
        return when {
            "thống kê" in lower || "chi tiêu" in lower || "chuyển trả" in lower || "danh mục" in lower -> {
                val body = if (detailedStatsInfo.isNotEmpty()) {
                    "Thống kê tài chính tổng hợp của bạn:\n$detailedStatsInfo"
                } else {
                    "Chưa có dữ liệu thống kê giao dịch."
                }
                "$body\n\nNhấn nút bên dưới để xem biểu đồ chi tiết 6 danh mục. [deep_link:banking://history]"
            }
            "chuyển" in lower || "transfer" in lower ->
                "Bạn muốn chuyển tiền nội bộ (miễn phí) hay liên ngân hàng? Nhấn nút bên dưới để mở màn hình Chuyển khoản bảo mật 2FA. [deep_link:banking://transfer]"
            "điện thoại" in lower || "nạp đt" in lower || "điện" in lower || "nước" in lower ||
                "hóa đơn" in lower || "vé" in lower || "mua" in lower || "học phí" in lower || "bảo hiểm" in lower ->
                "Bạn có thể thanh toán hóa đơn Điện/Nước/Internet, nạp ĐT, mua vé máy bay/phim, đặt phòng hoặc đóng học phí ngay tại mục Tiện ích. [deep_link:banking://utilities]"
            "giao dịch" in lower || "lịch sử" in lower || "tháng" in lower ->
                "5 giao dịch gần nhất trên tất cả tài khoản:\n${detailedRecentTxInfo.ifEmpty { "Chưa có giao dịch nào." }}\n\nXem chi tiết & biểu đồ dòng tiền tại Lịch sử giao dịch. [deep_link:banking://history]"
            "chi nhánh" in lower || "atm" in lower || "gần" in lower || "bản đồ" in lower || "đường" in lower ->
                "Tôi sẽ mở Bản đồ GPS và gợi ý đường đi bộ ngắn nhất tới chi nhánh TDTU Banking gần bạn. [deep_link:banking://map]"
            "số dư" in lower || "tài khoản" in lower || "tiết kiệm" in lower || "lãi" in lower || "vay" in lower || "bằng chữ" in lower ->
                "${if (detailedAccountsInfo.isNotEmpty()) "$userContextSummary\n\n$detailedAccountsInfo" else userContextSummary} [deep_link:banking://home]"
            else ->
                "Tôi có thể hỗ trợ bạn:\n• Xem số dư từng tài khoản & bằng chữ\n• Xem thống kê chuyển trả, nhận tiền & 6 danh mục\n• Chuyển khoản & thanh toán tiện ích\n• Tìm chi nhánh gần nhất\nHãy chọn gợi ý hoặc đặt câu hỏi nhé! [deep_link:banking://home]"
        }
    }
}
