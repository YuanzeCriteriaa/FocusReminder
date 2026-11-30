package com.example.focusreminder.core.strongreminder

import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import androidx.core.app.ServiceCompat
import com.example.focusreminder.core.notification.NotificationIds
import java.util.Locale

/**
 * 强提醒语音播报（v2.9.14）：从闹钟 receiver 触发；后台受限场景由本前台服务兜底
 * （foregroundServiceType=mediaPlayback）。音量走闹钟流（USAGE_ALARM），免扰时段
 * 是否播由 StrongReminderConfig.ttsWhenDnd 决定（调用侧判断，见 speakFromAlarm）。
 * 播完即 stopSelf；TTS 引擎缺失/初始化失败静默退出（真机验收引导安装中文引擎）。
 */
class StrongTtsService : Service() {

    private var tts: TextToSpeech? = null
    private var started = false

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val text = intent?.getStringExtra(EXTRA_TEXT)?.trim()
        if (text.isNullOrBlank()) {
            stopSelf()
            return START_NOT_STICKY
        }
        startInForeground()
        if (started) {
            speak(text)
            return START_NOT_STICKY
        }
        started = true
        tts = TextToSpeech(this) { status ->
            if (status != TextToSpeech.SUCCESS) {
                stopSelf()
                return@TextToSpeech
            }
            tts?.setAudioAttributes(
                android.media.AudioAttributes.Builder()
                    .setUsage(android.media.AudioAttributes.USAGE_ALARM)
                    .setContentType(android.media.AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .build()
            )
            tts?.setLanguage(Locale.CHINA)
            tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                override fun onStart(utteranceId: String?) = Unit
                override fun onDone(utteranceId: String?) {
                    stopSelf()
                }

                @Deprecated("Deprecated in Java")
                override fun onError(utteranceId: String?) {
                    stopSelf()
                }
            })
            speak(text)
        }
        return START_NOT_STICKY
    }

    private fun speak(text: String) {
        tts?.speak(text, TextToSpeech.QUEUE_ADD, null, UTTERANCE_ID)
    }

    private fun startInForeground() {
        val manager = getSystemService(Context.NOTIFICATION_SERVICE) as android.app.NotificationManager
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            manager.createNotificationChannel(
                android.app.NotificationChannel(
                    TTS_CHANNEL_ID, "强提醒播报", android.app.NotificationManager.IMPORTANCE_LOW
                ).apply { description = "强提醒语音播报进行中" }
            )
        }
        val notification = androidx.core.app.NotificationCompat.Builder(this, TTS_CHANNEL_ID)
            .setSmallIcon(com.example.focusreminder.R.drawable.ic_launcher_foreground)
            .setContentTitle("正在语音播报")
            .setPriority(androidx.core.app.NotificationCompat.PRIORITY_LOW)
            .setOngoing(true)
            .build()
        ServiceCompat.startForeground(
            this,
            NotificationIds.STRONG_REMINDER_START + 499, // 固定播报服务通知 id（段尾专用槽）
            notification,
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK
            } else {
                0
            }
        )
    }

    override fun onDestroy() {
        tts?.stop()
        tts?.shutdown()
        tts = null
        super.onDestroy()
    }

    companion object {
        const val EXTRA_TEXT = "strong_tts_text"
        const val TTS_CHANNEL_ID = "strong_tts"
        private const val UTTERANCE_ID = "strong_reminder_tts"

        /**
         * 闹钟 receiver 侧入口：按设置与免扰状态决定是否播。
         * 强提醒豁免免扰照弹是通知侧；播报默认免扰静音，ttsWhenDnd 打开才播。
         */
        fun speakFromAlarm(context: Context, text: String) {
            if (text.isBlank()) return
            val config = StrongReminderConfig.load(context)
            if (!config.ttsEnabled) return
            val nm = context.getSystemService(Context.NOTIFICATION_SERVICE)
                as? android.app.NotificationManager
            val dndActive = nm?.currentInterruptionFilter != null &&
                nm.currentInterruptionFilter != android.app.NotificationManager.INTERRUPTION_FILTER_ALL
            if (dndActive && !config.ttsWhenDnd) return
            val intent = Intent(context, StrongTtsService::class.java)
                .putExtra(EXTRA_TEXT, text)
            context.startForegroundService(intent)
        }
    }
}
