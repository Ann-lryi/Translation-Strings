package com.zai.apktranslator.store

import android.content.Context
import org.json.JSONObject
import java.io.BufferedWriter
import java.io.File
import java.io.FileWriter
import java.io.PrintWriter

/**
 * Luu tien do dich vao tep progress.jsonl (mỗi dòng 1 JSON {"k":key,"v":value}).
 *
 * Giup tinh nang "dich tiep": thoat app, tat may, lan sau mo lai van bo qua
 * nhung chuoi da dich va dich tiep phan co lai. Khoa da kem hash noi dung
 * goc nen tep goc thay doi se tu dong dich lai chuoi do.
 *
 * v1.3.1 — sua diem nghen toc do:
 *  - Truoc day PrintWriter dung autoFlush=true: moi chuoi deu ghi dia 1 lan
 *    trong khi put() giu khoa synchronized -> cac worker phai doi nhau ghi
 *    dia, dich cham di. Ma flush-theo-lo trong code thanh dead code.
 *  - Gio: ghi vao bo dem (BufferedWriter), chi dua xuong dia moi 25 dong
 *    (mat toi da 25 chuoi tien do neu app bi tat dot ngot — chap nhan duoc,
 *    dich tiep se lam lai 25 chuoi do). Flush day du khi tam dung / dung /
 *    xong — deu tren luong IO.
 */
class CheckpointStore(context: Context) {

    companion object {
        private const val FLUSH_EVERY = 25
    }

    private val file = File(context.filesDir, "progress.jsonl")
    private val map = HashMap<String, String>()
    private var writer: PrintWriter? = null
    private var sinceFlush = 0

    @Synchronized
    fun load() {
        map.clear()
        if (!file.exists()) return
        runCatching {
            file.useLines { lines ->
                for (ln in lines) {
                    if (ln.isBlank()) continue
                    runCatching {
                        val obj = JSONObject(ln)
                        val v = obj.getString("v")
                        // Tu "chua" tien do cu: gia tri "null" la ket qua loi cua
                        // ML Kit phien ban truoc -> bo qua de dich lai chuoi do.
                        if (v == "null") return@runCatching
                        map[obj.getString("k")] = v
                    }
                }
            }
        }
    }

    @Synchronized
    fun get(key: String): String? = map[key]

    @Synchronized
    fun put(key: String, value: String) {
        // Khong bao gio luu ket qua loi "null" cua ML Kit vao tien do.
        if (value == "null") return
        map[key] = value
        val w = writer
            ?: PrintWriter(BufferedWriter(FileWriter(file, true)), false).also { writer = it }
        w.println(JSONObject().put("k", key).put("v", value).toString())
        if (++sinceFlush >= FLUSH_EVERY) {
            runCatching { w.flush() }
            sinceFlush = 0
        }
    }

    @Synchronized
    fun flush() {
        runCatching { writer?.flush() }
        sinceFlush = 0
    }

    @Synchronized
    fun clear() {
        runCatching { writer?.close() }
        writer = null
        map.clear()
        file.delete()
    }

    fun size(): Int = map.size
}
