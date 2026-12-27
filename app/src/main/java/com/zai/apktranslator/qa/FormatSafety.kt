package com.zai.apktranslator.qa

import com.zai.apktranslator.core.TranslatableUnit
import com.zai.apktranslator.qa.QaChecks
import com.zai.apktranslator.qa.Severity

/**
 * v2.3.0 — AN TOÀN ĐỊNH DẠNG (tính năng 4).
 *
 * Khẩu hiệu: "không bao giờ giao bản dịch hỏng cho aapt".
 * Kiểm tra MỖI bản dịch (kể cả bản dịch người dùng sửa tay ở màn hình xem
 * trước) trên 3 lớp:
 *   1. Bất biến kỹ thuật — công QA v1.8.0 (QaChecks): placeholder %1$s/%s
 *      còn đủ đúng thứ tự, thẻ <b>/<i> cân bằng, entity &amp; hợp lệ, URL/
 *      email/xliff giữ nguyên, không còn nguyên tiếng nguồn (UNTRANSLATED)…
 *   2. Độ dài hợp lý — bản dịch DÀI hơn hẳn bản gốc (ratio > 3) thường là
 *      máy dịch nhồi chữ; NGẮN hơn hẳn (ratio < 0.35 với chuỗi dài) thường
 *      là bị cắt cụt. Chỉ WARN — người dùng xem và quyết, không chặn build.
 *   3. Bản dịch rỗng — ERROR (không được ghi chuỗi rỗng vào APK).
 *
 * Thiết kế tách Context: [audit] nhận HÀM tra cứu (checkpoint.get) thay vì
 * đối tượng CheckpointStore nên chạy được trên JVM cho unit test.
 */
object FormatSafety {

    /** Một vấn đề phát hiện được: [code] để tra cứu, [error] = chặn build. */
    data class Issue(val code: String, val message: String, val error: Boolean)

    /** Kết quả soát toàn APK trước khi đóng gói. */
    class AuditResult(
        val records: List<Pair<TranslatableUnit, List<Issue>>>,
        val totalChecked: Int
    ) {
        val errorCount: Int get() = records.sumOf { r -> r.second.count { it.error } }
        val warnCount: Int get() = records.sumOf { r -> r.second.count { !it.error } }
        val flaggedCount: Int get() = records.size

        /** Tóm tắt 1 dòng cho hộp thoại/log. */
        fun summaryLine(): String =
            "$totalChecked chuỗi đã soát — $flaggedCount cần lưu ý ($errorCount lỗi, $warnCount cảnh báo)"
    }

    // Ngưỡng độ dài — chọn thận trọng để hạn chế báo nhầm
    private const val LEN_MIN_ORIGINAL = 12
    private const val LEN_BLOWUP_RATIO = 3.0
    private const val LEN_SHRINK_RATIO = 0.35
    private const val LEN_SHRINK_MIN_ORIGINAL = 20

    /**
     * Soát MỘT cặp (bản gốc -> bản dịch). [formatted] = chuỗi định dạng
     * (có placeholder). Trả về danh sách vấn đề; rỗng = sạch.
     */
    fun checkUnit(
        original: String,
        translation: String,
        sourceLang: String,
        targetLang: String,
        formatted: Boolean?
    ): List<Issue> {
        val issues = ArrayList<Issue>()

        // 3. Rỗng tuyệt đối — không bao giờ được ghi
        if (translation.isBlank()) {
            issues.add(Issue("EMPTY", "Bản dịch rỗng — sẽ giữ nguyên bản gốc", error = true))
            return issues
        }

        // 1. Bất biến kỹ thuật (dùng lại công QA của engine — cùng chuẩn)
        val qaIssues = QaChecks.check(original, translation, sourceLang, formatted, plainMode = true, targetLang)
        for (i in qaIssues) {
            issues.add(
                Issue(
                    i.code,
                    (if (i.severity == Severity.ERROR) "Lỗi: " else "Cảnh báo: ") + i.message,
                    error = i.severity == Severity.ERROR
                )
            )
        }

        // 2. Độ dài hợp lý (chỉ WARN)
        val oLen = original.length
        val tLen = translation.length
        if (oLen >= LEN_MIN_ORIGINAL && tLen > oLen * LEN_BLOWUP_RATIO) {
            issues.add(
                Issue(
                    "LENGTH_BLOWUP",
                    "Bản dịch dài hơn hẳn bản gốc ($tLen so với $oLen ký tự) — nên soát lại",
                    error = false
                )
            )
        }
        if (oLen >= LEN_SHRINK_MIN_ORIGINAL && tLen < oLen * LEN_SHRINK_RATIO) {
            issues.add(
                Issue(
                    "LENGTH_SHRINK",
                    "Bản dịch ngắn hơn hẳn bản gốc ($tLen so với $oLen ký tự) — có thể bị cắt cụt",
                    error = false
                )
            )
        }
        return issues
    }

    /**
     * Soát TOÀN BỘ bản dịch chuẩn bị ghi vào APK (chạy trước khi đóng gói).
     * [lookup] = checkpoint.get — chuỗi chưa dịch (giữ nguyên) bị bỏ qua.
     */
    fun audit(
        units: List<TranslatableUnit>,
        lookup: (String) -> String?,
        sourceLang: String,
        targetLang: String
    ): AuditResult {
        val records = ArrayList<Pair<TranslatableUnit, List<Issue>>>()
        var checked = 0
        for (u in units) {
            if (!u.translatable) continue
            val v = lookup(u.checkpointKey) ?: continue
            if (v == u.originalBody) continue
            checked++
            val issues = checkUnit(u.originalBody, v, sourceLang, targetLang, u.formatted)
            if (issues.isNotEmpty()) records.add(u to issues)
        }
        return AuditResult(records, checked)
    }
}
