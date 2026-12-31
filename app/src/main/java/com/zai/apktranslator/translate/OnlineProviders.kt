package com.zai.apktranslator.translate

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonPrimitive
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.net.URLEncoder
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

/**
 * v2.4.0 — NHÀ CUNG CẤP DỊCH ONLINE (học từ kiến trúc playtranslate).
 *
 * playtranslate dùng chuỗi backend nhiều tầng: Lingva (Google Translate proxy
 * MIỄN PHÍ, không cần API key) làm lớp online mặc định, cộng nhiều backend AI
 * chuẩn OpenAI-compatible (OpenAI, Gemini, DeepSeek, Mistral, Groq, OpenRouter,
 * Claude, endpoint tự chọn). Áp dụng vào app này:
 *
 *  - [LingvaProvider]        — online miễn phí, không key;
 *  - [OpenAiCompatibleProvider] — 1 class duy nhất dùng được cho MỌI dịch vụ
 *                              chuẩn OpenAI: chỉ cần người dùng nhập endpoint
 *                              + API key + model (lưu trong SettingsStore).
 *
 * Nguyên tắc an toàn (giống MlKitTranslator):
 *  - KHÔNG BAO GIỜ ném exception ra ngoài — lỗi mạng/HTTP chỉ trả null để
 *    chuỗi nhà cung cấp thử nguồn kế tiếp (pipeline không bao giờ chặn).
 *  - Suy giam thích ứng: 3 lần lỗi liên tiếp thì bỏ qua nguồn này cho phần
 *    còn lại của lượt dịch (không đốt timeout cho từng chuỗi nữa).
 *  - Kết quả echo (giống hệt bản gốc) hoặc rỗng coi như thất bại mềm — không
 *    ghi vào bộ nhớ dịch (giữ quy ước "không lưu kết quả rác").
 *
 * v2.5.0 — RETRY + BACKOFF LUỸ THỪA: lỗi TẠM THỜI (429 rate limit, 5xx,
 * timeout, mất kết nối) được thử lại tối đa 2 lần (400ms -> 800ms) trước khi
 * coi là thất bại thật. Lỗi vĩnh viễn (401 sai key, 404 sai URL) KHÔNG thử
 * lại — không đốt thời gian cho thứ không thể thành công.
 *
 * v2.6.0 — DỊCH THEO LÔ ([OpenAiCompatibleProvider.translateBatch]): gói
 * nhiều chuỗi vào MỘT mảng JSON gửi một request duy nhất rồi nhận lại mảng
 * JSON cùng thứ tự — giảm 10-50 lần số request so với dịch từng chuỗi
 * (đỡ đốt rate limit, chi phí API và thời gian chờ RTT).
 *
 * Unit test JVM dùng MockWebServer — KHÔNG cần internet trong CI
 * (app/src/test/.../OnlineProvidersTest.kt).
 */

/** JSON dùng chung: khoá lạ không làm chết parser (API online hay thêm field). */
internal val onlineJson = Json {
    ignoreUnknownKeys = true
    encodeDefaults = true
}

/** Tên ngôn ngữ hiển thị cho prompt AI (chất lượng prompt tốt hơn mã 2 chữ). */
internal val DISPLAY_LANG_NAMES = mapOf(
    "en" to "English",
    "vi" to "Vietnamese",
    "zh" to "Simplified Chinese",
    "zt" to "Traditional Chinese",
    "ja" to "Japanese",
    "ko" to "Korean",
    "fr" to "French",
    "de" to "German",
    "es" to "Spanish",
    "ru" to "Russian",
    "th" to "Thai",
    "pt" to "Portuguese",
    "it" to "Italian",
    "id" to "Indonesian",
    "hi" to "Hindi",
    "ar" to "Arabic"
)

internal fun displayName(code: String): String = DISPLAY_LANG_NAMES[code] ?: code

/**
 * Mã ngôn ngữ ML Kit -> mã Google Translate (Lingva dùng mã Google Translate).
 * ML Kit: "zh" = Han giản thể, "zt" = Han phồn thể; Google: "zh-CN"/"zh-TW".
 */
