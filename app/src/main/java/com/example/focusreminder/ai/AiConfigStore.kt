package com.example.focusreminder.ai

import android.content.Context
import com.google.gson.Gson

class AiConfigStore(context: Context) {
    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val gson = Gson()

    fun loadConfig(): AiEngineConfig {
        val raw = prefs.getString(KEY_CONFIG_JSON, null) ?: return AiEngineConfig()
        return runCatching {
            gson.fromJson(raw, AiEngineConfig::class.java) ?: AiEngineConfig()
        }.getOrDefault(AiEngineConfig())
    }

    fun saveConfig(config: AiEngineConfig): AiEngineConfig {
        val normalized = config.normalized()
        prefs.edit().putString(KEY_CONFIG_JSON, gson.toJson(normalized)).apply()
        return normalized
    }

    companion object {
        private const val PREFS_NAME = "ai_assistant_prefs"
        private const val KEY_CONFIG_JSON = "engine_config_v1"
    }
}
