package com.example.focusreminder.ai

import com.google.gson.Gson
import com.google.gson.JsonArray
import com.google.gson.JsonElement
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import com.google.gson.reflect.TypeToken
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.UUID

/**
 * 提案卡片三态（对齐 ai_messages.proposal_status）。
 */
enum class ProposalCardStatus(val dbValue: String) {
    PENDING("PENDING"),
    COMMITTED("COMMITTED"),
    SUPERSEDED("SUPERSEDED");

    companion object {
        fun fromDb(raw: String?): ProposalCardStatus? =
            entries.firstOrNull { it.dbValue.equals(raw, ignoreCase = true) }
    }
}

/**
 * 开放式提案信封（对应 <<<PROPOSALS_JSON>>> 段）。
 * 保持 type 为开放字符串 + 通用字段 + payload，支持未知类型降级与后续模块无痛扩展。
 */
data class ProposalEnvelope(
    val version: Int = 1,
    val cardTitle: String = "待确认操作",
    val proposals: List<ProposalItem> = emptyList()
)

data class ProposalItem(
    val id: String = UUID.randomUUID().toString().take(8),
    val type: String,
    val action: String = ACTION_CREATE,
    val targetId: Long? = null,
    val title: String = "",
    val subtitle: String = "",
    val selected: Boolean = true,
    val isSuggestion: Boolean = false,
    val payload: JsonObject = JsonObject()
) {
    val isUpdate: Boolean
        get() = action.equals(ACTION_UPDATE, ignoreCase = true)

    fun payloadCopy(): JsonObject = payload.deepCopy()

    fun withPayload(mutator: JsonObject.() -> Unit): ProposalItem {
        val next = payload.deepCopy().apply(mutator)
        return copy(payload = next)
    }

    fun payloadString(vararg keys: String): String? = payload.firstString(*keys)
    fun payloadLong(vararg keys: String): Long? = payload.firstLong(*keys)
    fun payloadEpochMillis(zoneId: ZoneId, vararg keys: String): Long? =
        payload.firstEpochMillis(zoneId, *keys)
    fun payloadDouble(vararg keys: String): Double? = payload.firstDouble(*keys)
    fun payloadInt(vararg keys: String): Int? = payload.firstInt(*keys)
    fun payloadBoolean(vararg keys: String): Boolean? = payload.firstBoolean(*keys)

    companion object {
        const val ACTION_CREATE = "create"
        const val ACTION_UPDATE = "update"

        const val TYPE_LEDGER = "ledger"
        const val TYPE_SCHEDULE = "schedule"
        const val TYPE_TODO = "todo"
        const val TYPE_FOCUS_SESSION = "focus_session"
        const val TYPE_FOCUS_CHECKIN_GOAL = "focus_checkin_goal"
        const val TYPE_FOCUS_CHAIN = "focus_chain"
        const val TYPE_FOCUS_PREPARE = "focus_prepare"
    }
}

enum class ProposalWarningSeverity {
    INFO,
    WARNING,
    ERROR
}

/**
 * 13A 本地并行校验产出的行末警示（日程撞车 / 精确闹钟权限缺失 / 未知类型降级等）。
 */
data class ProposalWarning(
    val code: String,
    val message: String,
    val severity: ProposalWarningSeverity = ProposalWarningSeverity.WARNING
) {
    companion object {
        const val CODE_SCHEDULE_CONFLICT = "SCHEDULE_CONFLICT"
        const val CODE_EXACT_ALARM_DENIED = "EXACT_ALARM_DENIED"
        const val CODE_PAST_TIME = "PAST_TIME"
        const val CODE_TIMER_BUSY = "TIMER_BUSY"
        const val CODE_UNKNOWN_TYPE = "UNKNOWN_TYPE"
        const val CODE_INVALID_FIELD = "INVALID_FIELD"
    }
}

data class ProposalValidationResult(
    val proposalId: String,
    val warnings: List<ProposalWarning> = emptyList(),
    val canCommit: Boolean = true
) {
    val hasWarnings: Boolean get() = warnings.isNotEmpty()
}

/**
 * 10A 已写入引用：记录每条落库业务的 ID、路由与目标日期，
 * 以及 update 场景下的修改前快照，支撑「4 秒撤销事务回滚（方案 A）」与「去查看 ›」。
 */
data class CommittedProposalRef(
    val proposalId: String,
    val type: String,
    val action: String,
    val businessId: Long,
    val moduleRoute: String,
    val targetDateIso: String? = null,
    val previousSnapshotJson: String? = null
)

data class ProposalDestination(
    val route: String,
    val dateIso: String? = null,
    val label: String = "去查看"
)

data class CommitProposalsOutcome(
    val messageId: String,
    val committedRefs: List<CommittedProposalRef>,
    val primaryDestination: ProposalDestination?
)

/**
 * 多轮对话请求中的单条消息（v2.14.0 扩展支持多张图片 Base64 Data URI）。
 */
data class AiChatTurn(
    val role: String,
    val content: String,
    val imageBase64DataUris: List<String> = emptyList()
)

