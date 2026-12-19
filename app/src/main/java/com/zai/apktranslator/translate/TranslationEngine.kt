package com.zai.apktranslator.translate

import com.zai.apktranslator.core.AaptSanitizer
import com.zai.apktranslator.core.PlaceholderProtector
import com.zai.apktranslator.core.TranslatableUnit

/**
 * Engine dich 1 don vi (1 than <string> / <item>) theo quy trinh an toan aapt
 * da kiem chung tren ban dich thuc te:
 *
 *  1. Boc tach placeholder / xliff / entity / escape / @string/ / URL thanh
 *     token giu nguyen (may dich khong nhin thay).
 *  2. Chi dich cac doan van ban thuan bang ML Kit (AI local).
 *  3. Ghep lai dung thu tu, giu khoang trang dau/cuoi.
 *  4. Chuyen placeholder nhieu tham so sang dang dinh vi (%1$s, %2$d...).
 *  5. Escape dau nhay, '%%' cho phan tram don le... de aapt build khong loi.
 *
 * Tra ve null neu chuoi khong can dich (giu nguyen ban goc).
 */
class TranslationEngine(
    private val translator: MlKitTranslator,
    private val skipAlreadyVietnamese: Boolean = true
) {

    companion object {
        // Chuoi chi la tham chieu tai nguyen: @string/x, @android:string/y...
        private val PURE_REF = Regex("^@(?:[\\w.]+:)?[\\w./-]+$")
    }

    suspend fun translateUnit(unit: TranslatableUnit): String? {
        val body = unit.originalBody
        if (!unit.translatable) return null

        val trimmed = body.trim()
        if (trimmed.isEmpty()) return null
        if (PURE_REF.containsMatchIn(trimmed)) return null

        val pb = PlaceholderProtector.split(body)

        val hasLetters = pb.segments.any { s -> s.any { it.isLetter() } }
        if (!hasLetters) return null

        // Da tieng Viet roi thi bo qua (chay lai tren tep da dich)
        if (skipAlreadyVietnamese &&
            pb.segments.any { PlaceholderProtector.containsVietnamese(it) }
        ) return null

        val escapePercent = unit.formatted ?: true
        val out = ArrayList<String>(pb.segments.size)
        for (seg in pb.segments) {
            out.add(translateSegment(seg, escapePercent))
        }
        return AaptSanitizer.assemble(pb, out)
    }

    private suspend fun translateSegment(seg: String, escapePercent: Boolean): String {
        val sanitizedOriginal = { AaptSanitizer.sanitizeSegment(seg, escapePercent) }

        if (seg.none { it.isLetter() }) return sanitizedOriginal()
        if (shouldKeepAsIs(seg)) return sanitizedOriginal()

        // Giu khoang trang dau/cuoi cua doan, chi dich phan loi trong
        var a = 0
        while (a < seg.length && seg[a].isWhitespace()) a++
        var b = seg.length
        while (b > a && seg[b - 1].isWhitespace()) b--
        val core = seg.substring(a, b)

        val translated = translator.translate(core) ?: return sanitizedOriginal()
        // Tang phong thu: ket qua "null"/rong tuyet doi khong dung, giu ban goc.
        val coreOut = if (translated.isBlank() || translated == "null") core else translated

        return AaptSanitizer.sanitizeSegment(
            seg.substring(0, a) + coreOut + seg.substring(b),
            escapePercent
        )
    }

    /**
     * Bo qua dich cac tu "khong nen dich": chu viet hoa ngan (OK, APP, VIP,
     * USB...), tu co chua so (v1.2, 3D), ky hieu don le...
     */
    private fun shouldKeepAsIs(seg: String): Boolean {
        val core = seg.trim()
        if (core.none { it.isLetter() }) return true
        if (core.none { it.isWhitespace() }) {
            val letters = core.count { it.isLetter() }
            if (core == core.uppercase() && letters in 2..6) return true
            if (core.any { it.isDigit() } && letters <= 3) return true
        }
        return false
    }
}
