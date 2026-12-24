package com.zai.apktranslator.apk

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import androidx.core.content.FileProvider
import com.zai.apktranslator.log.AppLog
import java.io.File

/**
 * Xu ket qua: luu file APK da dich vao bo nho, tao intent chia se / cai dat.
 *
 * Nguyen tac: khong yeu cau quyen storage. File luon duoc ghi vao thu muc
 * rieng cua app (getExternalFilesDir), sau do copy them vao Download/ qua
 * MediaStore tren Android 10+ (khong can quyen). Chia se / cai dat di qua
 * FileProvider (content://).
 */
object ApkOutput {

    /** Thu muc lam viec cua chuc nang dich APK (cache, co the xoa duoc). */
    fun workDir(context: Context): File =
        File(context.filesDir, "apk_work").apply { mkdirs() }

    /** Thu muc chua ket qua lau dai (khong bi he thong xoa nhu cache). */
    fun resultDir(context: Context): File {
        val base = context.getExternalFilesDir(null) ?: context.filesDir
        return File(base, "translated_apk").apply { mkdirs() }
    }

    /**
     * Copy file ket qua vao Download/ qua MediaStore (Android 10+, khong
     * can quyen). Tra ve Uri neu thanh cong, null neu khong (Android cu /
     * loi bo nho) — khi do file van con o resultDir().
     */
    fun copyToDownloads(context: Context, file: File): Uri? {
        if (Build.VERSION.SDK_INT < 29) return null
        return runCatching {
            val values = android.content.ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME, file.name)
                put(MediaStore.MediaColumns.MIME_TYPE, "application/vnd.android.package-archive")
                put(MediaStore.MediaColumns.RELATIVE_PATH, "Download/ApkTranslator")
            }
            val resolver = context.contentResolver
            val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                ?: return@runCatching null
            resolver.openOutputStream(uri)?.use { out ->
                file.inputStream().use { it.copyTo(out) }
            } ?: return@runCatching null
            uri
        }.onFailure {
            AppLog.e("Output", "Copy vào Download/ thất bại: " + file.name, it)
        }.getOrNull()
    }

    /** Uri de chia se / cai dat file ket qua. */
    fun contentUri(context: Context, file: File): Uri =
        FileProvider.getUriForFile(
            context, context.packageName + ".files", file
        )

    fun shareIntent(context: Context, file: File): Intent {
        val uri = contentUri(context, file)
        return Intent(Intent.ACTION_SEND)
            .setType("application/vnd.android.package-archive")
            .putExtra(Intent.EXTRA_STREAM, uri)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }

    fun installIntent(context: Context, file: File): Intent {
        val uri = contentUri(context, file)
        return Intent(Intent.ACTION_VIEW)
            .setDataAndType(uri, "application/vnd.android.package-archive")
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }

    /** Ten file dau ra: goc_vi.apk (hoac _vi_unsigned neu ky that bai). */
    fun outputName(originalName: String, signed: Boolean): String {
        val base = originalName.removeSuffix(".apk").ifBlank { "app" }
        return if (signed) "${base}_vi.apk" else "${base}_vi_unsigned.apk"
    }
}
