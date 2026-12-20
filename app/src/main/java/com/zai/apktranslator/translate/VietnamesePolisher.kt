package com.zai.apktranslator.translate

/**
 * Bo "lam mem" chuyen sau cho tieng Viet sau khi ML Kit dich xong.
 *
 * Khac UiGlossary.polish() (dau cau, khoang trang, viet hoa) o cho: lop
 * nay tap trung vao NGU PHAP tieng Viet ma may dich nho thuong sai:
 *
 *  1. Sua thuat ngu theo tu khoa cua ban goc (them so voi PAIR_FIXES cua
 *     UiGlossary) — "mật mã" -> "mật khẩu", "hồ sơ" -> "trang cá nhân"...
 *  2. Bo tu bi lap lai: "của của", "đã đã", "để để"...
 *  3. "các bạn" (xung ho vo ly trong UI) -> "bạn".
 *  4. Viet hoa chu cai dau cau neu ban goc viet hoa (tranh ten rieng/viet tat).
 *
 * Chay TRUOC UiGlossary.polish() trong TranslationEngine.
 */
object VietnamesePolisher {

    // Thuat ngu theo tu khoa ban goc: (tu khoa, loi dich can sua, ket qua chuan)
    private val SOURCE_TERM_FIXES = listOf(
        Triple("password", Regex("(?i)\\bmật mã\\b"), "mật khẩu"),
        Triple("profile", Regex("(?i)\\bhồ sơ(?: cá nhân)?\\b"), "trang cá nhân"),
        Triple("download", Regex("(?i)\\btải về\\b"), "tải xuống"),
        Triple("email", Regex("(?i)\\bthư điện tử\\b"), "email"),
        Triple("update", Regex("(?i)\\bnâng cấp\\b"), "cập nhật"),
        Triple("account", Regex("(?i)\\btài khoản của người dùng\\b"), "tài khoản")
    )

    // Tu bi lap lai do loi cua may dich: "của của", "đã đã"...
    private val DUPLICATED_WORD = Regex(
        "\\b(của|đã|để|là|và|các|những|này|đó|không|được|bị|sẽ|cần|muốn|thì|này|vậy|nữa|ra|theo|cho|từ|khi)\\b\\s+\\1\\b",
        RegexOption.IGNORE_CASE
    )

    // "các bạn" xung ho vo van trong giao diện -> "bạn"
    private val CAC_BAN = Regex("\\bcác bạn\\b", RegexOption.IGNORE_CASE)

    fun deepPolish(source: String, translated: String): String {
        var out = translated
        if (out.isBlank()) return translated

        val lower = source.lowercase()
        for ((kw, wrong, fixed) in SOURCE_TERM_FIXES) {
            if (lower.contains(kw)) out = wrong.replace(out) { mm ->
                val firstLetter = mm.value.firstOrNull { it.isLetter() }
                if (firstLetter != null && firstLetter.isUpperCase()) {
                    fixed.replaceFirstChar { it.uppercaseChar() }
                } else fixed
            }
        }

        // Bo tu lap lai (chay 2 lan de bat "của của của")
        out = out.replace(DUPLICATED_WORD, "$1")
        out = out.replace(DUPLICATED_WORD, "$1")

        out = out.replace(CAC_BAN, "bạn")

        // Viet hoa chu cai dau cau neu ban goc viet hoa
        out = capitalizeFirstIfSourceCapitalized(source, out)

        return out
    }

    private fun capitalizeFirstIfSourceCapitalized(source: String, out: String): String {
        val srcFirst = source.firstOrNull { it.isLetter() } ?: return out
        if (!srcFirst.isUpperCase()) return out
        if (source == source.uppercase()) return out // da duoc xu ly IN HOA o UiGlossary

        val wm = Regex("\\p{L}+").find(out) ?: return out
        val w = wm.value
        if (w.first().isUpperCase()) return out
        if (w.lowercase() in PROPER_NOUN_GUARD || UiGlossary.isProperNoun(w.lowercase())) return out
        // Khoi dau cau den khoang trang dau tien ("Wi-Fi", "QR Code"...)
        val headEnd = out.indexOfFirst { it.isWhitespace() }.let { if (it < 0) out.length else it }
        if (out.substring(0, headEnd).lowercase() in PROPER_NOUN_GUARD) return out
        if (UiGlossary.isProperNoun(out.substring(0, headEnd).lowercase())) return out
        return out.replaceRange(wm.range, w.replaceFirstChar { it.uppercaseChar() })
    }

    // Danh sach nho nhung tu viet tat nen giu nguyen viet thuong khi dau cau
    private val PROPER_NOUN_GUARD = hashSetOf(
        "iphone", "ipad", "imessage", "ios", "facebook", "youtube", "tiktok",
        "instagram", "zalo", "gmail", "google", "e-mail", "x"
    )
}
