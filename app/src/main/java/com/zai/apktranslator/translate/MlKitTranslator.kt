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
import kotlinx.coroutines.withTimeout
import java.io.Closeable
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger

/**
 * Bo may dich AI chay NGAY TREN MAY (ML Kit On-Device Translation):
 *  - Mien phi 100%, khong can API key, khong ton tien.
 *  - Lan dau can mang de tai mo hinh nguon + Viet (~30MB/ngon ngu).
 *  - Sau do dich hoan toan offline, nhanh va on dinh.
 *
 * v1.3.0 them 3 lop chong loi vat:
 *  - withTimeout(12s) moi cau hoi: ML Kit tre (module Google Play Services
 *    loi, thiet bi doc disk cham...) khong con kich worker mai mai.
 *  - Retry 1 lan khi loi / "null" (lo hic ngan han thuong tu hoi phuc).
 *  - Echo-guard: ML Kit thuong "nghe lai" ban goc khi chu IN HOA le lai;
 *    phat hoi thi thu lai voi chu thuong.
 *  - Cache ket qua dung chung giua cac worker: chuoi lap lai (ratt hop
 *    trong tai nguyen app) chi dich 1 lan — nhanh va dong nhat.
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

        private const val TRANSLATE_TIMEOUT_MS = 12_000L
        private const val CACHE_LIMIT = 8192

        // Cache dung chung giua cac worker (khoa = doan goc)
        private val segCache = ConcurrentHashMap<String, String>()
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

    /**
     * Dich 1 doan van ban thuan. Tra ve null neu ML Kit that bai (worker nem
     * TranslateFailedException — khong luu tien do gia).
     *
     * v1.4.0 them 2 lop phat hoi rieng cho chu Han:
     *  - Echo Trung: ML Kit "nghe lai" ban goc (tra ve dung chu Han vao) thi
     *    TRUOC DAY ket qua do duoc coi la thanh cong va ca bi cache lai =>
     *    chuoi Trung xuyen su den file xuat. Nay coi echo Trung (>= 2 chu
     *    cai) la THAT BAI, khong cache.
     *  - Guard con sot chu Han: nguon la chu Han nhung ket qua van chua nhieu
     *    chu Han (> 30%) thi thu lai 1 lan roi coi la that bai — ban dich
     *    Viet chuan khong bao gio con chu Han.
     */
    suspend fun translate(text: String): String? = withContext(Dispatchers.IO) {
        if (text.isBlank()) return@withContext text
        segCache[text]?.let { return@withContext it }

        var result: String? = null
        for (attempt in 0 until 2) {
            val r = translateOnce(text)
            totalResults.incrementAndGet()
            if (r == null || r == "null" || r.isBlank()) {
                suspiciousResults.incrementAndGet()
                if (attempt == 0) {
                    delay(400L) // hic ngan han: thu lai sau nua giay
                    continue
                }
                break
            }
            result = r
            break
        }

        val trimmedText = text.trim()
        val t = result?.trim()

        // Echo Latin: chu IN HOA le lai thuong bi nghe lai — thu lai voi chu
        // thuong (rat nhieu truong hop dich tot). CHU HAN xu ly o duoi.
        if (t != null && t == trimmedText && !Cjk.hasCjkOrKana(text) &&
            text.count { it.isLetter() } > 3
        ) {
            val alt = translateOnce(text.lowercase())
            if (alt != null && alt != "null" && alt.isNotBlank() &&
                alt.trim() != text.lowercase().trim()
            ) {
                result = alt
            }
        }

        // Echo Trung/Nhat: tra ve dung ban goc = khong dich duoc (chu Han
        // khong phan biet hoa/thuong nen lower-case khong co tac dung).
        // Coi la that bai de lan sau tu thu lai, tuyet doi khong cache.
        val t2 = result?.trim()
        if (t2 != null && t2 == trimmedText && Cjk.hasCjkOrKana(text) &&
            text.count { it.isLetter() } >= 2
        ) {
            suspiciousResults.incrementAndGet()
            result = null
        }

        // Guard: nguon chu Han nhung ket qua van con nhieu chu Han — dich
        // that bai. Thu lai 1 lan rieng, van sai thi coi la that bai.
        if (result != null && Cjk.hasIdeograph(text) &&
            Cjk.letterCjkRatio(result) > 0.30
        ) {
            val alt = translateOnce(text)
            totalResults.incrementAndGet()
            if (alt != null && alt != "null" && alt.isNotBlank() &&
                alt.trim() != trimmedText && Cjk.letterCjkRatio(alt) <= 0.30
            ) {
                result = alt
            } else {
                suspiciousResults.incrementAndGet()
                result = null
            }
        }

        if (result != null && segCache.size < CACHE_LIMIT) {
            segCache[text] = result
        }
        result
    }

    /** Goi ML Kit 1 lan voi timeout de khong treo worker. */
    private suspend fun translateOnce(text: String): String? {
        return runCatching {
            withTimeout(TRANSLATE_TIMEOUT_MS) {
                translator.translate(text).await()
            }
        }.getOrNull()
    }

    override fun close() {
        runCatching { translator.close() }
    }
}
