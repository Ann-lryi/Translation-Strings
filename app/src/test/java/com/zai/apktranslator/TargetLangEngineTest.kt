package com.zai.apktranslator

import com.zai.apktranslator.qa.QaChecks
import com.zai.apktranslator.translate.TargetLanguage
import com.zai.apktranslator.translate.TargetPolisher
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * v2.2.0 — Kiem chung 3 truc cai tien:
 *
 *  1. HO TRO CAP NGON NGU BAT KY: engine co tham so targetLang; khi dich
 *     sang ngon ngu KHAC tieng Viet thi KHONG duoc ap dung UiGlossary /
 *     Phrasebook / VietnamesePolisher (cac lop nay chi ra tieng Viet).
 *  2. AI tu nhan dien ngon ngu: phan doan "da la ngon ngu dich chua" ho
 *     dong cho moi ngon ngu (vo chu + stopword) — khong chi tieng Viet.
 *  3. Lam mem chung (TargetPolisher) cho ngon ngu khac.
 */
class TargetLangEngineTest {

    // ------------------------------------------------------------------
    // 1. Engine theo ngon ngu dich
    // ------------------------------------------------------------------

    @Test
    fun `target vi - tu dien UI van duoc tra (hanh vi cu)`() {
        val (out, sent) = tr("Settings", lang = "en")
        assertEquals("Cài đặt", out)
        // Da tra tu dien chu — khong gui bo dich
        assertTrue(sent.isEmpty())
    }

    @Test
    fun `target es - tu dien UI tieng Viet phai bi bo qua`() {
        // UiGlossary chi ra tieng Viet; dich sang TBN thi chuoi phai duoc
        // gui cho bo dich that (FakeTranslator) chu khong tra "Cài đặt".
        val (out, sent) = tr("Settings", lang = "en", targetLang = "es")
        assertTrue("phai gui bo dich: $sent", sent.contains("Settings"))
        assertEquals("[MT:Settings]", out)
        assertFalse(out!!.contains("Cài"))
    }

    @Test
    fun `target en - tu dien UI tieng Viet phai bi bo qua`() {
        val (out, sent) = tr("Cancel", lang = "en", targetLang = "en")
        assertTrue(sent.contains("Cancel"))
        assertEquals("[MT:Cancel]", out)
    }

    @Test
    fun `target vi - VietnamesePolisher van chay (cac ban duoc lam mem)`() {
        // CAC_BAN regex co \b hop le (c/b la chu ASCII) nen cong tac: "cac ban"
        // (xung ho vo ly trong UI) phai duoc lam mem thanh "ban".
        val (out, _) = tr(
            "Hello friends",
            table = mapOf("Hello friends" to "Chào các bạn nhé"),
            lang = "en"
        )
        assertEquals("Chào bạn nhé", out)
    }

    @Test
    fun `target es - quy tac polisher tieng Viet khong ap dung`() {
        // Ban dich TBN khong duoc cham vao boi quy tac tieng Viet
        val (out, _) = tr(
            "Enter your password",
            table = mapOf("Enter your password" to "Introduzca su contraseña"),
            lang = "en",
            targetLang = "es"
        )
        assertEquals("Introduzca su contraseña", out)
    }

    // ------------------------------------------------------------------
    // 2. Phan doan "da la ngon ngu dich chua"
    // ------------------------------------------------------------------

    @Test
    fun `skip - chuoi tieng Viet khong dich lai khi target vi`() {
        val (out, sent) = tr("Đã chọn %d mục", lang = "en")
        assertNull(out)
        assertTrue(sent.isEmpty())
    }

    @Test
    fun `skip - chuoi chu Han khong dich lai khi target zh`() {
        val (out, sent) = tr("设置成功", lang = "en", targetLang = "zh")
        assertNull(out)
        assertTrue(sent.isEmpty())
    }

    @Test
    fun `skip - chuoi chu Cyrillic khong dich lai khi target ru`() {
        val (out, sent) = tr("Настройки системы", lang = "en", targetLang = "ru")
        assertNull(out)
        assertTrue(sent.isEmpty())
    }

    @Test
    fun `skip - chuoi tieng Anh khong dich lai khi target en`() {
        val (out, sent) = tr("The settings for your account", lang = "zh", targetLang = "en")
        assertNull(out)
        assertTrue(sent.isEmpty())
    }

    @Test
    fun `skip - chuoi tieng TBN duoc nhan ra khi target es`() {
        // "del","de","la" la stopword dac trung cua TBN (>= 2 tu dung)
        val (out, sent) = tr("Configuración del sistema y de la aplicación", lang = "en", targetLang = "es")
        assertNull(out)
        assertTrue(sent.isEmpty())
    }

