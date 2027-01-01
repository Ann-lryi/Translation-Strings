package com.zai.apktranslator

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.view.WindowManager
import android.widget.Button
import android.widget.TextView
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.materialswitch.MaterialSwitch
import com.google.android.material.progressindicator.LinearProgressIndicator
import com.reandroid.apk.ApkModule
import com.zai.apktranslator.apk.ApkBackup
import com.zai.apktranslator.apk.ApkContainer
import com.zai.apktranslator.apk.ApkOutput
import com.zai.apktranslator.apk.ApkScanBuilder
import com.zai.apktranslator.apk.ApkScanPlan
import com.zai.apktranslator.apk.ApkScanner
import com.zai.apktranslator.apk.ApkSignerUtil
import com.zai.apktranslator.apk.ApkTranslateWorker
import com.zai.apktranslator.apk.ApkWriter
import com.zai.apktranslator.apk.ReviewActivity
import com.zai.apktranslator.apk.ReviewSession
import com.zai.apktranslator.core.TranslatableUnit
import com.zai.apktranslator.qa.FormatSafety
import com.zai.apktranslator.qa.QaReport
import com.zai.apktranslator.log.AppLog
import com.zai.apktranslator.log.LogViewer
import com.zai.apktranslator.store.CheckpointStore
import com.zai.apktranslator.store.SettingsStore
import com.zai.apktranslator.store.TranslationMemory
import com.zai.apktranslator.translate.ProviderChain
import com.zai.apktranslator.translate.TranslateStats
import com.zai.apktranslator.translate.onDeviceEngineFactory
import com.zai.apktranslator.translate.onlineHttpClient
import com.zai.apktranslator.translate.Cjk
import com.zai.apktranslator.translate.LanguageCatalog
import com.zai.apktranslator.translate.LanguageDetector
import com.zai.apktranslator.translate.MaskPolicy
import com.zai.apktranslator.translate.MaskStyle
import com.zai.apktranslator.translate.MlKitTranslator
import com.zai.apktranslator.translate.TranslationEngine
import com.zai.apktranslator.ui.LogAdapter
import com.zai.apktranslator.ui.LogEntry
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.concurrent.ConcurrentLinkedQueue
import java.util.concurrent.atomic.AtomicInteger

/**
 * Man hinh DICH TRUC TIEP FILE APK (v2.0.0):
 *
 *  Nguoi dung chi can chon 1 file APK — app tu:
 *   1. Sao chep APK vao vung lam viec, mo bang ARSCLib;
 *   2. Quet toan bo chuoi dich duoc: resources.arsc (strings / string-array /
 *      plurals), chuoi literal trong binary XML (layout/menu/xml — NGOAI
 *      arsc), XML thuan trong assets (tuy chon);
 *   3. Dich hang loat qua cung bo may v1.8.0 (mat na placeholder, cong QA,
 *      router Trung, checkpoint dich tiep);
 *   4. Ghi ngan nguoc ban dich vao dung vi tri, dong goi + ky lai APK
 *      (apksig v2/v3) — KET QUA LA APK CAI DUOC NGAY, khong con buoc NP
 *      Manager tu dong goi lai (nguyen nhan SAVE_TARGET_MISSING da bi loai
 *      bo tu quy trinh).
 *
 * v2.1.0 — trinh ghi log toan cuc: toan bo pipeline (sao chep, quet, dich,
 * sweep, ghi ban dich, dong goi, ky, copy Download) deu ghi vao AppLog
 * kem stack trace khi loi; nut "Xem log loi" mo hop thoai xem/gui/xoa log.
 *
 * v2.2.0 — chon cap ngon ngu tu y: nhan extra 'target' (ngon ngu dich do
 * nguoi dung chon, mac dinh vi); nguon 'auto' thi AI tu nhan dien ngon ngu
 * tu mau chuoi da quet; 6 worker song song; bo dich zh chi tao khi tap co
 * chu Han; log thoi gian quet + toc do dich chuoi/phut.
 *
 * v2.3.0 — BO NHO DICH + CHUOI NHA CUNG CAP + XEM TRUOC/SUA TAY + SOAT DINH
 * DANG + BAO CAO THONG KE + SONG SONG + DICH NEN + CONTAINER + BACKUP:
 *  - Moi worker dich qua ProviderChain [bo nho dich (Room) -> AI ML Kit];
 *    ket qua AI duoc ghi nguoc vao bo nen APK/phien ban sau chua chuoi giong
 *    het tra ngay khong can AI.
 *  - Nut "Xem truoc & chinh sua" (tinh nang 1) mo ReviewActivity: sua ban
 *    dich bang tay, luu vao checkpoint + bo nho dich.
 *  - Truoc khi dong goi chay FormatSafety.audit (tinh nang 4): chan ban dich
 *    hong placeholder/tha, canh bao do dai bat thuong.
 *  - Nut "Bao cao thong ke" (tinh nang 3): tong hop theo nguon dich
 *    (bo nho / AI / tu dien), QA, toc do, bo nho dich.
 *  - Tinh nang 12: quet theo lo qua ApkScanBuilder — tai mo hinh AI SONG SONG
 *    voi phan quet (lap tuc sau lo arsc dau); nguon auto cung nhan dien
 *    song song. Chieu be dien (WorkManager) quet va dich chay dong thoi.
 *  - Tinh nang 11: nut "Dich trong nen" giao toan bo pipeline cho
 *    ApkTranslateWorker (thong bao tien trinh + ETA, thoat app van chay).
 *  - Tinh nang 5: XAPK/APKS/APKM — chi dich file base, split giu nguyen,
 *    dong goi lai container (ket qua cai bang SAI/MT Manager).
 *  - Tinh nang 15: backup ban goc TRUOC khi dich (filesDir/backup/, giu 3 ban).
 *
 * v2.4.0 — CHUỖI ĐẦY ĐỦ 5 LỚP (học từ playtranslate): moi worker dich qua
 *  ProviderChain [bo nho -> khớp mờ -> ML Kit -> Lingva -> AI] theo cài đặt
 *  backend (SettingsStore/DataStore). Không bật gì = y hệt offline cũ.
 */
class ApkModeActivity : AppCompatActivity() {

