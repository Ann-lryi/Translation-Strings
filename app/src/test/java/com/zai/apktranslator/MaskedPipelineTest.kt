package com.zai.apktranslator

import com.zai.apktranslator.translate.MaskHealth
import com.zai.apktranslator.translate.MaskPolicy
import com.zai.apktranslator.translate.MaskStyle
import com.zai.apktranslator.translate.UserGlossary
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 13 test cho che do mat na: dich ca cau voi token duoc thay bang mat na so
 * {0}/{1}, xac thuc ket qua, doi cho cho phep, hong thi du phong kieu sau roi
 * roi ve cat doan; cau dao tu tat khi ti le that bai qua cao.
 */
class MaskedPipelineTest {

    private val mask = MaskPolicy(listOf(MaskStyle.BRACE, MaskStyle.BRACKET_HASH))

    // 1. Bo dich nhin thay CA CAU (co mat na) thay vi tung manh
    @Test
    fun masked_whole_sentence_reaches_translator() {
        val (out, sent) = tr(
            "Hello %s, you have %d new messages",
            mapOf("Hello {0}, you have {1} new messages" to "{0} chào, bạn có {1} tin nhắn mới"),
            maskPolicy = mask
        )
        assertEquals(listOf("Hello {0}, you have {1} new messages"), sent)
        assertEquals("%1\$s Chào, bạn có %2\$d tin nhắn mới", out)
    }

    // 2. Mat na duoc doi cho trong ban dich van khoi phuc dung token
    @Test
    fun masks_can_be_reordered() {
        val (out, _) = tr(
            "Hello %s, you have %d new messages",
            mapOf("Hello {0}, you have {1} new messages" to "{1} tin nhắn mới cho {0}"),
            maskPolicy = mask
        )
        assertEquals("%1\$d Tin nhắn mới cho %2\$s", out)
    }

    // 3. Bo dich lam MAT mat na -> thu kieu sau -> het kieu -> cat doan
    @Test
    fun lost_mask_falls_back_to_next_style_then_segments() {
        val (out, sent) = tr(
            "Wobble %s quixotic",
            mapOf(
                "Wobble {0} quixotic" to "mất mặt nạ rồi",
                "Wobble [#0] quixotic" to "vẫn mất mặt nạ",
                "Wobble" to "Lắc lư",
                "quixotic" to "lạ lùng"
            ),
            maskPolicy = mask
        )
        assertEquals("Lắc lư %s lạ lùng", out)
        assertTrue(sent.contains("Wobble {0} quixotic"))
        assertTrue(sent.contains("Wobble [#0] quixotic"))
        assertTrue(sent.contains("Wobble"))
    }

    // 4. Mat na bi LAP -> du phong
    @Test
    fun duplicated_mask_falls_back() {
        val (out, _) = tr(
            "Zap %s quox",
            mapOf(
                "Zap {0} quox" to "{0} {0} chớp",
                "Zap [#0] quox" to "{0} {0} chớp lại",
                "Zap" to "Chớp",
                "quox" to "tắt"
            ),
            maskPolicy = mask
        )
        assertEquals("Chớp %s tắt", out)
    }

    // 5. Sot ky tu gon mat na (dau ngoac la) trong ket qua -> du phong
    @Test
    fun stray_mask_chars_fall_back() {
        val (out, _) = tr(
            "Save %s now",
            mapOf(
                "Save {0} now" to "{lưu {0} ngay",          // BRACE: sot '{'
                "Save [#0] now" to "[lưu [#0] ngay",        // BRACKET: sot '['
                // roi ve cat doan: "Save"/"now" co san trong tu dien UI
            ),
            maskPolicy = mask
        )
        assertEquals("Lưu %s bây giờ", out)
    }

    // 6. Kieu thu hai duoc dung khi kieu thu nhat hong
    @Test
    fun second_style_used_when_first_fails() {
        val (out, sent) = tr(
            "Hi %s there",
            mapOf(
                "Hi {0} there" to "mat na mat",
                "Hi [#0] there" to "Chào [#0] nhé"
            ),
            maskPolicy = mask
        )
        assertEquals("Chào %s nhé", out)
        assertTrue(sent.contains("Hi {0} there"))
        assertTrue(sent.contains("Hi [#0] there"))
    }

