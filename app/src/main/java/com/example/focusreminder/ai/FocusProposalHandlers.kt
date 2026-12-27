package com.example.focusreminder.ai

import com.example.focusreminder.core.database.FocusChainEntity
import com.example.focusreminder.core.database.FocusCheckinGoalEntity
import com.example.focusreminder.core.database.FocusTimerSessionEntity
import com.example.focusreminder.focustimer.data.FocusLinkedItem
import com.example.focusreminder.focustimer.data.FocusTimerConfig
import com.example.focusreminder.focustimer.data.FocusTimerController
import com.example.focusreminder.focustimer.data.FocusTimerLogic
import com.example.focusreminder.focustimer.data.FocusTimerRepository
import com.example.focusreminder.focustimer.data.FocusTimerRuntimeState
import com.example.focusreminder.focustimer.data.PauseKind
import com.example.focusreminder.focustimer.data.TimerMode
import com.example.focusreminder.focustimer.data.TimerPhase
import com.example.focusreminder.focustimer.data.TimerStatus
import com.example.focusreminder.focustimer.data.TimerTrack
import com.example.focusreminder.focustimer.ui.FocusPrepareIntent
import com.example.focusreminder.focustimer.ui.FocusTimerNavigation
import com.example.focusreminder.focustimer.ui.FocusTimerPrefillRequest
import com.google.gson.Gson
import com.google.gson.JsonObject
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

private val FOCUS_RECORD_TIME_FMT = DateTimeFormatter.ofPattern("MM-dd HH:mm", Locale.US)

private val ALLOWED_LINK_TYPES = setOf(
    FocusTimerSessionEntity.LINK_EVENT,
    FocusTimerSessionEntity.LINK_TASK,
    FocusTimerSessionEntity.LINK_TODO,
    FocusTimerSessionEntity.LINK_ASSIGNMENT
)

private fun focusEpochToIsoDate(epochMillis: Long, zoneId: ZoneId): String =
    Instant.ofEpochMilli(epochMillis)
        .atZone(zoneId)
        .toLocalDate()
        .format(DateTimeFormatter.ISO_LOCAL_DATE)

private fun JsonObject.hasAnyKey(vararg keys: String): Boolean = keys.any { has(it) }

internal fun JsonObject.firstLongList(vararg keys: String): List<Long>? {
    for (k in keys) {
        val el = get(k) ?: continue
        if (el.isJsonArray) {
            return el.asJsonArray.mapNotNull { item ->
                if (!item.isJsonPrimitive) null
                else runCatching { item.asLong }.getOrElse {
                    runCatching { item.asString.trim().toLongOrNull() }.getOrNull()
                }
            }.distinct()
        }
        if (el.isJsonPrimitive) {
            val raw = runCatching { el.asString }.getOrNull()?.trim().orEmpty()
            if (raw.isEmpty()) return emptyList()
            return raw.removePrefix("[").removeSuffix("]")
                .split(',')
                .mapNotNull { it.trim().toLongOrNull() }
                .distinct()
        }
    }
    return null
}

internal fun JsonObject.firstStringList(vararg keys: String): List<String>? {
    for (k in keys) {
        val el = get(k) ?: continue
        if (el.isJsonArray) {
            return el.asJsonArray.mapNotNull { item ->
                if (!item.isJsonPrimitive) null
                else runCatching { item.asString.trim() }.getOrNull()?.takeIf { it.isNotEmpty() }
            }.distinct()
        }
        if (el.isJsonPrimitive) {
            val raw = runCatching { el.asString }.getOrNull()?.trim().orEmpty()
            if (raw.isEmpty()) return emptyList()
            return listOf(raw)
        }
    }
    return null
}

private fun resolveGoalIdsFromPayload(
    payload: JsonObject,
    goals: List<FocusCheckinGoalEntity>
): List<Long> {
    val validGoalIds = goals.map { it.id }.toSet()
    val resolved = linkedSetOf<Long>()
    payload.firstLongList("checkinGoalIds", "checkin_goal_ids")?.forEach { id ->
        if (id in validGoalIds) resolved += id
    }
    payload.firstStringList("checkinGoalNames", "checkin_goal_names", "checkinGoalName", "checkin_goal_name")
        ?.forEach { name ->
            goals.firstOrNull { it.name.equals(name, ignoreCase = true) }?.let { resolved += it.id }
        }
    return resolved.toList().sorted()
}

private fun parseTimerMode(raw: String?): TimerMode? {
    val s = raw?.trim()?.uppercase() ?: return null
    return when (s) {
        FocusTimerSessionEntity.MODE_POMODORO, "COUNTDOWN", "番茄钟", "倒计时" -> TimerMode.POMODORO
        FocusTimerSessionEntity.MODE_STOPWATCH, "COUNTUP", "正计时" -> TimerMode.STOPWATCH
        else -> null
    }
}

internal fun parseTimerTrack(raw: String?): TimerTrack? {
    val s = raw?.trim()?.uppercase() ?: return null
    return when (s) {
        "CHAIN", "FOCUS_CHAIN", "专注链" -> TimerTrack.CHAIN
        "FREE", "CHECKIN", "DAILY_CHECKIN", "每日打卡", "打卡" -> TimerTrack.FREE
        else -> null
    }
}

internal fun parsePrepareIntent(raw: String?): FocusPrepareIntent? {
    val s = raw?.trim()?.uppercase() ?: return null
    return when (s) {
        "START_FOCUS", "START", "FOCUS", "FORMAL", "开始专注", "专注" -> FocusPrepareIntent.START_FOCUS
        "SCOUT", "侦查", "侦查任务" -> FocusPrepareIntent.SCOUT
        "RESERVE", "RESERVATION", "BOOK", "预约" -> FocusPrepareIntent.RESERVE
        else -> null
    }
}

