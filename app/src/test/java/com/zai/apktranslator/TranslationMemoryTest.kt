package com.zai.apktranslator

import com.zai.apktranslator.store.TranslationMemory
import com.zai.apktranslator.store.VolatileMemoryStore
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * v2.3.0 — Kiểm chứng bộ nhớ dịch (Translation Memory, tính năng 2+10):
 * khóa phụ thuộc nội dung + cặp ngôn ngữ; tái sử dụng chính xác giữa các
 * lượt dịch; không bao giờ lưu kết quả rác.
 */
class TranslationMemoryTest {

    @Test
    fun `remember rồi lookup trả đúng bản dịch`() {
        val tm = TranslationMemory(VolatileMemoryStore())
        tm.remember("en", "vi", "Settings", "Cài đặt")
        assertEquals("Cài đặt", tm.lookup("en", "vi", "Settings"))
        assertEquals(1, tm.size())
    }

    @Test
    fun `cặp ngôn ngữ khác không được tái sử dụng bản dịch cũ`() {
        val tm = TranslationMemory(VolatileMemoryStore())
        tm.remember("en", "vi", "Settings", "Cài đặt")
        // Đổi ngôn ngữ đích -> phải tra không thấy (không trả nhầm tiếng Việt)
        assertNull(tm.lookup("en", "ja", "Settings"))
        // Đổi ngôn ngữ nguồn -> cũng không thấy
        assertNull(tm.lookup("zh", "vi", "Settings"))
    }

    @Test
    fun `văn bản khác nhau có khóa khác nhau`() {
        val tm = TranslationMemory(VolatileMemoryStore())
        val k1 = tm.translationKey("en", "vi", "Settings")
        val k2 = tm.translationKey("en", "vi", "Settings ")
        assertNotEquals(k1, k2)
        assertTrue(k1.startsWith("tm|en>vi|"))
        assertEquals(64, k1.substringAfterLast('|').length)
    }

    @Test
    fun `sha256 ổn định và hex viết thường`() {
        // Kiểm tra tính chất thay vì cố định giá trị cứng
        val h = TranslationMemory.sha256Hex("Settings")
        assertEquals(64, h.length)
        assertTrue(h.all { it in "0123456789abcdef" })
        // Cùng văn bản -> cùng hash (ổn định giữa các lần chạy)
        assertEquals(TranslationMemory.sha256Hex("Cancel"), TranslationMemory.sha256Hex("Cancel"))
    }

    @Test
    fun `không lưu kết quả rác (rỗng hoặc null chuỗi)`() {
        val tm = TranslationMemory(VolatileMemoryStore())
        tm.remember("en", "vi", "OK", "")
        tm.remember("en", "vi", "OK", "null")
        tm.remember("en", "vi", "", "Cái gì đó")
        assertEquals(0, tm.size())
        assertNull(tm.lookup("en", "vi", "OK"))
    }

    @Test
    fun `ghi đè bản dịch mới hơn (người dùng sửa tay)`() {
        val tm = TranslationMemory(VolatileMemoryStore())
        tm.remember("en", "vi", "Cancel", "Hủy bỏ")
        tm.remember("en", "vi", "Cancel", "Hủy")
        assertEquals("Hủy", tm.lookup("en", "vi", "Cancel"))
        assertEquals(1, tm.size())
    }

    @Test
    fun `clear làm trống bộ nhớ`() {
        val tm = TranslationMemory(VolatileMemoryStore())
        tm.remember("en", "vi", "Hello", "Xin chào")
        assertEquals(1, tm.size())
        tm.clear()
        assertEquals(0, tm.size())
        assertNull(tm.lookup("en", "vi", "Hello"))
    }

    @Test
    fun `chuỗi unicode (tiếng Việt, Trung) hoạt động đúng`() {
        val tm = TranslationMemory(VolatileMemoryStore())
        tm.remember("vi", "en", "Xin chào thế giới", "Hello world")
        tm.remember("zh", "vi", "设置", "Cài đặt")
        assertEquals("Hello world", tm.lookup("vi", "en", "Xin chào thế giới"))
        assertEquals("Cài đặt", tm.lookup("zh", "vi", "设置"))
    }
}
