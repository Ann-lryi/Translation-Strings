package com.zai.apktranslator.store

import java.security.MessageDigest

/**
 * Kho lưu trữ trừu tượng cho bộ nhớ dịch — tách khỏi Room để unit test JVM
 * chạy được mà không cần thiết bị (giống cách TextTranslator tách khỏi ML Kit).
 */
interface MemoryStore {
    fun get(key: String): String?
    fun put(key: String, value: String)
    fun size(): Int
    fun clear()
}

/** Kho bộ nhớ tạm trong RAM — dùng cho test và làm phương án dự phòng an toàn. */
class VolatileMemoryStore : MemoryStore {
    private val map = HashMap<String, String>()
    override fun get(key: String): String? = map[key]
    override fun put(key: String, value: String) { map[key] = value }
    override fun size(): Int = map.size
    override fun clear() = map.clear()
}

/**
 * v2.3.0 — BỘ NHỚ DỊCH (Translation Memory — tính năng 2 + 10).
 *
 * Bản dịch của một chuỗi được lưu theo khóa = hash(SHA-256) của VĂN BẢN GỐC
 * + CẶP NGÔN NGỮ (nguồn>đích). Nhờ vậy khi người dùng dịch một APK khác (hoặc
 * phiên bản mới hơn của cùng APK) mà chứa chuỗi giống hệt, app trả kết quả
 * NGAY LẬP TỨC với chất lượng/đoạn văn GIỐNG NHAU như lần trước — không cần
 * gọi lại AI, không tốn thời gian, đảm bảo tính NHẤT QUÁT giữa các phiên bản.
 *
 * Lưu ý thiết kế:
 *  - Khóa KHÔNG phụ thuộc file/tài nguyên — chỉ phụ thuộc nội dung + cặp
 *    ngôn ngữ, nên tái sử dụng xuyên app và xuyên phiên bản.
 *  - Bản dịch do người dùng sửa tay (màn hình xem trước) cũng được ghi vào
 *    đây — các lần dịch sau tự áp dụng bản sửa đó cho chuỗi giống hệt.
 *  - "null" / chuỗi rỗng không bao giờ được ghi (giữ quy ước của
 *    CheckpointStore: không lưu kết quả rác).
 */
class TranslationMemory(private val store: MemoryStore) {

    /** Khóa lưu: "tm|<nguon>><dich>|<sha256(để tránh ký tự đặc biệt)>". */
    fun translationKey(sourceLang: String, targetLang: String, text: String): String =
        "tm|$sourceLang>$targetLang|" + sha256Hex(text)

    /** Tra bản dịch đã lưu cho đúng cặp ngôn ngữ; null = chưa có (dịch mới). */
    fun lookup(sourceLang: String, targetLang: String, text: String): String? {
        if (text.isBlank()) return null
        return store.get(translationKey(sourceLang, targetLang, text))
    }

    /** Ghi bản dịch mới vào bộ nhớ (bản dịch hợp lệ mới ghi). */
    fun remember(sourceLang: String, targetLang: String, text: String, translation: String) {
        if (text.isBlank() || translation.isBlank() || translation == "null") return
        store.put(translationKey(sourceLang, targetLang, text), translation)
    }

    fun size(): Int = store.size()
    fun clear() = store.clear()

    companion object {
        /**
         * SHA-256 hex viết thường (chuẩn JVM) — ổn định giữa các phiên bản
         * JVM và không chứa ký tự đặc biệt nên an toàn làm khóa.
         */
        fun sha256Hex(text: String): String {
            val md = MessageDigest.getInstance("SHA-256")
            val digest = md.digest(text.toByteArray(Charsets.UTF_8))
            val sb = StringBuilder(digest.size * 2)
            for (b in digest) {
                val v = b.toInt() and 0xFF
                sb.append("0123456789abcdef"[v ushr 4])
                sb.append("0123456789abcdef"[v and 0x0F])
            }
            return sb.toString()
        }

        /**
         * Mở bộ nhớ dịch backed bởi Room DB (tính năng 10). Nếu DB lỗi (hiếm:
         * ổ đĩa hỏng, DB hỏng cấu trúc) thì DỰ PHÒNG về kho RAM — pipeline
         * không bao giờ chết vì bộ nhớ dịch (nguyên tắc an toàn của app).
         */
        fun open(context: android.content.Context): TranslationMemory {
            return try {
                TranslationMemory(RoomTranslationMemoryStore(TranslationDb.get(context).dao()))
            } catch (_: Exception) {
                TranslationMemory(VolatileMemoryStore())
            }
        }
    }
}
