package com.zai.apktranslator.store

import android.content.Context
import org.json.JSONObject
import java.io.File
import java.io.FileWriter
import java.io.PrintWriter

/**
 * Luu tien do dich vao tep progress.jsonl (mỗi dòng 1 JSON {"k":key,"v":value}).
 *
 * Giup tinh nang "dich tiep": thoat app, tat may, lan sau mo lai van bo qua
 * nhung chuoi da dich va dich tiep phan con lai. Khoa da kem hash noi dung
 * goc nen tep goc thay doi se tu dong dich lai chuoi do.
 */
class CheckpointStore(context: Context) {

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
        val w = writer ?: PrintWriter(FileWriter(file, true), true).also { writer = it }
        w.println(JSONObject().put("k", key).put("v", value).toString())
        if (++sinceFlush >= 20) {
            w.flush()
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
