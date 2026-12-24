package com.zai.apktranslator.log

import android.content.Intent
import android.graphics.Typeface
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
 * Hộp thoại XEM LOG LỖI (v2.1.0) — dùng chung cho MainActivity và
 * ApkModeActivity:
 *  - Hiển thị 48.000 ký tự cuối của file log (font mono, cho phép chọn +
 *    copy tay ngay trong hộp thoại);
 *  - "Gửi log": ACTION_SEND dạng văn bản (không cần FileProvider — mọi app
 *    nhắn tin/email đều nhận được);
 *  - "Xóa log": xóa cả current.log lẫn old.log sau khi xác nhận.
 */
object LogViewer {

    private const val TAIL_CHARS = 48_000

    fun show(activity: AppCompatActivity) {
        activity.lifecycleScope.launch {
            // Lưu ý đặt tên biến: không được trùng "text" — nếu trùng thì
            // trong apply { } của TextView phép gán text = ... sẽ bị Kotlin
            // resolve vào biến cục bộ val này (lỗi "Val cannot be reassigned").
            val logText = withContext(Dispatchers.IO) {
                AppLog.readTail(activity, TAIL_CHARS)
            }
            val display = if (logText.isBlank()) activity.getString(R.string.log_empty) else logText

            val tv = TextView(activity).apply {
                typeface = Typeface.MONOSPACE
                textSize = 11f
                text = display
                setTextIsSelectable(true)
                setPadding(dp(activity, 16), dp(activity, 12), dp(activity, 16), dp(activity, 12))
            }
            val scroll = ScrollView(activity).apply { addView(tv) }

            AlertDialog.Builder(activity)
                .setTitle(R.string.log_viewer_title)
                .setView(scroll)
                .setPositiveButton(R.string.log_share) { _, _ -> share(activity) }
                .setNeutralButton(R.string.log_clear) { _, _ -> confirmClear(activity) }
                .setNegativeButton(android.R.string.ok, null)
                .show()
        }
    }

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

    private fun dp(activity: AppCompatActivity, v: Int): Int =
        (v * activity.resources.displayMetrics.density).toInt()
}
