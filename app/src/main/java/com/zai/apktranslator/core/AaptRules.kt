package com.zai.apktranslator.core

/**
 * Bo bao ve placeholder va ky tu dac biet khi dua chuoi qua may dich.
 *
 * Tach chuoi goc thanh cac "doan dich duoc" (van ban thuan) va cac "token"
 * giu nguyen 100% (placeholder, tag xliff, entity XML, escape, tham chieu
 * @string/, URL...). May dich CHI thay van ban thuan nen khong the lam mat
 * placeholder nhu khi dich ca chuoi.
 *
 * Ghep lai theo dung thu tu: seg0 + token0 + seg1 + token1 ... + segN
 *
 * v1.8.0 ba token moi (bai hoc tu file that string_dich.xml):
 *  - CHUOI ENTITY KEP: &amp;amp; truoc day bi tach thanh token &amp; + doan
 *    van "amp;" roi may dich che khoang trang thanh "&amp; amp;" — pha noi
 *    dung. Nay nuot CA CHUOI kep thanh 1 token.
 *  - XUONG DONG RAW (0x0A): la noi dung that trong tep xuat tho (NP Manager
 *    xuat arsc thanh xuong dong that). Truoc day may dich nen no thanh
 *    khoang trang — mat 61/70 chuoi da dong trong file that. Nay la token
 *    (va cung la ranh gioi dong trong che do mat na).
 *  - PLACEHOLDER {tu_khoa}: {searchTerms}, {google:baseURL}... truoc day bi
 *    may dich viet thuong/them khoang trang. Nay giu nguyen.
 */
object PlaceholderProtector {

    // Thu tu cac mau: cai cu the hon (xliff) dung truoc.
    private val PATTERNS = listOf(
        // Dau/dong CDATA: token giu nguyen, noi dung ben trong van duoc dich
        // (loi D6: truoc day <![CDATA[ bi escape thanh &lt;![CDATA[ lam tep hong)
        Regex("<!\\[CDATA\\[|\\]\\]>"),
        // <xliff:g id="x" example="y">%1$s</xliff:g> hoac tu dong dong
        Regex("<xliff:g\\b[^>]*?(?:/>|>.*?</xliff:g\\s*>)", RegexOption.DOT_MATCHES_ALL),
        Regex("<xg\\b[^>]*?(?:/>|>.*?</xg\\s*>)", RegexOption.DOT_MATCHES_ALL),
        // tag HTML/XML ngan trong chuoi: <b>, </b>, <br/>, <font ...>
        Regex("</?[a-zA-Z][a-zA-Z0-9_:-]*(?:\\s[^<>]{0,200})?/?>"),
        // entity XML — v1.8.0: nuot CA CHUOI entity kep (&amp;amp;) nhu MOT
        // token de khong bi tach thanh "&amp;" + "amp;" (loi D19); sau do moi
        // den entity so / entity tu dinh nghia cua app (&app_name;)
        Regex("&(?:amp;|lt;|gt;|quot;|apos;)+|&#\\d{1,7};|&#[xX][0-9a-fA-F]{1,6};|&[a-zA-Z][\\w.\\-]{1,30};"),
        // escape hop le cua aapt: \uXXXX
        Regex("\\\\u[0-9a-fA-F]{1,4}"),
        // escape 1 ky tu: \n \t \r \\ \@ \? va "\ " de giu khoang trang.
        // KHONG boc tach \ va \": neu boc tach thi tu nhu "don't" bi xet
        // thanh 2 doan roi rac ("don" + "t") lam may dich ra cau rat ki la.
        // Thay vao do chung duoc un-escape thanh ' / " cho may dich, roi
        // AaptSanitizer se escape lai dung chuan aapt khi ghep ket qua.
        Regex("\\\\[ntr\\\\ @?]"),
        // v1.8.0 (D20): xuong dong RAW la noi dung that — giu nguyen 100%.
        // Dung truoc moi mau khac co the nuot no (khong mau nao lam).
        Regex("\\r?\\n"),
        // cap %% phai duoc giu nguyen (truoc pattern placeholder chung)
        Regex("%%"),
        // placeholder dinh dang: %1$s %2$d %s %d %.2f... (khong cham dau cach,
        // de tranh nham voi van ban thuong nhu "100% off")
        Regex("%(?:\\d+\\$)?[-+#0,]*\\d*(?:\\.\\d+)?[a-zA-Z]"),
        // email: phai dung truoc mau @tham-chieu, neu khong phan truoc dau @
        // bi dich thanh "ho tro@example.com" (loi D11)
        Regex("[A-Za-z0-9._+-]+@[A-Za-z0-9-]+(?:\\.[A-Za-z0-9-]+)+"),
        // tham chieu tai nguyen: @string/app_name @android:string/ok @drawable/icon
        Regex("@[a-zA-Z][\\w.:$/-]*"),
        // URL / ten mien — KHONG nuot dau nhay, gach cheo hay < >
        Regex("(?:https?://|www\\.)[^\\s\"'<>\\\\]+"),
        // v1.8.0 (D21): placeholder dang {tu_khoa} ({searchTerms},
        // {google:imageURL}, {imageThumbnail}...) — dung SAU mau URL de URL
        // chua {…} duoc giu nguyen CA KHOI; stand-alone thi nuot tung cap
        Regex("\\{[^{}\\r\\n\\\\]{1,80}\\}"),
        // Emoji / bieu tuong co lan: giu nguyen 100%, tranh may dich lam mat
        // hoac nhan doi emoji (ZWJ sequence, variation selector, ky hieu chung)
        Regex("(?:[\uD83C-\uDBFF][\uDC00-\uDFFF](?:\uFE0F)?(?:\u200D(?:[\uD83C-\uDBFF][\uDC00-\uDFFF](?:\uFE0F)?))*)|[\u2600-\u27BF\u2190-\u21FF\u2B00-\u2BFF\uFE0F]")
    )