internal fun lingvaCode(mlKitCode: String): String = when (mlKitCode) {
    "zh" -> "zh-CN"
    "zt" -> "zh-TW"
    else -> mlKitCode
}

/** Encode văn bản thành 1 phân đoạn URL an toàn (khoảng trắng thành %20). */
internal fun encodePathSegment(text: String): String =
    URLEncoder.encode(text, "UTF-8").replace("+", "%20")

// ---------------------------------------------------------------------------
// v2.5.0 — Retry + backoff luỹ thừa cho lỗi mạng tạm thời
// ---------------------------------------------------------------------------

/** Số lần thử lại mặc định (1 lần gọi gốc + 2 lần thử lại). */
internal const val DEFAULT_MAX_RETRIES = 2

/** Delay đầu tiên của backoff — các lần sau nhân đôi (400ms -> 800ms). */
internal const val RETRY_INITIAL_DELAY_MS = 400L

/**
 * Lỗi có khả năng thành công nếu thử lại không?
 *  - IOException (timeout, DNS, EOF, mất kết nối) -> thử lại;
 *  - HTTP 408/429/5xx (đọc từ message của check()) -> thử lại;
 *  - Còn lại (401 sai key, 404 sai URL, JSON hỏng) -> KHÔNG thử lại.
 */
internal fun isRetryableError(e: Throwable): Boolean {
    if (e is java.io.IOException) return true
    val code = Regex("HTTP (\\d{3})").find(e.message ?: "")
        ?.groupValues?.get(1)?.toIntOrNull()
    return code == 408 || code == 429 || code in 500..599
}

/**
 * Chạy [block], thử lại tối đa [maxRetries] lần khi gặp lỗi tạm thời với
 * backoff luỹ thừa (400ms -> 800ms -> …). Hết lần hoặc lỗi vĩnh viễn -> null.
 * CancellationException luôn được ném lại — hủy coroutine không bao giờ nuốt.
 */
internal suspend fun <T> withRetry(
    maxRetries: Int,
    initialDelayMs: Long,
    block: suspend () -> T
): T? {
    var attempt = 0
    var delayMs = initialDelayMs
    while (true) {
        try {
            return block()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (attempt >= maxRetries || !isRetryableError(e)) return null
            delay(delayMs)
            attempt++
            delayMs *= 2
        }
    }
}

// ---------------------------------------------------------------------------
// Lingva — proxy Google Translate miễn phí, không cần API key
// ---------------------------------------------------------------------------

@Serializable
internal data class LingvaResponse(val translation: String? = null)

class LingvaProvider(
    private val host: String,
    override val sourceLang: String,
    private val targetLang: String,
    private val client: OkHttpClient,
    private val maxRetries: Int = DEFAULT_MAX_RETRIES
) : TextTranslator {

    private val consecutiveFailures = AtomicInteger(0)

    override suspend fun translate(text: String): String? {
        if (text.isBlank()) return null
        // Suy giam: nguồn mạng chết thì đừng đốt timeout từng chuỗi nữa
        if (consecutiveFailures.get() >= MAX_CONSECUTIVE_FAILURES) return null
        val result = withContext(Dispatchers.IO) {
            withRetry(maxRetries, RETRY_INITIAL_DELAY_MS) {
                // Host có thể kèm scheme (http:// cho máy tự host) — mặc định https
                val base = if (host.startsWith("http")) host.trimEnd('/')
                else "https://$host"
                val url = "$base/api/v1/" +
                    lingvaCode(sourceLang) + "/" + lingvaCode(targetLang) + "/" +
                    encodePathSegment(text)
                val request = Request.Builder()
                    .url(url)
                    .header("Accept", "application/json")
                    .build()
                client.newCall(request).execute().use { response ->
                    check(response.isSuccessful) { "HTTP ${response.code}" }
                    val body = response.body?.string() ?: error("Thân phản hồi rỗng")
                    onlineJson.decodeFromString<LingvaResponse>(body).translation
                }
            }
        } ?: run {
            consecutiveFailures.incrementAndGet()
            return null
        }
        // Echo / rỗng = thất bại mềm (không đếm lỗi mạng — có thể là tên riêng)
        if (result.isBlank() || result.trim() == text.trim()) return null
        consecutiveFailures.set(0)
        return result
    }

    override fun close() {
        runCatching { client.connectionPool.evictAll() }
    }

    companion object {
        private const val MAX_CONSECUTIVE_FAILURES = 3
    }
}

