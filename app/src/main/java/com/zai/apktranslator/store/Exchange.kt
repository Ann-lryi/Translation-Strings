package com.zai.apktranslator.store

import android.content.Context
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import com.zai.apktranslator.log.AppLog
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * v2.6.0 — XUẤT/NHẬP BỘ NHỚ DỊCH (TMX + CSV).
 *
 * Bộ nhớ dịch (Translation Memory) là tài sản tích luỹ: bản dịch chuẩn đã
 * chấm cho hàng nghìn chuỗi qua nhiều lượt dịch. Xuất ra TMX (chuẩn trao đổi
 * CAT — dùng được với OmegaT/Trados/memoQ) hoặc CSV (mở bằng bảng tính) để:
 *  - sao lưu trước khi làm thử nghiệm;
 *  - chuyển bản dịch sang thiết bị khác / dự án APK khác;
 *  - sửa hàng loạt bằng bảng tính rồi nhập lại (đè bản trùng).
 *
 * Thiết kế:
 *  - Phần EXPORT/PARSE là logic THUẦN (không android.*) — unit test JVM
 *    khoá chặt trong ExchangeTest (round-trip, entity, quote, header).
 *  - Parse "khoan dung": TMX ngoài thực tế sinh ra từ nhiều công cụ — nhận
 *    khoảng trắng/thuộc tính lộn xộn, unescape entity XML đầy đủ.
 *  - Import ghi qua TranslationMemory.remember — tự sinh khóa hash chuẩn,
 *    tự loại rỗng/"null" (giữ quy ước "không lưu kết quả rác").
 */
object Exchange {

    // ------------------------------------------------------------------
    // TMX 1.4 — chuẩn trao đổi Translation Memory
    // ------------------------------------------------------------------

    /**
     * Xuất danh sách [entries] thành TMX 1.4 hợp lệ cho cặp ngôn ngữ.
     * Dòng rỗng bị bỏ qua; ký tự đặc biệt được escape đầy đủ.
     */
    fun exportTmx(
        sourceLang: String,
        targetLang: String,
        entries: List<MemoryEntry>
    ): String {
        val sb = StringBuilder()
        sb.append("<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n")
        sb.append("<tmx version=\"1.4\">\n")
        sb.append("  <header creationtool=\"ApkTranslator\" creationtoolversion=\"2.6.0\"")
            .append(" datatype=\"plaintext\" segtype=\"sentence\" adminlang=\"vi\"")
            .append(" srclang=\"").append(xmlEscape(sourceLang)).append("\" o-tmf=\"plain\"/>\n")
        sb.append("  <body>\n")
        for (e in entries) {
            if (e.original.isBlank() || e.translation.isBlank()) continue
            sb.append("    <tu>\n")
            sb.append("      <tuv xml:lang=\"").append(xmlEscape(sourceLang))
                .append("\"><seg>").append(xmlEscape(e.original)).append("</seg></tuv>\n")
            sb.append("      <tuv xml:lang=\"").append(xmlEscape(targetLang))
                .append("\"><seg>").append(xmlEscape(e.translation)).append("</seg></tuv>\n")
            sb.append("    </tu>\n")
        }
        sb.append("  </body>\n")
        sb.append("</tmx>\n")
        return sb.toString()
    }

    /**
     * Đọc TMX thành danh sách (bản gốc, bản dịch) của cặp [sourceLang] ->
     * [targetLang]. Chỉ nhận <tu> có ĐỦ cả 2 <tuv> — thiếu một phía bị bỏ qua
     * (không ném, dòng lỗi không được phép chết import cả file).
     * Khớp ngôn ngữ không phân biệt hoa/thường và chấp nhận biến thể vùng
     * (zh-CN khớp zh).
     */
    fun parseTmx(tmx: String, sourceLang: String, targetLang: String): List<Pair<String, String>> {
        val out = ArrayList<Pair<String, String>>()
        for (m in TU_BLOCK.findAll(tmx)) {
            val tu = m.groupValues[1]
            val src = findSeg(tu, sourceLang) ?: continue
            val dst = findSeg(tu, targetLang) ?: continue
            out.add(xmlUnescape(src) to xmlUnescape(dst))
        }
        return out
    }

    private val TU_BLOCK = Regex("<tu(?:\\s[^>]*)?>(.*?)</tu>", RegexOption.DOT_MATCHES_ALL)

    private val TUV_SEG = Regex("<tuv([^>]*)>\\s*<seg>(.*?)</seg>", RegexOption.DOT_MATCHES_ALL)

    private val LANG_ATTR = Regex("xml:lang\\s*=\\s*\"([^\"]+)\"")

    /** Tìm <seg> của <tuv> khớp [lang] trong một khối <tu>. */
    private fun findSeg(tu: String, lang: String): String? {
        for (m in TUV_SEG.findAll(tu)) {
            val attrs = m.groupValues[1]
            val code = LANG_ATTR.find(attrs)?.groupValues?.get(1) ?: continue
            if (code.equals(lang, true) ||
                code.substringBefore('-').equals(lang.substringBefore('-'), true)
            ) {
                return m.groupValues[2]
            }
        }
        return null
    }

    // ------------------------------------------------------------------
    // CSV (RFC 4180) — mở được bằng bảng tính
    // ------------------------------------------------------------------

    /** Xuất CSV có dòng tiêu đề "source,target" — quote đúng RFC 4180. */
    fun exportCsv(entries: List<MemoryEntry>): String {
        val sb = StringBuilder("source,target\r\n")
        for (e in entries) {
            if (e.original.isBlank() || e.translation.isBlank()) continue
            sb.append(csvField(e.original)).append(',')
                .append(csvField(e.translation)).append("\r\n")
        }
        return sb.toString()
    }

