package com.zai.apktranslator.translate

import com.google.mlkit.nl.translate.TranslateLanguage
import java.util.Locale

/**
 * Danh muc ngon ngu v2.2.0 — cho phep nguoi dung chon CAP ngon ngu bat ky
 * (nguon x dich), khong con co dinh dich sang tieng Viet.
 *
 * Nguon chinh xac: trang "ML Kit translation language support" cua Google —
 * dung 59 ngon ngu on-device (af, ar, be, bg, bn, ca, cs, cy, da, de, el,
 * en, eo, es, et, fa, fi, fr, ga, gl, gu, he, hi, hr, ht, hu, id, is, it,
 * ja, ka, kn, ko, lt, lv, mk, mr, ms, mt, nl, no, pl, pt, ro, ru, sk, sl,
 * sq, sv, sw, ta, te, th, tl, tr, uk, ur, vi, zh). Moi ma duoc kiem tra
 * hop le bang [TranslateLanguage.fromLanguageTag] khi chay (neu thiet bi
 * khong ho tro ma nao thi bo qua — khong bao gio crash).
 *
 * Ten hien thi viet bang tieng Viet; nhom pho bien dat truoc, con lai theo
 * alphabet ten tieng Viet.
 */
object LanguageCatalog {

    /** Lua chon dac biet: de AI tu nhan dien ngon ngu nguon (ML Kit Language ID). */
    const val AUTO = "auto"

    /** Ma ngon ngu mac dinh cu (tuong thich nguoc cac phien ban truoc). */
    const val DEFAULT_SOURCE = "en"
    const val DEFAULT_TARGET = "vi"

    /** Dung 59 ngon ngu ML Kit ho tro + ten tieng Viet. */
    val ALL: List<Pair<String, String>> = listOf(
        // Nhom pho bien dat truoc
        "vi" to "Tiếng Việt",
        "en" to "Tiếng Anh",
        "zh" to "Tiếng Trung",
        "ja" to "Tiếng Nhật",
        "ko" to "Tiếng Hàn",
        "th" to "Tiếng Thái",
        "fr" to "Tiếng Pháp",
        "de" to "Tiếng Đức",
        "es" to "Tiếng Tây Ban Nha",
        "ru" to "Tiếng Nga",
        // Con lai theo alphabet ten tieng Viet
        "af" to "Tiếng Afrikaans",
        "sq" to "Tiếng Albania",
        "ar" to "Tiếng Ả Rập",
        "be" to "Tiếng Belarus",
        "bn" to "Tiếng Bengal",
        "bg" to "Tiếng Bulgaria",
        "ca" to "Tiếng Catalonia",
        "hr" to "Tiếng Croatia",
        "cs" to "Tiếng Séc",
        "da" to "Tiếng Đan Mạch",
        "nl" to "Tiếng Hà Lan",
        "et" to "Tiếng Estonia",
        "fa" to "Tiếng Ba Tư",
        "eo" to "Tiếng Quốc tế ngữ (Esperanto)",
        "fi" to "Tiếng Phần Lan",
        "gl" to "Tiếng Galicia",
        "ka" to "Tiếng Gruzia",
        "gu" to "Tiếng Gujarati",
        "ht" to "Tiếng Creole Haiti",
        "he" to "Tiếng Do Thái",
        "hi" to "Tiếng Hindi",
        "hu" to "Tiếng Hungary",
        "is" to "Tiếng Iceland",
        "id" to "Tiếng Indonesia",
        "ga" to "Tiếng Ireland",
        "it" to "Tiếng Ý",
        "kn" to "Tiếng Kannada",
        "lv" to "Tiếng Latvia",
        "lt" to "Tiếng Litva",
        "mk" to "Tiếng Macedonia",
        "ms" to "Tiếng Mã Lai",
        "mt" to "Tiếng Malta",
        "mr" to "Tiếng Marathi",
        "no" to "Tiếng Na Uy",
        "pl" to "Tiếng Ba Lan",
        "pt" to "Tiếng Bồ Đào Nha",
        "ro" to "Tiếng Romania",
        "sk" to "Tiếng Slovakia",
        "sl" to "Tiếng Slovenia",
        "sv" to "Tiếng Thụy Điển",
        "sw" to "Tiếng Swahili",
        "ta" to "Tiếng Tamil",
        "te" to "Tiếng Telugu",
        "tl" to "Tiếng Tagalog (Philippines)",
        "tr" to "Tiếng Thổ Nhĩ Kỳ",
        "uk" to "Tiếng Ukraina",
        "ur" to "Tiếng Urdu",
        "cy" to "Tiếng Wales"
    )

    private val NAME_BY_CODE: Map<String, String> = ALL.toMap()

    /**
     * Chuan hoa ma BCP-47 (thuong den tu ML Kit Language ID) sang ma dich
     * ML Kit: "zh-CN"/"zh-TW" -> "zh", "iw" -> "he", "in" -> "id",
     * "fil" -> "tl", "nb"/"nn" -> "no". Tra null neu ML Kit khong dich duoc.
     */
    fun toTranslatableCode(tag: String?): String? {
        if (tag.isNullOrBlank()) return null
        var code = tag.trim().substringBefore('-').lowercase(Locale.ROOT)
        if (tag.startsWith("fil", ignoreCase = true)) code = "tl"
        code = when (code) {
            "iw" -> "he"
            "in" -> "id"
            "ji" -> "yi"
            "nb", "nn" -> "no"
            else -> code
        }
        if (code == AUTO) return null
        return if (NAME_BY_CODE.containsKey(code)) code
        else TranslateLanguage.fromLanguageTag(code)
    }

    fun displayName(code: String): String {
        NAME_BY_CODE[code]?.let { return it }
        return runCatching {
            // Kotlin: getDisplayName(Locale) la METHOD co tham so (property
            // "displayName" khong tham so khong truyen duoc Locale hien thi)
            Locale(code).getDisplayName(Locale("vi"))
        }.getOrNull() ?: code
    }

    /** Danh sach hien thi cho Spinner dich (chi cac ma ML Kit that su ho tro). */
    fun targetOptions(): List<Pair<String, String>> =
        ALL.filter { TranslateLanguage.fromLanguageTag(it.first) != null }
}
