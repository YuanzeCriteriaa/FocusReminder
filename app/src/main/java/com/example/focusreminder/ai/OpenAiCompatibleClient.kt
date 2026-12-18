package com.example.focusreminder.ai

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.util.concurrent.TimeUnit

class OpenAiCompatibleClient(
    private val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(45, TimeUnit.SECONDS)
        .writeTimeout(30, TimeUnit.SECONDS)
        .build()
) {
    private val streamClient: OkHttpClient by lazy {
        client.newBuilder()
            .readTimeout(120, TimeUnit.SECONDS)
            .build()
    }
    private val jsonMediaType = "application/json; charset=utf-8".toMediaType()

    fun buildChatCompletionsUrl(baseUrl: String): String {
        val clean = baseUrl.trim().trimEnd('/')
        return if (clean.endsWith("/chat/completions")) clean else "$clean/chat/completions"
    }

    fun testConnection(config: AiEngineConfig): Result<String> {
        val normalized = config.normalized()
        if (normalized.baseUrl.isEmpty()) return Result.failure(IllegalArgumentException("请先填写 Base URL"))
        if (normalized.apiKey.isEmpty()) return Result.failure(IllegalArgumentException("请先填写 API Key"))
        if (normalized.model.isEmpty()) return Result.failure(IllegalArgumentException("请先填写 Model"))

        val payload = JSONObject().apply {
            put("model", normalized.model)
            put("max_tokens", 16)
            put("messages", JSONArray().apply {
                put(JSONObject().apply {
                    put("role", "user")
                    put("content", "ping")
                })
            })
        }

        val request = Request.Builder()
            .url(buildChatCompletionsUrl(normalized.baseUrl))
            .addHeader("Authorization", "Bearer ${normalized.apiKey}")
            .addHeader("Content-Type", "application/json")
            .post(payload.toString().toRequestBody(jsonMediaType))
            .build()

        return runCatching {
            client.newCall(request).execute().use { response ->
                val bodyStr = response.body?.string().orEmpty()
                if (!response.isSuccessful) {
                    throw IOException("HTTP ${response.code}: ${bodyStr.take(180)}")
                }
                "连接成功（${normalized.model}）"
            }
        }
    }

    fun chat(
        config: AiEngineConfig,
        systemPrompt: String,
        userMessage: String,
        imageBase64DataUri: String? = null
    ): Result<AiAssistantResponse> {
        val normalized = config.normalized()
        if (!normalized.isConfigured) {
            return Result.failure(IllegalStateException("请先在设置中配置 Base URL、API Key 与 Model"))
        }

        val userContent: Any = if (!imageBase64DataUri.isNullOrBlank()) {
            JSONArray().apply {
                put(JSONObject().apply {
                    put("type", "text")
                    put("text", userMessage)
                })
                put(JSONObject().apply {
                    put("type", "image_url")
                    put("image_url", JSONObject().apply {
                        put("url", imageBase64DataUri)
                    })
                })
            }
        } else {
            userMessage
        }

        val payload = JSONObject().apply {
            put("model", normalized.model)
            put("messages", JSONArray().apply {
                put(JSONObject().apply {
                    put("role", "system")
                    put("content", systemPrompt)
                })
                put(JSONObject().apply {
                    put("role", "user")
                    put("content", userContent)
                })
            })
        }

        val request = Request.Builder()
            .url(buildChatCompletionsUrl(normalized.baseUrl))
            .addHeader("Authorization", "Bearer ${normalized.apiKey}")
            .addHeader("Content-Type", "application/json")
            .post(payload.toString().toRequestBody(jsonMediaType))
            .build()

        return runCatching {
            client.newCall(request).execute().use { response ->
                val bodyStr = response.body?.string().orEmpty()
                if (!response.isSuccessful) {
                    throw IOException("请求失败 HTTP ${response.code}: ${bodyStr.take(240)}")
                }
                val content = extractAssistantContent(bodyStr)
                AiProposalParser.parseResponse(content)
            }
        }
    }

    private fun extractAssistantContent(responseBody: String): String {
        val root = JSONObject(responseBody)
        val choices = root.optJSONArray("choices") ?: return responseBody
        if (choices.length() == 0) return responseBody
        val first = choices.optJSONObject(0) ?: return responseBody
        val message = first.optJSONObject("message")
        val content = message?.opt("content")
        if (content is String && content.isNotBlank()) return content
        if (content is JSONArray) {
            val sb = StringBuilder()
            for (i in 0 until content.length()) {
                val part = content.optJSONObject(i)
                val txt = part?.optString("text").orEmpty()
                if (txt.isNotEmpty()) sb.append(txt)
            }
            if (sb.isNotEmpty()) return sb.toString()
        }
        return first.optString("text").ifBlank { responseBody }
    }

    /**
     * 多轮对话流式请求（SSE `stream = true`）。
     * - 协程取消时会主动取消底层 OkHttp Call，支撑 5A 停止按钮与会话删除；
     * - 兼容某些代理忽略 `stream=true` 直接返回普通 JSON 响应的降级情况；
     * - 每次收到文本 delta 回调 [onDelta]，完整返回拼接后的原始响应文本。
     */
    suspend fun streamChat(
        config: AiEngineConfig,
        systemPrompt: String,
        turns: List<AiChatTurn>,
        onDelta: suspend (String) -> Unit
    ): Result<String> = withContext(Dispatchers.IO) {
        val normalized = config.normalized()
        if (!normalized.isConfigured) {
            return@withContext Result.failure(
                IllegalStateException("请先在设置中配置 Base URL、API Key 与 Model")
            )
        }

        val messages = JSONArray().apply {
            if (systemPrompt.isNotBlank()) {
                put(JSONObject().apply {
                    put("role", "system")
                    put("content", systemPrompt)
                })
            }
            turns.forEach { turn ->
                val validImages = turn.imageBase64DataUris.filter { it.isNotBlank() }
                val msgContent: Any = if (validImages.isNotEmpty()) {
                    JSONArray().apply {
                        put(JSONObject().apply {
                            put("type", "text")
                            put("text", turn.content)
                        })
                        validImages.forEach { dataUri ->
                            put(JSONObject().apply {
                                put("type", "image_url")
                                put("image_url", JSONObject().apply {
                                    put("url", dataUri)
                                })
                            })
                        }
                    }
                } else {
                    turn.content
                }
                put(JSONObject().apply {
                    put("role", turn.role)
                    put("content", msgContent)
                })
            }
        }

        val payload = JSONObject().apply {
            put("model", normalized.model)
            put("stream", true)
            put("messages", messages)
        }

        val request = Request.Builder()
            .url(buildChatCompletionsUrl(normalized.baseUrl))
            .addHeader("Authorization", "Bearer ${normalized.apiKey}")
            .addHeader("Content-Type", "application/json")
            .addHeader("Accept", "text/event-stream")
            .post(payload.toString().toRequestBody(jsonMediaType))
            .build()

        val call = streamClient.newCall(request)
        val job = currentCoroutineContext()[kotlinx.coroutines.Job]
        val cancelHandle = job?.invokeOnCompletion { cause ->
            if (cause != null) {
                call.cancel()
            }
        }

        try {
            val fullText = StringBuilder()
            call.execute().use { response ->
                if (!response.isSuccessful) {
                    val errBody = response.body?.string().orEmpty()
                    throw IOException("请求失败 HTTP ${response.code}: ${errBody.take(240)}")
                }
                val contentType = response.header("Content-Type").orEmpty().lowercase()
                val body = response.body ?: throw IOException("响应体为空")

                if (contentType.contains("application/json")) {
                    // 代理未启用 SSE，降级一次性读取 JSON
                    val raw = body.string()
                    val text = extractAssistantContent(raw)
                    if (text.isNotEmpty()) {
                        fullText.append(text)
                        onDelta(text)
                    }
                } else {
                    val reader = body.charStream().buffered()
                    val fallbackBuffer = StringBuilder()
                    var sawSseLine = false
                    while (true) {
                        currentCoroutineContext().ensureActive()
                        val line = reader.readLine() ?: break
                        val trimmed = line.trim()
                        if (trimmed.isEmpty() || trimmed.startsWith(":")) continue

                        if (trimmed.startsWith("data:")) {
                            sawSseLine = true
                            val data = trimmed.removePrefix("data:").trim()
                            if (data == "[DONE]") break
                            val delta = extractStreamDelta(data)
                            if (!delta.isNullOrEmpty()) {
                                fullText.append(delta)
                                onDelta(delta)
                            }
                        } else if (!sawSseLine) {
                            fallbackBuffer.append(line).append('\n')
                        }
                    }

                    if (!sawSseLine && fallbackBuffer.isNotEmpty()) {
                        val fallbackText = runCatching {
                            extractAssistantContent(fallbackBuffer.toString().trim())
                        }.getOrDefault(fallbackBuffer.toString().trim())
                        if (fallbackText.isNotEmpty()) {
                            fullText.append(fallbackText)
                            onDelta(fallbackText)
                        }
                    }
                }
            }
            Result.success(fullText.toString())
        } catch (e: CancellationException) {
            call.cancel()
            throw e
        } catch (e: Exception) {
            if (call.isCanceled()) {
                throw CancellationException("请求已取消", e)
            }
            Result.failure(e)
        } finally {
            cancelHandle?.dispose()
        }
    }

    internal fun extractStreamDelta(dataJson: String): String? {
        return runCatching {
            val root = JSONObject(dataJson)
            val choices = root.optJSONArray("choices") ?: return null
            if (choices.length() == 0) return null
            val first = choices.optJSONObject(0) ?: return null
            val delta = first.optJSONObject("delta")
            if (delta != null) {
                val content = delta.opt("content")
                if (content is String && content.isNotEmpty()) return content
                if (content is JSONArray) {
                    val sb = StringBuilder()
                    for (i in 0 until content.length()) {
                        val part = content.optJSONObject(i)
                        val txt = part?.optString("text").orEmpty()
                        if (txt.isNotEmpty()) sb.append(txt)
                    }
                    if (sb.isNotEmpty()) return sb.toString()
                }
            }
            val message = first.optJSONObject("message")
            val msgContent = message?.opt("content")
            if (msgContent is String && msgContent.isNotEmpty()) return msgContent
            null
        }.getOrNull()
    }
}
