package com.zai.apktranslator.apk

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.ForegroundInfo
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.OutOfQuotaPolicy
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.reandroid.apk.ApkModule
import com.zai.apktranslator.MainActivity
import com.zai.apktranslator.R
import com.zai.apktranslator.core.QuoteWrapper
import com.zai.apktranslator.core.TranslatableUnit
import com.zai.apktranslator.log.AppLog
import com.zai.apktranslator.qa.QaReport
import com.zai.apktranslator.store.CheckpointStore
import com.zai.apktranslator.store.OnlineSettings
import com.zai.apktranslator.store.SettingsStore
import com.zai.apktranslator.store.TranslationMemory
import com.zai.apktranslator.translate.Cjk
import com.zai.apktranslator.translate.FuzzyMemoryTranslator
import com.zai.apktranslator.translate.LlmEngine
import com.zai.apktranslator.translate.MemoryBackedTranslator
import com.zai.apktranslator.translate.MlKitTranslator
import com.zai.apktranslator.translate.OpenAiCompatibleProvider
import com.zai.apktranslator.translate.ProviderChain
import com.zai.apktranslator.translate.TranslationEngine
import com.zai.apktranslator.translate.onDeviceEngineFactory
import com.zai.apktranslator.translate.onlineHttpClient
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import java.io.File
import java.util.concurrent.ConcurrentLinkedQueue
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger

/**
 * v2.3.0 — DỊCH TRONG NỀN (tính năng 11, WorkManager).
 *
 * Khi người dùng bấm "Dịch trong nền", toàn bộ pipeline (sao chép → quét →
 * dịch → soát định dạng → đóng gói → ký → lưu Download) chạy trong
 * CoroutineWorker với THÔNG BÁO TIẾN TRÌNH (percent + ETA). App có thể bị
 * vuốt khỏi màn hình gần đây — công việc vẫn tiếp tục; dịch xong có thông
 * báo kết quả, file nằm ở Download/ApkTranslator/.
 *
 * Dùng lại NGUYÊN VEN các lớp pipeline (ApkScanner.scanStreaming, engine +
 * ProviderChain bộ nhớ->AI, ApkWriter, ApkSignerUtil) — cùng chuẩn 6 worker
 * như chế độ tương tác; checkpoint + bộ nhớ dịch chia sẻ nên tiến độ và bản
 * dịch đã dùng lại được giữa 2 chế độ.
 *
 * v2.4.0 — chuỗi nhà cung cấp ĐẦY ĐỦ 5 LỚP theo cài đặt backend (học từ
 * playtranslate): bộ nhớ -> khớp mờ -> ML Kit -> Lingva -> AI. Không cấu
 * hình gì = y hệt chuỗi offline cũ.
 *
 * v2.6.0 — PRE-PASS BATCH AI: các chuỗi "sạch" (không placeholder/thẻ/entity)
 * được gom thành mảng JSON gửi ít request AI hơn 10-50 lần; kết quả ghi vào
 * bộ nhớ dịch — 6 worker lẻ phục vụ NGAY từ bộ nhớ, không gọi lại AI.
 */
class ApkTranslateWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    companion object {
        const val UNIQUE_NAME = "apk_translate_bg"
        private const val CHANNEL_ID = "apk_translate_progress"
        private const val NOTIFICATION_ID = 1001

        const val KEY_URI = "uri"
        const val KEY_PATH = "path"
        const val KEY_NAME = "name"
        const val KEY_SOURCE = "source"
        const val KEY_TARGET = "target"
        const val KEY_RETRANSLATE = "retranslate"
        const val KEY_BINARY_XML = "binaryXml"
        const val KEY_ASSETS_XML = "assetsXml"

        private const val WORKERS = 6

        /** v2.6.0 — số slice chạy song song của pre-pass batch AI. */
        private const val PARALLEL_WARMUP = 4

