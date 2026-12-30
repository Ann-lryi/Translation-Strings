package com.zai.apktranslator

import com.zai.apktranslator.translate.ChatCompletionRequest
import com.zai.apktranslator.translate.LingvaProvider
import com.zai.apktranslator.translate.OpenAiCompatibleProvider
import com.zai.apktranslator.translate.chatCompletionResponse
import com.zai.apktranslator.translate.isRetryableError
import com.zai.apktranslator.translate.lingvaCode
import com.zai.apktranslator.translate.lingvaResponse
import com.zai.apktranslator.translate.onlineJson
import kotlinx.coroutines.test.runTest
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.net.SocketTimeoutException

/**
 * v2.4.0 — Test nhà cung cấp dịch ONLINE trên JVM với MockWebServer:
 * KHÔNG cần internet trong CI (nguyên tắc test deterministic của app).
 * Phủ: URL đúng, parse JSON, echo/rỗng, lỗi HTTP, suy giam sau 3 lỗi liên
 * tiếp, chuẩn hoá endpoint OpenAI, header Bearer, làm sạch đầu ra LLM.
 * v2.5.0 — + retry/backoff: lỗi tạm thời (429/5xx/timeout) được thử lại,
 * lỗi vĩnh viễn (401/404/JSON hỏng) không thử lại.
 */
class OnlineProvidersTest {

    private lateinit var server: MockWebServer
    private val client = OkHttpClient()

