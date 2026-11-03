package com.example.focusreminder.focus.overlay

import android.content.Context
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.VibrationEffect
import android.os.Vibrator
import android.util.Log
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.Button
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.NumberPicker
import android.widget.TextView
import com.example.focusreminder.Rule
import java.util.Locale

/**
 * 全屏无障碍遮罩。只由 MonitorAccessibilityService 在目标应用前台时创建，
 * 布局固定，颜色/透明度/文案/倒计时由全局配置与单规则覆盖共同决定。
 */
class FocusOverlayController(
    private val context: Context,
    private val configProvider: () -> FocusOverlayConfig,
    private val onLeave: () -> Unit,
    private val onDelay: () -> Unit,
    private val onRest: (minutes: Int) -> Unit,
    private val onEmergency: () -> Unit,
    private val onCountdownFinished: () -> Unit
) {
    private val windowManager =
        context.getSystemService(Context.WINDOW_SERVICE) as WindowManager
    private val handler = Handler(Looper.getMainLooper())

    private var root: FrameLayout? = null
    private var countdownView: TextView? = null
    private var remainingSeconds = 0
    private var countdownRunnable: Runnable? = null
    private var ringtone: android.media.Ringtone? = null
    private var stopRingtoneRunnable: Runnable? = null

    val isShowing: Boolean get() = root != null

    fun show(
        rule: Rule,
        elapsedMillis: Long,
        canDelay: Boolean,
        countdownOverride: Int? = null
    ) {
        hide()
        val config = configProvider().sanitized()
        val view = buildOverlay(rule, elapsedMillis, canDelay, config)
        root = view
        remainingSeconds = countdownOverride?.coerceIn(5, 120) ?: config.countdownSeconds
        countdownView?.text = countdownText(remainingSeconds)
        try {
            windowManager.addView(view, layoutParams())
        } catch (error: Exception) {
            Log.e(TAG, "无法显示遮罩", error)
            root = null
            return
        }
        playFeedback(config)
        startCountdown()
    }

    fun hide() {
        countdownRunnable?.let { handler.removeCallbacks(it) }
        countdownRunnable = null
        stopRingtoneRunnable?.let { handler.removeCallbacks(it) }
        stopRingtoneRunnable = null
        runCatching { ringtone?.stop() }
        ringtone = null
        root?.let { view ->
            runCatching { windowManager.removeView(view) }
        }
        root = null
        countdownView = null
    }

    private fun buildOverlay(
        rule: Rule,
        elapsedMillis: Long,
        canDelay: Boolean,
        config: FocusOverlayConfig
    ): FrameLayout {
        val overlay = FrameLayout(context).apply {
            isClickable = true
            isFocusable = true
            setBackgroundColor(
                withAlpha(
                    parseColor(config.backgroundHex, Color.BLACK),
                    config.backgroundOpacity
                )
            )
        }

        val card = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(dp(24), dp(24), dp(24), dp(20))
            background = rounded(
                parseColor(config.cardHex, Color.DKGRAY),
                24f
            )
            isClickable = true
        }
        val cardParams = FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.MATCH_PARENT,
            FrameLayout.LayoutParams.WRAP_CONTENT,
            Gravity.CENTER
        ).apply {
            leftMargin = dp(24)
            rightMargin = dp(24)
        }
        overlay.addView(card, cardParams)

        val title = TextView(context).apply {
            text = (rule.overlayTitle?.takeIf { it.isNotBlank() } ?: config.defaultTitle)
                .replacePlaceholders(rule, elapsedMillis)
            textSize = 26f
            setTypeface(typeface, Typeface.BOLD)
            setTextColor(parseColor(config.titleHex, Color.WHITE))
            gravity = Gravity.CENTER
        }
        card.addView(title, matchWidthWrap())

        val appLine = TextView(context).apply {
            text = "${rule.appLabel} · 已停留 ${formatElapsed(elapsedMillis)}"
            textSize = 14f
            setTextColor(parseColor(config.bodyHex, Color.LTGRAY))
            gravity = Gravity.CENTER
            setPadding(0, dp(10), 0, 0)
        }
        card.addView(appLine, matchWidthWrap())

        val messageText = rule.overlayMessage?.takeIf { it.isNotBlank() }
            ?: rule.message.takeIf { it.isNotBlank() }
            ?: config.defaultBody
        val message = TextView(context).apply {
            text = messageText.replacePlaceholders(rule, elapsedMillis)
            textSize = 16f
            setTextColor(parseColor(config.bodyHex, Color.LTGRAY))
            gravity = Gravity.CENTER
            setPadding(0, dp(14), 0, dp(12))
        }
        card.addView(message, matchWidthWrap())

        countdownView = TextView(context).apply {
            textSize = 18f
            setTypeface(typeface, Typeface.BOLD)
            setTextColor(parseColor(config.titleHex, Color.WHITE))
            gravity = Gravity.CENTER
        }
        countdownView?.let { card.addView(it, matchWidthWrap()) }

        val leave = makeButton(
            rule.overlayLeaveText?.takeIf { it.isNotBlank() } ?: config.leaveText,
            config,
            filled = true
        ) {
            hide()
            onLeave()
        }
        card.addView(leave, matchWidthWrap(top = 20))

        val secondary = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
        }
        if (config.showDelayButton && canDelay) {
            val delay = makeButton(
                rule.overlayDelayText?.takeIf { it.isNotBlank() } ?: config.delayText,
                config,
                filled = false
            ) {
                hide()
                onDelay()
            }
            secondary.addView(
                delay,
                LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                    .apply { rightMargin = dp(6) }
            )
        }
        if (config.showRestButton) {
            val rest = makeButton(
                rule.overlayRestText?.takeIf { it.isNotBlank() } ?: config.restText,
                config,
                filled = false
            ) {
                showRestPicker()
            }
            secondary.addView(
                rest,
                LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                    .apply { leftMargin = dp(6) }
            )
        }
        if (secondary.childCount > 0) {
            card.addView(secondary, matchWidthWrap(top = 10))
        }

        val emergency = TextView(context).apply {
            text = "长按此处紧急使用"
            textSize = 12f
            alpha = 0.45f
            setTextColor(parseColor(config.bodyHex, Color.LTGRAY))
            gravity = Gravity.CENTER
            setPadding(0, dp(18), 0, 0)
            isClickable = true
        }
        emergency.setOnTouchListener(object : View.OnTouchListener {
            private var downAt = 0L
            override fun onTouch(view: View, event: MotionEvent): Boolean {
                when (event.actionMasked) {
                    MotionEvent.ACTION_DOWN -> {
                        downAt = System.currentTimeMillis()
                        return true
                    }

                    MotionEvent.ACTION_CANCEL -> return true
                    MotionEvent.ACTION_UP -> {
                        val held = System.currentTimeMillis() - downAt
                        if (held >= 2_000L) {
                            hide()
                            onEmergency()
                        }
                        view.performClick()
                        return true
                    }
                }
                return false
            }
        })
        card.addView(emergency, matchWidthWrap())

        return overlay
    }

    private fun showRestPicker() {
        val overlay = root ?: return
        // 选择休息时长期间暂停自动回桌面，取消后从剩余时间继续。
        countdownRunnable?.let { handler.removeCallbacks(it) }
        countdownRunnable = null
        countdownView?.text = "选择休息时间…"

        val pickerRoot = FrameLayout(context).apply {
            isClickable = true
            setBackgroundColor(Color.argb(150, 0, 0, 0))
        }
        val panel = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(dp(20), dp(20), dp(20), dp(16))
            background = rounded(Color.WHITE, 22f)
        }
        val panelParams = FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.MATCH_PARENT,
            FrameLayout.LayoutParams.WRAP_CONTENT,
            Gravity.CENTER
        ).apply {
            leftMargin = dp(32)
            rightMargin = dp(32)
        }
        pickerRoot.addView(panel, panelParams)

        val title = TextView(context).apply {
            text = "休息多久？"
            textSize = 20f
            setTypeface(typeface, Typeface.BOLD)
            setTextColor(Color.rgb(33, 33, 33))
        }
        panel.addView(title)

        val picker = NumberPicker(context).apply {
            minValue = 1
            maxValue = 60
            displayedValues = (1..60).map { "$it 分钟" }.toTypedArray()
            value = 10
            wrapSelectorWheel = false
        }

        val quickRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
        }
        FocusOverlayConfigStore.REST_MINUTES.forEach { minutes ->
            val chip = Button(context).apply {
                text = "${minutes}分"
                textSize = 13f
                minWidth = 0
                minimumWidth = 0
                minHeight = 0
                minimumHeight = 0
                setPadding(0, 0, 0, 0)
                setOnClickListener { picker.value = minutes }
            }
            quickRow.addView(
                chip,
                LinearLayout.LayoutParams(dp(56), dp(40)).apply {
                    marginEnd = dp(6)
                }
            )
        }
        val quickScroll = HorizontalScrollView(context).apply {
            isHorizontalScrollBarEnabled = false
            addView(quickRow)
        }
        panel.addView(quickScroll, matchWidthWrap(top = 8))
        panel.addView(picker, matchWidthWrap(top = 4))

        val buttons = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
        }
        val cancel = Button(context).apply {
            text = "取消"
        }
        val confirm = Button(context).apply {
            text = "开始休息"
        }
        buttons.addView(cancel, LinearLayout.LayoutParams(0, dp(48), 1f))
        buttons.addView(confirm, LinearLayout.LayoutParams(0, dp(48), 1f))
        panel.addView(buttons, matchWidthWrap(top = 8))

        overlay.addView(
            pickerRoot,
            FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT
            )
        )
        fun closePicker(restartCountdown: Boolean) {
            (pickerRoot.parent as? FrameLayout)?.removeView(pickerRoot)
            if (restartCountdown) {
                countdownView?.text = countdownText(remainingSeconds)
                startCountdown()
            }
        }
        cancel.setOnClickListener { closePicker(restartCountdown = true) }
        confirm.setOnClickListener {
            val minutes = picker.value
            hide()
            onRest(minutes)
        }
    }

    private fun startCountdown() {
        countdownRunnable?.let { handler.removeCallbacks(it) }
        countdownRunnable = object : Runnable {
            override fun run() {
                remainingSeconds -= 1
                countdownView?.text = countdownText(remainingSeconds)
                if (remainingSeconds <= 0) {
                    hide()
                    onCountdownFinished()
                    return
                }
                handler.postDelayed(this, 1_000L)
            }
        }
        handler.postDelayed(countdownRunnable!!, 1_000L)
    }

    private fun countdownText(seconds: Int): String =
        "${seconds.coerceAtLeast(0)} 秒后回到桌面"

    private fun playFeedback(config: FocusOverlayConfig) {
        if (config.vibrationEnabled) {
            runCatching {
                val vibrator = context.getSystemService(Context.VIBRATOR_SERVICE) as Vibrator
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    vibrator.vibrate(
                        VibrationEffect.createOneShot(350L, VibrationEffect.DEFAULT_AMPLITUDE)
                    )
                } else {
                    @Suppress("DEPRECATION")
                    vibrator.vibrate(350L)
                }
            }
        }
        if (config.soundEnabled) {
            runCatching {
                val uri = android.media.RingtoneManager.getDefaultUri(
                    android.media.RingtoneManager.TYPE_NOTIFICATION
                )
                ringtone = android.media.RingtoneManager.getRingtone(context, uri)
                ringtone?.play()
                stopRingtoneRunnable = Runnable {
                    runCatching { ringtone?.stop() }
                    ringtone = null
                }
                handler.postDelayed(stopRingtoneRunnable!!, 2_000L)
            }
        }
    }

    private fun makeButton(
        text: String,
        config: FocusOverlayConfig,
        filled: Boolean,
        onClick: () -> Unit
    ): TextView = TextView(context).apply {
        this.text = text
        textSize = 16f
        gravity = Gravity.CENTER
        setTypeface(typeface, Typeface.BOLD)
        setPadding(dp(12), dp(13), dp(12), dp(13))
        isClickable = true
        isFocusable = true
        if (filled) {
            setTextColor(parseColor(config.buttonTextHex, Color.WHITE))
            background = rounded(parseColor(config.buttonHex, Color.BLUE), 14f)
        } else {
            setTextColor(parseColor(config.buttonHex, Color.BLUE))
            background = GradientDrawable().apply {
                cornerRadius = dp(14).toFloat()
                setColor(Color.TRANSPARENT)
                setStroke(dp(1), parseColor(config.buttonHex, Color.BLUE))
            }
        }
        setOnClickListener { onClick() }
    }

    private fun layoutParams(): WindowManager.LayoutParams =
        WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_DRAWS_SYSTEM_BAR_BACKGROUNDS,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
        }

    private fun matchWidthWrap(top: Int = 0): LinearLayout.LayoutParams =
        LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply {
            topMargin = dp(top)
        }

    private fun rounded(color: Int, radiusDp: Float): GradientDrawable =
        GradientDrawable().apply {
            setColor(color)
            cornerRadius = dp(radiusDp.toInt()).toFloat()
        }

    private fun withAlpha(color: Int, opacityPercent: Int): Int {
        val alpha = (opacityPercent.coerceIn(0, 100) * 255 / 100)
        return Color.argb(alpha, Color.red(color), Color.green(color), Color.blue(color))
    }

    private fun parseColor(hex: String, fallback: Int): Int =
        runCatching { Color.parseColor(hex) }.getOrDefault(fallback)

    private fun dp(value: Int): Int =
        (value * context.resources.displayMetrics.density).toInt()

    private fun formatElapsed(millis: Long): String {
        val totalSeconds = millis / 1000L
        val hours = totalSeconds / 3600
        val minutes = (totalSeconds % 3600) / 60
        val seconds = totalSeconds % 60
        return String.format(Locale.getDefault(), "%02d:%02d:%02d", hours, minutes, seconds)
    }

    private fun String.replacePlaceholders(rule: Rule, elapsedMillis: Long): String =
        replace("{app}", rule.appLabel)
            .replace("{elapsed}", formatElapsed(elapsedMillis))

    companion object {
        private const val TAG = "FocusOverlay"
    }
}
