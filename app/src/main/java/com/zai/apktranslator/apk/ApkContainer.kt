package com.zai.apktranslator.apk

import com.zai.apktranslator.log.AppLog
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

/**
 * v2.3.0 — HỖ TRỢ APK CONTAINER (tính năng 5): XAPK / APKS / APKM / split
 * APK (thư mục nhiều file .apk đóng gói thành zip).
 *
 * Cấu trúc phổ biến:
 *  - XAPK (APKPure): zip gồm base.apk + các split config (config.arm64_v8a.apk,
 *    config.xxhdpi.apk...) + manifest.json + icon.png;
 *  - APKS (BundleTool): zip gồm splits/base.apk, splits/config.*.apk + toc.pb;
 *  - APKM (APKMirror): tương tự XAPK.
 *
 * Chiến lược an toàn: chỉ DỊCH file base (file duy nhất chứa resources.arsc
 * + manifest), các split giữ nguyên byte — sau khi dịch, đóng gói lại container
 * GIỮ NGUYÊN thứ tự entry và chỉ thay đúng entry base. Kết quả cài được bằng
 * trình cài split (SAI, MT Manager, APKPure Installer...).
 */
object ApkContainer {

    /** Một file .apk nằm trong container. */
    data class ApkEntry(val name: String, val size: Long)

    sealed class Result {
        /** File APK thường — xử lý trực tiếp như trước. */
        data class Plain(val file: File) : Result()

        /** Zip chứa nhiều APK; [baseName] là entry cần dịch. */
        data class Container(
            val file: File,
            val entries: List<ApkEntry>,
            val baseName: String
        ) : Result()
    }

    fun inspect(file: File): Result {
        val fromZip = runCatching { ZipFile(file).use { zf -> inspectZip(zf, file) } }.getOrNull()
        return fromZip ?: Result.Plain(file)
    }

    private fun inspectZip(zf: ZipFile, source: File): Result {
        val apkEntries = ArrayList<ApkEntry>()
        val entries = zf.entries()
        while (entries.hasMoreElements()) {
            val e = entries.nextElement() as ZipEntry
            if (!e.isDirectory && e.name.endsWith(".apk")) {
                apkEntries.add(ApkEntry(e.name, e.size))
            }
        }
        if (apkEntries.isEmpty()) return Result.Plain(source)

        val baseName = findBase(zf, apkEntries)
            ?: apkEntries.first().name // không xác định được — lấy entry đầu
        // AppLog bọc runCatching: trên JVM test android.util.Log không có —
        // LOG KHÔNG BAO GIỜ được làm chết logic container
        runCatching { AppLog.i("Container", "APK container: " + apkEntries.size + " file, base=" + baseName) }
        return Result.Container(source, apkEntries, baseName)
    }

    /**
     * Tìm file base: ưu tiên entry có tên kết thúc "/base.apk" hoặc đúng
     * "base.apk"; nếu không có thì tìm entry .apk nào chứa resources.arsc
     * (peek từng entry bằng ZipInputStream — đọc nhẹ phần đầu).
     */
    private fun findBase(zf: ZipFile, apkEntries: List<ApkEntry>): String? {
        apkEntries.firstOrNull {
            it.name == "base.apk" || it.name.endsWith("/base.apk")
        }?.let { return it.name }

        for (entry in apkEntries) {
            val e = zf.getEntry(entry.name) ?: continue
            val containsArsc = zf.getInputStream(e).use { stream ->
                val zis = ZipInputStream(stream)
                var found = false
                while (true) {
                    val item = zis.nextEntry ?: break
                    if (item.name == "resources.arsc") {
                        found = true
                        break
                    }
                }
                found
            }
            if (containsArsc) return entry.name
        }
        return null
    }

    /**
     * Giải nén file base ra [outDir] để chạy pipeline dịch như APK thường.
     * Trả về file base đã giải nén (tên base_input.apk).
     */
    fun extractBase(container: Result.Container, outDir: File): File {
        val out = File(outDir, "base_input.apk")
        ZipFile(container.file).use { zf ->
            val e = zf.getEntry(container.baseName)
                ?: throw IllegalStateException("Khong tim thay base trong container: " + container.baseName)
            zf.getInputStream(e).use { input ->
                out.outputStream().use { output -> input.copyTo(output) }
            }
        }
        runCatching { AppLog.i("Container", "Đã giải nén base: " + container.baseName + " (" + out.length() + " byte)") }
        return out
    }

