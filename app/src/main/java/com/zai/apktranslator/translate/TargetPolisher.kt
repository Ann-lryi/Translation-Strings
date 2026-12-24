package com.zai.apktranslator.translate

/**
 * v2.2.0 — BO "LAM MEM" TONG QUAT cho ban dich sang ngon ngu KHONG phai
 * tieng Viet (khi targetLang != "vi").
 *
 * VietnamesePolisher + UiGlossary.polish la quy tac rieng tieng Viet — khong
 * duoc ap dung cho ngon ngu khac (thay "ho so" -> "trang ca nhan" vao ban
 * dich tieng Duc la HONG). Lop nay chi lam cac viec an toan da ngon ngu:
 *
 *  1. Xoa 2 dau cach lien tiep (neu ban goc khong co).
 *  2. Viet hoa chu cai dau cau neu ban goc viet hoa — guard danh sach ten
 *     rieng/viet tat chung (iPhone, USB, GPS...) de tranh "iphone" bi viet
 *     hoa thanh "Iphone".
 *  3. Giu nguyen moi thu con lai — it can thiep nhat, pho dich duoc tin.
 */
object TargetPolisher {

    private val DOUBLE_SPACE = Regex("  +")

    // Ten rieng / viet tat chung khong duoc viet thuong khi dau cau.
    private val PROPER_NOUNS = setOf(
        "iphone", "ipad", "imessage", "ios", "ipados", "macos", "android",
        "facebook", "youtube", "tiktok", "instagram", "whatsapp", "telegram",
        "gmail", "google", "e-mail", "bluetooth", "wi-fi", "wifi", "vpn",
        "usb", "gps", "sms", "mms", "pdf", "qr", "sim", "wifi", "ok", "id",
        "api", "url", "html", "http", "https", "x", "ai"
    )

    fun polish(source: String, translated: String): String {
        var out = translated
        if (out.isBlank()) return translated

        if (!source.contains("  ")) out = out.replace(DOUBLE_SPACE, " ")

        out = capitalizeFirstIfSourceCapitalized(source, out)
        return out
    }

    private fun capitalizeFirstIfSourceCapitalized(source: String, out: String): String {
        val srcFirst = source.firstOrNull { it.isLetter() } ?: return out
        if (!srcFirst.isUpperCase()) return out
        if (source == source.uppercase()) return out // chuoi IN HOA toan bo: de nguyen

        val wm = Regex("\\p{L}+").find(out) ?: return out
        val w = wm.value
        if (w.first().isUpperCase()) return out
        val lw = w.lowercase()
        if (lw in PROPER_NOUNS) return out
        // Khoi dau cau den khoang trang dau tien ("Wi-Fi", "QR Code"...)
        val headEnd = out.indexOfFirst { it.isWhitespace() }.let { if (it < 0) out.length else it }
        val head = out.substring(0, headEnd)
        if (head.lowercase() in PROPER_NOUNS || Regex("\\b[a-z]\\.").containsMatchIn(head)) return out
        return out.replaceRange(wm.range, w.replaceFirstChar { it.uppercaseChar() })
    }
}
