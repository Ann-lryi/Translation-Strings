package com.zai.apktranslator.core

/**
 * Thay the THAN cac don vi da dich vao raw text goc (duyet tu cuoi ve dau
 * de cac vi tri khong bi doi lech).
 *
 * Tach khoi Exporter de test duoc tren JVM: Exporter import android.*,
 * con ham ghep nay la thuan Kotlin — vong "doc -> ghep lai = tep goc" duoc
 * khoa bang EndToEndTest.
 *
 * v1.8.0 — cong an toan OutputGuard: moi ban dich duoc kiem tra TRUOC khi
 * ghep; don vi vi pham (entity hong, mat na sot, ky tu dieu khien, dau nhay
 * tho che do AAPT...) duoc ROI VE BAN GOC thay vi xuat noi dung pha tep.
 * Sau khi ghep, CA TEP duoc kiem tra cau truc — hong thi roi ve tep goc.
 * Nho vay tep xuat khong the lam cong cu dong goi (NP Manager...) bao
 * SAVE_TARGET_MISSING vi noi dung.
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
            val safe = if (OutputGuard.unitErrors(v, u.originalBody, u.escapeMode).isEmpty()) {
                v
            } else {
                OutputGuard.noteRejected()
                u.originalBody
            }
            repl.add(Triple(u.bodyStart, u.bodyEnd, safe))
        }
        if (repl.isEmpty()) return raw
        repl.sortByDescending { it.first }
        val sb = StringBuilder(raw)
        for (r in repl) sb.replace(r.first, r.second, r.third)
        val out = sb.toString()
        if (OutputGuard.documentErrors(out, raw).isNotEmpty()) {
            OutputGuard.noteDocumentFallback()
            return raw
        }
        return out
    }
}
