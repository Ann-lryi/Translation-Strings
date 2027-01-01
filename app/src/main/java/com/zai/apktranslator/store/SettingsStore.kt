package com.zai.apktranslator.store

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.first

/**
 * v2.4.0 — CÀI ĐẶT BACKEND DỊCH ONLINE (học từ playtranslate, tính năng 9).
 *
 * playtranslate cho phép người dùng cấu hình mọi backend: Lingva, DeepL,
 * OpenAI, Gemini, DeepSeek… và cả endpoint tự chọn. App này áp dụng cùng tư
 * tưởng nhưng gọn hơn:
 *  - Bật/tắt nguồn online (Lingva miễn phí);
 *  - Endpoint OpenAI-compatible: dùng chung cho OpenAI/Gemini/DeepSeek/Groq/
 *    OpenRouter/Ollama — người dùng chỉ nhập URL + API key + tên model.
 *
 * Lưu bằng Jetpack DataStore Preferences (chuẩn hiện đại thay SharedPreferences
 * — đọc qua Flow, an toàn coroutine, không chặn main thread). API key nằm
 * trong bộ nhớ riêng của app (private mode) — KHÔNG gửi đi đâu khác ngoài
 * endpoint người dùng cấu hình.
 */

private val Context.settingsDataStore by preferencesDataStore(name = "apktranslator_settings")

/** Ảnh chụp cài đặt backend online tại thời điểm đọc. */
data class OnlineSettings(
    val onlineEnabled: Boolean,
    val lingvaHost: String,
    val aiEndpoint: String,
    val aiApiKey: String,
    val aiModel: String,
    // v3.0.0 — AI trên thiết bị (Google AI Edge, Gemma 3): có mặc định để
    // các code cũ dựng ảnh cài đặt theo tên không bị hỏng
    val onDeviceEnabled: Boolean = false,
    val onDeviceModelPath: String = ""
) {
    val aiConfigured: Boolean
        get() = aiEndpoint.isNotBlank() && aiApiKey.isNotBlank() && aiModel.isNotBlank()

    /** v3.0.0 — AI trên thiết bị đã bật CÓ mô hình? */
    val onDeviceAiConfigured: Boolean
        get() = onDeviceEnabled && onDeviceModelPath.isNotBlank()

    companion object {
        const val DEFAULT_LINGVA_HOST = "lingva.ml"

        /** Cài đặt an toàn mặc định: tắt nguồn online, không có AI endpoint. */
        val OFFLINE_ONLY = OnlineSettings(
            onlineEnabled = false,
            lingvaHost = DEFAULT_LINGVA_HOST,
            aiEndpoint = "",
            aiApiKey = "",
            aiModel = "",
            onDeviceEnabled = false,
            onDeviceModelPath = ""
        )
    }
}

class SettingsStore(private val context: Context) {

    private object Keys {
        val ONLINE_ENABLED = booleanPreferencesKey("online_enabled")
        val LINGVA_HOST = stringPreferencesKey("lingva_host")
        val AI_ENDPOINT = stringPreferencesKey("ai_endpoint")
        val AI_API_KEY = stringPreferencesKey("ai_api_key")
        val AI_MODEL = stringPreferencesKey("ai_model")
        // v3.0.0 — AI trên thiết bị (Google AI Edge)
        val ON_DEVICE_ENABLED = booleanPreferencesKey("on_device_ai_enabled")
        val ON_DEVICE_MODEL_PATH = stringPreferencesKey("on_device_model_path")
    }

    suspend fun snapshot(): OnlineSettings {
        return runCatching {
            val p = context.settingsDataStore.data.first()
            OnlineSettings(
                onlineEnabled = p[Keys.ONLINE_ENABLED] ?: false,
                lingvaHost = p[Keys.LINGVA_HOST]?.takeIf { it.isNotBlank() }
                    ?: OnlineSettings.DEFAULT_LINGVA_HOST,
                aiEndpoint = p[Keys.AI_ENDPOINT] ?: "",
                aiApiKey = p[Keys.AI_API_KEY] ?: "",
                aiModel = p[Keys.AI_MODEL] ?: "",
                onDeviceEnabled = p[Keys.ON_DEVICE_ENABLED] ?: false,
                onDeviceModelPath = p[Keys.ON_DEVICE_MODEL_PATH] ?: ""
            )
        }.getOrDefault(OnlineSettings.OFFLINE_ONLY)
    }

    suspend fun setOnlineEnabled(enabled: Boolean) {
        runCatching {
            context.settingsDataStore.edit { it[Keys.ONLINE_ENABLED] = enabled }
        }
    }

    suspend fun setLingvaHost(host: String) {
        runCatching {
            context.settingsDataStore.edit {
                it[Keys.LINGVA_HOST] = host.trim().ifBlank { OnlineSettings.DEFAULT_LINGVA_HOST }
            }
        }
    }

    /** Lưu cấu hình AI (endpoint chuẩn OpenAI + key + model) — trim khoảng trắng. */
    suspend fun setAiConfig(endpoint: String, apiKey: String, model: String) {
        runCatching {
            context.settingsDataStore.edit {
                it[Keys.AI_ENDPOINT] = endpoint.trim()
                it[Keys.AI_API_KEY] = apiKey.trim()
                it[Keys.AI_MODEL] = model.trim()
            }
        }
    }

    /**
     * v3.0.0 — lưu cấu hình AI trên thiết bị: bật/tắt + đường dẫn file mô hình
     * (.task) đã sao chép vào bộ nhớ riêng của app (filesDir/models).
     */
    suspend fun setOnDeviceAiConfig(enabled: Boolean, modelPath: String) {
        runCatching {
            context.settingsDataStore.edit {
                it[Keys.ON_DEVICE_ENABLED] = enabled
                it[Keys.ON_DEVICE_MODEL_PATH] = modelPath.trim()
            }
        }
    }
}
