package com.zai.apktranslator

import android.net.Uri
import android.os.Bundle
import android.provider.DocumentsContract
import android.view.WindowManager
import android.widget.Button
import android.widget.TextView
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.progressindicator.LinearProgressIndicator
import com.zai.apktranslator.core.Exporter
import com.zai.apktranslator.core.OutputGuard
import com.zai.apktranslator.core.ResFile
import com.zai.apktranslator.core.ResParser
import com.zai.apktranslator.core.ResScanner
import com.zai.apktranslator.core.ScanCache
import com.zai.apktranslator.core.TranslatableUnit
import com.zai.apktranslator.log.AppLog
import com.zai.apktranslator.store.CheckpointStore
import com.zai.apktranslator.translate.Cjk
import com.zai.apktranslator.translate.LanguageCatalog
import com.zai.apktranslator.translate.LanguageDetector
import com.zai.apktranslator.translate.MaskPolicy
import com.zai.apktranslator.translate.MaskStyle
import com.zai.apktranslator.translate.MlKitTranslator
import com.zai.apktranslator.translate.TranslationEngine
import com.zai.apktranslator.translate.UserGlossary
import com.zai.apktranslator.qa.QaReport
import com.zai.apktranslator.ui.LogAdapter
import com.zai.apktranslator.ui.LogEntry
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import java.util.concurrent.ConcurrentLinkedQueue
import java.util.concurrent.atomic.AtomicInteger

/**
 * Man hinh dich — v1.4.0 chong chuoi bi "dinh" ban goc Trung:
 *
 *  - Chuoi that bai (ML Kit loi / echo ban goc / van con chu Han) KHONG duoc
 *    luu vao checkpoint — lan chay sau se tu dong dich lai dung nhung chuoi
 *    do. Truoc day ban goc Trung bi luu thanh "ket qua" nen chuoi Trung
 *    xuyen su den file xuat va khong bao gio duoc thu lai.
 *  - Ket thuc luot dich co LUOT SWEEP: thu lai toan bo chuoi loi 1 lan voi
 *    client moi (hic ngan han cua ML Kit thuong tu phuc).
 *  - Giu nguyen toi uu v1.3.1: quet/parse IO song song, 4 worker dich,
 *    checkpoint ghi lo, tick UI 200ms, watchdog 90s, bat loi tong the.
 *
 * v1.7.0 — noi day day du voi engine v1.6.0:
 *  - Che do mat na nguyen cau BAT voi MOT doi tuong MaskPolicy dung chung
 *    cho moi worker (cau dao MaskHealth dem chung toan phien).
 *  - Nap tu dien thuat ngu nguoi dung tu tep user_glossary.tsv dat trong
 *    thu muc nguoi dung chon (khong co tep thi bo qua, khong loi).
 *  - Cong QA (QaReport) nhan ket qua tu moi worker: cuoi luot dich xuat
 *    qa-report.tsv de soat bang Excel/Sheets; chuoi bi tu choi (vi pham
 *    bat bien) duoc ghi chu ro trong hop thoai hoan tat.
 *  - Huy bgScope trong onDestroy (khong con leak coroutine).
 *
 * v1.8.0 — noi router Trung + cong an toan dong goi:
 *  - Neu tep co chu Han (tep Chromium fork thuong co ~100 chuoi Trung ke ca
 *    khi nguon chon "en") — dam bao mo hinh zh va moi worker co 1 bo dich
 *    zh rieng truyen vao engine (router D22). Tai that bai khong chan quy
 *    trinh: bo dich zh van con du phong tu dien offline 1303 muc.
 *  - Xuat file: cong an toan OutputGuard trong ResSplicer tu ve ban goc cac
 *    don vi pha tep — bao so luong ve ban goc tren man hinh dich.
 *
 * v2.1.0 — trinh ghi log toan cuc: moi diem nuot loi cam deu ghi vao
 * AppLog (file logs/current.log trong bo nho rieng cua app) kem stack
 * trace — khong con truong hop loi chi hien "Co loi: ..." ma khong co
 * du lieu ky thuat de chan doan.
 *
 * v2.2.0 — chon cap ngon ngu tu y: nhan extra 'target' (ngon ngu dich do
 * nguoi dung chon, mac dinh vi); quet TRUOC khi tai mo hinh de co du lieu
 * cho AI nhan dien ngon ngu khi nguon chon 'auto'; bo dich zh chi tao khi
 * tep co chu Han; moi client/engine truyen dung cap nguon -> dich.
 */
