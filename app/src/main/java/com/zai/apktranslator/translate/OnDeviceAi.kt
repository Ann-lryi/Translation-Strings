package com.zai.apktranslator.translate

import android.content.Context
import android.os.Build
import com.google.mediapipe.tasks.genai.llminference.LlmInference
import com.google.mediapipe.tasks.genai.llminference.LlmInferenceSession
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import java.io.Closeable
import java.io.File
import java.util.concurrent.atomic.AtomicInteger

/**
 * v3.0.0 — NÂNG TẦNG MỚI: AI TRÊN THIẾT BẠI (GOOGLE AI EDGE).
 *
 * Cả app đến nay đã có 5 lớp dịch: bộ nhớ dịch -> so khớp mờ -> ML Kit
 * (mô hình "truyền thống" on-device) -> Lingva (online miễn phí) -> AI
 * OpenAI-compatible (online, cần key). Lớp mới lấp khoảng trống giữa ML Kit
 * và AI cloud: **một LLM thật (Gemma 3) chạy NGUYÊN TRÊN MÁY** qua Google AI
 * Edge LLM Inference API (MediaPipe tasks-genai) — dịch chất lượng cao hơn
 * ML Kit cho câu dài/thuật ngữ, mà KHÔNG cần mạng, KHÔNG cần API key, KHÔNG
 * gửi dữ liệu ra ngoài (riêng tư tuyệt đối).
 *
 * Người dùng tải mô hình một lần (Gemma 3 1B int4, ~530 MB, định dạng .task
 * từ Hugging Face litert-community), app sao chép vào bộ nhớ riêng rồi dùng
 * cho mọi lượt dịch. Nguyên tắc an toàn giữ nguyên y hệt các nhà cung cấp
 * khác: lỗi -> null mềm, pipeline KHÔNG BAO GIỜ chặn; echo/rỗng -> bỏ; suy
 * giam 3 lỗi liên tiếp cho phần còn lại của lượt dịch.
 *
 * Kiến trúc 3 tầng để unit test được trên JVM KHÔNG cần thiết bị (MediaPipe
 * chỉ nạp thư viện gốc khi chạy thật trên máy Android):
 *  - [LlmEngine]           — giao diện sinh văn bản thuần (fake được trong test);
 *  - [MediaPipeLlmEngine]  — cài thật bằng LlmInference của Google AI Edge;
 *  - [OnDeviceAiProvider]  — nhà cung cấp chuỗi: prompt/clean/breaker như các
 *    provider khác, không biết bên dưới là engine gì.
 */

/** Android 12 (API 31) — mức tối thiểu Google khuyến nghị cho LLM on-device. */
const val ON_DEVICE_MIN_SDK = 31

/**
 * Engine sinh văn bản thuần — điểm cắt để unit test không cần MediaPipe.
 * [close] chỉ nên gọi bởi [OnDeviceAiEnginePool] (engine dùng chung).
 * Là interface thường (không fun interface) vì kế thừa Closeable đã có
 * abstract close() — fun interface chỉ cho phép đúng 1 abstract method.
 */
interface LlmEngine : Closeable {
    suspend fun generate(prompt: String): String
    override fun close()
}

/**
 * Cài thật: Google AI Edge LLM Inference (MediaPipe tasks-genai).
 * Một engine nạp MỘT mô hình vào bộ nhớ (tốn vài giây + ~600 MB RAM cho
 * Gemma 3 1B int4) — vì vậy engine được CHIA SẺ qua [OnDeviceAiEnginePool],
 * không tạo mới cho từng chuỗi dịch. Mỗi câu hỏi dùng một
 * [LlmInferenceSession] riêng để không dồn ngữ cảnh giữa các chuỗi (mỗi chuỗi
 * APK dịch độc lập) — tạo/hủy session rẻ, chỉ nạp model lần đầu tốn thời gian.
 */
