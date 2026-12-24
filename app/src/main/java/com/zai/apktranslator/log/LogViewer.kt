package com.zai.apktranslator.log

import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.style.AbsoluteSizeSpan
import android.text.style.ForegroundColorSpan
import android.text.style.StyleSpan
import android.view.Gravity
import android.view.ViewGroup
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import com.zai.apktranslator.R
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Hộp thoại XEM LOG LỖI phiên bản "terminal tối" (v2.1.1) — học theo cách
 * làm của các công cụ lớn (MT Manager: xem log nền tối, phân biệt mức độ
 * bằng màu; bảng màu GitHub Dark chuẩn mực của dự án mã nguồn mở):
 *
 *  - NỀN TỐI + font mono, mỗi dòng được TÔ MÀU theo mức độ:
 *      I -> xám sáng, W -> vàng, E/CRASH -> đỏ (stack -> xám nhạt).
 *  - TIÊU ĐỀ hiển thị thống kê: tổng dòng • số cảnh báo • số lỗi — mở lên
 *    là biết ngay app có bao nhiêu vấn đề.
 *  - 3 CHIP LỌC: "Tất cả" / "Cảnh báo +" (W+E) / "Chỉ lỗi" (E) — đúng nhịp
 *    chẩn đoán: liếc lỗi trước, đọc chi tiết sau.
 *  - Giữ nguyên khả năng v2.1.0: chọn + copy tay trong hộp thoại, "Gửi log"
 *    dạng văn bản qua ACTION_SEND, "Xóa log" sau khi xác nhận.
 *
 * Phần logic phân tích/lọc nằm ở LogFormat.kt (thuần Kotlin, có unit test
 * JVM) — file này chỉ là LỚP HIỂN THỊ mỏng, không chứa quy tắc nghiệp vụ.
 *
 * LƯU Ý KHI SỬA (đã từng gây lỗi compile v2.1.0):
 *  - Đặt tên biến cục bộ KHÁC "text" — nếu trùng thì phép gán
 *    text = ... trong apply {} của TextView resolve vào biến cục bộ.
 *  - Quy đổi dp->px chỉ qua hàm cục bộ px(v) — không đặt biến tên "dp"
 *    (Float) rồi gọi dp(12) như hàm.
 */
object LogViewer {

    private const val TAIL_CHARS = 48_000

    // ---- Bảng màu GitHub Dark ----
    private const val BG_TERMINAL = 0xFF1E1E28.toInt()
    private const val C_TIMESTAMP = 0xFF6E7787.toInt()
    private const val C_INFO = 0xFFC9D1D9.toInt()
    private const val C_WARN = 0xFFE3B341.toInt()
    private const val C_ERROR = 0xFFF85149.toInt()
    private const val C_STACK = 0xFF8B949E.toInt()
    private const val C_STACK_ERR = 0xFFC9A5A5.toInt()
    private const val C_CHIP_TEXT = 0xFF9AA0AC.toInt()
    private const val C_CHIP_ACTIVE_BG = 0xFF2E3A52.toInt()
    private const val C_CHIP_ACTIVE_TEXT = 0xFF7FB3FF.toInt()
    private const val C_CHIP_BORDER = 0xFF3A4050.toInt()

    fun show(activity: AppCompatActivity) {
        activity.lifecycleScope.launch {
            val logText = withContext(Dispatchers.IO) {
                AppLog.readTail(activity, TAIL_CHARS)
            }
            val entries = LogFormat.parse(logText)
            if (entries.isEmpty()) {
                AlertDialog.Builder(activity)
                    .setTitle(R.string.log_viewer_title)
                    .setMessage(R.string.log_empty)
                    .setPositiveButton(android.R.string.ok, null)
                    .show()
                return@launch
            }
            showTerminal(activity, entries)
        }
    }

    // ------------------------------------------------------------------
    // UI chính: chip lọc + vùng terminal tối
    // ------------------------------------------------------------------

    private fun showTerminal(activity: AppCompatActivity, entries: List<LogEntry>) {
        fun px(v: Int): Int =
            (v * activity.resources.displayMetrics.density).toInt()

        var minLevel = 'I'

        // --- hàng chip lọc ---
        val chipRow = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(px(12), px(8), px(12), px(4))
            gravity = Gravity.CENTER_VERTICAL
        }
        val scrollChips = HorizontalScrollView(activity).apply {
            isHorizontalScrollBarEnabled = false
            addView(chipRow)
        }

        // --- vùng terminal ---
        val terminal = TextView(activity).apply {
            typeface = Typeface.MONOSPACE
            textSize = 11f
            setTextIsSelectable(true)
            setBackgroundColor(BG_TERMINAL)
            setPadding(px(12), px(10), px(12), px(16))
        }
        val scrollBody = ScrollView(activity).apply { addView(terminal) }

