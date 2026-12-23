package com.zai.apktranslator.core

import java.util.concurrent.atomic.AtomicInteger

/**
 * Cong an toan XUAT FILE (v1.8.0) — chuan bi cho cac cong cu dong goi lai
 * (NP Manager, MT Manager, apktool, aapt2...).
 *
 * Bai hoc tu file that string_origin.xml / string_dich.xml: tep dich
 * well-formed, du 9306 chuoi, dung thu tu — nhung van bao
 * "java.io.IOException: SAVE_TARGET_MISSING" khi dong goi lai, vi chi CAN
 * mot don vi co noi dung lech quy uoc thi cong cu dong goi da co the bi rang
 * trong buoc tai nhap arsc. Nho vay:
 *  - MOI ban dich duoc kiem tra truoc khi ghep vao tep xuat;
 *  - don vi vi pham duoc ROI VE BAN GOC thay vi pha tep (ban goc theo dinh
 *    nghia da dong goi duoc tu truoc);
 *  - ca tep bi kiem tra cau truc: so <string>/<item>/<plurals> phai bang
 *    tep goc, khong thi xuat lai nguyen tep goc (khong bao gio xuat tep hong).
 *
 * Thuan Kotlin (khong import android.*) de test duoc tren JVM.
 */
object OutputGuard {

    // '&' khong khoi dong mot entity hop le (ca chuoi entity kep &amp;amp;
    // deu duoc coi la hop le) = dau & tho do may dich sinh ra — pha XML khi
    // dong goi neu khong bi chan (D15 chi escape trong doan; day la luoi cuoi).
    private val BARE_AMP = Regex(
        "&(?!(?:amp;|lt;|gt;|quot;|apos;)+|#[0-9]{1,7};|#[xX][0-9a-fA-F]{1,6};|[a-zA-Z][\\w.\\-]{1,30};)"
    )

    // '<' theo sau boi khoang trang/chu so/=/cuoi doan = ky tu tho ro rang
    // (cac the hop le nhu <b>, </b>, <xliff:g...>, <![CDATA[ khong bi danh dau)
    private val RAW_LT = Regex("<(?=[\\s\\d=]|$)")

    // Artifac do tach sai chuoi entity kep: &amp;amp; bi che thanh &amp; amp;
    // (loi that te xuat hien trong file dich cua nguoi dung)
    private val ENTITY_ARTIFACT = Regex(
        "&amp;\\s+amp;|&lt;\\s+lt;|&gt;\\s+gt;|&quot;\\s+quot;|&apos;\\s+apos;"
    )

    // Ky tu vung Private Use Area = mat na/sentinel chua duoc khoi phuc
    private val PUA = Regex("[\uE000-\uF8FF]")

    // Mat na con sot trong ban dich ({0} / [#3]) — khong duoc xuat
    private val MASK_BRACE = Regex("\\{\\s*\\d{1,2}\\s*\\}")
    private val MASK_BRACKET = Regex("\\[\\s*#\\s*\\d{1,2}\\s*\\]")

    private val rejected = AtomicInteger(0)
    private val docFallbacks = AtomicInteger(0)

    /** So don vi da bi ve ban goc o lan splice gan nhat (get-and-reset). */
    fun takeRejected(): Int = rejected.getAndSet(0)

    /** So tep da bi ve nguyen goc o lan splice gan nhat (get-and-reset). */
    fun takeDocumentFallbacks(): Int = docFallbacks.getAndSet(0)

    fun noteRejected() {
        rejected.incrementAndGet()
    }

    fun noteDocumentFallback() {
        docFallbacks.incrementAndGet()
    }

    private fun hasUnescapedQuote(s: String, q: Char): Boolean {
        var i = 0
        while (i < s.length) {
            if (s[i] == '\\') { i += 2; continue }
            if (s[i] == q) return true
            i++
        }
        return false
    }

    /**
     * Loi cua 1 than don vi; tra ve rong = dat chuan de dong goi.
     * [original] la than goc — dung lam moc so sanh de tranh false positive
     * (tep goc van co dau nhay tho, chuoi {0} co san... thi khong la loi).
     */
    fun unitErrors(body: String, original: String, mode: EscapeMode): List<String> {
        val errs = ArrayList<String>()
        if (body.isEmpty() && original.isNotEmpty()) errs.add("EMPTY_BODY")
        if (BARE_AMP.containsMatchIn(body)) errs.add("RAW_AMPERSAND")
        if (RAW_LT.containsMatchIn(body)) errs.add("RAW_LESS_THAN")
        if (ENTITY_ARTIFACT.containsMatchIn(body)) errs.add("ENTITY_ARTIFACT")
        for (c in body) {
            if (c.code < 0x20 && c != '\n' && c != '\t' && c != '\r') {
                errs.add("CONTROL_CHAR")
                break
            }
        }
        if (PUA.containsMatchIn(body)) errs.add("SENTINEL_LEAK")
        if ((MASK_BRACE.containsMatchIn(body) && !MASK_BRACE.containsMatchIn(original)) ||
            (MASK_BRACKET.containsMatchIn(body) && !MASK_BRACKET.containsMatchIn(original))
        ) {
            errs.add("MASK_LEAK")
        }
        // Che do AAPT: dau nhay tho moi la loi (aapt se bao loi hoac xoa dau
        // nhay). Che do PLAIN: dau nhay RAW la quy uoc cua tep — khong danh dau.
        if (mode == EscapeMode.AAPT && QuoteWrapper.split(body) == null) {
            if (hasUnescapedQuote(body, '\'') && !hasUnescapedQuote(original, '\'')) {
                errs.add("APOSTROPHE_UNESCAPED")
            }
            if (hasUnescapedQuote(body, '"') && !hasUnescapedQuote(original, '"')) {
                errs.add("QUOTE_UNESCAPED")
            }
        }
        return errs
    }

    /** Cac mau cau truc phai giu nguyen so luong giua tep goc va tep xuat. */
    private val STRUCT = listOf(
        "<string", "</string>", "<string-array", "</string-array>",
        "<plurals", "</plurals>", "<item", "</item>", "</resources>"
    )

    private fun String.countOf(pat: String): Int {
        if (pat.isEmpty()) return 0
        var n = 0
        var i = indexOf(pat)
        while (i >= 0) {
            n++
            i = indexOf(pat, i + pat.length)
        }
        return n
    }

    /**
     * Kiem tra CA TEP sau khi ghep: so the cau truc phai bang tep goc.
 * Hong thi tep xuat se bao loi khi dong goi — caller phai roi ve tep goc.
     */
    fun documentErrors(spliced: String, original: String): List<String> {
        val errs = ArrayList<String>()
        for (pat in STRUCT) {
            if (spliced.countOf(pat) != original.countOf(pat)) {
                errs.add("STRUCT_CHANGED:$pat")
            }
        }
        return errs
    }
}
