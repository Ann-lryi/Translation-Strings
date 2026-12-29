package com.zai.apktranslator

import android.os.Bundle
import android.widget.Button
import android.widget.EditText
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import com.google.android.material.materialswitch.MaterialSwitch
import com.zai.apktranslator.store.SettingsStore
import kotlinx.coroutines.launch

/**
 * v2.4.0 — MÀN HÌNH CÀI ĐẶT BACKEND DỊCH (học từ playtranslate).
 *
 * Người dùng tự quyết định nguồn dịch:
 *  - Bật/tắt Lingva (online miễn phí, không cần key) + chọn máy chủ tự host;
 *  - Endpoint AI chuẩn OpenAI: dùng chung cho OpenAI / Gemini / DeepSeek /
 *    Groq / OpenRouter / Ollama — chỉ cần URL + API key + tên model.
 *
 * Không cấu hình gì = app vẫn dịch hoàn toàn OFFLINE (bộ nhớ + khớp mờ +
 * ML Kit) — đúng triết lý "không bao giờ chặn" của app. API key lưu trong
 * bộ nhớ riêng của app (DataStore, private mode), không rời thiết bị ngoài
 * endpoint người dùng cấu hình.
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
    }
}
