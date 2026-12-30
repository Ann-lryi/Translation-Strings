package com.zai.apktranslator

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.widget.Button
import android.widget.EditText
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.materialswitch.MaterialSwitch
import com.zai.apktranslator.store.SettingsStore
import com.zai.apktranslator.update.UpdateChecker
import com.zai.apktranslator.update.UpdateResult
import kotlinx.coroutines.launch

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
 */
class SettingsActivity : AppCompatActivity() {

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
}