/**
 * 12A 后台流式生成完成/失败事件（仅在用户离开当前会话时发射，供主页 5 秒横幅展示）。
 */
data class AiBackgroundCompletionEvent(
    val sessionId: String,
    val sessionTitle: String,
    val isSuccess: Boolean,
    val summary: String,
    val hasPendingProposals: Boolean = false,
    val errorMessage: String? = null,
    val timestampMillis: Long = System.currentTimeMillis()
)

/**
 * 流式分段协议解析终态结果。
 */
data class AiStreamParseResult(
    val displayText: String,
    val envelope: ProposalEnvelope? = null,
    val rawProposalJson: String? = null,
    val parseError: String? = null
)

/**
 * ProposalEnvelope 与 CommittedProposalRef 的序列化/反序列化工具。
 * 兼容 snake_case 与 camelCase，并将模型误放至顶层的业务字段自动收拢进 payload。
 */
object ProposalEnvelopeCodec {
    private val gson = Gson()
    private val committedRefsType = object : TypeToken<List<CommittedProposalRef>>() {}.type

    private val RESERVED_ITEM_KEYS = setOf(
        "id", "proposal_id", "proposalId",
        "type", "entity_type", "entityType",
        "action",
        "target_id", "targetId",
        "title", "name", "summary",
        "subtitle", "description", "detail",
        "selected", "checked",
        "is_suggestion", "isSuggestion",
        "payload"
    )

    fun encodeEnvelope(envelope: ProposalEnvelope): String {
        val root = JsonObject().apply {
            addProperty("version", envelope.version)
            addProperty("card_title", envelope.cardTitle)
            val arr = JsonArray()
            envelope.proposals.forEach { item ->
                arr.add(encodeItem(item))
            }
            add("proposals", arr)
        }
        return gson.toJson(root)
    }

    private fun encodeItem(item: ProposalItem): JsonObject {
        return JsonObject().apply {
            addProperty("id", item.id)
            addProperty("type", item.type)
            addProperty("action", item.action)
            if (item.targetId != null) addProperty("target_id", item.targetId)
            addProperty("title", item.title)
            addProperty("subtitle", item.subtitle)
            addProperty("selected", item.selected)
            addProperty("is_suggestion", item.isSuggestion)
            add("payload", item.payload.deepCopy())
        }
    }

    fun decodeEnvelope(rawJson: String?): ProposalEnvelope? {
        if (rawJson.isNullOrBlank()) return null
        return runCatching {
            val elem = JsonParser.parseString(rawJson.trim())
            if (!elem.isJsonObject) return null
            decodeEnvelopeObject(elem.asJsonObject)
        }.getOrNull()
    }

    internal fun decodeEnvelopeObject(root: JsonObject): ProposalEnvelope? {
        val proposalsElem = root.get("proposals") ?: return null
        if (!proposalsElem.isJsonArray) return null
        val version = root.firstInt("version") ?: 1
        val cardTitle = root.firstString("card_title", "cardTitle", "title") ?: "待确认操作"

        val items = proposalsElem.asJsonArray.mapIndexedNotNull { index, el ->
            if (!el.isJsonObject) return@mapIndexedNotNull null
            decodeItemObject(el.asJsonObject, index)
        }
        return ProposalEnvelope(
            version = version,
            cardTitle = cardTitle.trim().ifEmpty { "待确认操作" },
            proposals = items
        )
    }

    private fun decodeItemObject(obj: JsonObject, index: Int): ProposalItem? {
        val rawType = obj.firstString("type", "entity_type", "entityType")?.trim()?.lowercase()
        if (rawType.isNullOrEmpty()) return null

        val rawAction = (obj.firstString("action") ?: ProposalItem.ACTION_CREATE).trim().lowercase()
        val action = when (rawAction) {
            "update", "edit", "modify" -> ProposalItem.ACTION_UPDATE
            else -> ProposalItem.ACTION_CREATE
        }

        val id = obj.firstString("id", "proposal_id", "proposalId")?.trim()
            ?.takeIf { it.isNotEmpty() }
            ?: "p_${index + 1}"
        val targetId = obj.firstLong("target_id", "targetId")
        val title = (obj.firstString("title", "name", "summary") ?: "").trim()
        val subtitle = (obj.firstString("subtitle", "detail", "description") ?: "").trim()
        val selected = obj.firstBoolean("selected", "checked") ?: true
        val isSuggestion = obj.firstBoolean("is_suggestion", "isSuggestion") ?: false

        val payload = JsonObject()
        val explicitPayload = obj.get("payload")
        if (explicitPayload != null && explicitPayload.isJsonObject) {
            explicitPayload.asJsonObject.entrySet().forEach { (k, v) ->
                payload.add(k, v.deepCopy())
            }
        }
        // 兼容模型把业务字段直接平铺在 proposal 顶层的情况（不覆盖 payload 内已有同名字段）
        obj.entrySet().forEach { (k, v) ->
            if (k !in RESERVED_ITEM_KEYS && !payload.has(k)) {
                payload.add(k, v.deepCopy())
            }
        }

        return ProposalItem(
            id = id,
            type = rawType,
            action = action,
            targetId = targetId,
            title = title,
            subtitle = subtitle,
            selected = selected,
            isSuggestion = isSuggestion,
            payload = payload
        )
    }

