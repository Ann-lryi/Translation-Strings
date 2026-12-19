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
 */
object PlaceholderProtector {

    // Thu tu cac mau: cai cu the hon (xliff) dung truoc.
    private val PATTERNS = listOf(
        // <xliff:g id="x" example="y">%1$s</xliff:g> hoac tu dong dong
        Regex("<xliff:g\\b[^>]*?(?:/>|>.*?</xliff:g\\s*>)", RegexOption.DOT_MATCHES_ALL),
        Regex("<xg\\b[^>]*?(?:/>|>.*?</xg\\s*>)", RegexOption.DOT_MATCHES_ALL),
        // tag HTML/XML ngan trong chuoi: <b>, </b>, <br/>, <font ...>
        Regex("</?[a-zA-Z][a-zA-Z0-9_:-]*(?:\\s[^<>]{0,200})?/?>"),
        // entity XML: &amp; &lt; &#39; &#x1F600;
        Regex("&[a-zA-Z][a-zA-Z0-9]{1,10};|&#\\d{1,7};|&#[xX][0-9a-fA-F]{1,6};"),
        // escape hop le cua aapt: \uXXXX
        Regex("\\\\u[0-9a-fA-F]{1,4}"),
        // escape 1 ky tu: \n \t \r \\ \@ \? va "\\ " de giu khoang trang.
        // KHONG boc tach \' va \": neu boc tach thi tu nhu "don\'t" bi xet
        // thanh 2 doan roi rac ("don" + "t") lam may dich ra cau rat ki la.
        // Thay vao do chung duoc un-escape thanh ' / " cho may dich, roi
        // AaptSanitizer se escape lai dung chuan aapt khi ghep ket qua.
        Regex("\\\\[ntr\\\\ @?]"),
        // cap %% phai duoc giu nguyen (truoc pattern placeholder chung)
        Regex("%%"),
        // placeholder dinh dang: %1$s %2$d %s %d %.2f... (khong cham dau cach,
        // de tranh nham voi van ban thuong nhu "100% off")
        Regex("%(?:\\d+\\$)?[-+#0,]*\\d*(?:\\.\\d+)?[a-zA-Z]"),
        // tham chieu tai nguyen: @string/app_name @android:string/ok @drawable/icon
        Regex("@[a-zA-Z][\\w.:$/-]*"),
        // URL / ten mien — KHONG nuot dau nhay, gach cheo hay < >
        Regex("(?:https?://|www\\.)[^\\s\"'<>\\\\]+"),
        // Emoji / bieu tuong co lan: giu nguyen 100%, tranh may dich lam mat
        // hoac nhan doi emoji (ZWJ sequence, variation selector, ky hieu chung)
        Regex("(?:[\\uD83C-\\uDBFF][\\uDC00-\\uDFFF](?:\\uFE0F)?(?:\\u200D(?:[\\uD83C-\\uDBFF][\\uDC00-\\uDFFF](?:\\uFE0F)?))*)|[\\u2600-\\u27BF\\u2190-\\u21FF\\u2B00-\\u2BFF\\uFE0F]"),
    )

    private val COMBINED = Regex(PATTERNS.joinToString("|") { "(?:${it.pattern})" })

    class ProtectedBody(
        val leadWs: String,
        val tailWs: String,
        val segments: List<String>,
        val tokens: List<String>
    ) {
        // segments.size luon bang tokens.size + 1
    }