    private val COMBINED = Regex(PATTERNS.joinToString("|") { "(?:${it.pattern})" })

    class ProtectedBody(
        val leadWs: String,
        val tailWs: String,
        val segments: List<String>,
        val tokens: List<String>
    ) {
        // segments.size luon bang tokens.size + 1

        /**
         * Doan thu [segIndex] co nam ben trong CDATA khong: dem cac token
         * mo/dong CDATA truoc doan do. Trong CDATA thi & va < la ky tu thuong
         * — KHONG duoc escape thanh &amp;/&lt; (loi D6).
         */
        fun inCdata(segIndex: Int): Boolean {
            var open = false
            for (j in 0 until segIndex.coerceAtMost(tokens.size)) {
                if (tokens[j] == "<![CDATA[") open = true
                else if (tokens[j] == "]]>") open = false
            }
            return open
        }
    }

    /**
     * [unescapeQuotes] — v1.8.0: chi bat khi che do AAPT. Che do PLAIN (tep
     * xuat tho NP Manager/arsc) giu nguyen dau nhay/gach cheo RAW cua tep
     * nguon — khong un-escape, khong escape lai (D18).
     */
    fun split(body: String, unescapeQuotes: Boolean = true): ProtectedBody {
        val segments = ArrayList<String>()
        val tokens = ArrayList<String>()
        var last = 0
        for (m in COMBINED.findAll(body)) {
            segments.add(body.substring(last, m.range.first))
            tokens.add(m.value)
            last = m.range.last + 1
        }
        segments.add(body.substring(last))

        // Un-escape \ va \" trong doan ban: may dich hieu "don't" chu khong
        // thay dau gach cheo. AaptSanitizer se escape lai khi ghep ket qua.
        // Cap \\ (gach cheo da escape) duoc danh dau truoc de khong bi hong.
        if (unescapeQuotes) {
            for (i in segments.indices) {
                if ('\\' in segments[i]) {
                    segments[i] = segments[i]
                        .replace("\\\\", "\u0001")
                        .replace("\\'", "'")
                        .replace("\\\"", "\"")
                        .replace("\u0001", "\\\\")
                }
            }
        }

        // Giu nguyen khoang trang dau / cuoi (khong dua qua may dich)
        var lead = ""
        var tail = ""
        if (segments.isNotEmpty()) {
            val first = segments[0]
            var i = 0
            while (i < first.length && first[i].isWhitespace()) i++
            lead = first.substring(0, i)
            segments[0] = first.substring(i)

            val lastSeg = segments[segments.size - 1]
            var j = lastSeg.length
            while (j > 0 && lastSeg[j - 1].isWhitespace()) j--
            tail = lastSeg.substring(j)
            segments[segments.size - 1] = lastSeg.substring(0, j)
        }
        return ProtectedBody(lead, tail, segments, tokens)
    }

