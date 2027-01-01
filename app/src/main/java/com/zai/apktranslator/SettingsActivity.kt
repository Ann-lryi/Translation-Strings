package com.zai.apktranslator

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.widget.Button
import android.widget.EditText
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.materialswitch.MaterialSwitch
import com.zai.apktranslator.store.Exchange
import com.zai.apktranslator.store.SettingsStore
import com.zai.apktranslator.store.TranslationMemory
import com.zai.apktranslator.update.UpdateChecker
import com.zai.apktranslator.update.UpdateResult
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/**
 * v2.4.0 — MÀN HÌNH CÀI ĐẶT BACKEND DỊCH (học từ playtranslate).
 *
 * Người dùng tự quyết định nguồn dịch:
 *  - Bật/tắt Lingva (online miễn phí, không key) + chọn máy chủ tự host;
 *  - Endpoint AI chuẩn OpenAI: dùng chung cho OpenAI / Gemini / DeepSeek /
 *    Groq / OpenRouter / Ollama — chỉ cần URL + API key + tên model.
 *
 * Không cấu hình gì = app vẫn dịch hoàn toàn OFFLINE (bộ nhớ + khớp mờ +
 * ML Kit) — đúng triết lý "không bao giờ chặn" của app. API key lưu trong
 * bộ nhớ riêng của app (DataStore, private mode), không rời thiết bị ngoài
 * endpoint người dùng cấu hình.
 *
 * v2.5.0 — thêm nút "Kiểm tra bản cập nhật": hỏi GitHub Releases API, có
 * bản mới thì mở dialog kèm ghi chú phát hành + nút tải về mở trang
 * Release của repo bằng trình duyệt.
 *
 * v2.6.0 — thêm XUẤT/NHẬP BỘ NHỚ DỊCH (TMX/CSV): bản dịch chuẩn đã chấm
 * dùng lại cho APK khác, sao lưu, sửa bằng bảng tính rồi nhập lại.
 *
 * v3.0.0 — thêm AI TRÊN THIẾT BẠI (Google AI Edge): bật/tắt nguồn Gemma 3
 * + SAF chọn file mô hình .task tự sao chép vào bộ nhớ riêng của app.
 */
// v3.0.0 — Hilt: bơm phụ thuộc singleton dùng chung (di/AppModule.kt) thay
// vì tự tạo mới trong onCreate như trước (SettingsStore/UpdateChecker/mở
// Room từng lần)
@AndroidEntryPoint
class SettingsActivity : AppCompatActivity() {

    // v3.0.0 — Hilt DI: các phụ thuộc dùng chung được bơm sẵn trước onCreate
    @Inject
    lateinit var settings: SettingsStore

    @Inject
    lateinit var updateChecker: UpdateChecker

    @Inject
    lateinit var tmMemory: TranslationMemory

