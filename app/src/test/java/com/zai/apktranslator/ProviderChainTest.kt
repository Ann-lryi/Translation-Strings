package com.zai.apktranslator

import com.zai.apktranslator.store.TranslationMemory
import com.zai.apktranslator.store.VolatileMemoryStore
import com.zai.apktranslator.translate.MemoryBackedTranslator
import com.zai.apktranslator.translate.ProviderChain
import com.zai.apktranslator.translate.TranslateStats
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * v2.3.0 — Kiểm chứng chuỗi nhà cung cấp (Provider Chain, tính năng 9):
 * thứ tự fallback đúng, thống kê theo nguồn đúng, ghi ngược vào bộ nhớ dịch,
 * lỗi của một nhà cung cấp không làm chết pipeline.
 */
class ProviderChainTest {

    private class Fixed(
        override val sourceLang: String = "en",
        private val table: Map<String, String>,
        private val boom: Boolean = false
    ) : com.zai.apktranslator.translate.TextTranslator {
        override suspend fun translate(text: String): String? {
            if (boom) throw IllegalStateException("provider lỗi")
            return table[text]
        }

        override fun close() {}
    }

    /** AI đếm số lần được gọi — kiểm tra bộ nhớ chặn trước AI. */
    private class CountingAi(
        private val table: Map<String, String>
    ) : com.zai.apktranslator.translate.TextTranslator {
        var calls = 0
        override val sourceLang: String get() = "en"

        override suspend fun translate(text: String): String? {
            calls++
            return table[text]
        }

        override fun close() {}
    }

    @Test
    fun `bộ nhớ dịch trả kết quả trước — AI không được gọi`() = runBlocking {
        val tm = TranslationMemory(VolatileMemoryStore())
        tm.remember("en", "vi", "Cancel", "Hủy")
        val ai = CountingAi(table = mapOf("Cancel" to "Bỏ"))
        val chain = ProviderChain(
            "en", "vi",
            listOf("memory" to MemoryBackedTranslator(tm, "en", "vi"), "mlkit" to ai),
            memory = tm
        )
        TranslateStats.reset()
        assertEquals("Hủy", chain.translate("Cancel"))
        assertEquals(0, ai.calls)
        assertEquals(mapOf("memory" to 1), TranslateStats.snapshot())
    }

    @Test
    fun `bộ nhớ trống thì rơi về AI và kết quả được ghi ngược vào bộ nhớ`() = runBlocking {
        val tm = TranslationMemory(VolatileMemoryStore())
        val ai = Fixed(table = mapOf("Cancel" to "Hủy"))
        val chain = ProviderChain(
            "en", "vi",
            listOf(
                "memory" to MemoryBackedTranslator(tm, "en", "vi"),
                "mlkit" to ai
            ),
            memory = tm
        )
        TranslateStats.reset()
        assertEquals("Hủy", chain.translate("Cancel"))
        assertEquals(mapOf("mlkit" to 1), TranslateStats.snapshot())
        // Lượt 2: bộ nhớ phục vụ ngay — AI không được hỏi lại
        TranslateStats.reset()
        assertEquals("Hủy", chain.translate("Cancel"))
        assertEquals(mapOf("memory" to 1), TranslateStats.snapshot())
    }

    @Test
    fun `fallback đúng thứ tự khi nguồn đầu trả null`() = runBlocking {
        val tm = TranslationMemory(VolatileMemoryStore())
        val second = Fixed(table = mapOf("Hi" to "Chào"))
        val chain = ProviderChain(
            "en", "vi",
            listOf(
                "memory" to MemoryBackedTranslator(tm, "en", "vi"),
                "mlkit" to second
            ),
            memory = tm
        )
        TranslateStats.reset()
        assertEquals("Chào", chain.translate("Hi"))
        assertEquals(mapOf("mlkit" to 1), TranslateStats.snapshot())
    }

    @Test
    fun `nhà cung cấp ném exception — chain bỏ qua sang nguồn kế`() = runBlocking {
        val tm = TranslationMemory(VolatileMemoryStore())
        val broken = Fixed(table = emptyMap(), boom = true)
        val healthy = Fixed(table = mapOf("Ok" to "Được"))
        val chain = ProviderChain(
            "en", "vi",
            listOf("mlkit" to broken, "dict" to healthy),
            memory = tm
        )
        TranslateStats.reset()
        assertEquals("Được", chain.translate("Ok"))
        assertEquals(mapOf("dict" to 1), TranslateStats.snapshot())
    }

    @Test
    fun `tất cả nguồn thất bại trả null và đếm miss`() = runBlocking {
        val chain = ProviderChain(
            "en", "vi", listOf("mlkit" to Fixed(table = emptyMap()))
        )
        TranslateStats.reset()
        assertNull(chain.translate("Missing"))
        assertEquals(mapOf("miss" to 1), TranslateStats.snapshot())
    }

    @Test
    fun `kết quả rác (rỗng hoặc null chuỗi) bị bỏ qua`() = runBlocking {
        val junk = Fixed(table = mapOf("A" to "", "B" to "null"))
        val good = Fixed(table = mapOf("A" to "Kết quả", "B" to "Kết quả B"))
        val chain = ProviderChain(
            "en", "vi", listOf("memory" to junk, "mlkit" to good)
        )
        TranslateStats.reset()
        assertEquals("Kết quả", chain.translate("A"))
        assertEquals("Kết quả B", chain.translate("B"))
        assertEquals(mapOf("mlkit" to 2), TranslateStats.snapshot())
    }
}
