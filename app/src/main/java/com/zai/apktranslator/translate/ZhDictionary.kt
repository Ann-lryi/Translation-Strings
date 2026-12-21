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
 *  1. TU DIEN LON: 1303 muc bo sung + 280 nhan UI trong UiGlossary =
 *     1583 muc Trung->Viet. Them ~268 cau Trung thong dung tra sach.
 *  2. PHAN DOAN KHOP DAI NHAT: cau dai duoc cat thanh tu, dich tung
 *     tu theo tu dien, ghep lai dung thu tu; chu Han chua co trong
 *     tu dien duoc GIU NGUYEN vi tri (khong bao gio lam lech cau).
 *  3. DAO NGUOC SO HU: "我的订单" -> "Đơn hàng của tôi" (Trung dat
 *     so hu TRUOC danh tu, tieng Viet dat SAU).
 *  4. CHAY 100% OFFLINE: khong mang, khong Google Play Services,
 *     khong phu thuoc ML Kit — nhanh, xac dinh, lap lai duoc.
 *
 * Sinh tu dong boi scripts/gen_zh_dictionary_v15.py — KHONG sua tay
 * cac muc duoi day; them muc moi vao scripts/zh_words_*.py roi chay
 * lai generator. 
 */
object ZhDictionary {

    /** So doan van ban con du chu Han sau khi phan doan (thong ke). */
    val partialSegments = AtomicInteger(0)

    private const val MAX_SEG = 10
    private const val MAX_INPUT = 400
    private const val MAX_PHRASE_LEN = 200

    // Dau cau Trung -> Latin (gan truc tiep vao tu truoc do)
    private val PUNCT_CLOSE: Map<Char, String> = mapOf(
        '。' to ".", '，' to ",", '？' to "?", '！' to "!", '；' to ";",
        '：' to ":", '、' to ",", '）' to ")", '】' to "]", '》' to "\"",
        '”' to "\"", '’' to "'", '～' to "~"
    )
    private val PUNCT_OPEN: Map<Char, String> = mapOf(
        '（' to "(", '【' to "[", '《' to "\"", '“' to "\"", '‘' to "'"
    )

    // Cac dang "cua ..." duoc dao ve CUOI cuom danh tu (so hu Tieng Viet)
    private val POSSESSIVE_FORMS = hashSetOf(
        "của tôi", "của bạn", "của anh", "của em", "của anh ấy",
        "của cô ấy", "của nó", "của chúng tôi", "của chúng ta",
        "của họ", "của các bạn", "của mọi người", "của quý khách",
        "của người dùng"
    )

    private val TRAILING_PUNCT = Regex("(…|\\.{3}|[!?:;,.。！？；：，])$")
    private const val QUOTE_CHARS = "\"'“”‘’«»"

    // --------------------------------------------------------------
    // GIAI NEN DU LIEU (raw DEFLATE + Base64 — khong can mang)
    // --------------------------------------------------------------
    private fun inflateToString(b64: String): String {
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

    private fun parsePairs(raw: String): Map<String, String> {
        val m = HashMap<String, String>(1600)
        for (line in raw.split('\n')) {
            if (line.isEmpty()) continue
            val i = line.indexOf('=')
            if (i <= 0) continue
            m[line.substring(0, i)] = line.substring(i + 1)
        }
        return m
    }

    private val EXTRA: Map<String, String> by lazy { parsePairs(inflateToString(DICT_DATA_B64)) }
    private val PHRASES_ZH: Map<String, String> by lazy { parsePairs(inflateToString(PHRASE_DATA_B64)) }

    // --------------------------------------------------------------
    // TU DIEN BO SUNG (gop them voi UiGlossary.ZH_TERMS khi chay)
    // --------------------------------------------------------------
    // --------------------------------------------------------------
    // DU LIEU TU DIEN — nen DEFLATE + Base64 (giam ~60% dung luong).
    // Mo dong = "key=value" (key la chu Han, value la ban dich Viet).
    // --------------------------------------------------------------
    private const val DICT_DATA_B64 =
    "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"

    private const val PHRASE_DATA_B64 =