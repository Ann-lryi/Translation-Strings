package com.zai.apktranslator

import com.zai.apktranslator.log.LogFormat
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Test LÕI PHÂN TÍCH LOG (v2.1.1) — khóa hành vi LogFormat.parse/filter/
 * stats dùng bởi LogViewer. Nguyên tắc học từ dự án mã nguồn mở: logic
 * tách khỏi Android framework để chạy được trên JVM và được khóa bằng test
 * trước khi build APK.
 */
class LogFormatTest {

    // Định dạng AppLog ghi: "MM-dd HH:mm:ss.SSS L/TAG: msg"
    private fun line(t: String, lv: Char, tag: String, msg: String) =
        "$t $lv/$tag: $msg\n"

    @Test
    fun `parse - ba mức I W E thành ba mục, đúng trường`() {
        val text = line("12-24 08:00:01.100", 'I', "SESSION", "BẮT ĐẦU PHIÊN — ApkTranslator v2.1.1") +
                line("12-24 08:00:02.200", 'W', "ApkScan", "cảnh báo thử") +
                line("12-24 08:00:03.300", 'E', "ApkWriter", "ghi arsc thất bại")
        val es = LogFormat.parse(text)
        assertEquals(3, es.size)
        assertEquals('I', es[0].level)
        assertEquals("SESSION", es[0].tag)
        assertEquals("BẮT ĐẦU PHIÊN — ApkTranslator v2.1.1", es[0].message)
        assertEquals('W', es[1].level)
        assertEquals("ApkScan", es[1].tag)
        assertEquals('E', es[2].level)
        assertEquals("12-24 08:00:03.300", es[2].time)
        assertNull(es[0].stack)
    }

    @Test
    fun `parse - nhiều dòng stack gắn về mục E đứng trước`() {
        val text = line("12-24 08:00:01.000", 'E', "CRASH", "thread=main: NullPointerException") +
                "java.lang.NullPointerException: boom\n" +
                "\tat com.zai.apktranslator.apk.ApkWriter.write(ApkWriter.kt:42)\n" +
                "\tat com.zai.apktranslator.MainActivity.onCreate(MainActivity.kt:17)\n" +
                line("12-24 08:00:02.000", 'I', "ApkScan", "bắt đầu phiên quét")
        val es = LogFormat.parse(text)
        assertEquals(2, es.size)
        assertEquals("CRASH", es[0].tag)
        val st = es[0].stack
        assertTrue("stack phai co", st != null)
        assertTrue(st!!.startsWith("java.lang.NullPointerException"))
        assertTrue(st.contains("ApkWriter.kt:42"))
        assertTrue(st.contains("MainActivity.kt:17"))
        assertNull(es[1].stack)
    }

    @Test
    fun `parse - dòng rác trước mục đầu bị bỏ qua, không ném ngoại lệ`() {
        val text = "…(bỏ qua phần đầu cũ — bản đầy đủ trong file log)…\n" +
                "\n" +
                line("12-24 09:10:00.000", 'I', "App", "ok")
        val es = LogFormat.parse(text)
        assertEquals(1, es.size)
        assertEquals("App", es[0].tag)
    }

    @Test
    fun `parse - văn bản trống hoặc chỉ dòng trống cho danh sách rỗng`() {
        assertEquals(0, LogFormat.parse("").size)
        assertEquals(0, LogFormat.parse("\n\n  \n").size)
    }

    @Test
    fun `filter - ba muc I giu het, W giu W va E, E chi loi`() {
        val es = LogFormat.parse(
            line("12-24 08:00:01.000", 'I', "A", "1") +
                    line("12-24 08:00:02.000", 'W', "B", "2") +
                    line("12-24 08:00:03.000", 'E', "C", "3") +
                    line("12-24 08:00:04.000", 'E', "CRASH", "4")
        )
        assertEquals(4, LogFormat.filter(es, 'I').size)
        assertEquals(3, LogFormat.filter(es, 'W').size)
        val onlyE = LogFormat.filter(es, 'E')
        assertEquals(2, onlyE.size)
        assertTrue(onlyE.all { it.level == 'E' })
    }

    @Test
    fun `stats - dem dung tong, canh bao, loi`() {
        val es = LogFormat.parse(
            line("12-24 08:00:01.000", 'I', "A", "1") +
                    line("12-24 08:00:02.000", 'I', "A", "2") +
                    line("12-24 08:00:03.000", 'W', "B", "3") +
                    line("12-24 08:00:04.000", 'E', "C", "4")
        )
        val st = LogFormat.stats(es)
        assertEquals(4, st.total)
        assertEquals(1, st.warns)
        assertEquals(1, st.errors)
    }

    @Test
    fun `parse - thông báo chứa dấu hai chấm và ký tự tiếng Việt không bị cắt sai`() {
        val text = line("12-24 10:00:00.123", 'I', "QA", "Kết quả: đã dịch 1.234 chuỗi — ✓ giữ nguyên")
        val es = LogFormat.parse(text)
        assertEquals(1, es.size)
        assertEquals("Kết quả: đã dịch 1.234 chuỗi — ✓ giữ nguyên", es[0].message)
    }

    @Test
    fun `parse - dòng tiếp theo sai định dạng nhưng có mục trước thì gắn làm stack`() {
        val text = line("12-24 10:00:00.000", 'E', "X", "thất bại") +
                "Thông báo lỗi nhiều dòng không phải stack chuẩn\n" +
                "dòng thứ hai"
        val es = LogFormat.parse(text)
        assertEquals(1, es.size)
        val st = es[0].stack
        assertTrue("stack phai co", st != null)
        assertTrue(st!!.contains("Thông báo lỗi nhiều dòng"))
        assertTrue(st.endsWith("dòng thứ hai"))
    }
}
