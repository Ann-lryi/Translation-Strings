package com.zai.apktranslator

import com.zai.apktranslator.core.EscapeMode
import com.zai.apktranslator.core.OutputGuard
import com.zai.apktranslator.core.ResFile
import com.zai.apktranslator.core.ResKind
import com.zai.apktranslator.core.ResParser
import com.zai.apktranslator.core.ResSplicer
import com.zai.apktranslator.core.TranslatableUnit
import com.zai.apktranslator.translate.MaskPolicy
import com.zai.apktranslator.translate.MaskStyle
import com.zai.apktranslator.translate.TraditionalToSimplified
import com.zai.apktranslator.translate.TranslationEngine
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Test an toan DONG GOI (v1.8.0) — khoa cac loi phat hien tu file that
 * string_origin.xml / string_dich.xml (9306 chuoi, bao loi
 * "java.io.IOException: SAVE_TARGET_MISSING" khi dong goi lai bang NP Manager).
 *
 *  D18: tep xuat tho (PLAIN — NP Manager/arsc) khong duoc them escape
 *       backslash lech quy uoc (file that: goc 3 escape -> dich 335 escape).
 *  D19: chuoi entity kep (&amp;amp;) giu nguyen mot khoi, khong bi che
 *       khoang trang thanh "&amp; amp;".
 *  D20: xuong dong RAW trong body giu nguyen (file that mat 61/70 chuoi).
 *  D21: placeholder {tu_khoa} ({searchTerms}...) giu nguyen (file that bi
 *       may dich bien thanh {sefttersms}, {Google: basurl}...).
 *  D22: doan chu Han dua sang bo dich zh rieng (file that con 92 chuoi Trung).
 *  D24: bang Phan->Gian pairing theo CODE POINT (lech surrogate tu v1.4.0).
 *  Cong OutputGuard: don vi pha tep -> ve ban goc; tep lech cau truc -> ve goc.
 */
class RepackSafetyTest {

    // ---------- ResParser tu phat hien quy uoc escape ----------

    @Test
    fun parser_detects_plain_convention() {
        val raw = "<resources><string name=\"a\">It's fine</string>" +
            "<string name=\"b\">Okay</string></resources>"
        val units = ResParser.parse(ResFile("u", "s.xml", "values/s.xml", raw))
        assertEquals(EscapeMode.PLAIN, units[0].escapeMode)
    }

    @Test
    fun parser_detects_aapt_convention() {
        val raw = "<resources>" +
            "<string name=\"a\">It\\'s fine</string>" +
            "<string name=\"b\">Don\\'t stop</string>" +
            "<string name=\"c\">Won\\'t</string>" +
            "</resources>"
        val units = ResParser.parse(ResFile("u", "s.xml", "values/s.xml", raw))
        assertEquals(EscapeMode.AAPT, units[0].escapeMode)
    }

    // ---------- D18: che do PLAIN giu dau nhay RAW ----------

    @Test
    fun plain_mode_keeps_quotes_raw() {
        resetFake(emptyMap())
        val body = "Built-in pages (such as \"page not found\") are shown"
        val u = TranslatableUnit(
            "s.xml", ResKind.STRING, "k", "", 0, body.length, body, true, null,
            EscapeMode.PLAIN
        )
        val engine = TranslationEngine(FakeTranslator("en"), true, MaskPolicy.OFF)
        val out = runBlocking { engine.translateUnit(u) }
        assertNotNull(out)
        // Che do PLAIN: KHONG duoc co bat ky backslash nao trong ban dich
        assertFalse("khong duoc co backslash o che do PLAIN: $out", out!!.contains('\\'))
    }

    @Test
    fun aapt_mode_still_escapes_quotes() {
        val (out, _) = tr("Don't forget", mapOf("Don't forget" to "Đừng quên 'nhé'"))
        assertEquals("Đừng quên \\'nhé\\'", out)
    }

    // ---------- D19: chuoi entity kep ----------

    @Test
    fun double_entity_chain_stays_glued() {
        val (out, _) = tr(
            "Zap {searchTerms}&amp;amp;{google:RLZ} quox",
            mapOf("Zap {0}{1}{2} quox" to "Chớp {0}{1}{2} quox"),
            maskPolicy = MaskPolicy(listOf(MaskStyle.BRACE))
        )
        assertEquals("Chớp {searchTerms}&amp;amp;{google:RLZ} quox", out)
        assertFalse("khong duoc che khoang trang vao entity kep", out!!.contains("&amp; amp;"))
    }