    /**
     * Đóng gói lại container: copy TOÀN BỘ entry gốc theo đúng thứ tự,
     * CHỈ THAY entry base bằng [newBaseFile] (giữ method nén của entry gốc).
     * Các split/manifest/icon giữ nguyên byte → cài đặt được như bản gốc.
     */
    fun repack(container: Result.Container, newBaseFile: File, outFile: File) {
        ZipFile(container.file).use { zf ->
            ZipOutputStream(outFile.outputStream().buffered()).use { zos ->
                val entries = zf.entries()
                while (entries.hasMoreElements()) {
                    val e = entries.nextElement() as ZipEntry
                    if (e.isDirectory) {
                        zos.putNextEntry(ZipEntry(e.name))
                        zos.closeEntry()
                        continue
                    }
                    val out = ZipEntry(e.name)
                    out.method = e.method
                    if (e.method == ZipEntry.STORED) {
                        // STORED phải khai báo size/crc chính xác
                        if (e.name == container.baseName) {
                            val bytes = newBaseFile.readBytes()
                            out.size = bytes.size.toLong()
                            out.compressedSize = bytes.size.toLong()
                            out.crc = crc32(bytes)
                            zos.putNextEntry(out)
                            zos.write(bytes)
                            zos.closeEntry()
                        } else {
                            out.size = e.size
                            out.compressedSize = e.compressedSize
                            out.crc = e.crc
                            zos.putNextEntry(out)
                            zf.getInputStream(e).use { input -> input.copyTo(zos) }
                            zos.closeEntry()
                        }
                    } else {
                        zos.putNextEntry(out)
                        if (e.name == container.baseName) {
                            newBaseFile.inputStream().use { input -> input.copyTo(zos) }
                        } else {
                            zf.getInputStream(e).use { input -> input.copyTo(zos) }
                        }
                        zos.closeEntry()
                    }
                }
            }
        }
        runCatching {
            AppLog.i(
                "Container",
                "Đóng gói lại container: " + outFile.name + " (" + outFile.length() +
                    " byte, base=" + container.baseName + " đã dịch, split giữ nguyên)"
            )
        }
    }

    /** Tên output cho container: giữ đuôi gốc, thêm "_dich" trước đuôi. */
    fun outputName(displayName: String): String {
        val dot = displayName.lastIndexOf('.')
        val stem = if (dot > 0) displayName.substring(0, dot) else displayName
        val ext = if (dot > 0) displayName.substring(dot + 1) else "xapk"
        return "${stem}_dich.$ext"
    }

    private fun crc32(bytes: ByteArray): Long {
        val crc = java.util.zip.CRC32()
        crc.update(bytes)
        return crc.value
    }
}

/**
 * v2.3.0 — BACKUP APK GỐC (tính năng 15): giữ an toàn bản APK/container
 * NGUYÊN trước khi dịch — luôn có thể quay lại (khôi phục bằng MT Manager
 * hoặc cài trực tiếp file backup).
 *
 * Lưu ở filesDir/backup/ với tên "<tên-file>_goc_<thời-gian>.apk"; giữ tối đa
 * [KEEP] bản mới nhất cho mỗi file, tự xóa bản cũ hơn.
 */
object ApkBackup {

    private const val KEEP = 3

    fun backupDir(context: android.content.Context): File =
        File(context.filesDir, "backup").apply { mkdirs() }

    /**
     * Backup bản gốc. Trả về file backup (null nếu lỗi — không bao giờ làm
     * chết pipeline vì backup).
     */
    fun backup(context: android.content.Context, source: File, displayName: String): File? {
        return runCatching {
            val dir = backupDir(context)
            val dot = displayName.lastIndexOf('.')
            val stem = if (dot > 0) displayName.substring(0, dot) else displayName
            val ext = if (dot > 0) displayName.substring(dot) else ".apk"
            val stamp = java.text.SimpleDateFormat("yyyyMMdd_HHmmss", java.util.Locale.ROOT)
                .format(java.util.Date())
            val dest = File(dir, "${stem}_goc_$stamp$ext")
            source.copyTo(dest, overwrite = false)
            runCatching {
                AppLog.i("Backup", "Đã lưu bản gốc an toàn: " + dest.name +
                        " (" + dest.length() + " byte) — có thể khôi phục bất kỳ lúc nào")
            }

            // Giữ tối đa KEEP bản cho cùng prefix "<stem>_goc_"
            val sameStem = dir.listFiles { f -> f.name.startsWith("${stem}_goc_") }
                ?.sortedByDescending { it.lastModified() } ?: emptyList()
            for (old in sameStem.drop(KEEP)) {
                runCatching {
                    old.delete()
                    AppLog.i("Backup", "Xóa backup cũ: " + old.name)
                }
            }
            dest
        }.onFailure {
            runCatching { AppLog.e("Backup", "Backup bản gốc thất bại (không ảnh hưởng lượt dịch)", it) }
        }.getOrNull()
    }

    /** Danh sách backup hiện có (mới nhất trước) — dùng cho khôi phục. */
    fun listAll(context: android.content.Context): List<File> =
        backupDir(context).listFiles()?.sortedByDescending { it.lastModified() } ?: emptyList()
}
