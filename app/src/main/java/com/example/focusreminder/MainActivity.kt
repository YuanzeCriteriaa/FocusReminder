package com.example.focusreminder

import android.Manifest
import android.app.AlertDialog
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.View
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.LinearLayoutManager
import com.example.focusreminder.databinding.ActivityMainBinding
import com.example.focusreminder.databinding.DialogSetDurationBinding
import com.example.focusreminder.databinding.DialogSetRepeatIntervalBinding

class MainActivity : AppCompatActivity() {

    private lateinit var binding: ActivityMainBinding
    private lateinit var store: RuleStore
    private lateinit var sessionStore: SessionStore
    // 标记用户是否正在“开始监控”流程中，用于授权返回后自动继续
    private var pendingStart = false
    private val adapter = RuleAdapter(
        context = this,
        rules = emptyList(),
        onRemoved = { rule ->
            store.removeRule(rule.id)
            refresh()
            if (store.loadRules().isEmpty()) MonitorScheduler.stop(this)
        },
        onEdited = { rule -> showEditRuleDialog(rule) },
        progressOf = { rule ->
            val now = System.currentTimeMillis()
            val elapsed = sessionStore.getTotalElapsed(rule.id, now)
            if (rule.thresholdMillis <= 0L) 0f else elapsed.toFloat() / rule.thresholdMillis
        }
    )

    // 实时刷新进阈值进度条（每 2 秒重绘一次，让进度条随累计增长）
    private val progressTicker = object : Runnable {
        override fun run() {
            if (::sessionStore.isInitialized) {
                adapter.notifyDataSetChanged()
                if (binding.tvHeartbeatStatus != null) refreshHeartbeatStatus()
            }
            progressHandler.postDelayed(this, PROGRESS_REFRESH_MS)
        }
    }
    private val progressHandler = Handler(Looper.getMainLooper())
    private val PROGRESS_REFRESH_MS = 2000L

    private val usagePermLauncher =
        registerForActivityResult(ActivityResultContracts.StartActivityForResult()) {
            refresh()
        }

