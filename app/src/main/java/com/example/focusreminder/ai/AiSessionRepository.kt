package com.example.focusreminder.ai

import com.example.focusreminder.core.database.AiMessageDao
import com.example.focusreminder.core.database.AiMessageEntity
import com.example.focusreminder.core.database.AiSessionDao
import com.example.focusreminder.core.database.AiSessionEntity
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * 实时流式生成中的轻量态（供 UI 零延迟展示打字机正文与「正在整理提案…」提示）。
 */
data class AiStreamingUiOverlay(
    val sessionId: String,
    val messageId: String,
    val displayText: String,
    val isReceivingProposals: Boolean
)

/**
 * 构建单次多轮对话所需上下文（本地统计快照 + 账户/分类词表）。
 */
data class AiPromptContextBundle(
    val snapshot: AiContextSnapshot?,
    val accountNames: List<String> = emptyList(),
    val categoryNames: List<String> = emptyList()
)

/**
 * 应用级 AI 会话仓库（单实例，托管在 AppContainer.appScope）：
 * - 6B：空会话不入库，仅发送首条消息时才落库 ai_sessions；
 * - 7A：流式生成在 applicationScope 后台运行，用户退出对话页不掐断并自动落库；
 * - 5A：支持主动停止生成（取消 OkHttp 请求并保留已生成正文，标为 CANCELLED）；
 * - 9A：同会话后续追改产出新提案卡片时，自动把旧 PENDING 卡片置为 SUPERSEDED；
 * - 4A：单行弹窗微调即时回写 proposals_json；批量事务写入后整卡置 COMMITTED；
 * - 10A：方案 A 按业务 ID 事务回滚，解锁卡片回退至 PENDING 并清空 committed_refs_json；
 * - 11A：支持原地更新会话关联模块与参考日期；
 * - 12A：用户不在当前会话页时，流式完成或失败自动发射后台横幅事件；
 * - 13A：转发 ProposalRegistry 本地并行校验；
 * - 启动自愈：应用重启时清理进程被杀遗留的僵尸 STREAMING 状态。
 */