private fun parseLinkedItem(payload: JsonObject): FocusLinkedItem? {
    val type = payload.firstString("linkedType", "linked_type")?.trim()?.uppercase()
        ?.takeIf { it in ALLOWED_LINK_TYPES } ?: return null
    val id = payload.firstLong("linkedId", "linked_id")?.takeIf { it > 0L } ?: return null
    val title = payload.firstString("linkedTitle", "linked_title")?.trim()
        ?.takeIf { it.isNotEmpty() } ?: return null
    return FocusLinkedItem(type = type, id = id, title = title)
}

private fun busyReasonFor(runtime: FocusTimerRuntimeState): String? = when {
    runtime.status.isPendingVerdict -> "有待裁决记录，请先处理"
    runtime.status == TimerStatus.RESERVING -> "预约中，暂不能预填"
    runtime.status == TimerStatus.RUNNING || runtime.status == TimerStatus.PAUSED ->
        "计时中，请先结束当前专注"
    runtime.pendingBreakPhase != null -> "待休息，请先开始或跳过休息"
    else -> null
}

// =====================================================================
// 专注模块只读快照构建器（纯逻辑，仅在选中「专注」上下文时注入）
// =====================================================================

object FocusContextSnapshotBuilder {

    const val DEFAULT_RECENT_LIMIT = 8
    const val DEFAULT_MAX_CHARS = 1_500
    private const val MAX_REFLECTION_CHARS = 60

    fun build(
        config: FocusTimerConfig,
        runtime: FocusTimerRuntimeState,
        chains: List<FocusChainEntity>,
        goals: List<FocusCheckinGoalEntity>,
        sessions: List<FocusTimerSessionEntity>,
        nowMillis: Long,
        zoneId: ZoneId = ZoneId.systemDefault(),
        recentLimit: Int = DEFAULT_RECENT_LIMIT,
        maxChars: Int = DEFAULT_MAX_CHARS
    ): String {
        val effConfig = config.effective()
        val today = Instant.ofEpochMilli(nowMillis).atZone(zoneId).toLocalDate()
        val lines = mutableListOf<String>()

        // 1. 实时状态
        val stateText = formatRuntimeStatus(runtime, effConfig, nowMillis)
        lines += "实时状态：$stateText"

        // 2. 今日有效专注汇总
        val completed = sessions.filter { it.status == FocusTimerSessionEntity.STATUS_COMPLETED }
        val completedToday = completed.filter { s ->
            Instant.ofEpochMilli(s.startedAt).atZone(zoneId).toLocalDate() == today
        }
        val todayMinutes = completedToday.sumOf { it.actualDurationMillis } / 60_000L
        lines += "今日有效专注：共 ${todayMinutes} 分钟，${completedToday.size} 次"

        // 3. 专注链（仅展示进行中的活跃链；#N/#A 为只读计数，严禁 AI 修改）
        val goalNameById = goals.associate { it.id to it.name }
        val activeChains = chains.filter { it.isActive }
        if (activeChains.isNotEmpty()) {
            lines += "专注链（#N/#A 为只读计数，严禁修改或清零）："
            activeChains.forEach { chain ->
                val modeLabel = if (TimerMode.fromEntityMode(chain.defaultMode) == TimerMode.POMODORO) {
                    "倒计时 ${chain.defaultDurationMinutes} 分钟"
                } else {
                    "正计时"
                }
                val linkedGoals = FocusTimerLogic.parseGoalIds(chain.checkinGoalIdsJson)
                    .mapNotNull { goalNameById[it] }
                val linkedText = if (linkedGoals.isEmpty()) "不计入" else linkedGoals.joinToString("、")
                val cueText = chain.cue?.trim()?.takeIf { it.isNotEmpty() } ?: "无"
                lines += "- [#${chain.id}] ${chain.name} | 主链 #${chain.mainCount}(最高 ${chain.mainMax}) · 预约链 #${chain.auxCount}(最高 ${chain.auxMax}) | 就位提示：$cueText | 默认：$modeLabel | 计入打卡：$linkedText"
            }
        } else {
            lines += "专注链：暂无进行中的专注链"
        }

        // 4. 每日打卡项
        val progressList = FocusTimerLogic.computeCheckinProgress(goals, sessions, today, zoneId)
        if (progressList.isNotEmpty()) {
            lines += "每日打卡项："
            progressList.forEach { p ->
                val doneMin = p.todayMillis / 60_000L
                val status = if (p.todayCompleted) {
                    "已达标"
                } else {
                    "还差 ${(p.remainingMillis + 59_999L) / 60_000L} 分"
                }
                lines += "- [#${p.goal.id}] ${p.goal.name}：今日 $doneMin/${p.goal.dailyTargetMinutes} 分（$status），连胜 ${p.streakDays} 天"
            }
        } else {
            lines += "每日打卡项：暂无"
        }

        // 5. 最近 N 条已完成记录（含一句话回想）
        val safeLimit = recentLimit.coerceIn(1, 10)
        val recent = completed.sortedByDescending { it.endedAt }.take(safeLimit)
        if (recent.isNotEmpty()) {
            lines += "最近 ${recent.size} 条已完成记录："
            recent.forEach { s ->
                val whenText = Instant.ofEpochMilli(s.startedAt).atZone(zoneId).format(FOCUS_RECORD_TIME_FMT)
                val mins = (s.actualDurationMillis / 60_000L).coerceAtLeast(1L)
                val ref = s.reflection?.replace('\n', ' ')?.trim()?.takeIf { it.isNotEmpty() }
                    ?.let { if (it.length > MAX_REFLECTION_CHARS) it.take(MAX_REFLECTION_CHARS) + "…" else it }
                val refPart = if (ref != null) " | 回想：$ref" else ""
                lines += "- $whenText ${s.displayTitle()}（${mins}分）$refPart"
            }
        } else {
            lines += "最近已完成记录：暂无"
        }

        // 按行安全裁剪，避免超长截断 Prompt 尾段
        val sb = StringBuilder()
        for (line in lines) {
            val needed = if (sb.isEmpty()) line.length else line.length + 1
            if (sb.length + needed > maxChars) {
                if (sb.length + 2 <= maxChars) sb.append("\n…")
                break
            }
            if (sb.isNotEmpty()) sb.append('\n')
            sb.append(line)
        }
        return sb.toString()
    }

