package com.zai.apktranslator.translate

import java.util.concurrent.atomic.AtomicInteger

/**
 * DONG CO TU DIEN TRUNG->VIET NGOAI TUYEN — V1.5.0.
 *
 * Vi sao co bo nay: ML Kit tai mo hinh dich qua ha tang Google Play
 * Services (Firebase). Tren thiet bi khong co/lo GMS, viec tai mo hinh
 * that bai vinh vien — v1.4.0 bi chan toan bo quy trinh dich va chi con
 * ~190 nhan UI chinh xac. Bo nay khep lai khoang trong do:
 *
 *  1. TU DIEN LON: 1303 muc Trung->Viet (du lieu sinh da gop san ca
 *     280 nhan UI cua UiGlossary nen khong con trung lap), nam o
 *     ZhDictData1.kt + ZhDictData2.kt; ham dich mo rong (phan doan
 *     khop dai nhat + dao nguoc so hu) nam o ZhDictionaryExt.kt.
 *  2. PHAN DOAN KHOP DAI NHAT: cau dai duoc cat thanh tu, dich tung
 *     tu theo tu dien, ghep lai dung thu tu; chu Han chua co trong
 *     tu dien duoc GIU NGUYEN vi tri (khong bao gio lam lech cau).
 *  3. DAO NGUOC SO HU: "我的订单" -> "Đơn hàng của tôi" (Trung dat
 *     so hu TRUOC danh tu, tieng Viet dat SAU).
 *  4. CHAY 100% OFFLINE: khong mang, khong Google Play Services,
 *     khong phu thuoc ML Kit — nhanh, xac dinh, lap lai duoc.
 *
 * Du lieu nen DEFLATE (raw) + Base64; mo dong = "key=value"
 * (key la chu Han, value la ban dich Viet). Sinh tu dong boi
 * scripts/gen_zh_dictionary_v15.py — KHONG sua tay du lieu blob.
 */
object ZhDictionary {

    /** So doan van ban con du chu Han sau khi phan doan (thong ke). */
    val partialSegments = AtomicInteger(0)

    internal fun inflateToString(b64: String): String {
        val data = android.util.Base64.decode(b64, android.util.Base64.NO_WRAP)
        val inflater = java.util.zip.Inflater()
        inflater.setInput(data)
        val out = java.io.ByteArrayOutputStream(data.size * 4)
        val buf = ByteArray(8192)
        while (!inflater.finished()) {
            val n = inflater.inflate(buf)
            if (n > 0) {
                out.write(buf, 0, n)
            } else if (inflater.needsInput() || inflater.needsDictionary()) {
                break
            }
        }
        inflater.end()
        return out.toString("UTF-8")
    }

    internal fun parsePairs(raw: String): Map<String, String> {
        val m = HashMap<String, String>(1400)
        for (line in raw.split('\n')) {
            if (line.isEmpty()) continue
            val i = line.indexOf('=')
            if (i <= 0) continue
            m[line.substring(0, i)] = line.substring(i + 1)
        }
        return m
    }

    /** Tu dien day du 1303 muc Trung->Viet (gop 2 phan du lieu). */
    internal val EXTRA: Map<String, String> by lazy {
        val merged = HashMap<String, String>(1400)
        merged.putAll(parsePairs(inflateToString(ZhDictData1.DICT_PART1_B64)))
        merged.putAll(parsePairs(inflateToString(ZhDictData2.DICT_PART2_B64)))
        merged
    }
}