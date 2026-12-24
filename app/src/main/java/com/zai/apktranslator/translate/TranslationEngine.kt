package com.zai.apktranslator.translate

import com.zai.apktranslator.core.AaptSanitizer
import com.zai.apktranslator.core.EscapeMode
import com.zai.apktranslator.core.PlaceholderProtector
import com.zai.apktranslator.core.QuoteWrapper
import com.zai.apktranslator.core.TranslatableUnit
import com.zai.apktranslator.qa.QaChecks
import com.zai.apktranslator.qa.QaSink

/**
 * Neu boi worker khi bo dich that bai thuc su (loi / echo ban goc / ket qua
 * van con chu Han). Worker se KHONG luu checkpoint cho don vi nay — lan
 * chay sau (hoac luot sweep thu lai cuoi cung) se tu dong dich lai. Khac voi
 * return null = "khong can dich" (giu nguyen ban goc, tinh la skip hop le).
 */
class TranslateFailedException(val preview: String) :
    Exception("Bo dich that bai: ${preview.take(60)}")

/**
 * Engine dich 1 don vi (1 than <string> / <item>) theo quy trinh an toan aapt.
 *
 * v1.6.0 — nang cap lon theo ke hoach kiem chung (Phase 0-2 + 4):
 *
 *  1. Boc tach placeholder / xliff / entity / CDATA / email / @string/ / URL
 *     / emoji thanh token giu nguyen 100% (may dich khong nhin thay).
 *  2. CHE DO MAT NA (mac diem BAT, chia se cau dao): thay moi token bang mat
 *     na co so {0}, {1}... roi gui CA CAU cho bo dich — bo dich thay nguyen
 *     canh cau thay vi tung manh ("of" trong "Page %d of %d" khong the dich
 *     dung). Ket qua duoc kiem tra: moi mat na xuat hien dung 1 lan, khong
 *     sot ky tu la; khong hop le thi thu kieu mat na ke tiep roi ROI VE CAT
 *     DOAN nhu cu. Cau dao MaskHealth dung CHUNG giua moi worker: qua 40 mau
 *     ma ti le that bai > 30% thi tu tat mat na cho phien.
 *  3. Thu tu tra tu dien moi (sua D2): tu dien nguoi dung -> sach cu (Trung)
 *     -> tu dien UI (chi nguon en/zh — sua D10 ngay trong engine) -> giu
 *     nguyen -> bo dich.
 *  4. Chu IN HOA ngan chi duoc "giu nguyen" voi chu Latin ASCII (sua D1:
 *     chu Han/Thai/Hindi/Hangul khong phan biet hoa/thuong — truoc day bi
 *     coi la viet tat nen BI GIU NGUYEN, khong dich).
 *  5. '%' don le chi duoc nhan doi khi chuoi THUC SU la chuoi dinh dang
 *     (co placeholder hoac %% — sua D7: "50% off" doc bang getString(id)
 *     khong format, nhan doi se hien "%%" tren man hinh).
 *  6. Ghep lai dung thu tu, chuyen placeholder nhieu tham so sang dang dinh
 *     vi tren TOAN BO chuoi (sua D13), them khoang trang quanh token cho
 *     nguon khong dau cach (sua D3), escape an toan aapt (sua D15: & tho).
 *  7. CONG QA (Phase 4, mac diem BAT): kiem tra bat bien ky thuat
 *     (QaChecks) — vi pham ERROR thi KHONG xuat ban dich (tra null => giu
 *     ban goc de tep van build duoc); WARN ghi vao bao cao can soat (qaSink).
 *
 * v1.8.0 — bai hoc tu file that string_origin.xml/string_dich.xml (loi
 * SAVE_TARGET_MISSING khi dong goi lai):
 *  8. QUY UOC ESCAPE THEO TEP (D18): EscapeMode.PLAIN (tep xuat tho tu
 *     NP Manager/arsc — dau nhay RAW, gan nhu khong backslash) thi KHONG
 *     un-escape \'/\" truoc khi dich, KHONG escape lai khi ghep, KHONG nhan
 *     doi '%' — dung quy uoc cua tep nguon. AAPT giu hanh vi cu.
 *  9. ROUTER TRUNG (D22): doan co chu Han ma nguon chinh khac zh duoc dua
 *     sang bo dich zh rieng [zhTranslator] — sua "92 chuoi van con tieng
 *     Trung" trong file that (nguon chon "en" nhung tep Chromium fork co
 *     chuoi Trung thuan: 投屏, 设备列表...). That bai thi roi ve tu dien
 *     offline nhu cu.
 *
 * Tra ve null neu chuoi khong can dich (skip hop le). Nem
 * [TranslateFailedException] neu bo dich that bai — worker KHONG luu
 * ket qua gia (lan sau tu dich lai).
 *
 * v2.2.0 — HO TRO CAP NGON NGU BAT KY (khong con co dinh tieng Viet):
 *  - [targetLang] truyen vao ro rang; khi != "vi": bo qua UiGlossary /
 *    Phrasebook / VietnamesePolisher / tu dien Trung ( cac lop nay chi ra
 *    tieng Viet) va ap dung [TargetPolisher] chung thay vao. Tu dien
 *    nguoi dung van uu tien cao nhat (nguoi dung biet minh muon gi).
 *  - Kiem tra "da la ngon ngu dich chua" chuyen sang [TargetLanguage]
 *    (vo chu + stopword) thay cho chi check tieng Viet.
 */