    // ---------- D20: xuong dong RAW ----------

    @Test
    fun raw_newline_is_preserved() {
        val (out, _) = tr(
            "First line\nSecond line %s",
            mapOf(
                "First line" to "Dòng đầu",
                "Second line {0}" to "Dòng hai {0}"
            ),
            maskPolicy = MaskPolicy(listOf(MaskStyle.BRACE))
        )
        assertEquals("Dòng đầu\nDòng hai %s", out)
    }

    // ---------- D21: placeholder {tu_khoa} ----------

    @Test
    fun keyword_braces_are_protected() {
        val (out, _) = tr(
            "You can specify {searchTerms} here",
            mapOf("You can specify {0} here" to "Bạn có thể chỉ định {0} tại đây"),
            maskPolicy = MaskPolicy(listOf(MaskStyle.BRACE))
        )
        assertEquals("Bạn có thể chỉ định {searchTerms} tại đây", out)
    }

    // ---------- D22: router Trung ----------

    @Test
    fun han_segments_route_to_zh_translator() {
        resetFake(mapOf("这是一个测试句" to "Đây là một câu kiểm thử"))
        val engine = TranslationEngine(
            FakeTranslator("en"), true, MaskPolicy.OFF, null, null,
            zhTranslator = FakeTranslator("zh")
        )
        val out = runBlocking { engine.translateUnit(unit("這是一個測試句")) }
        assertEquals("Đây là một câu kiểm thử", out)
        // chi bo dich zh duoc goi, voi ban Gian the da chuan hoa
        assertEquals(1, FakeTranslatorState.sent.count { it == "这是一个测试句" })
        assertTrue(FakeTranslatorState.sent.none { it == "這是一個測試句" })
    }

    // ---------- Cong OutputGuard ----------

    @Test
    fun guard_rejects_entity_artifacts_and_bare_ampersand() {
        assertTrue(
            OutputGuard.unitErrors("Hỏi &amp; amp; đáp", "gốc", EscapeMode.PLAIN).isNotEmpty()
        )
        assertTrue(
            OutputGuard.unitErrors("Hỏi &amp; đáp", "gốc", EscapeMode.PLAIN).isEmpty()
        )
        assertTrue(
            OutputGuard.unitErrors("Hỏi & đáp", "gốc", EscapeMode.PLAIN).isNotEmpty()
        )
        // AAPT: dau nhay tho la loi neu nguon sach; nguon van co thi khong
        assertTrue(
            OutputGuard.unitErrors("Đừng quên 'nhé'", "sạch", EscapeMode.AAPT).isNotEmpty()
        )
        assertTrue(
            OutputGuard.unitErrors("Đừng quên 'nhé'", "it's ok", EscapeMode.AAPT).isEmpty()
        )
    }

    @Test
    fun splice_falls_back_to_original_on_corrupt_translation() {
        val raw = "<resources>\n  <string name=\"a\">Hello</string>\n</resources>"
        val units = ResParser.parse(ResFile("u", "s.xml", "values/s.xml", raw))
        val out = ResSplicer.splice(
            raw, units,
            mapOf(units[0].checkpointKey to "Xin chào &amp; amp; thế giới")
        )
        assertTrue("don vi pha tep phai ve ban goc", out.contains(">Hello<"))
        assertEquals(1, OutputGuard.takeRejected())
    }

    @Test
    fun splice_reverts_file_when_structure_breaks() {
        val raw = "<resources>\n  <string name=\"a\">Hello</string>\n</resources>"
        val units = ResParser.parse(ResFile("u", "s.xml", "values/s.xml", raw))
        val out = ResSplicer.splice(
            raw, units,
            mapOf(units[0].checkpointKey to "Chào</string><string name=\"x\">")
        )
        assertEquals(raw, out)
        assertEquals(1, OutputGuard.takeDocumentFallbacks())
    }

    // ---------- D24: bang Phan->Gian pairing theo CODE POINT ----------

    @Test
    fun t2s_table_aligns_code_points() {
        // Truoc D24: "這" bi map nham thanh "触" (lech surrogate), "個/測/試"
        // roi vao surrogate rac. Sau D24: pairing dung theo code point.
        assertEquals("这是一个测试句", TraditionalToSimplified.convert("這是一個測試句"))
        assertEquals("个", TraditionalToSimplified.convert("個"))
        assertEquals("测", TraditionalToSimplified.convert("測"))
        assertEquals("触", TraditionalToSimplified.convert("觸"))
    }
}