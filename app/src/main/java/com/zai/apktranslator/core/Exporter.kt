package com.zai.apktranslator.core

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import java.io.File

/**
 * Xuat ket qua: tao thu muc values-vi/ trong thu muc nguoi dung chon, roi ghi
 * tung tep XML voi ban dich da "may" vao dung vi tri than tag.
 *
 * Nho kiem "splice" tren raw text: comment, thu tu thuoc tinh, khoang trang,
 * cac chuoi chua dich... deu giu nguyen y nhu tep goc.
 */
object Exporter {

    fun createValuesViDir(context: Context, treeUri: Uri): Uri {
        val cr = context.contentResolver
        val rootDoc = DocumentsContract.buildDocumentUriUsingTree(
            treeUri, DocumentsContract.getTreeDocumentId(treeUri)
        )
        val existing = findChild(context, rootDoc, "values-vi")
        if (existing != null) return existing
        val dir = DocumentsContract.createDocument(
            cr, rootDoc, DocumentsContract.Document.MIME_TYPE_DIR, "values-vi"
        ) ?: throw IllegalStateException("Khong tao duoc thu muc values-vi")
        return dir
    }

    private fun findChild(context: Context, parentDoc: Uri, name: String): Uri? {
        return runCatching {
            val cr = context.contentResolver
            val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(
                parentDoc, DocumentsContract.getDocumentId(parentDoc)
            )
            cr.query(
                childrenUri,
                arrayOf(
                    DocumentsContract.Document.COLUMN_DOCUMENT_ID,
                    DocumentsContract.Document.COLUMN_DISPLAY_NAME
                ),
                null, null, null
            )?.use { c ->
                while (c.moveToNext()) {
                    if (name.equals(c.getString(1), ignoreCase = true)) {
                        return DocumentsContract.buildDocumentUriUsingTree(parentDoc, c.getString(0))
                    }
                }
            }
            null
        }.getOrNull()
    }

    /**
     * Ghi 1 tep XML vao thu muc dirUri.
     *
     * v1.7.0 — sua loi xuat lap lai: truoc day moi lan xuat deu goi
     * createDocument nen lan thu hai sinh tep trung ten dang "strings (1).xml"
     * boi SAF tu dong doi ten. Nay: neu tep cung ten da ton tai trong thu muc
     * thi mo lai va GHI DE (che do "wt" — cat tat ve 0 truoc khi ghi).
     */
    fun writeTextFile(context: Context, dirUri: Uri, displayName: String, content: String): Uri {
        val cr = context.contentResolver
        val existing = findChild(context, dirUri, displayName)
        val doc = existing
            ?: DocumentsContract.createDocument(cr, dirUri, "application/xml", displayName)
            ?: throw IllegalStateException("Khong tao duoc tep $displayName")
        val out = cr.openOutputStream(doc, if (existing != null) "wt" else "w")
            ?: throw IllegalStateException("Khong mo duoc tep $displayName de ghi")
        out.use {
            it.write(content.toByteArray(Charsets.UTF_8))
            it.flush()
        }
        return doc
    }

    /**
     * Du phong: khi SAF loi, ghi vao thu muc rieng cua app.
     */
    fun writeLocal(context: Context, displayName: String, content: String): File {
        val dir = File(context.getExternalFilesDir(null) ?: context.filesDir, "values-vi")
        if (!dir.exists()) dir.mkdirs()
        val f = File(dir, displayName)
        f.writeText(content, Charsets.UTF_8)
        return f
    }

    /**
     * Thay the than cac don vi da dich vao raw text goc (duyet tu cuoi ve dau
     * de cac vi tri khong bi doi lech).
     *
     * v1.6.0: uy quyen cho ResSplicer (thuan Kotlin) de test duoc vong
     * "doc -> ghep lai = tep goc" tren JVM khong can Android.
     */
    fun splice(raw: String, units: List<TranslatableUnit>, translations: Map<String, String>): String {
        return ResSplicer.splice(raw, units, translations)
    }
}