class MediaPipeLlmEngine(
    context: Context,
    modelPath: String,
    private val maxTokens: Int = DEFAULT_MAX_TOKENS
) : LlmEngine {

    private val llm: LlmInference

    init {
        val options = LlmInference.LlmInferenceOptions.builder()
            .setModelPath(modelPath)
            .setMaxTokens(maxTokens)
            .build()
        llm = LlmInference.createFromOptions(context.applicationContext, options)
    }

    override suspend fun generate(prompt: String): String =
        withContext(Dispatchers.IO) {
            withTimeout(GENERATION_TIMEOUT_MS) {
                val session = LlmInferenceSession.createFromOptions(
                    llm,
                    LlmInferenceSession.LlmInferenceSessionOptions.builder()
                        .setTemperature(0.2f)
                        .build()
                )
                val deferred = CompletableDeferred<String>()
                try {
                    session.addQueryChunk(prompt)
                    session.generateResponseAsync { partial, done ->
                        if (done) deferred.complete(partial)
                    }
                    deferred.await()
                } finally {
                    runCatching { session.close() }
                }
            }
        }

    override fun close() {
        runCatching { llm.close() }
    }

    companion object {
        /** Độ dài tối đa chuỗi vào + ra (chuỗi resource Android thường ngắn). */
        const val DEFAULT_MAX_TOKENS = 1024

        /** Giới hạn chờ 1 câu dịch — chậm quá coi như lỗi mềm (không treo worker). */
        const val GENERATION_TIMEOUT_MS = 120_000L
    }
}

/**
 * BỂ CHIA SẺ ENGINE theo đường dẫn mô hình (refcount): 6 worker + chuỗi Han
 * đều dùng chung MỘT engine đã nạp — không tốn 6 lần bộ nhớ. Đếm tham chiếu:
 * provider nào lấy engine thì phải nhả lại khi chuỗi bị đóng; về 0 thì hủy
 * engine thật (giải phóng ~600 MB) — lượt dịch sau nạp lại khi cần.
 */
object OnDeviceAiEnginePool {

    private val lock = Any()
    private val engines = HashMap<String, LlmEngine>()
    private val refcounts = HashMap<String, Int>()

    /**
     * Điểm tạo engine thật — unit test JVM gán lại hàm này để dùng engine giả
     * (MediaPipe thật chỉ chạy được trên máy Android có thư viện native).
     * Context nullable chỉ phục vụ test: creator mặc định bắt buộc non-null.
     */
    internal var createEngine: (Context?, String) -> LlmEngine =
        { context, path -> MediaPipeLlmEngine(requireNotNull(context), path) }

    /** Lấy engine cho [modelPath] — có sẵn thì dùng lại, chưa có thì nạp mới. */
    fun acquire(context: Context?, modelPath: String): LlmEngine = synchronized(lock) {
        val existing = engines[modelPath]
        if (existing != null) {
            refcounts[modelPath] = (refcounts[modelPath] ?: 0) + 1
            return existing
        }
        val engine = createEngine(context, modelPath)
        engines[modelPath] = engine
        refcounts[modelPath] = 1
        engine
    }

    /**
     * Nhả 1 tham chiếu — về 0 thì đóng engine thật. Nhả khi không giữ gì
     * (chưa từng acquire / đã nhả rồi) là no-op an toàn.
     */
    fun release(modelPath: String) = synchronized(lock) {
        val count = (refcounts[modelPath] ?: return)
        if (count <= 1) {
            engines.remove(modelPath)?.let { runCatching { it.close() } }
            refcounts.remove(modelPath)
        } else {
            refcounts[modelPath] = count - 1
        }
        Unit
    }

    /** Chỉ dùng trong unit test — xóa sạch trạng thái bể giữa các test. */
    internal fun resetForTest() = synchronized(lock) {
        engines.values.forEach { runCatching { it.close() } }
        engines.clear()
        refcounts.clear()
    }
}

/**
 * v3.0.0 — NHÀ CUNG CẤP AI TRÊN THIẾT BẠI trong chuỗi dịch.
 *
 * Vị trí trong chuỗi chuẩn: SAU ML Kit, TRƯỚC Lingva/AI cloud — nhóm "on-
 * device" đứng trước nhóm "online" (nguyên tắc offline-first: dùng những gì
 * có sẵn trong máy trước khi cần mạng). [acquireEngine] null = máy không đủ
 * điều kiện (Android < 12) hoặc chưa bật — nhà cung cấp trả null mềm cho MỌI
 * chuỗi, chuỗi dịch vẫn chạy bằng các nguồn khác như cũ.
 */
