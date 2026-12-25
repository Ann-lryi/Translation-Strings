package com.zai.apktranslator.qa

import com.zai.apktranslator.core.QuoteWrapper
import com.zai.apktranslator.core.Scripts
import java.text.Normalizer
import javax.xml.XMLConstants
import javax.xml.parsers.DocumentBuilderFactory
import org.xml.sax.InputSource

/**
 * Cong QA (Phase 4): kiem tra BAT BIEN ky thuat tren ban dich TRUOC khi xuat.
 *
 *  - ERROR  = vi pham bat bien (aapt build loi hoac sai nghia chac chan) ->
 *    TranslationEngine tra null => giu ban goc. Chuoi co the con tieng Anh
 *    nhung tep van build duoc va khong ai bi nham ban dich sai la dung.
 *  - WARN   = dau hieu nghi van (heuristic chua hieu chinh) -> van dung ban
 *    dich nhung ghi vao bao cao \"can soat\" (QaReport -> qa-report.tsv).
 *
 * Cong nam TRONG engine (khong phai Activity): bat ky thay doi ma nao sau
 * nay cung khong the xuat ra ket qua vi pham ma khong bi chan.
 *
 * Chi dung thu vien co san: DOM (javax.xml.parsers) kiem tra XML hop le,
 * java.text.Normalizer kiem tra NFC — khong them phu thuoc moi.
 *
 * v1.8.0:
 *  - [plainMode]: tep quy uoc PLAIN (xuat tho NP Manager/arsc) — dau nhay
 *    RAW la quy uoc cua tep, bo qua kiem tra apostrophe/quote (D18).
 *  - EMOJI_MISMATCH (ERROR): may dich thuong lam mat emoji — file that mat
 *    cac emoji 📅📊📰🧠 trong ban dich. Nay bi chan: giu ban goc.
 *  - NEWLINE_MISMATCH (WARN): so xuong dong RAW giua nguon va dich.
 *
 * v2.2.0: them tham so [targetLang] — UNTRANSLATED chi canh bao khi nguon
 * != dich (dich giua cung ma thi giong nhau la DUNG).
 */
object QaChecks {

    private val PLACEHOLDER = Regex("%(?:\\\\d+\\\\$)?[-+#0,]*\\\\d*(?:\\\\.\\\\d+)?[a-zA-Z]")
    private val PH_WITH_INDEX = Regex("^%(\\\\d+)\\\\$")
    private val TAG = Regex("</?[a-zA-Z][a-zA-Z0-9_:-]*(?:\\\\s[^<>]{0,200})?/?>")
    private val ENTITY = Regex("&[a-zA-Z][\\\\w.\\\\-]{1,30};|&#\\\\d{1,7};|&#[xX][0-9a-fA-F]{1,6};")
    private val ESCAPE = Regex("\\\\\\\\u[0-9a-fA-F]{1,4}|\\\\\\\\[ntr\\\\\\\\ @?]")
    private val URL = Regex("(?:https?://|www\\\\.)[^\\\\s\"'<>\\\\\\\\]+")
    private val EMAIL = Regex("[A-Za-z0-9._+-]+@[A-Za-z0-9-]+(?:\\\\.[A-Za-z0-9-]+)+")
    private val REF = Regex("@[a-zA-Z][\\\\w.:$/-]*")
    private val DIGITS = Regex("\\\\d+")
    private val SPACE_BEFORE_PUNCT = Regex("\\\\s+([,.!?;:…])")

    // v1.8.0: emoji (cap surrogate + khoi ky hieu chung) phai con nguyen
    private val EMOJI = Regex("[\uD83C-\uDBFF][\uDC00-\uDFFF]|[\u2600-\u27BF\u2B00-\u2BFF]")

    // Tu (>= 2 chu cai) lap lai tu 4 lan tro len lien tiep — dau hieu \"may moc\"
    private val REPEAT =
        Regex("(\\\\b\\\\p{L}{2,}\\\\b)(?:[\\\\s\u00A0]+\\\\1\\\\b){3,}", RegexOption.IGNORE_CASE)

