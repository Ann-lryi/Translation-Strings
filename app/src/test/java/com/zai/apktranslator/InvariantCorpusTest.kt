package com.zai.apktranslator

import com.zai.apktranslator.qa.QaChecks
import com.zai.apktranslator.translate.MaskPolicy
import com.zai.apktranslator.translate.MaskStyle
import com.zai.apktranslator.translate.TextTranslator
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Kho mau 29 chuỗi bao gom cac dang kho nhat (CJK, placeholder, the,
 * CDATA, email, nhay, %, da dong...) chay qua engine o 3 che do:
 * cat doan / mat na / mat na bi bo dich pha (roi du phong). Voi MOI ket qua
 * xuat duoc, cong QA khong duoc phep co bat ky ERROR nao.
 */
class InvariantCorpusTest {

    private class Entry(val body: String, val lang: String, val formatted: Boolean? = null)

    private val corpus = listOf(
        Entry("CANCEL", "en"),
        Entry("VIP", "en"),
        Entry("设置", "zh"),
        Entry("已选择%d项", "zh"),
        Entry("您已成功选择了这些内容%d这个项目文件夹", "zh"),
        Entry("%s sent %d photos", "en"),
        Entry("Page %d of %d", "en"),
        Entry("%1\$s invited %2\$s to %3\$s", "en"),
        Entry("Tap <b>Settings</b> to continue", "en"),
        Entry("50% off today", "en"),
        Entry("Save 50%% now", "en"),
        Entry("<![CDATA[<b>Bold</b> text]]>", "en"),
        Entry("Email us at support@example.com", "en"),
        Entry("\"Hello \"", "en"),
        Entry("Não há ações disponíveis", "pt"),
        Entry("Don't forget", "en"),
        Entry("Line\\nbreak %s", "en"),
        Entry("Wi-Fi settings are ready %s", "en"),
        Entry("共%1\$s条评论，%2\$d张图片", "zh"),
        Entry("Hello %s, you have %d new messages", "en"),
        Entry("Bạn đã xóa bộ nhớ đệm chưa", "vi"),
        Entry("%d%% discount %s", "en"),
        Entry("Xin chào 123 world %s", "vi"),
        Entry("<xliff:g id=\"count\">%1\$s</xliff:g> items", "en"),
        Entry("@string/app_name", "en"),
        Entry("Follow us on https://x.com/app today", "en"),
        Entry("5分で完了", "ja"),
        Entry("Tap <a href=\"https://x.com\">here</a> to open %s", "en"),
        Entry("SETTINGS", "en")
    )

    /** Bo dich gia lap pha mat na: gap mat na thi tra chuoi khong co mat na. */
    private class MaskBreakingTranslator(private val lang: String) : TextTranslator {
        override val sourceLang: String get() = lang
        override suspend fun translate(text: String): String? {
            if (text.contains("{") || text.contains("[#")) return "mat na mat"
            return "[MT:$text]"
        }
        override fun close() {}
    }

    private fun assertNoInvariantViolation(results: List<Pair<Entry, String>>, mode: String) {
        for ((e, target) in results) {
            val issues = QaChecks.check(e.body, target, e.lang, e.formatted)
            val errors = issues.filter { it.severity == com.zai.apktranslator.qa.Severity.ERROR }
            assertTrue(
                "$mode: chuỗi '${e.body}' xuất bản dịch vi phạm bất biến: " +
                    errors.joinToString { it.code } + " → $target",
                errors.isEmpty()
            )
        }
    }

    // 1. Che do cat doan (hanh vi cu)
    @Test
    fun segment_mode_never_violates_invariants() {
        val engines = HashMap<String, com.zai.apktranslator.translate.TranslationEngine>()
        val results = ArrayList<Pair<Entry, String>>()
        for (e in corpus) {
            val eng = engines.getOrPut(e.lang) {
                com.zai.apktranslator.translate.TranslationEngine(FakeTranslator(e.lang), true, MaskPolicy.OFF)
            }
            try {
                val r = runBlocking { eng.translateUnit(unit(e.body, e.formatted)) }
                if (r != null) results.add(e to r)
            } catch (ex: com.zai.apktranslator.translate.TranslateFailedException) {
            }
        }
        assertEquals("phải xuất được phần lớn kho mẫu", 27, results.size)
        assertNoInvariantViolation(results, "cắt đoạn")
    }

    // 2. Che do mat na mac dinh
    @Test
    fun masked_mode_never_violates_invariants() {
        val mask = MaskPolicy(listOf(MaskStyle.BRACE, MaskStyle.BRACKET_HASH))
        val engines = HashMap<String, com.zai.apktranslator.translate.TranslationEngine>()
        val results = ArrayList<Pair<Entry, String>>()
        for (e in corpus) {
            val eng = engines.getOrPut(e.lang) {
                com.zai.apktranslator.translate.TranslationEngine(FakeTranslator(e.lang), true, mask)
            }
            try {
                val r = runBlocking { eng.translateUnit(unit(e.body, e.formatted)) }
                if (r != null) results.add(e to r)
            } catch (ex: com.zai.apktranslator.translate.TranslateFailedException) {
            }
        }
        assertEquals(27, results.size)
        assertNoInvariantViolation(results, "mặt na")
    }

    // 3. Mat na bi bo dich pha (khong giu mat na) — roi du phong van an toan
    @Test
    fun mask_breaking_translator_never_violates_invariants() {
        val mask = MaskPolicy(listOf(MaskStyle.BRACE, MaskStyle.BRACKET_HASH))
        val engines = HashMap<String, com.zai.apktranslator.translate.TranslationEngine>()
        val results = ArrayList<Pair<Entry, String>>()
        for (e in corpus) {
            val eng = engines.getOrPut(e.lang) {
                com.zai.apktranslator.translate.TranslationEngine(MaskBreakingTranslator(e.lang), true, mask)
            }
            try {
                val r = runBlocking { eng.translateUnit(unit(e.body, e.formatted)) }
                if (r != null) results.add(e to r)
            } catch (ex: com.zai.apktranslator.translate.TranslateFailedException) {
            }
        }
        assertEquals(27, results.size)
        assertNoInvariantViolation(results, "mặt na bị phá")
    }
}