class TranslationEngine(
    private val translator: TextTranslator,
    private val skipAlreadyVietnamese: Boolean = true,
    private val maskPolicy: MaskPolicy = SHARED_MASK_POLICY,
    private val userGlossary: UserGlossary? = null,
    private val qaSink: QaSink? = null,
    // v1.8.0: bo dich Trung->Viet rieng cho cac doan chu Han khi nguon chinh
    // khong phai "zh" (xem translateZhCore). Mac dinh null = hanh vi cu.
    private val zhTranslator: TextTranslator? = null,
    // v2.2.0: ngon ngu dich cuoi cung — "vi" (mac dinh, tuong thich nguoc)
    // hoac bat ky ma ML Kit ho tro ("en", "es", "ja"...).
    private val targetLang: String = "vi"
) {

    companion object {
        // Chuoi chi la tham chieu tai nguyen: @string/x, @android:string/y...
        private val PURE_REF = Regex("^@(?:[\\w.]+:)?[\\w./-]+$")

        // Chuoi dinh dang: %1$s %d %.2f... (khong co dau cach)
        private val FORMAT_SPEC = Regex("^%(?:\\d+\\$)?[-+#0,]*\\d*(?:\\.\\d+)?[a-zA-Z]$")

        // Nguon la tieng Trung (TranslateLanguage.CHINESE == "zh")
        private const val LANG_ZH = "zh"

        /**
         * Mat na mac diem BAT voi MOT cau dao MaskHealth dung CHUNG cho moi
         * engine/worker — dung thiet ke cua ke hoach (dem chung toan phien).
         * Kieu BRACE thu truoc, BRACKET_HASH thu sau; ca hai hong thi roi ve
         * cat doan nhu cu (khong bao gio chan quy trinh).
         */
        private val SHARED_MASK_POLICY = MaskPolicy(
            listOf(MaskStyle.BRACE, MaskStyle.BRACKET_HASH)
        )
    }

    /**
     * Tuong thich nguoc v1.5.0: Activity cu goi
     * `TranslationEngine(translator, sourceLang)` — giu nguyen call site,
     * mat na + cong QA tu dong BAT qua mac diem.
     */
    constructor(translator: TextTranslator, sourceLang: String) : this(
        translator,
        skipAlreadyVietnamese = true,
        maskPolicy = SHARED_MASK_POLICY
    )

    private val lang: String get() = translator.sourceLang
    private val english: Boolean get() = lang == "en"

    suspend fun translateUnit(unit: TranslatableUnit): String? {
        val out = translateUnitUnchecked(unit) ?: return null
        // v1.8.0: cong QA biet che do PLAIN de bo qua kiem tra dau nhay
        // escape (dau nhay RAW la quy uoc cua tep, khong phai loi).
        val plain = unit.escapeMode == EscapeMode.PLAIN
        val issues = QaChecks.check(unit.originalBody, out, lang, unit.formatted, plain, targetLang)
        if (issues.isNotEmpty()) qaSink?.report(unit, out, issues)
        // Bat bien ky thuat bi vi pham -> KHONG xuat ban dich nay (giu ban
        // goc de aapt build duoc — chuoi co the con tieng nguon nhung khong
        // ai bi nham ban dich sai la dung).
        return if (QaChecks.hasErrors(issues)) null else out
    }

    private suspend fun translateUnitUnchecked(unit: TranslatableUnit): String? {
        if (!unit.translatable) return null
        val q = QuoteWrapper.split(unit.originalBody)
            ?: return translateBody(unit.originalBody, unit)
        // Chuoi boc trong dau nhay kep (aapt dung de giu khoang trang dau/cuoi):
        // giu nguyen vo boc, chi dich phan ben trong (sua D12 — truoc day vo
        // boc bi escape thanh \" nen UI hien dau nhay that).
        val inner = translateBody(q.inner, unit) ?: return null
        return q.lead + "\"" + inner + "\"" + q.tail
    }

    private suspend fun translateBody(body: String, unit: TranslatableUnit): String? {
        val trimmed = body.trim()
        if (trimmed.isEmpty()) return null
        if (PURE_REF.containsMatchIn(trimmed)) return null

        // v1.8.0 (D18): che do PLAIN giu nguyen dau nhay/gach cheo RAW cua tep
        // nguon — khong un-escape truoc khi dich, khong escape lai khi ghep.
        val plain = unit.escapeMode == EscapeMode.PLAIN

        val pb = PlaceholderProtector.split(body, unescapeQuotes = !plain)

        val hasLetters = pb.segments.any { s -> s.any { it.isLetter() } }
        if (!hasLetters) return null

        // Da o ngon ngu dich roi thi bo qua (chay lai tren tep da dich).
        // v2.2.0: ho tro moi ngon ngu dich (vo chu + stopword), khong chi Viet.
        if (skipAlreadyVietnamese &&
            pb.segments.any { TargetLanguage.looksLikeTarget(targetLang, it) }
        ) return null

        // v1.6.0 (D7): '%' don le chi bi nhan doi khi chuoi THUC SU la chuoi
        // dinh dang (co placeholder hoac %%). Chuoi thuong ("50% off") doc
        // bang getString(id) khong format, nhan doi se hien "%%" tren man hinh.
        // Che do PLAIN (tep arsc tho) khong nhan doi '%' — do la quy uoc aapt.
        val usesFormat = !plain && pb.tokens.any { it == "%%" || FORMAT_SPEC.matches(it) }
        val escapePercent = (unit.formatted ?: true) && usesFormat
        val positional = unit.formatted != false

        translateMasked(pb, unit, escapePercent, plain)?.let {
            return if (positional) AaptSanitizer.positionify(it) else it
        }
        return translateBySegments(pb, unit, escapePercent, positional, plain)
    }

    // ------------------------------------------------------------------
    // Che do mat na: dich ca cau
    // ------------------------------------------------------------------
    private suspend fun translateMasked(
        pb: PlaceholderProtector.ProtectedBody,
        unit: TranslatableUnit,
        escapePercent: Boolean,
        plain: Boolean
    ): String? {
        if (maskPolicy.styles.isEmpty() || !maskPolicy.health.enabled()) return null
        // Chuoi co CDATA khong dung mat na (noi dung CDATA co the chua ky tu
        // giong mat na; cat doan co co biet trong/ngoai CDATA an toan hon).
        // Ghi chu: chuoi dong CDATA duoc viet thanh noi chu de tranh ky tu
        // ">" ke ben dau nhay trong ma nguon.
        val cdataOpen = "<![CDATA["
        val cdataClose = "]]" + ">"
        if (pb.tokens.any { it == cdataOpen || it == cdataClose }) return null
        val hasMaskable = pb.tokens.any { !MaskedLines.isBoundary(it) }
        val hasTerms = userGlossary != null &&
            pb.segments.any { userGlossary.find(it, unit.name).isNotEmpty() }
        if (!hasMaskable && !hasTerms) return null
        // Moi doan co chu deu da co ban dich chuan trong tu dien => khong can
        // bo dich, giu hanh vi cu (vi du "Are you sure you want to delete %s?"
        // khi tu dien nguoi dung co du ca cau)
        if (!hasTerms && fullyCoveredByGlossary(pb, unit.name)) return null

        for (style in maskPolicy.styles) {
            val out = MaskedLines.translate(
                pb, style, escapePercent, userGlossary, unit.name, plain
            ) { core -> translateCore(core, unit.name) }
            maskPolicy.health.record(out != null)
            if (out != null) return out
        }
        return null
    }

    /** Moi doan co chu deu tra duoc tu dien nguoi dung / tu dien UI / sach cu
     *  / giu nguyen => khong goi bo dich. */
    private fun fullyCoveredByGlossary(pb: PlaceholderProtector.ProtectedBody, resName: String): Boolean {
        for (seg in pb.segments) {
            if (seg.none { it.isLetter() }) continue
            val core = seg.trim()
            if (resolveGlossary(core, resName) != null) continue
            if (shouldKeepAsIs(core)) continue
            return false
        }
        return true
    }

    // ------------------------------------------------------------------
    // Che do cat doan (du phong khi mat na that bai / chuoi co CDATA)
    // ------------------------------------------------------------------
    private suspend fun translateBySegments(
        pb: PlaceholderProtector.ProtectedBody,
        unit: TranslatableUnit,
        escapePercent: Boolean,
        positional: Boolean,
        plain: Boolean
    ): String {
        val out = ArrayList<String>(pb.segments.size)
        for ((i, seg) in pb.segments.withIndex()) {
            out.add(translateSegment(seg, escapePercent, !pb.inCdata(i), unit.name, plain))
        }
        // Them khoang trang quanh token cho nguon khong dau cach (D3):
        // "已选择%d项" -> "Đã chọn %d mục" chu khong phai "Đã chọn%dmục"
        Spacing.fixAroundTokens(pb.segments, pb.tokens, pb.tokens.indices.toList(), out)
        return AaptSanitizer.assemble(pb, out, positional)
    }

    private suspend fun translateSegment(
        seg: String,
        escapePercent: Boolean,
        xmlEscape: Boolean,
        resName: String,
        plain: Boolean
    ): String {
        if (seg.none { it.isLetter() }) {
            return AaptSanitizer.sanitizeSegment(seg, escapePercent, xmlEscape, plain)
        }

        // Giu khoang trang dau/cuoi cua doan, chi dich phan loi trong
        var a = 0
        while (a < seg.length && seg[a].isWhitespace()) a++
        var b = seg.length
        while (b > a && seg[b - 1].isWhitespace()) b--
        val core = seg.substring(a, b)

        val coreOut = translateCore(core, resName)
        return AaptSanitizer.sanitizeSegment(
            seg.substring(0, a) + coreOut + seg.substring(b),
            escapePercent,
            xmlEscape,
            plain
        )
    }

    /**
     * Tra ban dich CHUAN (tu dien / sach cu) cho 1 doan loi trong — KHONG
     * escape (escape do AaptSanitizer lam o gioi doan/ghep).
     */
    private fun resolveGlossary(coreRaw: String, resName: String): String? {
        var core = coreRaw
        // v1.4.0: nguon Trung -> chuan hoa Phan the ve Gian the truoc khi tra
        // tu dien (ML Kit hieu Gian the tot hon nhieu)
        if (lang == LANG_ZH) core = TraditionalToSimplified.convert(core)

        // 1. Tu dien nguoi dung — uu tien cao nhat, ban qua mat na cung duoc
        //    (v2.2.0: ngon ngu giua nguoi dung tu biet — khong gate theo target)
        userGlossary?.lookupExact(core, resName)?.let { return it }

        // v2.2.0: cac tu dien chuan chi ra TIENG VIET — chi dung khi dich ve Viet.
        if (targetLang == "vi") {
            // 2. Sach cu — cau nguyen khu thuong gap (chi nguon Trung)
            if (lang == LANG_ZH) Phrasebook.lookup(core)?.let { return it }

            // 3. Tu dien UI chuan — CHI khi nguon la tieng Anh hoac Trung (sua D10
            //    ngay trong engine: tranh "Gift"/"Tip" dich nham voi nguon Duc,
            //    Bo Dao Nha, Tay Ban Nha...). Ngon ngu khac de bo dich xu ly.
            if (lang == "en" || lang == LANG_ZH) {
                UiGlossary.lookup(core)?.let { return it }
            }
        }

        return null
    }

    /**
     * Dich phan loi 1 doan (da cat khoang trang), KHONG escape: tu dien
     * nguoi dung -> sach cu/tu dien UI (theo ngon ngu) -> giu nguyen -> bo
     * dich (2 lan thu) roi lam mem ket qua.
     */
    private suspend fun translateCore(coreRaw: String, resName: String): String {
        // v1.8.0 (D22): doan co chu Han ma nguon chinh khac Trung -> router
        // sang bo dich zh rieng. Phai chay TRUOC resolveGlossary vi tu dien
        // UI cua luong chinh khong phu chu Han (sua "92 chuoi van con tieng
        // Trung" trong file that khi nguon chon "en").
        if (lang != LANG_ZH && zhTranslator != null && Cjk.hasIdeograph(coreRaw)) {
            translateZhCore(coreRaw, resName)?.let { return it }
        }
        resolveGlossary(coreRaw, resName)?.let { return it }
        if (shouldKeepAsIs(coreRaw)) return coreRaw

        val core = if (lang == LANG_ZH) TraditionalToSimplified.convert(coreRaw) else coreRaw

        // Bo dich that bai thi NEM loi de worker khong luu checkpoint gia —
        // truoc v1.4.0 tra ve ban goc lam chuoi bi dinh nguon mai mai.
        val translated = translator.translate(core) ?: translator.translate(core)
            ?: throw TranslateFailedException(core)
        // Ket qua "null"/rong tuyet doi khong dung lam ban dich
        if (translated.isBlank() || translated == "null") {
            throw TranslateFailedException(core)
        }
        // v2.2.0: lam mem theo ngon ngu dich — Viet giu nguyen quy trinh cu,
        // ngon ngu khac dung TargetPolisher chung (khong dua quy tac Viet vao).
        return if (targetLang == "vi") {
            UiGlossary.polish(
                core,
                VietnamesePolisher.deepPolish(core, translated)
            )
        } else {
            TargetPolisher.polish(core, translated)
        }
    }

    /**
     * v1.8.0: duong dich Trung->Viet rieng (dung bo dich zh cua engine):
     * chuan hoa Phan->Gian, tra tu dien (nguoi dung / sach cu / UI Trung),
     * goi bo dich zh voi guard "van con chu Han". That bai -> tra null de
     * roi ve duong chinh (tu dien offline 1303 muc dam nhan nhu truoc).
     */
    private suspend fun translateZhCore(coreRaw: String, resName: String): String? {
        val core = TraditionalToSimplified.convert(coreRaw)
        userGlossary?.lookupExact(core, resName)?.let { return it }
        if (targetLang == "vi") {
            Phrasebook.lookup(core)?.let { return it }
            UiGlossary.lookup(core)?.let { return it }
        }
        if (shouldKeepAsIs(core)) return core
        val zh = zhTranslator ?: return null
        val out = zh.translate(core) ?: zh.translate(core) ?: return null
        if (out.isBlank() || out == "null") return null
        // Van con chu Han -> coi nhu that bai (roi ve duong chinh)
        if (Cjk.letterCjkRatio(out) > 0.30) return null
        return if (targetLang == "vi") {
            UiGlossary.polish(core, VietnamesePolisher.deepPolish(core, out))
        } else {
            TargetPolisher.polish(core, out)
        }
    }

    /**
     * Bo qua dich cac tu "khong nen dich": chu viet hoa ngan ASCII (OK, VIP,
     * USB...), tu co so (v1.2, 3D), ky hieu don le...
     *
     * v1.6.0 (D1): CHI ap dung voi chu Latin ASCII. Chu khong Latin (Han/
     * Nhat/Han Quoc/Thai/Devanagari...) khong co hoa/thuong — truoc day
     * "core == core.uppercase()" luon dung voi cac chu nay nen chuoi ngan
     * nhu "设置/取消/ตั้งค่า/सेटिंग्स" bi giu nguyen, khong dich.
     *
     * LUU Y (D2): ham nay chay SAU khi tra tu dien (goi tu translateCore /
     * fullyCoveredByGlossary) — "CANCEL" co trong tu dien nen duoc dich
     * thanh "HỦY" thay vi bi giu nguyen nhu truoc.
     */
    private fun shouldKeepAsIs(core: String): Boolean {
        if (core.none { it.isLetter() }) return true
        if (core.any { it.isWhitespace() }) return false
        // Chu khong ASCII (Han, Kana, Hangul, Thai, Devanagari...) luon dua qua dich
        if (core.any { it.isLetter() && it.code > 127 }) return false
        val letters = core.count { it.isLetter() }
        if (core.any { it.isUpperCase() } && core.none { it.isLowerCase() } && letters in 2..6) return true
        if (core.any { it.isDigit() } && letters <= 3) return true
        return false
    }
}
