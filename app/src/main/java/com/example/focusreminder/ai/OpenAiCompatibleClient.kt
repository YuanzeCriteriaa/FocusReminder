package com.example.focusreminder.ai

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
}