class TranslationActivity : AppCompatActivity() {

    companion object {
        private const val STATE_IDLE = 0
        private const val STATE_DOWNLOADING = 1
        private const val STATE_RUNNING = 2
        private const val STATE_PAUSED = 3
        private const val STATE_STOPPED = 4
        private const val STATE_DONE = 5
        private const val WORKERS = 4
        private const val SCAN_PARALLEL = 4
        private const val UI_TICK_MS = 200L
        private const val WATCHDOG_TIMEOUT_MS = 90_000L
        private const val MAX_LOG_ROWS = 120
        private const val MAX_LOG_DRAIN_PER_TICK = 40
    }

    private lateinit var checkpoint: CheckpointStore
    private lateinit var txtStatus: TextView
    private lateinit var txtProgress: TextView
    private lateinit var txtCurrent: TextView
    private lateinit var txtStatDone: TextView
    private lateinit var txtStatFail: TextView
    private lateinit var txtStatKept: TextView
    private lateinit var progressBar: LinearProgressIndicator
    private lateinit var btnPause: Button
    private lateinit var btnStop: Button
    private lateinit var btnExport: Button
    private lateinit var logAdapter: LogAdapter

    private var treeUri: Uri? = null
    private var sourceLang: String = "en"
    // v2.2.0: ngon ngu dich do nguoi dung chon + ngon ngu nguon thuc te
    // (khi nguon chon "auto", AI nhan dien sau khi quet tep)
    private var targetLang: String = "vi"
    private var effectiveSource: String = "en"
    private var retranslate = false

    @Volatile private var paused = false
    private var state = STATE_IDLE
    private var jobRunning: Job? = null
    private var tickJob: Job? = null
    private var sharedTranslator: MlKitTranslator? = null

    private var files: List<Pair<ResFile, List<TranslatableUnit>>> = emptyList()

    // v1.7.0 — che do mat na: MOT doi tuong dung chung cho moi worker de cau
    // dao (MaskHealth) dem chung toan phien. Kieu BRACE thu truoc,
    // BRACKET_HASH thu sau; ca hai hong thi roi ve cat doan nhu cu.
    private val sharedMaskPolicy = MaskPolicy(listOf(MaskStyle.BRACE, MaskStyle.BRACKET_HASH))

    // Tu dien thuat ngu nguoi dung: tep "user_glossary.tsv" dat trong thu muc
    // nguoi dung chon (cung cap voi values/). Khong co tep thi bo qua.
    @Volatile private var userGlossary: UserGlossary? = null

    // Bao cao QA cua luot dich hien tai (cong QA nam trong engine)
    @Volatile private var qaReport: QaReport? = null

    private var totalUnits = 0
    private var baselineDone = 0
    private var startTime = 0L

    private val doneCount = AtomicInteger(0)
    private val failCount = AtomicInteger(0)
    private val keptCount = AtomicInteger(0)
    @Volatile private var currentPreview: String = ""

    // Tien do quet tep (doc boi worker IO, ve boi tick 200ms tren main)
    private val scanTotal = AtomicInteger(0)
    private val scanDone = AtomicInteger(0)

    // Hang doi log ghi boi worker, xe boi tick 200ms (khong tranh chap UI)
    private val pendingLogs = ConcurrentLinkedQueue<LogEntry>()

    // Watchdog
    private val watchdogLastDone = AtomicInteger(0)
    @Volatile private var watchdogLastChangeAt = 0L
    @Volatile private var watchdogFired = false
    @Volatile private var sweepActive = false

