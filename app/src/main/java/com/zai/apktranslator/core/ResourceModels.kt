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
    val formatted: Boolean?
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
         * v2 (v1.6.0): sua D1-D15 + che do mat na + cong QA — ket qua pipeline
         * v1 (v1.5.0 tro ve truoc) khong duoc tai su dung.
         * v3 (v1.7.0): ap D8/D9/D10 (camelCase + PAIR_FIX ranh gioi tu +
         * tu dien UI phan ngon ngu) — ket qua pipeline v2 khong tai su dung.
         */
        const val PIPELINE_VERSION = 3
    }
}
