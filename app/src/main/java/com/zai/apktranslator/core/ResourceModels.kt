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
     */
    val checkpointKey: String
        get() = "$fileRelPath#$name#$qualifier#${originalBody.hashCode()}"
}