    companion object {
        private const val STATE_IDLE = 0
        private const val STATE_PREPARING = 1
        private const val STATE_READY = 2
        private const val STATE_RUNNING = 3
        private const val STATE_PAUSED = 4
        private const val STATE_STOPPED = 5
        private const val STATE_BUILDING = 6
        private const val STATE_DONE = 7
        // v2.2.0: tang tu 4 len 6 worker — ML Kit on-device goi client rieng
        // cho tung worker, thiet bi hien dai (8 core) cho phep song song cao
        // hon ma khong tranh tai memory (mo hinh dung chung).
        private const val WORKERS = 6
        private const val UI_TICK_MS = 200L
        private const val MAX_LOG_ROWS = 120
        private const val MAX_LOG_DRAIN_PER_TICK = 40
    }

    private lateinit var checkpoint: CheckpointStore
    // v2.3.0 — bộ nhớ dịch (Translation Memory + Room cache): tái sử dụng bản
    // dịch giữa các phiên bản APK, đảm bảo nhất quán và tăng tốc lượt sau
    private lateinit var memory: TranslationMemory
    private lateinit var txtStatus: TextView
    private lateinit var txtProgress: TextView
    private lateinit var txtCurrent: TextView
    private lateinit var txtStatDone: TextView
    private lateinit var txtStatFail: TextView
    private lateinit var txtStatKept: TextView
    private lateinit var txtApkInfo: TextView
    private lateinit var txtScanSummary: TextView
    private lateinit var progressBar: LinearProgressIndicator
    private lateinit var btnPick: Button
    private lateinit var btnStart: Button
    private lateinit var btnPause: Button
    private lateinit var btnStop: Button
    private lateinit var btnBuild: Button
    private lateinit var btnShare: Button
    private lateinit var btnInstall: Button
    private lateinit var btnReview: Button
    private lateinit var btnStats: Button
    private lateinit var btnBg: Button
    private lateinit var chkBinaryXml: MaterialSwitch
    private lateinit var chkAssetsXml: MaterialSwitch
    private lateinit var logAdapter: LogAdapter

    private var sourceLang: String = "en"
    // v2.2.0: ngon ngu dich do nguoi dung chon (khong con co dinh "vi")
    private var targetLang: String = "vi"
    // Ngon ngu nguon THUC TE dung de dich: neu nguoi dung chon "auto" thi
    // la ket qua AI nhan dien sau khi quet (mac dinh "en" khi khong doan duoc).
    private var effectiveSource: String = "en"
    private var retranslate = false

    // v2.3.0 (tính năng 12): tải mô hình AI SONG SONG với bước quét — kết quả
    // nhận diện ngôn ngữ auto được ghi ở đây rồi effectiveSource dùng sau
    private var modelsJob: Job? = null
    @Volatile private var detectedLang: String? = null

    @Volatile private var paused = false
    private var state = STATE_IDLE
    private var jobRunning: Job? = null
    private var tickJob: Job? = null

    // Module arsc con song trong bo nho cho den khi dong goi
    private var apkModule: ApkModule? = null
    private var plan: ApkScanPlan? = null
    private var apkWorkFile: File? = null
    private var apkDisplayName: String = "app.apk"
    private var lastResultFile: File? = null
    private var lastResultSigned: Boolean = false
    // v2.3.0 (tính năng 5): container XAPK/APKS đang xử lý (null = APK thường)
    @Volatile private var containerInfo: ApkContainer.Result.Container? = null
    // v2.3.0: kết quả soát an toàn định dạng gần nhất (báo cáo thống kê)
    private var lastAudit: FormatSafety.AuditResult? = null

    private val sharedMaskPolicy = MaskPolicy(listOf(MaskStyle.BRACE, MaskStyle.BRACKET_HASH))

    private var totalUnits = 0
    private var baselineDone = 0
    private var startTime = 0L

    private val doneCount = AtomicInteger(0)
    private val failCount = AtomicInteger(0)
    private val keptCount = AtomicInteger(0)
    @Volatile private var currentPreview: String = ""

    private val pendingLogs = ConcurrentLinkedQueue<LogEntry>()

