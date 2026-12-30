package com.zai.apktranslator

import com.zai.apktranslator.update.UpdateChecker
import com.zai.apktranslator.update.UpdateResult
import kotlinx.coroutines.test.runTest
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * v2.5.0 — Test UpdateChecker trên JVM với MockWebServer: KHÔNG cần internet
 * trong CI (nguyên tắc test deterministic của app).
 * Phủ: so sánh semver (2.10.0 > 2.9.9), URL API + header chuẩn GitHub,
 * bản mới/cũ/nháp, lỗi HTTP 403 rate limit -> Unavailable không chết app.
 */
class UpdateCheckerTest {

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
    // So sánh phiên bản (pure)
    // ------------------------------------------------------------------

    @Test
    fun `so sánh phiên bản đúng thứ tự semver`() {
        assertTrue(UpdateChecker.compareVersions("2.6.0", "2.5.0") > 0)
        assertTrue(UpdateChecker.compareVersions("2.10.0", "2.9.9") > 0)
        assertTrue(UpdateChecker.compareVersions("2.5.0", "2.5.0") == 0)
        assertTrue(UpdateChecker.compareVersions("2.5", "2.5.0") == 0)
        assertTrue(UpdateChecker.compareVersions("2.4.9", "2.5.0") < 0)
    }

    // ------------------------------------------------------------------
    // check() qua MockWebServer
    // ------------------------------------------------------------------

    @Test
    fun `có bản mới thì trả NewVersion kèm URL tải về`() = runTest {
        server.enqueue(
            MockResponse().setResponseCode(200).setBody(
                """
                {"tag_name":"v2.6.0",
                 "html_url":"https://github.com/Ann-lryi/Translation-strings/releases/tag/v2.6.0",
                 "draft":false,"prerelease":false,
                 "body":"Batch AI + glossary"}
                """.trimIndent()
            )
        )
        val checker = UpdateChecker(
            client = client,
            apiBase = server.url("/").toString().trimEnd('/')
        )
        val result = checker.check("2.5.0")
        assertTrue(result is UpdateResult.NewVersion)
        val info = result as UpdateResult.NewVersion
        assertEquals("2.6.0", info.latestVersion)
        assertEquals(
            "https://github.com/Ann-lryi/Translation-strings/releases/tag/v2.6.0",
            info.downloadUrl
        )
        assertEquals("Batch AI + glossary", info.notes)
        val recorded = server.takeRequest()
        assertTrue(
            recorded.path!!.endsWith("/repos/Ann-lryi/Translation-strings/releases/latest")
        )
        assertEquals("application/vnd.github+json", recorded.getHeader("Accept"))
    }

    @Test
    fun `cùng hoặc cũ hơn phiên bản thì UpToDate`() = runTest {
        server.enqueue(
            MockResponse().setResponseCode(200)
                .setBody("""{"tag_name":"v2.5.0","html_url":"https://github.com/x"}""")
        )
        val checker = UpdateChecker(
            client = client,
            apiBase = server.url("/").toString().trimEnd('/')
        )
        assertEquals(UpdateResult.UpToDate, checker.check("2.5.0"))
    }

    @Test
    fun `release nháp hoặc sơ khai bị bỏ qua`() = runTest {
        server.enqueue(
            MockResponse().setResponseCode(200)
                .setBody("""{"tag_name":"v9.9.9","draft":true,"prerelease":false}""")
        )
        val checker = UpdateChecker(
            client = client,
            apiBase = server.url("/").toString().trimEnd('/')
        )
        assertEquals(UpdateResult.UpToDate, checker.check("2.5.0"))
    }

    @Test
    fun `lỗi HTTP 403 rate limit trả Unavailable không chết app`() = runTest {
        server.enqueue(MockResponse().setResponseCode(403))
        val checker = UpdateChecker(
            client = client,
            apiBase = server.url("/").toString().trimEnd('/')
        )
        assertEquals(UpdateResult.Unavailable, checker.check("2.5.0"))
        assertEquals(1, server.requestCount)
    }
}