    /**
     * Kiem tra chuoi co phai tieng Viet khong (de bo qua nhung chuoi da dich
     * roi khi nguoi dung chay lai tren tep da dich).
     *
     * v1.6.0 — sua loi D14: TRUOC DAY moi chu co dau dung chung voi Phap/Bo
     * Dao Nha/Tay Ban Nha/Y (é à ì ò ù...) deu duoc coi la tieng Viet nen
     * chuoi nguon nhu "Não há ações disponíveis", "Où êtes-vous ?" bi BO QUA
     * khong dich. Nay chi chu RIENG cua tieng Viet (a-breve, o-horn, u-horn,
     * d-stroke va khoi Latin Extended Additional U+1EA0..U+1EF9) moi duoc
     * xem la bang chung manh; chu dung chung chi cong vao ti le.
     */
    private fun isVietnameseOnly(ch: Char): Boolean {
        val c = ch.lowercaseChar()
        return c == '\u0103' || c == '\u01A1' || c == '\u01B0' || c == '\u0111' ||
            c == '\u0129' || c == '\u0169' || c in '\u1EA0'..'\u1EF9'
    }

    private const val VN_SHARED_ACCENTS =
        "\u00E0\u00E1\u00E2\u00E3\u00E8\u00E9\u00EA\u00EC\u00ED\u00F2\u00F3\u00F4\u00F5\u00F9\u00FA\u00FD"

    fun containsVietnamese(text: String): Boolean {
        var strong = 0
        var weak = 0
        var letters = 0
        for (ch in text) {
            if (!ch.isLetter()) continue
            letters++
            if (isVietnameseOnly(ch)) strong++
            else if (VN_SHARED_ACCENTS.indexOf(ch.lowercaseChar()) >= 0) weak++
        }
        return strong >= 1 && letters > 0 && (strong + weak) * 100 / letters >= 10
    }
}

/**
 * Sanitizer an toan aapt: sau khi ghep ket qua dich, dam bao chuoi cuoi cung
 * van build duoc voi aapt (nhung quy tac da kiem chung qua ban dich Douyin):
 *  - dau ' don le -> \' ; dau " don le -> \"
 *  - '%' don le -> '%%' (voi formatted != false)
 *  - ky tu '<' tran -> &lt; ; ky tu '&' tran -> &amp; (loi D15: bo dich sinh
 *    "Hỏi & đáp" thi tep XML bi hong — chi & da la entity moi duoc giu)
 *  - '\\' thu duyen thanh '\\\\' neu khong phai escape hop le
 * Token duoc giu nguyen tuyet doi (khong bi escape hai lan).
 *
 * v1.6.0: them co [xmlEscape] — NOI DUNG TRONG CDATA (& va < la ky tu thuong
 * loi D6) khong duoc escape & / <, nhung van escape dau nhay va gach cheo.
 *
 * v1.8.0: them co [plainMode] — tep quy uoc PLAIN (xuat tho NP Manager/arsc):
 * KHONG them backslash vao dau nhay, giu nguyen cap gach cheo — dung quy uoc
 * cua tep nguon de khi dong goi lai cac cong cu doc dong duoi (D18).
 */
object AaptSanitizer {

    private val PLACEHOLDER =
        Regex("%(?:\\d+\\$)?[-+#0,]*\\d*(?:\\.\\d+)?[a-zA-Z]")
    private val PH_WITH_INDEX =
        Regex("^%(\\d+)\\$")

    fun sanitizeSegment(
        seg: String,
        escapePercent: Boolean,
        xmlEscape: Boolean = true,
        plainMode: Boolean = false
    ): String {
        if (seg.isEmpty()) return seg
        val sb = StringBuilder(seg.length + 8)
        var i = 0
        while (i < seg.length) {
            val c = seg[i]
            when {
                // v1.8.0: che do PLAIN — giu nguyen cap gach cheo nhu tep nguon
                plainMode && c == '\\' && i + 1 < seg.length -> {
                    sb.append(c).append(seg[i + 1])
                    i += 2
                }
                c == '\\' && i + 1 < seg.length -> {
                    // escape khong hop le -> nhan doi gach cheo (van hien dung goc)
                    sb.append("\\\\").append(seg[i + 1])
                    i += 2
                }
                c == '"' -> {
                    if (plainMode) sb.append(c) else sb.append("\\\"")
                    i++
                }
                c == '\'' -> {
                    if (plainMode) sb.append(c) else sb.append("\\'")
                    i++
                }
                xmlEscape && c == '<' -> { sb.append("&lt;"); i++ }
                xmlEscape && c == '&' -> {
                    // & con lai trong doan la & THO (bo dich sinh ra) — phai
                    // escape. Entity hop le da nam trong token nen khong den day.
                    sb.append("&amp;"); i++
                }
                xmlEscape && c == ']' && i + 2 < seg.length &&
                    seg[i + 1] == ']' && seg[i + 2] == '>' -> {
                    // "]]"> tho trong CDATA: aapt se bao loi neu khong doi thanh ]]&gt;
                    sb.append("]]&gt;")
                    i += 3
                }
                c == '%' && escapePercent && i + 1 < seg.length && seg[i + 1] == '%' -> {
                    // Cap %% co san: giu nguyen, khong nhan doi
                    sb.append("%%")
                    i += 2
                }
                c == '%' && escapePercent -> {
                    val m = PLACEHOLDER.find(seg, i)
                    if (m != null && m.range.first == i) {
                        sb.append('%')
                    } else {
                        sb.append("%%")
                    }
                    i++
                }
                else -> { sb.append(c); i++ }
            }
        }
        return sb.toString()
    }

