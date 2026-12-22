package com.zai.apktranslator

import com.zai.apktranslator.core.ResFile
import com.zai.apktranslator.core.ResParser
import com.zai.apktranslator.core.ResSplicer
import com.zai.apktranslator.translate.MaskPolicy
import com.zai.apktranslator.translate.MaskStyle
import com.zai.apktranslator.translate.TranslationEngine
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.StringReader
import javax.xml.parsers.DocumentBuilderFactory

/**
 * Vong "doc -> dich -> ghep lai" tren tep strings.xml mau:
 *  - ghep voi ban dich = nguyen goc cho DUNG tep goc (tung byte);
 *  - tep sau dich la XML hop le (DOM parse);
 *  - moi thu NGOAI than chuoi giu nguyen tung ky tu (frame preserved).
 */
class EndToEndTest {

    private val raw = """<?xml version="1.0" encoding="utf-8"?>
<resources>
    <!-- App strings (comment giu nguyen 100%) -->
    <string name="app_name">My Cool App</string>
    <string name="empty_demo" />
    <string name="hello_world">Hello %s, you have %d new messages</string>
    <string name="upper">CANCEL NOW</string>
    <string name="quoted">"Hello "</string>
    <string name="cdata"><![CDATA[<b>Bold</b> text]]></string>
    <string name="percent">50% off today</string>
    <string name="email">Email us at support@example.com</string>
    <string-array name="tabs">
        <item>Home tab</item>
        <item>Settings tab</item>
    </string-array>
    <plurals name="items">
        <item quantity="one">%d item</item>
        <item quantity="other">%d items</item>
    </plurals>
</resources>
"""

    private fun parse(): List<com.zai.apktranslator.core.TranslatableUnit> =
        ResParser.parse(ResFile("u", "strings.xml", "values/strings.xml", raw))

    // 1. Ghep voi ban dich = nguyen goc => dung tep goc tung byte
    @Test
    fun identity_splice_reproduces_original_file() {
        val units = parse()
        assertTrue("phai tach duoc nhieu don vi", units.size >= 10)
        val translations = units.associate { it.checkpointKey to it.originalBody }
        val out = ResSplicer.splice(raw, units, translations)
        assertEquals(raw, out)
    }

    // 2. Tep sau dich la XML hop le (DOM parse toan tep)
    @Test
    fun translated_file_is_valid_xml() {
        val units = parse()
        val mask = MaskPolicy(listOf(MaskStyle.BRACE, MaskStyle.BRACKET_HASH))
        val engine = TranslationEngine(FakeTranslator("en"), true, mask)
        val translations = HashMap<String, String>()
        for (u in units) {
            try {
                val r = runBlocking { engine.translateUnit(u) }
                if (r != null) translations[u.checkpointKey] = r
            } catch (ex: com.zai.apktranslator.translate.TranslateFailedException) {
                // bo qua — khong xuat
            }
        }
        assertTrue("phai co ban dich", translations.isNotEmpty())
        val out = ResSplicer.splice(raw, units, translations)
        val db = DocumentBuilderFactory.newInstance().newDocumentBuilder()
        val doc = db.parse(org.xml.sax.InputSource(StringReader(out)))
        assertEquals("resources", doc.documentElement.tagName)
    }

    // 3. Moi ky tu NGOAI than chuoi giu nguyen (khung tep khong bi dung den)
    @Test
    fun frame_outside_bodies_is_preserved() {
        val units = parse()
        val translations = HashMap<String, String>()
        for (u in units) {
            try {
                val r = runBlocking {
                    TranslationEngine(FakeTranslator("en"), true).translateUnit(u)
                }
                if (r != null) translations[u.checkpointKey] = r
            } catch (ex: com.zai.apktranslator.translate.TranslateFailedException) {
            }
        }
        assertTrue(translations.isNotEmpty())
        val out = ResSplicer.splice(raw, units, translations)

        // Duy song song: moi khoang GIUA cac than da dich trong out phai
        // giong tung ky tu voi khoang tuong ung trong raw (khung giu nguyen);
        // than duoc dich dai/ngan khac goc nen do dai tong co the khac.
        val done = units.filter { translations[it.checkpointKey] != null }.sortedBy { it.bodyStart }
        var rPos = 0
        var oPos = 0
        for (u in done) {
            val gap = raw.substring(rPos, u.bodyStart)
            assertTrue("khung lech truoc than '${u.name}'", out.startsWith(gap, oPos))
            oPos += gap.length + translations[u.checkpointKey]!!.length
            rPos = u.bodyEnd
        }
        assertEquals("khung duoi giu nguyen", raw.substring(rPos), out.substring(oPos))

        // va moi than da dich nam dung o noi no duoc thay
        for (u in done) {
            assertTrue(out.contains(translations[u.checkpointKey]!!))
        }
    }
}
