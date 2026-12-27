package com.zai.apktranslator.apk

import com.zai.apktranslator.store.TranslationMemory
import com.zai.apktranslator.store.CheckpointStore

/**
 * v2.3.0 — PHIÊN DỊCH ĐANG MỞ (cầu nối ApkModeActivity <-> ReviewActivity).
 *
 * Màn hình xem trước/chỉnh sửa cần truy cập đúng checkpoint + kế hoạch quét
 * + bộ nhớ dịch của lượt dịch đang chạy. Truyền qua Intent là không đủ lớn,
 * nên dùng 1 singleton "phiên": ApkModeActivity đặt giá trị sau khi quét và
 * XÓA trong onDestroy; ReviewActivity đọc lúc mở.
 *
 * Chỉ có MỘT lượt dịch tại một thời điểm (một Activity), nên singleton là
 * an toàn. Tất cả tham chiếu đều nullable — ReviewActivity phải tự xử lý
 * trường hợp phiên đã bị xóa (người dùng quay lại màn hình chính).
 */
object ReviewSession {
    var checkpoint: CheckpointStore? = null
    var plan: ApkScanPlan? = null
    var memory: TranslationMemory? = null

    /** Cặp ngôn ngữ của lượt dịch (để ghi bộ nhớ dịch đúng khóa). */
    var effectiveSource: String = "en"
    var targetLang: String = "vi"

    /** Kết quả soát an toàn định dạng gần nhất (để hiển thị trong báo cáo). */
    @Volatile var lastAuditSummary: String = ""

    fun clear() {
        checkpoint = null
        plan = null
        memory = null
        lastAuditSummary = ""
    }
}
