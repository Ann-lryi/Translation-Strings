package com.zai.apktranslator.log

/**
 * Định dạng + phân tích log (v2.1.1) — LÕI THUẦN KOTLIN, không import
 * android.* — để chạy được trong unit test JVM (nguyên tắc "học từ các dự
 * án mã nguồn mở": phần logic phải tách khỏi framework và được khóa bằng
 * test, phần UI chỉ là lớp mỏng).
 *
 * Định dạng dòng do AppLog.format() ghi ra:
 *     12-24 15:03:01.123 E/ApkScan: thông báo một dòng (newline -> space)
 *     <các dòng stack trace theo sau — thuộc về mục nhật ký đứng trước>
 * Một mục nhật ký = 1 dòng đầu + 0..n dòng stack.
 */
data class LogEntry(
    /** Chuỗi thời gian gốc, vd "12-24 15:03:01.123". */
    val time: String,
    /** Mức độ: 'I' | 'W' | 'E'. */
    val level: Char,
    /** Nhãn ghi log, vd "ApkScan" | "CRASH". */
    val tag: String,
    /** Thông báo một dòng (AppLog đã thay \n bằng space khi ghi). */
    val message: String,
    /** Stack trace (bao gồm cả ký tự \n) hoặc null nếu không có. */
    val stack: String?,
) {
    /** Dòng tiêu đề gốc của mục (dùng khi hiển thị + chia sẻ). */
    fun headerLine(): String = "$time $level/$tag: $message"
}

/** Kết quả thống kê nhanh để hiện ở tiêu đề hộp thoại log. */
data class LogStats(val total: Int, val warns: Int, val errors: Int)

object LogFormat {

    /**
     * Dòng đầu của mục nhật ký: "MM-dd HH:mm:ss.SSS L/TAG: msg".
     * TAG không chứa ':' (AppLog ghi nhãn không dấu cách), mức chỉ là I/W/E.
     */
    private val HEADER = Regex(
        """^(\d{2}-\d{2} \d{2}:\d{2}:\d{2}\.\d{3}) ([IWE])/([^:\s]{1,64}): (.*)$"""
    )

    /**
     * Phân tích văn bản log thành danh sách mục nhật ký. Bền bỉ với dữ
     * liệu xấu: dòng không khớp sẽ được gắn làm stack của mục đứng trước,
     * nếu chưa có mục nào thì bỏ qua — KHÔNG BAO GIỜ ném ngoại lệ.
     */
    fun parse(text: String): List<LogEntry> {
        if (text.isBlank()) return emptyList()
        val out = ArrayList<LogEntry>()
        val stackBuf = StringBuilder()

        fun flushStack(cur: LogEntry?) {
            if (stackBuf.isNotEmpty()) {
                // lineSequence() (ngữ nghĩa split) sinh dòng rỗng ở cuối văn
                // bản có "\n" kết thúc — trim '\n' đầu/cuối rồi nếu stack
                // chỉ toàn dòng trống thì KHÔNG gán (giữ nguyên null) để
                // không tạo stack rỗng "" gây nhiễu khi hiển thị.
                val s = stackBuf.toString().trim('\n')
                if (cur != null && s.isNotEmpty()) {
                    // Gán stack cho mục gần nhất (mục là data class — thay
                    // bằng bản sao có stack).
                    out[out.size - 1] = cur.copy(stack = s)
                }
                stackBuf.setLength(0)
            }
        }

        for (line in text.lineSequence()) {
            val m = HEADER.find(line)
            if (m != null) {
                // Dòng mới bắt đầu một mục → stack cũ thuộc về mục trước.
                val cur = out.lastOrNull()
                flushStack(cur)
                out.add(
                    LogEntry(
                        time = m.groupValues[1],
                        level = m.groupValues[2][0],
                        tag = m.groupValues[3],
                        message = m.groupValues[4],
                        stack = null,
                    )
                )
            } else if (out.isNotEmpty()) {
                stackBuf.append(line).append('\n')
            }
            // out rỗng + dòng không khớp (vd dòng "…(bỏ qua phần đầu cũ)…")
            // → bỏ qua an toàn.
        }
        flushStack(out.lastOrNull())
        return out
    }

    /** Lọc theo mức thấp nhất: giữ 'E' thì chỉ còn lỗi, 'W' giữ W+E, 'I' giữ tất cả. */
    fun filter(entries: List<LogEntry>, minLevel: Char): List<LogEntry> = when (minLevel) {
        'E' -> entries.filter { it.level == 'E' }
        'W' -> entries.filter { it.level != 'I' }
        else -> entries
    }

    fun stats(entries: List<LogEntry>): LogStats = LogStats(
        total = entries.size,
        warns = entries.count { it.level == 'W' },
        errors = entries.count { it.level == 'E' },
    )
}