    /** Đọc CSV thành danh sách (bản gốc, bản dịch); bỏ tiêu đề và dòng thiếu cột. */
    fun parseCsv(csv: String): List<Pair<String, String>> {
        val rows = parseCsvRows(csv)
        val out = ArrayList<Pair<String, String>>()
        for ((i, row) in rows.withIndex()) {
            if (i == 0 && row.size >= 2 && row[0].trim().equals("source", true)) continue
            if (row.size < 2) continue
            out.add(row[0] to row[1])
        }
        return out
    }

    /** Trích field: có phẩy/quote/xuống dòng thì bọc quote và nhân đôi quote trong. */
    internal fun csvField(s: String): String {
        val needsQuote = s.any { it == ',' || it == '"' || it == '\n' || it == '\r' }
        if (!needsQuote) return s
        return "\"" + s.replace("\"", "\"\"") + "\""
    }

    /**
     * Bộ tách dòng CSV theo RFC 4180 (state machine): dấu phẩy trong quote
     * không chia cột, quote lồng \"\" là dấu quote thật, CRLF/CR/LF đều là
     * kết thúc dòng.
     */
    internal fun parseCsvRows(csv: String): List<List<String>> {
        val rows = ArrayList<List<String>>()
        val row = ArrayList<String>()
        val cell = StringBuilder()
        var inQuotes = false
        var i = 0
        while (i < csv.length) {
            val c = csv[i]
            when {
                inQuotes -> {
                    if (c == '"') {
                        if (i + 1 < csv.length && csv[i + 1] == '"') {
                            cell.append('"'); i++
                        } else {
                            inQuotes = false
                        }
                    } else {
                        cell.append(c)
                    }
                }
                c == '"' -> inQuotes = true
                c == ',' -> {
                    row.add(cell.toString()); cell.setLength(0)
                }
                c == '\n' -> {
                    row.add(cell.toString()); cell.setLength(0)
                    rows.add(row.toList()); row.clear()
                }
                c == '\r' -> { /* LF lo kết thúc dòng */ }
                else -> cell.append(c)
            }
            i++
        }
        if (cell.isNotEmpty() || row.isNotEmpty()) {
            row.add(cell.toString())
            rows.add(row.toList())
        }
        return rows
    }

    // ------------------------------------------------------------------
    // XML escape/unescape dùng chung
    // ------------------------------------------------------------------

    internal fun xmlEscape(s: String): String = s
        .replace("&", "&amp;")
        .replace("<", "&lt;")
        .replace(">", "&gt;")
        .replace("\"", "&quot;")
        .replace("'", "&apos;")

    /** Unescape đầy đủ: entity named + số thập phân + số hex (&#x1A;). */
    internal fun xmlUnescape(s: String): String {
        var out = s
        if (out.contains('&')) {
            out = out
                .replace(Regex("&#x([0-9a-fA-F]+);")) {
                    m -> m.groupValues[1].toInt(16).toChar().toString()
                }
                .replace(Regex("&#(\\d+);")) {
                    m -> m.groupValues[1].toInt().toChar().toString()
                }
                .replace("&lt;", "<")
                .replace("&gt;", ">")
                .replace("&quot;", "\"")
                .replace("&apos;", "'")
                .replace("&amp;", "&")
        }
        return out
    }

    // ------------------------------------------------------------------
    // Helpers Android (ghi file + query tên file SAF) — KHÔNG test JVM
    // ------------------------------------------------------------------

    /** Tên file xuất: tm_en-vi_20261231_130500.tmx. */
    fun exportFileName(base: String, source: String, target: String, ext: String): String {
        val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
        return base + "_" + source + "-" + target + "_" + stamp + "." + ext
    }

    /**
     * Ghi nội dung vào thư mục riêng của app (translation_memory/) rồi copy
     * vào Download/ApkTranslator qua MediaStore (Android 10+, không cần
     * quyền). Trả về đường dẫn file cục bộ (luôn tồn tại kể cả khi copy
     * Download thất bại).
     */
    fun writeToDownloads(
        context: Context,
        fileName: String,
        content: String,
        mime: String
    ): String {
        val dir = File(
            context.getExternalFilesDir(null) ?: context.filesDir,
            "translation_memory"
        ).apply { mkdirs() }
        val file = File(dir, fileName)
        file.writeText(content)
        if (Build.VERSION.SDK_INT >= 29) {
            runCatching {
                val values = android.content.ContentValues().apply {
                    put(MediaStore.MediaColumns.DISPLAY_NAME, fileName)
                    put(MediaStore.MediaColumns.MIME_TYPE, mime)
                    put(MediaStore.MediaColumns.RELATIVE_PATH, "Download/ApkTranslator")
                }
                val resolver = context.contentResolver
                val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                    ?: return@runCatching
                resolver.openOutputStream(uri)?.use { out ->
                    out.write(content.toByteArray(Charsets.UTF_8))
                }
            }.onFailure {
                AppLog.e("Exchange", "Copy vào Download/ thất bại: " + fileName, it)
            }
        }
        return file.absolutePath
    }

    /** Tên file hiển thị từ SAF Uri (để đoán .tmx/.csv); null nếu không đọc được. */
    fun displayName(context: Context, uri: Uri): String? {
        return runCatching {
            context.contentResolver.query(
                uri,
                arrayOf(MediaStore.MediaColumns.DISPLAY_NAME),
                null, null, null
            )?.use { cursor ->
                if (cursor.moveToFirst()) cursor.getString(0) else null
            } ?: uri.lastPathSegment
        }.getOrNull()
    }
}
