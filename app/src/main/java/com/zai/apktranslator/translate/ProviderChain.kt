package com.zai.apktranslator.translate

import com.zai.apktranslator.core.FuzzyMatch
import com.zai.apktranslator.store.OnlineSettings
import com.zai.apktranslator.store.TranslationMemory
import okhttp3.OkHttpClient
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger

/**
 * v2.3.0 — THỐNG KÊ THEO NGUỒN DỊCH (nền cho tính năng báo cáo thống kê).
 *
 * Đếm số đoạn được phục vụ bởi từng nguồn: "memory" (bộ nhớ dịch trả ngay),
 * "mlkit" (AI on-device), "dict" (từ điển offline cứu box trong MlKitTranslator)…
 * An toàn đa luồng (6 worker đếm đồng thời) và có thể reset mỗi lượt dịch.
 */
object TranslateStats {
    private val hits = ConcurrentHashMap<String, AtomicInteger>()
    private val misses = AtomicInteger(0)

    fun hit(tag: String) {
        hits.getOrPut(tag) { AtomicInteger(0) }.incrementAndGet()
    }

    /** Không nguồn nào dịch được đoạn này (engine sẽ ném TranslateFailedException). */
    fun miss() {
        misses.incrementAndGet()
    }

    /** Ảnh chụp thống kê hiện tại: từng nguồn -> số đoạn phục vụ. */
    fun snapshot(): Map<String, Int> {
        val out = LinkedHashMap<String, Int>()
        for ((tag, n) in hits) out[tag] = n.get()
        if (misses.get() > 0) out["miss"] = misses.get()
        return out
    }

    fun totalHits(): Int = hits.values.fold(0) { acc, n -> acc + n.get() }

    /** Đặt lại đầu mỗi lượt dịch — thống kê phản ánh đúng LƯỢT hiện tại. */
    fun reset() {
        hits.clear()
        misses.set(0)
    }
}

/**
 * v2.3.0 — BỘ NHỚ DỊCH NHƯ MỘT NHÀ CUNG CẤP (tính năng 2).
 * Chỉ tra bảng (không AI) nên trả kết quả gần như tức thời; null = bỏ qua
 * để chuỗi nhà cung cấp tiếp theo xử lý.
 */
class MemoryBackedTranslator(
    private val memory: TranslationMemory,
    private val sourceTag: String,
    private val targetTag: String
) : TextTranslator {
    override val sourceLang: String get() = sourceTag

    override suspend fun translate(text: String): String? =
        memory.lookup(sourceTag, targetTag, text)

    override fun close() {}
}

/**
 * v2.4.0 — SO KHỚP MỜ NHƯ MỘT NHÀ CUNG CẤP (học ý tưởng TM chuyên nghiệp).
 * Chạy SAU tra exact, TRƯỚC AI: chuỗi chỉ khác chút ít giữa các phiên bản APK
 * ("Settings" vs "Settings!", "Save changes" vs "Save change") được phục vụ
 * bằng bản dịch đã chấm của chuỗi gần giống nhất — KHÔNG cần AI, nhanh
 * hơn và nhất quán hơn. An toàn: bắt buộc cùng hồ sơ placeholder/thẻ XML,
 * ngưỡng tương đồng 0.92 (Jaro-Winkler + Levenshtein chuẩn hoá).
 */
class FuzzyMemoryTranslator(
    private val memory: TranslationMemory,
    private val sourceTag: String,
    private val targetTag: String,
    private val threshold: Double = FuzzyMatch.DEFAULT_THRESHOLD
) : TextTranslator {
    override val sourceLang: String get() = sourceTag

    override suspend fun translate(text: String): String? =
        memory.lookupFuzzy(sourceTag, targetTag, text, threshold)

    override fun close() {}
}

