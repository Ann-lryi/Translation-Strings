package com.zai.apktranslator

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.view.View
import android.widget.AdapterView
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.CheckBox
import android.widget.LinearLayout
import android.widget.Spinner
import android.widget.TextView
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import com.google.mlkit.nl.translate.TranslateLanguage
import com.zai.apktranslator.core.ResFile
import com.zai.apktranslator.core.ResParser
import com.zai.apktranslator.core.ResScanner
import com.zai.apktranslator.store.CheckpointStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class MainActivity : AppCompatActivity() {

    private val LANGS = listOf(
        "Tiếng Anh" to TranslateLanguage.ENGLISH,
        "Tiếng Trung" to TranslateLanguage.CHINESE,
        "Tiếng Nhật" to TranslateLanguage.JAPANESE,
        "Tiếng Hàn" to TranslateLanguage.KOREAN,
        "Tiếng Thái" to TranslateLanguage.THAI,
        "Tiếng Pháp" to TranslateLanguage.FRENCH,
        "Tiếng Đức" to TranslateLanguage.GERMAN,
        "Tiếng Tây Ban Nha" to TranslateLanguage.SPANISH,
        "Tiếng Nga" to TranslateLanguage.RUSSIAN,
        "Tiếng Indonesia" to TranslateLanguage.INDONESIAN,
        "Tiếng Bồ Đào Nha" to TranslateLanguage.PORTUGUESE,
        "Tiếng Ý" to TranslateLanguage.ITALIAN,
        "Tiếng Thổ Nhĩ Kỳ" to TranslateLanguage.TURKISH,
        "Tiếng Hindi" to TranslateLanguage.HINDI
    )

    private lateinit var checkpoint: CheckpointStore
    private lateinit var fileList: LinearLayout
    private lateinit var txtSummary: TextView
    private lateinit var btnStart: Button
    private lateinit var spinnerLang: Spinner
    private lateinit var chkRetranslate: CheckBox

    private var pickedUri: Uri? = null
    private var hasUnits = false

    private val prefs by lazy { getSharedPreferences("settings", MODE_PRIVATE) }

    private val openTree =
        registerForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
            if (uri != null) onFolderPicked(uri)
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        checkpoint = CheckpointStore(this)
        checkpoint.load()

        fileList = findViewById(R.id.fileList)
        txtSummary = findViewById(R.id.txtSummary)
        btnStart = findViewById(R.id.btnStart)
        spinnerLang = findViewById(R.id.spinnerLang)
        chkRetranslate = findViewById(R.id.chkRetranslate)
        val btnPick = findViewById<Button>(R.id.btnPick)
        val btnClear = findViewById<Button>(R.id.btnClear)

        val labels = LANGS.map { it.first }
        spinnerLang.adapter = ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item, labels)
        spinnerLang.setSelection(prefs.getInt("lang_index", 0))
        spinnerLang.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(p: AdapterView<*>?, v: View?, pos: Int, id: Long) {
                prefs.edit().putInt("lang_index", pos).apply()
            }
            override fun onNothingSelected(p: AdapterView<*>?) {}
        }

        btnPick.setOnClickListener { openTree.launch(null) }
        btnStart.setOnClickListener { startTranslation() }
        btnClear.setOnClickListener { confirmClear() }

        // Khoi phuc thu muc da chon lan truoc (neu van con quyen).
        // Viec quet tep se duoc onResume() thuc hien.
        val saved = prefs.getString("tree_uri", null)
        if (saved != null) {
            runCatching { pickedUri = Uri.parse(saved) }
        }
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
        scan()
    }

    private fun scan() {
        val uri = pickedUri ?: return
        txtSummary.text = getString(R.string.scanning)
        fileList.removeAllViews()
        btnStart.isEnabled = false
        hasUnits = false

        lifecycleScope.launch {
            val files = withContext(Dispatchers.IO) {
                ResScanner.listXmlFiles(this@MainActivity, uri)
            }
            var totalUnits = 0
            var totalDone = 0
            var fileShown = 0

            for (f in files) {
                val text = withContext(Dispatchers.IO) {
                    ResScanner.readText(this@MainActivity, f.uri)
                } ?: continue
                if (!text.contains("<string") && !text.contains("<plurals") &&
                    !text.contains("<string-array")
                ) continue

                val rf = ResFile(f.uri.toString(), f.displayName, f.relPath, text)
                val units = withContext(Dispatchers.IO) { ResParser.parse(rf) }
                val translatable = units.count { it.translatable }
                if (translatable == 0) continue
                val done = units.count { it.translatable && checkpoint.get(it.checkpointKey) != null }

                totalUnits += translatable
                totalDone += done
                fileShown++
                addFileRow(f.displayName, translatable, done)
            }

            hasUnits = totalUnits > 0
            btnStart.isEnabled = hasUnits
            txtSummary.text =
                if (fileShown == 0) getString(R.string.no_res_files)
                else getString(R.string.summary_fmt, fileShown, totalUnits, totalDone)
        }
    }

    private fun addFileRow(name: String, units: Int, done: Int) {
        val row = layoutInflater.inflate(R.layout.item_res_file, fileList, false)
        row.findViewById<TextView>(R.id.txtName).text = name
        row.findViewById<TextView>(R.id.txtCount).text = getString(R.string.file_row_fmt, units, done)
        fileList.addView(row)
    }

    private fun startTranslation() {
        val uri = pickedUri ?: return
        val intent = Intent(this, TranslationActivity::class.java)
            .putExtra("tree_uri", uri.toString())
            .putExtra("lang", LANGS[spinnerLang.selectedItemPosition].second)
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
        // Cap nhat lai so chuoi da dich khi tro ve tu man hinh dich
        checkpoint.load()
        if (pickedUri != null) scan()
    }
}
