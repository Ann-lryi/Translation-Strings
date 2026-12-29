package com.zai.apktranslator

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.view.View
import android.widget.AdapterView
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.Spinner
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.materialswitch.MaterialSwitch
import com.zai.apktranslator.core.ResFile
import com.zai.apktranslator.core.ResParser
import com.zai.apktranslator.core.ResScanner
import com.zai.apktranslator.core.ScanCache
import com.zai.apktranslator.core.TranslatableUnit
import com.zai.apktranslator.log.AppLog
import com.zai.apktranslator.log.LogViewer
import com.zai.apktranslator.store.CheckpointStore
import com.zai.apktranslator.translate.LanguageCatalog
import com.zai.apktranslator.ui.FileAdapter
import com.zai.apktranslator.ui.FileRow
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext

class MainActivity : AppCompatActivity() {

    private lateinit var checkpoint: CheckpointStore
    private lateinit var fileAdapter: FileAdapter
    private lateinit var txtSummary: TextView
    private lateinit var btnStart: Button
    private lateinit var spinnerLang: Spinner
    private lateinit var spinnerTarget: Spinner
    private lateinit var chkRetranslate: MaterialSwitch

    // v2.2.0: 2 danh sách — nguon (co "Tu dong nhan dien AI" dat truoc) va
    // dich (59 ngon ngu ML Kit). Khong con co dinh dich sang tieng Viet.
    private var srcOptions: List<Pair<String, String>> = emptyList()
    private var tgtOptions: List<Pair<String, String>> = emptyList()

    private var pickedUri: Uri? = null
    private var hasUnits = false
    private var scanJob: Job? = null

    private val prefs by lazy { getSharedPreferences("settings", MODE_PRIVATE) }

    private val openTree =
        registerForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
            if (uri != null) onFolderPicked(uri)
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        // v2.1.0: khoi dong trinh ghi log toan cuc (dong thoi lap crash handler)
        AppLog.init(this)

        checkpoint = CheckpointStore(this)

        fileAdapter = FileAdapter()
        val rv = findViewById<RecyclerView>(R.id.fileList)
        rv.layoutManager = LinearLayoutManager(this)
        rv.adapter = fileAdapter

        txtSummary = findViewById(R.id.txtSummary)
        btnStart = findViewById(R.id.btnStart)
        spinnerLang = findViewById(R.id.spinnerLang)
        spinnerTarget = findViewById(R.id.spinnerTarget)
        chkRetranslate = findViewById(R.id.chkRetranslate)
        val btnPick = findViewById<Button>(R.id.btnPick)
        val btnClear = findViewById<Button>(R.id.btnClear)
        val btnApkMode = findViewById<Button>(R.id.btnApkMode)

        // v2.2.0: hai Spinner — NGUỒN (có "Tự động nhận diện (AI)") và ĐÍCH.
        srcOptions = listOf(LanguageCatalog.AUTO to getString(R.string.source_auto_option)) +
                LanguageCatalog.ALL
        tgtOptions = LanguageCatalog.ALL
        spinnerLang.adapter = ArrayAdapter(
            this, android.R.layout.simple_spinner_dropdown_item,
            srcOptions.map { it.second }
        )
        spinnerTarget.adapter = ArrayAdapter(
            this, android.R.layout.simple_spinner_dropdown_item,
            tgtOptions.map { it.second }
        )

        // Khoi phuc lua chon da luu. Ma nguon: doc "src_lang_code" moi, lui
        // lai "lang_code" cu (14 ngon ngu phien ban truoc) — giu nguyen dung
        // lieu nguoi dung da chon. Dich mac dinh "vi" nhu cac phien truoc.
        val savedSrc = prefs.getString("src_lang_code", null)
            ?: prefs.getString("lang_code", LanguageCatalog.DEFAULT_SOURCE)
            ?: LanguageCatalog.DEFAULT_SOURCE
        spinnerLang.setSelection(
            srcOptions.indexOfFirst { it.first == savedSrc }.coerceAtLeast(0)
        )
        val savedTgt = prefs.getString("target_lang_code", LanguageCatalog.DEFAULT_TARGET)
            ?: LanguageCatalog.DEFAULT_TARGET
        spinnerTarget.setSelection(
            tgtOptions.indexOfFirst { it.first == savedTgt }.coerceAtLeast(0)
        )