        val root = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(BG_TERMINAL)
            addView(scrollChips)
            addView(
                scrollBody,
                LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, terminalMaxHeight(activity)
                )
            )
        }

        fun renderBody() {
            val visible = LogFormat.filter(entries, minLevel)
            terminal.setText(colorize(visible))
        }

        fun renderChips() {
            chipRow.removeAllViews()
            val specs = listOf(
                Triple('I', R.string.log_filter_all, minLevel == 'I'),
                Triple('W', R.string.log_filter_warn, minLevel == 'W'),
                Triple('E', R.string.log_filter_error, minLevel == 'E'),
            )
            for ((level, labelRes, active) in specs) {
                val chip = TextView(activity).apply {
                    typeface = Typeface.DEFAULT_BOLD
                    textSize = 12f
                    setPadding(px(14), px(6), px(14), px(6))
                    setTextColor(if (active) C_CHIP_ACTIVE_TEXT else C_CHIP_TEXT)
                    setText(labelRes)
                    background = chipBackground(px(18).toFloat(), px(1), active)
                    setOnClickListener {
                        minLevel = level
                        renderChips()
                        renderBody()
                    }
                }
                chipRow.addView(chip, LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply { marginEnd = px(8) })
            }
        }

        val st = LogFormat.stats(entries)
        AlertDialog.Builder(activity)
            .setTitle(activity.getString(R.string.log_stats_fmt, st.total, st.warns, st.errors))
            .setView(root)
            .setPositiveButton(R.string.log_share) { _, _ -> share(activity) }
            .setNeutralButton(R.string.log_clear) { _, _ -> confirmClear(activity) }
            .setNegativeButton(android.R.string.ok, null)
            .show()

        renderChips()
        renderBody()
    }

    // ------------------------------------------------------------------
    // Tô màu từng mục theo mức độ
    // ------------------------------------------------------------------

    private fun colorize(entries: List<LogEntry>): SpannableStringBuilder {
        val sb = SpannableStringBuilder()
        for ((index, e) in entries.withIndex()) {
            if (index > 0) sb.append('\n')

            val head = e.headerLine()
            val headStart = sb.length
            val timeEnd = headStart + e.time.length
            val levelColor = when (e.level) {
                'W' -> C_WARN
                'E' -> C_ERROR
                else -> C_INFO
            }
            sb.append(head)
            sb.setSpan(
                ForegroundColorSpan(C_TIMESTAMP), headStart, timeEnd,
                Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
            )
            sb.setSpan(
                ForegroundColorSpan(levelColor), timeEnd, sb.length,
                Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
            )
            sb.setSpan(
                StyleSpan(if (e.level == 'E') Typeface.BOLD else Typeface.NORMAL),
                timeEnd, sb.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
            )

            e.stack?.let { stack ->
                val stackStart = sb.length + 1 // +1 cho ký tự \n sắp thêm
                sb.append('\n').append(stack)
                val stackColor = if (e.level == 'E') C_STACK_ERR else C_STACK
                sb.setSpan(
                    ForegroundColorSpan(stackColor), stackStart, sb.length,
                    Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
                )
                sb.setSpan(
                    AbsoluteSizeSpan(10, true), stackStart, sb.length,
                    Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
                )
            }
        }
        return sb
    }

    // ------------------------------------------------------------------
    // Chip lọc (GradientDrawable bo góc — không cần drawable XML)
    // ------------------------------------------------------------------

    private fun chipBackground(cornerRadiusPx: Float, strokePx: Int, active: Boolean): GradientDrawable =
        GradientDrawable().apply {
            cornerRadius = cornerRadiusPx
            setColor(if (active) C_CHIP_ACTIVE_BG else Color.TRANSPARENT)
            setStroke(strokePx, C_CHIP_BORDER)
        }

    private fun terminalMaxHeight(activity: AppCompatActivity): Int =
        (activity.resources.displayMetrics.heightPixels * 0.58f).toInt()

    // ------------------------------------------------------------------
    // Chia sẻ / xóa (giữ hành vi v2.1.0)
    // ------------------------------------------------------------------

    private fun share(activity: AppCompatActivity) {
        runCatching {
            activity.startActivity(
                Intent.createChooser(
                    AppLog.shareIntent(activity),
                    activity.getString(R.string.log_share)
                )
            )
        }
    }

    private fun confirmClear(activity: AppCompatActivity) {
        AlertDialog.Builder(activity)
            .setMessage(R.string.log_clear_confirm)
            .setPositiveButton(R.string.yes) { _, _ ->
                AppLog.clear(activity)
                Toast.makeText(activity, R.string.log_cleared, Toast.LENGTH_SHORT).show()
            }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }
}