    private fun formatRuntimeStatus(
        runtime: FocusTimerRuntimeState,
        config: FocusTimerConfig,
        nowMillis: Long
    ): String {
        val trackLabel = if (runtime.track == TimerTrack.CHAIN) "专注链" else "每日打卡"
        return when {
            runtime.status == TimerStatus.PENDING_MAIN_VERDICT -> "待裁决（主链中断/超时，需用户亲自处理）"
            runtime.status == TimerStatus.PENDING_AUX_VERDICT -> "待裁决（预约链超时/取消，需用户亲自处理）"
            runtime.status == TimerStatus.RESERVING -> {
                val remMin = (FocusTimerLogic.remainingMillis(runtime, nowMillis) + 59_999L) / 60_000L
                "预约中（剩余约 $remMin 分钟，目标：${runtime.displayTitle()}）"
            }
            runtime.status == TimerStatus.RUNNING || runtime.status == TimerStatus.PAUSED -> {
                val kind = when {
                    runtime.isScout -> "侦查"
                    runtime.phase == TimerPhase.SHORT_BREAK -> "短休息"
                    runtime.phase == TimerPhase.LONG_BREAK -> "长休息"
                    else -> trackLabel
                }
                val elapsedMin = FocusTimerLogic.elapsedMillis(runtime, nowMillis) / 60_000L
                val pausePart = if (runtime.status == TimerStatus.PAUSED) {
                    if (runtime.pauseKind == PauseKind.AUTO) " · 已自动暂停" else " · 已手动暂停"
                } else ""
                "${kind}中$pausePart（已进行 $elapsedMin 分钟，目标：${runtime.displayTitle()}）"
            }
            runtime.pendingBreakPhase != null -> {
                val breakLabel = if (runtime.pendingBreakPhase == TimerPhase.LONG_BREAK) "长休息" else "短休息"
                "待休息（刚完成一轮专注，建议$breakLabel）"
            }
            else -> {
                val idleTrack = if (config.lastTrack == TimerTrack.CHAIN) "专注链" else "每日打卡"
                "空闲（当前视图：$idleTrack，侦查时长 ${config.scoutMinutes} 分钟，预约 ${config.reservationMinutes} 分钟）"
            }
        }
    }
}

// =====================================================================
// 1. 补录专注记录 Handler（type = "focus_session"）
// =====================================================================

