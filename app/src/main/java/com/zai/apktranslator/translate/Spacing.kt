package com.zai.apktranslator.translate

import com.zai.apktranslator.core.Scripts

/**
 * Xu ly khoang trang quanh token khi nguon la chu KHONG dung dau cach giua
 * cac tu (Han, Nhat, Thai, Lao, Khmer, Myanmar). Tieng Viet bat buoc co dau
 * cach, nen "已选择%d项" khong the thanh "Đã chọn%dmục" — thi phai them dung
 * 1 dau cach o phia ma nguon khong co (loi D3 cua ban goc).
 */
object Spacing {

    fun isNoSpaceScript(c: Char): Boolean = Scripts.isNoSpace(c)

    /** Token "giong tu": placeholder dinh dang, tham chieu @..., email, URL. */
    fun isWordLikeToken(t: String): Boolean =
        (t.startsWith("%") && t != "%%") || t.startsWith("@") || t.contains('@') ||
            t.startsWith("http") || t.startsWith("www.")

    /**
     * [pieces] la cac doan van ban da dich xen ke voi token:
     * pieces[j] + token(order[j]) + pieces[j+1] + token(order[j+1]) ...
     * Neu nguon khong co dau cach o phia do va ky tu ke ben thuoc chu
     * "khong dau cach" thi them dung 1 dau cach vao ban dich.
     */
    fun fixAroundTokens(
        srcSegs: List<String>,
        srcTokens: List<String>,
        order: List<Int>,
        pieces: MutableList<String>
    ) {
        for ((j, k) in order.withIndex()) {
            if (!isWordLikeToken(srcTokens[k])) continue
            if (j + 1 >= pieces.size) continue
            val left = pieces[j]
            val right = pieces[j + 1]
            val sl = srcSegs[k]
            val sr = srcSegs[k + 1]
            if (left.isNotEmpty() && left.last().isLetterOrDigit() &&
                sl.isNotEmpty() && isNoSpaceScript(sl.last())
            ) pieces[j] = "$left "
            if (right.isNotEmpty() && right.first().isLetterOrDigit() &&
                sr.isNotEmpty() && isNoSpaceScript(sr.first())
            ) pieces[j + 1] = " $right"
        }
    }
}