    @Before
    fun setUp() {
        server = MockWebServer()
        server.start()
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    // ------------------------------------------------------------------
    // Lingva
    // ------------------------------------------------------------------

    @Test
    fun `lingva dịch thành công và giữ đúng đường dẫn`() = runTest {
        server.enqueue(
            MockResponse().setResponseCode(200)
                .setBody(lingvaResponse(translation = "Xin chào"))
        )
        val provider = LingvaProvider(
            host = "http://" + server.hostName + ":" + server.port,
            sourceLang = "en",
            targetLang = "vi",
            client = client
        )
        val out = provider.translate("Hello")
        assertEquals("Xin chào", out)
        val recorded = server.takeRequest()
        assertTrue(recorded.path!!.contains("/api/v1/en/vi/"))
        assertTrue(recorded.path!!.endsWith("/Hello"))
    }

    @Test
    fun `lingva mã ngôn ngữ Trung được ánh xạ đúng`() {
        assertEquals("zh-CN", lingvaCode("zh"))
        assertEquals("zh-TW", lingvaCode("zt"))
        assertEquals("vi", lingvaCode("vi"))
    }

    @Test
    fun `lingva khoảng trắng được encode %20 không phải +`() = runTest {
        server.enqueue(
            MockResponse().setResponseCode(200).setBody(lingvaResponse("Chào bạn"))
        )
        val provider = LingvaProvider(
            host = "http://" + server.hostName + ":" + server.port,
            sourceLang = "en",
            targetLang = "vi",
            client = client
        )
        provider.translate("Hello world")
        val recorded = server.takeRequest()
        assertTrue(recorded.path!!.contains("/Hello%20world"))
    }

    @Test
    fun `lingva lỗi HTTP trả null và không chết pipeline`() = runTest {
        server.enqueue(MockResponse().setResponseCode(500))
        val provider = LingvaProvider(
            host = "http://" + server.hostName + ":" + server.port,
            sourceLang = "en",
            targetLang = "vi",
            client = client,
            maxRetries = 0
        )
        assertNull(provider.translate("Hello"))
        assertEquals(1, server.requestCount)
    }

    @Test
    fun `lingva echo văn bản gốc coi như thất bại mềm`() = runTest {
        server.enqueue(
            MockResponse().setResponseCode(200).setBody(lingvaResponse("Hello"))
        )
        val provider = LingvaProvider(
            host = "http://" + server.hostName + ":" + server.port,
            sourceLang = "en",
            targetLang = "vi",
            client = client
        )
        assertNull(provider.translate("Hello"))
    }

    @Test
    fun `lingva suy giam sau 3 lỗi liên tiếp — không gọi mạng nữa`() = runTest {
        repeat(3) { server.enqueue(MockResponse().setResponseCode(500)) }
        val provider = LingvaProvider(
            host = "http://" + server.hostName + ":" + server.port,
            sourceLang = "en",
            targetLang = "vi",
            client = client,
            maxRetries = 0
        )
        assertNull(provider.translate("A"))
        assertNull(provider.translate("B"))
        assertNull(provider.translate("C"))
        assertEquals(3, server.requestCount)
        // Lần thứ 4: suy giam chặn ngay, KHÔNG request nào nữa
        assertNull(provider.translate("D"))
        assertEquals(3, server.requestCount)
    }

    // ------------------------------------------------------------------
    // v2.5.0 — Retry + backoff
    // ------------------------------------------------------------------

    @Test
    fun `phân loại lỗi retry đúng — tạm thời thử lại vĩnh viễn không`() {
        assertTrue(isRetryableError(SocketTimeoutException("timeout")))
        assertTrue(isRetryableError(IllegalStateException("HTTP 429")))
        assertTrue(isRetryableError(IllegalStateException("HTTP 503")))
        assertTrue(isRetryableError(IllegalStateException("HTTP 500")))
        assertTrue(isRetryableError(IllegalStateException("HTTP 408")))
        // Lỗi vĩnh viễn — không thử lại
        assertFalse(isRetryableError(IllegalStateException("HTTP 401")))
        assertFalse(isRetryableError(IllegalStateException("HTTP 404")))
        assertFalse(isRetryableError(IllegalStateException("HTTP 400")))
        assertFalse(isRetryableError(kotlinx.serialization.SerializationException("json hỏng")))
    }

    @Test
    fun `lingva 429 rate limit được thử lại và thành công`() = runTest {
        server.enqueue(MockResponse().setResponseCode(429))
        server.enqueue(
            MockResponse().setResponseCode(200).setBody(lingvaResponse("Chào"))
        )
        val provider = LingvaProvider(
            host = "http://" + server.hostName + ":" + server.port,
            sourceLang = "en",
            targetLang = "vi",
            client = client
        )
        assertEquals("Chào", provider.translate("Hello"))
        assertEquals(2, server.requestCount)
    }

    @Test
    fun `openai 5xx hết số lần thử lại mới trả null`() = runTest {
        repeat(3) { server.enqueue(MockResponse().setResponseCode(503)) }
        val provider = OpenAiCompatibleProvider(
            endpoint = server.url("/v1").toString().trimEnd('/'),
            apiKey = "k",
            model = "m",
            sourceLang = "en",
            targetLang = "vi",
            client = client
        )
        assertNull(provider.translate("Hello"))
        // 1 lần gọi gốc + 2 lần retry = 3 request
        assertEquals(3, server.requestCount)
    }

    // ------------------------------------------------------------------
    // OpenAI-compatible
    // ------------------------------------------------------------------

    @Test
    fun `openai dịch thành công và body chuẩn OpenAI`() = runTest {
        server.enqueue(
            MockResponse().setResponseCode(200)
                .setBody(chatCompletionResponse(content = "Chào buổi sáng"))
        )
        val provider = OpenAiCompatibleProvider(
            endpoint = server.url("/v1").toString().trimEnd('/'),
            apiKey = "test-key",
            model = "gpt-4o-mini",
            sourceLang = "en",
            targetLang = "vi",
            client = client
        )
        assertEquals("Chào buổi sáng", provider.translate("Good morning"))
        val recorded = server.takeRequest()
        assertEquals("Bearer test-key", recorded.getHeader("Authorization"))
        val body = onlineJson.decodeFromString<ChatCompletionRequest>(recorded.body.readUtf8())
        assertEquals("gpt-4o-mini", body.model)
        assertEquals(2, body.messages.size)
        assertEquals("system", body.messages[0].role)
        assertEquals("Good morning", body.messages[1].content)
    }

    @Test
    fun `openai endpoint đã đủ chat completions không bị nối đúp`() {
        val provider = OpenAiCompatibleProvider(
            endpoint = "https://api.example.com/v1/chat/completions",
            apiKey = "k",
            model = "m",
            sourceLang = "en",
            targetLang = "vi",
            client = client
        )
        assertEquals(
            "https://api.example.com/v1/chat/completions",
            provider.chatCompletionsUrl()
        )
    }

    @Test
    fun `openai endpoint dạng gốc được nối đuôi đúng`() {
        val provider = OpenAiCompatibleProvider(
            endpoint = "https://api.example.com/v1/",
            apiKey = "k",
            model = "m",
            sourceLang = "en",
            targetLang = "vi",
            client = client
        )
        assertEquals(
            "https://api.example.com/v1/chat/completions",
            provider.chatCompletionsUrl()
        )
    }

    @Test
    fun `openai chưa cấu hình thì bỏ qua im lặng không gọi mạng`() = runTest {
        val provider = OpenAiCompatibleProvider(
            endpoint = "",
            apiKey = "",
            model = "",
            sourceLang = "en",
            targetLang = "vi",
            client = client
        )
        assertNull(provider.translate("Hello"))
        assertEquals(0, server.requestCount)
    }

    @Test
    fun `openai đầu ra bọc quote và fence được làm sạch`() {
        assertEquals(
            "Xin chào",
            OpenAiCompatibleProvider.cleanModelOutput("\"Xin chào\"")
        )
        assertEquals(
            "Xin chào",
            OpenAiCompatibleProvider.cleanModelOutput("```json\n\"Xin chào\"\n```")
        )
        assertEquals("Xin chào", OpenAiCompatibleProvider.cleanModelOutput(" Xin chào "))
    }

    @Test
    fun `openai prompt có lệnh giữ placeholder`() = runTest {
        server.enqueue(
            MockResponse().setResponseCode(200)
                .setBody(chatCompletionResponse(content = "Mở tệp %s"))
        )
        val provider = OpenAiCompatibleProvider(
            endpoint = server.url("/v1").toString().trimEnd('/'),
            apiKey = "k",
            model = "m",
            sourceLang = "en",
            targetLang = "vi",
            client = client
        )
        assertEquals("Mở tệp %s", provider.translate("Open %s"))
        val recorded = server.takeRequest()
        assertTrue(recorded.body.readUtf8().contains("exactly unchanged"))
    }
}
