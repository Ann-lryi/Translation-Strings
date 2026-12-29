package com.zai.apktranslator.core

/**
 * v2.4.0 — SO KHỚP MỜ (Fuzzy Matching) cho bộ nhớ dịch.
 *
 * Thuật toán chuẩn ngành (giống cách các công cụ TM chuyên nghiệp như
 * OmegaT/memoQ chấm điểm "match"):
 *  - [jaroWinkler]: Jaro-Winkler — thưởng cho phần đầu chuỗi giống nhau
 *    (phù hợp văn bản UI: cùng tiền tố "Settings…", "Save…").
 *  - [normalizedLevenshtein]: Levenshtein chuẩn hoá theo độ dài — bắt được
 *    khác biệt rải rác cuối câu mà Jaro bỏ sót.
 *  - [similarity] = max của hai độ đo — ngưỡng mặc định 0.92 (chỉ chấp nhận
 *    chuỗi GẦN GIỐNG HỆT, không mạo hiểm chất lượng bản dịch).
 *
 * An toàn cho chuỗi tài nguyên Android: trước khi chấm điểm, so khớp PHÂN
 * TÍCH PLACEHOLDER (%s, %d, %1$s…) và THẺ XML (<b>, <xliff:g>…) — hai chuỗi
 * có cấu trúc định dạng khác nhau thì tuyệt đối không khớp mờ (tránh hỏng
 * định dạng ở runtime).
 */
object FuzzyMatch {

    /** Ngưỡng khớp mờ mặc định — chặt để không bao giờ phục vụ bản dịch sai ngữ cảnh. */
    const val DEFAULT_THRESHOLD = 0.92

    /** Chuỗi quá ngắn không đủ tín hiệu để khớp mờ ("OK" vs "OK?" — nguy hiểm). */
    const val MIN_FUZZY_LENGTH = 4

    private const val PREFIX_SCALE = 0.1
    private const val MAX_PREFIX_BONUS = 4

    private val PLACEHOLDER_REGEX = Regex("%(\\d+\\$)?[sdfSDF]")
    private val TAG_REGEX = Regex("</?[a-zA-Z][^>]*>")

    /** Điểm Jaro giữa hai chuỗi (0.0 → 1.0). */
    fun jaro(a: String, b: String): Double {
        if (a == b) return 1.0
        if (a.isEmpty() || b.isEmpty()) return 0.0
        val window = maxOf(a.length, b.length) / 2 - 1
        val w = if (window < 0) 0 else window
        val aMatched = BooleanArray(a.length)
        val bMatched = BooleanArray(b.length)
        var matches = 0
        for (i in a.indices) {
            val start = maxOf(0, i - w)
            val end = minOf(b.length - 1, i + w)
            for (j in start..end) {
                if (!bMatched[j] && a[i] == b[j]) {
                    aMatched[i] = true
                    bMatched[j] = true
                    matches++
                    break
                }
            }
        }
        if (matches == 0) return 0.0
        var transpositions = 0
        var k = 0
        for (i in a.indices) {
            if (!aMatched[i]) continue
            while (!bMatched[k]) k++
            if (a[i] != b[k]) transpositions++
            k++
        }
        val m = matches.toDouble()
        return (m / a.length + m / b.length + (m - transpositions / 2.0) / m) / 3.0
    }

    /** Jaro-Winkler: Jaro + thưởng tiền tố chung (tối đa 4 ký tự). */
    fun jaroWinkler(a: String, b: String): Double {
        val j = jaro(a, b)
        if (j == 0.0) return 0.0
        var prefix = 0
        val limit = minOf(MAX_PREFIX_BONUS, a.length, b.length)
        while (prefix < limit && a[prefix] == b[prefix]) prefix++
        return j + PREFIX_SCALE * prefix * (1.0 - j)
    }

    /** Khoảng cách Levenshtein (số phép sửa tối thiểu). */
    fun levenshtein(a: String, b: String): Int {
        if (a == b) return 0
        if (a.isEmpty()) return b.length
        if (b.isEmpty()) return a.length
        var prev = IntArray(b.length + 1) { it }
        val cur = IntArray(b.length + 1)
        for (i in 1..a.length) {
            cur[0] = i
            for (j in 1..b.length) {
                val cost = if (a[i - 1] == b[j - 1]) 0 else 1
                cur[j] = minOf(prev[j] + 1, cur[j - 1] + 1, prev[j - 1] + cost)
            }
            System.arraycopy(cur, 0, prev, 0, cur.size)
        }
        return prev[b.length]
    }

    /** Levenshtein chuẩn hoá theo độ dài (1.0 = giống hệt, 0.0 = khác hoàn toàn). */
    fun normalizedLevenshtein(a: String, b: String): Double {
        val maxLen = maxOf(a.length, b.length)
        if (maxLen == 0) return 1.0
        return 1.0 - levenshtein(a, b).toDouble() / maxLen
    }

    /** Điểm tương đồng tổng hợp = max(Jaro-Winkler, Levenshtein chuẩn hoá). */
    fun similarity(a: String, b: String): Double =
        maxOf(jaroWinkler(a, b), normalizedLevenshtein(a, b))

    /** Hồ sơ placeholder: ["%1$s", "%d", ...] — giữ cả thứ tự xuất hiện. */
    fun placeholderProfile(text: String): List<String> =
        PLACEHOLDER_REGEX.findAll(text).map { it.value }.toList()

    /** Hồ sơ thẻ XML: ["<b>", "</b>", "<xliff:g ...>", ...] theo thứ tự. */
    fun tagProfile(text: String): List<String> =
        TAG_REGEX.findAll(text).map { it.value }.toList()

    /**
     * Hai chuỗi chỉ được coi là "gần giống" khi hồ sơ định dạng GIỐNG HỆT
     * (placeholder + thẻ) — phòng hỏng định dạng runtime do khớp mờ.
     */
    fun formatCompatible(a: String, b: String): Boolean =
        placeholderProfile(a) == placeholderProfile(b) && tagProfile(a) == tagProfile(b)
}
