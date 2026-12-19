package com.zai.apktranslator

import android.net.Uri
import android.os.Bundle
import android.view.WindowManager
import android.widget.Button
import android.widget.ProgressBar
import android.widget.TextView
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import com.zai.apktranslator.core.Exporter
import com.zai.apktranslator.core.ResFile
import com.zai.apktranslator.core.ResParser
import com.zai.apktranslator.core.ResScanner
import com.zai.apktranslator.core.TranslatableUnit
import com.zai.apktranslator.store.CheckpointStore
import com.zai.apktranslator.translate.MlKitTranslator
import com.zai.apktranslator.translate.TranslationEngine
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.concurrent.atomic.AtomicInteger

class TranslationActivity : AppCompatActivity() {

    companion object {
        private const val STATE_IDLE = 0
        private const val STATE_DOWNLOADING = 1
        private const val STATE_RUNNING = 2
        private const val STATE_PAUSED = 3
        private const val STATE_STOPPED = 4
        private const val STATE_DONE = 5
        private const val WORKERS = 2
    }

    private lateinit var checkpoint: CheckpointStore
    private lateinit var txtStatus: TextView
    private lateinit var txtProgress: TextView
    private lateinit var txtCurrent: TextView
    private lateinit var progressBar: ProgressBar
    private lateinit var btnPause: Button
    private lateinit var btnStop: Button
    private lateinit var btnExport: Button

    private var treeUri: Uri? = null
    private var sourceLang: String = "en"
    private var retranslate = false

    @Volatile private var paused = false
    private var state = STATE_IDLE
    private var jobRunning: Job? = null
    private var sharedTranslator: MlKitTranslator? = null

    private var files: List<Pair<ResFile, List<TranslatableUnit>>> = emptyList()
    private var totalUnits = 0
    private var baselineDone = 0
    private var startTime = 0L

    private val doneCount = AtomicInteger(0)
    private val failCount = AtomicInteger(0)
    @Volatile private var currentPreview: String = ""