        spinnerLang.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(p: AdapterView<*>?, v: View?, pos: Int, id: Long) {
                prefs.edit().putString("src_lang_code", srcOptions[pos].first).apply()
            }
            override fun onNothingSelected(p: AdapterView<*>?) {}
        }
        spinnerTarget.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(p: AdapterView<*>?, v: View?, pos: Int, id: Long) {
                prefs.edit().putString("target_lang_code", tgtOptions[pos].first).apply()
            }
            override fun onNothingSelected(p: AdapterView<*>?) {}
        }

        btnPick.setOnClickListener { openTree.launch(null) }
        btnStart.setOnClickListener { startTranslation() }
        btnClear.setOnClickListener { confirmClear() }
        // v2.0.0: vao che do DICH TRUC TIEP FILE APK (khong can giai nen)
        btnApkMode.setOnClickListener { openApkMode() }

        // v2.1.0: nut xem log loi (xem / gui / xoa file log)
        val btnViewLog = findViewById<Button>(R.id.btnViewLog)
        btnViewLog.setOnClickListener { LogViewer.show(this) }

        // v2.4.0: cai dat backend dich (Lingva + AI OpenAI-compatible)
        findViewById<Button>(R.id.btnBackendSettings).setOnClickListener {
            runCatching { startActivity(Intent(this, SettingsActivity::class.java)) }
                .onFailure { AppLog.e("Main", "Không mở được màn hình cài đặt backend", it) }
        }

        // Khoi phuc thu muc da chon lan truoc (neu van con quyen).
        // Viec quet tep se duoc onResume() thuc hien.
        val saved = prefs.getString("tree_uri", null)
        if (saved != null) {
            runCatching { pickedUri = Uri.parse(saved) }
        }
    }

    /** v2.0.0: mo man hinh dich truc tiep APK; v2.2.0 truyen ca CAP ngon ngu. */
    private fun openApkMode() {
        AppLog.i("Main", "Vào chế độ dịch trực tiếp file APK (nguồn=" +
                srcOptions[spinnerLang.selectedItemPosition].first +
                ", đích=" + tgtOptions[spinnerTarget.selectedItemPosition].first + ")")
        if (sameLangSelected()) {
            Toast.makeText(this, R.string.same_lang_warning, Toast.LENGTH_LONG).show()
        }
        val intent = Intent(this, ApkModeActivity::class.java)
            .putExtra("lang", srcOptions[spinnerLang.selectedItemPosition].first)
            .putExtra("target", tgtOptions[spinnerTarget.selectedItemPosition].first)
            .putExtra("retranslate", chkRetranslate.isChecked)
        startActivity(intent)
    }

    /** v2.2.0: canh bao khi nguon va dich cung ngon ngu (chi khi ca hai cu the). */
    private fun sameLangSelected(): Boolean {
        val s = srcOptions[spinnerLang.selectedItemPosition].first
        val t = tgtOptions[spinnerTarget.selectedItemPosition].first
        return s != LanguageCatalog.AUTO && s == t
    }

    private fun onFolderPicked(uri: Uri) {
        runCatching {
            contentResolver.takePersistableUriPermission(
                uri,
                Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
            )
        }
        prefs.edit().putString("tree_uri", uri.toString()).apply()
        pickedUri = uri
        // Chon lai thu muc = y dinh doc du lieu MOI tu dia — khong dung cache
        // cu (tep ben ngoai co the da doi).
        ScanCache.clear()
        scan()
    }

    private fun scan() {
        val uri = pickedUri ?: return
        txtSummary.text = getString(R.string.scanning)
        fileAdapter.submitList(emptyList())
        btnStart.isEnabled = false
        hasUnits = false

        // Huy lan quet truoc do neu con dang chay de khong xep don 2 lan
        scanJob?.cancel()
        scanJob = lifecycleScope.launch {
            // Doc tep tien do tren IO (truoc day doc tren main thread — tep
            // progress lon voi hang nghin chuoi lam man hinh dung gianh).
            withContext(Dispatchers.IO) { checkpoint.load() }

            val files = withContext(Dispatchers.IO) {
                ResScanner.listXmlFiles(this@MainActivity, uri)
            }

            // v1.7.0: khi quay ve tu man hinh dich, ket qua parse van con trong
            // ScanCache — chi tinh lai so chuoi da dich tu checkpoint, KHONG
            // doc + parse lai toan bo XML (truoc day onResume luon quet lai,
            // cham voi tep lon).
            val uriKey = uri.toString()
            val results: List<Pair<FileRow, Pair<ResFile, List<TranslatableUnit>>>> =
                if (ScanCache.matches(uriKey)) {
                    ScanCache.files().mapNotNull { (rf, units) ->
                        val translatable = units.count { it.translatable }
                        if (translatable == 0) return@mapNotNull null
                        val done = units.count {
                            it.translatable && checkpoint.get(it.checkpointKey) != null
                        }
                        FileRow(rf.displayName, translatable, done) to (rf to units)
                    }
                } else {
                    // Quet song song 4 tep cung luc (gioi han boi Semaphore de
                    // ton RAM). Ket qua parse duoc giu lai trong ScanCache de
                    // man hinh dich khong phai doc + parse lai toan bo XML.
                    val sem = Semaphore(4)
                    files.map { f ->
                        async(Dispatchers.IO) {
                            sem.withPermit {
                                val text = ResScanner.readText(this@MainActivity, f.uri)
                                    ?: return@withPermit null
                                if (!text.contains("<string") && !text.contains("<plurals") &&
                                    !text.contains("<string-array")
                                ) return@withPermit null

                                val rf = ResFile(f.uri.toString(), f.displayName, f.relPath, text)
                                val units = ResParser.parse(rf)
                                val translatable = units.count { it.translatable }
                                if (translatable == 0) return@withPermit null

                                val done = units.count {
                                    it.translatable && checkpoint.get(it.checkpointKey) != null
                                }
                                FileRow(f.displayName, translatable, done) to (rf to units)
                            }
                        }
                    }.awaitAll().filterNotNull()
                }

            if (!isActive) return@launch

            ScanCache.store(uriKey, results.map { it.second })

            var totalUnits = 0
            var totalDone = 0
            val rows = ArrayList<FileRow>(results.size)
            for ((row, _) in results) {
                totalUnits += row.units
                totalDone += row.done
                rows.add(row)
            }

            hasUnits = totalUnits > 0
            fileAdapter.submitList(rows)
            btnStart.isEnabled = hasUnits
            txtSummary.text =
                if (rows.isEmpty()) getString(R.string.no_res_files)
                else getString(R.string.summary_fmt, rows.size, totalUnits, totalDone)
        }
    }

    private fun startTranslation() {
        val uri = pickedUri ?: return
        if (sameLangSelected()) {
            Toast.makeText(this, R.string.same_lang_warning, Toast.LENGTH_LONG).show()
        }
        val intent = Intent(this, TranslationActivity::class.java)
            .putExtra("tree_uri", uri.toString())
            .putExtra("lang", srcOptions[spinnerLang.selectedItemPosition].first)
            .putExtra("target", tgtOptions[spinnerTarget.selectedItemPosition].first)
            .putExtra("retranslate", chkRetranslate.isChecked)
        startActivity(intent)
    }

    private fun confirmClear() {
        AlertDialog.Builder(this)
            .setMessage(R.string.confirm_clear)
            .setPositiveButton(R.string.yes) { _, _ ->
                checkpoint.clear()
                scan()
            }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }

    override fun onResume() {
        super.onResume()
        // Cap nhat lai so chuoi da dich khi tro ve tu man hinh dich.
        // checkpoint.load() chay ben trong scan() tren luong IO.
        if (pickedUri != null) scan()
    }

    override fun onDestroy() {
        super.onDestroy()
        scanJob?.cancel()
    }
}
