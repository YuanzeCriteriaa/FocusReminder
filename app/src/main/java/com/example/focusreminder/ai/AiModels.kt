package com.example.focusreminder.ai

import com.google.gson.annotations.SerializedName

enum class AiContextTab(val route: String, val label: String) {
    MONITOR("focus", "监控"),
    FOCUS("focusPlaceholder", "专注"),
    BOOKKEEPING("bookkeeping", "记账"),
    CALENDAR("calendar", "日历"),
    STATS("stats", "统计"),
    SETTINGS("settings", "设置");

    companion object {
        fun fromRoute(route: String?): AiContextTab {
            return entries.firstOrNull { it.route == route } ?: MONITOR
        }
    }
}

/**
 * AI 对话图片识别发送方式（v2.14.0 双模支持）：
 * - VISION：压缩原图经 OpenAI Vision 多模态接口直传（识图精度高）；
 * - LOCAL_OCR：本机 ML Kit 离线识别中文文字后纯文本发送（兼容所有纯文本模型，原图不上传）。
 */
enum class AiImageSendMode(val shortLabel: String, val settingsLabel: String) {
    VISION("上传原图", "视觉模型直传"),
    LOCAL_OCR("本地文字", "本地离线 OCR");

    fun toggled(): AiImageSendMode = if (this == VISION) LOCAL_OCR else VISION

    companion object {
        fun fromRaw(raw: String?): AiImageSendMode {
            if (raw.isNullOrBlank()) return VISION
            return entries.firstOrNull { it.name.equals(raw.trim(), ignoreCase = true) } ?: VISION
        }
    }
}

data class AiEngineConfig(
    val baseUrl: String = "",
    val apiKey: String = "",
    val model: String = "gpt-4o-mini",
    val habitMemory: String = "",
    val imageSendMode: String? = AiImageSendMode.VISION.name
) {
    fun resolvedImageSendMode(): AiImageSendMode = AiImageSendMode.fromRaw(imageSendMode)

    fun normalized(): AiEngineConfig {
        return copy(
            baseUrl = baseUrl.trim().trimEnd('/'),
            apiKey = apiKey.trim(),
            model = model.trim().ifEmpty { "gpt-4o-mini" },
            habitMemory = habitMemory.trim().take(200),
            imageSendMode = resolvedImageSendMode().name
        )
    }

    val isConfigured: Boolean
        get() {
            val n = normalized()
            return n.baseUrl.isNotEmpty() && n.apiKey.isNotEmpty() && n.model.isNotEmpty()
        }
}

data class AiRecentRecordSummary(
    val kind: String,
    val id: Long,
    val title: String,
    val detail: String,
    val timestampMillis: Long
)

data class AiContextSnapshot(
    val activeTab: AiContextTab,
    val generatedAtMillis: Long,
    val recentRecords: List<AiRecentRecordSummary> = emptyList(),
    val bookkeeping7dSummary: String = "",
    val monitor7dSummary: String = "",
    val schedule7dSummary: String = "",
    val focus7dSummary: String = ""
) {
    fun toPromptSummaryBlock(): String {
        val sb = StringBuilder()
        sb.appendLine("当前页面: ${activeTab.label} (${activeTab.route})")
        if (bookkeeping7dSummary.isNotBlank()) sb.appendLine("近7天记账: $bookkeeping7dSummary")
        if (monitor7dSummary.isNotBlank()) sb.appendLine("近7天监控: $monitor7dSummary")
        if (schedule7dSummary.isNotBlank()) sb.appendLine("近7天日程/待办/作业: $schedule7dSummary")
        if (focus7dSummary.isNotBlank()) sb.appendLine("近7天专注: $focus7dSummary")
        if (recentRecords.isNotEmpty()) {
            sb.appendLine("最近${recentRecords.size}条记录(可按 kind + id 精准 update):")
            recentRecords.forEach { rec ->
                sb.appendLine("- [${rec.kind} #${rec.id}] ${rec.title} (${rec.detail})")
            }
        }
        return sb.toString().trim()
    }
}

enum class AiProposalAction {
    @SerializedName("create") CREATE,
    @SerializedName("update") UPDATE
}

enum class AiProposalEntityType {
    @SerializedName("transaction") TRANSACTION,
    @SerializedName("calendar_event") CALENDAR_EVENT,
    @SerializedName("todo") TODO,
    @SerializedName("reminder") REMINDER,
    @SerializedName("assignment") ASSIGNMENT
}

data class AiProposalItem(
    val action: AiProposalAction = AiProposalAction.CREATE,
    val entityType: AiProposalEntityType = AiProposalEntityType.TRANSACTION,
    val targetId: Long? = null,
    val title: String = "",
    val amount: Double? = null,
    val txType: String? = null,
    val categoryName: String? = null,
    val accountName: String? = null,
    val notes: String? = null,
    val startMillis: Long? = null,
    val endMillis: Long? = null,
    val isSuggestion: Boolean = false,
    val beforeSummary: String? = null,
    val afterSummary: String? = null
)

data class AiNavigationTarget(
    val route: String,
    val label: String = ""
)

data class AiAssistantResponse(
    val assistantNote: String = "",
    val proposals: List<AiProposalItem> = emptyList(),
    val followUpChips: List<String> = emptyList(),
    val navigation: AiNavigationTarget? = null
)