// ---------------------------------------------------------------------------
// OpenAI-compatible — 1 provider cho OpenAI / Gemini / DeepSeek / Groq /
// OpenRouter / Ollama (localhost) / mọi endpoint tự chọn chuẩn OpenAI
// ---------------------------------------------------------------------------

@Serializable
internal data class ChatMessage(val role: String, val content: String)

@Serializable
internal data class ChatCompletionRequest(
    val model: String,
    val messages: List<ChatMessage>,
    val temperature: Double = 0.2
)

@Serializable
internal data class ChatCompletionChoice(val message: ChatMessage? = null)

@Serializable
internal data class ChatCompletionResponse(
    val choices: List<ChatCompletionChoice> = emptyList()
)

class OpenAiCompatibleProvider(
    private val endpoint: String,
    private val apiKey: String,
    private val model: String,
    override val sourceLang: String,
    private val targetLang: String,
    private val client: OkHttpClient,
    private val maxRetries: Int = DEFAULT_MAX_RETRIES
) : TextTranslator {

    private val consecutiveFailures = AtomicInteger(0)

    override suspend fun translate(text: String): String? {
        if (text.isBlank()) return null
        // Chưa cấu hình đủ 3 trường -> bỏ qua im lặng (chuỗi dịch vẫn chạy bằng nguồn khác)
        if (endpoint.isBlank() || apiKey.isBlank() || model.isBlank()) return null
        if (consecutiveFailures.get() >= MAX_CONSECUTIVE_FAILURES) return null
        val result = withContext(Dispatchers.IO) {
            withRetry(maxRetries, RETRY_INITIAL_DELAY_MS) {
                val body = onlineJson.encodeToString(
                    ChatCompletionRequest.serializer(),
                    ChatCompletionRequest(
                        model = model,
                        messages = listOf(
                            ChatMessage(role = "system", content = systemPrompt()),
                            ChatMessage(role = "user", content = text)
                        )
                    )
                )
                val request = Request.Builder()
                    .url(chatCompletionsUrl())
                    .header("Authorization", "Bearer $apiKey")
                    .header("Content-Type", "application/json")
                    .post(body.toRequestBody("application/json".toMediaType()))
                    .build()
                client.newCall(request).execute().use { response ->
                    check(response.isSuccessful) { "HTTP ${response.code}" }
                    val raw = response.body?.string() ?: error("Thân phản hồi rỗng")
                    val parsed = onlineJson.decodeFromString<ChatCompletionResponse>(raw)
                    parsed.choices.firstOrNull()?.message?.content
                }
            }
        } ?: run {
            consecutiveFailures.incrementAndGet()
            return null
        }
        val cleaned = cleanModelOutput(result)
        if (cleaned.isBlank() || cleaned.trim() == text.trim()) return null
        consecutiveFailures.set(0)
        return cleaned
    }

    // ------------------------------------------------------------------
    // v2.6.0 — DỊCH THEO LÔ (mảng JSON vào -> mảng JSON ra)
    // ------------------------------------------------------------------

    /**
     * Dịch NHIỀU chuỗi với ít request hơn: chia lô tối đa [batchSize] chuỗi,
     * mỗi lô gói thành MỘT mảng JSON gửi một request — giảm 10-50 lần số
     * request so với dịch lẻ (đỡ đốt rate limit, chi phí và thời gian RTT).
     *
     * An toàn (giữ nguyên triết lý "không bao giờ chặn" của pipeline):
     *  - Lỗi mạng/HTTP/parse của MỘT lô -> các chuỗi trong lô đó trả null,
     *    KHÔNG ném exception, các lô khác vẫn chạy tiếp;
     *  - Echo/rỗng -> null mềm (không đếm lỗi mạng);
     *  - Retry + backoff tạm thời y hệt [translate] lẻ;
     *  - Kết quả giữ đúng THỨ TỰ đầu vào: phản hồi lệch kích thước -> cả lô
     *    trả null (tuyệt đối không ghép lệch thứ tự).
     */
    suspend fun translateBatch(
        texts: List<String>,
        batchSize: Int = DEFAULT_BATCH_SIZE
    ): List<String?> {
        if (texts.isEmpty()) return emptyList()
        // Chưa cấu hình đủ 3 trường -> null mềm toàn bộ (y hệt translate lẻ)
        if (endpoint.isBlank() || apiKey.isBlank() || model.isBlank()) {
            return texts.map { null }
        }
        val effectiveBatch = batchSize.coerceIn(1, 64)
        val out = arrayOfNulls<String>(texts.size)
        var offset = 0
        while (offset < texts.size) {
            val chunk = texts.subList(offset, minOf(offset + effectiveBatch, texts.size))
            val answers = withContext(Dispatchers.IO) {
                withRetry(maxRetries, RETRY_INITIAL_DELAY_MS) { requestChunk(chunk) }
            }
            if (answers == null) {
                consecutiveFailures.incrementAndGet()
            } else if (answers.size == chunk.size) {
                for ((i, source) in chunk.withIndex()) {
                    val cleaned = cleanModelOutput(answers[i])
                    out[offset + i] =
                        if (cleaned.isBlank() || cleaned.trim() == source.trim()) null else cleaned
                }
                consecutiveFailures.set(0)
            }
            // answers.size lệch -> cả lô trả null mềm (không ghép lệch thứ tự)
            offset += chunk.size
        }
        return out.toList()
    }

    /** Gửi MỘT lô: user = mảng JSON gốc, phản hồi bắt buộc là mảng JSON dịch. */
    private fun requestChunk(chunk: List<String>): List<String> {
        val body = onlineJson.encodeToString(
            ChatCompletionRequest.serializer(),
            ChatCompletionRequest(
                model = model,
                messages = listOf(
                    ChatMessage(role = "system", content = batchSystemPrompt()),
                    ChatMessage(role = "user", content = onlineJson.encodeToString(chunk))
                )
            )
        )
        val request = Request.Builder()
            .url(chatCompletionsUrl())
            .header("Authorization", "Bearer $apiKey")
            .header("Content-Type", "application/json")
            .post(body.toRequestBody("application/json".toMediaType()))
            .build()
        return client.newCall(request).execute().use { response ->
            check(response.isSuccessful) { "HTTP ${response.code}" }
            val raw = response.body?.string() ?: error("Thân phản hồi rỗng")
            val parsed = onlineJson.decodeFromString<ChatCompletionResponse>(raw)
            val content = parsed.choices.firstOrNull()?.message?.content
                ?: error("Phản hồi thiếu choices")
            parseBatchArray(content, chunk.size)
        }
    }

    /** Prompt cho chế độ lô: cùng quy tắc placeholder/thẻ + quy tắc mảng. */
    internal fun batchSystemPrompt(): String =
        systemPrompt() +
            " 5) The user message is a JSON array of texts. " +
            "Reply with ONLY a JSON array of the SAME length - element i is " +
            "the translation of element i, same order, no extra text."

    override fun close() {
        runCatching { client.connectionPool.evictAll() }
    }

    /**
     * Endpoint người dùng nhập: chấp nhận cả dạng gốc (https://api.../v1)
     * lẫn dạng đủ (…/v1/chat/completions) — tự chuẩn hoá.
     */
    internal fun chatCompletionsUrl(): String {
        val trimmed = endpoint.trim().trimEnd('/')
        return if (trimmed.endsWith("/chat/completions")) trimmed
        else "$trimmed/chat/completions"
    }

    /**
     * Prompt dịch tài nguyên Android — đặt lệnh giữ nguyên placeholder/tags
     * để kết quả đi qua được cổng FormatSafety/QA của app (v1.6.0).
     */
    internal fun systemPrompt(): String =
        "You are a professional translator for Android app resources. " +
            "Translate the user's text from ${displayName(sourceLang)} " +
            "to ${displayName(targetLang)}. Rules: " +
            "1) Keep format placeholders such as %1\$s, %s, %d, %1\$d exactly unchanged. " +
            "2) Keep HTML/XML tags like <b>, <i>, <xliff:g> unchanged. " +
            "3) Preserve leading and trailing spaces. " +
            "4) Output ONLY the translated text - no quotes, no explanation."

    companion object {
        private const val MAX_CONSECUTIVE_FAILURES = 3

        /** v2.6.0 — số chuỗi tối đa trong MỘT request batch. */
        internal const val DEFAULT_BATCH_SIZE = 20

        /**
         * Làm sạch đầu ra LLM: bỏ ``` fence, bỏ cặp quote bọc ngoài (nhiều
         * model hay trả "bản dịch" kèm quote dù đã dặn không quote).
         */
        internal fun cleanModelOutput(raw: String): String {
            var out = raw.trim()
            if (out.startsWith("```")) {
                out = out.removePrefix("```json").removePrefix("```")
                    .removeSuffix("```").trim()
            }
            if (out.length >= 2 &&
                ((out.first() == '"' && out.last() == '"') ||
                    (out.first() == '\u201C' && out.last() == '\u201D'))
            ) {
                out = out.substring(1, out.length - 1).trim()
            }
            return out
        }

        /**
         * v2.6.0 — TÁCH MẢNG JSON từ đầu ra LLM: bỏ fence ```, bỏ chữ thừa
         * trước/sau (nhiều model hay chèn "Here is the translation:"), lấy từ
         * '[' đầu tới ']' cuối. Sai kích thước/sai định dạng -> ném
         * IllegalStateException (withRetry nuốt thành null cho cả lô — KHÔNG
         * ghép lệch thứ tự, điều quan trọng nhất của chế độ lô).
         */
        internal fun parseBatchArray(raw: String, expectedSize: Int): List<String> {
            val text = cleanModelOutput(raw)
            val start = text.indexOf('[')
            val end = text.lastIndexOf(']')
            if (start < 0 || end <= start) error("Phản hồi batch không chứa mảng JSON")
            val array = onlineJson.parseToJsonElement(text.substring(start, end + 1))
            if (array !is JsonArray) error("Phản hồi batch không phải mảng JSON")
            val items = array.map { el -> (el as? JsonPrimitive)?.content ?: "" }
            check(items.size == expectedSize) {
                "Mảng phản hồi ${items.size} phần tử != $expectedSize — không ghép lệch thứ tự"
            }
            return items
        }
    }
}

/** OkHttpClient dùng chung cho các nhà cung cấp online (timeout hợp lý). */
fun onlineHttpClient(): OkHttpClient = OkHttpClient.Builder()
    .connectTimeout(10, TimeUnit.SECONDS)
    .readTimeout(30, TimeUnit.SECONDS)
    .writeTimeout(30, TimeUnit.SECONDS)
    .build()

// ---------------------------------------------------------------------------
// Helpers dùng chung main + test (xây JSON mẫu cho unit test MockWebServer)
// ---------------------------------------------------------------------------

/** Xây chuỗi JSON phản hồi Lingva từ bản dịch. */
internal fun lingvaResponse(translation: String): String =
    onlineJson.encodeToString(LingvaResponse.serializer(), LingvaResponse(translation))

/** Xây chuỗi JSON phản hồi chat completion từ nội dung tin nhắn assistant. */
internal fun chatCompletionResponse(content: String): String =
    onlineJson.encodeToString(
        ChatCompletionResponse.serializer(),
        ChatCompletionResponse(
            choices = listOf(ChatCompletionChoice(message = ChatMessage("assistant", content)))
        )
    )