    @Test
    fun `khong skip - chuoi nguon tieng Anh khi target es van duoc dich`() {
        val (out, sent) = tr("Delete all files?", lang = "en", targetLang = "es")
        // "Delete all files?" khong co stopword TBN -> phai duoc dich
        assertTrue(sent.contains("Delete all files?"))
        assertEquals("[MT:Delete all files?]", out)
    }

    // ------------------------------------------------------------------
    // 3. TargetLanguage heuristics truc tiep
    // ------------------------------------------------------------------

    @Test
    fun `looksLikeTarget - cac ngon ngu vo chu`() {
        assertTrue(TargetLanguage.looksLikeTarget("ja", "設定を完了しました"))
        assertTrue(TargetLanguage.looksLikeTarget("ko", "설정이 저장되었습니다"))
        assertTrue(TargetLanguage.looksLikeTarget("th", "การตั้งค่าถูกบันทึกแล้ว"))
        assertTrue(TargetLanguage.looksLikeTarget("he", "ההגדרות נשמרו"))
        assertFalse(TargetLanguage.looksLikeTarget("ja", "Settings completed"))
        assertFalse(TargetLanguage.looksLikeTarget("ko", "Settings completed"))
    }

    @Test
    fun `looksLikeTarget - vi di truyen giu nguyen`() {
        assertTrue(TargetLanguage.looksLikeTarget("vi", "Tải xuống thành công"))
        assertTrue(TargetLanguage.looksLikeTarget("vi", "Khởi động lại ứng dụng"))
        assertFalse(TargetLanguage.looksLikeTarget("vi", "Restart the application"))
        assertFalse(TargetLanguage.looksLikeTarget("vi", "Settings"))
    }

    @Test
    fun `looksLikeTarget - stopword latin`() {
        assertTrue(TargetLanguage.looksLikeTarget("en", "Please check your settings and try again"))
        assertTrue(TargetLanguage.looksLikeTarget("de", "Die Einstellungen wurden gespeichert und sind aktuell"))
        assertFalse(TargetLanguage.looksLikeTarget("de", "Saved successfully"))
    }

    @Test
    fun `looksLikeTarget - segment rong hoac khong co chu cai phai tra false`() {
        // Bai hoc khoi phac: segment rong (chi con token) tra true lam skip
        // oan moi chuoi co placeholder — 12 test corpus do
        assertFalse(TargetLanguage.looksLikeTarget("vi", ""))
        assertFalse(TargetLanguage.looksLikeTarget("vi", "%s"))
        assertFalse(TargetLanguage.looksLikeTarget("es", "123"))
        assertFalse(TargetLanguage.looksLikeTarget("zh", "---"))
    }

    // ------------------------------------------------------------------
    // 4. TargetPolisher chung
    // ------------------------------------------------------------------

    @Test
    fun `polisher - viet hoa dau cau khi nguon viet hoa`() {
        assertEquals("Instalar aplicación", TargetPolisher.polish("Install application", "instalar aplicación"))
        // Ten rieng giu nguyen viet thuong khi khong co nguyen nhan viet hoa
        assertEquals("iphone is ready", TargetPolisher.polish("iphone is ready", "iphone is ready"))
        // Nguon viet hoa + ket qua thuong -> viet hoa dau cau
        assertEquals("Descargar archivos", TargetPolisher.polish("Download files", "descargar archivos"))
        // Viet tat khong duoc viet hoa theo dau cau
        assertEquals("USB is ready", TargetPolisher.polish("USB is ready", "USB is ready"))
    }

    @Test
    fun `polisher - xoa 2 dau cach lien tiep`() {
        assertEquals("Hola mundo", TargetPolisher.polish("Hello world", "Hola  mundo"))
        // nguon co 2 dau cach thi giu nguyen
        assertEquals("Hola  mundo", TargetPolisher.polish("Hello  world", "Hola  mundo"))
    }

    // ------------------------------------------------------------------
    // 5. QA UNTRANSLATED theo cap ngon ngu
    // ------------------------------------------------------------------

    @Test
    fun `qa - en sang es ban dich giong nguon thi canh bao UNTRANSLATED`() {
        val issues = QaChecks.check("Please try again later", "Please try again later", "en", null, false, "es")
        assertTrue(issues.any { it.code == "UNTRANSLATED" })
    }

    @Test
    fun `qa - nguon trung dich thi khong canh bao`() {
        // Cung ngon ngu (dich giua cung ma) — giong nhau la DUNG
        val issues = QaChecks.check("Wi-Fi settings", "Wi-Fi settings", "en", null, false, "en")
        assertFalse(issues.any { it.code == "UNTRANSLATED" })
    }
}