class FocusSessionProposalHandler(
    private val loadCheckinGoals: suspend () -> List<FocusCheckinGoalEntity>,
    private val insertSession: suspend (FocusTimerSessionEntity) -> Long,
    private val deleteSession: suspend (Long) -> Unit,
    private val clock: () -> Long = { System.currentTimeMillis() },
    private val zoneId: ZoneId = ZoneId.systemDefault()
) : ProposalHandler {

    override val canonicalType: String = ProposalItem.TYPE_FOCUS_SESSION
    override val supportedTypes: Set<String> = setOf("focus_session", "focus_log", "focus_record")

    private fun resolveTimeRange(item: ProposalItem, now: Long): Pair<Long?, Int?> {
        val rawStart = item.payloadEpochMillis(zoneId, "startAt", "start_at", "startMillis", "start_millis")
        val rawEnd = item.payloadEpochMillis(zoneId, "endAt", "end_at", "endMillis", "end_millis")
        val explicitMinutes = item.payloadInt("durationMinutes", "duration_minutes", "minutes")
            ?: item.payloadLong("durationMillis", "duration_millis")?.let { (it / 60_000L).toInt() }

        val durationMinutes = explicitMinutes ?: if (rawStart != null && rawEnd != null && rawEnd > rawStart) {
            ((rawEnd - rawStart) / 60_000L).toInt()
        } else null

        val startAt = when {
            rawStart != null -> rawStart
            rawEnd != null && durationMinutes != null && durationMinutes >= 1 ->
                rawEnd - durationMinutes * 60_000L
            durationMinutes != null && durationMinutes >= 1 ->
                now - durationMinutes * 60_000L
            else -> null
        }
        return startAt to durationMinutes
    }

    override suspend fun validate(item: ProposalItem): ProposalValidationResult {
        val warnings = mutableListOf<ProposalWarning>()
        var canCommit = true

        if (item.isUpdate) {
            warnings += ProposalWarning(
                code = ProposalWarning.CODE_INVALID_FIELD,
                message = "仅支持补录新记录，暂不支持修改",
                severity = ProposalWarningSeverity.ERROR
            )
            return ProposalValidationResult(item.id, warnings, canCommit = false)
        }

        val now = clock()
        val (startAt, durationMinutes) = resolveTimeRange(item, now)
        if (durationMinutes == null || durationMinutes < 1) {
            warnings += ProposalWarning(
                code = ProposalWarning.CODE_INVALID_FIELD,
                message = "专注时长至少为 1 分钟",
                severity = ProposalWarningSeverity.ERROR
            )
            canCommit = false
        } else if (durationMinutes > MAX_MANUAL_MINUTES) {
            warnings += ProposalWarning(
                code = ProposalWarning.CODE_INVALID_FIELD,
                message = "单次补录不超过 $MAX_MANUAL_MINUTES 分钟",
                severity = ProposalWarningSeverity.ERROR
            )
            canCommit = false
        }

        if (startAt == null) {
            warnings += ProposalWarning(
                code = ProposalWarning.CODE_INVALID_FIELD,
                message = "缺少有效的开始时间",
                severity = ProposalWarningSeverity.ERROR
            )
            canCommit = false
        } else if (startAt > now) {
            warnings += ProposalWarning(
                code = ProposalWarning.CODE_INVALID_FIELD,
                message = "开始时间不能晚于当前时间",
                severity = ProposalWarningSeverity.ERROR
            )
            canCommit = false
        }

        return ProposalValidationResult(item.id, warnings, canCommit)
    }

    override suspend fun commit(item: ProposalItem, nowMillis: Long): CommittedProposalRef {
        if (item.isUpdate) {
            throw IllegalArgumentException("暂不支持修改已有专注记录")
        }
        val (startAt, durationMinutes) = resolveTimeRange(item, nowMillis)
        val validMinutes = durationMinutes?.takeIf { it in 1..MAX_MANUAL_MINUTES }
            ?: throw IllegalArgumentException("专注时长需在 1–$MAX_MANUAL_MINUTES 分钟之间")
        val validStart = startAt?.takeIf { it <= nowMillis }
            ?: throw IllegalArgumentException("开始时间不能晚于当前时间")

        val goals = loadCheckinGoals()
        val goalIds = resolveGoalIdsFromPayload(item.payload, goals)
        val label = (item.payloadString("label", "title", "name") ?: item.title)
            .trim().takeIf { it.isNotEmpty() }
        val reflection = item.payloadString("reflection", "note", "notes")
            ?.trim()?.takeIf { it.isNotEmpty() }
        val linked = parseLinkedItem(item.payload)
        val durationMillis = validMinutes * 60_000L

        val entity = FocusTimerSessionEntity(
            chainId = null,
            checkinGoalIdsJson = FocusTimerLogic.encodeGoalIds(goalIds),
            trackType = FocusTimerSessionEntity.TRACK_MANUAL,
            mode = FocusTimerSessionEntity.MODE_MANUAL,
            status = FocusTimerSessionEntity.STATUS_COMPLETED,
            label = label,
            linkedType = linked?.type,
            linkedId = linked?.id,
            linkedTitle = linked?.title,
            chainIndex = null,
            chainBroken = false,
            reflection = reflection,
            plannedDurationMillis = 0L,
            actualDurationMillis = durationMillis,
            startedAt = validStart,
            endedAt = validStart + durationMillis,
            createdAt = nowMillis
        )
        val id = insertSession(entity)
        return CommittedProposalRef(
            proposalId = item.id,
            type = canonicalType,
            action = ProposalItem.ACTION_CREATE,
            businessId = id,
            moduleRoute = AiContextTab.FOCUS.route,
            targetDateIso = focusEpochToIsoDate(validStart, zoneId)
        )
    }

    override suspend fun rollback(ref: CommittedProposalRef) {
        deleteSession(ref.businessId)
    }

    override fun resolveDestination(ref: CommittedProposalRef): ProposalDestination =
        ProposalDestination(route = AiContextTab.FOCUS.route, label = "去查看")

    companion object {
        const val MAX_MANUAL_MINUTES = 1_440

        fun fromRepository(
            repository: FocusTimerRepository,
            zoneId: ZoneId = ZoneId.systemDefault()
        ): FocusSessionProposalHandler = FocusSessionProposalHandler(
            loadCheckinGoals = { repository.loadAllCheckinGoals() },
            insertSession = { entity -> repository.insertSession(entity) },
            deleteSession = { id -> repository.deleteSession(id) },
            zoneId = zoneId
        )
    }
}

// =====================================================================
// 2. 每日打卡项 Handler（type = "focus_checkin_goal"）
// =====================================================================

private data class CheckinGoalRollbackSnapshot(
    val id: Long,
    val name: String,
    val dailyTargetMinutes: Int
)