    fun split(body: String): ProtectedBody {
        val segments = ArrayList<String>()
        val tokens = ArrayList<String>()
        var last = 0
        for (m in COMBINED.findAll(body)) {
            segments.add(body.substring(last, m.range.first))
            tokens.add(m.value)
            last = m.range.last + 1
        }
        segments.add(body.substring(last))

        // Un-escape \' va \" trong doan ban: may dich hieu "don't" chu khong
        // thay dau gach cheo. AaptSanitizer se escape lai khi ghep ket qua.
        for (i in segments.indices) {
            if ('\\' in segments[i]) {
                segments[i] = segments[i].replace("\\'", "'").replace("\\\"", "\"")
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
     * Kiem tra chuoi co chua ky tu tieng Viet khong (de bo qua nhung chuoi
     * da dich roi khi nguoi dung chay lai tren tep da dich).
     */
    private const val VN_CHARS =
        ("ăâđêôơưáàảãạấầẩẫậắằẳẵặéèẻẽẹếềểễệíìỉĩịóòỏõọốồổỗộớờởỡợúùủũụứừửữựýỳỷỹỵ" +
         "ĂÂĐÊÔƠƯÁÀẢÃẠẤẦẨẪẬẮẰẲẴẶÉÈẺẼẸẾỀỂỄỆÍÌỈĨỊÓÒỎÕỌỐỒỔỖỘỚỜỞỠỢÚÙỦŨỤỨỪỬỮỰÝỲỶỸỴ")

    fun containsVietnamese(text: String): Boolean {
        var vn = 0
        var letters = 0
        for (ch in text) {
            if (ch.isLetter()) {
                letters++
                if (VN_CHARS.indexOf(ch) >= 0) vn++
            }
        }
        return letters > 0 && vn * 100 / letters >= 15
    }
}

/**
 * Sanitizer an toan aapt: sau khi ghep ket qua dich, dam bao chuoi cuoi cung
 * van build duoc voi aapt (nhung quy tac da kiem chung qua ban dich Douyin):
 *  - dau ' don le -> \' ; dau " don le -> \"
 *  - '%' don le -> '%%' (voi formatted != false)
 *  - ky tu '<' tran -> &lt;
 *  - '\\' thu duyen thanh '\\\\' neu khong phai escape hop le
 * Token duoc giu nguyen tuyet doi (khong bi escape hai lan).
 */
object AaptSanitizer {

    private val PLACEHOLDER =
        Regex("%(?:\\d+\\$)?[-+#0,]*\\d*(?:\\.\\d+)?[a-zA-Z]")
    private val PH_WITH_INDEX =
        Regex("^%(\\d+)\\$")

    fun sanitizeSegment(seg: String, escapePercent: Boolean): String {
        if (seg.isEmpty()) return seg
        val sb = StringBuilder(seg.length + 8)
        var i = 0
        while (i < seg.length) {
            val c = seg[i]
            when {
                c == '\\' && i + 1 < seg.length -> {
                    // escape khong hop le -> nhan doi gach cheo (van hien dung goc)
                    sb.append("\\\\").append(seg[i + 1])
                    i += 2
                }
                c == '"' -> { sb.append("\\\""); i++ }
                c == '\'' -> { sb.append("\\'"); i++ }
                c == '<' -> { sb.append("&lt;"); i++ }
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
     * placeholder nhieu tham so o dang dinh vi %1$s %2$s...
     */
    fun assemble(pb: PlaceholderProtector.ProtectedBody, segments: List<String>): String {
        val sb = StringBuilder()
        val tokenRanges = ArrayList<IntRange>()
        var cursor = pb.leadWs.length
        sb.append(pb.leadWs)
        for (i in pb.tokens.indices) {
            sb.append(segments[i])
            cursor += segments[i].length
            val start = cursor
            sb.append(pb.tokens[i])
            cursor += pb.tokens[i].length
            tokenRanges.add(start until cursor)
        }
        sb.append(segments[pb.tokens.size])
        sb.append(pb.tailWs)
        return positionify(sb.toString(), tokenRanges)
    }

    /**
     * aapt yeu cau khi mot chuoi co TU 2 substitutions tro len thi phai dung
     * dang dinh vi. Ham nay them so thu tu cho cac %s/%d con thieu (theo thu
     * tu xuat hien), giu nguyen cac placeholder da co so san (%, %2$d...).
     */
    private fun positionify(body: String, tokenRanges: List<IntRange>): String {
        val matches = PLACEHOLDER.findAll(body).toList()
        fun inToken(r: IntRange): Boolean =
            tokenRanges.any { tr -> r.first >= tr.first && r.last <= tr.last }

        val relevant = matches.count { !inToken(it.range) }
        if (relevant < 2) return body

        var expected = 1
        val sb = StringBuilder(body.length + 16)
        var pos = 0
        for (m in matches) {
            if (m.range.first > pos) sb.append(body.substring(pos, m.range.first))
            val v = m.value
            if (inToken(m.range)) {
                sb.append(v)
            } else {
                val im = PH_WITH_INDEX.find(v)
                if (im != null) {
                    expected = im.groupValues[1].toInt() + 1
                    sb.append(v)
                } else {
                    sb.append('%').append(expected).append('$').append(v.substring(1))
                    expected++
                }
            }
            pos = m.range.last + 1
        }
        if (pos < body.length) sb.append(body.substring(pos))
        return sb.toString()
    }
}
