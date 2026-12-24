package com.zai.apktranslator.translate

import com.zai.apktranslator.core.PlaceholderProtector

/**
 * v2.2.0 — PHAN DOAN "chuoi da la ngon ngu dich chua?" cho CAP ngon ngu
 * bat ky (truoc day chi co check "da la tieng Viet chua").
 *
 * Dung de: bo qua dich cac chuoi da o ngon ngu dich (chay lai tren tep da
 * dich / tep da ban san). Heuristic 2 lop, luon AN TOAN (nham thi chuoi bi
 * dich them lan nua — khong bao gio lam vo file):
 *
 *  1. VO CHU (script): ngon ngu co chu viet rieng (Han, Kana, Hangul,
 *     Cyrillic, Arabic, Devanagari, Thai...) — dem ty le chu thuoc chu viet
 *     cua ngon ngu dich.
 *  2. STOPWORD (cho cac ngon ngu chu Latin): "the/of/and" (en), "el/la/que"
 *     (es), "der/die/und" (de)... — tu dung cao xac suat chi ra ngon ngu.
 *     Mot chuoi co >= 2 tu dung hoac 1 tu dung trong chuoi dai thi coi nhu
 *     da la ngon ngu dich.
 */
object TargetLanguage {

    // Bang stopword nho cho cac ngon ngu chu Latin pho bien. Chi can nho
    // nhung tu DAU dac trung (khong can day du) — sai lam chi lam bo qua
    // it chuoi hon, khong lam sai ban dich.
    private val STOPWORDS: Map<String, Set<String>> = mapOf(
        "en" to setOf("the", "and", "you", "for", "with", "this", "that", "not", "are", "your", "from", "have", "will", "settings", "please", "when", "more"),
        "es" to setOf("el", "la", "los", "las", "que", "para", "con", "una", "por", "del", "está", "ajustes"),
        "fr" to setOf("le", "la", "les", "des", "est", "une", "pour", "avec", "dans", "vous", "sur", "pas", "réglages"),
        "de" to setOf("der", "die", "das", "und", "nicht", "mit", "für", "ist", "ein", "eine", "sind", "auch", "einstellungen"),
        "pt" to setOf("que", "não", "para", "com", "uma", "como", "mas", "você", "está", "configurações"),
        "it" to setOf("il", "che", "non", "per", "con", "una", "sono", "come", "della", "impostazioni"),
        "nl" to setOf("het", "een", "van", "niet", "met", "voor", "zijn", "deze", "instellingen"),
        "pl" to setOf("nie", "jest", "się", "dla", "że", "przez", "oraz", "ustawienia"),
        "tr" to setOf("bir", "için", "değil", "ile", "olarak", "ve", "bu", "ayarları"),
        "id" to setOf("yang", "dan", "tidak", "untuk", "dengan", "adalah", "ini", "itu", "pengaturan"),
        "sv" to setOf("och", "att", "inte", "för", "med", "som", "är", "inställningar"),
        "da" to setOf("og", "ikke", "til", "med", "som", "er", "indstillinger"),
        "fi" to setOf("ja", "ei", "on", "että", "kanssa", "vain", "asetukset"),
        "cs" to setOf("není", "je", "se", "pro", "nebo", "které", "nastavení"),
        "hu" to setOf("nem", "egy", "és", "van", "hogy", "ez", "az", "beállítások"),
        "ro" to setOf("și", "este", "pentru", "care", "nu", "cu", "setări"),
        "sw" to setOf("ya", "wa", "na", "ni", "kwa", "katika"),
        "eo" to setOf("la", "kaj", "ne", "por", "estas", "de", "en"),
        "ca" to setOf("que", "per", "amb", "les", "una", "està", "configuració"),
        "gl" to setOf("que", "para", "con", "unha", "non", "é"),
        "af" to setOf("die", "nie", "vir", "met", "en", "is", "instellings"),
        "sq" to setOf("dhe", "nuk", "për", "me", "në", "është"),
        "ga" to setOf("agus", "nach", "le", "ar", "in", "bhfuil"),
        "cy" to setOf("ac", "nid", "ar", "gyda", "yn", "yw"),
        "mt" to setOf("li", "ta", "fil", "ma", "il", "hu"),
        "hr" to setOf("je", "se", "za", "ili", "koji", "postavke"),
        "sl" to setOf("je", "se", "za", "ali", "ki", "nastavitve"),
        "sk" to setOf("nie", "je", "sa", "pre", "alebo", "ktoré", "nastavenia"),
        "et" to setOf("ja", "ei", "on", "et", "koos", "seaded"),
        "lv" to setOf("ir", "un", "nav", "lai", "ar", "iestatījumi"),
        "lt" to setOf("ir", "nėra", "yra", "kad", "su", "nustatymai"),
        "be" to setOf("не", "і", "для", "як", "гэта", "налады"),
        "uk" to setOf("що", "не", "для", "з", "та", "це", "або", "налаштування"),
        "ur" to setOf("کی", "نہیں", "ہے", "اور", "کے"),
        "ht" to setOf("ak", "pou", "yo", "nan", "se")
    )

