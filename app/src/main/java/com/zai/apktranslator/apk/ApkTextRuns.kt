package com.zai.apktranslator.apk

/**
 * Tro giup cho XML THUAN trong assets/: tim cac "doan text" nam giua '>' va
 * '<' (noi dung element) va ho tro un-escape/escape entity.
 *
 * Thiet ke theo nguyen tac an toan xuat file (bai hoc OutputGuard v1.8.0):
 * chi THAY DOI noi dung text run, toan bo phan con lai cua tep (attribute,
 * doctype, thu tu tag...) giu nguyen tung byte — tep xuat khong the bi pha
 * cau truc. Tep co comment/CDATA bi loai tu dau (xem ApkScanner).
 */
object ApkTextRuns {

    /**
     * Tra danh sach [start, end) cua moi text run giua '>' va '<' — BAO GOM
     * ca run khoang trang (de chi so idx giua scan va build luon khop).
     */
    fun find(content: String): List<IntArray> {
        val runs = ArrayList<IntArray>()
        var i = 0
        var start = -1
        val n = content.length
        while (i < n) {
            val c = content[i]
            if (start < 0) {
                if (c == '>') start = i + 1
            } else if (c == '<') {
                if (i > start) runs.add(intArrayOf(start, i))
                start = -1
            }
            i++
        }
        return runs
    }

    private val NAMED = mapOf(
        "amp" to "&", "lt" to "<", "gt" to ">", "quot" to "\"", "apos" to "'",
        "nbsp" to "\u00A0"
    )

    private val NUMERIC = Regex("&#(x?)([0-9A-Fa-f]+);")

    fun unescape(raw: String): String {
        if (!raw.contains('&')) return raw
        var out = NAMED.entries.fold(raw) { acc, (name, ch) ->
            acc.replace("&$name;", ch).replace("&$name", ch)
        }
        out = NUMERIC.replace(out) { m ->
            val v = runCatching {
                val s = m.groupValues[2]
                if (m.groupValues[1] == "x") s.toInt(16) else s.toInt(10)
            }.getOrNull() ?: return@m.groupValues[0]
            if (v in 1..0x10FFFF) {
                val ch = v.toChar()
                if (Character.isValidCodePoint(v)) ch.toString() else m.groupValues[0]
            } else m.groupValues[0]
        }
        return out
    }

    fun escape(text: String): String = text
        .replace("&", "&amp;")
        .replace("<", "&lt;")
        .replace(">", "&gt;")
}