class FocusCheckinGoalProposalHandler(
    private val loadAllGoals: suspend () -> List<FocusCheckinGoalEntity>,
    private val findGoal: suspend (Long) -> FocusCheckinGoalEntity?,
    private val saveGoal: suspend (FocusCheckinGoalEntity) -> Long,
    private val deleteGoal: suspend (Long) -> Unit
) : ProposalHandler {

    private val gson = Gson()

    override val canonicalType: String = ProposalItem.TYPE_FOCUS_CHECKIN_GOAL
    override val supportedTypes: Set<String> = setOf("focus_checkin_goal", "checkin_goal", "focus_goal")

    override suspend fun validate(item: ProposalItem): ProposalValidationResult {
        val warnings = mutableListOf<ProposalWarning>()
        var canCommit = true

        val hasName = item.payload.hasAnyKey("name", "title")
        val rawName = (item.payloadString("name", "title") ?: if (!item.isUpdate) item.title else null)?.trim()
        val hasTarget = item.payload.hasAnyKey("dailyTargetMinutes", "daily_target_minutes", "targetMinutes", "target_minutes")
        val rawTarget = item.payloadInt("dailyTargetMinutes", "daily_target_minutes", "targetMinutes", "target_minutes")

        if (item.isUpdate) {
            val id = item.targetId
            if (id == null || id <= 0L) {
                warnings += ProposalWarning(
                    code = ProposalWarning.CODE_INVALID_FIELD,
                    message = "缺少要修改的打卡项 ID",
                    severity = ProposalWarningSeverity.ERROR
                )
                canCommit = false
            } else if (findGoal(id) == null) {
                warnings += ProposalWarning(
                    code = ProposalWarning.CODE_INVALID_FIELD,
                    message = "未找到打卡项 #$id，可能已被删除",
                    severity = ProposalWarningSeverity.ERROR
                )
                canCommit = false
            }
            if (hasName && rawName.isNullOrEmpty()) {
                warnings += ProposalWarning(
                    code = ProposalWarning.CODE_INVALID_FIELD,
                    message = "打卡项名称不能为空",
                    severity = ProposalWarningSeverity.ERROR
                )
                canCommit = false
            }
            if (hasTarget && (rawTarget == null || rawTarget !in MIN_TARGET_MINUTES..MAX_TARGET_MINUTES)) {
                warnings += ProposalWarning(
                    code = ProposalWarning.CODE_INVALID_FIELD,
                    message = "每日目标需在 $MIN_TARGET_MINUTES–$MAX_TARGET_MINUTES 分钟之间",
                    severity = ProposalWarningSeverity.ERROR
                )
                canCommit = false
            }
            if (!hasName && !hasTarget) {
                warnings += ProposalWarning(
                    code = ProposalWarning.CODE_INVALID_FIELD,
                    message = "请至少填写名称或每日目标",
                    severity = ProposalWarningSeverity.ERROR
                )
                canCommit = false
            }
        } else {
            if (rawName.isNullOrEmpty()) {
                warnings += ProposalWarning(
                    code = ProposalWarning.CODE_INVALID_FIELD,
                    message = "打卡项名称不能为空",
                    severity = ProposalWarningSeverity.ERROR
                )
                canCommit = false
            }
            if (rawTarget == null || rawTarget !in MIN_TARGET_MINUTES..MAX_TARGET_MINUTES) {
                warnings += ProposalWarning(
                    code = ProposalWarning.CODE_INVALID_FIELD,
                    message = "每日目标需在 $MIN_TARGET_MINUTES–$MAX_TARGET_MINUTES 分钟之间",
                    severity = ProposalWarningSeverity.ERROR
                )
                canCommit = false
            }
        }

        return ProposalValidationResult(item.id, warnings, canCommit)
    }

    override suspend fun commit(item: ProposalItem, nowMillis: Long): CommittedProposalRef {
        return if (item.isUpdate) commitUpdate(item, nowMillis) else commitCreate(item, nowMillis)
    }

    private suspend fun commitCreate(item: ProposalItem, nowMillis: Long): CommittedProposalRef {
        val name = (item.payloadString("name", "title") ?: item.title).trim()
        if (name.isEmpty()) throw IllegalArgumentException("打卡项名称不能为空")
        val target = item.payloadInt("dailyTargetMinutes", "daily_target_minutes", "targetMinutes", "target_minutes")
            ?.takeIf { it in MIN_TARGET_MINUTES..MAX_TARGET_MINUTES }
            ?: throw IllegalArgumentException("每日目标需在 $MIN_TARGET_MINUTES–$MAX_TARGET_MINUTES 分钟之间")

        val order = loadAllGoals().size
        val id = saveGoal(
            FocusCheckinGoalEntity(
                name = name,
                dailyTargetMinutes = target,
                sortOrder = order,
                createdAt = nowMillis,
                updatedAt = nowMillis
            )
        )
        return CommittedProposalRef(
            proposalId = item.id,
            type = canonicalType,
            action = ProposalItem.ACTION_CREATE,
            businessId = id,
            moduleRoute = AiContextTab.FOCUS.route
        )
    }

    private suspend fun commitUpdate(item: ProposalItem, nowMillis: Long): CommittedProposalRef {
        val targetId = item.targetId ?: throw IllegalArgumentException("缺少要修改的打卡项 ID")
        val existing = findGoal(targetId)
            ?: throw IllegalArgumentException("未找到打卡项 #$targetId")

        val snapshot = CheckinGoalRollbackSnapshot(
            id = existing.id,
            name = existing.name,
            dailyTargetMinutes = existing.dailyTargetMinutes
        )

        val newName = if (item.payload.hasAnyKey("name", "title")) {
            item.payloadString("name", "title")?.trim()?.takeIf { it.isNotEmpty() }
                ?: throw IllegalArgumentException("打卡项名称不能为空")
        } else {
            existing.name
        }
        val newTarget = if (item.payload.hasAnyKey("dailyTargetMinutes", "daily_target_minutes", "targetMinutes", "target_minutes")) {
            item.payloadInt("dailyTargetMinutes", "daily_target_minutes", "targetMinutes", "target_minutes")
                ?.takeIf { it in MIN_TARGET_MINUTES..MAX_TARGET_MINUTES }
                ?: throw IllegalArgumentException("每日目标需在 $MIN_TARGET_MINUTES–$MAX_TARGET_MINUTES 分钟之间")
        } else {
            existing.dailyTargetMinutes
        }

        saveGoal(
            existing.copy(
                name = newName,
                dailyTargetMinutes = newTarget,
                updatedAt = nowMillis
            )
        )
        return CommittedProposalRef(
            proposalId = item.id,
            type = canonicalType,
            action = ProposalItem.ACTION_UPDATE,
            businessId = existing.id,
            moduleRoute = AiContextTab.FOCUS.route,
            previousSnapshotJson = gson.toJson(snapshot)
        )
    }

    override suspend fun rollback(ref: CommittedProposalRef) {
        if (ref.action.equals(ProposalItem.ACTION_UPDATE, ignoreCase = true)) {
            val snapJson = ref.previousSnapshotJson
                ?: throw IllegalStateException("缺少打卡项 #${ref.businessId} 的回滚快照")
            val snap = gson.fromJson(snapJson, CheckinGoalRollbackSnapshot::class.java)
            val current = findGoal(snap.id) ?: return
            saveGoal(
                current.copy(
                    name = snap.name,
                    dailyTargetMinutes = snap.dailyTargetMinutes
                )
            )
        } else {
            deleteGoal(ref.businessId)
        }
    }

    override fun resolveDestination(ref: CommittedProposalRef): ProposalDestination =
        ProposalDestination(route = AiContextTab.FOCUS.route, label = "去查看")

    companion object {
        const val MIN_TARGET_MINUTES = 1
        const val MAX_TARGET_MINUTES = 720

        fun fromRepository(repository: FocusTimerRepository): FocusCheckinGoalProposalHandler =
            FocusCheckinGoalProposalHandler(
                loadAllGoals = { repository.loadAllCheckinGoals() },
                findGoal = { id -> repository.findCheckinGoal(id) },
                saveGoal = { goal -> repository.saveCheckinGoal(goal) },
                deleteGoal = { id -> repository.deleteCheckinGoal(id) }
            )
    }
}