    /** Chuoi "co ve la ngon ngu dich roi" khong? Xem mo ta class.
     *
     *  LUU Y (sau lan chay that dau tien): segment RONG hoac khong co chu
     *  cai (chi con placeholder/ky hieu sau khi boc token) phai tra FALSE —
     *  neu tra true thi moi chuoi co token (%s, email, @ref...) deu bi skip
     *  oan (12 test corpus do — khoi phac khai bao "return true"). */
    fun looksLikeTarget(targetLang: String, text: String): Boolean {
        if (text.isBlank()) return false
        val letters = text.count { it.isLetter() }
        if (letters == 0) return false

        when (targetLang) {
            "vi" -> return PlaceholderProtector.containsVietnamese(text)
            "zh" -> return Cjk.letterCjkRatio(text) > 0.30
            "ja" -> return Cjk.hasKana(text) || Cjk.letterCjkRatio(text) > 0.30
            "ko" -> return text.count { isHangul(it) } * 10 >= letters
            "ru", "be", "uk" -> return scriptRatio(text, 0x0400, 0x04FF) >= 0.30
            "ar", "fa", "ur" -> return scriptRatio(text, 0x0600, 0x06FF) >= 0.30
            "he" -> return scriptRatio(text, 0x0590, 0x05FF) >= 0.30
            "hi", "mr", "gu" -> return scriptRatio(text, 0x0900, 0x097F) >= 0.30
            "kn" -> return scriptRatio(text, 0x0C80, 0x0CFF) >= 0.30
            "ta" -> return scriptRatio(text, 0x0B80, 0x0BFF) >= 0.30
            "te" -> return scriptRatio(text, 0x0C00, 0x0C7F) >= 0.30
            "bn" -> return scriptRatio(text, 0x0980, 0x09FF) >= 0.30
            "th" -> return scriptRatio(text, 0x0E00, 0x0E7F) >= 0.30
            "ka" -> return scriptRatio(text, 0x10A0, 0x10FF) >= 0.30
        }

        // Ngon ngu chu Latin -> stopword heuristic
        val words = STOPWORDS[targetLang] ?: return false
        val tokens = text.lowercase()
            .split(Regex("[^\\p{L}\\p{M}]+"))
            .filter { it.length >= 2 }
        if (tokens.isEmpty()) return false
        val hits = tokens.count { it in words }
        return hits >= 2 || (hits >= 1 && tokens.size >= 10)
    }

    private fun scriptRatio(text: String, from: Int, to: Int): Double {
        val letters = text.count { it.isLetter() }
        if (letters == 0) return 0.0
        val inScript = text.count { it.code in from..to }
        return inScript.toDouble() / letters
    }

    private fun isHangul(c: Char): Boolean =
        c.code in 0xAC00..0xD7AF || c.code in 0x1100..0x11FF
}
