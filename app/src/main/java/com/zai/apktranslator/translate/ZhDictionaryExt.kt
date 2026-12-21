package com.zai.apktranslator.translate

/**
 * V1.5.0: HAM DIC MO RONG CHO ZhDictionary — phan doan khop dai nhat +
 * dao nguoc so hu. Chay 100% offline, khong can Google Play Services,
 * khong phu thuoc ML Kit.
 */
private const val MAX_SEG = 10
private const val MAX_INPUT = 400

// Dau cau Trung -> Latin (gan truc tiep vao tu truoc do)
private val PUNCT_CLOSE: Map<Char, String> = mapOf(
    '。' to ".", '，' to ",", '？' to "?", '！' to "!", '；' to ";",
    '：' to ":", '、' to ",", '）' to ")", '】' to "]", '》' to "\"",
    '”' to "\"", '’' to "'", '～' to "~"
)
private val PUNCT_OPEN: Map<Char, String> = mapOf(
    '（' to "(", '【' to "[", '《' to "\"", '“' to "\"", '‘' to "'"
)

// Cac dang "cua ..." duoc dao ve CUOI cum danh tu (so hu Tieng Viet)
private val POSSESSIVE_FORMS = hashSetOf(
    "của tôi", "của bạn", "của anh", "của em", "của anh ấy",
    "của cô ấy", "của nó", "của chúng tôi", "của chúng ta",
    "của họ", "của các bạn", "của mọi người", "của quý khách",
    "của người dùng"
)

/** Phan loai ky tu Han (gat bo som cho doan khong co chu Han). */
internal fun zhIsIdeo(c: Char): Boolean =
    c in '\u3400'..'\u4DBF' || c in '\u4E00'..'\u9FFF' || c in '\uF900'..'\uFAFF'

// Kieu token khi phan doan
private const val T_WORD = 0      // dich theo tu dien
private const val T_RESIDUE = 1   // chu Han chua co trong tu dien
private const val T_PASSTHRU = 2  // chu Latin/so/khoang trang giu nguyen
private const val T_PUNCT = 3     // dau cau (da doi sang Latin)

private data class Tok(val type: Int, val text: String)

/**
 * Phan doan khop dai nhat + dich theo tu dien. Chay 100% offline.
 * Chuoi khong co chu Han tra ve nguyen ven (caller khong goi moi lan).
 */
fun ZhDictionary.translate(core: String): String {
    if (core.isEmpty() || core.length > MAX_INPUT) return core
    if (!core.any { zhIsIdeo(it) }) return core

    val map = EXTRA
    val toks = ArrayList<Tok>(core.length)
    var i = 0
    var residue = 0
    while (i < core.length) {
        val c = core[i]
        if (zhIsIdeo(c)) {
            var hit: String? = null
            var hitLen = 0
            var len = minOf(MAX_SEG, core.length - i)
            while (len >= 1) {
                val v = map[core.substring(i, i + len)]
                if (v != null) { hit = v; hitLen = len; break }
                len--
            }
            if (hit != null) {
                if (hit.isNotEmpty()) {  // tu dich rong (han la) khong them token
                    toks.add(Tok(T_WORD, hit))
                }
                i += hitLen
            } else {
                toks.add(Tok(T_RESIDUE, c.toString()))
                residue++
                i++
            }
        } else {
            val pc = PUNCT_CLOSE[c]
            if (pc != null) { toks.add(Tok(T_PUNCT, pc)); i++; continue }
            val po = PUNCT_OPEN[c]
            if (po != null) { toks.add(Tok(T_PUNCT, po)); i++; continue }
            val start = i
            while (i < core.length && !zhIsIdeo(core[i]) &&
                !PUNCT_CLOSE.containsKey(core[i]) &&
                !PUNCT_OPEN.containsKey(core[i])
            ) i++
            toks.add(Tok(T_PASSTHRU, core.substring(start, i)))
        }
    }

    // Dao nguoc so hu: [của tôi][X...] -> [X...][của tôi]
    var k = 0
    while (k < toks.size) {
        val t = toks[k]
        if (t.type == T_WORD && t.text.lowercase() in POSSESSIVE_FORMS) {
            var j = k + 1
            while (j < toks.size && toks[j].type != T_PUNCT &&
                !(toks[j].type == T_WORD && toks[j].text.lowercase() in POSSESSIVE_FORMS)
            ) j++
            if (j > k + 1) {
                toks.removeAt(k)
                toks.add(j - 1, t)
                continue  // vung moi co the con "cua ..." khac
            }
        }
        k++
    }

    // Ghep token: tu dau giu hoa, tu sau viet thuong (tranh "Tải xuống Thất bại")
    val sb = StringBuilder(core.length * 2 + 16)
    var alphaSeen = false
    for (t in toks) {
        when (t.type) {
            T_PUNCT -> sb.append(t.text)
            T_PASSTHRU -> {
                val s = t.text
                if (sb.isNotEmpty() && sb.last().isLetterOrDigit() &&
                    s.isNotEmpty() && s.first().isLetterOrDigit()
                ) sb.append(' ')
                sb.append(s)
                if (s.any { it.isLetter() }) alphaSeen = true
            }
            T_RESIDUE -> {
                if (needSpaceBefore(sb)) sb.append(' ')
                sb.append(t.text)
                alphaSeen = true
            }
            else -> {
                var w = t.text
                if (w.isNotEmpty() && alphaSeen) {
                    val letters = w.filter { it.isLetter() }
                    val isAcronym = w.length <= 4 && letters.isNotEmpty() &&
                        letters.all { it.isUpperCase() }
                    if (!isAcronym) {
                        w = w.replaceFirstChar { it.lowercaseChar() }
                    }
                }
                if (needSpaceBefore(sb)) sb.append(' ')
                sb.append(w)
                if (w.any { it.isLetter() }) alphaSeen = true
            }
        }
    }

    var out = sb.toString()
        .replace(Regex("[\\t\\u00A0]+"), " ")
        .replace(Regex(" {2,}"), " ")
        .replace(Regex("\\s+([,.!?;)])"), "$1")
        .replace(Regex("([\\(\\[]) +"), "$1")
        .trim()
    if (out.isNotEmpty() && out.first().isLowerCase()) {
        out = out.replaceFirstChar { it.uppercaseChar() }
    }
    if (residue > 0) partialSegments.incrementAndGet()
    return out
}

private fun needSpaceBefore(sb: StringBuilder): Boolean {
    if (sb.isEmpty()) return false
    val c = sb.last()
    if (c == ' ' || c == '(' || c == '[' || c == '"' || c == '\'') return false
    return true
}