// =====================================================================
// 3. 专注链常规设置 Handler（type = "focus_chain"）
// 硬红线：仅改 5 个常规字段；绝不触碰或覆写 mainCount / mainMax / auxCount / auxMax。
// =====================================================================

private data class ChainSettingsRollbackSnapshot(
    val id: Long,
    val name: String,
    val cue: String?,
    val defaultMode: String,
    val defaultDurationMinutes: Int,
    val checkinGoalIdsJson: String?
)

class FocusChainProposalHandler(
    private val findChain: suspend (Long) -> FocusChainEntity?,
    private val loadActiveChain: suspend () -> FocusChainEntity?,
    private val loadAllGoals: suspend () -> List<FocusCheckinGoalEntity>,
    private val saveChain: suspend (FocusChainEntity) -> Long
) : ProposalHandler {

    private val gson = Gson()

    override val canonicalType: String = ProposalItem.TYPE_FOCUS_CHAIN
    override val supportedTypes: Set<String> = setOf("focus_chain", "chain_settings", "focus_chain_settings")

    private val forbiddenCountKeys = arrayOf(
        "mainCount", "main_count", "mainMax", "main_max",
        "auxCount", "aux_count", "auxMax", "aux_max",
        "resetCount", "reset_count", "clearChain", "clear_chain"
    )

    override suspend fun validate(item: ProposalItem): ProposalValidationResult {
        val warnings = mutableListOf<ProposalWarning>()
        var canCommit = true

        if (!item.isUpdate) {
            warnings += ProposalWarning(
                code = ProposalWarning.CODE_INVALID_FIELD,
                message = "仅支持修改专注链常规设置",
                severity = ProposalWarningSeverity.ERROR
            )
            return ProposalValidationResult(item.id, warnings, canCommit = false)
        }

        val targetId = item.targetId
        if (targetId != null && targetId > 0L) {
            val found = findChain(targetId)
            if (found == null) {
                warnings += ProposalWarning(
                    code = ProposalWarning.CODE_INVALID_FIELD,
                    message = "未找到专注链 #$targetId",
                    severity = ProposalWarningSeverity.ERROR
                )
                canCommit = false
            } else if (!found.isActive) {
                warnings += ProposalWarning(
                    code = ProposalWarning.CODE_INVALID_FIELD,
                    message = "仅支持修改进行中的专注链",
                    severity = ProposalWarningSeverity.ERROR
                )
                canCommit = false
            }
        } else if (loadActiveChain() == null) {
            warnings += ProposalWarning(
                code = ProposalWarning.CODE_INVALID_FIELD,
                message = "暂无进行中的专注链，请先在专注页新建",
                severity = ProposalWarningSeverity.ERROR
            )
            canCommit = false
        }

        val payload = item.payload
        val hasName = payload.hasAnyKey("name", "title")
        val hasCue = payload.hasAnyKey("cue")
        val hasMode = payload.hasAnyKey("defaultMode", "default_mode", "mode")
        val hasDuration = payload.hasAnyKey("defaultDurationMinutes", "default_duration_minutes", "durationMinutes", "duration_minutes")
        val hasGoals = payload.hasAnyKey("checkinGoalIds", "checkin_goal_ids", "checkinGoalNames", "checkin_goal_names", "checkinGoalName", "checkin_goal_name")
        val hasAllowed = hasName || hasCue || hasMode || hasDuration || hasGoals
        val hasForbidden = payload.hasAnyKey(*forbiddenCountKeys)

        if (hasForbidden) {
            warnings += ProposalWarning(
                code = ProposalWarning.CODE_INVALID_FIELD,
                message = "主链与预约链计数不可改，已忽略",
                severity = if (hasAllowed) ProposalWarningSeverity.INFO else ProposalWarningSeverity.ERROR
            )
            if (!hasAllowed) canCommit = false
        } else if (!hasAllowed) {
            warnings += ProposalWarning(
                code = ProposalWarning.CODE_INVALID_FIELD,
                message = "未包含可修改的专注链设置项",
                severity = ProposalWarningSeverity.ERROR
            )
            canCommit = false
        }

        if (hasName && payload.firstString("name", "title").isNullOrBlank()) {
            warnings += ProposalWarning(
                code = ProposalWarning.CODE_INVALID_FIELD,
                message = "专注链名称不能为空",
                severity = ProposalWarningSeverity.ERROR
            )
            canCommit = false
        }
        if (hasMode && parseTimerMode(payload.firstString("defaultMode", "default_mode", "mode")) == null) {
            warnings += ProposalWarning(
                code = ProposalWarning.CODE_INVALID_FIELD,
                message = "默认模式仅支持倒计时或正计时",
                severity = ProposalWarningSeverity.ERROR
            )
            canCommit = false
        }
        if (hasDuration) {
            val mins = payload.firstInt("defaultDurationMinutes", "default_duration_minutes", "durationMinutes", "duration_minutes")
            if (mins == null || mins !in MIN_CHAIN_MINUTES..MAX_CHAIN_MINUTES) {
                warnings += ProposalWarning(
                    code = ProposalWarning.CODE_INVALID_FIELD,
                    message = "默认时长需在 $MIN_CHAIN_MINUTES–$MAX_CHAIN_MINUTES 分钟之间",
                    severity = ProposalWarningSeverity.ERROR
                )
                canCommit = false
            }
        }

        return ProposalValidationResult(item.id, warnings, canCommit)
    }

    override suspend fun commit(item: ProposalItem, nowMillis: Long): CommittedProposalRef {
        if (!item.isUpdate) throw IllegalArgumentException("专注链仅支持修改常规设置")

        val existing = item.targetId?.takeIf { it > 0L }?.let { id ->
            val found = findChain(id) ?: throw IllegalArgumentException("未找到专注链 #$id")
            if (!found.isActive) throw IllegalArgumentException("仅支持修改进行中的专注链")
            found
        } ?: loadActiveChain()
            ?: throw IllegalArgumentException("暂无进行中的专注链，请先在专注页新建")

        val payload = item.payload
        val hasName = payload.hasAnyKey("name", "title")
        val hasCue = payload.hasAnyKey("cue")
        val hasMode = payload.hasAnyKey("defaultMode", "default_mode", "mode")
        val hasDuration = payload.hasAnyKey("defaultDurationMinutes", "default_duration_minutes", "durationMinutes", "duration_minutes")
        val hasGoals = payload.hasAnyKey("checkinGoalIds", "checkin_goal_ids", "checkinGoalNames", "checkin_goal_names", "checkinGoalName", "checkin_goal_name")
        if (!hasName && !hasCue && !hasMode && !hasDuration && !hasGoals) {
            throw IllegalArgumentException("未包含可修改的专注链设置项")
        }

        val snapshot = ChainSettingsRollbackSnapshot(
            id = existing.id,
            name = existing.name,
            cue = existing.cue,
            defaultMode = existing.defaultMode,
            defaultDurationMinutes = existing.defaultDurationMinutes,
            checkinGoalIdsJson = existing.checkinGoalIdsJson
        )

        val newName = if (hasName) {
            payload.firstString("name", "title")?.trim()?.takeIf { it.isNotEmpty() }
                ?: throw IllegalArgumentException("专注链名称不能为空")
        } else existing.name

        val newCue = if (hasCue) {
            val el = payload.get("cue")
            if (el == null || el.isJsonNull) null
            else runCatching { el.asString.trim().takeIf { it.isNotEmpty() } }.getOrNull()
        } else existing.cue

        val newMode = if (hasMode) {
            parseTimerMode(payload.firstString("defaultMode", "default_mode", "mode"))?.toEntityMode()
                ?: throw IllegalArgumentException("默认模式仅支持倒计时或正计时")
        } else existing.defaultMode

        val newDuration = if (hasDuration) {
            payload.firstInt("defaultDurationMinutes", "default_duration_minutes", "durationMinutes", "duration_minutes")
                ?.takeIf { it in MIN_CHAIN_MINUTES..MAX_CHAIN_MINUTES }
                ?: throw IllegalArgumentException("默认时长需在 $MIN_CHAIN_MINUTES–$MAX_CHAIN_MINUTES 分钟之间")
        } else existing.defaultDurationMinutes

        val newGoalsJson = if (hasGoals) {
            val goals = loadAllGoals()
            FocusTimerLogic.encodeGoalIds(resolveGoalIdsFromPayload(payload, goals))
        } else existing.checkinGoalIdsJson

        // 严格只更新 5 个允许字段，绝不触碰 mainCount / mainMax / auxCount / auxMax
        saveChain(
            existing.copy(
                name = newName,
                cue = newCue,
                defaultMode = newMode,
                defaultDurationMinutes = newDuration,
                checkinGoalIdsJson = newGoalsJson,
                updatedAt = nowMillis
            )
        )
        return CommittedProposalRef(
            proposalId = item.id,
            type = canonicalType,
            action = ProposalItem.ACTION_UPDATE,
            businessId = existing.id,
            moduleRoute = AiContextTab.FOCUS.route,
            previousSnapshotJson = gson.toJson(snapshot)
        )
    }

    override suspend fun rollback(ref: CommittedProposalRef) {
        val snapJson = ref.previousSnapshotJson
            ?: throw IllegalStateException("缺少专注链 #${ref.businessId} 的回滚快照")
        val snap = gson.fromJson(snapJson, ChainSettingsRollbackSnapshot::class.java)
        // 重新读取数据库最新行，确保回滚窗口期内可能变化的 #N/#A 计数绝不被覆写
        val current = findChain(snap.id) ?: return
        saveChain(
            current.copy(
                name = snap.name,
                cue = snap.cue,
                defaultMode = snap.defaultMode,
                defaultDurationMinutes = snap.defaultDurationMinutes,
                checkinGoalIdsJson = snap.checkinGoalIdsJson
            )
        )
    }

    override fun resolveDestination(ref: CommittedProposalRef): ProposalDestination =
        ProposalDestination(route = AiContextTab.FOCUS.route, label = "去查看")

    companion object {
        const val MIN_CHAIN_MINUTES = 1
        const val MAX_CHAIN_MINUTES = 240

        fun fromRepository(repository: FocusTimerRepository): FocusChainProposalHandler =
            FocusChainProposalHandler(
                findChain = { id -> repository.findChain(id) },
                loadActiveChain = { repository.loadActiveChain() },
                loadAllGoals = { repository.loadAllCheckinGoals() },
                saveChain = { chain -> repository.saveChain(chain) }
            )
    }
}