    private val notifPermLauncher =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) {
            refresh()
        }

    private val getAppPicker =
        registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
            if (result.resultCode == RESULT_OK) {
                val pkg = result.data?.getStringExtra(AppPickerActivity.EXTRA_PACKAGE)
                val label = result.data?.getStringExtra(AppPickerActivity.EXTRA_LABEL) ?: pkg
                if (pkg != null) showAddRuleDialog(pkg, label ?: pkg)
                else Toast.makeText(this, "未选择应用", Toast.LENGTH_SHORT).show()
            }
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)
        store = RuleStore(this)
        sessionStore = SessionStore(this)

        binding.recycler.layoutManager = LinearLayoutManager(this)
        binding.recycler.adapter = adapter
        // 启动实时进度刷新
        progressHandler.post(progressTicker)

        binding.btnAdd.setOnClickListener {
            if (!hasUsageAccess()) promptUsagePermission()
            else getAppPicker.launch(Intent(this, AppPickerActivity::class.java))
        }
        binding.btnGrantUsage.setOnClickListener { promptUsagePermission() }
        binding.btnGrantNotif.setOnClickListener { requestNotificationPermission() }
        binding.btnReactivateAcc.setOnClickListener { promptReactivateAccessibility() }
        binding.btnOppoGuide.setOnClickListener { promptOppoBackgroundGuide() }
        binding.btnStart.setOnClickListener { startMonitoring() }
        binding.btnStop.setOnClickListener {
            // 关闭监控开关，无障碍服务检测循环随之停止
            MonitorState(this).apply { enabled = false }
            setUpdatingUi()
            Toast.makeText(this, "监控已停止", Toast.LENGTH_SHORT).show()
        }

        refresh()
    }

    override fun onResume() {
        super.onResume()
        refresh()
        // 如果用户之前在“开始监控”流程中，回到本页时自动继续引导尚未就绪的权限/无障碍，
        // 全部就绪后（无障碍服务已开启）检测由无障碍服务自动运行，无需额外操作。
        if (pendingStart) {
            val allReady = hasNotificationPermission()
                    && isIgnoringBatteryOptimizations()
                    && hasUsageAccess()
                    && MonitorAccessibilityService.isEnabled(this)
            if (allReady) {
                pendingStart = false
                MonitorState(this).apply { enabled = true }   // 打开监控开关，无障碍检测随之开始
                setUpdatingUi()
                Toast.makeText(this, "监控已启动（通过无障碍服务后台检测）", Toast.LENGTH_SHORT).show()
            } else {
                ensureAllPermissions()   // 继续引导剩余项
            }
        }
    }

    private fun refresh() {
        refreshPermissionState()
        adapter.submit(store.loadRules())
        setUpdatingUi()
    }

    private fun refreshPermissionState() {
        val hasUsage = hasUsageAccess()
        val hasNotif = hasNotificationPermission()

        binding.tvUsageStatus.text =
            if (hasUsage) "✓ 已授予「使用情况访问」权限" else "✗ 未授予「使用情况访问」权限"
        binding.tvNotifStatus.text =
            if (hasNotif) "✓ 已授予通知权限" else "✗ 未授予通知权限"

        binding.btnGrantUsage.visibility = if (hasUsage) View.GONE else View.VISIBLE
        binding.btnGrantNotif.visibility = if (hasNotif) View.GONE else View.VISIBLE

        // 无障碍服务状态：区分“仅启用”与“真正连接运行”
        val accEnabled = MonitorAccessibilityService.isEnabled(this)
        val accRunning = MonitorAccessibilityService.isActuallyRunning(this)
        binding.tvAccStatus.text = when {
            !accEnabled -> "✗ 未开启无障碍服务"
            !accRunning -> "△ 无障碍已开启但未真正运行（点下方按钮重新激活）"
            else -> "✓ 无障碍服务运行中"
        }
        // 无障碍未真正运行时，显示“一键重新激活”按钮
        binding.btnReactivateAcc.visibility =
            if (accEnabled && !accRunning) View.VISIBLE else View.GONE
        // OPPO/vivo/小米等厂商需额外加入后台白名单，检测到厂商即显示引导按钮
        binding.btnOppoGuide.visibility = if (isChineseOem()) View.VISIBLE else View.GONE

        refreshHeartbeatStatus()
    }

    /** 是否为国产厂商 ROM（这些需要额外的后台白名单设置） */
    private fun isChineseOem(): Boolean {
        val brand = (android.os.Build.MANUFACTURER ?: "").lowercase()
        return listOf("oppo", "vivo", "xiaomi", "redmi", "huawei", "honor", "oneplus", "realme")
            .any { brand.contains(it) }
    }

    /** 刷新“检测心跳”指示：根据最近一次实际检测时间判断后台检测是否被冻结 */
    private fun refreshHeartbeatStatus() {
        val last = MonitorAccessibilityService.getLastHeartbeat(this)
        if (last <= 0L) {
            binding.tvHeartbeatStatus.text = "检测心跳：--（尚未检测）"
            return
        }
        val age = System.currentTimeMillis() - last
        val s = (age / 1000L).toString()
        binding.tvHeartbeatStatus.text = when {
            age < 15_000L -> "🟢 检测运行中（上次 ${s} 秒前）"
            age < 70_000L -> "🟡 检测缓慢 / 可能被限频（上次 ${s} 秒前）"
            else -> "🔴 检测被冻结 / 暂停（上次 ${s} 秒前）"
        }
    }

    private fun setUpdatingUi() {
        val hasRules = store.loadRules().isNotEmpty()
        val enabled = MonitorState(this).enabled
        // “开始监控”按钮：有规则且当前未在监控时显示
        binding.btnStart.visibility = if (hasRules && !enabled) View.VISIBLE else View.GONE
        // “停止监控”按钮：当前在监控中时显示
        binding.btnStop.visibility = if (enabled) View.VISIBLE else View.GONE
    }

    private fun hasUsageAccess(): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.LOLLIPOP) return true
        val appOps = getSystemService(APP_OPS_SERVICE) as android.app.AppOpsManager
        val mode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            appOps.unsafeCheckOpNoThrow(
                android.app.AppOpsManager.OPSTR_GET_USAGE_STATS,
                android.os.Process.myUid(), packageName
            )
        } else {
            @Suppress("DEPRECATION")
            appOps.checkOpNoThrow(
                android.app.AppOpsManager.OPSTR_GET_USAGE_STATS,
                android.os.Process.myUid(), packageName
            )
        }
        return mode == android.app.AppOpsManager.MODE_ALLOWED
    }

    private fun hasNotificationPermission(): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return true
        return ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) ==
                PackageManager.PERMISSION_GRANTED
    }

    private fun requestNotificationPermission() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            notifPermLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            refresh()
        }
    }

    private fun promptUsagePermission() {
        AlertDialog.Builder(this)
            .setTitle("需要「使用情况访问」权限")
            .setMessage("该权限用于检测你在各应用中的停留时长。请在系统设置中为「专注提醒」开启该权限：设置 -> 应用 -> 使用权访问。")
            .setPositiveButton("去开启") { _, _ ->
                usagePermLauncher.launch(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS))
            }
            .setNegativeButton("取消", null)
            .show()
    }

    /** 新增规则：滚轮设时长 + 提醒内容 + 重复提醒间隔 */
    private fun showAddRuleDialog(packageName: String, appLabel: String) {
        // 显示当前所选时长的文本框
        val durationField = TextView(this).apply {
            text = "停留时长：点下方按钮设置"
            textSize = 16f
        }
        val btnDuration = Button(this).apply {
            text = "设置停留时长（时:分:秒）"
        }
        val messageInput = EditText(this).apply {
            hint = "提醒内容（如：该休息一下了）"
        }
        // 通知按钮自定义文字（留空 = 不显示该按钮，默认「我知道了」「那我走？」）
        val btn1Label = TextView(this).apply {
            text = "按钮1（确认/停止重复提醒，点击即关闭通知）："
            textSize = 14f
        }
        val ackInput = EditText(this).apply {
            hint = "默认：我知道了"
        }
        val btn2Label = TextView(this).apply {
            text = "按钮2（确认 + 回桌面把目标应用切到后台，留空则不显示）："
            textSize = 14f
        }
        val closeInput = EditText(this).apply {
            hint = "默认：那我走？"
        }
        // 短离开宽限（时:分:秒滚轮）：离开该应用不超过此时长再回来，累计续算不重置。范围 0~60 分钟。
        var pickedGraceMillis = Rule.DEFAULT_SHORT_LEAVE_GRACE_MS
        val graceField = TextView(this).apply {
            text = "短离开宽限：" + RuleAdapter.formatDuration(pickedGraceMillis)
            textSize = 14f
        }
        val btnGrace = Button(this).apply {
            text = "设置短离开宽限（时:分:秒）"
        }
        btnGrace.setOnClickListener {
            showGraceDialog(initialMillis = pickedGraceMillis) { millis ->
                pickedGraceMillis = millis
                graceField.text = "短离开宽限：" + RuleAdapter.formatDuration(millis)
            }
        }
        // 重复提醒间隔
        val intervalField = TextView(this).apply {
            text = "重复提醒：不重复"
            textSize = 16f
        }
        val btnInterval = Button(this).apply {
            text = "设置重复提醒间隔"
        }
        // 保存选中的时长毫秒，未选则为 -1
        var pickedMillis = -1L
        // 重复提醒间隔（0 = 不重复）
        var pickedRepeatMillis = 0L

        btnDuration.setOnClickListener {
            showDurationWheelDialog(
                initialMillis = if (pickedMillis > 0) pickedMillis else 20_000L
            ) { millis ->
                pickedMillis = millis
                durationField.text = "停留时长：" + RuleAdapter.formatDuration(millis)
            }
        }
        btnInterval.setOnClickListener {
            showRepeatIntervalDialog(initialMillis = pickedRepeatMillis) { millis ->
                pickedRepeatMillis = millis
                intervalField.text = "重复提醒：" + formatInterval(millis)
            }
        }

        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(48, 16, 48, 0)
            addView(durationField)
            addView(btnDuration)
            addView(messageInput)
            addView(intervalField)
            addView(btnInterval)
            addView(btn1Label)
            addView(ackInput)
            addView(btn2Label)
            addView(closeInput)
            addView(graceField)
            addView(btnGrace)
        }

        AlertDialog.Builder(this)
            .setTitle("添加对「$appLabel」的提醒")
            .setView(container)
            .setPositiveButton("保存") { _, _ ->
                if (pickedMillis <= 0) {
                    Toast.makeText(this, "请先设置停留时长", Toast.LENGTH_SHORT).show()
                    return@setPositiveButton
                }
                // 校验短离开宽限范围（0~60 分钟）
                val graceMin = pickedGraceMillis / 60_000L
                if (graceMin > Rule.SHORT_LEAVE_GRACE_MAX_MIN) {
                    Toast.makeText(this, "短离开宽限需在 0~60 分钟之间", Toast.LENGTH_SHORT).show()
                    return@setPositiveButton
                }
                store.addRule(
                    Rule(
                        id = store.nextId(),
                        packageName = packageName,
                        appLabel = appLabel,
                        thresholdMillis = pickedMillis,
                        message = messageInput.text.toString().trim(),
                        repeatIntervalMillis = pickedRepeatMillis,
                        ackText = ackInput.text.toString().trim().ifEmpty { null },
                        closeText = closeInput.text.toString().trim().ifEmpty { null },
                        shortLeaveGraceMillis = pickedGraceMillis
                    )
                )
                refresh()
            }
            .setNegativeButton("取消", null)
            .show()
    }

    /** 编辑已有规则：滚轮改时长 + 改提醒内容 + 改重复提醒间隔 */
    private fun showEditRuleDialog(rule: Rule) {
        var pickedMillis = rule.thresholdMillis
        val durationField = TextView(this).apply {
            text = "停留时长：" + RuleAdapter.formatDuration(pickedMillis)
            textSize = 16f
        }
        val btnDuration = Button(this).apply {
            text = "修改停留时长（时:分:秒）"
        }
        val messageInput = EditText(this).apply {
            setText(rule.message)
        }
        // 通知按钮自定义文字（留空 = 不显示该按钮）
        val ackInput = EditText(this).apply {
            setText(rule.ackText ?: "")
            hint = "按钮1文字（如：我知道了）"
        }
        val closeInput = EditText(this).apply {
            setText(rule.closeText ?: "")
            hint = "按钮2文字（如：那我走？），留空则不显示"
        }
        // 短离开宽限（时:分:秒滚轮）：离开该应用不超过此时长再回来，累计续算不重置。范围 0~60 分钟。
        var pickedGraceMillis = rule.shortLeaveGraceMillis
        val graceField = TextView(this).apply {
            text = "短离开宽限：" + RuleAdapter.formatDuration(pickedGraceMillis)
            textSize = 14f
        }
        val btnGrace = Button(this).apply {
            text = "修改短离开宽限（时:分:秒）"
        }
        btnGrace.setOnClickListener {
            showGraceDialog(initialMillis = pickedGraceMillis) { millis ->
                pickedGraceMillis = millis
                graceField.text = "短离开宽限：" + RuleAdapter.formatDuration(millis)
            }
        }
        // 重复提醒间隔
        var pickedRepeatMillis = rule.repeatIntervalMillis
        val intervalField = TextView(this).apply {
            text = "重复提醒：" + formatInterval(pickedRepeatMillis)
            textSize = 16f
        }
        val btnInterval = Button(this).apply {
            text = "修改重复提醒间隔"
        }

        btnDuration.setOnClickListener {
            showDurationWheelDialog(initialMillis = pickedMillis) { millis ->
                pickedMillis = millis
                durationField.text = "停留时长：" + RuleAdapter.formatDuration(millis)
            }
        }
        btnInterval.setOnClickListener {
            showRepeatIntervalDialog(initialMillis = pickedRepeatMillis) { millis ->
                pickedRepeatMillis = millis
                intervalField.text = "重复提醒：" + formatInterval(millis)
            }
        }

        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(48, 16, 48, 0)
            addView(durationField)
            addView(btnDuration)
            addView(messageInput)
            addView(intervalField)
            addView(btnInterval)
            addView(ackInput)
            addView(closeInput)
            addView(graceField)
            addView(btnGrace)
        }

        AlertDialog.Builder(this)
            .setTitle("编辑「${rule.appLabel}」")
            .setView(container)
            .setPositiveButton("保存") { _, _ ->
                if (pickedMillis <= 0) {
                    Toast.makeText(this, "请先设置有效的停留时长", Toast.LENGTH_SHORT).show()
                    return@setPositiveButton
                }
                // 校验短离开宽限范围（0~60 分钟）；超出提示并中止（先于删除，避免误删规则）
                val graceMin = pickedGraceMillis / 60_000L
                if (graceMin > Rule.SHORT_LEAVE_GRACE_MAX_MIN) {
                    Toast.makeText(this, "短离开宽限需在 0~60 分钟之间", Toast.LENGTH_SHORT).show()
                    return@setPositiveButton
                }
                store.removeRule(rule.id)
                store.addRule(
                    rule.copy(
                        thresholdMillis = pickedMillis,
                        message = messageInput.text.toString().trim(),
                        repeatIntervalMillis = pickedRepeatMillis,
                        ackText = ackInput.text.toString().trim().ifEmpty { null },
                        closeText = closeInput.text.toString().trim().ifEmpty { null },
                        shortLeaveGraceMillis = pickedGraceMillis
                    )
                )
                refresh()
            }
            .setNegativeButton("取消", null)
            .show()
    }

    /** 弹出 时/分/秒 三滚轮对话框（系统自带 NumberPicker），选中后通过 onPicked(millis) 回调 */
    private fun showDurationWheelDialog(initialMillis: Long, onPicked: (Long) -> Unit) {
        val binding = DialogSetDurationBinding.inflate(layoutInflater)

        // 初始化 时/分/秒 滚轮
        with(binding.npHour) { minValue = 0; maxValue = 23 }
        with(binding.npMinute) { minValue = 0; maxValue = 59 }
        with(binding.npSecond) { minValue = 0; maxValue = 59 }

        val initTotal = if (initialMillis > 0) initialMillis / 1000L else 0L
        binding.npHour.value = (initTotal / 3600).toInt()
        binding.npMinute.value = ((initTotal % 3600) / 60).toInt()
        binding.npSecond.value = (initTotal % 60).toInt()

        AlertDialog.Builder(this)
            .setTitle("停留时长")
            .setView(binding.root)
            .setPositiveButton("确定") { _, _ ->
                val h = binding.npHour.value.toLong()
                val m = binding.npMinute.value.toLong()
                val s = binding.npSecond.value.toLong()
                val total = (h * 3600 + m * 60 + s) * 1000L
                if (total > 0) onPicked(total)
            }
            .setNegativeButton("取消", null)
            .show()
    }

    /**
     * 弹出“短离开宽限”对话框：与停留时长一致的 时/分/秒 三滚轮。
     * 宽限范围为 0~60 分钟，因此小时滚轮限制为 0~1（1 时 = 60 分钟）。
     * 选中后通过 onPicked(millis) 回调（0 表示任何离开都立即重置）。
     */
    private fun showGraceDialog(initialMillis: Long, onPicked: (Long) -> Unit) {
        val binding = DialogSetDurationBinding.inflate(layoutInflater)

        with(binding.npHour) { minValue = 0; maxValue = 1 }   // 0~1 小时（≤60 分钟）
        with(binding.npMinute) { minValue = 0; maxValue = 59 }
        with(binding.npSecond) { minValue = 0; maxValue = 59 }

        val initTotal = if (initialMillis > 0) initialMillis / 1000L else 0L
        binding.npHour.value = (initTotal / 3600).toInt().coerceIn(0, 1)
        binding.npMinute.value = ((initTotal % 3600) / 60).toInt()
        binding.npSecond.value = (initTotal % 60).toInt()

        AlertDialog.Builder(this)
            .setTitle("短离开宽限")
            .setView(binding.root)
            .setPositiveButton("确定") { _, _ ->
                val h = binding.npHour.value.toLong()
                val m = binding.npMinute.value.toLong()
                val s = binding.npSecond.value.toLong()
                val total = (h * 3600 + m * 60 + s) * 1000L
                // 超出 0~60 分钟则不在本对话框回调有效值（由上层保存时二次校验拦截）
                if (total / 60_000L <= Rule.SHORT_LEAVE_GRACE_MAX_MIN) onPicked(total)
            }
            .setNegativeButton("取消", null)
            .show()
    }

    /**
     * 弹出“重复提醒间隔”对话框：与停留时长一致的 时/分/秒 三滚轮 + “不重复”复选框。
     * 选中后通过 onPicked(intervalMillis) 回调（0 = 不重复）。
     */
    private fun showRepeatIntervalDialog(initialMillis: Long, onPicked: (Long) -> Unit) {
        val binding = DialogSetRepeatIntervalBinding.inflate(layoutInflater)

        with(binding.npHour) { minValue = 0; maxValue = 23 }
        with(binding.npMinute) { minValue = 0; maxValue = 59 }
        with(binding.npSecond) { minValue = 0; maxValue = 59 }

        // 勾选“不重复”时以 0 秒为基准，否则以初始间隔为基准
        if (initialMillis > 0L) {
            val initTotal = initialMillis / 1000L
            binding.npHour.value = (initTotal / 3600).toInt()
            binding.npMinute.value = ((initTotal % 3600) / 60).toInt()
            binding.npSecond.value = (initTotal % 60).toInt()
        }

        binding.cbNoRepeat.setOnCheckedChangeListener { _, checked ->
            if (checked) {
                binding.npHour.value = 0
                binding.npMinute.value = 0
                binding.npSecond.value = 0
            } else if (initialMillis > 0L) {
                val initTotal = initialMillis / 1000L
                binding.npHour.value = (initTotal / 3600).toInt()
                binding.npMinute.value = ((initTotal % 3600) / 60).toInt()
                binding.npSecond.value = (initTotal % 60).toInt()
            }
        }

        AlertDialog.Builder(this)
            .setTitle("重复提醒间隔")
            .setView(binding.root)
            .setPositiveButton("确定") { _, _ ->
                val h = binding.npHour.value.toLong()
                val m = binding.npMinute.value.toLong()
                val s = binding.npSecond.value.toLong()
                val total = (h * 3600 + m * 60 + s) * 1000L
                onPicked(if (binding.cbNoRepeat.isChecked || total <= 0) 0L else total)
            }
            .setNegativeButton("取消", null)
            .show()
    }

    /** 格式化重复提醒间隔为可读文本 */
    private fun formatInterval(intervalMillis: Long): String = when {
        intervalMillis <= 0L -> "不重复"
        else -> "每 " + RuleAdapter.formatDuration(intervalMillis)
    }

    private fun startMonitoring() {
        if (!ensureAllPermissions()) {
            pendingStart = true   // 去授权，返回后自动继续
            return
        }
        pendingStart = false
        MonitorState(this).apply { enabled = true }   // 打开监控开关
        MonitorScheduler.start(this)
        setUpdatingUi()
        Toast.makeText(this, "监控已启动（通过无障碍服务后台检测）", Toast.LENGTH_SHORT).show()
    }

    /**
     * 自动引导用户处理所有缺失的核心权限/无障碍，返回是否已全部就绪。
     * 顺序：通知权限 → 电池不优化 → 使用情况访问 → 无障碍服务。
     */
    private fun ensureAllPermissions(): Boolean {
        // 1. 通知权限（系统自动弹请求框）
        if (!hasNotificationPermission()) {
            requestNotificationPermission()
            return false // 授权后通过 onResume 自动继续
        }
        // 2. 电池不优化（跳官方设置页放行）
        if (!isIgnoringBatteryOptimizations()) {
            promptBatteryOptimization()
            return false
        }
        // 3. 使用情况访问（跳官方设置页）
        if (!hasUsageAccess()) {
            promptUsagePermission()
            return false
        }
        // 4. 无障碍服务（后台检测的稳定载体，需在系统设置开启一次）
        if (!MonitorAccessibilityService.isEnabled(this)) {
            promptAccessibility()
            return false
        }
        return true
    }

    /**
     * 一键重新激活无障碍：由于部分机型上无障碍虽启用但服务未真正拉起，
     * 引导用户到无障碍设置页重新开关一次以触发服务连接。
     */
    private fun promptReactivateAccessibility() {
        AlertDialog.Builder(this)
            .setTitle("重新激活无障碍服务")
            .setMessage("检测到无障碍服务已开启但未真正运行。请进入系统无障碍设置，把「专注提醒」关掉再打开一次，服务就会恢复检测。")
            .setPositiveButton("去设置") { _, _ ->
                startActivity(MonitorScheduler.permissionIntent())
            }
            .setNegativeButton("取消", null)
            .show()
    }

    /**
     * 引导用户在国产厂商 ROM（OPPO/vivo/小米/华为等）开启后台白名单，
     * 否则关闭 USB 调试/Android Studio 后，系统会冻结后台检测导致不累计。
     */
    private fun promptOppoBackgroundGuide() {
        AlertDialog.Builder(this)
            .setTitle("后台运行设置引导")
            .setMessage(
                "关闭 Android Studio / 拔掉 USB 后，系统可能冻结本应用后台检测（表现为：无障碍服务仍“运行中”但累计不再增长）。\n\n" +
                    "请到系统设置完成以下任意项，然后回来观察下方“检测心跳”是否变绿：\n" +
                    "1. 电池 → 后台耗电管理 → 允许（或设为“允许后台运行”）；\n" +
                    "2. 应用管理 → 专注提醒 → 耗电 / 自启动管理 → 允许后台运行、允许自启动；\n" +
                    "3. 手机管家 → 权限隐私 / 应用启动管理 → 手动管理，开启“后台运行”。\n\n" +
                    "完成后本应用将保持后台检测，累计与提醒才可靠。"
            )
            .setPositiveButton("去电池设置") { _, _ ->
                try {
                    startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
                } catch (e: Exception) {
                    Toast.makeText(this, "请手动进入系统设置完成以上选项", Toast.LENGTH_LONG).show()
                }
            }
            .setNegativeButton("知道了", null)
            .show()
    }

    /** 引导用户开启无障碍服务 */
    private fun promptAccessibility() {
        AlertDialog.Builder(this)
            .setTitle("需要开启「无障碍」服务")
            .setMessage("为了让提醒能在后台稳定弹出（不受系统省电限制），请在本应用的「无障碍」服务开关处开启。系统会打开无障碍设置页，找到「专注提醒」并打开。该服务仅读取当前前台应用，不执行任何自动操作。")
            .setPositiveButton("去开启") { _, _ ->
                startActivity(MonitorScheduler.permissionIntent())
            }
            .setNegativeButton("暂不", null)
            .show()
    }

    /** 是否已加入“电池不优化”白名单 */
    private fun isIgnoringBatteryOptimizations(): Boolean {
        val pm = getSystemService(POWER_SERVICE) as android.os.PowerManager
        return pm.isIgnoringBatteryOptimizations(packageName)
    }

    /** 引导用户把本 App 加入“电池不优化”白名单，防止后台检测被系统冻结 */
    private fun promptBatteryOptimization() {
        AlertDialog.Builder(this)
            .setTitle("需要「电池不优化」允许")
            .setMessage("为保证后台持续检测，请允许本应用不受电池优化限制。系统会打开设置页，请在列表中找到「专注提醒」并允许。")
            .setPositiveButton("去开启") { _, _ ->
                try {
                    val intent = Intent(
                        Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
                        android.net.Uri.parse("package:$packageName")
                    )
                    startActivity(intent)
                } catch (e: Exception) {
                    // 部分机型不支持该 intent，退回到电池优化设置页
                    try {
                        startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
                    } catch (e2: Exception) {
                        Toast.makeText(this, "请在系统电池设置中允许本应用后台运行", Toast.LENGTH_LONG).show()
                    }
                }
            }
            .setNegativeButton("暂不", null)
            .show()
    }

    override fun onDestroy() {
        progressHandler.removeCallbacks(progressTicker)
        super.onDestroy()
    }
}
