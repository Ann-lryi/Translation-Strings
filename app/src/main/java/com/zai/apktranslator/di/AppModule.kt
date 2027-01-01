package com.zai.apktranslator.di

import android.content.Context
import com.zai.apktranslator.store.SettingsStore
import com.zai.apktranslator.store.TranslationMemory
import com.zai.apktranslator.translate.onlineHttpClient
import com.zai.apktranslator.update.UpdateChecker
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import okhttp3.OkHttpClient
import javax.inject.Singleton

/**
 * v3.0.0 — HILT MODULE chính của app: cung cấp các phụ thuộc dùng chung toàn
 * ứng dụng như SINGLETON (một instance cho cả vòng đời process) thay vì mỗi
 * màn hình tự tạo mới như trước:
 *
 *  - OkHttpClient: 1 client duy nhất dùng chung pool kết nối + HTTP/2 —
 *    trước đây [com.zai.apktranslator.translate.onlineHttpClient] tạo client
 *    mới mỗi lần gọi (UpdateChecker, ApkModeActivity...), mỗi client một pool
 *    thread riêng phí tài nguyên.
 *  - SettingsStore: DataStore Preferences đọc/ghi cài đặt — DataStore dưới
 *    lòng vốn là singleton-per-file, bọc một instance duy nhất tránh nhiều
 *    reader cùng mở một file.
 *  - TranslationMemory: Room DB mở đúng MỘT lần (có dự phòng kho RAM nếu
 *    DB hỏng — nguyên tắc "không bao giờ chết" của app giữ nguyên).
 *  - UpdateChecker: tái dùng client chung, kiểm tra bản cập nhật GitHub.
 *
 * Các Activity đánh dấu @AndroidEntryPoint bơm trực tiếp qua @Inject; màn
 * hình chưa bơm vẫn tự tạo như cũ (răng dần — không bắt buộc đổi toàn bộ
 * một lần, đúng tinh thần "không bao giờ chặn" của app).
 */
@Module
@InstallIn(SingletonComponent::class)
object AppModule {

    @Provides
    @Singleton
    fun provideHttpClient(): OkHttpClient = onlineHttpClient()

    @Provides
    @Singleton
    fun provideSettingsStore(@ApplicationContext context: Context): SettingsStore =
        SettingsStore(context)

    @Provides
    @Singleton
    fun provideTranslationMemory(@ApplicationContext context: Context): TranslationMemory =
        TranslationMemory.open(context)

    @Provides
    @Singleton
    fun provideUpdateChecker(client: OkHttpClient): UpdateChecker =
        UpdateChecker(client)
}
