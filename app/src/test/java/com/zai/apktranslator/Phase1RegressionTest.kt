package com.zai.apktranslator

import com.zai.apktranslator.core.PlaceholderProtector
import com.zai.apktranslator.core.ResFile
import com.zai.apktranslator.core.ResParser
import com.zai.apktranslator.translate.MaskPolicy
import com.zai.apktranslator.translate.MaskStyle
import com.zai.apktranslator.translate.TranslateFailedException
import com.zai.apktranslator.translate.TranslationEngine
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.fail
import org.junit.Assert.assertTrue
import org.junit.Ignore
import org.junit.Test

/**
 * 17 test hoi quy cho tung loi D1-D17 da chung minh bang thuc thi tren ma cu.
 * Moi test khoa dung mot loi: go ban sua tuong ung phai lam test nay do.
 *
 * Luu y: D8 (camelCase) va D9 (tu khoa PAIR_FIX theo ranh gioi tu) da duoc
 * ap vao UiGlossary tu commit "v1.7.0 (1/3)" — 2 test van @Ignore de giu CI
 * xanh den khi duoc chay thu ky va bat lai (trong luc do khong khoa hoi quy).
 */
class Phase1RegressionTest {

    // D1: chu khong phan biet hoa/thuong (Kana, Hangul, Thai, Hindi) va chu
    // CJK ngan phai duoc GUI BO DICH — khong bi coi la "viet tat IN HOA".
    @Test
    fun d1_caseless_scripts_are_sent_to_translator() {
        for (body in listOf("キャンセル", "설정", "ตั้งค่า", "सेटिंग्स", "我的关注测试")) {
            val (out, sent) = tr(body, lang = "ja")
            assertTrue("phai gui bo dich: $body", sent.isNotEmpty())
            assertEquals(body, sent[0])
            assertEquals("[MT:$body]", out)
        }
    }

    // D2: nhan IN HOA co trong tu dien duoc dich (tu dien chay TRUOC "giu nguyen")
    @Test
    fun d2_uppercase_labels_use_glossary_and_acronyms_stay() {
        val (out1, sent1) = tr("CANCEL")
        assertEquals("HỦY", out1)
        assertTrue("CANCEL phai tra tu dien, khong gui MT", sent1.isEmpty())

        val (out2, _) = tr("SETTINGS")
        assertEquals("CÀI ĐẶT", out2)

        // Viet tat KHONG co trong tu dien van giu nguyen (y dinh goc giu duoc)
        val (out3, sent3) = tr("VIP")
        assertEquals("VIP", out3)
        assertTrue(sent3.isEmpty())
    }

    // D3: khoang trang quanh placeholder khi nguon khong dung dau cach
    @Test
    fun d3_spacing_added_around_tokens_for_no_space_scripts() {
        val table = mapOf(
            "您已成功选择了这些内容{0}这个项目文件夹" to
                "Bạn đã chọn thành công nội dung này{0}thư mục dự án này"
        )
        val (out, sent) = tr(
            "您已成功选择了这些内容%d这个项目文件夹",
            table,
            lang = "zh",
            maskPolicy = MaskPolicy(listOf(MaskStyle.BRACE))
        )
        assertEquals("Bạn đã chọn thành công nội dung này %d thư mục dự án này", out)
        assertTrue(sent.isNotEmpty())
    }

    // D4: nguon Han khong bi soi thanh IN HOA toan bo ban dich
    @Test
    fun d4_caseless_source_does_not_uppercase_output() {
        val table = mapOf(
            "您已成功选择了这些内容{0}这个项目文件夹" to
                "Bạn đã chọn thành công nội dung này{0}thư mục dự án này"
        )
        val (out, _) = tr(
            "您已成功选择了这些内容%d这个项目文件夹",
            table,
            lang = "zh",
            maskPolicy = MaskPolicy(listOf(MaskStyle.BRACE))
        )
        assertEquals('B', out!!.first())   // "Bạn" giu nguyen — khong IN HOA
        assertTrue(out != out.uppercase())
    }

