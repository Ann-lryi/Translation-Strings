package com.zai.apktranslator.ui

import android.app.Activity
import android.view.View
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.updatePadding

/**
 * v3.0.0 — targetSdk 35 (Android 15): hệ thống ÉP edge-to-edge cho mọi app
 * nhắm API 35+ — nội dung vẽ tràn ra sau status bar + navigation bar
 * (trong suốt), android:navigationBarColor bị bỏ qua và
 * android:windowSoftInputMode="adjustResize" KHÔNG còn co window khi bàn
 * phím mở. Cách chuẩn theo tài liệu Android: mỗi màn hình tự đọc
 * WindowInsets và padding theo insets (thanh hệ thống + bàn phím IME).
 *
 * Wire tập trung tại App.kt (ActivityLifecycleCallbacks) — container
 * android.R.id.content của từng Activity được padding theo insets.
 *
 * An toàn trên máy cũ (Android < 15): window KHÔNG bị ép edge-to-edge
 * (decorFitsSystemWindows mặc định = true), framework đã tự fit — root
 * nhận insets hệ thanh = 0 nên padding về đúng padding gốc, không đổi gì.
 *
 * Padding gốc của container được CỘNG thêm, không ghi đè: chụp padding gốc
 * đúng một lúc gắn listener, mỗi lần dispatch insets sau đều tính lại từ
 * gốc nên bàn phím mở/đóng nhiều lần không bị tích luỹ.
 *
 * IME: bottom = max(thanh điều hướng, bàn phím) — bàn phím mở thì phần
 * danh sách có layout_weight=1 tự co, ô nhập liệu luôn nhìn thấy (thay thế
 * adjustResize vốn chết khi edge-to-edge).
 */
fun Activity.applyEdgeToEdgeInsets(root: View) {
    val baseLeft = root.paddingLeft
    val baseTop = root.paddingTop
    val baseRight = root.paddingRight
    val baseBottom = root.paddingBottom
    ViewCompat.setOnApplyWindowInsetsListener(root) { v, insets ->
        val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
        val ime = insets.getInsets(WindowInsetsCompat.Type.ime())
        v.updatePadding(
            left = baseLeft + bars.left,
            top = baseTop + bars.top,
            right = baseRight + bars.right,
            bottom = baseBottom + maxOf(bars.bottom, ime.bottom)
        )
        WindowInsetsCompat.CONSUMED
    }
}