    // Entity do nguoi dung dinh nghia (&app_name;...) — DOM JDK khong biet nen
    // thay bang \"_e_\" truoc khi parse chi de kiem tra cu phap.
    private val UNKNOWN_ENTITY_FOR_DOM =
        Regex("&(?!amp;|lt;|gt;|quot;|apos;|#\\\\d+;|#[xX][0-9a-fA-F]+;)[a-zA-Z][\\\\w.\\\\-]{0,30};")

    private class Spec(val index: String?, val conv: String)

    private class PercentScan(val specs: List<Spec>, val doubles: Int, val lones: Int)

    private fun scanPercent(s: String): PercentScan {
        val specs = ArrayList<Spec>()
        var doubles = 0
        var lones = 0
        var i = 0
        while (i < s.length) {
            val c = s[i]
            if (c != '%') { i++; continue }
            if (i + 1 < s.length && s[i + 1] == '%') { doubles++; i += 2; continue }
            val m = PLACEHOLDER.find(s, i)
            if (m != null && m.range.first == i) {
                val v = m.value
                val im = PH_WITH_INDEX.find(v)
                specs.add(Spec(im?.groupValues?.get(1), v.substring(v.length - 1)))
                i = m.range.last + 1
            } else {
                lones++; i++
            }
        }
        return PercentScan(specs, doubles, lones)
    }

    private fun multiset(r: Regex, s: String): List<String> =
        r.findAll(s).map { it.value }.toList().sorted()

    private fun urls(s: String): List<String> = URL.findAll(s).map { it.value }.toList().sorted()

    private fun hasUnescaped(s: String, q: Char): Boolean {
        var i = 0
        while (i < s.length) {
            if (s[i] == '\\\\') { i += 2; continue }
            if (s[i] == q) return true
            i++
        }
        return false
    }