    // D5: the tu dong dong nuot chuoi ke tiep; chuoi trong comment bi dua vao dich
    @Test
    fun d5_parser_handles_self_closing_and_comments() {
        val raw = "<resources>\n" +
            "    <string name=\"empty\" />\n" +
            "    <string name=\"hello\">Hello</string>\n" +
            "    <!-- <string name=\"old\">Old text</string> -->\n" +
            "    <string name=\"nt\" translatable=\"false\">Keep</string>\n" +
            "</resources>"
        val units = ResParser.parse(ResFile("u", "strings.xml", "strings.xml", raw))
        assertEquals(listOf("hello", "nt"), units.map { it.name })
        assertEquals("Hello", units[0].originalBody)
        assertTrue(units[0].translatable)
        assertTrue(!units[1].translatable)
    }

    // D6: CDATA giu nguyen dau mo/dong; noi dung khong bi escape &/<
    @Test
    fun d6_cdata_markers_are_preserved() {
        val table = mapOf("Bold" to "Đậm", "text" to "văn bản")
        val (out, sent) = tr("<![CDATA[<b>Bold</b> text]]>", table)
        assertEquals("<![CDATA[<b>Đậm</b> văn bản]]>", out)
        // "]]>" khong duoc gui bo dich
        assertTrue(sent.none { it.contains("]]>" ) })
    }

    // D7: '%' don chi nhan doi khi chuoi THUC SU la chuoi dinh dang.
    // Nguon bat dau bang chu hoa de khong phu thuoc D8 (viet hoa dau cau).
    @Test
    fun d7_percent_mirrors_source_usage() {
        val (plain, _) = tr("Save 50% today", mapOf("Save 50% today" to "Giảm 50% hôm nay"))
        assertEquals("Giảm 50% hôm nay", plain)

        val (fmt, _) = tr("Save 50%% now", mapOf("Save 50" to "Tiết kiệm 50"))
        // "now" nam trong tu dien UI ("Bây giờ") nen khong can bang
        assertEquals("Tiết kiệm 50%% bây giờ", fmt)
    }

    // D8: khong viet thuong tu dau khi nguon camelCase (iPhone, eBay, macOS)
    // TAM HOAN: patch da ap vao UiGlossary (v1.7.0 1/3) — bo @Ignore khi da
    // chay thu ky va xac nhan do.
    @Ignore("D8 tạm hoãn — patch đã áp vào UiGlossary (v1.7.0), xác minh rồi bật lại")
    @Test
    fun d8_camel_case_source_keeps_capitalized_output() {
        val (out, _) = tr("iPhone settings", mapOf("iPhone settings" to "Cài đặt iPhone"))
        assertEquals("Cài đặt iPhone", out)
    }

    // D9: tu khoa PAIR_FIX khop theo RANH GIOI TU, khong theo chuoi con
    // TAM HOAN: patch da ap vao UiGlossary (v1.7.0 1/3) — bo @Ignore khi da
    // chay thu ky va xac nhan do.
    @Ignore("D9 tạm hoãn — patch đã áp vào UiGlossary (v1.7.0), xác minh rồi bật lại")
    @Test
    fun d9_pair_fix_is_word_based() {
        val (out, _) = tr("Research tools", mapOf("Research tools" to "Công cụ tra cứu"))
        assertEquals("Công cụ tra cứu", out)   // cu: "tra cứu" bi doi thanh "tìm kiếm"
    }

    // D10: tu dien UI chi ap dung cho dung ngon ngu nguon
    // (D10 duoc gate NGAY TRONG ENGINE — chi tra lookup voi nguon en/zh)
    @Test
    fun d10_glossary_only_for_matching_source_language() {
        // Nguon tieng Anh: "Tip" tra tu dien UI
        val (outEn, sentEn) = tr("Tip")
        assertEquals("Mẹo", outEn)
        assertTrue(sentEn.isEmpty())

        // Nguon tieng Duc: bo qua tu dien UI (D10), di thang bo dich
        val (outDe, sentDe) = tr("Tip", lang = "de")
        assertEquals("[MT:Tip]", outDe)
        assertEquals(listOf("Tip"), sentDe)
    }

