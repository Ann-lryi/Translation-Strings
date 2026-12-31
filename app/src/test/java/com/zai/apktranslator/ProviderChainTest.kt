package com.zai.apktranslator

import com.zai.apktranslator.store.TranslationMemory
import com.zai.apktranslator.store.VolatileMemoryStore
import com.zai.apktranslator.translate.MemoryBackedTranslator
import com.zai.apktranslator.translate.OpenAiCompatibleProvider
import com.zai.apktranslator.translate.ProviderChain
import com.zai.apktranslator.translate.TranslateStats
import com.zai.apktranslator.translate.chatCompletionResponse
import com.zai.apktranslator.translate.onlineJson
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.encodeToString
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * v2.3.0 — Kiểm chứng chuỗi nhà cung cấp (Provider Chain, tính năng 9):
 * thứ tự fallback đúng, thống kê theo nguồn đúng, ghi ngược vào bộ nhớ dịch,
 * lỗi của một nhà cung cấp không làm chết pipeline.
 * v2.6.0 — + translateBatch: bộ nhớ phục vụ trước, AI chỉ nhận phần thiếu
 * (mảng JSON) rồi ghi ngược; AI hỏng thì trả phần bộ nhớ, không ném.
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

    // ------------------------------------------------------------------
    // v2.6.0 — translateBatch (gom batch AI: bộ nhớ -> khớp mờ -> AI mảng JSON)
    // ------------------------------------------------------------------

    @Test
    fun `translateBatch bộ nhớ phục vụ trước AI chỉ nhận phần thiếu và ghi ngược`() = runBlocking {
        val server = MockWebServer()
        server.start()
        server.enqueue(
            MockResponse().setResponseCode(200)
                .setBody(chatCompletionResponse(onlineJson.encodeToString(listOf("Chào bạn", "Tạm biệt"))))
        )
        try {
            val tm = TranslationMemory(VolatileMemoryStore())
            tm.remember("en", "vi", "Cancel", "Hủy")
            val ai = OpenAiCompatibleProvider(
                endpoint = "http://" + server.hostName + ":" + server.port,
                apiKey = "k", model = "m",
                sourceLang = "en", targetLang = "vi",
                client = OkHttpClient(), maxRetries = 0
            )
            val chain = ProviderChain(
                "en", "vi",
                listOf("memory" to MemoryBackedTranslator(tm, "en", "vi"), "ai" to ai),
                memory = tm
            )
            TranslateStats.reset()
            val out = chain.translateBatch(listOf("Cancel", "Hello", "Goodbye"), batchSize = 10)
            assertEquals("Hủy", out["Cancel"])
            assertEquals("Chào bạn", out["Hello"])
            assertEquals("Tạm biệt", out["Goodbye"])
            assertEquals(mapOf("memory" to 1, "ai" to 2), TranslateStats.snapshot())
            // AI nhận ĐÚNG 2 chuỗi thiếu — chuỗi đã có trong bộ nhớ không bị gửi
            val body = onlineJson.decodeFromString<com.zai.apktranslator.translate.ChatCompletionRequest>(
                server.takeRequest().body.readUtf8()
            )
            assertEquals("[\"Hello\",\"Goodbye\"]", body.messages[1].content)
            assertEquals(1, server.requestCount)
            // Ghi ngược bộ nhớ: lượt lẻ sau phục vụ NGAY, không cần AI
            TranslateStats.reset()
            assertEquals("Chào bạn", chain.translate("Hello"))
            assertEquals(mapOf("memory" to 1), TranslateStats.snapshot())
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun `translateBatch AI hỏng trả phần bộ nhớ không ném exception`() = runBlocking {
        val server = MockWebServer()
        server.start()
        server.enqueue(MockResponse().setResponseCode(401))
        try {
            val tm = TranslationMemory(VolatileMemoryStore())
            tm.remember("en", "vi", "Cancel", "Hủy")
            val ai = OpenAiCompatibleProvider(
                endpoint = "http://" + server.hostName + ":" + server.port,
                apiKey = "k", model = "m",
                sourceLang = "en", targetLang = "vi",
                client = OkHttpClient(), maxRetries = 0
            )
            val chain = ProviderChain(
                "en", "vi",
                listOf("memory" to MemoryBackedTranslator(tm, "en", "vi"), "ai" to ai),
                memory = tm
            )
            TranslateStats.reset()
            val out = chain.translateBatch(listOf("Cancel", "Hello"))
            assertEquals("Hủy", out["Cancel"])
            assertNull(out["Hello"])
            assertEquals(mapOf("memory" to 1), TranslateStats.snapshot())
        } finally {
            server.shutdown()
        }
    }
}
