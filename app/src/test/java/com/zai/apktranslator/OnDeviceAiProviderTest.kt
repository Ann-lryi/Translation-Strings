package com.zai.apktranslator

import com.zai.apktranslator.store.OnlineSettings
import com.zai.apktranslator.store.TranslationMemory
import com.zai.apktranslator.store.VolatileMemoryStore
import com.zai.apktranslator.translate.LlmEngine
import com.zai.apktranslator.translate.OnDeviceAiEnginePool
import com.zai.apktranslator.translate.OnDeviceAiProvider
import com.zai.apktranslator.translate.ProviderChain
import com.zai.apktranslator.translate.TextTranslator
import com.zai.apktranslator.translate.lingvaResponse
import com.zai.apktranslator.translate.onDeviceTranslatePrompt
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * v3.0.0 — Kiểm chứng NHÀ CUNG CẤP AI TRÊN THIẾT BẠI (Google AI Edge):
 * điều kiện khởi động (file mô hình + Android 12+), làm sạch đầu ra LLM,
 * echo mềm không đếm lỗi, suy giam 3 lỗi liên tiếp, bể chia sẻ engine
 * (refcount), và vị trí lớp mới trong chuỗi chuẩn (giữa ML Kit và Lingva).
 *
 * Chạy trên JVM KHÔNG cần MediaPipe thật: engine được fake qua giao diện
 * [LlmEngine] — đúng thiết kế tách tầng của OnDeviceAi.kt.
 */
class OnDeviceAiProviderTest {

    /** Engine giả: ghi lại prompt đã gửi, trả câu trả lời định trước hoặc ném. */
    private class FakeEngine : LlmEngine {
        val prompts = mutableListOf<String>()
        var calls = 0
        var closed = false
        var fail = false
        val answers = ArrayDeque<String>()

        override suspend fun generate(prompt: String): String {
            calls++
            prompts.add(prompt)
            if (fail) throw java.io.IOException("engine chết")
            return answers.removeFirstOrNull() ?: "OK"
        }

        override fun close() {
            closed = true
        }
    }

    /** ML Kit giả chết ngay (không ăn timeout 12s của ML Kit thật trên JVM). */
    private class DeadMlKit : TextTranslator {
        override val sourceLang: String get() = "en"
        override suspend fun translate(text: String): String? = null
        override fun close() {}
    }

    private fun tempModel(): File = File.createTempFile("gemma3", ".task").apply {
        writeText("fake-model-bytes")
        deleteOnExit()
    }

    @After
    fun cleanup() {
        OnDeviceAiEnginePool.resetForTest()
    }

    // ------------------------------------------------------------------
    // Điều kiện khởi động — không đủ điều kiện thì KHÔNG đụng engine
    // ------------------------------------------------------------------

    @Test
    fun `thiếu mô hình hoặc máy không đủ điều kiện — engine không được tạo`() = runBlocking {
        var created = 0
        // Đường dẫn rỗng
        assertNull(OnDeviceAiProvider("", "en", "vi") { created++; FakeEngine() }.translate("Hello"))
        // File không tồn tại (mô hình đã bị xóa khỏi bộ nhớ app)
        assertNull(
            OnDeviceAiProvider("/khong-ton-tai/model.task", "en", "vi") { created++; FakeEngine() }
                .translate("Hello")
        )
        // Máy < Android 12 — factory null (nguồn tự ẩn)
        assertNull(OnDeviceAiProvider("", "en", "vi", null).translate("Hello"))
        assertEquals(0, created)
        Unit
    }

    // ------------------------------------------------------------------
    // Prompt + làm sạch đầu ra — cùng quy tắc placeholder/thẻ với prompt cloud
    // ------------------------------------------------------------------

    @Test
    fun `prompt giữ quy tắc placeholder và đầu ra được làm sạch`() = runBlocking {
        val engine = FakeEngine()
        engine.answers.add("```\nXin chào thế giới\n```")
        engine.answers.add("\"  Xin chào  " + "\"")
        val provider = OnDeviceAiProvider(tempModel().absolutePath, "en", "vi") { engine }

        // Lần 1: đầu ra bọc fence ``` — bị bỏ
        assertEquals("Xin chào thế giới", provider.translate("Hello world"))
        // Lần 2: đầu ra bọc quote + khoảng trắng hai đầu — bị bỏ, trim gọn
        assertEquals("Xin chào", provider.translate("Hello"))

        val prompt = engine.prompts[0]
        assertTrue("Phải giữ nguyên quy tắc placeholder", prompt.contains("%1\$s"))
        assertTrue("Phải có tên ngôn ngữ nguồn", prompt.contains("English"))
        assertTrue("Phải có tên ngôn ngữ đích", prompt.contains("Vietnamese"))
        assertTrue("Văn bản phải được bọc <text></text>", prompt.contains("<text>Hello world</text>"))
        assertTrue("Phải dặn giữ thẻ XML/HTML", prompt.contains("<b>"))
        Unit
    }