    // 7. Cau dao: du mau + ti le that bai vuot nguong -> tu tat mat na
    @Test
    fun circuit_breaker_disables_masks() {
        val health = MaskHealth(minSamples = 2, maxFailRate = 0.5)
        val policy = MaskPolicy(listOf(MaskStyle.BRACE), health)
        val table = mapOf(
            "Zap {0} quox" to "mat na mat",
            "Zap" to "Chớp",
            "quox" to "tắt"
        )
        resetFake(table)
        val engine = com.zai.apktranslator.translate.TranslationEngine(
            FakeTranslator("en"), true, policy
        )
        val run = { body: String -> kotlinx.coroutines.runBlocking { engine.translateUnit(unit(body)) } }
        // 2 mau that bai -> du minSamples, failRate 1.0 > 0.5 -> tat
        run("Zap %s quox")
        run("Zap %s quox")
        assertTrue(!health.enabled())
        val before = FakeTranslatorState.sent.size
        run("Zap %s quox")
        // sau khi tat: khong con gui chuoi co mat na
        for (s in FakeTranslatorState.sent.drop(before)) assertFalse(s.contains("{0}"))
    }

    // 8. Ngat dong \n la ranh gioi cung — moi dong dich rieng, ranh gioi giu nguyen
    @Test
    fun newlines_are_hard_boundaries() {
        val body = "Row\\nbreak %s"
        val (out, _) = tr(
            body,
            mapOf("Row" to "Hàng", "break {0}" to "ngắt {0}"),
            maskPolicy = mask
        )
        assertEquals("Hàng\\nngắt %s", out)
    }

    // 9. Nguon CJK + placeholder: ca cau + khoang trang quanh token
    @Test
    fun cjk_sentence_with_placeholder() {
        val (out, sent) = tr(
            "已选择%d项",
            mapOf("已选择{0}项" to "Đã chọn{0}mục"),
            lang = "zh",
            maskPolicy = mask
        )
        assertEquals("Đã chọn %d mục", out)
        assertEquals(listOf("已选择{0}项"), sent)
    }

    // 10. The HTML di qua mat na nguyen ven
    @Test
    fun html_tags_survive_masks() {
        val (out, _) = tr(
            "Tap <b>Settings</b> to continue",
            mapOf("Tap {0}Settings{1} to continue" to "Chạm {0}Cài đặt{1} để tiếp tục"),
            maskPolicy = mask
        )
        assertEquals("Chạm <b>Cài đặt</b> để tiếp tục", out)
    }

    // 11. Thuat ngu nguoi dung duoc tiem qua mat na (bo dich khong the lam hong)
    @Test
    fun user_glossary_terms_are_injected_through_masks() {
        val ug = UserGlossary.parse("follower\tngười theo dõi\n")
        val (out, sent) = tr(
            "%s follower of mine",
            mapOf("{0} {1} of mine" to "{0} có {1} của tôi"),
            maskPolicy = mask,
            userGlossary = ug
        )
        assertEquals("%s có người theo dõi của tôi", out)
        assertEquals(listOf("{0} {1} of mine"), sent)
    }

    // 12. Nhan da co trong tu dien chuan: khong dung mat na, khong goi bo dich
    @Test
    fun curated_glossary_labels_skip_translator() {
        val (out, sent) = tr("Settings %s", emptyMap(), maskPolicy = mask)
        assertEquals("Cài đặt %s", out)
        assertTrue(sent.isEmpty())
    }

    // 13. Che do cat doan van dung duoc tu dien nguoi dung (khop nguyen nhan)
    @Test
    fun user_glossary_works_in_segment_mode_too() {
        val ug = UserGlossary.parse("follower\tngười theo dõi\n")
        val (out, _) = tr("%s follower", emptyMap(), userGlossary = ug)
        assertEquals("%s người theo dõi", out)
    }
}
