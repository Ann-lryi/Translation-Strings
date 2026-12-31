package com.zai.apktranslator

import com.zai.apktranslator.store.Exchange
import com.zai.apktranslator.store.MemoryEntry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * v2.6.0 — Kiểm chứng xuất/nhập bộ nhớ dịch (TMX + CSV, tính năng Exchange):
 * round-trip khớp nguyên bản, entity XML đầy đủ, quote CSV chuẩn RFC 4180
 * (phẩy/quote/xuống dòng trong ô), parse "khoan dung" file ngoài, bỏ dòng
 * lỗi không chết import.
 */
class ExchangeTest {

    // ------------------------------------------------------------------
    // TMX
    // ------------------------------------------------------------------

    @Test
    fun `tmx export - parse round-trip khớp nguyên bản`() {
        val entries = listOf(
            MemoryEntry("Hello", "Xin chào"),
            MemoryEntry("Cancel", "Hủy"),
            MemoryEntry("Page %d of %d", "Trang %d trên %d")
        )
        val tmx = Exchange.exportTmx("en", "vi", entries)
        // Cấu trúc chuẩn TMX 1.4
        assertTrue(tmx.contains("<tmx version=\"1.4\">"))
        assertTrue(tmx.contains("srclang=\"en\""))
        assertTrue(tmx.contains("<tuv xml:lang=\"en\">"))
        assertTrue(tmx.contains("<tuv xml:lang=\"vi\">"))
        // Round-trip: parse lại phải ra đúng danh sách gốc, đúng thứ tự
        assertEquals(entries.map { it.original to it.translation }, Exchange.parseTmx(tmx, "en", "vi"))
    }

    @Test
    fun `tmx export escape xml đầy đủ và parse unescape ngược đúng`() {
        val tricky = listOf(
            MemoryEntry("A & B <tag> \"quoted\"", "A &amp; B"),
            MemoryEntry("It's 'single'", "Xuống dòng\ntrong ô")
        )
        val tmx = Exchange.exportTmx("en", "vi", tricky)
        // Ký tự thô KHÔNG được xuất ra ngoài entity
        assertTrue(!tmx.contains("A & B <tag>"))
        // Parse lại: unescape đầy đủ về bản gốc
        assertEquals(tricky.map { it.original to it.translation }, Exchange.parseTmx(tmx, "en", "vi"))
    }

    @Test
    fun `tmx parse khoan dung file ngoài - lang biến thể và tu thiếu phía bị bỏ qua`() {
        val external = """
            <?xml version="1.0" encoding="UTF-8"?>
            <tmx version="1.4">
              <header creationtool="OmegaT" srclang="en"/>
              <body>
                <tu>
                  <prop type="x">noise</prop>
                  <tuv xml:lang = "en-US"><seg>  Save changes  </seg></tuv>
                  <tuv xml:lang="vi"><seg> Lưu thay đổi </seg></tuv>
                </tu>
                <tu>
                  <tuv xml:lang="en"><seg>Thiếu phía đích</seg></tuv>
                </tu>
                <tu>
                  <note>chỉ có target, thiếu nguồn</note>
                  <tuv xml:lang="vi"><seg>Một mình</seg></tuv>
                </tu>
                <tu>
                  <tuv xml:lang="en"><seg>Numeric entity &#65;&#x42;</seg></tuv>
                  <tuv xml:lang="vi"><seg>Kết quả AB</seg></tuv>
                </tu>
              </body>
            </tmx>
        """.trimIndent()
        val pairs = Exchange.parseTmx(external, "en", "vi")
        // 2 cặp hợp lệ (tu thiếu phía bị bỏ qua), lang "en-US" khớp "en"
        // Seg giữ NGUYÊN khoảng trắng trong file (không trim — giữ quy ước TM)
        assertEquals(2, pairs.size)
        assertEquals("  Save changes  " to " Lưu thay đổi ", pairs[0])
        // Entity số thập phân (&#65;) và hex (&#x42;) được unescape thành ký tự
        assertEquals("Numeric entity AB", pairs[1].first)
    }

    // ------------------------------------------------------------------
    // CSV
    // ------------------------------------------------------------------

    @Test
    fun `csv export - parse round-trip giữ nguyên ô phẩy quote xuống dòng`() {
        val entries = listOf(
            MemoryEntry("Settings", "Cài đặt"),
            MemoryEntry("a, b", "c; d"),
            MemoryEntry("Say \"hi\"", "Nói \"chào\""),
            MemoryEntry("Line1\nLine2", "Dòng 1\r\nDòng 2")
        )
        val csv = Exchange.exportCsv(entries)
        assertTrue(csv.startsWith("source,target\r\n"))
        assertEquals(entries.map { it.original to it.translation }, Exchange.parseCsv(csv))
    }

    @Test
    fun `csv parse bỏ header không phân biệt hoa thường và dòng thiếu cột`() {
        val csv = "SOURCE,target\r\n\"Hello\",\"Xin chào\"\r\nonly-one-column\r\n\r\n\"A\",\"B\"\r\n"
        val pairs = Exchange.parseCsv(csv)
        assertEquals(listOf("Hello" to "Xin chào", "A" to "B"), pairs)
    }

    @Test
    fun `csv field đúng RFC4180 - không cần quote thì giữ nguyên`() {
        assertEquals("Settings", Exchange.csvField("Settings"))
        assertEquals("\"a,b\"", Exchange.csvField("a,b"))
        assertEquals("\"say \"\"hi\"\"\"", Exchange.csvField("say \"hi\""))
        assertEquals("\"two\nlines\"", Exchange.csvField("two\nlines"))
    }

    // ------------------------------------------------------------------
    // Memory entries qua bộ nhớ RAM (tích hợp MemoryStore.entries)
    // ------------------------------------------------------------------

    @Test
    fun `volatile store entries trả đúng cặp ngôn ngữ và bỏ cặp khác`() {
        val tm = com.zai.apktranslator.store.TranslationMemory(
            com.zai.apktranslator.store.VolatileMemoryStore()
        )
        tm.remember("en", "vi", "Hello", "Xin chào")
        tm.remember("en", "vi", "Cancel", "Hủy")
        tm.remember("fr", "vi", "Bonjour", "Xin chào")
        val entries = tm.entries("en", "vi")
        assertEquals(2, entries.size)
        assertEquals(setOf("Hello" to "Xin chào", "Cancel" to "Hủy"), entries.map { it.original to it.translation }.toSet())
        assertEquals(1, tm.entries("fr", "vi").size)
        assertEquals(0, tm.entries("en", "ja").size)
    }
}
