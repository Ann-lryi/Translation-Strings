package com.zai.apktranslator.core

/**
 * Loai don vi co the dich trong tep tai nguyen Android.
 */
enum class ResKind {
    STRING,       // <string name="...">...</string>
    ARRAY_ITEM,   // <item> ben trong <string-array>
    PLURAL_ITEM   // <item quantity="..."> ben trong <plurals>
}

/**
 * Quy uoc escape cua tep nguon (v1.8.0) — bai hoc tu file that
 * string_origin.xml / string_dich.xml (loi SAVE_TARGET_MISSING khi dong goi
 * lai bang NP Manager):
 *
 *  - AAPT : tep sinh ra boi chuoi cong cu aapt/apktool — dau nhay va ky tu
 *           dac biet duoc escape bang backslash (\', ", \n...). Ban dich
 *           phai duoc escape lai theo chuan aapt truoc khi ghep.
 *  - PLAIN: tep la ban xuat "tho" tu cac cong cu sua arsc (NP Manager...):
 *           dau nhay giu nguyen RAW, gan nhu khong co backslash (file that:
 *           chi 3 escape / 9306 chuoi). Neu engine van them \" hay \' vao
 *           ban dich thi tep xuat LECH quy uoc — cac trinh phan tich khi
 *           dong goi lai doc khong giong nhau va co the bao loi.
 */
enum class EscapeMode { AAPT, PLAIN }

/**
 * Mot tep XML tai nguyen (vi du values/strings.xml) doc duoi dang van ban thuan.
 * Giu nguyen raw text de sau khi dich chi "may" lai phan than tag, moi thu khac
 * (comment, thu tu thuoc tinh, khoang trang...) giu nguyen tung byte.
 */
data class ResFile(
    val uriString: String,
    val displayName: String,
    val relPath: String,
    val rawText: String
)

/**
 * Mot don vi dich: than (body) cua <string>, hoac cua tung <item> trong
 * string-array / plurals. bodyStart/bodyEnd la vi tri than trong rawText.
 *
 * translatable=false se duoc giu nguyen. formatted=false thi ky tu '%' duoc
 * coi la ky tu thuong (khong doi thanh '%%').
 *
 * escapeMode (v1.8.0): quy uoc escape cua tep chua don vi nay — ResParser tu
 * phat hien theo ti le backslash trong cac than; mac dinh AAPT cho don vi
 * dung tay/unit test (giu hanh vi aapt nhu cac ban truoc).
 */
data class TranslatableUnit(
    val fileRelPath: String,
    val kind: ResKind,
    val name: String,
    val qualifier: String,
    val bodyStart: Int,
    val bodyEnd: Int,
    val originalBody: String,
    val translatable: Boolean,
    val formatted: Boolean?,
    val escapeMode: EscapeMode = EscapeMode.AAPT
) {
    /**
     * Khoa luu tien do. Co kem hash cua noi dung goc nen neu tep goc thay doi
     * thi chuoi do se duoc dich lai tu dong.
     *
     * v1.6.0 — sua loi D17: khoa co kem PHIEN BAN PIPELINE. Nang so nay moi
     * khi logic dich thay doi cho ra ket qua khac, de ban dich do pipeline
     * cu tao ra khong con duoc dung lai nhu "da dich". Ket qua can biet:
     * lan chay DAU TIEN sau nang cap se dich lai TU DAU (tep progress.jsonl
     * cu khong bi xoa — co the xoa bang nut "Xoa tien do").
     */
    val checkpointKey: String
        get() = "$fileRelPath#$name#$qualifier#${originalBody.hashCode()}#p$PIPELINE_VERSION"

    companion object {
        /**
         * v2 (v1.6.0): sua D1-D15 + che do mat na + cong QA.
         * v3 (v1.7.0): ap D8/D9/D10 (camelCase + PAIR_FIX ranh gioi tu +
         *              tu dien UI phan ngon ngu).
         * v4 (v1.8.0): quy uoc escape theo tep (PLAIN/AAPT) + token entity
         *              kep + token xuong dong RAW + token {tu_khoa} + router
         *              Trung + chia chuoi dai — ket qua pipeline v3 khong
         *              tai su dung (loi SAVE_TARGET_MISSING da chung minh).
         */
        const val PIPELINE_VERSION = 4
    }
}