    // ------------------------------------------------------------------
    // Echo = thất bại mềm (không đếm lỗi suy giam — có thể là tên riêng)
    // ------------------------------------------------------------------

    @Test
    fun `echo trả null mềm — không bị suy giam chặn các câu sau`() = runBlocking {
        val engine = FakeEngine()
        engine.answers.add("Hello")  // trả y hệt bản gốc (echo)
        engine.answers.add("World")  // câu thứ 2 cũng echo
        val provider = OnDeviceAiProvider(tempModel().absolutePath, "en", "vi") { engine }

        assertNull(provider.translate("Hello"))
        assertEquals(1, engine.calls)
        assertNull(provider.translate("World")) // vẫn được thử lại bình thường
        assertEquals(2, engine.calls)
        Unit
    }

    // ------------------------------------------------------------------
    // Suy giam: engine lỗi liên tiếp 3 lần thì bỏ qua nguồn cho lượt dịch
    // ------------------------------------------------------------------

    @Test
    fun `engine lỗi liên tiếp 3 lần — nguồn bị suy giam không gọi nữa`() = runBlocking {
        val engine = FakeEngine()
        engine.fail = true
        val provider = OnDeviceAiProvider(tempModel().absolutePath, "en", "vi") { engine }

        repeat(3) { assertNull(provider.translate("Hello")) }
        assertEquals(3, engine.calls)
        assertNull(provider.translate("Hello")) // breaker chặn — không tốn thêm
        assertEquals(3, engine.calls)
        Unit
    }

    // ------------------------------------------------------------------
    // Bể chia sẻ engine: cùng đường dẫn dùng chung, refcount đúng
    // ------------------------------------------------------------------

    @Test
    fun `bể engine chia sẻ theo đường dẫn — đóng đúng lúc về 0 tham chiếu`() {
        val engine = FakeEngine()
        OnDeviceAiEnginePool.createEngine = { _, _ -> engine }
        try {
            val path = "/fake/gemma3.task"
            val first = OnDeviceAiEnginePool.acquire(null, path)
            val second = OnDeviceAiEnginePool.acquire(null, path)
            assertTrue("Cùng đường dẫn phải dùng chung 1 engine", first === second)
            assertEquals(0, engine.calls) // acquire KHÔNG gọi generate nào

            OnDeviceAiEnginePool.release(path)
            assertTrue("Còn 1 tham chiếu — chưa được đóng", !engine.closed)
            OnDeviceAiEnginePool.release(path)
            assertTrue("Hết tham chiếu — engine phải được đóng", engine.closed)

            // Nhả khi không giữ gì — no-op an toàn, không ném
            OnDeviceAiEnginePool.release("/khong-acquire/model.task")
        } finally {
            OnDeviceAiEnginePool.createEngine =
                { ctx, path -> com.zai.apktranslator.translate.MediaPipeLlmEngine(requireNotNull(ctx), path) }
        }
        Unit
    }

    // ------------------------------------------------------------------
    // v3.0.0 phần C 2/2 — HỢP ĐỒNG WIRING (điều call site thật dựa vào):
    // translate chiếm engine từ bể, chain.close() nhả lại, lượt dịch sau
    // (sweep) nạp lại bình thường — không rò refcount, không dùng engine chết
    // ------------------------------------------------------------------

    @Test
    fun `chain đóng thì nhả engine về bể — lượt dịch sau nạp lại bình thường`() = runBlocking {
        val engine1 = FakeEngine()
        engine1.answers.add("Hủy từ Gemma")
        var created = 0
        OnDeviceAiEnginePool.createEngine = { _, _ -> created++; engine1 }
        try {
            val settings = OnlineSettings(
                onlineEnabled = false,
                lingvaHost = "",
                aiEndpoint = "", aiApiKey = "", aiModel = "",
                onDeviceEnabled = true,
                onDeviceModelPath = tempModel().absolutePath
            )
            val memory = TranslationMemory(VolatileMemoryStore())
            // ĐÚNG hình dạng factory mà call site thật truyền vào —
            // onDeviceEngineFactory(context) bọc OnDeviceAiEnginePool.acquire
            val factory: (String) -> LlmEngine = { path -> OnDeviceAiEnginePool.acquire(null, path) }

            // Lượt chính (mô phỏng 6 worker): chain chiếm engine, đóng thì nhả
            val chain1 = ProviderChain.standardOnline(
                memory, "en", "vi", DeadMlKit(), settings, OkHttpClient(), factory
            )
            assertEquals("Hủy từ Gemma", chain1.translate("Cancel"))
            assertEquals("Engine nạp đúng MỘT lần cho chuỗi", 1, created)
            assertFalse("Chain chưa đóng — engine phải còn giữ", engine1.closed)
            chain1.close()
            assertTrue("Chain đóng — refcount về 0, engine phải được giải phóng", engine1.closed)

            // Lượt 2 (mô phỏng sweep sau lượt chính): nạp LẠI engine mới,
            // KHÔNG tái dùng engine đã đóng — dịch vẫn ra kết quả đúng.
            // Văn bản nguồn KHÁC để không bị bộ nhớ (đã ghi kết quả lượt 1)
            // phục vụ trước khi tới engine
            val engine2 = FakeEngine()
            engine2.answers.add("Thử lại từ Gemma lần 2")
            OnDeviceAiEnginePool.createEngine = { _, _ -> created++; engine2 }
            val chain2 = ProviderChain.standardOnline(
                memory, "en", "vi", DeadMlKit(), settings, OkHttpClient(), factory
            )
            assertEquals("Thử lại từ Gemma lần 2", chain2.translate("Retry"))
            assertEquals("Engine phải được nạp lại từ đầu", 2, created)
            chain2.close()
            assertTrue(engine2.closed)
            assertEquals(2, created)
        } finally {
            OnDeviceAiEnginePool.createEngine =
                { ctx, path -> com.zai.apktranslator.translate.MediaPipeLlmEngine(requireNotNull(ctx), path) }
        }
        Unit
    }

