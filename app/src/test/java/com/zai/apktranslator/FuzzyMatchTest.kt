package com.zai.apktranslator

import com.zai.apktranslator.core.FuzzyMatch
import com.zai.apktranslator.store.TranslationMemory
import com.zai.apktranslator.store.VolatileMemoryStore
import com.zai.apktranslator.translate.FuzzyMemoryTranslator
import com.zai.apktranslator.translate.MemoryBackedTranslator
import com.zai.apktranslator.translate.ProviderChain
import com.zai.apktranslator.translate.TextTranslator
import com.zai.apktranslator.translate.TranslateStats
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * v2.4.0 — Kiểm chứng SO KHỚP MỜ cho bộ nhớ dịch:
 *  - thuật toán Jaro-Winkler / Levenshtein chuẩn hoá (giá trị chuẩn ngành);
 *  - hàng rào an toàn định dạng (placeholder + thẻ XML phải giống hệt);
 *  - tra mờ đúng chuỗi gần giống, không đụng AI, ghi ngược về exact key.
 */
class FuzzyMatchTest {

    /** AI đếm số lần được gọi — kiểm tra khớp mờ chặn AI trước khi tới AI. */
    private class CountingAi(
        private val table: Map<String, String>
    ) : TextTranslator {
        var calls = 0
        override val sourceLang: String get() = "en"

        override suspend fun translate(text: String): String? {
            calls++
            return table[text]
        }

        override fun close() {}
    }

    // ------------------------------------------------------------------
    // Thuật toán
    // ------------------------------------------------------------------

    @Test
    fun `jaro của chuỗi giống hệt bằng 1`() {
        assertEquals(1.0, FuzzyMatch.jaro("Settings", "Settings"), 1e-9)
        assertEquals(1.0, FuzzyMatch.jaroWinkler("Settings", "Settings"), 1e-9)
    }

    @Test
    fun `jaroWinkler giá trị chuẩn MARTHA-MARHTA`() {
        assertEquals(0.9444, FuzzyMatch.jaro("MARTHA", "MARHTA"), 1e-3)
        assertEquals(0.9611, FuzzyMatch.jaroWinkler("MARTHA", "MARHTA"), 1e-3)
    }

    @Test
    fun `levenshtein kitten-sitting bằng 3`() {
        assertEquals(3, FuzzyMatch.levenshtein("kitten", "sitting"))
        assertEquals(0, FuzzyMatch.levenshtein("abc", "abc"))
        assertEquals(3, FuzzyMatch.levenshtein("abc", ""))
    }

    @Test
    fun `levenshtein chuẩn hoá kitten-sitting`() {
        assertEquals(1.0 - 3.0 / 7.0, FuzzyMatch.normalizedLevenshtein("kitten", "sitting"), 1e-9)
    }

    @Test
    fun `chuỗi chỉ khác dấu chấm - dấu chấm than đạt ngưỡng`() {
        assertTrue(FuzzyMatch.similarity("Save changes", "Save change") >= 0.92)
        assertTrue(FuzzyMatch.similarity("Settings!", "Settings") >= 0.92)
        assertFalse(FuzzyMatch.similarity("Delete file", "Open settings") >= 0.92)
    }

    // ------------------------------------------------------------------
    // Hàng rào an toàn định dạng
    // ------------------------------------------------------------------

    @Test
    fun `placeholder khác nhau thì không tương thích định dạng`() {
        assertFalse(FuzzyMatch.formatCompatible("Enter %d digits", "Enter %s digits"))
        assertFalse(FuzzyMatch.formatCompatible("Choose %1\$s", "Choose %2\$s"))
        assertTrue(FuzzyMatch.formatCompatible("Choose %1\$s of %2\$d", "Choose %1\$s of %2\$d"))
    }

    @Test
    fun `thẻ XML khác nhau thì không tương thích định dạng`() {
        assertFalse(FuzzyMatch.formatCompatible("<b>Bold</b> text", "Bold text"))
        assertTrue(FuzzyMatch.formatCompatible("<b>Bold</b>", "<b>Bold</b>"))
    }

    @Test
    fun `hồ sơ placeholder giữ cả dạng vị trí`() {
        assertEquals(listOf("%1\$s", "%2\$d"), FuzzyMatch.placeholderProfile("A %1\$s B %2\$d"))
        assertEquals(listOf("<b>", "</b>"), FuzzyMatch.tagProfile("<b>x</b>"))
    }

    // ------------------------------------------------------------------
    // Tra mờ trên bộ nhớ dịch
    // ------------------------------------------------------------------

