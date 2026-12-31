package com.zai.apktranslator.store

import com.zai.apktranslator.core.FuzzyMatch
import java.security.MessageDigest

/**
 * v2.6.0 — một dòng bộ nhớ dịch (bản gốc + bản dịch) cho xuất/nhập TMX/CSV.
 */
data class MemoryEntry(val original: String, val translation: String)

/**
 * Kho lưu trữ trừu tượng cho bộ nhớ dịch — tách khỏi Room để unit test JVM
 * chạy được mà không cần thiết bị (giống cách TextTranslator tách khỏi ML Kit).
 */
interface MemoryStore {
    fun get(key: String): String?
    fun put(key: String, value: String)
    fun size(): Int
    fun clear()

    /**
     * v2.4.0 — ghi kèm VĂN BẢN GỐC (nền cho so khớp mờ). Mặc định bỏ qua:
     * các kho cũ chỉ lưu (key -> value) vẫn hoạt động đúng.
     */
    fun putWithOriginal(key: String, value: String, original: String) {
        put(key, value)
    }

    /**
     * v2.4.0 — ứng viên so khớp mờ cho MỘT cặp ngôn ngữ: danh sách
     * (key, original) của các bản dịch đã có bản gốc. Mặc định rỗng.
     */
    fun candidates(sourceLang: String, targetLang: String, limit: Int): List<Pair<String, String>> =
        emptyList()

    /**
     * v2.6.0 — TOÀN BỘ bản dịch của MỘT cặp ngôn ngữ (nền cho xuất TMX/CSV).
     * Mặc định rỗng: kho cũ không duyệt được toàn bộ vẫn hoạt động đúng,
     * chỉ là tính năng xuất không có dữ liệu.
     */
    fun entries(sourceLang: String, targetLang: String): List<MemoryEntry> = emptyList()
}

/** Kho bộ nhớ tạm trong RAM — dùng cho test và làm phương án dự phòng an toàn. */
class VolatileMemoryStore : MemoryStore {
    private val map = HashMap<String, String>()

    // v2.4.0: bản gốc theo khóa — phục vụ so khớp mờ (test JVM)
    private val originals = HashMap<String, String>()

    override fun get(key: String): String? = map[key]
    override fun put(key: String, value: String) { map[key] = value }

    override fun putWithOriginal(key: String, value: String, original: String) {
        map[key] = value
        originals[key] = original
    }

    override fun candidates(sourceLang: String, targetLang: String, limit: Int): List<Pair<String, String>> {
        val prefix = "tm|$sourceLang>$targetLang|"
        return originals.entries.asSequence()
            .filter { it.key.startsWith(prefix) && it.value.isNotBlank() }
            .take(limit)
            .map { it.key to it.value }
            .toList()
    }

    override fun entries(sourceLang: String, targetLang: String): List<MemoryEntry> {
        val prefix = "tm|$sourceLang>$targetLang|"
        return originals.entries.asSequence()
            .filter { it.key.startsWith(prefix) && it.value.isNotBlank() }
            .map { MemoryEntry(it.value, map[it.key] ?: "") }
            .toList()
    }

    override fun size(): Int = map.size
    override fun clear() {
        map.clear()
        originals.clear()
    }
}

/**
 * v2.3.0 — BỘ NHỚ DỊCH (Translation Memory — tính năng 2 + 10).
 *
 * Bản dịch của một chuỗi được lưu theo khóa = hash(SHA-256) của VĂN BẢN GỐC
 * + CẶP NGÔN NGỮ (nguồn>đích). Nhờ vậy khi người dùng dịch một APK khác (hoặc
 * phiên bản mới hơn của cùng APK) mà chứa chuỗi giống hệt, app trả kết quả
 * NGAY LẬP TỰC với chất lượng/đoạn văn GIỐNG NHAU như lần trước — không cần
 * gọi lại AI, không tốn thời gian, đảm bảo tính NHẤT QUÁT giữa các phiên bản.
 *
 * v2.4.0 — SO KHỚP MỜ ([lookupFuzzy]): chuỗi chỉ KHÁC CHÚT ÍT giữa các phiên
 * bản APK ("Settings" vs "Settings!", "Save changes" vs "Save change") được
 * phục vụ bằng bản dịch đã chấm của chuỗi gần giống nhất — Jaro-Winkler +
 * Levenshtein chuẩn hoá, ngưỡng 0.92, bắt buộc cùng hồ sơ placeholder/thẻ XML.
 *
 * Lưu ý thiết kế:
 *  - Khóa KHÔNG phụ thuộc file/tài nguyên — chỉ phụ thuộc nội dung + cặp
 *    ngôn ngữ, nên tái sử dụng xuyên app và xuyên phiên bản.
 *  - Bản dịch do người dùng sửa tay (màn hình xem trước) cũng được ghi vào
 *    đây — các lần dịch sau tự áp dụng bản sửa đó cho chuỗi giống hệt.
 *  - "null" / chuỗi rỗng không bao giờ được ghi (giữ quy ước của
 *    CheckpointStore: không lưu kết quả rác).
 */
class TranslationMemory(private val store: MemoryStore) {