    /** Nhập TMX/CSV — SAF file picker (không cần quyền storage). */
    private val pickTmFile = registerForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri != null) importFromUri(uri)
    }

    /**
     * v3.0.0 — chọn file mô hình Gemma (.task) qua SAF rồi sao chép vào bộ
     * nhớ riêng của app (filesDir/models): MediaPipe cần đường dẫn filesystem
     * thật (content:// không đọc được từ native), sao chép 1 lần khi chọn.
     */
    private val pickModelFile = registerForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri != null) importModelFile(uri)
    }

    /** Đường dẫn mô hình AI trên thiết bị đã chọn (lưu cùng nút Lưu). */
    private var onDeviceModelPath: String = ""

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_settings)

        val swOnline = findViewById<MaterialSwitch>(R.id.swOnline)
        val editLingvaHost = findViewById<EditText>(R.id.editLingvaHost)
        val editAiEndpoint = findViewById<EditText>(R.id.editAiEndpoint)
        val editAiKey = findViewById<EditText>(R.id.editAiKey)
        val editAiModel = findViewById<EditText>(R.id.editAiModel)
        val btnSave = findViewById<Button>(R.id.btnSaveSettings)
        // v3.0.0 — AI trên thiết bị
        val swOnDevice = findViewById<MaterialSwitch>(R.id.swOnDevice)
        val txtOnDeviceStatus = findViewById<TextView>(R.id.txtOnDeviceStatus)

        // Nạp cài đặt hiện tại (DataStore đọc qua Flow — chạy trong lifecycleScope)
        lifecycleScope.launch {
            val snap = runCatching { settings.snapshot() }.getOrNull() ?: return@launch
            swOnline.isChecked = snap.onlineEnabled
            editLingvaHost.setText(snap.lingvaHost)
            editAiEndpoint.setText(snap.aiEndpoint)
            editAiKey.setText(snap.aiApiKey)
            editAiModel.setText(snap.aiModel)
            swOnDevice.isChecked = snap.onDeviceEnabled
            onDeviceModelPath = snap.onDeviceModelPath
            txtOnDeviceStatus.text = onDeviceStatusLabel(onDeviceModelPath)
        }

        btnSave.setOnClickListener {
            val onlineEnabled = swOnline.isChecked
            val lingvaHost = editLingvaHost.text.toString()
            val aiEndpoint = editAiEndpoint.text.toString()
            val aiKey = editAiKey.text.toString()
            val aiModel = editAiModel.text.toString()
            btnSave.isEnabled = false
            lifecycleScope.launch {
                runCatching {
                    settings.setOnlineEnabled(onlineEnabled)
                    settings.setLingvaHost(lingvaHost)
                    settings.setAiConfig(aiEndpoint, aiKey, aiModel)
                    // v3.0.0 — AI trên thiết bị: bật/tắt + đường dẫn mô hình
                    settings.setOnDeviceAiConfig(swOnDevice.isChecked, onDeviceModelPath)
                }.onSuccess {
                    Toast.makeText(this@SettingsActivity, R.string.settings_saved, Toast.LENGTH_SHORT).show()
                    finish()
                }.onFailure {
                    Toast.makeText(this@SettingsActivity, R.string.settings_save_failed, Toast.LENGTH_SHORT).show()
                    btnSave.isEnabled = true
                }
            }
        }

        // v2.5.0 — nút kiểm tra bản cập nhật qua GitHub Releases API
        val btnCheckUpdates = findViewById<Button>(R.id.btnCheckUpdates)
        btnCheckUpdates.setOnClickListener {
            btnCheckUpdates.isEnabled = false
            lifecycleScope.launch {
                val result = updateChecker.check(currentVersionName())
                btnCheckUpdates.isEnabled = true
                when (result) {
                    is UpdateResult.NewVersion -> showUpdateDialog(result)
                    UpdateResult.UpToDate -> Toast.makeText(
                        this@SettingsActivity,
                        getString(R.string.update_up_to_date_fmt, currentVersionName()),
                        Toast.LENGTH_SHORT
                    ).show()
                    UpdateResult.Unavailable -> Toast.makeText(
                        this@SettingsActivity,
                        R.string.update_unavailable,
                        Toast.LENGTH_SHORT
                    ).show()
                }
            }
        }

        // v2.6.0 — XUẤT/NHẬP BỘ NHỚ DỊCH (TMX/CSV): tái sử dụng bản dịch chuẩn
        // cho APK khác / sao lưu / sửa hàng loạt bằng bảng tính rồi nhập lại.
        // v3.0.0 — tmMemory là singleton bơm bằng Hilt (không mở lại Room).
        val editPairSource = findViewById<EditText>(R.id.editPairSource)
        val editPairTarget = findViewById<EditText>(R.id.editPairTarget)
        if (editPairSource.text.isNullOrBlank()) editPairSource.setText("en")
        if (editPairTarget.text.isNullOrBlank()) editPairTarget.setText("vi")

        fun doExport(format: String) {
            val source = editPairSource.text.toString().trim().ifBlank { "en" }
            val target = editPairTarget.text.toString().trim().ifBlank { "vi" }
            lifecycleScope.launch {
                val result = withContext(Dispatchers.IO) {
                    runCatching {
                        val entries = tmMemory.entries(source, target)
                        if (entries.isEmpty()) return@runCatching Pair("", 0)
                        val name: String
                        val content: String
                        val mime: String
                        if (format == "tmx") {
                            name = Exchange.exportFileName("tm", source, target, "tmx")
                            content = Exchange.exportTmx(source, target, entries)
                            mime = "application/x-tmx+xml"
                        } else {
                            name = Exchange.exportFileName("tm", source, target, "csv")
                            content = Exchange.exportCsv(entries)
                            mime = "text/csv"
                        }
                        val path = Exchange.writeToDownloads(applicationContext, name, content, mime)
                        Pair(path, entries.size)
                    }.getOrNull()
                }
                when {
                    result == null -> Toast.makeText(
                        this@SettingsActivity,
                        R.string.settings_tm_export_failed,
                        Toast.LENGTH_SHORT
                    ).show()
                    result.second == 0 -> Toast.makeText(
                        this@SettingsActivity,
                        R.string.settings_tm_export_empty,
                        Toast.LENGTH_SHORT
                    ).show()
                    else -> Toast.makeText(
                        this@SettingsActivity,
                        getString(
                            R.string.settings_tm_export_done_fmt,
                            result.second,
                            File(result.first).name
                        ),
                        Toast.LENGTH_LONG
                    ).show()
                }
            }
        }

        findViewById<Button>(R.id.btnExportTmx).setOnClickListener { doExport("tmx") }
        findViewById<Button>(R.id.btnExportCsv).setOnClickListener { doExport("csv") }
        findViewById<Button>(R.id.btnImportTm).setOnClickListener {
            pickTmFile.launch(arrayOf("*/*"))
        }

        // v3.0.0 — chọn file mô hình Gemma (.task) cho AI trên thiết bị
        findViewById<Button>(R.id.btnPickModel).setOnClickListener {
            pickModelFile.launch(arrayOf("*/*"))
        }
    }

    /** Nhãn trạng thái mô hình trên thiết bị: có file + dung lượng MB. */
    private fun onDeviceStatusLabel(path: String): String {
        val file = if (path.isBlank()) null else File(path)
        return if (file != null && file.isFile) {
            getString(
                R.string.settings_on_device_status_fmt,
                file.name, file.length() / (1024 * 1024)
            )
        } else {
            getString(R.string.settings_on_device_status_none)
        }
    }

    /**
     * v3.0.0 — sao chép file mô hình người dùng chọn (SAF) vào bộ nhớ riêng
     * của app (filesDir/models): MediaPipe LlmInference chỉ đọc đường dẫn
     * filesystem thật. Mô hình cũ bị xóa trước khi chép mô hình mới (một app
     * chỉ cần 1 mô hình — tránh phình bộ nhớ với file ~530 MB).
     */
    private fun importModelFile(uri: Uri) {
        val txtStatus = findViewById<TextView>(R.id.txtOnDeviceStatus)
        txtStatus.text = getString(R.string.settings_on_device_copying)
        lifecycleScope.launch {
            val copied = withContext(Dispatchers.IO) {
                runCatching {
                    val modelsDir = File(applicationContext.filesDir, "models")
                        .apply { mkdirs() }
                    modelsDir.listFiles()?.forEach { it.delete() }
                    val name = Exchange.displayName(applicationContext, uri)
                        ?.takeIf { it.isNotBlank() } ?: "model.task"
                    val dest = File(modelsDir, name)
                    contentResolver.openInputStream(uri)?.use { input ->
                        dest.outputStream().use { output -> input.copyTo(output, 1 shl 20) }
                    } ?: error("Không mở được file mô hình")
                    dest
                }.getOrNull()
            }
            when {
                copied == null -> {
                    onDeviceModelPath = ""
                    txtStatus.text = getString(R.string.settings_on_device_copy_failed)
                    Toast.makeText(this@SettingsActivity, R.string.settings_on_device_copy_failed, Toast.LENGTH_SHORT).show()
                }
                else -> {
                    onDeviceModelPath = copied.absolutePath
                    txtStatus.text = getString(R.string.settings_on_device_copy_done)
                    Toast.makeText(this@SettingsActivity, R.string.settings_on_device_copy_done, Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    /** versionName đang chạy — đọc qua PackageManager (không cần BuildConfig). */
    private fun currentVersionName(): String = runCatching {
        packageManager.getPackageInfo(packageName, 0).versionName
    }.getOrNull()?.trim().takeUnless { it.isNullOrEmpty() } ?: "0.0.0"

    /** Dialog "có bản mới" — ghi chú phát hành + nút tải mở trang Release. */
    private fun showUpdateDialog(info: UpdateResult.NewVersion) {
        MaterialAlertDialogBuilder(this)
            .setTitle(getString(R.string.update_new_fmt, info.latestVersion))
            .setMessage(info.notes.ifBlank { getString(R.string.update_no_notes) })
            .setPositiveButton(R.string.update_download) { _, _ ->
                runCatching {
                    startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(info.downloadUrl)))
                }.onFailure {
                    Toast.makeText(this, R.string.update_unavailable, Toast.LENGTH_SHORT).show()
                }
            }
            .setNegativeButton(R.string.update_later, null)
            .show()
    }

    /**
     * v2.6.0 — nhập file TMX/CSV người dùng chọn (SAF): đoán định dạng theo
     * đuôi file (.csv -> CSV, còn lại coi như TMX), ghi từng cặp vào bộ nhớ
     * dịch qua TranslationMemory.remember (tự loại rỗng/"null", tự sinh khóa
     * hash chuẩn — bản trùng bị đè bằng bản nhập).
     */
    private fun importFromUri(uri: Uri) {
        val editPairSource = findViewById<EditText>(R.id.editPairSource)
        val editPairTarget = findViewById<EditText>(R.id.editPairTarget)
        val source = editPairSource.text.toString().trim().ifBlank { "en" }
        val target = editPairTarget.text.toString().trim().ifBlank { "vi" }
        lifecycleScope.launch {
            val count = withContext(Dispatchers.IO) {
                runCatching {
                    val name = Exchange.displayName(applicationContext, uri) ?: ""
                    val text = contentResolver.openInputStream(uri)?.use { input ->
                        input.bufferedReader(Charsets.UTF_8).readText()
                    } ?: ""
                    val pairs = if (name.endsWith(".csv", true)) {
                        Exchange.parseCsv(text)
                    } else {
                        Exchange.parseTmx(text, source, target)
                    }
                    var imported = 0
                    for ((original, translation) in pairs) {
                        if (original.isBlank() || translation.isBlank()) continue
                        if (original == "null" || translation == "null") continue
                        tmMemory.remember(source, target, original, translation)
                        imported++
                    }
                    imported
                }.getOrDefault(-1)
            }
            val message = if (count < 0) {
                getString(R.string.settings_tm_import_failed)
            } else {
                getString(R.string.settings_tm_import_done_fmt, count)
            }
            Toast.makeText(this@SettingsActivity, message, Toast.LENGTH_LONG).show()
        }
    }
}
