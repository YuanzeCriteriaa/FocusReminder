package com.example.focusreminder.focus.ui

import android.content.Context
import android.content.Intent
import android.app.usage.UsageStatsManager
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.focusreminder.Rule
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
fun RuleEditorDialog(
    initial: Rule?,
    onDismiss: () -> Unit,
    onSave: (Rule) -> Unit
) {
    val context = LocalContext.current
    var packageName by remember { mutableStateOf(initial?.packageName.orEmpty()) }
    var appLabel by remember { mutableStateOf(initial?.appLabel.orEmpty()) }

    val initialThreshold = initial?.thresholdMillis ?: 20_000L
    var thresholdH by remember { mutableStateOf((initialThreshold / 3_600_000L).toString()) }
    var thresholdM by remember { mutableStateOf(((initialThreshold % 3_600_000L) / 60_000L).toString()) }
    var thresholdS by remember { mutableStateOf(((initialThreshold % 60_000L) / 1_000L).toString()) }

    var message by remember { mutableStateOf(initial?.message.orEmpty()) }

    val initialRepeat = initial?.repeatIntervalMillis ?: 0L
    var noRepeat by remember { mutableStateOf(initialRepeat <= 0L) }
    var repeatH by remember { mutableStateOf((initialRepeat / 3_600_000L).toString()) }
    var repeatM by remember { mutableStateOf(((initialRepeat % 3_600_000L) / 60_000L).toString()) }
    var repeatS by remember { mutableStateOf(((initialRepeat % 60_000L) / 1_000L).toString()) }

    var ackText by remember { mutableStateOf(initial?.ackText ?: "我知道了") }
    var closeText by remember { mutableStateOf(initial?.closeText ?: "那我走？") }

    val initialGrace = initial?.shortLeaveGraceMillis ?: Rule.DEFAULT_SHORT_LEAVE_GRACE_MS
    var graceH by remember { mutableStateOf((initialGrace / 3_600_000L).toString()) }
    var graceM by remember { mutableStateOf(((initialGrace % 3_600_000L) / 60_000L).toString()) }
    var graceS by remember { mutableStateOf(((initialGrace % 60_000L) / 1_000L).toString()) }

    var strongMode by remember { mutableStateOf(initial?.strongMode ?: true) }
    var overlayTitle by remember { mutableStateOf(initial?.overlayTitle.orEmpty()) }
    var overlayMessage by remember { mutableStateOf(initial?.overlayMessage.orEmpty()) }
    var overlayLeaveText by remember { mutableStateOf(initial?.overlayLeaveText.orEmpty()) }
    var overlayDelayText by remember { mutableStateOf(initial?.overlayDelayText.orEmpty()) }
    var overlayRestText by remember { mutableStateOf(initial?.overlayRestText.orEmpty()) }

    var error by remember { mutableStateOf<String?>(null) }
    var showAppPicker by remember { mutableStateOf(false) }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier.fillMaxSize(),
            color = MaterialTheme.colorScheme.background
        ) {
            if (showAppPicker) {
                AppPickerContent(
                    onBack = { showAppPicker = false },
                    onSelect = { pkg, label ->
                        packageName = pkg
                        appLabel = label
                        showAppPicker = false
                    }
                )
            } else {
            Column(modifier = Modifier.fillMaxSize().imePadding()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 16.dp, end = 8.dp, top = 8.dp, bottom = 8.dp),
                    verticalAlignment = androidx.compose.ui.Alignment.CenterVertically
                ) {
                    Text(
                        if (initial == null) "新建提醒规则" else "编辑提醒规则",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.weight(1f)
                    )
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Outlined.Close, contentDescription = "关闭")
                    }
                }
                HorizontalDivider()

                Column(
                    modifier = Modifier
                        .weight(1f)
                        .verticalScroll(rememberScrollState())
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    OutlinedTextField(
                        value = if (packageName.isBlank()) "" else "$appLabel\n$packageName",
                        onValueChange = {},
                        readOnly = true,
                        label = { Text("目标应用") },
                        placeholder = { Text("请选择要监控的应用") },
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedButton(
                        onClick = { showAppPicker = true }
                    ) {
                        Text(if (packageName.isBlank()) "选择应用" else "重新选择应用")
                    }

                    Text("停留时长", style = MaterialTheme.typography.titleSmall)
                    TimeFields(
                        h = thresholdH,
                        m = thresholdM,
                        s = thresholdS,
                        onH = { thresholdH = it },
                        onM = { thresholdM = it },
                        onS = { thresholdS = it }
                    )

                    OutlinedTextField(
                        value = message,
                        onValueChange = { message = it },
                        label = { Text("提醒内容（可空）") },
                        placeholder = { Text("该休息一下了") },
                        modifier = Modifier.fillMaxWidth()
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = androidx.compose.ui.Alignment.CenterVertically
                    ) {
                        Text(
                            "不重复提醒",
                            style = MaterialTheme.typography.titleSmall,
                            modifier = Modifier.weight(1f)
                        )
                        Switch(checked = noRepeat, onCheckedChange = { noRepeat = it })
                    }
                    if (!noRepeat) {
                        Text("未确认时的重复间隔", style = MaterialTheme.typography.bodySmall)
                        TimeFields(
                            h = repeatH,
                            m = repeatM,
                            s = repeatS,
                            onH = { repeatH = it },
                            onM = { repeatM = it },
                            onS = { repeatS = it }
                        )
                    }

                    Text("通知按钮文字", style = MaterialTheme.typography.titleSmall)
                    OutlinedTextField(
                        value = ackText,
                        onValueChange = { ackText = it },
                        label = { Text("按钮 1（确认/停止）") },
                        placeholder = { Text("留空则不显示") },
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = closeText,
                        onValueChange = { closeText = it },
                        label = { Text("按钮 2（确认并回桌面）") },
                        placeholder = { Text("留空则不显示") },
                        modifier = Modifier.fillMaxWidth()
                    )

                    Text("短离开宽限", style = MaterialTheme.typography.titleSmall)
                    Text(
                        "离开不超过该时长再回来，累计继续；0–60 分钟",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    TimeFields(
                        h = graceH,
                        m = graceM,
                        s = graceS,
                        onH = { graceH = it },
                        onM = { graceM = it },
                        onS = { graceS = it }
                    )

                    HorizontalDivider()
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = androidx.compose.ui.Alignment.CenterVertically
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text("强拦截", style = MaterialTheme.typography.titleSmall)
                            Text(
                                "达到阈值先通知，宽限后仍在应用则全屏遮罩；关闭后只发通知。",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(
                            checked = strongMode,
                            onCheckedChange = { strongMode = it }
                        )
                    }
                    if (strongMode) {
                        Text(
                            "遮罩配色、倒计时和按钮显隐在「设置 → 强拦截」中统一调整；下面留空则使用全局默认。",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        OutlinedTextField(
                            value = overlayTitle,
                            onValueChange = { overlayTitle = it },
                            label = { Text("遮罩标题（可空）") },
                            placeholder = { Text("休息一下") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        OutlinedTextField(
                            value = overlayMessage,
                            onValueChange = { overlayMessage = it },
                            label = { Text("遮罩正文（可空）") },
                            placeholder = { Text("支持 {app} / {elapsed} 占位符") },
                            modifier = Modifier.fillMaxWidth()
                        )
                        OutlinedTextField(
                            value = overlayLeaveText,
                            onValueChange = { overlayLeaveText = it },
                            label = { Text("离开按钮文字（可空）") },
                            placeholder = { Text("立即离开") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        OutlinedTextField(
                            value = overlayDelayText,
                            onValueChange = { overlayDelayText = it },
                            label = { Text("延后按钮文字（可空）") },
                            placeholder = { Text("再坚持 5 分钟") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        OutlinedTextField(
                            value = overlayRestText,
                            onValueChange = { overlayRestText = it },
                            label = { Text("休息按钮文字（可空）") },
                            placeholder = { Text("我去休息") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }

                    error?.let {
                        Text(
                            it,
                            color = MaterialTheme.colorScheme.error,
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                }

                HorizontalDivider()
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    TextButton(onClick = onDismiss, modifier = Modifier.weight(1f)) {
                        Text("取消")
                    }
                    Button(
                        onClick = {
                            val thresholdMillis = toMillis(thresholdH, thresholdM, thresholdS)
                            val repeatMillis = if (noRepeat) 0L else toMillis(repeatH, repeatM, repeatS)
                            val graceMillis = toMillis(graceH, graceM, graceS)
                            when {
                                packageName.isBlank() -> error = "请先选择目标应用"
                                thresholdMillis <= 0L -> error = "停留时长必须大于 0"
                                graceMillis > Rule.SHORT_LEAVE_GRACE_MAX_MIN * 60_000L ->
                                    error = "短离开宽限需在 0–60 分钟之间"

                                else -> {
                                    onSave(
                                        Rule(
                                            id = initial?.id ?: 0L,
                                            packageName = packageName,
                                            appLabel = appLabel.ifBlank { packageName },
                                            thresholdMillis = thresholdMillis,
                                            message = message.trim(),
                                            repeatIntervalMillis = repeatMillis,
                                            ackText = ackText.trim().ifBlank { null },
                                            closeText = closeText.trim().ifBlank { null },
                                            shortLeaveGraceMillis = graceMillis,
                                            notificationId = initial?.notificationId ?: 0,
                                            enabled = initial?.enabled ?: true,
                                            interventionMode = if (strongMode) {
                                                Rule.MODE_STRONG
                                            } else {
                                                Rule.MODE_NOTIFY
                                            },
                                            overlayTitle = overlayTitle.trim().ifBlank { null },
                                            overlayMessage = overlayMessage.trim().ifBlank { null },
                                            overlayLeaveText = overlayLeaveText.trim().ifBlank { null },
                                            overlayDelayText = overlayDelayText.trim().ifBlank { null },
                                            overlayRestText = overlayRestText.trim().ifBlank { null },
                                            createdAt = initial?.createdAt ?: 0L,
                                            updatedAt = initial?.updatedAt ?: 0L,
                                            syncId = initial?.syncId.orEmpty()
                                        )
                                    )
                                }
                            }
                        },
                        modifier = Modifier.weight(1f)
                    ) {
                        Text("保存")
                    }
                }
            }
            }
        }
    }
}

@Composable
private fun TimeFields(
    h: String,
    m: String,
    s: String,
    onH: (String) -> Unit,
    onM: (String) -> Unit,
    onS: (String) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        NumberField("时", h, onH, Modifier.weight(1f))
        NumberField("分", m, onM, Modifier.weight(1f))
        NumberField("秒", s, onS, Modifier.weight(1f))
    }
}

@Composable
private fun NumberField(
    label: String,
    value: String,
    onChange: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    OutlinedTextField(
        value = value,
        onValueChange = { input ->
            if (input.length <= 3 && input.all { it.isDigit() }) {
                onChange(input)
            }
        },
        label = { Text(label) },
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
        modifier = modifier
    )
}

private fun toMillis(h: String, m: String, s: String): Long {
    val hours = h.toLongOrNull() ?: 0L
    val minutes = m.toLongOrNull() ?: 0L
    val seconds = s.toLongOrNull() ?: 0L
    return (hours * 3600L + minutes * 60L + seconds) * 1000L
}

private data class AppInfo(
    val packageName: String,
    val label: String
)

@Composable
private fun AppPickerContent(
    onBack: () -> Unit,
    onSelect: (String, String) -> Unit
) {
    val context = LocalContext.current
    var apps by remember { mutableStateOf<List<AppInfo>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }

    LaunchedEffect(Unit) {
        apps = withContext(Dispatchers.IO) { loadRecentApps(context) }
        loading = false
    }

    Column(Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 8.dp, end = 8.dp, top = 8.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onBack) {
                Icon(Icons.Outlined.ArrowBack, contentDescription = "返回")
            }
            Text(
                "选择要监控的应用",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.SemiBold
            )
        }
        HorizontalDivider()

        when {
            loading -> Box(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center
            ) {
                CircularProgressIndicator()
            }

            apps.isEmpty() -> Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(24.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    "没有最近使用的应用。请先打开目标应用，或检查「使用情况访问」权限。",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            else -> LazyColumn(Modifier.fillMaxSize()) {
                items(apps, key = { it.packageName }) { app ->
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onSelect(app.packageName, app.label) }
                            .padding(horizontal = 20.dp, vertical = 14.dp)
                    ) {
                        Text(
                            app.label,
                            style = MaterialTheme.typography.titleMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            app.packageName,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    HorizontalDivider()
                }
            }
        }
    }
}

private fun loadRecentApps(context: Context): List<AppInfo> {
    val usm = context.getSystemService(Context.USAGE_STATS_SERVICE) as UsageStatsManager
    val end = System.currentTimeMillis()
    val begin = end - 7L * 24 * 60 * 60 * 1000
    val stats = usm.queryUsageStats(UsageStatsManager.INTERVAL_DAILY, begin, end)
    return stats.asSequence()
        .filter { it.lastTimeUsed > 0L }
        .filter { it.packageName != context.packageName }
        .sortedByDescending { it.lastTimeUsed }
        .distinctBy { it.packageName }
        .map { AppInfo(it.packageName, resolveLabel(context, it.packageName)) }
        .take(30)
        .toList()
}

private fun resolveLabel(context: Context, packageName: String): String {
    val pm = context.packageManager
    try {
        val label = pm.getApplicationLabel(pm.getApplicationInfo(packageName, 0))
        if (label.isNotBlank()) return label.toString()
    } catch (_: Exception) {
    }
    for (category in listOf(Intent.CATEGORY_LAUNCHER, Intent.CATEGORY_HOME)) {
        try {
            val intent = Intent(Intent.ACTION_MAIN).addCategory(category).setPackage(packageName)
            val info = pm.resolveActivity(intent, 0)
            val label = info?.loadLabel(pm)
            if (!label.isNullOrBlank()) return label.toString()
        } catch (_: Exception) {
        }
    }
    return packageName
}
