package com.zai.apktranslator.core

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract

/**
 * Quet cac tep XML trong thu muc duoc chon qua SAF (Storage Access Framework).
 * Nguoi dung chi can chon thu muc values/ (co chua strings.xml, arrays.xml...).
 */
object ResScanner {

    data class ScannedFile(
        val uri: Uri,
        val displayName: String,
        val relPath: String
    )

    fun listXmlFiles(context: Context, treeUri: Uri): List<ScannedFile> {
        val out = ArrayList<ScannedFile>()
        return runCatching {
            val cr = context.contentResolver
            val rootId = DocumentsContract.getTreeDocumentId(treeUri)
            val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, rootId)
            val projection = arrayOf(
                DocumentsContract.Document.COLUMN_DOCUMENT_ID,
                DocumentsContract.Document.COLUMN_DISPLAY_NAME
            )
            cr.query(childrenUri, projection, null, null, null)?.use { c ->
                while (c.moveToNext()) {
                    val docId = c.getString(0) ?: continue
                    val name = c.getString(1) ?: continue
                    if (!name.endsWith(".xml", ignoreCase = true)) continue
                    val docUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, docId)
                    out.add(ScannedFile(docUri, name, name))
                }
            }
            out.sortedBy { it.displayName }
        }.getOrDefault(emptyList())
    }

    fun readText(context: Context, uri: Uri): String? = runCatching {
        context.contentResolver.openInputStream(uri)?.bufferedReader(Charsets.UTF_8)?.use {
            it.readText()
        }
    }.getOrNull()
}