    private val exportTree =
        registerForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
            if (uri != null) runExport(uri)
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_translation)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

        checkpoint = CheckpointStore(this)
        checkpoint.load()

        txtStatus = findViewById(R.id.txtStatus)
        txtProgress = findViewById(R.id.txtProgress)
        txtCurrent = findViewById(R.id.txtCurrent)
        progressBar = findViewById(R.id.progressBar)
        btnPause = findViewById(R.id.btnPause)
        btnStop = findViewById(R.id.btnStop)
        btnExport = findViewById(R.id.btnExport)

        treeUri = Uri.parse(intent.getStringExtra("tree_uri") ?: "")
        sourceLang = intent.getStringExtra("lang") ?: "en"
        retranslate = intent.getBooleanExtra("retranslate", false)

        btnPause.setOnClickListener { onToggleRun() }
        btnStop.setOnClickListener { onStopClicked() }
        btnExport.setOnClickListener { exportTree.launch(null) }

        updateButtons()
        startPipeline()
    }

    private fun onToggleRun() {
        when (state) {
            STATE_RUNNING -> {
                paused = true
                checkpoint.flush()
                state = STATE_PAUSED
                txtStatus.text = getString(R.string.paused)
            }
            STATE_PAUSED -> {
                paused = false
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
                checkpoint.flush()
                paused = false
                state = STATE_STOPPED
                txtStatus.text = getString(R.string.stopped)
                updateButtons()
            }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }

    private fun startPipeline() {
        val uri = treeUri ?: return
        paused = false
        state = STATE_DOWNLOADING
        updateButtons()
        txtStatus.text = getString(R.string.checking_model)
        progressBar.isIndeterminate = true
        txtProgress.text = ""
        txtCurrent.text = ""

        jobRunning = lifecycleScope.launch {
            val shared = MlKitTranslator(sourceLang)
            sharedTranslator = shared

            val modelOk = withContext(Dispatchers.IO) { shared.ensureModels() }
            if (!modelOk) {
                state = STATE_STOPPED
                progressBar.isIndeterminate = false
                txtStatus.text = getString(R.string.model_error)
                updateButtons()
                return@launch
            }

            txtStatus.text = getString(R.string.parsing_files)
            val loaded = ArrayList<Pair<ResFile, List<TranslatableUnit>>>()
            val scanned = withContext(Dispatchers.IO) {
                ResScanner.listXmlFiles(this@TranslationActivity, uri)
            }
            for (f in scanned) {
                val text = withContext(Dispatchers.IO) {
                    ResScanner.readText(this@TranslationActivity, f.uri)
                } ?: continue
                if (!text.contains("<string") && !text.contains("<plurals") &&
                    !text.contains("<string-array")
                ) continue
                val rf = ResFile(f.uri.toString(), f.displayName, f.relPath, text)
                val units = ResParser.parse(rf)
                if (units.isNotEmpty()) loaded.add(rf to units)
            }
            files = loaded
            totalUnits = loaded.sumOf { it.second.count { u -> u.translatable } }
            progressBar.isIndeterminate = false
            progressBar.max = 100

            runTranslation()
        }
    }

    private suspend fun runTranslation() {
        state = STATE_RUNNING
        updateButtons()
        startTime = System.currentTimeMillis()
        doneCount.set(0)
        failCount.set(0)
        MlKitTranslator.totalResults.set(0)
        MlKitTranslator.suspiciousResults.set(0)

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
        updateProgressUi()

        val chan = Channel<TranslatableUnit>(Channel.UNLIMITED)
        coroutineScope {
            launch {
                for (u in jobs) chan.send(u)
                chan.close()
            }
            repeat(WORKERS) {
                launch(Dispatchers.IO) {
                    // Moi worker mot client ML Kit rieng de an toan thread
                    val translator = MlKitTranslator(sourceLang)
                    val engine = TranslationEngine(translator)
                    try {
                        for (u in chan) {
                            while (paused && coroutineContext.isActive) delay(150)
                            if (!coroutineContext.isActive) break

                            runCatching { engine.translateUnit(u) }
                                .onSuccess { result ->
                                    if (result == null) {
                                        // Khong can dich -> luu ban goc de lan sau bo qua
                                        checkpoint.put(u.checkpointKey, u.originalBody)
                                    } else {
                                        checkpoint.put(u.checkpointKey, result)
                                    }
                                    doneCount.incrementAndGet()
                                }
                                .onFailure { failCount.incrementAndGet() }

                            currentPreview = u.originalBody.replace('\n', ' ').take(90)
                            updateProgressUi()
                        }
                    } finally {
                        translator.close()
                    }
                }
            }
        }

        checkpoint.flush()
        currentPreview = ""
        updateProgressUi()

        state = STATE_DONE
        updateButtons()
        txtStatus.text = getString(R.string.finished)
        // Canh bao neu ML Kit tra ve ket qua bat thuong (loi module dich tren may)
        val suspicious = MlKitTranslator.suspiciousResults.get()
        val message = if (suspicious > 0) {
            getString(R.string.done_msg_null_fmt, doneCount.get(), failCount.get(), suspicious)
        } else {
            getString(R.string.done_msg, doneCount.get(), failCount.get())
        }
        AlertDialog.Builder(this)
            .setTitle(R.string.done_title)
            .setMessage(message)
            .setPositiveButton(android.R.string.ok, null)
            .show()
    }

    private suspend fun updateProgressUi() = withContext(Dispatchers.Main) {
        val done = doneCount.get()
        val failed = failCount.get()
        val pct = if (totalUnits > 0) done * 100 / totalUnits else 0
        progressBar.progress = pct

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
        if (failed > 0) {
            txtProgress.text = txtProgress.text.toString() +
                    "  (${getString(R.string.failed_suffix, failed)})"
        }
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
            written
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
        checkpoint.flush()
    }

    override fun onDestroy() {
        super.onDestroy()
        jobRunning?.cancel()
        checkpoint.flush()
        sharedTranslator?.close()
    }
}
