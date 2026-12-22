package com.example.focusreminder.focustimer.data

import android.content.Context
import com.google.gson.Gson

/** 专注计时器配置、运行态与待确认顺手打卡本地持久化（SharedPreferences + Gson）。 */
class FocusTimerStore(context: Context) {

    private val prefs = context.applicationContext
        .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val gson = Gson()

    fun loadConfig(): FocusTimerConfig {
        val raw = prefs.getString(KEY_CONFIG, null) ?: return FocusTimerConfig()
        return runCatching { gson.fromJson(raw, FocusTimerConfig::class.java) }
            .getOrNull()?.effective() ?: FocusTimerConfig()
    }

    fun saveConfig(config: FocusTimerConfig) {
        prefs.edit().putString(KEY_CONFIG, gson.toJson(config.effective())).apply()
    }

    fun loadRuntime(): FocusTimerRuntimeState {
        val raw = prefs.getString(KEY_RUNTIME, null) ?: return FocusTimerRuntimeState()
        return runCatching { gson.fromJson(raw, FocusTimerRuntimeState::class.java) }
            .getOrNull()?.sanitized() ?: FocusTimerRuntimeState()
    }

    fun saveRuntime(state: FocusTimerRuntimeState) {
        prefs.edit().putString(KEY_RUNTIME, gson.toJson(state.sanitized())).apply()
    }

    fun loadPendingCheckIn(): PendingCheckInPrompt? {
        val raw = prefs.getString(KEY_PENDING_CHECKIN, null) ?: return null
        return runCatching { gson.fromJson(raw, PendingCheckInPrompt::class.java) }.getOrNull()
    }

    fun savePendingCheckIn(prompt: PendingCheckInPrompt?) {
        val editor = prefs.edit()
        if (prompt == null) {
            editor.remove(KEY_PENDING_CHECKIN)
        } else {
            editor.putString(KEY_PENDING_CHECKIN, gson.toJson(prompt))
        }
        editor.apply()
    }

    fun loadPendingReflection(): PendingReflectionPrompt? {
        val raw = prefs.getString(KEY_PENDING_REFLECTION, null) ?: return null
        return runCatching { gson.fromJson(raw, PendingReflectionPrompt::class.java) }.getOrNull()
    }

    fun savePendingReflection(prompt: PendingReflectionPrompt?) {
        val editor = prefs.edit()
        if (prompt == null) editor.remove(KEY_PENDING_REFLECTION)
        else editor.putString(KEY_PENDING_REFLECTION, gson.toJson(prompt))
        editor.apply()
    }

    fun loadPendingScoutDone(): PendingScoutDonePrompt? {
        val raw = prefs.getString(KEY_PENDING_SCOUT_DONE, null) ?: return null
        return runCatching { gson.fromJson(raw, PendingScoutDonePrompt::class.java) }
            .getOrNull()
            ?.let { it.copy(track = it.track ?: TimerTrack.CHAIN) }
    }

    fun savePendingScoutDone(prompt: PendingScoutDonePrompt?) {
        val editor = prefs.edit()
        if (prompt == null) editor.remove(KEY_PENDING_SCOUT_DONE)
        else editor.putString(KEY_PENDING_SCOUT_DONE, gson.toJson(prompt))
        editor.apply()
    }

    companion object {
        private const val PREFS_NAME = "focus_timer_prefs"
        private const val KEY_CONFIG = "config"
        private const val KEY_RUNTIME = "runtime"
        private const val KEY_PENDING_CHECKIN = "pending_checkin"
        private const val KEY_PENDING_REFLECTION = "pending_reflection"
        private const val KEY_PENDING_SCOUT_DONE = "pending_scout_done"
    }
}