    /** Khóa lưu: "tm|<nguon>><dich>|<sha256(để tránh ký tự đặc biệt)>". */
    fun translationKey(sourceLang: String, targetLang: String, text: String): String =
        "tm|$sourceLang>$targetLang|" + sha256Hex(text)

    /** Tra bản dịch đã lưu cho đúng cặp ngôn ngữ; null = chưa có (dịch mới). */
    fun lookup(sourceLang: String, targetLang: String, text: String): String? {
        if (text.isBlank()) return null
        return store.get(translationKey(sourceLang, targetLang, text))
    }

    /** Ghi bản dịch mới vào bộ nhớ (bản dịch hợp lệ mới ghi). */
    fun remember(sourceLang: String, targetLang: String, text: String, translation: String) {
        if (text.isBlank() || translation.isBlank() || translation == "null") return
        // v2.4.0: ghi kèm văn bản gốc để các lượt sau so khớp mờ được
        store.putWithOriginal(translationKey(sourceLang, targetLang, text), translation, text)
    }

    /** Ứng viên so khớp mờ: (key, original) cho một cặp ngôn ngữ. */
    fun candidates(sourceLang: String, targetLang: String, limit: Int): List<Pair<String, String>> =
        store.candidates(sourceLang, targetLang, limit)

    /**
     * v2.6.0 — TOÀN BỘ bản dịch của một cặp ngôn ngữ (nền cho xuất TMX/CSV
     * ra file hoặc hiển thị quản lý). Thứ tự ổn định theo kho thực tế.
     */
    fun entries(sourceLang: String, targetLang: String): List<MemoryEntry> =
        store.entries(sourceLang, targetLang)

    /**
     * v2.4.0 — TRA MỜ: exact thắng trước; không có thì quét ứng viên cùng cặp
     * ngôn ngữ, lấy bản gốc GIỐNG NHẤT thỏa [threshold]. Bộ lọc an toàn:
     *  - chiều dài chuỗi >= [FuzzyMatch.MIN_FUZZY_LENGTH];
     *  - cùng ký tự đầu (không phân biệt hoa/thường);
     *  - độ dài lệch nhau < 25%;
     *  - hồ sơ placeholder (%s, %d, %1$s…) và thẻ XML GIỐNG HỆT.
     * Kết quả KHÔNG tự ghi đè — nguồn gọi (ProviderChain) quyết định ghi ngược.
     */
    fun lookupFuzzy(
        sourceLang: String,
        targetLang: String,
        text: String,
        threshold: Double = FuzzyMatch.DEFAULT_THRESHOLD
    ): String? {
        if (text.isBlank()) return null
        // Exact luôn thắng — tra mờ chỉ chạy khi exact miss
        lookup(sourceLang, targetLang, text)?.let { return it }
        val normalized = text.trim()
        if (normalized.length < FuzzyMatch.MIN_FUZZY_LENGTH) return null
        val first = normalized[0].lowercaseChar()
        val len = normalized.length
        var bestKey: String? = null
        var bestScore = 0.0
        for ((key, original) in store.candidates(sourceLang, targetLang, FUZZY_CANDIDATE_LIMIT)) {
            if (original.isBlank()) continue
            if (original[0].lowercaseChar() != first) continue
            val ratio = minOf(original.length, len).toDouble() / maxOf(original.length, len)
            if (ratio < 0.75) continue
            if (!FuzzyMatch.formatCompatible(normalized, original)) continue
            val score = FuzzyMatch.similarity(normalized, original)
            if (score >= threshold && score > bestScore) {
                bestKey = key
                bestScore = score
            }
        }
        return bestKey?.let { store.get(it) }
    }

    fun size(): Int = store.size()
    fun clear() = store.clear()

    companion object {
        /** Giới hạn ứng viên quét mờ mỗi tra cứu (mỗi lượt có hàng nghìn chuỗi). */
        const val FUZZY_CANDIDATE_LIMIT = 2000

        /**
         * SHA-256 hex viết thường (chuẩn JVM) — ổn định giữa các phiên bản
         * JVM và không chứa ký tự đặc biệt nên an toàn làm khóa.
         */
        fun sha256Hex(text: String): String {
            val md = MessageDigest.getInstance("SHA-256")
            val digest = md.digest(text.toByteArray(Charsets.UTF_8))
            val sb = StringBuilder(digest.size * 2)
            for (b in digest) {
                val v = b.toInt() and 0xFF
                sb.append("0123456789abcdef"[v ushr 4])
                sb.append("0123456789abcdef"[v and 0x0F])
            }
            return sb.toString()
        }

        /**
         * Mở bộ nhớ dịch backed bởi Room DB (tính năng 10). Nếu DB lỗi (hiếm:
         * ổ đĩa hỏng, DB hỏng cấu trúc) thì DỰ PHÒNG về kho RAM — pipeline
         * không bao giờ chết vì bộ nhớ dịch (nguyên tắc an toàn của app).
         */
        fun open(context: android.content.Context): TranslationMemory {
            return try {
                TranslationMemory(RoomTranslationMemoryStore(TranslationDb.get(context).dao()))
            } catch (_: Exception) {
                TranslationMemory(VolatileMemoryStore())
            }
        }
    }
}