// =====================================================================
// 4. 准备专注 Handler（type = "focus_prepare"，方案 B：预填跳转，不自动开表）
// =====================================================================

class FocusPrepareProposalHandler(
    private val loadRuntime: () -> FocusTimerRuntimeState,
    private val loadAllGoals: suspend () -> List<FocusCheckinGoalEntity>,
    private val dispatchPrefill: (FocusTimerPrefillRequest) -> Unit,
    private val clearPrefill: () -> Unit
) : ProposalHandler {

    override val canonicalType: String = ProposalItem.TYPE_FOCUS_PREPARE
    override val supportedTypes: Set<String> = setOf("focus_prepare", "prepare_focus", "focus_start", "start_focus")

    override suspend fun validate(item: ProposalItem): ProposalValidationResult {
        val warnings = mutableListOf<ProposalWarning>()
        var canCommit = true

        val busyReason = busyReasonFor(loadRuntime())
        if (busyReason != null) {
            warnings += ProposalWarning(
                code = ProposalWarning.CODE_TIMER_BUSY,
                message = busyReason,
                severity = ProposalWarningSeverity.ERROR
            )
            canCommit = false
        }

        val payload = item.payload
        val intent = parsePrepareIntent(payload.firstString("intent", "actionType", "action_type"))
            ?: FocusPrepareIntent.START_FOCUS
        val rawTrack = parseTimerTrack(payload.firstString("track"))
        val effectiveTrack = if (intent == FocusPrepareIntent.RESERVE) TimerTrack.CHAIN else rawTrack

        val rawDuration = payload.firstInt("durationMinutes", "duration_minutes", "focusMinutes", "focus_minutes")
        if (rawDuration != null && rawDuration !in 1..240) {
            warnings += ProposalWarning(
                code = ProposalWarning.CODE_INVALID_FIELD,
                message = "专注时长需在 1–240 分钟之间",
                severity = ProposalWarningSeverity.ERROR
            )
            canCommit = false
        }

        if (effectiveTrack == TimerTrack.CHAIN && intent == FocusPrepareIntent.START_FOCUS &&
            (rawDuration != null || payload.hasAnyKey("mode", "freeMode", "free_mode"))
        ) {
            warnings += ProposalWarning(
                code = ProposalWarning.CODE_INVALID_FIELD,
                message = "不覆盖专注链默认设置，如需调整请改专注链设置",
                severity = ProposalWarningSeverity.INFO
            )
        }

        return ProposalValidationResult(item.id, warnings, canCommit)
    }

    override suspend fun commit(item: ProposalItem, nowMillis: Long): CommittedProposalRef {
        val busyReason = busyReasonFor(loadRuntime())
        if (busyReason != null) {
            throw IllegalStateException(busyReason)
        }

        val payload = item.payload
        val intent = parsePrepareIntent(payload.firstString("intent", "actionType", "action_type"))
            ?: FocusPrepareIntent.START_FOCUS
        val rawTrack = parseTimerTrack(payload.firstString("track"))
        val track = if (intent == FocusPrepareIntent.RESERVE) TimerTrack.CHAIN else rawTrack

        val goals = loadAllGoals()
        val goalIds = resolveGoalIdsFromPayload(payload, goals)
        val singleGoalId = payload.firstLong("checkinGoalId", "checkin_goal_id")
            ?.takeIf { id -> goals.any { it.id == id } }
            ?: goalIds.firstOrNull()
        val freeNoCheckin = payload.firstBoolean("freeNoCheckin", "free_no_checkin")
        val freeMode = parseTimerMode(payload.firstString("mode", "freeMode", "free_mode"))
        val focusMinutes = payload.firstInt("durationMinutes", "duration_minutes", "focusMinutes", "focus_minutes")
            ?.coerceIn(1, 240)
        val label = (payload.firstString("label", "title", "name") ?: item.title)
            .trim().takeIf { it.isNotEmpty() }
        val linkedItem = parseLinkedItem(payload)

        dispatchPrefill(
            FocusTimerPrefillRequest(
                track = track,
                intent = intent,
                checkinGoalId = singleGoalId,
                freeNoCheckin = freeNoCheckin,
                freeMode = if (track == TimerTrack.CHAIN) null else freeMode,
                focusMinutes = if (track == TimerTrack.CHAIN) null else focusMinutes,
                label = label,
                linkedItem = linkedItem
            )
        )

        return CommittedProposalRef(
            proposalId = item.id,
            type = canonicalType,
            action = ProposalItem.ACTION_CREATE,
            businessId = 0L,
            moduleRoute = AiContextTab.FOCUS.route
        )
    }

    override suspend fun rollback(ref: CommittedProposalRef) {
        // 仅清空未消费的预填草稿，不触碰任何数据库记录
        clearPrefill()
    }

    override fun resolveDestination(ref: CommittedProposalRef): ProposalDestination =
        ProposalDestination(route = AiContextTab.FOCUS.route, label = "去查看")

    companion object {
        fun fromController(
            controller: FocusTimerController,
            repository: FocusTimerRepository
        ): FocusPrepareProposalHandler = FocusPrepareProposalHandler(
            loadRuntime = { controller.runtime.value },
            loadAllGoals = { repository.loadAllCheckinGoals() },
            dispatchPrefill = { req -> FocusTimerNavigation.requestPrefill(req) },
            clearPrefill = { FocusTimerNavigation.consume() }
        )
    }
}
