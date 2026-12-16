package com.example.focusreminder.ai

import com.google.gson.Gson
import com.google.gson.JsonElement
import com.google.gson.JsonObject
import com.google.gson.JsonParser

object AiProposalParser {
    private val gson = Gson()

    fun parseResponse(rawContent: String): AiAssistantResponse {
        val trimmed = rawContent.trim()
        if (trimmed.isEmpty()) {
            return AiAssistantResponse(assistantNote = "没有收到有效回复内容。")
        }

        val jsonText = extractJsonObject(trimmed)
        if (jsonText != null) {
            val parsed = runCatching {
                val root = JsonParser.parseString(jsonText).asJsonObject
                val note = root.firstString("assistant_note", "assistantNote", "note", "reply")
                    ?: trimmed
                val proposals = parseProposals(root.get("proposals"))
                val chips = parseStringList(root.get("follow_up_chips") ?: root.get("followUpChips"))
                val nav = parseNavigation(root.get("navigation"))
                AiAssistantResponse(
                    assistantNote = note.trim(),
                    proposals = proposals,
                    followUpChips = chips,
                    navigation = nav
                )
            }.getOrNull()
            if (parsed != null) return parsed
        }

        return AiAssistantResponse(assistantNote = trimmed)
    }

    private fun extractJsonObject(text: String): String? {
        val fenced = Regex("```(?:json)?\\s*([\\s\\S]*?)```", RegexOption.IGNORE_CASE)
            .find(text)
            ?.groupValues
            ?.getOrNull(1)
            ?.trim()
        val candidate = if (!fenced.isNullOrEmpty() && fenced.startsWith("{")) fenced else text
        val start = candidate.indexOf('{')
        val end = candidate.lastIndexOf('}')
        if (start < 0 || end <= start) return null
        return candidate.substring(start, end + 1)
    }

    private fun parseProposals(elem: JsonElement?): List<AiProposalItem> {
        if (elem == null || !elem.isJsonArray) return emptyList()
        return elem.asJsonArray.mapNotNull { itemElem ->
            if (!itemElem.isJsonObject) return@mapNotNull null
            val obj = itemElem.asJsonObject
            val actionRaw = (obj.firstString("action") ?: "create").trim().lowercase()
            val action = when (actionRaw) {
                "update", "edit", "modify" -> AiProposalAction.UPDATE
                else -> AiProposalAction.CREATE
            }
            val entityRaw = (obj.firstString("entity_type", "entityType", "type") ?: "transaction")
                .trim()
                .lowercase()
            val entityType = when (entityRaw) {
                "transaction", "expense", "income", "bill" -> AiProposalEntityType.TRANSACTION
                "calendar_event", "event", "schedule", "calendar" -> AiProposalEntityType.CALENDAR_EVENT
                "todo", "task" -> AiProposalEntityType.TODO
                "reminder" -> AiProposalEntityType.REMINDER
                "assignment", "homework" -> AiProposalEntityType.ASSIGNMENT
                else -> AiProposalEntityType.TRANSACTION
            }
            val targetId = obj.firstLong("target_id", "targetId", "id")
            if (action == AiProposalAction.UPDATE && (targetId == null || targetId <= 0L)) {
                return@mapNotNull null
            }

            val title = (obj.firstString("title", "name", "summary") ?: "").trim()
            val amount = obj.firstDouble("amount", "price", "value")
            val txType = obj.firstString("tx_type", "txType")?.trim()?.uppercase()
            val categoryName = obj.firstString("category_name", "categoryName", "category")?.trim()
            val accountName = obj.firstString("account_name", "accountName", "account")?.trim()
            val notes = obj.firstString("notes", "note", "remark")?.trim()
            val startMillis = obj.firstLong("start_millis", "startMillis", "startTime")
            val endMillis = obj.firstLong("end_millis", "endMillis", "endTime")
            val isSuggestion = obj.firstBoolean("is_suggestion", "isSuggestion") ?: false
            val beforeSummary = obj.firstString("before_summary", "beforeSummary")?.trim()
            val afterSummary = obj.firstString("after_summary", "afterSummary")?.trim()

            if (action == AiProposalAction.CREATE && title.isEmpty() && notes.isNullOrEmpty() && amount == null) {
                return@mapNotNull null
            }

            AiProposalItem(
                action = action,
                entityType = entityType,
                targetId = targetId,
                title = title,
                amount = amount,
                txType = txType,
                categoryName = categoryName,
                accountName = accountName,
                notes = notes,
                startMillis = startMillis,
                endMillis = endMillis,
                isSuggestion = isSuggestion,
                beforeSummary = beforeSummary,
                afterSummary = afterSummary
            )
        }
    }

    private fun parseStringList(elem: JsonElement?): List<String> {
        if (elem == null || !elem.isJsonArray) return emptyList()
        return elem.asJsonArray.mapNotNull { el ->
            if (el.isJsonPrimitive) {
                val s = runCatching { el.asString }.getOrNull()?.trim().orEmpty()
                if (s.isNotEmpty()) s else null
            } else {
                null
            }
        }.distinct().take(6)
    }

    private fun parseNavigation(elem: JsonElement?): AiNavigationTarget? {
        if (elem == null || !elem.isJsonObject) return null
        val obj = elem.asJsonObject
        val route = obj.firstString("route", "target", "page")?.trim().orEmpty()
        if (!AiPromptBuilder.isAllowedNavigationRoute(route)) return null
        val label = (obj.firstString("label", "title") ?: "").trim()
        return AiNavigationTarget(route = route, label = label)
    }

    private fun JsonObject.firstString(vararg keys: String): String? {
        for (k in keys) {
            val el = get(k) ?: continue
            if (el.isJsonPrimitive) {
                val v = runCatching { el.asString }.getOrNull()
                if (!v.isNullOrBlank()) return v
            }
        }
        return null
    }

    private fun JsonObject.firstLong(vararg keys: String): Long? {
        for (k in keys) {
            val el = get(k) ?: continue
            if (el.isJsonPrimitive) {
                val num = runCatching { el.asLong }.getOrNull()
                if (num != null) return num
                val str = runCatching { el.asString }.getOrNull()?.trim()
                val parsed = str?.toLongOrNull()
                if (parsed != null) return parsed
            }
        }
        return null
    }

    private fun JsonObject.firstDouble(vararg keys: String): Double? {
        for (k in keys) {
            val el = get(k) ?: continue
            if (el.isJsonPrimitive) {
                val num = runCatching { el.asDouble }.getOrNull()
                if (num != null && num.isFinite()) return num
                val str = runCatching { el.asString }.getOrNull()?.trim()
                val parsed = str?.toDoubleOrNull()
                if (parsed != null && parsed.isFinite()) return parsed
            }
        }
        return null
    }

    private fun JsonObject.firstBoolean(vararg keys: String): Boolean? {
        for (k in keys) {
            val el = get(k) ?: continue
            if (el.isJsonPrimitive) {
                val b = runCatching { el.asBoolean }.getOrNull()
                if (b != null) return b
            }
        }
        return null
    }

    fun toJsonDebug(response: AiAssistantResponse): String = gson.toJson(response)
}
