package com.zai.apktranslator.translate

import com.zai.apktranslator.store.TranslationMemory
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
 * v2.3.0 — CHUỖI NHÀ CUNG CẤP DỊCH (tính năng 9 — kiến trúc fallback).
 *
 * Thử lần lượt từng nhà cung cấp theo THỨ TỰ khai báo; nhà cung cấp đầu tiên
 * trả kết quả hợp lệ thắng. Chuỗi chuẩn hiện tại:
 *
 *   [memory]  Bộ nhớ dịch (Room DB) — trả NGAY bản dịch chuẩn đã ghi từ các
 *             lượt trước, đảm bảo nhất quán giữa các phiên bản APK;
 *   [mlkit]   AI on-device ML Kit — bên trong đã có lưới an toàn từ điển
 *             offline 1303 mục (ZhDictionary) cho chuỗi Han khi dịch về Việt.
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

    override fun close() {
        for ((_, provider) in providers) runCatching { provider.close() }
    }

    companion object {
        const val TAG_MEMORY = "memory"
        const val TAG_MLKIT = "mlkit"
        // v2.4.0 — nguồn online học từ playtranslate:
        // lingva = Google Translate proxy miễn phí (không key);
        // ai     = endpoint OpenAI-compatible người dùng cấu hình
        const val TAG_LINGVA = "lingva"
        const val TAG_AI = "ai"

        /**
         * Tạo chuỗi chuẩn dùng cho pipeline APK: bộ nhớ dịch -> AI ML Kit.
         * [zh] = true thì cặp nguồn là "zh" (đường dịch Trung riêng).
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
                TAG_MLKIT to mlKit
            ),
            memory = memory
        )
    }
}
