package com.zai.apktranslator

import com.zai.apktranslator.qa.QaChecks
import com.zai.apktranslator.qa.Severity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** 6 test cho cac nhom kiem tra bat bien cua cong QA. */
class QaChecksTest {

    private fun codes(source: String, target: String, lang: String = "en", formatted: Boolean? = null) =
        QaChecks.check(source, target, lang, formatted).map { it.code }

    // 1. Placeholder dich khac nguon -> ERROR
    @Test
    fun placeholder_mismatch_is_error() {
        val c = codes("%s xin chao", "%d xin chao")
        assertTrue("PLACEHOLDER_MISMATCH" in c)
        assertTrue(QaChecks.hasErrors(QaChecks.check("%s xin chao", "%d xin chao")))
    }

    // 2. Chuoi dinh dang co '%' don le -> ERROR
    @Test
    fun lone_percent_in_format_is_error() {
        val c = codes("100%% chắc chắn %s", "100% chắc chắn %s")
        assertTrue("LONE_PERCENT_IN_FORMAT" in c)
    }

    // 3. Chuoi thuong bi nhan doi '%' -> ERROR (se hien %% tren man hinh)
    @Test
    fun percent_doubled_in_plain_string_is_error() {
        val c = codes("50% off today", "giảm 50%% hôm nay")
        assertTrue("PERCENT_DOUBLED" in c)
    }

    // 4. The HTML bi thay doi -> ERROR
    @Test
    fun tag_mismatch_is_error() {
        val c = codes("<b>Xin chào</b>", "<i>Xin chào</i>")
        assertTrue("TAG_MISMATCH" in c)
    }

    // 5. Con chu nguon (Han) trong ban dich -> chi WARN, khong chan
    @Test
    fun residual_source_script_is_warn_only() {
        val issues = QaChecks.check("你好世界 hi", "你好 thế giới hi", "zh")
        assertTrue(issues.none { it.severity == Severity.ERROR })
        assertTrue("RESIDUAL_SOURCE_SCRIPT" in issues.map { it.code })
    }

    // 6. URL/email/@ref phai nguyen ven
    @Test
    fun url_mismatch_is_error() {
        val c = codes("Xem https://a.com/b", "Xem https://b.com/a")
        assertTrue("URL_MISMATCH" in c)
        val c2 = codes("Email support@example.com nhé", "Email tro giup@example.com nhé")
        assertTrue("EMAIL_MISMATCH" in c2)
    }

    // Kem: ban dich sach khong co ERROR nao
    @Test
    fun clean_translation_has_no_errors() {
        val issues = QaChecks.check(
            "Page %1\$d of %2\$d — see <b>settings</b>",
            "Trang %1\$d trên %2\$d — xem <b>cài đặt</b>"
        )
        assertEquals(emptyList<String>(), issues.filter { it.severity == Severity.ERROR }.map { it.code })
    }
}
