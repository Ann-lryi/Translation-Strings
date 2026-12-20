package com.zai.apktranslator.translate

import com.zai.apktranslator.core.AaptSanitizer
import com.zai.apktranslator.core.PlaceholderProtector
import com.zai.apktranslator.core.TranslatableUnit

/**
 * Neu boi worker khi ML Kit that bai thuc su (loi / echo ban goc / ket qua
 * van con chu Han). Worker se KHONG luu checkpoint cho don vi nay — lan chay
 * sau (hoac luot sweep thu lai cuoi cung) se tu dong dich lai. Khac voi
 * return null = "khong can dich" (giu nguyen ban goc, tinh la skip hop le).
 */
class TranslateFailedException(val preview: String) :
    Exception("ML Kit that bai: ${preview.take(60)}")

/**
 * Engine dich 1 don vi (1 than <string> / <item>) theo quy trinh an toan aapt
 * da kiem chung tren ban dich thuc te:
 *
 *  1. Boc tach placeholder / xliff / entity / escape / @string/ / URL thanh
 *     token giu nguyen (may dich khong nhin thay).
 *  2. Neu nguon la tieng Trung: chuyen Phan the -> Gian the (OpenCC) TRUOC
 *     khi tra tu dien / goi may dich — ML Kit chi hieu tot chu Gian the.
 *  3. Cau nguyen khu thuong gap tra sach cu (Phrasebook) ngay lap tuc.
 *  4. Nhan ngan pho bien tra tu dien UI chuan ngay lap tuc (UiGlossary co
 *     ca tu dien Trung->Viet ZH_TERMS).
 *  5. Cac doan con lai dich bang ML Kit (AI local) roi lam mem ket qua 2 lop
 *     (VietnamesePolisher + UiGlossary) cho tu nhien.
 *  6. Ghep lai dung thu tu, giu khoang trang dau/cuoi.
 *  7. Chuyen placeholder nhieu tham so sang dang dinh vi (%1$s, %2$d...).
 *  8. Escape dau nhay, '%%' cho phan tram don le... de aapt build khong loi.
 *
 * QUAN TRONG v1.4.0 — sua loi giu nguyen tieng Trung hang loat:
 *  - Luat "giu nguyen chu viet tat IN HOA" (OK, VIP, USB) TRUOC DAY ap dung
 *    ca voi chu Han vi chu Han khong phan biet hoa/thuong (core ==
 *    core.uppercase() luon dung) => moi chuoi Trung ngan (<= 6 chu, khong
 *    dau cach) nhu "设置/取消/确定/返回" bi GIU NGUYEN, khong dich. Nay chi
 *    ap dung voi chu Latin.
 *  - ML Kit that bai thi nem TranslateFailedException de worker khong luu
 *    tien do gia — lan sau tu dich lai, thay vi "co dinh" ban goc Trung.
 *
 * Tra ve null neu chuoi khong can dich (giu nguyen ban goc — skip hop le).
 */
class TranslationEngine(
    private val translator: MlKitTranslator,
    private val sourceLang: String = "",
    private val skipAlreadyVietnamese: Boolean = true
) {

    companion object {
        // Chuoi chi la tham chieu tai nguyen: @string/x, @android:string/y...
        private val PURE_REF = Regex("^@(?:[\\w.]+:)?[\\w./-]+$")

        // Nguon la tieng Trung (TranslateLanguage.CHINESE == "zh")
        private const val LANG_ZH = "zh"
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
        var core = seg.substring(a, b)

        // v1.4.0: nguon Trung -> chuan hoa Phan the ve Gian the truoc khi
        // tra tu dien / goi may dich (ML Kit hieu Gian the tot hon nhieu).
        if (sourceLang == LANG_ZH) core = TraditionalToSimplified.convert(core)

        // Buoc 3: sach cu — cau nguyen khu thuong gap (dai hon tu dien UI)
        Phrasebook.lookup(core)?.let { phrase ->
            return AaptSanitizer.sanitizeSegment(
                seg.substring(0, a) + phrase + seg.substring(b),
                escapePercent
            )
        }

        // Buoc 4: tu dien UI chuan — ket qua giong nguoi ban giao, khong can
        // ML Kit (nhan "Settings", "Followers", "设置", "取消", "确定"...)
        UiGlossary.lookup(core)?.let { gloss ->
            return AaptSanitizer.sanitizeSegment(
                seg.substring(0, a) + gloss + seg.substring(b),
                escapePercent
            )
        }

        // Buoc 5: ML Kit dich AI local. That bai thi NEM loi de worker khong
        // luu checkpoint gia (lan sau tu dich lai) — truoc day tra ve ban
        // goc Trung lam ket qua "thanh cong" nen chuoi bi dinh Trung mai mai.
        val translated = translator.translate(core)
            ?: throw TranslateFailedException(core)
        if (translated.isBlank() || translated == "null") {
            throw TranslateFailedException(core)
        }

        // Buoc 6: tu nhien hoa 2 lop — sua thuat ngu, bo tu lap, viet hoa dau
        // cau (VietnamesePolisher) roi dau cau/khoang trang/viet hoa (UiGlossary)
        val coreOut = UiGlossary.polish(core, VietnamesePolisher.deepPolish(core, translated))

        return AaptSanitizer.sanitizeSegment(
            seg.substring(0, a) + coreOut + seg.substring(b),
            escapePercent
        )
    }

    /**
     * Bo qua dich cac tu "khong nen dich": chu viet hoa ngan (OK, APP, VIP,
     * USB...), tu co chua so (v1.2, 3D), ky hieu don le...
     *
     * v1.4.0: CAC LUAT NAY CHI AP DUNG VOI CHU LATIN. Chu Han/Nhat/Han Quoc
     * khong phan biet hoa/thuong — truoc day "core == core.uppercase()" luon
     * dung voi chu Trung nen moi chuoi Trung ngan (设置, 取消, 立即下载...)
     * bi coi la "viet tat" va bi giu nguyen => ra file toan tieng Trung.
     */
    private fun shouldKeepAsIs(seg: String): Boolean {
        val core = seg.trim()
        if (core.none { it.isLetter() }) return true
        // Chu khong Latin (Han/Nhat/Han Quoc/Thai/Arabic...) luom dua qua dich
        if (Cjk.hasCjkOrKana(core)) return false
        if (core.none { it.isWhitespace() }) {
            val letters = core.count { it.isLetter() }
            if (core == core.uppercase() && letters in 2..6) return true
            if (core.any { it.isDigit() } && letters <= 3) return true
        }
        return false
    }
}
