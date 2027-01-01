package com.zai.apktranslator

import android.app.Activity
import android.app.Application
import android.os.Bundle
import android.view.ViewGroup
import com.google.android.material.color.DynamicColors
import com.zai.apktranslator.ui.applyEdgeToEdgeInsets
import dagger.hilt.android.HiltAndroidApp

/**
 * v2.6.0 — APPLICATION CLASS của app (đăng ký trong AndroidManifest).
 *
 * Nhiệm vụ 1 (v2.6.0): bật MATERIAL YOU (màu động) cho toàn app trên Android
 * 12+ — màu chủ đạo theo wallpaper của người dùng. DynamicColors áp
 * ThemeOverlay lên từng Activity dùng theme Material3; Android 11 trở xuống
 * giữ nguyên bảng màu tĩnh của app (không crash, không đổi giao diện — đúng
 * nguyên tắc "không bao giờ chặn" của app).
 *
 * Nhiệm vụ 2 (v3.0.0): wire EDGE-TO-EDGE cho MỌI màn hình tại MỘT chỗ duy
 * nhất — targetSdk 35 (Android 15) ép nội dung vẽ tràn ra sau status bar +
 * navigation bar trong suốt, navigationBarColor bị bỏ qua và adjustResize
 * KHÔNG còn co window khi bàn phím mở. Mỗi Activity khi tạo được padding theo
 * WindowInsets (thanh hệ thống + bàn phím IME) trên container
 * android.R.id.content — không cần sửa từng màn hình, Activity thêm sau tự
 * có. onActivityCreated chạy SAU setContentView nên container đã sẵn sàng,
 * còn insets thật được dispatch lúc view gắn vào cửa sổ (sau onCreate) nên
 * listener luôn kịp nhận. Trên Android < 15 window không bị ép edge-to-edge,
 * framework tự fit — insets về 0 → padding về đúng gốc, không đổi gì.
 *
 * Nhiệm vụ 3 (v3.0.0): @HiltAndroidApp — gốc đồ thị phụ thuộc Hilt
 * (SingletonComponent): di/AppModule.kt cung cấp singleton dùng chung
 * (OkHttp client / SettingsStore / bộ nhớ dịch / UpdateChecker); Activity
 * đánh dấu @AndroidEntryPoint bơm phụ thuộc qua @Inject.
 */
@HiltAndroidApp
class App : Application() {

    override fun onCreate() {
        super.onCreate()
        DynamicColors.applyToActivitiesIfAvailable(this)
        registerActivityLifecycleCallbacks(object : ActivityLifecycleCallbacks {
            override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) {
                // v3.0.0 — targetSdk 35: padding insets cho toàn bộ nội dung
                // màn hình (ui/EdgeToEdge.kt) — thay thế adjustResize vốn
                // chết khi edge-to-edge, bàn phím mở thì phần danh sách có
                // layout_weight=1 tự co, ô nhập luôn nhìn thấy.
                activity.findViewById<ViewGroup>(android.R.id.content)?.let {
                    activity.applyEdgeToEdgeInsets(it)
                }
            }

            override fun onActivityStarted(activity: Activity) {}
            override fun onActivityResumed(activity: Activity) {}
            override fun onActivityPaused(activity: Activity) {}
            override fun onActivityStopped(activity: Activity) {}
            override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) {}
            override fun onActivityDestroyed(activity: Activity) {}
        })
    }
}