    /**
     * Ghep segments (da dich) voi tokens theo dung thu tu, roi dam bao cac
     * placeholder nhieu tham so o dang dinh vi %1$s %2$s... (khi [positional]).
     */
    fun assemble(
        pb: PlaceholderProtector.ProtectedBody,
        segments: List<String>,
        positional: Boolean = true
    ): String {
        val sb = StringBuilder()
        sb.append(pb.leadWs)
        for (i in pb.tokens.indices) {
            sb.append(segments[i])
            sb.append(pb.tokens[i])
        }
        sb.append(segments[pb.tokens.size])
        sb.append(pb.tailWs)
        return if (positional) positionify(sb.toString()) else sb.toString()
    }

    /**
     * aapt yeu cau khi mot chuoi co TU 2 substitutions tro len thi phai dung
     * dang dinh vi. Ham nay them so thu tu cho cac %s/%d con thieu (theo thu
     * tu xuat hien), giu nguyen cac placeholder da co so san (%2$d...), cap
     * %% va %n (khong nhan doi so).
     *
     * v1.6.0 — sua loi D13: tinh tren TOAN BO chuoi (ke ca placeholder nam
     * trong token nhu ben trong <xliff:g>%1$s</xliff:g>). Ban cu chi dem
     * placeholder NGOAI token nen khong bao gio chuyen duoc — README ghi
     * tinh nang nay sai su thiet.
     */
    fun positionify(body: String): String {
        val matches = ArrayList<MatchResult>()
        var i = 0
        while (i < body.length) {
            if (body[i] != '%') { i++; continue }
            if (i + 1 < body.length && body[i + 1] == '%') { i += 2; continue }
            val m = PLACEHOLDER.find(body, i)
            if (m != null && m.range.first == i) {
                if (m.value != "%n") matches.add(m)
                i = m.range.last + 1
            } else {
                i++
            }
        }
        val nonPositional = matches.count { PH_WITH_INDEX.find(it.value) == null }
        if (matches.size < 2 || nonPositional == 0) return body

        var expected = 1
        val sb = StringBuilder(body.length + 16)
        var pos = 0
        for (m in matches) {
            sb.append(body, pos, m.range.first)
            val v = m.value
            val im = PH_WITH_INDEX.find(v)
            if (im != null) {
                expected = im.groupValues[1].toInt() + 1
                sb.append(v)
            } else {
                sb.append('%').append(expected).append('$').append(v.substring(1))
                expected++
            }
            pos = m.range.last + 1
        }
        sb.append(body, pos, body.length)
        return sb.toString()
    }
}

/**
 * Chuoi boc tron trong dau nhay kep: aapt dung de giu khoang trang dau/cuoi
 * ("Hello "). Dau nhay boc phai giu nguyen dang tho; neu bi escape thanh \"
 * thi UI se hien dau nhay that (loi D12).
 */
object QuoteWrapper {

    class Parts(val lead: String, val inner: String, val tail: String)

    /** Tach vo boc; tra ve null neu body khong phai 1 chuoi boc don. */
    fun split(body: String): Parts? {
        val first = body.indexOfFirst { !it.isWhitespace() }
        if (first < 0) return null
        val last = body.indexOfLast { !it.isWhitespace() }
        if (last <= first || body[first] != '"' || body[last] != '"') return null

        var backslashes = 0
        var k = last - 1
        while (k > first && body[k] == '\\') { backslashes++; k-- }
        if (backslashes % 2 == 1) return null   // dau " cuoi da bi escape

        var i = first + 1
        while (i < last) {
            val c = body[i]
            if (c == '\\') { i += 2; continue }
            if (c == '"') return null           // nhieu doan trong ngoac: khong phai vo boc don
            i++
        }
        return Parts(body.substring(0, first), body.substring(first + 1, last), body.substring(last + 1))
    }
}