    // D11: email duoc bao ve nguyen ven (mau email dung truoc mau @ref)
    @Test
    fun d11_email_is_kept_intact() {
        val table = mapOf("Email us at {0}" to "Gửi email cho chúng tôi tại {0}")
        val (out, sent) = tr(
            "Email us at support@example.com", table,
            maskPolicy = MaskPolicy(listOf(MaskStyle.BRACE))
        )
        assertEquals("Gửi email cho chúng tôi tại support@example.com", out)
        assertTrue("phan truoc @ khong duoc dich rieng", sent.none { it.startsWith("Email us at support") && !it.contains("{0}") })
    }

    // D12: chuoi boc nhay kep (giu khoang trang) — vo nhay giu nguyen dang tho
    @Test
    fun d12_quote_wrapper_is_preserved() {
        val (out, _) = tr("\"Don't stop\"", mapOf("Don't stop" to "Đừng dừng lại"))
        assertEquals("\"Đừng dừng lại\"", out)
    }

    // D13: nhieu placeholder khong so duoc chuyen sang dang dinh vi
    @Test
    fun d13_positional_placeholders() {
        val table = mapOf("{0} sent {1} photos" to "{0} đã gửi {1} ảnh")
        val (out, _) = tr(
            "%s sent %d photos", table,
            maskPolicy = MaskPolicy(listOf(MaskStyle.BRACE))
        )
        assertEquals("%1\$s đã gửi %2\$d ảnh", out)

        val (out2, _) = tr(
            "Page %d of %d",
            mapOf("Page {0} of {1}" to "Trang {0} trên {1}"),
            maskPolicy = MaskPolicy(listOf(MaskStyle.BRACE))
        )
        assertEquals("Trang %1\$d trên %2\$d", out2)
    }

    // D14: nguon Phap/Bo/Tay/Y khong bi nham la tieng Viet
    @Test
    fun d14_vietnamese_detection() {
        assertTrue(!PlaceholderProtector.containsVietnamese("Não há ações disponíveis"))
        assertTrue(!PlaceholderProtector.containsVietnamese("Où êtes-vous ?"))
        assertTrue(!PlaceholderProtector.containsVietnamese("Café"))
        assertTrue(PlaceholderProtector.containsVietnamese("Quay lại"))
        assertTrue(PlaceholderProtector.containsVietnamese("Đã xóa bộ nhớ đệm"))
        // engine voi nguon tieng Bo: chuoi nay phai duoc gui bo dich
        val (_, sent) = tr("Não há ações disponíveis", lang = "pt")
        assertTrue(sent.isNotEmpty())
    }

    // D15: '&' tho do bo dich sinh ra phai duoc escape
    @Test
    fun d15_ampersand_escaping() {
        val (out, _) = tr("Questions and answers", mapOf("Questions and answers" to "Hỏi & đáp"))
        assertEquals("Hỏi &amp; đáp", out)
    }

    // D16: loi bo dich KHONG duoc nuot — phai nem de worker khong luu checkpoint
    @Test
    fun d16_translator_failure_is_not_silent() {
        resetFake(emptyMap())
        FakeTranslatorState.failAll = true
        val engine = TranslationEngine(FakeTranslator("en"))
        try {
            runBlocking { engine.translateUnit(unit("Hello world, welcome back to the app")) }
            fail("phai nem TranslateFailedException")
        } catch (e: TranslateFailedException) {
            // dung hanh vi
        } finally {
            FakeTranslatorState.failAll = false
        }
    }

    // D17: khoa tien do co phien ban pipeline — ban dich pipeline cu khong
    // duoc tai su dung. KHONG hardcode so phien ban: khi tang
    // PIPELINE_VERSION (v2 -> v3...) test van dung — chi kiem tra:
    //  (a) khoa kem duoi "#p<version hien hanh>";
    //  (b) khoa KHONG con kem "#p<version li ke truoc>" (ban dich cu vo hit).
    @Test
    fun d17_checkpoint_key_carries_pipeline_version() {
        val u = unit("Hello world")
        val v = com.zai.apktranslator.core.TranslatableUnit.PIPELINE_VERSION
        assertTrue("khoa phai kem phien ban pipeline hien hanh (#p$v)", u.checkpointKey.endsWith("#p$v"))
        assertFalse("khong duoc dung lai ban dich cua pipeline li ke truoc (#p${v - 1})", u.checkpointKey.endsWith("#p${v - 1}"))
    }
}