    // ------------------------------------------------------------------
    // Vị trí trong chuỗi chuẩn: SAU ML Kit, TRƯỚC Lingva
    // ------------------------------------------------------------------

    @Test
    fun `chuỗi chuẩn ưu tiên on-device trước Lingva khi đã bật`() = runBlocking {
        val server = MockWebServer()
        server.enqueue(MockResponse().setBody(lingvaResponse("Hủy từ Lingva")))
        server.start()
        try {
            val model = tempModel()
            val engine = FakeEngine()
            engine.answers.add("Hủy từ Gemma")
            val settings = OnlineSettings(
                onlineEnabled = true,
                lingvaHost = server.hostName + ":" + server.port,
                aiEndpoint = "", aiApiKey = "", aiModel = "",
                onDeviceEnabled = true,
                onDeviceModelPath = model.absolutePath
            )
            val chain = ProviderChain.standardOnline(
                TranslationMemory(VolatileMemoryStore()), "en", "vi",
                DeadMlKit(), settings, OkHttpClient()
            ) { engine }

            assertEquals("Hủy từ Gemma", chain.translate("Cancel"))
            assertEquals(1, engine.calls)
            assertEquals("Lingva phải KHÔNG được gọi — on-device thắng trước", 0, server.requestCount)
        } finally {
            server.shutdown()
        }
        Unit
    }

    @Test
    fun `tắt nguồn on-device hoặc máy cũ — chuỗi bỏ qua lớp này`() = runBlocking {
        val server = MockWebServer()
        server.enqueue(MockResponse().setBody(lingvaResponse("Hủy từ Lingva")))
        server.enqueue(MockResponse().setBody(lingvaResponse("Hủy từ Lingva")))
        server.start()
        // LingvaProvider nhận host có scheme http:// để gọi MockWebServer
        // (server test là HTTP thuần, không TLS)
        val lingvaTestHost = "http://" + server.hostName + ":" + server.port
        try {
            val model = tempModel()
            val engine = FakeEngine()

            // (1) Bật nhưng máy < Android 12 (factory null) — on-device tự ẩn
            val settingsOldDevice = OnlineSettings(
                onlineEnabled = true,
                lingvaHost = lingvaTestHost,
                aiEndpoint = "", aiApiKey = "", aiModel = "",
                onDeviceEnabled = true,
                onDeviceModelPath = model.absolutePath
            )
            val chainOld = ProviderChain.standardOnline(
                TranslationMemory(VolatileMemoryStore()), "en", "vi",
                DeadMlKit(), settingsOldDevice, OkHttpClient(),
                onDeviceEngineFactory = null
            )
            assertEquals("Hủy từ Lingva", chainOld.translate("Cancel"))
            assertEquals("Engine không được tạo trên máy cũ", 0, engine.calls)
            assertEquals(1, server.requestCount)

            // (2) Có mô hình nhưng người dùng tắt nguồn — on-device không xuất hiện
            val settingsOff = OnlineSettings(
                onlineEnabled = true,
                lingvaHost = lingvaTestHost,
                aiEndpoint = "", aiApiKey = "", aiModel = "",
                onDeviceEnabled = false,
                onDeviceModelPath = model.absolutePath
            )
            val chainOff = ProviderChain.standardOnline(
                TranslationMemory(VolatileMemoryStore()), "en", "vi",
                DeadMlKit(), settingsOff, OkHttpClient()
            ) { engine }
            assertEquals("Hủy từ Lingva", chainOff.translate("Cancel"))
            assertEquals(0, engine.calls)
            assertEquals(2, server.requestCount)
        } finally {
            server.shutdown()
        }
        Unit
    }

    // ------------------------------------------------------------------
    // Prompt builder thuần — dùng chung cho mọi cặp ngôn ngữ
    // ------------------------------------------------------------------

    @Test
    fun `prompt builder đúng tên ngôn ngữ đặc biệt zh`() {
        val prompt = onDeviceTranslatePrompt("取消", "zh", "vi")
        assertTrue(prompt.contains("Simplified Chinese"))
        assertTrue(prompt.contains("Vietnamese"))
        assertTrue(prompt.contains("<text>取消</text>"))
    }
}
