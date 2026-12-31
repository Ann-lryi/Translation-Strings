package com.zai.apktranslator

import android.app.Application
import com.google.android.material.color.DynamicColors

/**
 * v2.6.0 — APPLICATION CLASS của app (đăng ký trong AndroidManifest).
 *
 * Nhiệm vụ: bật MATERIAL YOU (màu động) cho toàn app trên Android 12+ —
 * màu chủ đạo theo wallpaper của người dùng. DynamicColors áp ThemeOverlay
 * lên từng Activity dùng theme Material3; Android 11 trở xuống giữ nguyên
 * bảng màu tĩnh của app (không crash, không đổi giao diện — đúng nguyên tắc
 * "không bao giờ chặn" của app).
 */
class App : Application() {
    override fun onCreate() {
        super.onCreate()
        DynamicColors.applyToActivitiesIfAvailable(this)
    }
}