    fun encodeCommittedRefs(refs: List<CommittedProposalRef>): String = gson.toJson(refs)

    fun decodeCommittedRefs(rawJson: String?): List<CommittedProposalRef> {
        if (rawJson.isNullOrBlank()) return emptyList()
        return runCatching {
            gson.fromJson<List<CommittedProposalRef>>(rawJson, committedRefsType).orEmpty()
        }.getOrDefault(emptyList())
    }
}

internal fun JsonObject.firstString(vararg keys: String): String? {
    for (k in keys) {
        val el: JsonElement = get(k) ?: continue
        if (el.isJsonPrimitive) {
            val v = runCatching { el.asString }.getOrNull()
            if (!v.isNullOrBlank()) return v
        }
    }
    return null
}

internal fun JsonObject.firstLong(vararg keys: String): Long? {
    for (k in keys) {
        val el: JsonElement = get(k) ?: continue
        if (el.isJsonPrimitive) {
            val prim = el.asJsonPrimitive
            if (prim.isNumber) {
                val num = runCatching { prim.asLong }.getOrNull()
                if (num != null) return num
            }
            val parsed = runCatching { prim.asString.trim().toLongOrNull() }.getOrNull()
            if (parsed != null) return parsed
        }
    }
    return null
}

private val LOCAL_DATETIME_PATTERNS = listOf(
    DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss"),
    DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm"),
    DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ss"),
    DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm"),
    DateTimeFormatter.ofPattern("yyyy/MM/dd HH:mm:ss"),
    DateTimeFormatter.ofPattern("yyyy/MM/dd HH:mm")
)

/**
 * 兼容毫秒时间戳、10 位秒时间戳、ISO-8601 带时区字符串以及本地 `yyyy-MM-dd HH:mm` 字符串。
 */
internal fun JsonObject.firstEpochMillis(zoneId: ZoneId, vararg keys: String): Long? {
    for (k in keys) {
        val el: JsonElement = get(k) ?: continue
        if (!el.isJsonPrimitive) continue
        val prim = el.asJsonPrimitive
        if (prim.isNumber) {
            val num = runCatching { prim.asLong }.getOrNull()
            if (num != null) {
                return if (num in 1_000_000_000L..9_999_999_999L) num * 1000L else num
            }
        }
        val raw = runCatching { prim.asString.trim() }.getOrNull().orEmpty()
        if (raw.isEmpty()) continue
        raw.toLongOrNull()?.let { num ->
            return if (num in 1_000_000_000L..9_999_999_999L) num * 1000L else num
        }
        runCatching { Instant.parse(raw).toEpochMilli() }.getOrNull()?.let { return it }
        runCatching { OffsetDateTime.parse(raw).toInstant().toEpochMilli() }.getOrNull()?.let { return it }
        for (fmt in LOCAL_DATETIME_PATTERNS) {
            runCatching { LocalDateTime.parse(raw, fmt).atZone(zoneId).toInstant().toEpochMilli() }
                .getOrNull()
                ?.let { return it }
        }
        runCatching { LocalDate.parse(raw).atStartOfDay(zoneId).toInstant().toEpochMilli() }
            .getOrNull()
            ?.let { return it }
    }
    return null
}

internal fun JsonObject.firstInt(vararg keys: String): Int? {
    for (k in keys) {
        val el: JsonElement = get(k) ?: continue
        if (el.isJsonPrimitive) {
            val prim = el.asJsonPrimitive
            if (prim.isNumber) {
                val num = runCatching { prim.asInt }.getOrNull()
                if (num != null) return num
            }
            val parsed = runCatching { prim.asString.trim().toIntOrNull() }.getOrNull()
            if (parsed != null) return parsed
        }
    }
    return null
}

internal fun JsonObject.firstDouble(vararg keys: String): Double? {
    for (k in keys) {
        val el: JsonElement = get(k) ?: continue
        if (el.isJsonPrimitive) {
            val prim = el.asJsonPrimitive
            if (prim.isNumber) {
                val num = runCatching { prim.asDouble }.getOrNull()
                if (num != null && num.isFinite()) return num
            }
            val parsed = runCatching { prim.asString.trim().toDoubleOrNull() }.getOrNull()
            if (parsed != null && parsed.isFinite()) return parsed
        }
    }
    return null
}

internal fun JsonObject.firstBoolean(vararg keys: String): Boolean? {
    for (k in keys) {
        val el: JsonElement = get(k) ?: continue
        if (el.isJsonPrimitive) {
            val prim = el.asJsonPrimitive
            if (prim.isBoolean) return prim.asBoolean
            val s = runCatching { prim.asString.trim().lowercase() }.getOrNull()
            if (s == "true") return true
            if (s == "false") return false
        }
    }
    return null
}
