package com.zai.apktranslator.translate

import com.google.mlkit.nl.languageid.LanguageIdentification
import com.google.mlkit.nl.languageid.LanguageIdentificationOptions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import java.io.Closeable

/**
 * v2.2.0 — AI TU NHAN DIEN NGON NGU (ML Kit Language Identification).
 *
 * Nguoi dung chon "Tu dong" cho ngon ngu nguon: sau khi quet APK/XML, app
 * lay mot mau cac chuoi dich duoc, AI tren thiet bi doan ngon ngu tung
 * chuoi roi bao dieu phan chuoi nhieu nhat ("banguages: en 34/40"). Ket qua
 * duoc chuan hoa sang ma dich ML Kit qua [LanguageCatalog.toTranslatableCode].
 *
 * That bai (thiet bi khong co GMS, mang yeu, chuoi qua ngan...) tra null —
 * nguoi goi roi ve ma mac dinh "en" va van dich duoc binh thuong.
 */
class LanguageDetector : Closeable {

    companion object {
        private const val IDENTIFY_TIMEOUT_MS = 4_000L
        private const val MIN_SAMPLE_LEN = 12
        private const val MAX_SAMPLES = 12
        private const val CONFIDENCE = 0.45f
    }

    private val client = LanguageIdentification.getClient(
        LanguageIdentificationOptions.Builder()
            .setConfidenceThreshold(CONFIDENCE)
            .build()
    )

    /** Nhan dien 1 chuoi — tra ma BCP-47 (vd "en", "zh-CN") hoac null. */
    suspend fun identify(text: String): String? = withContext(Dispatchers.IO) {
        if (text.length < MIN_SAMPLE_LEN) return@withContext null
        runCatching {
            withTimeout(IDENTIFY_TIMEOUT_MS) { client.identifyLanguage(text).await() }
        }.getOrNull()
    }

    /**
     * Bao dieu tren mot mau chuoi — tra ma dich ML Kit chiem da so, hoac
     * null neu khong doan duoc ma nao hop le. Dem rieng so mau moi ma
     * (khong dem mau khong nhan dien duoc), chi nhan ma co >= nua so mau
     * da nhan dien duoc.
     */
    suspend fun detectFromSamples(samples: List<String>): String? =
        withContext(Dispatchers.IO) {
            val usable = samples.filter { it.length >= MIN_SAMPLE_LEN }.take(MAX_SAMPLES)
            if (usable.isEmpty()) return@withContext null
            val counts = HashMap<String, Int>()
            var identified = 0
            for (s in usable) {
                val tag = identify(s) ?: continue
                val code = LanguageCatalog.toTranslatableCode(tag) ?: continue
                if (code == "und") continue
                counts[code] = (counts[code] ?: 0) + 1
                identified++
            }
            if (identified == 0) return@withContext null
            counts.entries
                .filter { it.value * 2 >= identified }
                .maxByOrNull { it.value }
                ?.key
        }

    override fun close() {
        runCatching { client.close() }
    }
}