/**
 * v2.3.0 — CHUỖI NHÀ CUNG CẤP DỊCH (tính năng 9 — kiến trúc fallback).
 *
 * Thử lần lượt từng nhà cung cấp theo THỨ TỰ khai báo; nhà cung cấp đầu tiên
 * trả kết quả hợp lệ thắng. Chuỗi chuẩn hiện tại:
 *
 *   [memory]  Bộ nhớ dịch (Room DB) — trả NGAY bản dịch chuẩn đã ghi từ các
 *             lượt trước, đảm bảo nhất quán giữa các phiên bản APK;
 *   [memory-fuzzy] (v2.4.0) So khớp mờ — bản dịch của chuỗi GẦN GIỐNG (Jaro-
 *             Winkler/Levenshtein ≥ 0.92, cùng hồ sơ placeholder/thẻ) đã được
 *             ghi trước đây — không cần AI, không tốn thời gian;
 *   [mlkit]   AI on-device ML Kit — bên trong đã có lưới an toàn từ điển
 *             offline 1303 mục (ZhDictionary) cho chuỗi Han khi dịch về Việt.
 *   [on-device-ai] (v3.0.0) AI TRÊN THIẾT BẠI Google AI Edge — LLM thật
 *             (Gemma 3) chạy nguyên trong máy: chất lượng cao hơn ML Kit cho
 *             câu dài/thuật ngữ, không cần mạng, không gửi dữ liệu ra ngoài.
 *             Chỉ xuất hiện khi người dùng đã tải mô hình và bật trong Cài đặt.
 *   [lingva]  (v2.4.0) Lingva — Google Translate proxy MIỄN PHÍ, không cần
 *             API key — nguồn online tự gợi ý khi có mạng.
 *   [ai]      (v2.4.0) Endpoint OpenAI-compatible người dùng cấu hình
 *             (OpenAI/Gemini/DeepSeek/Groq/OpenRouter/Ollama…).
 *
 * Nguyên tắc an toàn:
 *  - Lỗi của MỘT nhà cung cấp (exception) không làm chết pipeline — bỏ qua
 *    và thử nhà cung cấp kế tiếp (giữ hành vi "không bao giờ chặn" của app).
 *  - Kết quả "null"/rỗng/"null" chuỗi không được coi là thành công.
 *  - Kết quả từ nhà cung cấp THẬT (không phải memory) được GHI NGƯỢC vào bộ
 *    nhớ dịch — các lượt sau dùng lại không cần AI.
 *
 * Tương thích hoàn toàn với [TextTranslator]: TranslationEngine không cần
 * biết bên dưới là bộ nhớ, AI hay từ điển (giữ nguyên thiết kế v1.6.0).
 */
