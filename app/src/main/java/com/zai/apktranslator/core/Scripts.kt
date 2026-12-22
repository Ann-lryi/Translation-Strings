package com.zai.apktranslator.core

/**
 * Phan loai chu viet theo dai ma Unicode (BMP).
 *
 * Vi sao khong dung java.lang.Character.UnicodeScript: API nay chua duoc xac
 * minh muc API toi thieu (minSdk 24) nen tu viet bang dai ma — chi phu BMP,
 * chu Han ngoai BMP (mat phang bo sung) khong duoc nhan (chap nhan duoc vi
 * chu Han ngoai BMP rat hiem trong chuoi UI).
 *
 * Dung boi:
 *  - TranslationEngine: chu khong Latin (khong phan biet hoa/thuong) luon
 *    duoc gui bo dich (loi D1 cua ban goc — chu Han/Thai/Hindi bi coi la
 *    "viet tat IN HOA" nen bi giu nguyen).
 *  - QaChecks: canh bao ban dich con sot ky tu cua chu nguon.
 *  - Spacing/UserGlossary: chu "khong dau cach giua cac tu" (Han, Thai...).
 */
object Scripts {

    enum class S {
        HAN, KANA, HANGUL, THAI, LAO, KHMER, MYANMAR,
        CYRILLIC, ARABIC, HEBREW, DEVANAGARI, GREEK, OTHER
    }

    fun of(c: Char): S {
        val x = c.code
        return when {
            x in 0x4E00..0x9FFF || x in 0x3400..0x4DBF || x in 0xF900..0xFAFF -> S.HAN
            x in 0x3040..0x30FF || x in 0x31F0..0x31FF || x in 0xFF66..0xFF9F -> S.KANA
            x in 0xAC00..0xD7AF || x in 0x1100..0x11FF || x in 0x3130..0x318F -> S.HANGUL
            x in 0x0E00..0x0E7F -> S.THAI
            x in 0x0E80..0x0EFF -> S.LAO
            x in 0x1780..0x17FF -> S.KHMER
            x in 0x1000..0x109F -> S.MYANMAR
            x in 0x0400..0x052F -> S.CYRILLIC
            x in 0x0600..0x06FF || x in 0x0750..0x077F -> S.ARABIC
            x in 0x0590..0x05FF -> S.HEBREW
            x in 0x0900..0x097F -> S.DEVANAGARI
            x in 0x0370..0x03FF -> S.GREEK
            else -> S.OTHER
        }
    }

    /** Chu viet khong dung dau cach giua cac tu. */
    fun isNoSpace(c: Char): Boolean = when (of(c)) {
        S.HAN, S.KANA, S.THAI, S.LAO, S.KHMER, S.MYANMAR -> true
        else -> false
    }
}