    private fun stripTokens(s: String): String = s
        .replace(TAG, \" \")
        .replace(ENTITY, \" \")
        .replace(ESCAPE, \" \")
        .replace(URL, \" \")
        .replace(EMAIL, \" \")
        .replace(REF, \" \")
        .replace(PLACEHOLDER, \" \")

    private fun foreignScripts(s: String): Set<Scripts.S> {
        val out = HashSet<Scripts.S>()
        for (c in s) {
            if (!c.isLetter()) continue
            val sc = Scripts.of(c)
            if (sc != Scripts.S.OTHER) out.add(sc)
        }
        return out
    }

    private class DocumentBuilderHolder {
        val factory: DocumentBuilderFactory = DocumentBuilderFactory.newInstance()
        val builder: javax.xml.parsers.DocumentBuilder

        init {
            // Khong ket noi ngoai (XXE an toan; chi parse chuoi nho)
            runCatching { factory.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true) }
            runCatching { factory.setFeature(\"http://apache.org/xml/features/disallow-doctype-decl\", true) }
            runCatching { factory.setFeature(\"http://xml.org/sax/features/external-general-entities\", false) }
            runCatching { factory.setFeature(\"http://xml.org/sax/features/external-parameter-entities\", false) }
            builder = factory.newDocumentBuilder()
        }
    }

    private val docBuilder = ThreadLocal<DocumentBuilderHolder>()

    /** Tra ve thong diep loi neu [s] khong phan XML hop le, null neu hop le. */
    private fun xmlError(s: String): String? {
        if ('<' !in s && '&' !in s) return null   // duong tat: van ban thuan luon hop le
        return try {
            val h = docBuilder.get() ?: DocumentBuilderHolder().also { docBuilder.set(it) }
            val body = UNKNOWN_ENTITY_FOR_DOM.replace(s, \"_e_\")
            runCatching { h.builder.reset() }
            h.builder.parse(InputSource(java.io.StringReader(\"<r>$body</r>\")))
            null
        } catch (e: Exception) {
            \"XML không hợp lệ: ${(e.message ?: e.javaClass.simpleName).take(80)}\"
        }
    }

    fun check(
        source: String,
        target: String,
        sourceLang: String = \"en\",
        formatted: Boolean? = null,
        plainMode: Boolean = false,
        // v2.2.0: ngon ngu dich — bao cao UNTRANSLATED chi co y nghia khi
        // nguon != dich. Mac dinh \"vi\" de tuong thich nguoc toan bo call site.
        targetLang: String = \"vi\"
    ): List<Issue> {
        val out = ArrayList<Issue>()
        fun err(code: String, msg: String) { out.add(Issue(Severity.ERROR, code, msg)) }
        fun warn(code: String, msg: String) { out.add(Issue(Severity.WARN, code, msg)) }

        if (target.isBlank() || target.trim() == \"null\") {
            err(\"EMPTY_OR_NULL\", \"Bản dịch rỗng hoặc là chuỗi \\\"null\\\"\")
            return out
        }

        // ---- 1. Placeholder & dau % -------------------------------------------------
        if (formatted != false) {
            val s = scanPercent(source)
            val t = scanPercent(target)
            val sConv = s.specs.map { it.conv }.sorted()
            val tConv = t.specs.map { it.conv }.sorted()
            if (sConv != tConv) {
                err(\"PLACEHOLDER_MISMATCH\", \"Placeholder nguồn ≠ đích (so theo kiểu: s, d…)\")
            } else if (s.specs.isNotEmpty() && s.specs.all { it.index != null }) {
                val a = s.specs.map { \"${it.index}${it.conv}\" }.sorted()
                val b = t.specs.map { \"${it.index}${it.conv}\" }.sorted()
                if (a != b) err(\"PLACEHOLDER_INDEX_MISMATCH\", \"Số vị trí placeholder (%1${'$'}s…) nguồn ≠ đích\")
            }
            val sourceUsesFormat = s.specs.isNotEmpty() || s.doubles > 0
            if (sourceUsesFormat && t.lones > 0) {
                err(\"LONE_PERCENT_IN_FORMAT\", \"Chuỗi định dạng có '%' đơn lẻ (phải là %%)\")
            }
            if (!sourceUsesFormat && t.doubles > s.doubles) {
                err(\"PERCENT_DOUBLED\", \"Nguồn không phải chuỗi định dạng nhưng đích có '%%' (sẽ hiện 2 dấu %)\")
            }
            if (sourceUsesFormat && s.doubles != t.doubles) {
                warn(\"PERCENT_PAIR_MISMATCH\", \"Số cặp %% nguồn ≠ đích\")
            }
        }

        // ---- 2. Token phai con nguyen ----------------------------------------------
        val srcTags = multiset(TAG, source)
        val dstTags = multiset(TAG, target)
        if (srcTags != dstTags) err(\"TAG_MISMATCH\", \"Thẻ HTML/xliff nguồn ≠ đích\")

        val srcEnt = multiset(ENTITY, source)
        val dstEnt = multiset(ENTITY, target)
        val missingEnt = srcEnt.toMutableList().also { l -> dstEnt.forEach { l.remove(it) } }
        if (missingEnt.isNotEmpty()) err(\"ENTITY_MISSING\", \"Thiếu entity so với nguồn\")
        else if (srcEnt != dstEnt) warn(\"ENTITY_ADDED\", \"Đích có thêm entity so với nguồn\")

        if (multiset(ESCAPE, source) != multiset(ESCAPE, target)) {
            err(\"ESCAPE_MISMATCH\", \"Chuỗi escape (${Char(92)}n, ${Char(92)}t, ${Char(92)}uXXXX, ${Char(92)}@...) nguồn ≠ đích\")
        }
        if (urls(source) != urls(target)) err(\"URL_MISMATCH\", \"URL nguồn ≠ đích\")
        if (multiset(EMAIL, source) != multiset(EMAIL, target)) err(\"EMAIL_MISMATCH\", \"Email nguồn ≠ đích\")
        if (multiset(REF, source) != multiset(REF, target)) err(\"REF_MISMATCH\", \"Tham chiếu @... nguồn ≠ đích\")

        // ---- 2b. Emoji phai con nguyen (v1.8.0) -------------------------------------
        if (multiset(EMOJI, source) != multiset(EMOJI, target)) {
            err(\"EMOJI_MISMATCH\", \"Emoji nguồn ≠ đích (máy dịch làm mất emoji)\")
        }

        // ---- 2c. Xuong dong RAW (v1.8.0) ---------------------------------------------
        if (source.count { it == '\\n' } != target.count { it == '\\n' }) {
            warn(\"NEWLINE_MISMATCH\", \"Số xuống dòng nguồn ≠ đích\")
        }

        // ---- 3. Dau nhay chua escape (chi che do AAPT — D18: che do PLAIN
        //         giu dau nhay RAW la DUNG quy uoc cua tep) -------------------------
        if (!plainMode && QuoteWrapper.split(target) == null) {
            if (hasUnescaped(target, '\\'')) err(\"APOSTROPHE_UNESCAPED\", \"Dấu ' chưa escape (aapt báo lỗi)\")
            if (!hasUnescaped(source, '\"') && hasUnescaped(target, '\"')) {
                err(\"QUOTE_UNESCAPED\", \"Dấu \\\" chưa escape (aapt xóa dấu nháy khỏi văn bản)\")
            }
        }

        // ---- 4. XML hop le -------------------------------------------------------------
        xmlError(target)?.let { err(\"XML_INVALID\", it) }

        // ---- 5. Nghi van (heuristic) ----------------------------------------------------
        val srcPlain = stripTokens(source)
        val dstPlain = stripTokens(target)

        val srcScripts = foreignScripts(srcPlain)
        if (srcScripts.isNotEmpty()) {
            val leftover = dstPlain.filter { it.isLetter() && Scripts.of(it) in srcScripts }
            if (leftover.isNotEmpty()) {
                warn(\"RESIDUAL_SOURCE_SCRIPT\", \"Còn ký tự của chữ viết nguồn (Hán, Kana, Hangul, Thái…) trong bản dịch\")
            }
        }
        // v2.2.0: so sanh nguon vs DICH (truoc day cung \"vi\" cung dinh).
        if (sourceLang != targetLang) {
            val a = srcPlain.trim().lowercase()
            val b = dstPlain.trim().lowercase()
            if (a == b && a.count { it.isLetter() } >= 3 && a.split(Regex(\"${Char(92)}s+\")).size >= 2) {
                warn(\"UNTRANSLATED\", \"Bản dịch giống hệt nguồn\")
            }
        }
        if (DIGITS.findAll(srcPlain).map { it.value }.sorted().toList() !=
            DIGITS.findAll(dstPlain).map { it.value }.sorted().toList()
        ) warn(\"DIGITS_MISMATCH\", \"Các số trong nguồn và đích khác nhau\")

        val dstLetters = dstPlain.filter { it.isLetter() }
        if (dstLetters.length >= 3 && dstLetters == dstLetters.uppercase() &&
            source.any { it.isLowerCase() }
        ) warn(\"UNEXPECTED_ALL_CAPS\", \"Bản dịch IN HOA trong khi nguồn không phải IN HOA\")

        val srcLetterCount = srcPlain.count { it.isLetter() }
        if (srcScripts.isEmpty() && srcLetterCount >= 8) {
            val ratio = dstLetters.length.toDouble() / srcLetterCount
            if (ratio > 3.5 || ratio < 0.3) {
                warn(\"LENGTH_RATIO\", \"Tỉ lệ độ dài đích/nguồn bất thường: %.2f\".format(java.util.Locale.ROOT, ratio))
            }
        }
        if (REPEAT.containsMatchIn(target)) warn(\"DEGENERATE_REPEAT\", \"Từ lặp ≥ 4 lần liên tiếp\")
        if (target.contains(\"  \") && !source.contains(\"  \")) warn(\"DOUBLE_SPACE\", \"Có 2 dấu cách liên tiếp\")
        if (SPACE_BEFORE_PUNCT.containsMatchIn(target) && !SPACE_BEFORE_PUNCT.containsMatchIn(source)) {
            warn(\"SPACE_BEFORE_PUNCT\", \"Có dấu cách trước dấu câu\")
        }
        if (!Normalizer.isNormalized(target, Normalizer.Form.NFC)) {
            warn(\"NOT_NFC\", \"Chuỗi chưa chuẩn hóa Unicode NFC (dấu tiếng Việt có thể hiển thị lệch)\")
        }
        val lead = { s: String -> s.takeWhile { it.isWhitespace() } }
        val tail = { s: String -> s.takeLastWhile { it.isWhitespace() } }
        if (lead(source) != lead(target) || tail(source) != tail(target)) {
            warn(\"EDGE_WHITESPACE\", \"Khoảng trắng đầu/cuối khác nguồn\")
        }
        return out
    }

    fun hasErrors(issues: List<Issue>): Boolean = issues.any { it.severity == Severity.ERROR }
}