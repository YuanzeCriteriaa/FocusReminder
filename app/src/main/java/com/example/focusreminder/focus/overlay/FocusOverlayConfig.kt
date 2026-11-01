package com.example.focusreminder.focus.overlay

import android.content.Context
import com.google.gson.Gson

data class FocusOverlayConfig(
    val graceSeconds: Int = 60,
    val countdownSeconds: Int = 15,
    val backgroundHex: String = "#0F1115",
    val backgroundOpacity: Int = 90,
    val cardHex: String = "#1E222A",
    val titleHex: String = "#FFFFFF",
    val bodyHex: String = "#D0D4DC",
    val buttonHex: String = "#4F6BED",
    val buttonTextHex: String = "#FFFFFF",
    val defaultTitle: String = "休息一下",
    val defaultBody: String = "你已经在「{app}」停留 {elapsed}，超过设定阈值。",
    val leaveText: String = "立即离开",
    val delayText: String = "再坚持 5 分钟",
    val restText: String = "我去休息",
    val showDelayButton: Boolean = true,
    val showRestButton: Boolean = true,
    val vibrationEnabled: Boolean = true,
    val soundEnabled: Boolean = true
) {
    fun sanitized(): FocusOverlayConfig = copy(
        graceSeconds = graceSeconds.coerceIn(30, 120),
        countdownSeconds = countdownSeconds.coerceIn(5, 60),
        backgroundOpacity = backgroundOpacity.coerceIn(0, 100),
        defaultTitle = defaultTitle.ifBlank { "休息一下" },
        defaultBody = defaultBody.ifBlank {
            "你已经在「{app}」停留 {elapsed}，超过设定阈值。"
        },
        leaveText = leaveText.ifBlank { "立即离开" },
        delayText = delayText.ifBlank { "再坚持 5 分钟" },
        restText = restText.ifBlank { "我去休息" }
    )
}

class FocusOverlayConfigStore(context: Context) {

    private val prefs = context.applicationContext
        .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val gson = Gson()

    fun load(): FocusOverlayConfig {
        val raw = prefs.getString(KEY_CONFIG, null) ?: return FocusOverlayConfig()
        return runCatching { gson.fromJson(raw, FocusOverlayConfig::class.java) }
            .getOrNull()
            ?.sanitized()
            ?: FocusOverlayConfig()
    }

    fun save(config: FocusOverlayConfig) {
        prefs.edit()
            .putString(KEY_CONFIG, gson.toJson(config.sanitized()))
            .apply()
    }

    companion object {
        private const val PREFS_NAME = "focusbook_prefs"
        private const val KEY_CONFIG = "focus_overlay_config"
        val REST_MINUTES = listOf(5, 10, 20, 30, 45, 60)
        val PALETTE = listOf(
            "#0F1115", "#1E222A", "#263238", "#37474F",
            "#1A237E", "#283593", "#4F6BED", "#00695C",
            "#1B5E20", "#E65100", "#B71C1C", "#4A148C",
            "#880E4F", "#FFFFFF", "#CFD8DC", "#F9A825"
        )
    }
}
