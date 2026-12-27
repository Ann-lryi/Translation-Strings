package com.zai.apktranslator

import com.zai.apktranslator.core.ResKind
import com.zai.apktranslator.core.TranslatableUnit
import com.zai.apktranslator.qa.FormatSafety
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * v2.3.0 — Kiểm chứng an toàn định dạng (tính năng 4): placeholder/thẻ hỏng
 * phải bị bắt, độ dài bất thường chỉ cảnh báo, bản dịch rỗng là lỗi.
 */
class FormatSafetyTest {

    private fun unitOf(body: String, formatted: Boolean? = null): TranslatableUnit =
        TranslatableUnit(
            "apk://demo/values/strings.xml", ResKind.STRING, "demo_key", "",
            0, body.length, body, true, formatted
        )

    private fun check(original: String, translation: String, formatted: Boolean? = null) =
        FormatSafety.checkUnit(original, translation, "en", "vi", formatted)

    @Test
    fun `bản dịch rỗng là lỗi EMPTY`() {
        val issues = check("Hello world", "   ")
        assertTrue(issues.any { it.code == "EMPTY" && it.error })
    }

    @Test
    fun `placeholder bị mất là lỗi kỹ thuật`() {
        // Bản gốc có 1 placeholder %1$s — bản dịch phải giữ đủ
        val issues = check("Delete %1\$s files?", "Xóa tệp?", formatted = true)
        assertTrue(issues.any { it.error && it.code.contains("PLACEHOLDER") })
    }

    @Test
    fun `placeholder giữ đủ thì sạch`() {
        val issues = check("Delete %1\$s files?", "Xóa %1\$s tệp?", formatted = true)
        assertTrue(issues.none { it.error })
    }

    @Test
    fun `bản dịch dài hơn hẳn bản gốc bị cảnh báo độ dài`() {
        val issues = check("Settings screen", "Màn hình cài đặt tổng quan của toàn bộ ứng dụng này với nhiều tùy chọn khác nhau")
        assertTrue(issues.any { it.code == "LENGTH_BLOWUP" && !it.error })
    }

    @Test
    fun `bản dịch ngắn hơn hẳn bản gốc (chuỗi dài) bị cảnh báo`() {
        val longOriginal = "Please make sure that you have read and understood all of the terms and conditions before you continue using this application in any way whatsoever"
        val issues = check(longOriginal, "Đồng ý")
        assertTrue(issues.any { it.code == "LENGTH_SHRINK" && !it.error })
    }

    @Test
    fun `chuỗi ngắn bình thường không bị báo nhầm độ dài`() {
        val issues = check("Settings", "Cài đặt")
        assertTrue(issues.none { it.code == "LENGTH_BLOWUP" || it.code == "LENGTH_SHRINK" })
    }

    @Test
    fun `audit tổng hợp đúng số liệu và bỏ qua chuỗi chưa dịch`() {
        val u1 = unitOf("Hello world")           // đã dịch chuẩn -> sạch
        val u2 = unitOf("Delete %1\$s?", formatted = true) // placeholder hỏng -> lỗi
        val u3 = unitOf("Cancel")                // chưa dịch (lookup trả null) -> bỏ qua
        val u4 = unitOf("OK")                    // giữ nguyên (bản dịch == gốc) -> bỏ qua

        val audit = FormatSafety.audit(
            listOf(u1, u2, u3, u4),
            lookup = { key ->
                when (key) {
                    u1.checkpointKey -> "Xin chào thế giới"
                    u2.checkpointKey -> "Xóa?"           // mất placeholder
                    u3.checkpointKey -> null             // chưa dịch
                    u4.checkpointKey -> "OK"             // giữ nguyên
                    else -> null
                }
            },
            "en", "vi"
        )
        assertEquals(2, audit.totalChecked)
        assertEquals(1, audit.flaggedCount)
        assertEquals(1, audit.errorCount)
        assertEquals(0, audit.warnCount)
        assertTrue(audit.summaryLine().contains("2 chuỗi đã soát"))
    }
}
