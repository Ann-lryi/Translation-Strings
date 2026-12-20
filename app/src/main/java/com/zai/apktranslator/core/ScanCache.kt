package com.zai.apktranslator.core

/**
 * Bộ nhớ đệm kết quả quét + parse giữa 2 màn hình.
 *
 * Trước đây MainActivity quét 1 lần, rồi màn hình dịch quét LẠI từ đầu
 * (đọc + parse toàn bộ XML, tuần tự từng tệp) -> người dùng phải chờ 2 lần.
 * Với tệp lớn (strings.xml tiếng Trung có thể > 1MB, hàng nghìn chuỗi),
 * đây là phần lớn thời gian chờ trước khi dịch.
 *
 * Giờ kết quả parse được giữ lại trong RAM: bấm "Bắt đầu dịch" là chạy
 * ngay, không đọc lại tệp. Nếu tệp trên đĩa có thay đổi, hash nội dung
 * trong checkpoint key vẫn đảm bảo chuỗi thay đổi sẽ được dịch lại đúng.
 */
object ScanCache {

    @Volatile private var key: String? = null
    @Volatile private var files: List<Pair<ResFile, List<TranslatableUnit>>> = emptyList()

    fun store(uriKey: String, parsed: List<Pair<ResFile, List<TranslatableUnit>>>) {
        key = uriKey
        files = parsed
    }

    /** Trả về true nếu kết quả quét cho thư mục này còn dùng được. */
    fun matches(uriKey: String): Boolean = key == uriKey

    fun files(): List<Pair<ResFile, List<TranslatableUnit>>> = files

    fun clear() {
        key = null
        files = emptyList()
    }
}
