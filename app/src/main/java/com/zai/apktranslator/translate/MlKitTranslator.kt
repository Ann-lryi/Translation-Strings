package com.zai.apktranslator.translate

import com.google.mlkit.common.model.DownloadConditions
import com.google.mlkit.common.model.RemoteModelManager
import com.google.mlkit.nl.translate.TranslateLanguage
import com.google.mlkit.nl.translate.TranslateRemoteModel
import com.google.mlkit.nl.translate.Translation
import com.google.mlkit.nl.translate.TranslatorOptions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import java.io.Closeable
import java.util.concurrent.atomic.AtomicInteger

/**
 * Bo may dich AI chay NGAY TREN MAY (ML Kit On-Device Translation):
 *  - Mien phi 100%, khong can API key, khong ton tien.
 *  - Lan dau can mang de tai mo hinh nguon + Viet (~30MB/ngon ngu).
 *  - Sau do dich hoan toan offline, nhanh va on dinh.
 */
class MlKitTranslator(
    private val sourceLang: String,
    private val targetLang: String = TranslateLanguage.VIETNAMESE
) : Closeable {

    companion object {
        // ML Kit tren mot so thiet bi co module Google Play Services bi loi:
        // Task "thanh cong" nhung tra ve chuoi "null" thay van ban dich.
        // App coi do la that bai (giu ban goc) va dem de canh bao nguoi dung.
        val totalResults = AtomicInteger(0)
        val suspiciousResults = AtomicInteger(0)
    }

    private val translator = Translation.getClient(
        TranslatorOptions.Builder()
            .setSourceLanguage(sourceLang)
            .setTargetLanguage(targetLang)
            .build()
    )

    /** Tai mo hinh neu chua co. Thu lai toi da 3 lan de on dinh mang yeu. */
    suspend fun ensureModels(): Boolean = withContext(Dispatchers.IO) {
        repeat(3) { attempt ->
            val ok = runCatching {
                val manager = RemoteModelManager.getInstance()
                val downloaded = manager.getDownloadedModels(TranslateRemoteModel::class.java).await()
                val haveSource = downloaded.any { it.language == sourceLang }
                val haveTarget = downloaded.any { it.language == targetLang }
                val conditions = DownloadConditions.Builder().build()
                if (!haveSource) {
                    manager.download(TranslateRemoteModel.Builder(sourceLang).build(), conditions).await()
                }
                if (!haveTarget) {
                    manager.download(TranslateRemoteModel.Builder(targetLang).build(), conditions).await()
                }
                true
            }.getOrDefault(false)
            if (ok) return@withContext true
            delay(1500L * (attempt + 1))
        }
        false
    }

    suspend fun modelsAvailable(): Boolean = withContext(Dispatchers.IO) {
        runCatching {
            val downloaded = RemoteModelManager.getInstance()
                .getDownloadedModels(TranslateRemoteModel::class.java).await()
            downloaded.any { it.language == sourceLang } &&
                    downloaded.any { it.language == targetLang }
        }.getOrDefault(false)
    }

    /** Dich 1 doan van ban thuan. Tra ve null neu ML Kit loi (worker se giu nguyen). */
    suspend fun translate(text: String): String? = withContext(Dispatchers.IO) {
        if (text.isBlank()) return@withContext text
        val r = runCatching { translator.translate(text).await() }.getOrNull()
        totalResults.incrementAndGet()
        // Chuoi "null" hoac rong = loi module dich, tuyet doi khong dung lam ban dich.
        if (r == null || r == "null" || r.isBlank()) {
            suspiciousResults.incrementAndGet()
            null
        } else {
            r
        }
    }

    override fun close() {
        runCatching { translator.close() }
    }
}