        /** Giao lượt dịch nền (REPLACE: lượt cũ đang chạy bị thay). */
        fun enqueue(
            context: Context,
            workFile: File,
            displayName: String,
            source: String,
            target: String,
            retranslate: Boolean,
            includeBinaryXml: Boolean,
            includeAssetsXml: Boolean
        ) {
            val request = OneTimeWorkRequestBuilder<ApkTranslateWorker>()
                .setInputData(
                    workDataOf(
                        KEY_PATH to workFile.absolutePath,
                        KEY_NAME to displayName,
                        KEY_SOURCE to source,
                        KEY_TARGET to target,
                        KEY_RETRANSLATE to retranslate,
                        KEY_BINARY_XML to includeBinaryXml,
                        KEY_ASSETS_XML to includeAssetsXml
                    )
                )
                .setExpedited(OutOfQuotaPolicy.RUN_AS_NON_EXPEDITED_WORK_REQUEST)
                .addTag(UNIQUE_NAME)
                .build()
            WorkManager.getInstance(context)
                .enqueueUniqueWork(UNIQUE_NAME, ExistingWorkPolicy.REPLACE, request)
            AppLog.i("Worker", "Đã giao dịch nền: " + displayName +
                    " (" + source + ">" + target + ", dịch lại=" + retranslate + ")")
        }

