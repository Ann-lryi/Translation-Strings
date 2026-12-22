package com.zai.apktranslator.core

/**
 * Thay the THAN cac don vi da dich vao raw text goc (duyet tu cuoi ve dau
 * de cac vi tri khong bi doi lech).
 *
 * Tach khoi Exporter de test duoc tren JVM: Exporter import android.*,
 * con ham ghep nay la thuan Kotlin — vong "doc -> ghep lai = tep goc" duoc
 * khoa bang EndToEndTest.
 */
object ResSplicer {

    /**
     * [translations] khoa = u.checkpointKey, gia tri = than moi se thay the
     * vao giua bodyStart..bodyEnd cua moi don vi. Moi thu ben ngoai than tag
     * (comment, thu tu thuoc tinh, khoang trang, chuoi chua dich...) giu
     * nguyen tung byte.
     */
    fun splice(raw: String, units: List<TranslatableUnit>, translations: Map<String, String>): String {
        val repl = ArrayList<Triple<Int, Int, String>>()
        for (u in units) {
            val v = translations[u.checkpointKey] ?: continue
            if (u.bodyStart < 0 || u.bodyEnd > raw.length || u.bodyStart > u.bodyEnd) continue
            repl.add(Triple(u.bodyStart, u.bodyEnd, v))
        }
        if (repl.isEmpty()) return raw
        repl.sortByDescending { it.first }
        val sb = StringBuilder(raw)
        for (r in repl) sb.replace(r.first, r.second, r.third)
        return sb.toString()
    }
}