class ProviderChain(
    private val sourceTag: String,
    private val targetTag: String,
    private val providers: List<Pair<String, TextTranslator>>,
    private val memory: TranslationMemory? = null
) : TextTranslator {

    override val sourceLang: String get() = sourceTag

    override suspend fun translate(text: String): String? {
        for ((tag, provider) in providers) {
            val result = runCatching { provider.translate(text) }.getOrNull()
            if (result.isNullOrBlank() || result == "null") continue
            TranslateStats.hit(tag)
            if (tag != TAG_MEMORY && memory != null) {
                memory.remember(sourceTag, targetTag, text, result)
            }
            return result
        }
        TranslateStats.miss()
        return null
    }

    /**
     * v2.6.0 — DỊCH THEO LÔ QUA CHUỖI (nền cho gom batch request AI, giảm
     * 10-50 lần số request): bộ nhớ exact -> khớp mờ -> AI mảng JSON (chỉ
     * [OpenAiCompatibleProvider] hỗ trợ giao thức mảng; Lingva/ML Kit giữ
     * đường lẻ vì không có API batch).
     *
     * Kết quả AI được GHI NGƯỢC vào bộ nhớ dịch — các worker lẻ chạy sau đó
     * phục vụ NGAY từ bộ nhớ, không gọi lại AI. Lỗi ở nguồn nào cũng được
     * nuốt mềm: trả về phần làm được, không bao giờ ném exception (chuỗi còn
     * lại sẽ được pipeline lẻ xử lý như cũ).
     */
    suspend fun translateBatch(texts: List<String>, batchSize: Int = 20): Map<String, String> {
        val distinct = texts.filter { it.isNotBlank() }.distinct()
        if (distinct.isEmpty()) return emptyMap()
        val result = LinkedHashMap<String, String>()

        // 1. Bộ nhớ exact — tra bảng thuần, gần như tức thời
        var pending = ArrayList<String>()
        for (text in distinct) {
            val exact = runCatching {
                memory?.lookup(sourceTag, targetTag, text)
            }.getOrNull()
            if (!exact.isNullOrBlank() && exact != "null") {
                result[text] = exact
                TranslateStats.hit(TAG_MEMORY)
            } else {
                pending.add(text)
            }
        }

        // 2. Khớp mờ — chuỗi gần giống các bản đã chấm (không AI).
        // Lưu ý: bắt local val để dùng được trong lambda runCatching (property
        // nullable của class không được smart-cast bên trong lambda).
        val mem = memory
        if (pending.isNotEmpty() && mem != null) {
            val stillPending = ArrayList<String>()
            for (text in pending) {
                val fuzzy = runCatching {
                    mem.lookupFuzzy(sourceTag, targetTag, text)
                }.getOrNull()
                if (!fuzzy.isNullOrBlank() && fuzzy != "null") {
                    result[text] = fuzzy
                    TranslateStats.hit(TAG_FUZZY)
                } else {
                    stillPending.add(text)
                }
            }
            pending = stillPending
        }

        // 3. AI batch — mảng JSON vào -> mảng JSON ra, ghi ngược bộ nhớ
        if (pending.isNotEmpty()) {
            val ai = providers.firstOrNull {
                it.first == TAG_AI && it.second is OpenAiCompatibleProvider
            }?.second as? OpenAiCompatibleProvider
            if (ai != null) {
                val answers = runCatching {
                    ai.translateBatch(pending, batchSize)
                }.getOrNull()
                if (answers != null && answers.size == pending.size) {
                    for ((i, text) in pending.withIndex()) {
                        val t = answers[i]
                        if (!t.isNullOrBlank() && t != "null") {
                            result[text] = t
                            TranslateStats.hit(TAG_AI)
                            memory?.remember(sourceTag, targetTag, text, t)
                        }
                    }
                }
            }
        }
        return result
    }

    override fun close() {
        for ((_, provider) in providers) runCatching { provider.close() }
    }

    companion object {
        const val TAG_MEMORY = "memory"
        // v2.4.0 — so khớp mờ: nguồn riêng để thống kê không lẫn exact hit
        const val TAG_FUZZY = "memory-fuzzy"
        const val TAG_MLKIT = "mlkit"
        // v3.0.0 — AI trên thiết bị Google AI Edge (Gemma 3, nguyên trong máy)
        const val TAG_ONDEVICE_AI = "on-device-ai"
        // v2.4.0 — nguồn online học từ playtranslate:
        // lingva = Google Translate proxy miễn phí (không key);
        // ai     = endpoint OpenAI-compatible người dùng cấu hình
        const val TAG_LINGVA = "lingva"
        const val TAG_AI = "ai"

        /**
         * Tạo chuỗi chuẩn dùng cho pipeline APK: bộ nhớ dịch -> so khớp mờ
         * -> AI ML Kit. [zh] = true thì cặp nguồn là "zh" (đường dịch Trung riêng).
         */
        fun standard(
            memory: TranslationMemory,
            source: String,
            target: String,
            mlKit: MlKitTranslator
        ): ProviderChain = ProviderChain(
            sourceTag = source,
            targetTag = target,
            providers = listOf(
                TAG_MEMORY to MemoryBackedTranslator(memory, source, target),
                TAG_FUZZY to FuzzyMemoryTranslator(memory, source, target),
                TAG_MLKIT to mlKit
            ),
            memory = memory
        )

        /**
         * v2.4.0 — CHUỖI ĐẦY ĐỦ THEO CÀI ĐẶT NGƯỜI DÙNG (học từ
         * playtranslate): bộ nhớ -> khớp mờ -> ML Kit -> AI TRÊN THIẾT BẠI
         * (v3.0.0, nếu đã tải mô hình + bật) -> Lingva (nếu bật online) -> AI
         * OpenAI-compatible (nếu đã cấu hình).
         *
         * Nguồn bổ sung CHỈ xuất hiện khi người dùng bật/cấu hình — không cấu
         * hình gì thì chuỗi y hệt [standard] (offline-first, nguyên tắc
         * "không bao giờ chặn" giữ nguyên). Các nhà cung cấp online được tạo
         * RIÊNG cho từng chuỗi (suy giam độc lập) nhưng DÙNG CHUNG [client]
         * OkHttpClient — connection pool chia sẻ giữa các worker, tiết kiệm
         * socket và latency. AI trên thiết bị DÙNG CHUNG ENGINE qua
         * [OnDeviceAiEnginePool] — nạp mô hình MỘT lần cho cả lượt dịch
         * (~600 MB RAM cho Gemma 3 1B) bất kể bao nhiêu worker.
         */
        fun standardOnline(
            memory: TranslationMemory,
            source: String,
            target: String,
            mlKit: TextTranslator,
            settings: OnlineSettings,
            client: OkHttpClient,
            onDeviceEngineFactory: ((String) -> LlmEngine)? = null
        ): ProviderChain {
            val providers = ArrayList<Pair<String, TextTranslator>>(6)
            providers.add(TAG_MEMORY to MemoryBackedTranslator(memory, source, target))
            providers.add(TAG_FUZZY to FuzzyMemoryTranslator(memory, source, target))
            providers.add(TAG_MLKIT to mlKit)
            if (settings.onDeviceAiConfigured && onDeviceEngineFactory != null) {
                providers.add(
                    TAG_ONDEVICE_AI to OnDeviceAiProvider(
                        settings.onDeviceModelPath, source, target, onDeviceEngineFactory
                    )
                )
            }
            if (settings.onlineEnabled) {
                providers.add(
                    TAG_LINGVA to LingvaProvider(settings.lingvaHost, source, target, client)
                )
            }
            if (settings.aiConfigured) {
                providers.add(
                    TAG_AI to OpenAiCompatibleProvider(
                        settings.aiEndpoint, settings.aiApiKey, settings.aiModel,
                        source, target, client
                    )
                )
            }
            return ProviderChain(
                sourceTag = source,
                targetTag = target,
                providers = providers,
                memory = memory
            )
        }
    }
}