    // Scope doc lap de flush checkpoint sau main thread (onPause co the
    // chay khi lifecycleScope sap bi huy)
    private val bgScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val exportTree =
        registerForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
            if (uri != null) runExport(uri)
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_translation)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

        // v2.1.0: khoi dong trinh ghi log toan cuc
        AppLog.init(this)

        // Chi tao bo luu — viec doc tep progress.jsonl (co the rat dai) se
        // chay tren IO trong pipeline, khong lam tre man hinh.
        checkpoint = CheckpointStore(this)

        txtStatus = findViewById(R.id.txtStatus)
        txtProgress = findViewById(R.id.txtProgress)
        txtCurrent = findViewById(R.id.txtCurrent)
        txtStatDone = findViewById(R.id.txtStatDone)
        txtStatFail = findViewById(R.id.txtStatFail)
        txtStatKept = findViewById(R.id.txtStatKept)
        progressBar = findViewById(R.id.progressBar)
        btnPause = findViewById(R.id.btnPause)
        btnStop = findViewById(R.id.btnStop)
        btnExport = findViewById(R.id.btnExport)

        logAdapter = LogAdapter()
        val rv = findViewById<RecyclerView>(R.id.logList)
        rv.layoutManager = LinearLayoutManager(this)
        rv.adapter = logAdapter

        treeUri = Uri.parse(intent.getStringExtra("tree_uri") ?: "")
        sourceLang = intent.getStringExtra("lang") ?: "en"
        targetLang = intent.getStringExtra("target") ?: "vi"
        retranslate = intent.getBooleanExtra("retranslate", false)

        AppLog.i("Trans", "Mở phiên dịch thư mục (nguồn=" + sourceLang +
                ", đích=" + targetLang + ", dịch lại=" + retranslate + ")")

        btnPause.setOnClickListener { onToggleRun() }
        btnStop.setOnClickListener { onStopClicked() }
        btnExport.setOnClickListener { exportTree.launch(null) }

        updateButtons()
        startTick()
        startPipeline()
    }

    /** Vong lap ve UI 200ms: thanh tien trinh + feed log + watchdog. */
    private fun startTick() {
        tickJob?.cancel()
        tickJob = lifecycleScope.launch {
            while (isActive) {
                delay(UI_TICK_MS)
                if (state == STATE_RUNNING || state == STATE_PAUSED) refreshProgressUi()
                if (state == STATE_DOWNLOADING && scanTotal.get() > 0 &&
                    scanDone.get() < scanTotal.get()
                ) {
                    txtStatus.text =
                        getString(R.string.parsing_progress_fmt, scanDone.get(), scanTotal.get())
                }
                drainLogs()
                watchdogCheck()
            }
        }
    }

    private fun watchdogCheck() {
        if (state != STATE_RUNNING) return
        if (sweepActive) {
            // Luot sweep thu lai chuoi loi chay cham hon nhung van tien trien
            watchdogLastChangeAt = System.currentTimeMillis()
            return
        }
        val done = doneCount.get()
        if (done != watchdogLastDone.get()) {
            watchdogLastDone.set(done)
            watchdogLastChangeAt = System.currentTimeMillis()
            return
        }
        if (!watchdogFired &&
            watchdogLastChangeAt > 0 &&
            System.currentTimeMillis() - watchdogLastChangeAt > WATCHDOG_TIMEOUT_MS &&
            done < totalUnits
        ) {
            watchdogFired = true
            paused = true
            flushCheckpointAsync()
            state = STATE_PAUSED
            updateButtons()
            txtStatus.text = getString(R.string.paused)
            AlertDialog.Builder(this)
                .setTitle(R.string.auto_pause_title)
                .setMessage(R.string.auto_pause_msg)
                .setPositiveButton(R.string.resume) { _, _ ->
                    onToggleRun()
                    watchdogFired = false
                }
                .setNegativeButton(R.string.cancel, null)
                .show()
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
                watchdogLastChangeAt = System.currentTimeMillis()
                watchdogFired = false
                state = STATE_RUNNING
            }
            else -> startPipeline()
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
            }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }

    private fun startPipeline() {
        paused = false
        watchdogFired = false
        state = STATE_DOWNLOADING
        updateButtons()
        txtStatus.text = getString(R.string.checking_model)
        progressBar.isIndeterminate = true
        txtProgress.text = ""
        txtCurrent.text = ""
        scanTotal.set(0)
        scanDone.set(0)

        jobRunning = lifecycleScope.launch {
            try {
                runPipeline()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                onPipelineError(e)
            }
        }
    }

    /** Toan bo pha chuan bi + dich — loi bat tong the o startPipeline. */
    private suspend fun runPipeline() {
        val uri = treeUri ?: return

        // 1. Doc tien do da luu (IO — tep progress co the rat dai voi hang
        //    nghin chuoi; doc tren main thread la nguyen nhan do man hinh).
        withContext(Dispatchers.IO) { checkpoint.load() }

        // 2. Danh sach tep: dung lai ket qua quet o man hinh chinh neu con
        //    (khong doc + parse lai), khong thi quet song song tren IO.
        //    v2.2.0: quet TRUOC khi tai mo hinh — de co du lieu cho AI nhan
        //    dien ngon ngu khi nguoi dung chon "auto".
        val uriKey = uri.toString()
        txtStatus.text = getString(R.string.parsing_files)
        files = if (ScanCache.matches(uriKey)) {
            ScanCache.files()
        } else {
            val parsed = scanFilesParallel(uri)
            ScanCache.store(uriKey, parsed)
            parsed
        }
        scanTotal.set(0)
        totalUnits = files.sumOf { it.second.count { u -> u.translatable } }
        progressBar.isIndeterminate = false
        progressBar.max = 100

        // v2.2.0: nguon "auto" — AI tu nhan dien ngon ngu tu mau chuoi da quet
        if (sourceLang == LanguageCatalog.AUTO) {
            txtStatus.text = getString(R.string.detecting_lang)
            val samples = files.asSequence()
                .flatMap { it.second.asSequence() }
                .filter { it.translatable }
                .map { it.originalBody }
                .take(80).toList()
            val detected = LanguageDetector().use { it.detectFromSamples(samples) }
            effectiveSource = detected ?: LanguageCatalog.DEFAULT_SOURCE
            AppLog.i(
                "Trans",
                "AI nhận diện ngôn ngữ nguồn: " + effectiveSource +
                    (if (detected == null) " (mặc định vì không đoán được)" else "")
            )
        } else {
            effectiveSource = sourceLang
        }

        // 3. Mo hinh dich (theo ngon ngu nguon thuc te + dich da chon)
        txtStatus.text = getString(R.string.checking_model)
        val shared = MlKitTranslator(effectiveSource, targetLang)
        sharedTranslator = shared
        val modelOk = withContext(Dispatchers.IO) { shared.ensureModels() }
        if (!modelOk) {
            AppLog.w("Trans", "Không tải được mô hình dịch '" + effectiveSource + " → " + targetLang + "' — cần mạng để tải mô hình ML Kit")
            state = STATE_STOPPED
            progressBar.isIndeterminate = false
            txtStatus.text = getString(R.string.model_error)
            updateButtons()
            return
        }

        // v1.7.0: nap tu dien nguoi dung (neu co user_glossary.tsv trong thu
        // muc nguoi dung chon). Loi cu phap tung dong khong lam hong dich —
        // chi ghi vao warnings va hien len log de nguoi dung sua.
        userGlossary = loadUserGlossary()
        userGlossary?.let { ug ->
            if (ug.warnings.isNotEmpty()) {
                pendingLogs.add(
                    LogEntry(
                        "•",
                        "user_glossary.tsv: " + ug.warnings.take(3).joinToString("; "),
                        true
                    )
                )
            }
        }

        // v1.8.0 (D22): tep co chu Han (tep Chromium fork thuong co ~100 chuoi
        // Trung ke ca khi nguon chon "en") — dam bao mo hinh zh de router
        // Trung->Viet trong engine hoat dong. Chi tai khi tep thuc su co chu
        // Han; tai that bai khong chan quy trinh: bo dich zh van con du phong
        // tu dien offline 1303 muc.
        if (files.any { (_, us) -> us.any { Cjk.hasIdeograph(it.originalBody) } }) {
            val zhProbe = MlKitTranslator("zh", targetLang)
            try {
                withContext(Dispatchers.IO) { zhProbe.ensureModels() }
            } finally {
                zhProbe.close()
            }
        }

        runTranslation()
    }

    /**
     * Tim tep "user_glossary.tsv" ngay trong thu muc nguoi dung chon (root
     * cua treeUri), doc van ban va parse. Khong co tep -> null.
     */
    private fun loadUserGlossary(): UserGlossary? {
        val uri = treeUri ?: return null
        return runCatching {
            val cr = contentResolver
            val rootDoc = DocumentsContract.buildDocumentUriUsingTree(
                uri, DocumentsContract.getTreeDocumentId(uri)
            )
            val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(
                rootDoc, DocumentsContract.getDocumentId(rootDoc)
            )
            var text: String? = null
            cr.query(
                childrenUri,
                arrayOf(
                    DocumentsContract.Document.COLUMN_DOCUMENT_ID,
                    DocumentsContract.Document.COLUMN_DISPLAY_NAME
                ),
                null, null, null
            )?.use { c ->
                while (c.moveToNext()) {
                    if ("user_glossary.tsv".equals(c.getString(1), ignoreCase = true)) {
                        val doc = DocumentsContract.buildDocumentUriUsingTree(rootDoc, c.getString(0))
                        text = cr.openInputStream(doc)?.use { ins ->
                            ins.bufferedReader(Charsets.UTF_8).readText()
                        }
                        break
                    }
                }
            }
            text?.let { UserGlossary.parse(it) }
        }.getOrNull()
    }

    /**
     * Doc + parse song song 4 tep tren IO. Moi tep co runCatching rieng:
     * tep XML loi/lech chi bi bo qua, khong lam hong toan bo lan quet.
     */
    private suspend fun scanFilesParallel(
        uri: Uri
    ): List<Pair<ResFile, List<TranslatableUnit>>> = withContext(Dispatchers.IO) {
        val scanned = ResScanner.listXmlFiles(this@TranslationActivity, uri)
        scanTotal.set(scanned.size)
        val sem = Semaphore(SCAN_PARALLEL)
        scanned.map { f ->
            async {
                sem.withPermit {
                    val r = runCatching {
                        val text = ResScanner.readText(this@TranslationActivity, f.uri)
                            ?: return@runCatching null
                        if (!text.contains("<string") && !text.contains("<plurals") &&
                            !text.contains("<string-array")
                        ) return@runCatching null

                        val rf = ResFile(f.uri.toString(), f.displayName, f.relPath, text)
                        val units = ResParser.parse(rf)
                        if (units.none { it.translatable }) return@runCatching null
                        rf to units
                    }.onFailure {
                        AppLog.e("Trans", "Quét/parse thất bại: " + f.displayName, it)
                    }.getOrNull()
                    scanDone.incrementAndGet()
                    r
                }
            }
        }.awaitAll().filterNotNull()
    }

    private suspend fun runTranslation() {
        state = STATE_RUNNING
        updateButtons()
        txtStatus.text = getString(R.string.running)
        startTime = System.currentTimeMillis()
        doneCount.set(0)
        failCount.set(0)
        keptCount.set(0)
        MlKitTranslator.totalResults.set(0)
        MlKitTranslator.suspiciousResults.set(0)
        watchdogLastDone.set(0)
        watchdogLastChangeAt = startTime
        watchdogFired = false

        // v1.7.0: bao cao QA moi cho moi luot dich (cong QA nam trong engine:
        // co ERROR thi ban dich bi tu choi — giu ban goc — va ghi vao bao cao)
        val report = QaReport()
        qaReport = report

        val jobs = ArrayList<TranslatableUnit>()
        var base = 0
        for ((_, units) in files) {
            for (u in units) {
                if (!u.translatable) continue
                val saved = checkpoint.get(u.checkpointKey)
                if (!retranslate && saved != null) {
                    base++
                } else {
                    jobs.add(u)
                }
            }
        }
        baselineDone = base
        doneCount.set(base)
        refreshProgressUi()

        // v2.2.0: bo dich zh chi tao khi tap thuc su co chu Han (ton RAM)
        val hasHan = files.any { (_, us) -> us.any { Cjk.hasIdeograph(it.originalBody) } }

        val chan = Channel<TranslatableUnit>(Channel.UNLIMITED)
        val failedUnits = ConcurrentLinkedQueue<TranslatableUnit>()
        coroutineScope {
            launch {
                for (u in jobs) chan.send(u)
                chan.close()
            }
            repeat(WORKERS) {
                launch(Dispatchers.IO) {
                    // Moi worker mot client ML Kit rieng de an toan thread.
                    // v1.8.0: engine dung TextTranslator + mat na chung + tu
                    // dien nguoi dung + cong QA chung + bo dich zh rieng cho
                    // cac doan chu Han (router D22).
                    val translator = MlKitTranslator(effectiveSource, targetLang)
                    val zhTranslator = if (hasHan) MlKitTranslator("zh", targetLang) else null
                    val engine = TranslationEngine(
                        translator,
                        maskPolicy = sharedMaskPolicy,
                        userGlossary = userGlossary,
                        qaSink = report,
                        zhTranslator = zhTranslator,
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
                                    // Skip hop le / bi cong QA tu choi: giu ban goc
                                    checkpoint.put(u.checkpointKey, u.originalBody)
                                    keptCount.incrementAndGet()
                                    pendingLogs.add(
                                        LogEntry(
                                            cleanPreview(u.originalBody),
                                            cleanPreview(u.originalBody) + " " +
                                                    getString(R.string.log_kept),
                                            true
                                        )
                                    )
                                }
                                res.isSuccess -> {
                                    checkpoint.put(u.checkpointKey, ok!!)
                                    pendingLogs.add(
                                        LogEntry(
                                            cleanPreview(u.originalBody),
                                            cleanPreview(ok),
                                            false
                                        )
                                    )
                                }
                                else -> {
                                    AppLog.e("Trans", "Dịch thất bại [" + u.checkpointKey + "]", res.exceptionOrNull())
                                    // v1.4.0: THAT BAI khong luu checkpoint —
                                    // lan chay sau se tu dich lai dung chuoi do
                                    // (truoc day ban goc bi luu thanh "ket qua"
                                    // nen chuoi Trung bi dinh mai mai).
                                    failCount.incrementAndGet()
                                    failedUnits.add(u)
                                    pendingLogs.add(
                                        LogEntry(
                                            cleanPreview(u.originalBody),
                                            cleanPreview(u.originalBody) + " " +
                                                    getString(R.string.log_fail),
                                            true
                                        )
                                    )
                                }
                            }
                            doneCount.incrementAndGet()
                            currentPreview = cleanPreview(u.originalBody)
                        }
                    } finally {
                        translator.close()
                        zhTranslator?.close()
                    }
                }
            }
        }

        // LUOT SWEEP: thu lai cac chuoi that bai 1 lan voi client moi —
        // hic ngan han cua ML Kit thuong tu phuc sau vai giay.
        val toRetry = failedUnits.toList()
        if (toRetry.isNotEmpty()) {
            sweepActive = true
            AppLog.w("Trans", "Sweep: thử lại " + toRetry.size + " chuỗi lỗi với client mới")
            pendingLogs.add(
                LogEntry("•", getString(R.string.retry_sweep_fmt, toRetry.size), true)
            )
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
                        val engine = TranslationEngine(
                            translator,
                            maskPolicy = sharedMaskPolicy,
                            userGlossary = userGlossary,
                            qaSink = report,
                            zhTranslator = zhTranslator,
                            targetLang = targetLang
                        )
                        try {
                            for (u in chan2) {
                                while (paused && coroutineContext.isActive) delay(150)
                                if (!coroutineContext.isActive) break
                                val res = runCatching { engine.translateUnit(u) }
                                val ok = res.getOrNull()
                                if (res.isSuccess && ok != null) {
                                    checkpoint.put(u.checkpointKey, ok)
                                    failCount.decrementAndGet()
                                    pendingLogs.add(
                                        LogEntry(
                                            cleanPreview(u.originalBody),
                                            cleanPreview(ok),
                                            false
                                        )
                                    )
                                } else {
                                    AppLog.e("Trans", "Vẫn thất bại sau sweep [" + u.checkpointKey + "]", res.exceptionOrNull())
                                    // Van loi: khong luu — lan chay sau se thu tiep
                                    pendingLogs.add(
                                        LogEntry(
                                            cleanPreview(u.originalBody),
                                            cleanPreview(u.originalBody) + " " +
                                                    getString(R.string.log_fail_still),
                                            true
                                        )
                                    )
                                }
                            }
                        } finally {
                            translator.close()
                            zhTranslator?.close()
                        }
                    }
                }
            }
            sweepActive = false
        }

        withContext(Dispatchers.IO) { checkpoint.flush() }

        // v1.7.0: xuat bao cao QA (qa-report.tsv) neu co chuoi can soat / bi
        // tu choi, de soat bang Excel/Sheets va chinh sua nhap lai.
        if (report.all().isNotEmpty()) {
            val rej = report.rejected().size
            val top = report.summary().take(4).joinToString(", ") { "${it.first}:${it.second}" }
            val f = runCatching {
                withContext(Dispatchers.IO) {
                    Exporter.writeLocal(this@TranslationActivity, "qa-report.tsv", report.toTsv())
                }
            }.getOrNull()
            pendingLogs.add(
                LogEntry(
                    "•",
                    getString(R.string.qa_log_fmt, report.all().size, rej, top) +
                        (f?.let { " → ${it.absolutePath}" } ?: ""),
                    true
                )
            )
        }

        currentPreview = ""
        refreshProgressUi()
        drainLogs()

        state = STATE_DONE
        updateButtons()
        txtStatus.text = getString(R.string.finished)
        // Canh bao neu ML Kit tra ve ket qua bat thuong (loi module dich tren may)
        val suspicious = MlKitTranslator.suspiciousResults.get()
        val failedFinal = failCount.get()
        val message = when {
            failedFinal > 0 -> getString(
                R.string.done_msg_failed_fmt, doneCount.get(), failedFinal
            )
            suspicious > 0 -> getString(
                R.string.done_msg_null_fmt, doneCount.get(), failedFinal, suspicious
            )
            else -> getString(R.string.done_msg, doneCount.get(), failedFinal)
        }
        AlertDialog.Builder(this)
            .setTitle(R.string.done_title)
            .setMessage(
                if (report.rejected().isNotEmpty())
                    message + getString(R.string.qa_rejected_note_fmt, report.rejected().size)
                else message
            )
            .setPositiveButton(android.R.string.ok, null)
            .show()
    }

    /** Loi pipeline: bao ro cho nguoi dung, giu tien do de dich tiep. */
    private fun onPipelineError(e: Exception) {
        AppLog.e("Trans", "LỖI PIPELINE", e)
        state = STATE_STOPPED
        updateButtons()
        val msg = e.message ?: e.javaClass.simpleName
        txtStatus.text = getString(R.string.error_msg_fmt, msg)
        flushCheckpointAsync()
        AlertDialog.Builder(this)
            .setTitle(R.string.error_title)
            .setMessage(getString(R.string.error_msg_fmt, msg))
            .setPositiveButton(android.R.string.ok, null)
            .show()
    }

    /** Flush checkpoint tren IO — khong bao gio cham dia tren main thread. */
    private fun flushCheckpointAsync() {
        bgScope.launch { runCatching { checkpoint.flush() } }
    }

    private fun cleanPreview(s: String): String =
        s.replace('\n', ' ').trim().take(90)

    /**
     * Cap nhat thanh tien trinh — chi duoc goi tu tick 200ms tren luong chinh
     * (khong con goi tung chuoi nhu truoc nen giao dien khong bi nghen).
     */
    private fun refreshProgressUi() {
        val done = doneCount.get()
        val failed = failCount.get()
        val kept = keptCount.get()
        val pct = if (totalUnits > 0) done * 100 / totalUnits else 0
        progressBar.setProgressCompat(pct, true)

        val elapsedMs = System.currentTimeMillis() - startTime
        val translatedNow = (done - baselineDone).coerceAtLeast(0)
        val rate = if (elapsedMs > 8000) {
            translatedNow * 60000 / elapsedMs
        } else -1

        val eta: String = if (rate > 0) {
            val remainMin = (totalUnits - done) / rate.toFloat()
            formatDuration(remainMin)
        } else "…"
        val rateText = if (rate > 0) rate.toString() else "…"
        txtProgress.text =
            getString(R.string.progress_fmt, done, totalUnits, pct, rateText, eta)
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

    private fun updateButtons() {
        when (state) {
            STATE_RUNNING -> {
                btnPause.text = getString(R.string.pause)
                btnPause.visibility = Button.VISIBLE
                btnStop.visibility = Button.VISIBLE
            }
            STATE_PAUSED, STATE_STOPPED, STATE_IDLE -> {
                btnPause.text = getString(R.string.resume)
                btnPause.visibility = Button.VISIBLE
                btnStop.visibility = Button.GONE
            }
            STATE_DOWNLOADING -> {
                btnPause.visibility = Button.GONE
                btnStop.visibility = Button.GONE
            }
            STATE_DONE -> {
                btnPause.visibility = Button.GONE
                btnStop.visibility = Button.GONE
            }
        }
        val canExport = doneCount.get() > 0 &&
                (state == STATE_PAUSED || state == STATE_STOPPED || state == STATE_DONE)
        btnExport.visibility = if (canExport) Button.VISIBLE else Button.GONE
    }

    private fun runExport(uri: Uri) {
        lifecycleScope.launch {
            txtStatus.text = getString(R.string.exporting)
            val exported = withContext(Dispatchers.IO) {
                runExportInternal(uri)
            }
            if (exported != null) {
                txtStatus.text = getString(R.string.export_done, exported)
                AlertDialog.Builder(this@TranslationActivity)
                    .setTitle(R.string.export_ok_title)
                    .setMessage(getString(R.string.export_ok_msg, exported))
                    .setPositiveButton(android.R.string.ok, null)
                    .show()
            } else {
                // Du phong: ghi vao bo nho rieng cua app
                val written = withContext(Dispatchers.IO) { exportLocal() }
                AlertDialog.Builder(this@TranslationActivity)
                    .setTitle(R.string.export_fallback_title)
                    .setMessage(getString(R.string.export_fallback_msg, written))
                    .setPositiveButton(android.R.string.ok, null)
                    .show()
            }
        }
    }

    private fun runExportInternal(uri: Uri): Int? {
        return runCatching {
            val context = this
            val dir = Exporter.createValuesViDir(context, uri)
            var written = 0
            for ((rf, units) in files) {
                val translations = HashMap<String, String>()
                for (u in units) {
                    val v = checkpoint.get(u.checkpointKey)
                    if (v != null) translations[u.checkpointKey] = v
                }
                val content = Exporter.splice(rf.rawText, units, translations)
                Exporter.writeTextFile(context, dir, rf.displayName, content)
                written++
            }
            // v1.8.0: cong an toan dong goi (OutputGuard trong ResSplicer) —
            // bao so don vi da tu dong ve ban goc khi xuat de khong pha tep.
            val rej = OutputGuard.takeRejected()
            if (rej > 0) {
                pendingLogs.add(
                    LogEntry(
                        "•",
                        "Xuất: $rej chuỗi về bản gốc (cổng an toàn đóng gói)",
                        true
                    )
                )
            }
            written
        }.onFailure {
            AppLog.e("Trans", "Xuất values-vi/ thất bại", it)
        }.getOrNull()
    }

    private fun exportLocal(): Int {
        var written = 0
        for ((rf, units) in files) {
            val translations = HashMap<String, String>()
            for (u in units) {
                val v = checkpoint.get(u.checkpointKey)
                if (v != null) translations[u.checkpointKey] = v
            }
            val content = Exporter.splice(rf.rawText, units, translations)
            Exporter.writeLocal(this, rf.displayName, content)
            written++
        }
        return written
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
        sharedTranslator?.close()
        bgScope.cancel()
    }
}