    @Test
    fun `lookupFuzzy trả bản dịch của chuỗi gần giống`() {
        val tm = TranslationMemory(VolatileMemoryStore())
        tm.remember("en", "vi", "Save changes", "Lưu thay đổi")
        assertEquals("Lưu thay đổi", tm.lookupFuzzy("en", "vi", "Save change"))
        assertEquals("Lưu thay đổi", tm.lookupFuzzy("en", "vi", "Save changes!"))
    }

    @Test
    fun `exact thắng trước khớp mờ`() {
        val tm = TranslationMemory(VolatileMemoryStore())
        tm.remember("en", "vi", "Save changes", "Lưu thay đổi")
        tm.remember("en", "vi", "Save change", "Lưu thay đổi lại")
        assertEquals("Lưu thay đổi lại", tm.lookupFuzzy("en", "vi", "Save change"))
    }

    @Test
    fun `placeholder khác nhau không được khớp mờ`() {
        val tm = TranslationMemory(VolatileMemoryStore())
        tm.remember("en", "vi", "Enter %d digits", "Nhập %d chữ số")
        assertNull(tm.lookupFuzzy("en", "vi", "Enter %s digits"))
    }

    @Test
    fun `chuỗi quá ngắn không khớp mờ`() {
        val tm = TranslationMemory(VolatileMemoryStore())
        tm.remember("en", "vi", "OK", "Đồng ý")
        assertNull(tm.lookupFuzzy("en", "vi", "OK?"))
    }

    @Test
    fun `cặp ngôn ngữ khác không được khớp mờ chéo`() {
        val tm = TranslationMemory(VolatileMemoryStore())
        tm.remember("en", "vi", "Save changes", "Lưu thay đổi")
        assertNull(tm.lookupFuzzy("en", "ja", "Save change"))
    }

    @Test
    fun `ký tự đầu khác nhau bị lọc sớm`() {
        val tm = TranslationMemory(VolatileMemoryStore())
        tm.remember("en", "vi", "Delete file", "Xóa tệp")
        assertNull(tm.lookupFuzzy("en", "vi", "Insert file"))
    }

    @Test
    fun `candidates trả đúng cặp ngôn ngữ và bản gốc`() {
        val tm = TranslationMemory(VolatileMemoryStore())
        tm.remember("en", "vi", "Save changes", "Lưu thay đổi")
        tm.remember("en", "ja", "Save changes", "thay đổi để lưu")
        val vi = tm.candidates("en", "vi", 100)
        assertEquals(1, vi.size)
        assertEquals("Save changes", vi[0].second)
    }

    // ------------------------------------------------------------------
    // Tích hợp chuỗi nhà cung cấp: memory -> memory-fuzzy -> AI
    // ------------------------------------------------------------------

    @Test
    fun `khớp mờ chặn AI và thống kê đánh dấu memory-fuzzy`() = runBlocking {
        val tm = TranslationMemory(VolatileMemoryStore())
        tm.remember("en", "vi", "Save changes", "Lưu thay đổi")
        val ai = CountingAi(table = emptyMap())
        val chain = ProviderChain(
            "en", "vi",
            listOf(
                ProviderChain.TAG_MEMORY to MemoryBackedTranslator(tm, "en", "vi"),
                ProviderChain.TAG_FUZZY to FuzzyMemoryTranslator(tm, "en", "vi"),
                "mlkit" to ai
            ),
            memory = tm
        )
        TranslateStats.reset()
        assertEquals("Lưu thay đổi", chain.translate("Save change"))
        assertEquals(0, ai.calls)
        assertEquals(mapOf("memory-fuzzy" to 1), TranslateStats.snapshot())
        // ProviderChain ghi ngược — lượt sau thành exact hit của "memory"
        assertEquals("Lưu thay đổi", tm.lookup("en", "vi", "Save change"))
    }

    @Test
    fun `khớp mờ bỏ lỡ thì rơi về AI như bình thường`() = runBlocking {
        val tm = TranslationMemory(VolatileMemoryStore())
        tm.remember("en", "vi", "Something unrelated", "Chuyện không liên quan")
        val ai = CountingAi(table = mapOf("Completely different" to "Hoàn toàn khác"))
        val chain = ProviderChain(
            "en", "vi",
            listOf(
                ProviderChain.TAG_MEMORY to MemoryBackedTranslator(tm, "en", "vi"),
                ProviderChain.TAG_FUZZY to FuzzyMemoryTranslator(tm, "en", "vi"),
                "mlkit" to ai
            ),
            memory = tm
        )
        TranslateStats.reset()
        assertEquals("Hoàn toàn khác", chain.translate("Completely different"))
        assertEquals(1, ai.calls)
        assertEquals(mapOf("mlkit" to 1), TranslateStats.snapshot())
    }
}