        fun cancel(context: Context) {
            WorkManager.getInstance(context).cancelUniqueWork(UNIQUE_NAME)
        }
    }

    /**
     * Bộ dịch zh tạo LƯỜI — chỉ tải mô hình khi thực sự gặp chữ Han.
     * v3.0.0 (phần C 2/2): chuỗi nhà cung cấp tạo MỘT LẦN dùng lại cho mọi
     * câu — trước đây tạo mới mỗi câu (provider đều vô trạng thái nên vô
     * hại), nay chuỗi có thể chứa OnDeviceAiProvider GIỮ refcount engine
     * trong bể chia sẻ: tạo mới mỗi câu sẽ chiếm tham chiếu rồi không nhả,
     * engine ~600 MB không bao giờ được giải phóng.
     */
    private class LazyZhTranslator(
        private val target: String,
        private val memory: TranslationMemory,
        private val online: OnlineSettings,
        private val http: OkHttpClient,
        private val onDevice: ((String) -> LlmEngine)?
    ) :
        com.zai.apktranslator.translate.TextTranslator {
        private var inner: MlKitTranslator? = null
        private var chain: ProviderChain? = null

        override val sourceLang: String get() = "zh"

        override suspend fun translate(text: String): String? {
            if (inner == null) {
                inner = MlKitTranslator("zh", target).also {
                    it.ensureModels()
                }
            }
            val c = chain ?: ProviderChain.standardOnline(
                memory, "zh", target, inner!!, online, http, onDevice
            ).also { chain = it }
            return c.translate(text)
        }

        override fun close() {
            // Đóng chuỗi TRƯỚC bộ dịch lõi: OnDeviceAiProvider nhả engine về
            // bể tại đây; mọi close() đều idempotent nên đóng 2 lần vô hại
            chain?.close()
            chain = null
            inner?.close()
            inner = null
        }
    }

    private val doneCount = AtomicInteger(0)
    private var totalUnits = 0
    private var startTime = 0L
    private var lastNotified = 0L

    override suspend fun getForegroundInfo(): ForegroundInfo {
        createChannel()
        return foregroundInfo(applicationContext.getString(R.string.bg_preparing), 0)
    }

    override suspend fun doWork(): Result {
        val path = inputData.getString(KEY_PATH)
        val uriStr = inputData.getString(KEY_URI)
        if (path == null && uriStr == null) return Result.failure()
        val displayName = inputData.getString(KEY_NAME) ?: "app.apk"
        val source = inputData.getString(KEY_SOURCE) ?: "en"
        val target = inputData.getString(KEY_TARGET) ?: "vi"
        val retranslate = inputData.getBoolean(KEY_RETRANSLATE, false)
        val includeBinaryXml = inputData.getBoolean(KEY_BINARY_XML, true)
        val includeAssetsXml = inputData.getBoolean(KEY_ASSETS_XML, false)

        AppLog.init(applicationContext)
        AppLog.i("Worker", "Bắt đầu lượt dịch nền: " + displayName)
        createChannel()
        setForeground(foregroundInfo(applicationContext.getString(R.string.bg_scanning), 0))

        return try {
            runPipeline(path, uriStr, displayName, source, target, retranslate, includeBinaryXml, includeAssetsXml)
            Result.success()
        } catch (e: Exception) {
            AppLog.e("Worker", "LỖI LƯỢT DỊCH NỀN", e)
            notifyDone(applicationContext.getString(R.string.bg_failed_fmt, e.message ?: "?"), error = true)
            Result.failure()
        }
    }

    private suspend fun runPipeline(
        path: String?,
        uriStr: String?,
        displayName: String,
        source: String,
        target: String,
        retranslate: Boolean,
        includeBinaryXml: Boolean,
        includeAssetsXml: Boolean
    ) {
        val context = applicationContext
        val checkpoint = CheckpointStore(context)
        val memory = TranslationMemory.open(context)
        val effectiveSource = source

        // v2.4.0: ảnh chụp cài đặt backend online cho cả lượt dịch nền (học từ
        // playtranslate — nguồn online chỉ có khi người dùng bật/cấu hình)
        val online = SettingsStore(context).snapshot()
        val http = onlineHttpClient()
        // v3.0.0: factory engine AI TRÊN THIẾT BẠI dùng CHUNG cho cả lượt dịch
        // (bể chia sẻ MỘT model đã nạp giữa mọi worker) — null trên máy <
        // Android 12 thì nguồn tự ẩn khỏi mọi chuỗi (hành vi cũ giữ nguyên)
        val onDevice = onDeviceEngineFactory(context)

        // v2.6.0 — CHUỖI BATCH cho pre-pass: chỉ bộ nhớ + khớp mờ + AI mảng
        // JSON (ML Kit/Lingva không có API batch). null = AI chưa cấu hình ->
        // bỏ qua pre-pass, pipeline lẻ chạy như cũ (offline không tốn gì thêm).
        val batchChain = if (online.aiConfigured) {
            ProviderChain(
                effectiveSource, target,
                listOf(
                    ProviderChain.TAG_MEMORY to
                        MemoryBackedTranslator(memory, effectiveSource, target),
                    ProviderChain.TAG_FUZZY to
                        FuzzyMemoryTranslator(memory, effectiveSource, target),
                    ProviderChain.TAG_AI to OpenAiCompatibleProvider(
                        online.aiEndpoint, online.aiApiKey, online.aiModel,
                        effectiveSource, target, http
                    )
                ),
                memory = memory
            )
        } else null

        // 1. Sao chép APK vào vùng làm việc (đường dẫn cục bộ hoặc SAF URI)
        val work = withContext(Dispatchers.IO) {
            val dir = ApkOutput.workDir(context)
            dir.listFiles()?.forEach { it.delete() }
            val f = File(dir, "input.apk")
            if (path != null) {
                File(path).copyTo(f, overwrite = true)
            } else {
                context.contentResolver.openInputStream(android.net.Uri.parse(uriStr))?.use { input ->
                    f.outputStream().use { output -> input.copyTo(output) }
                } ?: throw IllegalStateException("Khong doc duoc tep da chon")
            }
            f
        }
        AppLog.i("Worker", "Sao chép input.apk xong: " + work.length() + " byte")

        // 2. Quét + dịch SONG SONG (tính năng 12): producer quét arsc trước rồi
        //    phát đơn vị vào kênh; worker dịch trong khi producer quét tiếp XML
        setForeground(foregroundInfo(applicationContext.getString(R.string.bg_scanning), 0))
        val module = withContext(Dispatchers.IO) { ApkModule.loadApkFile(work) }
        val builder = ApkScanBuilder(ApkScanner.readInfo(module, work))
        val report = QaReport()
        val hasHan = AtomicBoolean(false)
        startTime = System.currentTimeMillis()
        doneCount.set(0)
        MlKitTranslator.totalResults.set(0)
        MlKitTranslator.suspiciousResults.set(0)
        MlKitTranslator.dictionarySaves.set(0)
        com.zai.apktranslator.translate.TranslateStats.reset()

        val chan = Channel<TranslatableUnit>(Channel.UNLIMITED)
        val failedUnits = ConcurrentLinkedQueue<TranslatableUnit>()
        coroutineScope {
            // Producer: quét toàn bộ, phát từng lô đơn vị cần dịch
            launch(Dispatchers.IO) {
                var modelsJob: kotlinx.coroutines.Job? = null
                ApkScanner.scanStreaming(module, displayName, work, includeBinaryXml, includeAssetsXml, builder) { batch ->
                    for (u in batch) if (Cjk.hasIdeograph(u.originalBody)) hasHan.set(true)
                    if (modelsJob == null) {
                        // Lô đầu (arsc — phần lớn chuỗi): tải mô hình SONG SONG
                        // với phần quét còn lại (tính năng 12)
                        modelsJob = launch(Dispatchers.IO) {
                            val probe = MlKitTranslator(effectiveSource, target)
                            try {
                                probe.ensureModels()
                            } finally {
                                probe.close()
                            }
                        }
                    }
                    totalUnits = builder.translatableCount()

                    // v2.6.0 — PRE-PASS BATCH: gom các chuỗi "sạch" của lô
                    // (không placeholder/thẻ/entity — những chuỗi pipeline sẽ
                    // gửi NGUYÊN VEN cho bộ dịch), gói thành mảng JSON gửi MỘT
                    // request AI thay vì từng chuỗi (giảm 10-50x request).
                    // Kết quả ghi vào bộ nhớ dịch — worker lẻ phía dưới phục vụ
                    // NGAY từ bộ nhớ, không gọi lại AI. Chuỗi có placeholder và
                    // chuỗi lỗi vẫn đi đường lẻ như cũ (an toàn tuyệt đối).
                    if (batchChain != null) {
                        val candidates = LinkedHashSet<String>()
                        for (u in batch) {
                            if (!u.translatable) continue
                            if (!retranslate && checkpoint.get(u.checkpointKey) != null) continue
                            batchCandidate(u.originalBody)?.let { candidates.add(it) }
                        }
                        if (candidates.isNotEmpty()) {
                            val warmed = warmupBatch(batchChain, candidates.toList())
                            if (warmed > 0) {
                                val batches = (candidates.size +
                                    OpenAiCompatibleProvider.DEFAULT_BATCH_SIZE - 1) /
                                    OpenAiCompatibleProvider.DEFAULT_BATCH_SIZE
                                AppLog.i(
                                    "Worker",
                                    "Batch AI: warm-up " + warmed + "/" + candidates.size +
                                        " chuỗi bằng " + batches + " request (thay vì " +
                                        candidates.size + " request lẻ)"
                                )
                            }
                        }
                    }

                    for (u in batch) {
                        if (!u.translatable) continue
                        val saved = checkpoint.get(u.checkpointKey)
                        if (!retranslate && saved != null) {
                            doneCount.incrementAndGet()
                        } else {
                            // Kênh UNLIMITED nên trySend luôn thành công (callback
                            // không phải suspend — không dùng được chan.send)
                            chan.trySend(u)
                        }
                    }
                }
                modelsJob?.join()
                chan.close()
            }

            // 6 worker dịch (ProviderChain bộ nhớ -> AI, giống chế độ tương tác)
            repeat(WORKERS) {
                launch(Dispatchers.IO) {
                    val translator = MlKitTranslator(effectiveSource, target)
                    val lazyZh = LazyZhTranslator(target, memory, online, http, onDevice)
                    val chain = ProviderChain.standardOnline(
                        memory, effectiveSource, target, translator, online, http, onDevice
                    )
                    val engine = TranslationEngine(
                        chain,
                        maskPolicy = com.zai.apktranslator.translate.MaskPolicy(
                            listOf(
                                com.zai.apktranslator.translate.MaskStyle.BRACE,
                                com.zai.apktranslator.translate.MaskStyle.BRACKET_HASH
                            )
                        ),
                        qaSink = report,
                        zhTranslator = lazyZh,
                        targetLang = target
                    )
                    try {
                        for (u in chan) {
                            val res = runCatching { engine.translateUnit(u) }
                            val ok = res.getOrNull()
                            when {
                                res.isSuccess && ok == null -> checkpoint.put(u.checkpointKey, u.originalBody)
                                res.isSuccess -> checkpoint.put(u.checkpointKey, ok!!)
                                else -> {
                                    AppLog.e("Worker", "Dịch thất bại [" + u.checkpointKey + "]", res.exceptionOrNull())
                                    failedUnits.add(u)
                                }
                            }
                            doneCount.incrementAndGet()
                            updateProgressNotification()
                        }
                    } finally {
                        // Đóng chuỗi NHẢ engine on-device về bể (worker sau có
                        // thể tái dùng/lượt sweep nạp lại khi cần)
                        chain.close()
                        translator.close()
                        lazyZh.close()
                    }
                }
            }
        }

        // Sweep thử lại chuỗi lỗi 1 lần (client mới)
        val toRetry = failedUnits.toList()
        if (toRetry.isNotEmpty()) {
            AppLog.w("Worker", "Sweep: thử lại " + toRetry.size + " chuỗi lỗi")
            val chan2 = Channel<TranslatableUnit>(Channel.UNLIMITED)
            coroutineScope {
                launch {
                    for (u in toRetry) chan2.send(u)
                    chan2.close()
                }
                repeat(WORKERS) {
                    launch(Dispatchers.IO) {
                        val translator = MlKitTranslator(effectiveSource, target)
                        val chain = ProviderChain.standardOnline(
                            memory, effectiveSource, target, translator, online, http, onDevice
                        )
                        val engine = TranslationEngine(chain, targetLang = target)
                        try {
                            for (u in chan2) {
                                val res = runCatching { engine.translateUnit(u) }
                                val ok = res.getOrNull()
                                if (res.isSuccess && ok != null) {
                                    checkpoint.put(u.checkpointKey, ok)
                                    doneCount.incrementAndGet()
                                }
                            }
                        } finally {
                            chain.close()
                            translator.close()
                        }
                    }
                }
            }
        }

        withContext(Dispatchers.IO) { checkpoint.flush() }
        val plan = builder.build()
        totalUnits = plan.translatableCount

        // 3. Soát an toàn định dạng (tính năng 4)
        setForeground(foregroundInfo(applicationContext.getString(R.string.audit_running), 95))
        val audit = withContext(Dispatchers.IO) {
            com.zai.apktranslator.qa.FormatSafety.audit(plan.units, { checkpoint.get(it) }, effectiveSource, target)
        }
        AppLog.i("Worker", "An toàn định dạng: " + audit.summaryLine())

        // 4. Ghi bản dịch + đóng gói + ký + lưu
        setForeground(foregroundInfo(applicationContext.getString(R.string.apk_applying), 98))
        val applied = withContext(Dispatchers.IO) {
            ApkWriter.applyTranslations(module, plan, checkpoint)
        }
        AppLog.i("Worker", "Đã ghi bản dịch: arsc=" + applied.arsc + ", xml=" + applied.xml +
                ", assets=" + applied.assets)

        val outUnsigned = withContext(Dispatchers.IO) {
            val f = File(ApkOutput.workDir(context), "build_unsigned.apk")
            f.delete()
            ApkWriter.writeApk(module, f) { }
            f
        }
        val signed = withContext(Dispatchers.IO) {
            runCatching {
                val outSigned = File(ApkOutput.workDir(context), "build_signed.apk")
                outSigned.delete()
                ApkSignerUtil.sign(outUnsigned, outSigned, plan.info.minSdk)
                outSigned
            }.getOrNull()
        }
        val resultFile = signed ?: outUnsigned
        val resultName = ApkOutput.outputName(displayName, signed != null)
        val finalFile = withContext(Dispatchers.IO) {
            val dest = File(ApkOutput.resultDir(context), resultName)
            if (dest.exists()) dest.delete()
            resultFile.copyTo(dest, overwrite = true)
            dest
        }
        withContext(Dispatchers.IO) { ApkOutput.copyToDownloads(context, finalFile) }
        AppLog.i("Worker", "Kết quả: " + finalFile.name + " (" + finalFile.length() + " byte)")

        notifyDone(
            applicationContext.getString(R.string.bg_done_fmt, finalFile.name, doneCount.get()) +
                (if (audit.flaggedCount > 0) "\n" + audit.summaryLine() else "") +
                (if (signed == null) "\n" + applicationContext.getString(R.string.apk_sign_fail_fmt, "?") else ""),
            error = false
        )
    }

    // ------------------------------------------------------------------
    // v2.6.0 — Pre-pass batch AI
    // ------------------------------------------------------------------

    /**
     * Chuỗi đủ "sạch" để đưa vào lô AI: không placeholder (%), không
     * thẻ/entity (< &), không quá 500 ký tự. Chỉ những chuỗi pipeline sẽ gửi
     * NGUYÊN VEN cho bộ dịch (không bị che mặt na) mới khớp khóa bộ nhớ dịch
     * — chuỗi có placeholder đi đường riêng nên loại khỏi lô. Bỏ quote bọc
     * ngoài Y HỆT engine ([QuoteWrapper.split] trước khi dịch) để khóa bộ nhớ
     * trùng khớp khi worker lẻ tra lại.
     */
    private fun batchCandidate(body: String): String? {
        if (body.length > 500) return null
        val text = (QuoteWrapper.split(body)?.inner ?: body).trim()
        if (text.isEmpty()) return null
        if (text.any { it == '<' || it == '&' || it == '%' }) return null
        return text
    }

    /**
     * Chạy pre-pass batch CHO MỘT lô quét: chia [texts] thành tối đa
     * [PARALLEL_WARMUP] slice, mỗi slice gọi [ProviderChain.translateBatch]
     * (bên trong đã chia lô 20 chuỗi/request). Callback của scanner không
     * phải suspend nên dùng runBlocking chặn thread quét — 6 worker vẫn đang
     * dịch các lô TRƯỚC đó trên thread khác, không ai chờ ai. Trả về số chuỗi
     * đã được phục vụ (đã ghi vào bộ nhớ dịch).
     */
    private fun warmupBatch(chain: ProviderChain, texts: List<String>): Int = runBlocking {
        if (texts.size <= PARALLEL_WARMUP) {
            chain.translateBatch(texts).size
        } else {
            val slices = texts.chunked(
                kotlin.math.ceil(texts.size / PARALLEL_WARMUP.toDouble()).toInt()
            )
            coroutineScope {
                slices.map { slice ->
                    async(Dispatchers.IO) { chain.translateBatch(slice).size }
                }.sumOf { it.await() }
            }
        }
    }

    // ------------------------------------------------------------------
    // Thông báo tiến trình + ETA
    // ------------------------------------------------------------------
    private fun percent(): Int =
        if (totalUnits > 0) (doneCount.get() * 100 / totalUnits).coerceIn(0, 100) else 0

    private fun etaText(): String {
        val elapsed = System.currentTimeMillis() - startTime
        val done = doneCount.get()
        if (elapsed < 8000 || done == 0 || totalUnits == 0) return "…"
        val rate = done * 60000 / elapsed
        if (rate <= 0) return "…"
        val remainMin = (totalUnits - done) / rate.toFloat()
        return when {
            remainMin < 1f -> applicationContext.getString(R.string.eta_under_1m)
            remainMin < 60f -> applicationContext.getString(R.string.eta_minutes, kotlin.math.round(remainMin).toInt())
            else -> applicationContext.getString(
                R.string.eta_hours,
                (remainMin / 60).toInt(),
                kotlin.math.round(remainMin % 60).toInt()
            )
        }
    }

    private fun foregroundInfo(text: String, progress: Int): ForegroundInfo {
        val notification = buildNotification(text, progress)
        return if (Build.VERSION.SDK_INT >= 29) {
            ForegroundInfo(
                NOTIFICATION_ID,
                notification,
                android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
            )
        } else {
            ForegroundInfo(NOTIFICATION_ID, notification)
        }
    }

    private fun updateProgressNotification() {
        // Giảm tần suất thông báo (mỗi ~2 giây) để không tốn pin
        val now = System.currentTimeMillis()
        if (now - lastNotified < 2000) return
        lastNotified = now
        val nm = applicationContext.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        nm.notify(
            NOTIFICATION_ID,
            buildNotification(
                applicationContext.getString(R.string.bg_progress_fmt, doneCount.get(), totalUnits) +
                    " • còn ~" + etaText(),
                percent()
            )
        )
    }

    private fun buildNotification(text: String, progress: Int): android.app.Notification {
        val intent = Intent(applicationContext, MainActivity::class.java)
        val pending = PendingIntent.getActivity(
            applicationContext, 0, intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        return NotificationCompat.Builder(applicationContext, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_menu_manage)
            .setContentTitle(applicationContext.getString(R.string.bg_notification_title))
            .setContentText(text)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setProgress(100, progress.coerceIn(0, 100), progress <= 0)
            .setContentIntent(pending)
            .build()
    }

    private fun notifyDone(text: String, error: Boolean) {
        val nm = applicationContext.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val n = NotificationCompat.Builder(applicationContext, CHANNEL_ID)
            .setSmallIcon(if (error) android.R.drawable.ic_dialog_alert else android.R.drawable.stat_sys_download_done)
            .setContentTitle(applicationContext.getString(R.string.bg_notification_title))
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setOngoing(false)
            .setAutoCancel(true)
            .build()
        nm.notify(NOTIFICATION_ID + 1, n)
    }

    private fun createChannel() {
        if (Build.VERSION.SDK_INT >= 26) {
            val nm = applicationContext.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            val ch = NotificationChannel(
                CHANNEL_ID,
                applicationContext.getString(R.string.bg_channel_name),
                NotificationManager.IMPORTANCE_LOW
            )
            nm.createNotificationChannel(ch)
        }
    }
}