class AiSessionRepository(
    private val sessionDao: AiSessionDao,
    private val messageDao: AiMessageDao,
    private val proposalRegistry: ProposalRegistry,
    private val applicationScope: CoroutineScope,
    private val loadConfig: () -> AiEngineConfig,
    private val buildContextBundle: suspend (AiContextTab?, Long) -> AiPromptContextBundle,
    private val streamChatExecutor: suspend (
        config: AiEngineConfig,
        systemPrompt: String,
        turns: List<AiChatTurn>,
        onDelta: suspend (String) -> Unit
    ) -> Result<String>,
    private val loadImageDataUri: suspend (String) -> String? = { null },
    private val recognizeImageOcr: suspend (String) -> Result<String> = {
        Result.failure(UnsupportedOperationException("未配置本地 OCR 引擎"))
    },
    private val deleteImageFiles: (List<String>) -> Unit = {},
    private val transactionRunner: suspend (suspend () -> Any?) -> Any? = { block -> block() },
    private val clock: () -> Long = { System.currentTimeMillis() },
    private val zoneId: ZoneId = ZoneId.systemDefault()
) {

    private val activeJobs = ConcurrentHashMap<String, Job>()
    private val activeVisibleSessionId = MutableStateFlow<String?>(null)

    private val _streamingOverlays = MutableStateFlow<Map<String, AiStreamingUiOverlay>>(emptyMap())
    val streamingOverlays: StateFlow<Map<String, AiStreamingUiOverlay>> = _streamingOverlays.asStateFlow()

    private val _backgroundCompletionEvents = MutableSharedFlow<AiBackgroundCompletionEvent>(
        extraBufferCapacity = 8
    )
    val backgroundCompletionEvents: SharedFlow<AiBackgroundCompletionEvent> =
        _backgroundCompletionEvents.asSharedFlow()

    fun observeSessions(): Flow<List<AiSessionEntity>> = sessionDao.observeAll()

    fun observeSession(sessionId: String): Flow<AiSessionEntity?> = sessionDao.observeById(sessionId)

    fun observeMessages(sessionId: String): Flow<List<AiMessageEntity>> =
        messageDao.observeBySession(sessionId)

    fun isSessionStreaming(sessionId: String): Boolean = activeJobs[sessionId]?.isActive == true

    /**
     * 供全屏对话页进出生命周期同步当前可见的 sessionId（离开时传 null）。
     * 用于 12A 判定是否在后台完成并发射主页顶部提示条事件。
     */
    fun setActiveVisibleSessionId(sessionId: String?) {
        activeVisibleSessionId.value = sessionId
    }

    /**
     * 应用启动时调用：清理上次进程被强杀残留的僵尸 STREAMING 态。
     */
    suspend fun cleanupZombieStreamingStates(): Int {
        val now = clock()
        var cleaned = 0
        transactionRunner {
            cleaned = messageDao.markZombieStreamingMessagesAsInterrupted(
                errorMessage = ZOMBIE_INTERRUPTED_MESSAGE,
                updatedAt = now
            )
            sessionDao.clearAllStreamingFlags(now)
        }
        return cleaned
    }

    /**
     * 11A 上下文胶囊原地切换模块或参考日期（仅对已入库会话落盘；空白草稿由 ViewModel 本地持有）。
     */
    suspend fun updateSessionContext(
        sessionId: String,
        contextModule: AiContextTab?,
        referenceDateIso: String?
    ) {
        val existing = sessionDao.findById(sessionId) ?: return
        sessionDao.updateContext(
            sessionId = existing.id,
            contextModule = contextModule?.name,
            referenceDate = referenceDateIso?.takeIf { it.isNotBlank() },
            updatedAt = clock()
        )
    }

    /**
     * 发送用户消息并启动应用级后台流式生成（7A）。
     * 若 [sessionId] 为 null 或尚未入库，按 6B 在此刻首次创建 ai_sessions 行（空会话不入库）。
     *
     * @return 实际落库的 sessionId
     */
    suspend fun sendMessage(
        sessionId: String?,
        userText: String,
        contextModule: AiContextTab?,
        referenceDateIso: String? = null,
        imageFileNames: List<String> = emptyList(),
        imageSendMode: AiImageSendMode = AiImageSendMode.VISION,
        imageBase64DataUri: String? = null
    ): String {
        val trimmed = userText.trim()
        val cleanedFiles = imageFileNames
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .take(AiImagePolicy.MAX_IMAGES_PER_MESSAGE)
        require(trimmed.isNotEmpty() || cleanedFiles.isNotEmpty() || !imageBase64DataUri.isNullOrBlank()) {
            "消息内容不能为空"
        }

        val now = clock()
        val resolvedSessionId = sessionId?.takeIf { it.isNotBlank() } ?: UUID.randomUUID().toString()
        val effectiveRefDate = referenceDateIso?.takeIf { it.isNotBlank() }
            ?: LocalDate.now(zoneId).format(DateTimeFormatter.ISO_LOCAL_DATE)

        // 若该会话已有在跑的旧流式任务，先停掉防并发踩写
        stopStreaming(resolvedSessionId)

        val userMessageId = UUID.randomUUID().toString()
        val assistantMessageId = UUID.randomUUID().toString()
        val sessionTitle = deriveSessionTitle(trimmed, cleanedFiles.size)
        val encodedImageFiles = AiImagePolicy.encodeFileNamesJson(cleanedFiles)

        val historyBeforeThisTurn = mutableListOf<AiMessageEntity>()

        transactionRunner {
            val existingSession = sessionDao.findById(resolvedSessionId)
            if (existingSession == null) {
                sessionDao.upsert(
                    AiSessionEntity(
                        id = resolvedSessionId,
                        title = sessionTitle,
                        contextModule = contextModule?.name,
                        referenceDate = effectiveRefDate,
                        hasPendingProposals = false,
                        isStreaming = true,
                        createdAt = now,
                        updatedAt = now
                    )
                )
            } else {
                historyBeforeThisTurn += messageDao.loadBySession(resolvedSessionId)
                sessionDao.updateContext(
                    sessionId = resolvedSessionId,
                    contextModule = contextModule?.name,
                    referenceDate = effectiveRefDate,
                    updatedAt = now
                )
                sessionDao.updateStreamingState(
                    sessionId = resolvedSessionId,
                    isStreaming = true,
                    updatedAt = now
                )
            }

            messageDao.upsert(
                AiMessageEntity(
                    id = userMessageId,
                    sessionId = resolvedSessionId,
                    role = AiMessageEntity.ROLE_USER,
                    content = trimmed,
                    status = AiMessageEntity.STATUS_COMPLETED,
                    imageFileNamesJson = encodedImageFiles,
                    createdAt = now,
                    updatedAt = now
                )
            )
            messageDao.upsert(
                AiMessageEntity(
                    id = assistantMessageId,
                    sessionId = resolvedSessionId,
                    role = AiMessageEntity.ROLE_ASSISTANT,
                    content = "",
                    status = AiMessageEntity.STATUS_STREAMING,
                    createdAt = now + 1L,
                    updatedAt = now + 1L
                )
            )
        }

        val finalTitle = sessionDao.findById(resolvedSessionId)?.title ?: sessionTitle

        val job = applicationScope.launch {
            runStreamingJob(
                sessionId = resolvedSessionId,
                sessionTitle = finalTitle,
                assistantMessageId = assistantMessageId,
                historyBeforeThisTurn = historyBeforeThisTurn,
                latestUserText = trimmed,
                contextModule = contextModule,
                referenceDateIso = effectiveRefDate,
                imageFileNames = cleanedFiles,
                imageSendMode = imageSendMode,
                legacyImageBase64DataUri = imageBase64DataUri
            )
        }
        activeJobs[resolvedSessionId] = job
        job.invokeOnCompletion {
            activeJobs.remove(resolvedSessionId, job)
            _streamingOverlays.update { it - resolvedSessionId }
        }
        return resolvedSessionId
    }

    /**
     * 5A 用户主动点击停止按钮：取消进行中的流式生成，保留已接收正文并标记 CANCELLED。
     */
    suspend fun stopStreaming(sessionId: String) {
        val job = activeJobs.remove(sessionId)
        if (job != null && job.isActive) {
            job.cancel(CancellationException(USER_CANCELLED_REASON))
            runCatching { job.join() }
        }
        _streamingOverlays.update { it - sessionId }
    }

    /**
     * 4A 点单行弹窗就地微调提案并即时落库（仅 PENDING 态允许编辑）。
     */
    suspend fun updateProposalItem(
        messageId: String,
        updatedItem: ProposalItem
    ): Result<ProposalEnvelope> = updateProposalEnvelope(messageId) { env ->
        val nextList = env.proposals.map { existing ->
            if (existing.id == updatedItem.id) updatedItem else existing
        }
        env.copy(proposals = nextList)
    }

    /**
     * 4A 勾选/取消勾选或整体更新提案信封并即时落库。
     */
    suspend fun updateProposalEnvelope(
        messageId: String,
        updater: (ProposalEnvelope) -> ProposalEnvelope
    ): Result<ProposalEnvelope> = runCatching {
        val msg = messageDao.findById(messageId)
            ?: throw IllegalArgumentException("未找到对应消息")
        if (msg.proposalStatus != AiMessageEntity.PROPOSAL_PENDING) {
            throw IllegalStateException("该提案卡片已锁定，无法修改")
        }
        val current = ProposalEnvelopeCodec.decodeEnvelope(msg.proposalsJson)
            ?: throw IllegalStateException("提案数据缺失或已损坏")
        val updated = updater(current)
        val encoded = ProposalEnvelopeCodec.encodeEnvelope(updated)
        messageDao.updateProposalsJson(
            messageId = messageId,
            proposalsJson = encoded,
            updatedAt = clock()
        )
        updated
    }

    /**
     * 13A 渲染 PENDING 卡片前本地并行校验（日程撞车 + 精确闹钟权限 + 未知类型降级）。
     */
    suspend fun validateProposals(envelope: ProposalEnvelope): Map<String, ProposalValidationResult> =
        proposalRegistry.validateAll(envelope.proposals)

    /**
     * 4A 批量确认写入：
     * - 执行所选提案的事务写入；
     * - 更新消息提案态为 COMMITTED 并持久化 committed_refs_json；
     * - 重算会话 has_pending_proposals；
     * - 返回包含主跳转目标的 [CommitProposalsOutcome]（支撑 10A Snackbar 与「去查看 ›」）。
     */
    suspend fun commitMessageProposals(
        messageId: String,
        selectedIds: Set<String>? = null
    ): Result<CommitProposalsOutcome> = runCatching {
        val msg = messageDao.findById(messageId)
            ?: throw IllegalArgumentException("未找到对应消息")
        if (msg.proposalStatus != AiMessageEntity.PROPOSAL_PENDING) {
            throw IllegalStateException("该卡片不是待确认状态，无法重复写入")
        }
        val envelope = ProposalEnvelopeCodec.decodeEnvelope(msg.proposalsJson)
            ?: throw IllegalStateException("提案内容为空")

        val effectiveEnvelope = if (selectedIds != null) {
            envelope.copy(
                proposals = envelope.proposals.map { it.copy(selected = it.id in selectedIds) }
            )
        } else {
            envelope
        }

        val now = clock()
        val refs = proposalRegistry.commitSelected(effectiveEnvelope.proposals, now)
        val refsJson = ProposalEnvelopeCodec.encodeCommittedRefs(refs)
        val envelopeJson = ProposalEnvelopeCodec.encodeEnvelope(effectiveEnvelope)

        transactionRunner {
            messageDao.updateProposalsJson(messageId, envelopeJson, now)
            messageDao.updateProposalCommitState(
                messageId = messageId,
                proposalStatus = AiMessageEntity.PROPOSAL_COMMITTED,
                committedRefsJson = refsJson,
                updatedAt = now
            )
            refreshSessionPendingFlagLocked(msg.sessionId, now)
        }

        CommitProposalsOutcome(
            messageId = messageId,
            committedRefs = refs,
            primaryDestination = proposalRegistry.resolvePrimaryDestination(refs)
        )
    }

    /**
     * 10A 方案 A 撤销：按 committed_refs_json 里的业务 ID 事务回滚并解锁卡片回退到 PENDING。
     */
    suspend fun rollbackCommittedProposals(messageId: String): Result<Unit> = runCatching {
        val msg = messageDao.findById(messageId)
            ?: throw IllegalArgumentException("未找到对应消息")
        if (msg.proposalStatus != AiMessageEntity.PROPOSAL_COMMITTED) {
            throw IllegalStateException("该卡片未处于已写入状态，无法撤销")
        }
        val refs = ProposalEnvelopeCodec.decodeCommittedRefs(msg.committedRefsJson)
        if (refs.isEmpty()) {
            throw IllegalStateException("未记录可回滚的业务引用")
        }

        val now = clock()
        proposalRegistry.rollbackAll(refs)
        transactionRunner {
            messageDao.updateProposalCommitState(
                messageId = messageId,
                proposalStatus = AiMessageEntity.PROPOSAL_PENDING,
                committedRefsJson = null,
                updatedAt = now
            )
            refreshSessionPendingFlagLocked(msg.sessionId, now)
        }
    }

    /**
     * 10A 锁灰卡右上角「去查看 ›」跳转目标解析。
     */
    fun resolveDestinationForMessage(message: AiMessageEntity): ProposalDestination? {
        val refs = ProposalEnvelopeCodec.decodeCommittedRefs(message.committedRefsJson)
        return proposalRegistry.resolvePrimaryDestination(refs)
    }

    suspend fun deleteSession(sessionId: String) {
        stopStreaming(sessionId)
        val imageFilesToDelete = messageDao.loadBySession(sessionId)
            .flatMap { AiImagePolicy.decodeFileNamesJson(it.imageFileNamesJson) }
        transactionRunner {
            messageDao.deleteBySession(sessionId)
            sessionDao.deleteById(sessionId)
        }
        if (imageFilesToDelete.isNotEmpty()) {
            deleteImageFiles(imageFilesToDelete)
        }
    }

    private suspend fun runStreamingJob(
        sessionId: String,
        sessionTitle: String,
        assistantMessageId: String,
        historyBeforeThisTurn: List<AiMessageEntity>,
        latestUserText: String,
        contextModule: AiContextTab?,
        referenceDateIso: String,
        imageFileNames: List<String>,
        imageSendMode: AiImageSendMode,
        legacyImageBase64DataUri: String?
    ) {
        val parser = AiStreamParser()
        var lastPersistedAt = 0L
        var lastPersistedLen = 0

        try {
            val config = loadConfig().normalized()
            val requestNow = clock()

            val visionDataUris = mutableListOf<String>()
            val ocrTexts = mutableListOf<String>()

            if (imageFileNames.isNotEmpty()) {
                when (imageSendMode) {
                    AiImageSendMode.VISION -> {
                        imageFileNames.forEach { fileName ->
                            loadImageDataUri(fileName)?.takeIf { it.isNotBlank() }?.let {
                                visionDataUris += it
                            }
                        }
                        if (visionDataUris.isEmpty()) {
                            persistFailure(
                                sessionId = sessionId,
                                sessionTitle = sessionTitle,
                                assistantMessageId = assistantMessageId,
                                partialDisplay = "",
                                errorMessage = "图片读取失败，请重新选择图片"
                            )
                            return
                        }
                    }

                    AiImageSendMode.LOCAL_OCR -> {
                        _streamingOverlays.update { prev ->
                            prev + (
                                sessionId to AiStreamingUiOverlay(
                                    sessionId = sessionId,
                                    messageId = assistantMessageId,
                                    displayText = "正在本地离线识别图片文字…",
                                    isReceivingProposals = false
                                )
                            )
                        }
                        var anyRecognizedText = false
                        imageFileNames.forEach { fileName ->
                            val text = recognizeImageOcr(fileName).getOrDefault("").trim()
                            if (text.isNotEmpty()) anyRecognizedText = true
                            ocrTexts += text
                        }
                        if (!anyRecognizedText && latestUserText.isBlank()) {
                            persistFailure(
                                sessionId = sessionId,
                                sessionTitle = sessionTitle,
                                assistantMessageId = assistantMessageId,
                                partialDisplay = "",
                                errorMessage = "未从图片中识别到文字，可切换「上传原图」或补充说明后重试"
                            )
                            return
                        }
                        _streamingOverlays.update { prev ->
                            prev + (
                                sessionId to AiStreamingUiOverlay(
                                    sessionId = sessionId,
                                    messageId = assistantMessageId,
                                    displayText = "",
                                    isReceivingProposals = false
                                )
                            )
                        }
                    }
                }
            } else if (!legacyImageBase64DataUri.isNullOrBlank()) {
                visionDataUris += legacyImageBase64DataUri
            }

            val contextBundle = runCatching { buildContextBundle(contextModule, requestNow) }
                .getOrDefault(AiPromptContextBundle(snapshot = null))

            val systemPrompt = AiChatPromptBuilder.buildSystemPrompt(
                config = config,
                contextModule = contextModule,
                referenceDateIso = referenceDateIso,
                snapshot = contextBundle.snapshot,
                accountNames = contextBundle.accountNames,
                categoryNames = contextBundle.categoryNames,
                nowMillis = requestNow,
                zoneId = zoneId
            )

            val turns = buildConversationTurns(
                history = historyBeforeThisTurn,
                latestUserText = latestUserText,
                latestVisionDataUris = visionDataUris,
                latestOcrTexts = ocrTexts
            )

            val result = streamChatExecutor(config, systemPrompt, turns) { delta ->
                val proseDelta = parser.feed(delta)
                val currentDisplay = parser.currentDisplayText()
                val receivingProposals = parser.isReceivingProposals()

                _streamingOverlays.update { prev ->
                    prev + (
                        sessionId to AiStreamingUiOverlay(
                            sessionId = sessionId,
                            messageId = assistantMessageId,
                            displayText = currentDisplay,
                            isReceivingProposals = receivingProposals
                        )
                    )
                }

                val now = clock()
                if (proseDelta.isNotEmpty() &&
                    (now - lastPersistedAt >= STREAM_DB_THROTTLE_MS ||
                        currentDisplay.length - lastPersistedLen >= STREAM_DB_THROTTLE_CHARS)
                ) {
                    lastPersistedAt = now
                    lastPersistedLen = currentDisplay.length
                    messageDao.updateStreamingContent(assistantMessageId, currentDisplay, now)
                }
            }

            result.fold(
                onSuccess = {
                    val parsed = parser.finish()
                    val now = clock()
                    val hasProposals = parsed.envelope != null && parsed.envelope.proposals.isNotEmpty()
                    val encodedEnvelope = if (hasProposals) {
                        ProposalEnvelopeCodec.encodeEnvelope(parsed.envelope!!)
                    } else {
                        null
                    }
                    val proposalStatus = if (hasProposals) AiMessageEntity.PROPOSAL_PENDING else null
                    val finalContent = parsed.displayText.ifBlank {
                        if (hasProposals) "已为你整理好以下操作，请核对后确认写入。" else "（未返回正文内容）"
                    }

                    transactionRunner {
                        messageDao.finalizeMessage(
                            messageId = assistantMessageId,
                            content = finalContent,
                            status = AiMessageEntity.STATUS_COMPLETED,
                            errorMessage = parsed.parseError,
                            proposalsJson = encodedEnvelope,
                            proposalStatus = proposalStatus,
                            updatedAt = now
                        )
                        // 9A：同会话产出新提案卡片时，把该会话里旧 PENDING 卡片全部置为 SUPERSEDED
                        if (hasProposals) {
                            messageDao.supersedePendingMessages(
                                sessionId = sessionId,
                                excludeMessageId = assistantMessageId,
                                updatedAt = now
                            )
                        }
                        sessionDao.updateStreamingState(sessionId, isStreaming = false, updatedAt = now)
                        refreshSessionPendingFlagLocked(sessionId, now)
                    }

                    // 12A：若用户已离开该会话页，发射后台完成事件供主页 5 秒横幅展示
                    if (activeVisibleSessionId.value != sessionId) {
                        val summary = if (hasProposals) {
                            "AI 已生成 ${parsed.envelope!!.proposals.size} 项待确认操作"
                        } else {
                            finalContent.replace('\n', ' ').take(32)
                        }
                        _backgroundCompletionEvents.tryEmit(
                            AiBackgroundCompletionEvent(
                                sessionId = sessionId,
                                sessionTitle = sessionTitle,
                                isSuccess = true,
                                summary = summary,
                                hasPendingProposals = hasProposals,
                                timestampMillis = now
                            )
                        )
                    }
                },
                onFailure = { err ->
                    val rawErr = err.message?.takeIf { it.isNotBlank() } ?: "生成失败，请稍后重试"
                    val errMsg = if (visionDataUris.isNotEmpty() && isLikelyVisionUnsupportedError(rawErr)) {
                        "$rawErr\n（当前模型可能不支持直接识图，可切换「本地文字」模式重试）"
                    } else {
                        rawErr
                    }
                    persistFailure(
                        sessionId = sessionId,
                        sessionTitle = sessionTitle,
                        assistantMessageId = assistantMessageId,
                        partialDisplay = parser.currentDisplayText(),
                        errorMessage = errMsg
                    )
                }
            )
        } catch (ce: CancellationException) {
            val now = clock()
            val partial = parser.currentDisplayText()
            // 使用 NonCancellable 确保主动停止状态可靠落盘
            kotlinx.coroutines.withContext(kotlinx.coroutines.NonCancellable) {
                transactionRunner {
                    messageDao.finalizeMessage(
                        messageId = assistantMessageId,
                        content = partial,
                        status = AiMessageEntity.STATUS_CANCELLED,
                        errorMessage = null,
                        proposalsJson = null,
                        proposalStatus = null,
                        updatedAt = now
                    )
                    sessionDao.updateStreamingState(sessionId, isStreaming = false, updatedAt = now)
                    refreshSessionPendingFlagLocked(sessionId, now)
                }
            }
            throw ce
        } catch (t: Throwable) {
            val errMsg = t.message?.takeIf { it.isNotBlank() } ?: "生成异常，请稍后重试"
            persistFailure(
                sessionId = sessionId,
                sessionTitle = sessionTitle,
                assistantMessageId = assistantMessageId,
                partialDisplay = parser.currentDisplayText(),
                errorMessage = errMsg
            )
        }
    }

    private suspend fun persistFailure(
        sessionId: String,
        sessionTitle: String,
        assistantMessageId: String,
        partialDisplay: String,
        errorMessage: String
    ) {
        val now = clock()
        transactionRunner {
            messageDao.finalizeMessage(
                messageId = assistantMessageId,
                content = partialDisplay,
                status = AiMessageEntity.STATUS_ERROR,
                errorMessage = errorMessage,
                proposalsJson = null,
                proposalStatus = null,
                updatedAt = now
            )
            sessionDao.updateStreamingState(sessionId, isStreaming = false, updatedAt = now)
            refreshSessionPendingFlagLocked(sessionId, now)
        }
        if (activeVisibleSessionId.value != sessionId) {
            _backgroundCompletionEvents.tryEmit(
                AiBackgroundCompletionEvent(
                    sessionId = sessionId,
                    sessionTitle = sessionTitle,
                    isSuccess = false,
                    summary = "AI 生成失败：$errorMessage",
                    hasPendingProposals = false,
                    errorMessage = errorMessage,
                    timestampMillis = now
                )
            )
        }
    }

    private suspend fun refreshSessionPendingFlagLocked(sessionId: String, now: Long) {
        val pendingCount = messageDao.countPendingProposals(sessionId)
        sessionDao.updatePendingFlag(
            sessionId = sessionId,
            hasPending = pendingCount > 0,
            updatedAt = now
        )
    }

    private fun buildConversationTurns(
        history: List<AiMessageEntity>,
        latestUserText: String,
        latestVisionDataUris: List<String>,
        latestOcrTexts: List<String>
    ): List<AiChatTurn> {
        val turns = mutableListOf<AiChatTurn>()
        val recentHistory = history
            .filter {
                it.status == AiMessageEntity.STATUS_COMPLETED ||
                    (it.role == AiMessageEntity.ROLE_ASSISTANT && it.content.isNotBlank())
            }
            .takeLast(MAX_HISTORY_MESSAGES)

        recentHistory.forEach { msg ->
            when (msg.role) {
                AiMessageEntity.ROLE_USER -> {
                    val pastImageCount = AiImagePolicy.decodeFileNamesJson(msg.imageFileNamesJson).size
                    turns += AiChatTurn(
                        role = "user",
                        content = AiChatPromptBuilder.wrapUserTurn(
                            rawInput = msg.content,
                            imageCount = pastImageCount
                        )
                    )
                }
                AiMessageEntity.ROLE_ASSISTANT -> {
                    val assistantContent = buildString {
                        append(msg.content)
                        if (!msg.proposalsJson.isNullOrBlank()) {
                            append("\n")
                            append(AiStreamParser.DELIMITER_START)
                            append("\n")
                            append(msg.proposalsJson)
                            append("\n")
                            append(AiStreamParser.DELIMITER_END)
                        }
                    }
                    turns += AiChatTurn(role = "assistant", content = assistantContent)
                }
            }
        }

        turns += AiChatTurn(
            role = "user",
            content = AiChatPromptBuilder.wrapUserTurn(
                rawInput = latestUserText,
                imageCount = latestVisionDataUris.size,
                ocrTexts = latestOcrTexts
            ),
            imageBase64DataUris = latestVisionDataUris
        )
        return turns
    }

    private fun deriveSessionTitle(userText: String, imageCount: Int = 0): String {
        val cleaned = userText.replace('\n', ' ').replace(Regex("\\s+"), " ").trim()
        if (cleaned.isEmpty()) {
            return if (imageCount > 1) "图片识别（${imageCount} 张）" else "图片识别对话"
        }
        return if (cleaned.length <= MAX_SESSION_TITLE_CHARS) cleaned
        else cleaned.take(MAX_SESSION_TITLE_CHARS) + "…"
    }

    private fun isLikelyVisionUnsupportedError(raw: String): Boolean {
        val lower = raw.lowercase()
        return lower.contains("http 400") ||
            lower.contains("http 422") ||
            lower.contains("image_url") ||
            lower.contains("vision") ||
            lower.contains("multimodal") ||
            lower.contains("image") ||
            lower.contains("不支持图片")
    }

    companion object {
        private const val STREAM_DB_THROTTLE_MS = 120L
        private const val STREAM_DB_THROTTLE_CHARS = 24
        private const val MAX_HISTORY_MESSAGES = 16
        private const val MAX_SESSION_TITLE_CHARS = 24
        private const val USER_CANCELLED_REASON = "USER_STOPPED"
        const val ZOMBIE_INTERRUPTED_MESSAGE = "上次生成已中断（应用曾重启）"
    }
}
