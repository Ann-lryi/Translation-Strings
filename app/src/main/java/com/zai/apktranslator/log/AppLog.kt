package com.zai.apktranslator.log

import android.content.Context
import android.content.Intent
import android.os.Build
import android.util.Log
import java.io.File
import java.io.PrintWriter
import java.io.StringWriter
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Trình ghi log toàn cục của app (v2.1.0).
 *
 * Vì sao cần: app chạy trực tiếp trên điện thoại của người dùng, trước đây
 * rất nhiều vị trí nuốt lỗi câm (runCatching không ghi gì) — người dùng chỉ
 * thấy hộp thoại "Có lỗi: ..." mà không có dữ liệu kỹ thuật nào để chẩn
 * đoán. AppLog ghi MỌI lỗi (kèm stack trace) vào file
 * `filesDir/logs/current.log` trong bộ nhớ riêng của app, đồng thời bắt cả
 * lỗi CRASH toàn cục qua UncaughtExceptionHandler.
 *
 * Nguyên tắc thiết kế:
 *  - Ghi bất đồng bộ qua MỘT thread duy nhất ("applog") — không bao giờ
 *    chặn UI, không tranh chấp khi 4 worker cùng ghi, các dòng luôn đúng
 *    thứ tự thời gian.
 *  - File xoay vòng: current.log vượt ~1.2MB thì đổi tên thành old.log và
 *    bắt đầu file mới — tổng dung lượng log không vượt quá ~2.4MB.
 *  - Không yêu cầu quyền storage nào (filesDir riêng của app, app gỡ là
 *    log biến mất — không rác bộ nhớ ngoài).
 *  - Khi app CRASH thì ghi ĐỒNG BỘ ngay (thread ghi bất đồng bộ có thể đã
 *    chết) rồi mới trao quyền cho handler mặc định của hệ thống.
 */
object AppLog {

    private const val TAG = "ApkTranslator"
    private const val CURRENT = "current.log"
    private const val OLD = "old.log"
    private const val MAX_CURRENT_BYTES = 1_200_000L
    private const val MAX_STACK_CHARS = 6_000

    @Volatile private var logDir: File? = null
    private val crashHookInstalled = AtomicBoolean(false)

    // Một thread duy nhất ghi log — đúng thứ tự, không race giữa các worker.
    private val io = Executors.newSingleThreadExecutor { r ->
        Thread(r, "applog").apply { isDaemon = true }
    }

    private fun stamp(): String =
        SimpleDateFormat("MM-dd HH:mm:ss.SSS", Locale.US).format(Date())

    // ------------------------------------------------------------------
    // API chính
    // ------------------------------------------------------------------

    /** Gọi 1 lần mỗi khi mở app (MainActivity / ApkModeActivity — idempotent). */
    fun init(context: Context) {
        val app = context.applicationContext
        if (logDir == null) {
            logDir = File(app.filesDir, "logs").apply { mkdirs() }
        }
        installCrashHandler()
        i("SESSION", sessionHeader(app))
    }

    fun i(tag: String, msg: String) = async('I', tag, msg, null)

    fun w(tag: String, msg: String) = async('W', tag, msg, null)

    fun e(tag: String, msg: String, tr: Throwable? = null) = async('E', tag, msg, tr)

    private fun async(level: Char, tag: String, msg: String, tr: Throwable?) {
        when (level) {
            'I' -> Log.i(TAG, "[$tag] $msg")
            'W' -> Log.w(TAG, "[$tag] $msg", tr)
            else -> Log.e(TAG, "[$tag] $msg", tr)
        }
        io.execute { appendLine(level, tag, msg, tr) }
    }

    // ------------------------------------------------------------------
    // Ghi file
    // ------------------------------------------------------------------

    private fun appendLine(level: Char, tag: String, msg: String, tr: Throwable?) {
        val d = logDir ?: return
        runCatching {
            rotateIfNeeded(d)
            File(d, CURRENT).appendText(format(level, tag, msg, tr), Charsets.UTF_8)
        }
    }