    private val bgScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val openApk =
        registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            if (uri != null) onApkPicked(uri)
        }

    // v2.3.0 (tính năng 11): xin quyền thông báo (API 33+) trước khi giao
    // lượt dịch nền; sau khi người dùng trả lời thì tiếp tục chạy giao
    private var pendingBgAction: (() -> Unit)? = null
    private val requestNotifPermission =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            AppLog.i("ApkMode", "Quyền thông báo: " + (if (granted) "đồng ý" else "từ chối (vẫn dịch nền, không hiện thông báo)"))
            pendingBgAction?.invoke()
            pendingBgAction = null
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_apk_mode)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

        // v2.1.0: khoi dong trinh ghi log toan cuc
        AppLog.init(this)

        checkpoint = CheckpointStore(this)
        // v2.3.0: mở bộ nhớ dịch (Room DB; lỗi thì tự dự phòng kho RAM)
        memory = TranslationMemory.open(this)

        txtStatus = findViewById(R.id.txtStatus)
        txtProgress = findViewById(R.id.txtProgress)
        txtCurrent = findViewById(R.id.txtCurrent)
        txtStatDone = findViewById(R.id.txtStatDone)
        txtStatFail = findViewById(R.id.txtStatFail)
        txtStatKept = findViewById(R.id.txtStatKept)
        txtApkInfo = findViewById(R.id.txtApkInfo)
        txtScanSummary = findViewById(R.id.txtScanSummary)
        progressBar = findViewById(R.id.progressBar)
        btnPick = findViewById(R.id.btnPickApk)
        btnStart = findViewById(R.id.btnStartApk)
        btnPause = findViewById(R.id.btnPause)
        btnStop = findViewById(R.id.btnStop)
        btnBuild = findViewById(R.id.btnBuildApk)
        btnShare = findViewById(R.id.btnShareApk)
        btnInstall = findViewById(R.id.btnInstallApk)
        // v2.3.0 (tính năng 1 + 3): xem trước/chỉnh sửa + báo cáo thống kê
        btnReview = findViewById(R.id.btnReviewApk)
        btnStats = findViewById(R.id.btnStatsApk)
        // v2.3.0 (tính năng 11): dịch trong nền
        btnBg = findViewById(R.id.btnBgApk)
        chkBinaryXml = findViewById(R.id.chkBinaryXml)
        chkAssetsXml = findViewById(R.id.chkAssetsXml)

        sourceLang = intent.getStringExtra("lang") ?: "en"
        targetLang = intent.getStringExtra("target") ?: "vi"
        effectiveSource = if (sourceLang == LanguageCatalog.AUTO) "?" else sourceLang
        retranslate = intent.getBooleanExtra("retranslate", false)

        AppLog.i("ApkMode", "Mở chế độ dịch APK (nguồn=" + sourceLang +
                ", đích=" + targetLang + ", dịch lại=" + retranslate + ")")

        logAdapter = LogAdapter()
        val rv = findViewById<RecyclerView>(R.id.logList)
        rv.layoutManager = LinearLayoutManager(this)
        rv.adapter = logAdapter

        btnPick.setOnClickListener { pickApk() }
        btnStart.setOnClickListener { startTranslation() }
        btnPause.setOnClickListener { onToggleRun() }
        btnStop.setOnClickListener { onStopClicked() }
        btnBuild.setOnClickListener { buildApk() }
        btnShare.setOnClickListener { shareResult() }
        btnInstall.setOnClickListener { installResult() }

        // v2.1.0: nut xem log loi
        val btnViewLog = findViewById<Button>(R.id.btnViewLog)
        btnViewLog.setOnClickListener { LogViewer.show(this) }

        // v2.3.0: xem trước/chỉnh sửa + báo cáo thống kê
        btnReview.setOnClickListener {
            runCatching { startActivity(Intent(this, ReviewActivity::class.java)) }
                .onFailure { AppLog.e("ApkMode", "Không mở được màn hình xem trước", it) }
        }
        btnStats.setOnClickListener { showStatsDialog() }
        btnBg.setOnClickListener { onTranslateInBackground() }

        updateButtons()
        startTick()
    }

    private fun pickApk() {
        openApk.launch(arrayOf("application/vnd.android.package-archive", "application/octet-stream"))
    }

    // ------------------------------------------------------------------
    // Pha 1: sao chep + quet
    // ------------------------------------------------------------------
    private fun onApkPicked(uri: Uri) {
        AppLog.i("ApkMode", "Đã chọn APK: " + uri)
        state = STATE_PREPARING
        updateButtons()
        txtStatus.text = getString(R.string.apk_copying)
        txtApkInfo.text = ""
        txtScanSummary.text = ""
        progressBar.isIndeterminate = true

        jobRunning?.cancel()
        jobRunning = lifecycleScope.launch {
            try {
                runPrepare(uri)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                onPipelineError(e)
            }
        }
    }

    private suspend fun runPrepare(uri: Uri) {
        val work = withContext(Dispatchers.IO) {
            val dir = ApkOutput.workDir(this@ApkModeActivity)
            dir.listFiles()?.forEach { it.delete() }
            val name = queryDisplayName(uri) ?: "app.apk"
            apkDisplayName = name
            val picked = File(dir, "picked.apk")
            contentResolver.openInputStream(uri)?.use { input ->
                picked.outputStream().use { output -> input.copyTo(output) }
            } ?: throw IllegalStateException("Khong doc duoc tep da chon")
            // v2.3.0 (tính năng 15): backup bản gốc TRƯỚC khi làm gì khác —
            // luôn có thể khôi phục (filesDir/backup/, giữ 3 bản mới nhất)
            ApkBackup.backup(this@ApkModeActivity, picked, name)
            // v2.3.0 (tính năng 5): XAPK/APKS/APKM = zip chứa nhiều .apk —
            // chỉ dịch file base, các split giữ nguyên và đóng gói lại sau
            containerInfo = when (val inspected = ApkContainer.inspect(picked)) {
                is ApkContainer.Result.Plain -> null
                is ApkContainer.Result.Container -> {
                    ApkContainer.extractBase(inspected, dir)
                    inspected
                }
            }
            if (containerInfo != null) File(dir, "base_input.apk") else picked
        }
        apkWorkFile = work
        AppLog.i("ApkMode", "Sao chép input.apk xong: " + work.length() + " byte")

        txtStatus.text = getString(R.string.apk_scanning)
        val includeBinaryXml = chkBinaryXml.isChecked
        val includeAssetsXml = chkAssetsXml.isChecked
        val module = withContext(Dispatchers.IO) { ApkModule.loadApkFile(work) }
        val scanStart = System.currentTimeMillis()

        // v2.3.0 (tính năng 12): quét theo LÔ qua ApkScanBuilder — ngay khi lô
        // arsc (đa số chuỗi) về, mẫu chuỗi được dùng để AI nhận diện ngôn ngữ
        // và TẢI MÔ HÌNH SONG SONG với phần quét XML/assets còn lại
        val builder = ApkScanBuilder(ApkScanner.readInfo(module, work))
        val samples = ArrayList<String>()
        val samplesReady = kotlinx.coroutines.CompletableDeferred<Unit>()
        detectedLang = null
        modelsJob = if (sourceLang == LanguageCatalog.AUTO) {
            bgScope.launch {
                samplesReady.await()
                val detected = runCatching {
                    LanguageDetector().use { det ->
                        det.detectFromSamples(samples.toList())
                    }
                }.getOrNull()
                detectedLang = detected
                val src = detected ?: LanguageCatalog.DEFAULT_SOURCE
                AppLog.i("ApkMode", "AI nhận diện ngôn ngữ nguồn (song song quét): " + src)
                val probe = MlKitTranslator(src, targetLang)
                try {
                    probe.ensureModels()
                } finally {
                    probe.close()
                }
            }
        } else {
            bgScope.launch {
                val probe = MlKitTranslator(sourceLang, targetLang)
                try {
                    probe.ensureModels()
                } finally {
                    probe.close()
                }
            }
        }

        withContext(Dispatchers.IO) {
            ApkScanner.scanStreaming(module, apkDisplayName, work, includeBinaryXml, includeAssetsXml, builder) { batch ->
                if (!samplesReady.isCompleted) {
                    for (u in batch) {
                        if (u.translatable && samples.size < 80) samples.add(u.originalBody)
                    }
                    if (samples.isNotEmpty()) samplesReady.complete(Unit)
                }
            }
        }
        if (!samplesReady.isCompleted) samplesReady.complete(Unit)
        AppLog.i("ApkMode", "Quét xong trong " + (System.currentTimeMillis() - scanStart) + " ms")
        val scanned = builder.build()
        apkModule = module
        plan = scanned

        val s = scanned.stats
        AppLog.i(
            "ApkMode",
            "Quét xong " + scanned.info.packageName + " v" + scanned.info.versionName +
                ": strings=" + (s["strings"] ?: 0) + ", arrays=" + (s["arrays"] ?: 0) +
                ", plurals=" + (s["plurals"] ?: 0) + ", xml=" + (s["xml"] ?: 0) +
                ", assets=" + (s["assets"] ?: 0) + ", cần dịch=" + scanned.translatableCount
        )
        withContext(Dispatchers.Main) {
            txtApkInfo.text = getString(
                R.string.apk_info_fmt,
                scanned.info.packageName,
                scanned.info.versionName,
                scanned.info.minSdk,
                scanned.info.appLabel
            )
            txtScanSummary.text = getString(
                R.string.apk_scan_result_fmt,
                s["strings"] ?: 0,
                (s["arrays"] ?: 0) + (s["plurals"] ?: 0),
                s["xml"] ?: 0,
                s["assets"] ?: 0,
                scanned.translatableCount
            )
        }

        // Nap tien do da luu (dich tiep giua cac lan chay / sau nang cap)
        withContext(Dispatchers.IO) { checkpoint.load() }

        // v2.2.0: nguon "auto" — AI tu nhan dien ngon ngu. v2.3.0: kết quả
        // nhận diện CHẠY SONG SONG với phần quét (modelsJob) — đã có ở đây
        if (sourceLang == LanguageCatalog.AUTO) {
            effectiveSource = detectedLang ?: LanguageCatalog.DEFAULT_SOURCE
            AppLog.i(
                "ApkMode",
                "AI nhận diện ngôn ngữ nguồn: " + effectiveSource +
                    (if (detectedLang == null) " (mặc định vì không đoán được)" else "")
            )
            withContext(Dispatchers.Main) {
                txtScanSummary.append(
                    "\n" + getString(R.string.detected_source_fmt, LanguageCatalog.displayName(effectiveSource))
                )
            }
        } else {
            effectiveSource = sourceLang
        }

        if (scanned.translatableCount == 0) {
            modelsJob?.cancel() // không cần tải mô hình nữa
            state = STATE_STOPPED
            updateButtons()
            txtStatus.text = getString(R.string.apk_no_translatable)
            return
        }
        // v2.3.0 (tính năng 1): mở phiên xem trước/chỉnh sửa cho màn Review
        ReviewSession.checkpoint = checkpoint
        ReviewSession.plan = scanned
        ReviewSession.memory = memory
        ReviewSession.effectiveSource = effectiveSource
        ReviewSession.targetLang = targetLang
        state = STATE_READY
        updateButtons()
        txtStatus.text = getString(R.string.apk_ready_fmt, scanned.translatableCount)
    }

    private fun queryDisplayName(uri: Uri): String? = runCatching {
        contentResolver.query(
            uri, arrayOf(android.provider.OpenableColumns.DISPLAY_NAME), null, null, null
        )?.use { c -> if (c.moveToFirst()) c.getString(0) else null }
    }.getOrNull()

    // ------------------------------------------------------------------
    // Pha 2: dich — dung dung kieu worker/channel/sweep cua TranslationActivity
    // ------------------------------------------------------------------
    private fun startTranslation() {
        val p = plan ?: return
        paused = false
        state = STATE_RUNNING
        updateButtons()
        txtStatus.text = getString(R.string.checking_model)
        progressBar.isIndeterminate = true

        jobRunning?.cancel()
        jobRunning = lifecycleScope.launch {
            try {
                runTranslation(p)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                onPipelineError(e)
            }
        }
    }

    private suspend fun runTranslation(p: ApkScanPlan) {
        val shared = MlKitTranslator(effectiveSource, targetLang)
        try {
            // v2.3.0 (tính năng 12): mô hình đã được tải SONG SONG với quét từ
            // runPrepare — chỉ cần chờ nếu chưa xong (thường là xong rồi);
            // nếu chưa (vd quét quá nhanh) thì chờ nó, KHÔNG tải lại
            modelsJob?.let { withContext(Dispatchers.IO) { runCatching { it.join() } } }

            // Bo dich zh cho router Trung (D22) khi tap chuoi co chu Han —
            // dich ve dung ngon ngu dich da chon (v2.2.0)
            if (p.units.any { Cjk.hasIdeograph(it.originalBody) }) {
                val zhProbe = MlKitTranslator("zh", targetLang)
                try {
                    withContext(Dispatchers.IO) { zhProbe.ensureModels() }
                } finally {
                    zhProbe.close()
                }
            }

            runWorkers(p)
            withContext(Dispatchers.IO) { checkpoint.flush() }
        } finally {
            shared.close()
        }
        buildApk()
    }

    private suspend fun runWorkers(p: ApkScanPlan) {
        val report = QaReport()

        // v2.4.0: ảnh chụp cài đặt backend online một lần cho cả lượt — mọi
        // worker dùng chung ảnh chụp này (đổi cài đặt giữa chừng không ảnh
        // hưởng lượt đang chạy). OkHttpClient dùng chung connection pool.
        val online = SettingsStore(this).snapshot()
        val http = onlineHttpClient()
        // v3.0.0: factory engine AI TRÊN THIẾT BẠI (Gemma 3) dùng CHUNG cho cả
        // lượt — null trên máy < Android 12 thì nguồn tự ẩn khỏi chuỗi (giữ
        // nguyên hành vi cũ; bể chia sẻ MỘT engine cho mọi worker + đường zh)
        val onDevice = onDeviceEngineFactory(this)

        totalUnits = p.translatableCount
        progressBar.isIndeterminate = false
        progressBar.max = 100
        startTime = System.currentTimeMillis()
        doneCount.set(0)
        failCount.set(0)
        keptCount.set(0)
        MlKitTranslator.totalResults.set(0)
        MlKitTranslator.suspiciousResults.set(0)
        MlKitTranslator.dictionarySaves.set(0)
        // v2.3.0: thống kê theo nguồn dịch (bộ nhớ / AI / từ điển) cho lượt này
        TranslateStats.reset()

        val jobs = ArrayList<TranslatableUnit>()
        var base = 0
        for (u in p.units) {
            if (!u.translatable) continue
            val saved = checkpoint.get(u.checkpointKey)
            if (!retranslate && saved != null) {
                base++
            } else {
                jobs.add(u)
            }
        }
        baselineDone = base
        doneCount.set(base)

        // v2.2.0: tao bo dich zh CHI khi tap thuc su co chu Han — khoi tao
        // client ML Kit ton RAM/chi phi nen bo qua khi khong can.
        val hasHan = p.units.any { Cjk.hasIdeograph(it.originalBody) }

        val chan = Channel<TranslatableUnit>(Channel.UNLIMITED)
        val failedUnits = ConcurrentLinkedQueue<TranslatableUnit>()
        coroutineScope {
            launch {
                for (u in jobs) chan.send(u)
                chan.close()
            }
            repeat(WORKERS) {
                launch(Dispatchers.IO) {
                    val translator = MlKitTranslator(effectiveSource, targetLang)
                    val zhTranslator = if (hasHan) MlKitTranslator("zh", targetLang) else null
                    // v2.3.0 (tính năng 9): chuỗi nhà cung cấp bộ nhớ -> AI —
                    // mỗi worker có AI riêng (client ML Kit) nhưng CHUNG bộ nhớ dịch
                    // v2.4.0: chuỗi đầy đủ 5 lớp theo cài đặt (bộ nhớ -> khớp mờ
                    // -> ML Kit -> Lingva -> AI) — nguồn online chỉ có khi bật
                    val chain = ProviderChain.standardOnline(
                        memory, effectiveSource, targetLang, translator, online, http, onDevice
                    )
                    val zhChain = zhTranslator?.let {
                        ProviderChain.standardOnline(memory, "zh", targetLang, it, online, http, onDevice)
                    }
                    val engine = TranslationEngine(
                        chain,
                        maskPolicy = sharedMaskPolicy,
                        qaSink = report,
                        zhTranslator = zhChain,
                        targetLang = targetLang
                    )
                    try {
                        for (u in chan) {
                            while (paused && coroutineContext.isActive) delay(150)
                            if (!coroutineContext.isActive) break

                            val res = runCatching { engine.translateUnit(u) }
                            val ok = res.getOrNull()
                            when {
                                res.isSuccess && ok == null -> {
                                    checkpoint.put(u.checkpointKey, u.originalBody)
                                    keptCount.incrementAndGet()
                                }
                                res.isSuccess -> {
                                    checkpoint.put(u.checkpointKey, ok!!)
                                    pendingLogs.add(LogEntry(prev(u.originalBody), prev(ok), false))
                                }
                                else -> {
                                    AppLog.e("ApkMode", "Dịch thất bại [" + u.checkpointKey + "]", res.exceptionOrNull())
                                    failCount.incrementAndGet()
                                    failedUnits.add(u)
                                    pendingLogs.add(
                                        LogEntry(prev(u.originalBody), prev(u.originalBody) + " " + getString(R.string.log_fail), true)
                                    )
                                }
                            }
                            doneCount.incrementAndGet()
                            currentPreview = prev(u.originalBody)
                        }
                    } finally {
                        // Đóng chuỗi NHẢ engine on-device về bể — đóng trước bộ
                        // dịch lõi, mọi close() đều idempotent nên vô hại
                        chain.close()
                        zhChain?.close()
                        translator.close()
                        zhTranslator?.close()
                    }
                }
            }
        }

        // v2.2.0: bao toc do cuoi luot (so chuoi/phut thuc te) de nguoi dung
        // hieu hieu nang pipeline
        val elapsedMin = (System.currentTimeMillis() - startTime) / 60000.0
        val translatedNow = (doneCount.get() - baselineDone).coerceAtLeast(0)
        if (elapsedMin > 0.05 && translatedNow > 0) {
            val rate = (translatedNow / elapsedMin).toInt()
            AppLog.i("ApkMode", "Tốc độ dịch: " + rate + " chuỗi/phút (" +
                    translatedNow + " chuỗi / " + String.format(java.util.Locale.ROOT, "%.1f", elapsedMin) + " phút)")
            pendingLogs.add(LogEntry("•", getString(R.string.speed_fmt, rate), false))
        }

        // Luot sweep thu lai chuoi loi 1 lan voi client moi
        val toRetry = failedUnits.toList()
        if (toRetry.isNotEmpty()) {
            AppLog.w("ApkMode", "Sweep: thử lại " + toRetry.size + " chuỗi lỗi với client mới")
            pendingLogs.add(LogEntry("•", getString(R.string.retry_sweep_fmt, toRetry.size), true))
            val chan2 = Channel<TranslatableUnit>(Channel.UNLIMITED)
            coroutineScope {
                launch {
                    for (u in toRetry) chan2.send(u)
                    chan2.close()
                }
                repeat(WORKERS) {
                    launch(Dispatchers.IO) {
                        val translator = MlKitTranslator(effectiveSource, targetLang)
                        val zhTranslator = if (hasHan) MlKitTranslator("zh", targetLang) else null
                        // v3.0.0: sweep cũng đi qua chuỗi đầy đủ kèm nguồn on-device
                        val chain = ProviderChain.standardOnline(
                            memory, effectiveSource, targetLang, translator, online, http, onDevice
                        )
                        val zhChain = zhTranslator?.let {
                            ProviderChain.standardOnline(memory, "zh", targetLang, it, online, http, onDevice)
                        }
                        val engine = TranslationEngine(
                            chain,
                            maskPolicy = sharedMaskPolicy,
                            qaSink = report,
                            zhTranslator = zhChain,
                            targetLang = targetLang
                        )
                        try {
                            for (u in chan2) {
                                val res = runCatching { engine.translateUnit(u) }
                                val ok = res.getOrNull()
                                if (res.isSuccess && ok != null) {
                                    checkpoint.put(u.checkpointKey, ok)
                                    failCount.decrementAndGet()
                                    pendingLogs.add(LogEntry(prev(u.originalBody), prev(ok), false))
                                } else if (res.isSuccess) {
                                    AppLog.i("ApkMode", "Giữ nguyên sau sweep [" + u.checkpointKey + "]")
                                } else {
                                    AppLog.e("ApkMode", "Vẫn thất bại sau sweep [" + u.checkpointKey + "]", res.exceptionOrNull())
                                }
                            }
                        } finally {
                            chain.close()
                            zhChain?.close()
                            translator.close()
                            zhTranslator?.close()
                        }
                    }
                }
            }
        }
    }

    // ------------------------------------------------------------------
    // Pha 3: dong goi + ky + luu
    // ------------------------------------------------------------------
    private fun buildApk() {
        val module = apkModule ?: return
        val p = plan ?: return
        state = STATE_BUILDING
        updateButtons()
        txtStatus.text = getString(R.string.apk_building)
        progressBar.isIndeterminate = false

        jobRunning?.cancel()
        jobRunning = lifecycleScope.launch {
            try {
                runBuild(module, p)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                onPipelineError(e)
            }
        }
    }

    private suspend fun runBuild(module: ApkModule, p: ApkScanPlan) {
        withContext(Dispatchers.IO) { checkpoint.flush() }

        // v2.3.0 (tính năng 4): SOÁT AN TOÀN ĐỊNH DẠNG trước khi ghi vào APK —
        // bắt cả bản dịch người dùng sửa tay (placeholder hỏng, quá dài…)
        txtStatus.text = getString(R.string.audit_running)
        val audit = withContext(Dispatchers.IO) {
            FormatSafety.audit(p.units, { checkpoint.get(it) }, effectiveSource, targetLang)
        }
        lastAudit = audit
        ReviewSession.lastAuditSummary = audit.summaryLine()
        AppLog.i("ApkMode", "An toàn định dạng: " + audit.summaryLine())
        if (audit.errorCount > 0) {
            AppLog.w("ApkMode", "QA giữ bản gốc cho " + audit.errorCount + " bản dịch vi phạm bất biến")
        }

        txtStatus.text = getString(R.string.apk_applying)
        val applied = withContext(Dispatchers.IO) {
            ApkWriter.applyTranslations(module, p, checkpoint)
        }
        AppLog.i("ApkMode", "Đã ghi bản dịch: arsc=" + applied.arsc + ", xml=" + applied.xml +
                ", assets=" + applied.assets)
        pendingLogs.add(
            LogEntry(
                "•",
                getString(R.string.apk_applied_fmt, applied.arsc, applied.xml, applied.assets),
                false
            )
        )

        val outUnsigned = withContext(Dispatchers.IO) {
            val f = File(ApkOutput.workDir(this@ApkModeActivity), "build_unsigned.apk")
            f.delete()
            ApkWriter.writeApk(module, f) { path ->
                currentPreview = path
            }
            AppLog.i("ApkMode", "Đóng gói xong: " + f.length() + " byte")
            f
        }

        txtStatus.text = getString(R.string.apk_signing)
        val signed = withContext(Dispatchers.IO) {
            runCatching {
                val outSigned = File(ApkOutput.workDir(this@ApkModeActivity), "build_signed.apk")
                outSigned.delete()
                ApkSignerUtil.sign(outUnsigned, outSigned, p.info.minSdk)
                outSigned
            }.onFailure {
                AppLog.e("ApkMode", "Ký lại APK thất bại (minSdk=" + p.info.minSdk + ") — trả về bản CHƯA KÝ", it)
            }.getOrNull()
        }
        val resultFile = signed ?: outUnsigned
        // v2.3.0 (tính năng 5): đóng container lại với base đã dịch —
        // split/manifest/icon giữ nguyên byte như bản gốc
        val deliverable = withContext(Dispatchers.IO) {
            val c = containerInfo
            if (c != null) {
                val out = File(ApkOutput.workDir(this@ApkModeActivity), "container_out")
                ApkContainer.repack(c, resultFile, out)
                out
            } else resultFile
        }
        val resultName = if (containerInfo != null) ApkContainer.outputName(apkDisplayName)
            else ApkOutput.outputName(apkDisplayName, signed != null)
        val finalFile = withContext(Dispatchers.IO) {
            val dest = File(ApkOutput.resultDir(this@ApkModeActivity), resultName)
            if (dest.exists()) dest.delete()
            deliverable.copyTo(dest, overwrite = true)
            dest
        }
        lastResultFile = finalFile
        // container không cài trực tiếp được (cần trình cài split) — chỉ cho chia sẻ
        lastResultSigned = signed != null && containerInfo == null

        AppLog.i("ApkMode", "Kết quả: " + finalFile.name + " (" + finalFile.length() +
                " byte, ký=" + (signed != null) + ")")

        val downloads = withContext(Dispatchers.IO) {
            ApkOutput.copyToDownloads(this@ApkModeActivity, finalFile)
        }
        if (android.os.Build.VERSION.SDK_INT >= 29) {
            if (downloads != null) {
                AppLog.i("ApkMode", "Đã copy vào Download/: " + downloads)
            } else {
                AppLog.w("ApkMode", "Không copy được vào Download/ (file còn ở Android/data)")
            }
        }

        state = STATE_DONE
        updateButtons()
        txtStatus.text = getString(R.string.apk_done_short, doneCount.get())
        val dlNote = if (android.os.Build.VERSION.SDK_INT >= 29)
            getString(R.string.apk_done_downloads) else ""
        // v2.3.0: nhắc kết quả soát định dạng trong hộp thoại hoàn tất
        val auditNote = if (audit.flaggedCount > 0)
            "\n\n" + getString(
                R.string.audit_note_fmt,
                audit.flaggedCount, audit.errorCount, audit.warnCount
            ) else ""
        AlertDialog.Builder(this)
            .setTitle(R.string.apk_done_title)
            .setMessage(
                getString(R.string.apk_done_fmt, applied.arsc + applied.xml + applied.assets, finalFile.name) +
                        auditNote +
                        "\n\n" +
                        (if (signed != null) getString(R.string.apk_sign_ok) else getString(R.string.apk_sign_fail_fmt, "?")) +
                        dlNote
            )
            .setPositiveButton(android.R.string.ok, null)
            .show()
    }

    // ------------------------------------------------------------------
    // v2.3.0 (tính năng 3): báo cáo thống kê theo nguồn dịch
    // ------------------------------------------------------------------
    private fun showStatsDialog() {
        val sb = StringBuilder()
        sb.append(getString(R.string.stats_total_fmt, totalUnits)).append('\n')
        sb.append(getString(R.string.stats_done_fmt, doneCount.get())).append('\n')
        sb.append(getString(R.string.stats_kept_fmt, keptCount.get())).append('\n')
        sb.append(getString(R.string.stats_fail_fmt, failCount.get()))

        val elapsedMs = System.currentTimeMillis() - startTime
        val translatedNow = (doneCount.get() - baselineDone).coerceAtLeast(0)
        if (startTime > 0 && elapsedMs > 3000 && translatedNow > 0) {
            val rate = (translatedNow * 60000 / elapsedMs).toInt()
            sb.append('\n').append(getString(R.string.stats_time_fmt, formatDuration(elapsedMs / 60000f), rate))
        }

        // Nguồn bản dịch (tính năng 9 + nền thống kê của Batch 1)
        val stats = TranslateStats.snapshot()
        if (stats.isNotEmpty()) {
            sb.append("\n\n").append(getString(R.string.stats_source_title)).append('\n')
            stats[ProviderChain.TAG_MEMORY]?.let {
                sb.append(getString(R.string.stats_source_fmt, getString(R.string.stats_source_memory), it)).append('\n')
            }
            stats[ProviderChain.TAG_FUZZY]?.let {
                sb.append(getString(R.string.stats_source_fmt, getString(R.string.stats_source_fuzzy), it)).append('\n')
            }
            stats[ProviderChain.TAG_MLKIT]?.let {
                sb.append(getString(R.string.stats_source_fmt, getString(R.string.stats_source_mlkit), it)).append('\n')
            }
            val dictSaves = MlKitTranslator.dictionarySaves.get()
            if (dictSaves > 0) {
                sb.append(getString(R.string.stats_source_fmt, getString(R.string.stats_source_dict), dictSaves)).append('\n')
            }
            stats[ProviderChain.TAG_LINGVA]?.let {
                sb.append(getString(R.string.stats_source_fmt, getString(R.string.stats_source_lingva), it)).append('\n')
            }
            stats[ProviderChain.TAG_AI]?.let {
                sb.append(getString(R.string.stats_source_fmt, getString(R.string.stats_source_ai), it)).append('\n')
            }
            stats["miss"]?.let {
                sb.append(getString(R.string.stats_source_fmt, getString(R.string.stats_source_miss), it)).append('\n')
            }
        }

        // Bộ nhớ dịch (Room)
        val memSize = runCatching { memory.size() }.getOrDefault(0)
        if (memSize > 0) {
            sb.append('\n').append(getString(R.string.stats_memory_db_fmt, memSize))
        }

        // An toàn định dạng (tính năng 4)
        lastAudit?.let { audit ->
            sb.append('\n').append(getString(R.string.stats_audit_fmt, audit.summaryLine()))
        }

        val reportText = sb.toString()
        AlertDialog.Builder(this)
            .setTitle(R.string.stats_title)
            .setMessage(reportText)
            .setPositiveButton(android.R.string.ok, null)
            .setNegativeButton(R.string.stats_share) { _, _ ->
                runCatching {
                    val send = Intent(Intent.ACTION_SEND)
                    send.type = "text/plain"
                    send.putExtra(Intent.EXTRA_TEXT, reportText)
                    startActivity(Intent.createChooser(send, getString(R.string.stats_share)))
                }.onFailure { AppLog.e("ApkMode", "Chia sẻ báo cáo thất bại", it) }
            }
            .show()
    }

    // ------------------------------------------------------------------
    // v2.3.0 (tính năng 11): giao lượt dịch NỀN qua WorkManager — thoát app
    // công việc vẫn chạy, thông báo tiến trình + ETA, kết quả vào Download
    // ------------------------------------------------------------------
    private fun onTranslateInBackground() {
        val workFile = apkWorkFile
        if (workFile == null || plan == null) {
            txtStatus.text = getString(R.string.apk_no_file)
            return
        }
        val go: () -> Unit = {
            runCatching {
                ApkTranslateWorker.enqueue(
                    this, workFile, apkDisplayName,
                    effectiveSource, targetLang, retranslate,
                    chkBinaryXml.isChecked, chkAssetsXml.isChecked
                )
                state = STATE_STOPPED
                updateButtons()
                txtStatus.text = getString(R.string.bg_started)
                AppLog.i("ApkMode", "Đã giao lượt dịch trong nền")
            }.onFailure { AppLog.e("ApkMode", "Giao dịch nền thất bại", it) }
            Unit
        }
        if (android.os.Build.VERSION.SDK_INT >= 33 &&
            checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) !=
            android.content.pm.PackageManager.PERMISSION_GRANTED
        ) {
            pendingBgAction = go
            requestNotifPermission.launch(android.Manifest.permission.POST_NOTIFICATIONS)
        } else {
            go()
        }
    }

    private fun shareResult() {
        val f = lastResultFile ?: return
        runCatching {
            startActivity(Intent.createChooser(ApkOutput.shareIntent(this, f), getString(R.string.apk_share)))
        }.onFailure { AppLog.e("ApkMode", "Chia sẻ APK thất bại", it) }
    }

    private fun installResult() {
        val f = lastResultFile ?: return
        runCatching {
            startActivity(ApkOutput.installIntent(this, f))
        }.onFailure {
            AppLog.e("ApkMode", "Cài APK thất bại", it)
            AlertDialog.Builder(this)
                .setTitle(R.string.error_title)
                .setMessage(it.message ?: "?")
                .setPositiveButton(android.R.string.ok, null)
                .show()
        }
    }

    // ------------------------------------------------------------------
    // Dieu khien + UI tick
    // ------------------------------------------------------------------
    private fun onToggleRun() {
        when (state) {
            STATE_RUNNING -> {
                paused = true
                flushCheckpointAsync()
                state = STATE_PAUSED
                txtStatus.text = getString(R.string.paused)
            }
            STATE_PAUSED -> {
                paused = false
                state = STATE_RUNNING
            }
            else -> startTranslation()
        }
        updateButtons()
    }

    private fun onStopClicked() {
        AlertDialog.Builder(this)
            .setMessage(R.string.confirm_stop)
            .setPositiveButton(R.string.yes) { _, _ ->
                jobRunning?.cancel()
                flushCheckpointAsync()
                paused = false
                state = STATE_STOPPED
                txtStatus.text = getString(R.string.stopped)
                updateButtons()
                // v2.3.0: nếu có lượt dịch nền đang chạy thì hủy luôn
                runCatching { ApkTranslateWorker.cancel(this@ApkModeActivity) }
            }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }

    private fun onPipelineError(e: Exception) {
        AppLog.e("ApkMode", "LỖI PIPELINE (state=" + state + ")", e)
        state = STATE_STOPPED
        updateButtons()
        val msg = e.message ?: e.javaClass.simpleName
        txtStatus.text = getString(R.string.error_msg_fmt, msg)
        AlertDialog.Builder(this)
            .setTitle(R.string.error_title)
            .setMessage(getString(R.string.error_msg_fmt, msg))
            .setPositiveButton(android.R.string.ok, null)
            .show()
    }

    private fun flushCheckpointAsync() {
        bgScope.launch { runCatching { checkpoint.flush() } }
    }

    private fun startTick() {
        tickJob?.cancel()
        tickJob = lifecycleScope.launch {
            while (isActive) {
                delay(UI_TICK_MS)
                if (state == STATE_RUNNING || state == STATE_PAUSED) refreshProgressUi()
                drainLogs()
            }
        }
    }

    private fun drainLogs() {
        if (pendingLogs.isEmpty()) return
        val current = ArrayList(logAdapter.currentList)
        var added = 0
        while (added < MAX_LOG_DRAIN_PER_TICK) {
            val e = pendingLogs.poll() ?: break
            current.add(e)
            added++
        }
        while (current.size > MAX_LOG_ROWS) current.removeAt(0)
        logAdapter.submitList(current)
    }

    private fun refreshProgressUi() {
        val done = doneCount.get()
        val failed = failCount.get()
        val kept = keptCount.get()
        val pct = if (totalUnits > 0) done * 100 / totalUnits else 0
        progressBar.setProgressCompat(pct, true)

        val elapsedMs = System.currentTimeMillis() - startTime
        val translatedNow = (done - baselineDone).coerceAtLeast(0)
        val rate = if (elapsedMs > 8000) translatedNow * 60000 / elapsedMs else -1
        val eta: String = if (rate > 0) {
            val remainMin = (totalUnits - done) / rate.toFloat()
            formatDuration(remainMin)
        } else "…"
        val rateText = if (rate > 0) rate.toString() else "…"
        txtProgress.text = getString(R.string.progress_fmt, done, totalUnits, pct, rateText, eta)
        txtStatDone.text = getString(R.string.stat_done_fmt, done)
        txtStatFail.text = getString(R.string.stat_fail_fmt, failed)
        txtStatKept.text = getString(R.string.stat_kept_fmt, kept)
        txtCurrent.text = currentPreview
    }

    private fun formatDuration(minutes: Float): String {
        return when {
            minutes < 1f -> getString(R.string.eta_under_1m)
            minutes < 60f -> getString(R.string.eta_minutes, minutes.roundToIntCompat())
            else -> getString(R.string.eta_hours, (minutes / 60).toInt(), (minutes % 60).roundToIntCompat())
        }
    }

    private fun Float.roundToIntCompat(): Int = kotlin.math.round(this).toInt()

    private fun prev(s: String): String = s.replace('\n', ' ').trim().take(90)

    private fun updateButtons() {
        btnStart.isEnabled = state == STATE_READY
        when (state) {
            STATE_RUNNING -> {
                btnPause.text = getString(R.string.pause)
                btnPause.visibility = Button.VISIBLE
                btnStop.visibility = Button.VISIBLE
            }
            STATE_PAUSED, STATE_STOPPED, STATE_IDLE, STATE_READY -> {
                btnPause.text = getString(R.string.resume)
                btnPause.visibility = if (state == STATE_PAUSED) Button.VISIBLE else Button.GONE
                btnStop.visibility = Button.GONE
            }
            STATE_PREPARING, STATE_BUILDING -> {
                btnPause.visibility = Button.GONE
                btnStop.visibility = Button.GONE
            }
            STATE_DONE -> {
                btnPause.visibility = Button.GONE
                btnStop.visibility = Button.GONE
            }
        }
        val canBuild = plan != null && (state == STATE_DONE || state == STATE_STOPPED || state == STATE_PAUSED)
        btnBuild.visibility = if (canBuild) Button.VISIBLE else Button.GONE
        val showResult = state == STATE_DONE && lastResultFile != null
        btnShare.visibility = if (showResult) Button.VISIBLE else Button.GONE
        btnInstall.visibility = if (showResult && lastResultSigned) Button.VISIBLE else Button.GONE
        // v2.3.0: xem trước có sẵn sau khi quét; thống kê có sau khi đã dịch
        btnReview.visibility = if (plan != null && state in intArrayOf(STATE_READY, STATE_RUNNING, STATE_PAUSED, STATE_STOPPED, STATE_DONE))
            Button.VISIBLE else Button.GONE
        btnStats.visibility = if (plan != null && state in intArrayOf(STATE_RUNNING, STATE_PAUSED, STATE_STOPPED, STATE_DONE))
            Button.VISIBLE else Button.GONE
        // v2.3.0 (tính năng 11): dịch nền khả dụng khi đã quét xong và chưa đang chạy
        btnBg.visibility = if (plan != null && state in intArrayOf(STATE_READY, STATE_STOPPED))
            Button.VISIBLE else Button.GONE
    }

    override fun onPause() {
        super.onPause()
        flushCheckpointAsync()
    }

    override fun onDestroy() {
        super.onDestroy()
        tickJob?.cancel()
        jobRunning?.cancel()
        flushCheckpointAsync()
        bgScope.cancel()
        runCatching { apkModule?.destroy() }
        apkModule = null
        // v2.3.0: đóng phiên xem trước/chỉnh sửa
        ReviewSession.clear()
    }
}
