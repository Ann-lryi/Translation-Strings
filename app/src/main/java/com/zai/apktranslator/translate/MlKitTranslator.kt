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
 * Bo may dich AI chay NGAY TREN MAY (ML Kit On-Device Translation).
 *
 * v1.5.0 — SUA LOI "GOOGLE PLAY SERVICES" (bao cao tu nguoi dung):
 *  - ML Kit tai mo hinh qua ha tang Google Play Services (Firebase). Tren
 *    thiet bi thieu/loi GMS, `downloadModelIfNeeded` nem ApiException voi
 *    thong bao "Google Play services..." — v1.4.0 coi do la that bai va
 *    CHAN toan bo quy trinh, chi con tu dien ~190 nhan => "toan tieng Trung".
 *  - Nay: `ensureModels()` KHONG BAO GIO lam chet quy trinh. Neu tai mo
 *    hinh that bai thi danh dau `mlKitHealthy = false` va van tra ve true
 *    — worker dich tiep tuc chay, tung cau tu dong roi ve BO TU DIEN
 *    NGOAI TUYEN 1303 muc (ZhDictionary).
 *  - `translate()`: ML Kit that bai (loi / echo / con chu Han) KHONG con
 *    tra ve null nua khi tu dien giup duoc — ket qua tu dien duoc tra ve
 *    ngay, khong con loi "Google Play services" hien ra cho nguoi dung.
 *  - Co che suy giam thich ung: 8 lan ML Kit that bai lien tiep thi bo
 *    qua han ML Kit cho phien (khong ton timeout cho moi chuoi nua).
 *  - Thiet bi CO GMS thi van uu tien ML Kit nhu cu (chat luong cao hon).
 */
class MlKitTranslator(
    // v1.6.0: override val de implement TextTranslator — engine chi phu thuoc
    // giao dien, test duoc tren JVM voi FakeTranslator (Phase 0)
    override val sourceLang: String,
    private val targetLang: String = TranslateLanguage.VIETNAMESE
) : TextTranslator {

    companion object {
        // ML Kit tren mot so thiet bi co module Google Play Services bi loi:
        // Task "thanh cong" nhung tra ve chuoi "null" thay van ban dich.
        val totalResults = AtomicInteger(0)
        val suspiciousResults = AtomicInteger(0)

        // So cau da duoc cuu boi tu dien ngoai tuyen (thong ke v1.5.0)
        val dictionarySaves = AtomicInteger(0)

        private const val TRANSLATE_TIMEOUT_MS = 12_000L
        private const val CACHE_LIMIT = 8192

        // Cache dung chung giua cac worker (khoa = doan goc)
        private val segCache = ConcurrentHashMap<String, String>()
    }

    /** ML Kit con kha dung khong (sau loi GMS/mo hinh se ve false). */
    @Volatile
    var mlKitHealthy: Boolean = true
        private set

    // v1.5.0: dem so lan ML Kit that bai lien tiep — qua 8 lan thi coi nhu
    // khong kha dung cho phien (chuyen han sang tu dien ngay).
    private val consecutiveFailures = AtomicInteger(0)

    private val translator = Translation.getClient(
        TranslatorOptions.Builder()
            .setSourceLanguage(sourceLang)
            .setTargetLanguage(targetLang)
            .build()
    )

    /**
     * Tai mo hinh neu chua co. Thu lai toi da 3 lan de on dinh mang yeu.
     *
     * v1.5.0: that bai KHONG con la ket qua false lam chet pipeline — chi
     * danh dau mlKitHealthy = false. Luon tra ve true de quy trinh dich
     * tiep tuc voi bo tu dien ngoai tuyen.
     */
    suspend fun ensureModels(): Boolean = withContext(Dispatchers.IO) {
        val ok = repeat3Download()
        if (!ok) {
            mlKitHealthy = false
        }
        true
    }

    private suspend fun repeat3Download(): Boolean {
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
            if (ok) return true
            delay(1500L * (attempt + 1))
        }
        return false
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
     * Dich 1 doan van ban thuan. Chi tra ve null khi that su khong co cach
     * nao dich duoc (chu Latin/Arabic... ngoai tu dien) — worker se nem
     * TranslateFailedException de lan sau thu lai.
     *
     * Chuoi HAN: luon co ket qua tu bo tu dien ngoai tuyen (it nhat la
     * phan dich duoc) — khong bao gio de "dinh" Trung.
     */
    override suspend fun translate(text: String): String? = withContext(Dispatchers.IO) {
        if (text.isBlank()) return@withContext text
        segCache[text]?.let { return@withContext it }

        var result: String? = null
        if (mlKitHealthy) {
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
            if (result == null) {
                // Dem that bai lien tiep -> suy giam thich ung sang tu dien
                if (consecutiveFailures.incrementAndGet() >= 8) {
                    mlKitHealthy = false
                }
            }

            val trimmedText = text.trim()
            val t = result?.trim()
            if (result != null) consecutiveFailures.set(0)

            // Echo Latin: chu IN HOA le lai thuong bi nghe lai — thu lai voi
            // chu thuong (rat nhieu truong hop dich tot). CHU HAN xu ly o duoi.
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

            // Echo Trung/Nhat: tra ve dung ban goc = khong dich duoc.
            val t2 = result?.trim()
            if (t2 != null && t2 == trimmedText && Cjk.hasCjkOrKana(text) &&
                text.count { it.isLetter() } >= 2
            ) {
                suspiciousResults.incrementAndGet()
                result = null
            }

            // Guard: nguon chu Han nhung ket qua van con nhieu chu Han — dich
            // that bai. Thu lai 1 lan rieng, van sai thi bo ML Kit o lan nay.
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
        }
        // (mlKitHealthy == false): bo qua ML Kit — vao tu dien ngay, khong
        // ton 12s timeout cho moi chuoi nua.

        // v1.5.0: LUOI AN TOAN TU DIEN NGOAI TUYEN — ML Kit that bai/echo/
        // con chu Han thi bo tu dien 1303 muc dam nhan. Cau Trung luon ra
        // tieng Viet (it nhat la phan dich duoc), khong con "dinh" Trung.
        if (result == null) {
            val dict = ZhDictionary.translate(text)
            if (dict != text && dict.isNotBlank()) {
                result = dict
                dictionarySaves.incrementAndGet()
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