    private fun format(level: Char, tag: String, msg: String, tr: Throwable?): String {
        val sb = StringBuilder(192)
        sb.append(stamp()).append(' ').append(level).append('/').append(tag)
            .append(": ").append(msg.replace('\n', ' '))
        if (tr != null) sb.append('\n').append(stackOf(tr))
        sb.append('\n')
        return sb.toString()
    }

    private fun stackOf(tr: Throwable): String {
        val sw = StringWriter()
        tr.printStackTrace(PrintWriter(sw))
        val s = sw.toString()
        return if (s.length <= MAX_STACK_CHARS) s
        else s.take(MAX_STACK_CHARS) + "\n...(stack bị cắt bớt)"
    }

    private fun rotateIfNeeded(d: File) {
        val f = File(d, CURRENT)
        if (f.length() <= MAX_CURRENT_BYTES) return
        File(d, OLD).delete()
        f.renameTo(File(d, OLD))
    }

    private fun sessionHeader(context: Context): String {
        val v = runCatching {
            val pi = context.packageManager.getPackageInfo(context.packageName, 0)
            val code = if (Build.VERSION.SDK_INT >= 28) {
                pi.longVersionCode
            } else {
                @Suppress("DEPRECATION") pi.versionCode.toLong()
            }
            "v" + pi.versionName + " (code " + code + ")"
        }.getOrDefault("v?")
        return "BẮT ĐẦU PHIÊN — ApkTranslator " + v +
                " | Android " + Build.VERSION.RELEASE +
                " (SDK " + Build.VERSION.SDK_INT + ")" +
                " | " + Build.MANUFACTURER + " " + Build.MODEL
    }

    // ------------------------------------------------------------------
    // Bắt crash toàn cục
    // ------------------------------------------------------------------

    private fun installCrashHandler() {
        if (!crashHookInstalled.compareAndSet(false, true)) return
        val def = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { t, e ->
            // Crash: ghi đồng bộ ngay, không đi qua thread "applog".
            appendLine('E', "CRASH", "thread=" + t.name + ": " +
                    (e.message ?: e.javaClass.name), e)
            def?.uncaughtException(t, e)
        }
    }

    // ------------------------------------------------------------------
    // Đọc / xóa / chia sẻ (dùng bởi LogViewer)
    // ------------------------------------------------------------------

    fun dir(context: Context): File =
        logDir ?: File(context.applicationContext.filesDir, "logs").apply { mkdirs() }

    fun file(context: Context): File = File(dir(context), CURRENT)

    /**
     * Đọc N ký tự CUỐI của log — đủ để chẩn đoán mà không nhồi hàng MB vào
     * dialog. Đọc toàn file (tối đa ~2.4MB) rồi cắt đuôi, cắt tại đầu dòng
     * kế để không đứt giữa dòng.
     */
    fun readTail(context: Context, maxChars: Int = 48_000): String {
        val f = file(context)
        if (!f.exists() || f.length() == 0L) return ""
        return runCatching {
            val s = f.readText(Charsets.UTF_8)
            if (s.length <= maxChars) s
            else {
                val nl = s.indexOf('\n', s.length - maxChars)
                val head = if (nl > 0) nl + 1 else s.length - maxChars
                "…(bỏ qua phần đầu cũ — bản đầy đủ trong file log)…\n" +
                        s.substring(head)
            }
        }.getOrDefault("")
    }

    fun clear(context: Context) {
        val d = dir(context)
        runCatching {
            File(d, CURRENT).delete()
            File(d, OLD).delete()
        }
    }

    /**
     * Chia sẻ log dạng VĂN BẢN qua ACTION_SEND — không cần FileProvider nên
     * mọi app nhận tin (Gmail, Zalo, Messenger…) đều mở được.
     */
    fun shareIntent(context: Context): Intent {
        val text = readTail(context, 300_000).ifBlank { "(log trống)" }
        return Intent(Intent.ACTION_SEND)
            .setType("text/plain")
            .putExtra(Intent.EXTRA_SUBJECT, "ApkTranslator log — " + stamp())
            .putExtra(Intent.EXTRA_TEXT, text)
    }
}
