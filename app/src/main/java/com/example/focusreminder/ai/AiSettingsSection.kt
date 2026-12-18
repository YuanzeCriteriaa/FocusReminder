package com.example.focusreminder.ai

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun AiSettingsSectionContent() {
    val context = LocalContext.current
    val store = remember(context) { AiConfigStore(context) }
    val scope = rememberCoroutineScope()

    val initial = remember { store.loadConfig() }
    var baseUrl by remember { mutableStateOf(initial.baseUrl) }
    var apiKey by remember { mutableStateOf(initial.apiKey) }
    var showKey by remember { mutableStateOf(false) }
    var model by remember { mutableStateOf(initial.model) }
    var habitMemory by remember { mutableStateOf(initial.habitMemory) }
    var imageSendMode by remember { mutableStateOf(initial.resolvedImageSendMode()) }
    var testing by remember { mutableStateOf(false) }
    var statusText by remember { mutableStateOf<String?>(null) }

    fun persistCurrent() {
        val saved = store.saveConfig(
            AiEngineConfig(
                baseUrl = baseUrl,
                apiKey = apiKey,
                model = model,
                habitMemory = habitMemory,
                imageSendMode = imageSendMode.name
            )
        )
        baseUrl = saved.baseUrl
        apiKey = saved.apiKey
        model = saved.model
        habitMemory = saved.habitMemory
        imageSendMode = saved.resolvedImageSendMode()
    }

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Text(
            text = "兼容 OpenAI Chat Completions 接口；仅在主动打开弹窗时发起请求，不自动后台上传。",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )

        OutlinedTextField(
            value = baseUrl,
            onValueChange = {
                baseUrl = it
                persistCurrent()
            },
            label = { Text("接口地址（Base URL）") },
            placeholder = { Text("https://api.openai.com/v1") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )

        OutlinedTextField(
            value = apiKey,
            onValueChange = {
                apiKey = it
                persistCurrent()
            },
            label = { Text("API Key") },
            singleLine = true,
            visualTransformation = if (showKey) VisualTransformation.None else PasswordVisualTransformation(),
            trailingIcon = {
                androidx.compose.material3.TextButton(onClick = { showKey = !showKey }) {
                    Text(if (showKey) "隐藏" else "显示")
                }
            },
            modifier = Modifier.fillMaxWidth()
        )

        OutlinedTextField(
            value = model,
            onValueChange = {
                model = it
                persistCurrent()
            },
            label = { Text("模型名称（Model）") },
            placeholder = { Text("gpt-4o-mini") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )

        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                text = "默认识图方式",
                style = MaterialTheme.typography.labelLarge
            )
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                AiImageSendMode.entries.forEach { mode ->
                    FilterChip(
                        selected = imageSendMode == mode,
                        onClick = {
                            imageSendMode = mode
                            persistCurrent()
                        },
                        label = { Text(mode.settingsLabel) }
                    )
                }
            }
            Text(
                text = "视觉直传识图更准；纯文本模型可切本地离线 OCR，对话内可切换。",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        OutlinedTextField(
            value = habitMemory,
            onValueChange = { raw ->
                val clipped = raw.take(AiPromptBuilder.MAX_HABIT_MEMORY_CHARS)
                habitMemory = clipped
                persistCurrent()
            },
            label = { Text("个人习惯备注（最多 200 字）") },
            placeholder = { Text("例如：AA 账单按折半算；瑞幸归饮品；晚上 10 点半后少排高强度任务") },
            minLines = 2,
            maxLines = 4,
            supportingText = {
                Text("${habitMemory.length} / ${AiPromptBuilder.MAX_HABIT_MEMORY_CHARS}")
            },
            modifier = Modifier.fillMaxWidth()
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            OutlinedButton(
                enabled = !testing,
                onClick = {
                    persistCurrent()
                    testing = true
                    statusText = null
                    scope.launch {
                        val snapshotCfg = store.loadConfig()
                        val res = withContext(Dispatchers.IO) {
                            OpenAiCompatibleClient().testConnection(snapshotCfg)
                        }
                        testing = false
                        statusText = res.fold(
                            onSuccess = { ok -> ok },
                            onFailure = { err -> err.message ?: "连接测试失败" }
                        )
                    }
                }
            ) {
                if (testing) {
                    CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                    Spacer(Modifier.width(6.dp))
                }
                Text("测试连通性")
            }

            Spacer(Modifier.width(12.dp))

            Button(
                enabled = !testing,
                onClick = {
                    persistCurrent()
                    statusText = "已保存"
                }
            ) {
                Text("保存")
            }
        }

        statusText?.let { msg ->
            Spacer(Modifier.height(2.dp))
            Text(
                text = msg,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.primary
            )
        }
    }
}