class OnDeviceAiProvider(
    private val modelPath: String,
    override val sourceLang: String,
    private val targetLang: String,
    private val acquireEngine: ((String) -> LlmEngine)?
) : TextTranslator {

    private var engine: LlmEngine? = null
    private var engineTried = false
    private val consecutiveFailures = AtomicInteger(0)

    override suspend fun translate(text: String): String? {
        if (text.isBlank()) return null
        val factory = acquireEngine ?: return null
        if (modelPath.isBlank() || !File(modelPath).isFile) return null
        // Suy giam: engine lỗi liên tiếp 3 lần thì đừng nạp model/generate nữa
        if (consecutiveFailures.get() >= MAX_CONSECUTIVE_FAILURES) return null

        // Nạp engine ĐÚNG MỘT lần đầu dùng; lỗi nạp (file hỏng, thiếu RAM…)
        // coi như nguồn này không dùng được cho cả lượt — không thử lại.
        if (!engineTried) {
            engineTried = true
            engine = runCatching { factory(modelPath) }.getOrNull()
        }
        val eng = engine ?: return null

        val answer = try {
            eng.generate(onDeviceTranslatePrompt(text, sourceLang, targetLang))
        } catch (e: kotlinx.coroutines.CancellationException) {
            // Timeout của câu DỊCH (scope con) = lỗi mềm; hủy của CÔNG VIỆC
            // cha phải được ném lại để pipeline dừng đúng.
            if (e !is TimeoutCancellationException) throw e
            null
        } catch (e: Exception) {
            null
        }

        val cleaned = answer?.let { OpenAiCompatibleProvider.cleanModelOutput(it) }
        if (cleaned.isNullOrBlank() || cleaned.trim() == text.trim()) {
            if (answer == null) consecutiveFailures.incrementAndGet()
            // Echo/rỗng = thất bại mềm (không đếm lỗi — có thể là tên riêng)
            return null
        }
        consecutiveFailures.set(0)
        return cleaned
    }

    /** Chỉ nhả engine về bể KHI đã từng lấy (không đóng của người khác). */
    override fun close() {
        val acquired = engine != null
        engine = null
        if (acquired) OnDeviceAiEnginePool.release(modelPath)
    }

    companion object {
        private const val MAX_CONSECUTIVE_FAILURES = 3
    }
}

/**
 * Prompt dịch cho LLM on-device — cùng quy tắc placeholder/thẻ với prompt
 * cloud ([OpenAiCompatibleProvider.systemPrompt]) để kết quả đi qua được cổng
 * FormatSafety/QA. LLM nhỏ kiểu Gemma cần lệnh gọn, bọc văn bản giữa cặp dấu
 * <text></text> để không nhầm phần dặn với phần cần dịch.
 */
internal fun onDeviceTranslatePrompt(
    text: String,
    sourceLang: String,
    targetLang: String
): String =
    "You are a professional translator for Android app resources. " +
        "Translate the text between <text> and </text> from " +
        displayName(sourceLang) + " to " + displayName(targetLang) + ". Rules: " +
        "1) Keep format placeholders such as %1\$s, %s, %d exactly unchanged. " +
        "2) Keep HTML/XML tags like <b>, <i>, <xliff:g> unchanged. " +
        "3) Preserve leading and trailing spaces. " +
        "4) Output ONLY the translated text - no quotes, no explanation. " +
        "Text: <text>" + text + "</text> Translation:"

/**
 * Lọc điều kiện máy: Android 12+ (API 31) mới cho phép chạy LLM on-device.
 * Trả về hàm lấy engine từ bể chia sẻ, hoặc null nếu máy không đủ điều kiện —
 * chuỗi dịch không thêm lớp này (giữ nguyên hành vi offline cũ).
 */
fun onDeviceEngineFactory(context: Context): ((String) -> LlmEngine)? {
    if (Build.VERSION.SDK_INT < ON_DEVICE_MIN_SDK) return null
    return { path -> OnDeviceAiEnginePool.acquire(context, path) }
}
