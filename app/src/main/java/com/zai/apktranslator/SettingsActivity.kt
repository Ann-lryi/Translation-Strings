package com.zai.apktranslator

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.widget.Button
import android.widget.EditText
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
 */
class SettingsActivity : AppCompatActivity() {

    /** Nhập TMX/CSV — SAF file picker (không cần quyền storage). */
    private val pickTmFile = registerForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri != null) importFromUri(uri)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_settings)
        val settings = SettingsStore(this)

        val swOnline = findViewById<MaterialSwitch>(R.id.swOnline)
        val editLingvaHost = findViewById<EditText>(R.id.editLingvaHost)
        val editAiEndpoint = findViewById<EditText>(R.id.editAiEndpoint)
        val editAiKey = findViewById<EditText>(R.id.editAiKey)
        val editAiModel = findViewById<EditText>(R.id.editAiModel)
        val btnSave = findViewById<Button>(R.id.btnSaveSettings)

        // Nạp cài đặt hiện tại (DataStore đọc qua Flow — chạy trong lifecycleScope)
        lifecycleScope.launch {
            val snap = runCatching { settings.snapshot() }.getOrNull() ?: return@launch
            swOnline.isChecked = snap.onlineEnabled
            editLingvaHost.setText(snap.lingvaHost)
            editAiEndpoint.setText(snap.aiEndpoint)
            editAiKey.setText(snap.aiApiKey)
            editAiModel.setText(snap.aiModel)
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
                val result = UpdateChecker().check(currentVersionName())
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
        val tmMemory = TranslationMemory.open(applicationContext)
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
        val memory = TranslationMemory.open(applicationContext)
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
                        memory.remember(source, target, original, translation)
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
