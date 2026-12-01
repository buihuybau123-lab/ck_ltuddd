package com.tdtu.bankingapp.presentation.chatbot

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.google.firebase.auth.FirebaseAuth
import com.tdtu.bankingapp.data.model.ChatMessage
import com.tdtu.bankingapp.domain.repository.AccountRepository
import com.tdtu.bankingapp.util.Result
import com.tdtu.bankingapp.util.toVnd
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.*
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID
import java.util.concurrent.TimeUnit
import javax.inject.Inject

@HiltViewModel
class ChatbotViewModel @Inject constructor(
    private val auth: FirebaseAuth,
    private val accountRepository: AccountRepository
) : ViewModel() {

    private val _messages = MutableStateFlow<List<ChatMessage>>(listOf(
        ChatMessage(
            UUID.randomUUID().toString(),
            "Xin chào! Tôi là trợ lý AI của TDTU Banking. Tôi có thể giúp bạn:\n• Chuyển khoản\n• Thanh toán hóa đơn & nạp tiền ĐT\n• Xem số dư & giao dịch trong tháng\n• Tìm chi nhánh gần nhất\n\nBạn cần hỗ trợ gì hôm nay?",
            false
        )
    ))
    val messages: StateFlow<List<ChatMessage>> = _messages.asStateFlow()

    private val _isTyping = MutableStateFlow(false)
    val isTyping: StateFlow<Boolean> = _isTyping.asStateFlow()

    private val _primaryAccountId = MutableStateFlow("")
    val primaryAccountId: StateFlow<String> = _primaryAccountId.asStateFlow()

    private var userContextSummary: String = ""
    private var detailedAccountsInfo: String = ""
    private var detailedRecentTxInfo: String = ""

    // Gemini API key - replace with a valid Google AI Studio key from https://aistudio.google.com/apikey
    private val GEMINI_API_KEY = "AIzaSyAwp-jgAlb0Dq7xw_jzrcLHaViEIApT1tUY"

    private val httpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .build()

    init {
        loadUserBankingContext()
    }

    private fun loadUserBankingContext() {
        val uid = auth.currentUser?.uid ?: return
        viewModelScope.launch {
            val accRes = accountRepository.getAccountsByUser(uid)
            if (accRes is Result.Success && accRes.data.isNotEmpty()) {
                val accounts = accRes.data
                _primaryAccountId.value = accounts.first().accountId
                val total = accounts.sumOf { it.balance }.toVnd()
                val txRes = accountRepository.getTransactionHistory(accounts.first().accountId)
                val txList = if (txRes is Result.Success) txRes.data else emptyList()
                val recentTotal = txList.take(5).sumOf { it.amount }.toVnd()

                userContextSummary = "Tổng số dư của bạn là $total (${accounts.size} tài khoản), có ${txList.size} giao dịch (5 GD gần nhất: $recentTotal)."
                detailedAccountsInfo = accounts.joinToString("\n") { acc ->
                    val typeLabel = when (acc.type) {
                        "SAVING" -> "Tiết kiệm (${acc.interestRate}%/năm)"
                        "MORTGAGE" -> "Vay (trả ${acc.monthlyPayment.toVnd()}/tháng)"
                        else -> "Thanh toán"
                    }
                    "• $typeLabel [${acc.accountNumber}]: ${acc.balance.toVnd()}"
                }
                detailedRecentTxInfo = if (txList.isEmpty()) {
                    "Chưa có giao dịch nào trong tháng."
                } else {
                    txList.take(3).joinToString("\n") { tx ->
                        "• ${tx.description.ifEmpty { tx.type }}: ${tx.amount.toVnd()}"
                    }
                }
            } else {
                userContextSummary = "Bạn chưa mở tài khoản ngân hàng nào."
            }
        }
    }

    private fun buildSystemPrompt(): String = """
        Bạn là trợ lý AI thông minh của TDTU Banking - ngân hàng số dành cho sinh viên và khách hàng Tôn Đức Thắng.
        $userContextSummary
        
        Nhiệm vụ của bạn:
        - Trả lời câu hỏi về các dịch vụ ngân hàng bằng tiếng Việt, ngắn gọn và thân thiện.
        - Hướng dẫn khách hàng thực hiện các giao dịch.
        - Khi khách hàng muốn thực hiện hành động, cung cấp đúng 1 deep link phù hợp ở cuối câu trong format: [deep_link:banking://route]
        
        Deep links có sẵn:
        - banking://transfer → Chuyển khoản
        - banking://utilities → Thanh toán hóa đơn / nạp tiền điện thoại / đặt vé
        - banking://history → Xem lịch sử giao dịch trong tháng
        - banking://map → Tìm chi nhánh ngân hàng gần nhất
        - banking://home → Trang chủ / xem số dư tài khoản
        
        Phong cách: Chuyên nghiệp, thân thiện, ngắn gọn (tối đa 3-4 câu mỗi phản hồi).
    """.trimIndent()

    fun sendMessage(userInput: String) {
        val userMsg = ChatMessage(
            UUID.randomUUID().toString(),
            userInput,
            true
        )
        _messages.value = _messages.value + userMsg
        _isTyping.value = true

        viewModelScope.launch {
            val reply = getGeminiResponse(userInput)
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

    private suspend fun getGeminiResponse(userInput: String): String = withContext(Dispatchers.IO) {
        val models = listOf("gemini-2.5-flash", "gemini-2.5-flash-lite", "gemini-2.0-flash")
        val payload = JSONObject().apply {
            put("systemInstruction", JSONObject().apply {
                put("parts", JSONArray().apply {
                    put(JSONObject().put("text", buildSystemPrompt()))
                })
            })
            put("contents", JSONArray().apply {
                put(JSONObject().apply {
                    put("role", "user")
                    put("parts", JSONArray().apply {
                        put(JSONObject().put("text", userInput))
                    })
                })
            })
            put("generationConfig", JSONObject().apply {
                put("temperature", 0.7)
                put("maxOutputTokens", 500)
            })
        }.toString()

        for (model in models) {
            try {
                val url = "https://generativelanguage.googleapis.com/v1beta/models/$model:generateContent?key=$GEMINI_API_KEY"
                val request = Request.Builder()
                    .url(url)
                    .post(payload.toRequestBody("application/json; charset=utf-8".toMediaType()))
                    .build()

                httpClient.newCall(request).execute().use { response ->
                    val rawBody = response.body?.string() ?: ""
                    if (response.isSuccessful) {
                        val json = JSONObject(rawBody)
                        val text = json.optJSONArray("candidates")
                            ?.optJSONObject(0)
                            ?.optJSONObject("content")
                            ?.optJSONArray("parts")
                            ?.optJSONObject(0)
                            ?.optString("text")
                        if (!text.isNullOrBlank()) return@withContext text
                    }
                }
            } catch (_: Exception) {
                // Try next model or fallback
            }
        }
        getFallbackResponse(userInput)
    }

    private fun parseResponse(raw: String): Pair<String, String?> {
        val linkRegex = Regex("\\[deep_link:(banking://[^\\]]+)\\]")
        val match = linkRegex.find(raw)
        val deepLink = match?.groupValues?.get(1)
        val cleanContent = raw.replace(linkRegex, "").trim()
        return Pair(cleanContent, deepLink)
    }

    private fun getFallbackResponse(input: String): String {
        val lower = input.lowercase()
        return when {
            "chuyển" in lower || "transfer" in lower ->
                "Bạn muốn chuyển tiền nội bộ (miễn phí) hay liên ngân hàng? Nhấn nút bên dưới để mở màn hình Chuyển khoản bảo mật 2FA. [deep_link:banking://transfer]"
            "điện thoại" in lower || "nạp" in lower || "điện" in lower || "nước" in lower || "hóa đơn" in lower || "vé" in lower || "mua" in lower ->
                "Bạn có thể thanh toán hóa đơn điện/nước, nạp tiền điện thoại, mua vé máy bay/phim hay đặt phòng ngay tại mục Tiện ích. [deep_link:banking://utilities]"
            "giao dịch" in lower || "lịch sử" in lower || "tháng" in lower ->
                "Giao dịch gần đây của bạn:\n${detailedRecentTxInfo.ifEmpty { "Chưa có giao dịch nào." }}\n\nXem chi tiết & thống kê dòng tiền tại Lịch sử giao dịch. [deep_link:banking://history]"
            "chi nhánh" in lower || "atm" in lower || "gần" in lower || "bản đồ" in lower || "đường" in lower ->
                "Tôi sẽ mở Bản đồ GPS và gợi ý đường đi bộ ngắn nhất tới chi nhánh TDTU Banking gần bạn. [deep_link:banking://map]"
            "số dư" in lower || "tài khoản" in lower || "tiết kiệm" in lower || "lãi" in lower || "vay" in lower ->
                "${if (detailedAccountsInfo.isNotEmpty()) "Thông tin tài khoản của bạn:\n$detailedAccountsInfo" else userContextSummary} [deep_link:banking://home]"
            else ->
                "Tôi có thể hỗ trợ bạn:\n• Chuyển khoản nhanh\n• Thanh toán hóa đơn / Nạp ĐT\n• Xem số dư & giao dịch tháng\n• Tìm chi nhánh gần nhất\nHãy chọn gợi ý hoặc hỏi tôi nhé! [deep_link:banking://home]"
        }
    }
}
