package com.zai.apktranslator.translate

import java.util.concurrent.atomic.AtomicInteger

/**
 * DONG CO TU DIEN TRUNG->VIET NGOAI TUYEN — V1.5.0 (phan 1/3: du lieu).
 *
 * Vi sao co bo nay: ML Kit tai mo hinh dich qua ha tang Google Play
 * Services (Firebase). Tren thiet bi khong co/lo GMS, viec tai mo hinh
 * that bai vinh vien — v1.4.0 bi chan toan bo quy trinh dich va chi con
 * ~190 nhan UI chinh xac. Bo nay khep lai khoang trong do:
 *
 *  1. TU DIEN LON: 1303 muc Trung->Viet (du lieu sinh da gop san ca
 *     280 nhan UI cua UiGlossary nen khong con trung lap). Them ~268
 *     cau Trung thong dung tra sach (ZhPhraseData.kt) — ham dich mo
 *     rong nam trong ZhDictionaryExt.kt.
 *  2. PHAN DOAN KHOP DAI NHAT: cau dai duoc cat thanh tu, dich tung
 *     tu theo tu dien, ghep lai dung thu tu; chu Han chua co trong
 *     tu dien duoc GIU NGUYEN vi tri (khong bao gio lam lech cau).
 *  3. DAO NGUOC SO HU: "我的订单" -> "Đơn hàng của tôi" (Trung dat
 *     so hu TRUOC danh tu, tieng Viet dat SAU).
 *  4. CHAY 100% OFFLINE: khong mang, khong Google Play Services,
 *     khong phu thuoc ML Kit — nhanh, xac dinh, lap lai duoc.
 *
 * Sinh tu dong boi scripts/gen_zh_dictionary_v15.py — KHONG sua tay
 * du lieu blob; them muc moi vao scripts/zh_words_*.py roi chay lai
 * generator.
 *
 * Tach thanh 3 tep de moi tep duoi 25KB: ZhDictionary.kt (du lieu chinh),
 * ZhPhraseData.kt (sach cau), ZhDictionaryExt.kt (ham dich mo rong).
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
        val m = HashMap<String, String>(1600)
        for (line in raw.split('\n')) {
            if (line.isEmpty()) continue
            val i = line.indexOf('=')
            if (i <= 0) continue
            m[line.substring(0, i)] = line.substring(i + 1)
        }
        return m
    }

    /** Tu dien day du: 1303 muc bo sung + toan bo nhan UiGlossary.ZH_TERMS. */
    internal val EXTRA: Map<String, String> by lazy {
        parsePairs(inflateToString(DICT_DATA_B64))
    }

    // --------------------------------------------------------------
    // DU LIEU TU DIEN — nen DEFLATE + Base64 (giam ~60% dung luong).
    // Mo dong = "key=value" (key la chu Han, value la ban dich Viet).
    // --------------------------------------------------------------
    private const val DICT_DATA_B64 =