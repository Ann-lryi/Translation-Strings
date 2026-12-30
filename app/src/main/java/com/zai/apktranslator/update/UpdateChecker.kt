package com.zai.apktranslator.update

import com.zai.apktranslator.translate.onlineHttpClient
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import okhttp3.Request

/**
 * v2.5.0 — KIỂM TRA BẢN CẬP NHẬT qua GitHub Releases API.
 *
 * App là file APK tải trực tiếp từ GitHub (không qua Play Store) nên không
 * có cơ chế tự cập nhật của hệ thống. UpdateChecker hỏi GitHub "release
 * mới nhất là gì?", so sánh với versionName đang chạy (đọc qua
 * PackageManager — không cần BuildConfig) rồi trả về UI:
 *
 *  - [UpdateResult.NewVersion]  — có bản mới: UI mở dialog kèm ghi chú
 *    phát hành + nút "Tải bản mới" mở trang Release bằng trình duyệt;
 *  - [UpdateResult.UpToDate]    — đang dùng bản mới nhất;
 *  - [UpdateResult.Unavailable] — lỗi mạng / HTTP lỗi / rate limit (GitHub
 *    API ẩn danh giới hạn 60 lần/giờ/IP) — im lặng, không làm phiền.
 *
 * Chỉ ĐỌC một endpoint công khai, không cần token, không gửi dữ liệu gì
 * của người dùng. Nguyên tắc "không bao giờ chặn" của app: mọi lỗi đều
 * trả về [UpdateResult.Unavailable], không ném exception ra ngoài.
 *
 * Unit test JVM dùng MockWebServer — KHÔNG cần internet trong CI
 * (app/src/test/.../UpdateCheckerTest.kt).
 */

/** Kết quả kiểm tra cập nhật — UI xử lý từng nhánh riêng. */
sealed interface UpdateResult {
    /** Có bản mới: versionName + trang phát hành + ghi chú release. */
    data class NewVersion(
        val latestVersion: String,
        val downloadUrl: String,
        val notes: String
    ) : UpdateResult

    /** Đang dùng bản mới nhất (hoặc release nháp/sơ khai — bỏ qua an toàn). */
    data object UpToDate : UpdateResult

    /** Không kiểm tra được: lỗi mạng, HTTP lỗi, JSON lạ. */
    data object Unavailable : UpdateResult
}

@Serializable
internal data class GithubRelease(
    @SerialName("tag_name") val tagName: String = "",
    @SerialName("html_url") val htmlUrl: String = "",
    @SerialName("draft") val draft: Boolean = false,
    @SerialName("prerelease") val preRelease: Boolean = false,
    @SerialName("body") val notes: String? = null
)

class UpdateChecker(
    private val client: OkHttpClient = onlineHttpClient(),
    private val repo: String = DEFAULT_REPO,
    private val apiBase: String = DEFAULT_API_BASE
) {

    private val json = Json { ignoreUnknownKeys = true }

    /**
     * Hỏi GitHub release mới nhất rồi so với [currentVersion] (dạng "2.5.0").
     * Không bao giờ ném exception — lỗi trả [UpdateResult.Unavailable].
     */
    suspend fun check(currentVersion: String): UpdateResult = withContext(Dispatchers.IO) {
        runCatching {
            val request = Request.Builder()
                .url("$apiBase/repos/$repo/releases/latest")
                .header("Accept", "application/vnd.github+json")
                .build()
            client.newCall(request).execute().use { response ->
                check(response.isSuccessful) { "HTTP ${response.code}" }
                val raw = response.body?.string() ?: error("Thân phản hồi rỗng")
                val release = json.decodeFromString<GithubRelease>(raw)
                // /releases/latest vốn không trả nháp/sơ khai — kiểm vẫn giữ
                // để phòng API đổi hành vi
                if (release.draft || release.preRelease) return@use UpdateResult.UpToDate
                val latest = release.tagName.trim().removePrefix("v").trim()
                if (latest.isBlank()) return@use UpdateResult.Unavailable
                if (compareVersions(latest, currentVersion) <= 0) {
                    return@use UpdateResult.UpToDate
                }
                UpdateResult.NewVersion(
                    latestVersion = latest,
                    downloadUrl = release.htmlUrl.ifBlank {
                        "https://github.com/$repo/releases/latest"
                    },
                    notes = release.notes ?: ""
                )
            }
        }.getOrDefault(UpdateResult.Unavailable)
    }

    companion object {
        const val DEFAULT_REPO = "Ann-lryi/Translation-strings"
        const val DEFAULT_API_BASE = "https://api.github.com"

        /**
         * So sánh 2 chuỗi phiên bản dạng semver lỏng ("2.5.0", "2.10.1").
         * Trả >0 nếu [a] mới hơn [b], <0 nếu cũ hơn, 0 nếu ngang.
         * Phần thiếu coi như 0: "2.5" == "2.5.0" — 2.10.0 > 2.9.9.
         */
        internal fun compareVersions(a: String, b: String): Int {
            val pa = a.split('.').map { it.trim().toIntOrNull() ?: 0 }
            val pb = b.split('.').map { it.trim().toIntOrNull() ?: 0 }
            for (i in 0 until maxOf(pa.size, pb.size)) {
                val va = pa.getOrElse(i) { 0 }
                val vb = pb.getOrElse(i) { 0 }
                if (va != vb) return va.compareTo(vb)
            }
            return 0
        }
    }
}
