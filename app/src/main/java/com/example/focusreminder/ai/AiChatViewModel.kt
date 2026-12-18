package com.example.focusreminder.ai

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.focusreminder.FocusBookApplication
import com.example.focusreminder.core.database.AiMessageEntity
import com.example.focusreminder.core.database.AiSessionEntity
import com.example.focusreminder.core.database.BookAccountEntity
import com.example.focusreminder.core.database.BookCategoryEntity
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * 10A 写入后弹出的 4 秒 Snackbar 事件（支持方案 A 一键撤销回滚）。
 */
sealed interface AiChatSnackbarEvent {
    data class CommittedWithUndo(
        val messageId: String,
        val count: Int,
        val summary: String
    ) : AiChatSnackbarEvent

    data class Notice(
        val text: String,
        val isError: Boolean = false
    ) : AiChatSnackbarEvent
}

data class AiChatUiState(
    val activeSessionId: String? = null,
    val activeSession: AiSessionEntity? = null,
    val sessions: List<AiSessionEntity> = emptyList(),
    val messages: List<AiMessageEntity> = emptyList(),
    val contextModule: AiContextTab? = null,
    val referenceDateIso: String = LocalDate.now().format(DateTimeFormatter.ISO_LOCAL_DATE),
    val streamingOverlay: AiStreamingUiOverlay? = null,
    val isStreaming: Boolean = false,
    val validationsByMessageId: Map<String, Map<String, ProposalValidationResult>> = emptyMap(),
    val committingMessageId: String? = null,
    val rollingBackMessageId: String? = null,
    val accounts: List<BookAccountEntity> = emptyList(),
    val categories: List<BookCategoryEntity> = emptyList(),
    val hasAnyPendingSession: Boolean = false
)

@OptIn(ExperimentalCoroutinesApi::class)
class AiChatViewModel(application: Application) : AndroidViewModel(application) {

    private val container = (application as FocusBookApplication).container
    private val repository = container.aiSessionRepository
    private val bookkeepingRepository = container.bookkeepingRepository

    private val _activeSessionId = MutableStateFlow<String?>(null)
    private val _draftContextModule = MutableStateFlow<AiContextTab?>(null)
    private val _draftReferenceDateIso = MutableStateFlow(todayIso())
    private val _validationsByMessageId =
        MutableStateFlow<Map<String, Map<String, ProposalValidationResult>>>(emptyMap())
    private val _committingMessageId = MutableStateFlow<String?>(null)
    private val _rollingBackMessageId = MutableStateFlow<String?>(null)
    private val _accounts = MutableStateFlow<List<BookAccountEntity>>(emptyList())
    private val _categories = MutableStateFlow<List<BookCategoryEntity>>(emptyList())

    private val _snackbarEvents = MutableSharedFlow<AiChatSnackbarEvent>(extraBufferCapacity = 8)
    val snackbarEvents: SharedFlow<AiChatSnackbarEvent> = _snackbarEvents.asSharedFlow()

    private val sessionsFlow: StateFlow<List<AiSessionEntity>> = repository.observeSessions()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    private val activeSessionFlow: StateFlow<AiSessionEntity?> = _activeSessionId
        .flatMapLatest { sid ->
            if (sid.isNullOrBlank()) flowOf(null) else repository.observeSession(sid)
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    private val messagesFlow: StateFlow<List<AiMessageEntity>> = _activeSessionId
        .flatMapLatest { sid ->
            if (sid.isNullOrBlank()) flowOf(emptyList()) else repository.observeMessages(sid)
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    private val coreFlow = combine(
        _activeSessionId,
        activeSessionFlow,
        sessionsFlow,
        messagesFlow,
        repository.streamingOverlays
    ) { sid, session, sessions, msgs, overlays ->
        CoreSlice(
            activeSessionId = sid,
            activeSession = session,
            sessions = sessions,
            messages = msgs,
            streamingOverlay = sid?.let { overlays[it] }
        )
    }

    private val draftFlow = combine(
        _draftContextModule,
        _draftReferenceDateIso,
        _validationsByMessageId,
        _committingMessageId,
        _rollingBackMessageId
    ) { draftMod, draftDate, validations, committingId, rollingBackId ->
        DraftSlice(
            draftModule = draftMod,
            draftDateIso = draftDate,
            validations = validations,
            committingId = committingId,
            rollingBackId = rollingBackId
        )
    }

    private val metaFlow = combine(_accounts, _categories) { accs, cats -> accs to cats }

    val uiState: StateFlow<AiChatUiState> = combine(coreFlow, draftFlow, metaFlow) { core, draft, meta ->
        val session = core.activeSession
        val resolvedModule = if (session != null) {
            parseContextTab(session.contextModule)
        } else {
            draft.draftModule
        }
        val resolvedDate = session?.referenceDate?.takeIf { it.isNotBlank() } ?: draft.draftDateIso
        val streaming = core.streamingOverlay != null || (session?.isStreaming == true)
        AiChatUiState(
            activeSessionId = core.activeSessionId,
            activeSession = session,
            sessions = core.sessions,
            messages = core.messages,
            contextModule = resolvedModule,
            referenceDateIso = resolvedDate,
            streamingOverlay = core.streamingOverlay,
            isStreaming = streaming,
            validationsByMessageId = draft.validations,
            committingMessageId = draft.committingId,
            rollingBackMessageId = draft.rollingBackId,
            accounts = meta.first,
            categories = meta.second,
            hasAnyPendingSession = core.sessions.any { it.hasPendingProposals }
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), AiChatUiState())

    private val lastValidatedFingerprint = mutableMapOf<String, String>()

    init {
        viewModelScope.launch(Dispatchers.IO) {
            runCatching {
                _accounts.value = bookkeepingRepository.loadAccounts().filter { !it.archived }
                _categories.value = bookkeepingRepository.loadCategories().filter { !it.archived }
            }
        }

        // 13A：每次出现 PENDING 提案卡片或其 proposalsJson 发生变化时，本地并行校验撞车与精确闹钟权限
        viewModelScope.launch {
            messagesFlow.collect { msgs ->
                val pendingMsgs = msgs.filter {
                    it.proposalStatus == AiMessageEntity.PROPOSAL_PENDING &&
                        !it.proposalsJson.isNullOrBlank()
                }
                val activePendingIds = pendingMsgs.map { it.id }.toSet()
                lastValidatedFingerprint.keys.retainAll(activePendingIds)

                pendingMsgs.forEach { msg ->
                    val fingerprint = "${msg.updatedAt}:${msg.proposalsJson.hashCode()}"
                    if (lastValidatedFingerprint[msg.id] == fingerprint) return@forEach
                    lastValidatedFingerprint[msg.id] = fingerprint

                    val envelope = ProposalEnvelopeCodec.decodeEnvelope(msg.proposalsJson) ?: return@forEach
                    launch(Dispatchers.IO) {
                        val results = repository.validateProposals(envelope)
                        _validationsByMessageId.update { it + (msg.id to results) }
                    }
                }
            }
        }
    }

    /**
     * 响应打开请求（6B 空白新会话 / 12A 直达历史会话）。
     */
    fun applyOpenRequest(request: AiAssistantOverlayRequest) {
        if (!request.sessionId.isNullOrBlank()) {
            selectSession(request.sessionId)
        } else {
            startNewSession(
                contextModule = request.contextModule,
                referenceDateIso = request.referenceDateIso ?: todayIso()
            )
        }
    }

    /**
     * 6B 新开空白会话（不入库）。
     */
    fun startNewSession(
        contextModule: AiContextTab? = _draftContextModule.value,
        referenceDateIso: String = todayIso()
    ) {
        _activeSessionId.value = null
        _draftContextModule.value = contextModule
        _draftReferenceDateIso.value = referenceDateIso
        repository.setActiveVisibleSessionId(null)
    }

    fun selectSession(sessionId: String) {
        _activeSessionId.value = sessionId
        repository.setActiveVisibleSessionId(sessionId)
    }

    /**
     * 7A / 12A 退出全屏页：不掐断后台流式生成，只取消可见标记以便后台跑完时弹主页 5 秒横幅。
     */
    fun onOverlayHidden() {
        repository.setActiveVisibleSessionId(null)
    }

    /**
     * 11A 原地切换或取消上下文模块（传 null 表示取消模块绑定）。
     */
    fun updateContextModule(module: AiContextTab?) {
        _draftContextModule.value = module
        val sid = _activeSessionId.value ?: return
        val currentDate = uiState.value.referenceDateIso
        viewModelScope.launch(Dispatchers.IO) {
            repository.updateSessionContext(sid, module, currentDate)
        }
    }

    /**
     * 11A 原地切换参考日期（ISO_LOCAL_DATE）。
     */
    fun updateReferenceDate(dateIso: String) {
        if (dateIso.isBlank()) return
        _draftReferenceDateIso.value = dateIso
        val sid = _activeSessionId.value ?: return
        val currentModule = uiState.value.contextModule
        viewModelScope.launch(Dispatchers.IO) {
            repository.updateSessionContext(sid, currentModule, dateIso)
        }
    }

    fun sendMessage(rawText: String) {
        val text = rawText.trim()
        if (text.isEmpty()) return
        val currentState = uiState.value
        viewModelScope.launch(Dispatchers.IO) {
            runCatching {
                val sid = repository.sendMessage(
                    sessionId = currentState.activeSessionId,
                    userText = text,
                    contextModule = currentState.contextModule,
                    referenceDateIso = currentState.referenceDateIso
                )
                withContext(Dispatchers.Main) {
                    _activeSessionId.value = sid
                    repository.setActiveVisibleSessionId(sid)
                }
            }.onFailure { err ->
                _snackbarEvents.tryEmit(
                    AiChatSnackbarEvent.Notice(
                        text = err.message ?: "发送失败，请重试",
                        isError = true
                    )
                )
            }
        }
    }

    /** 5A 主动停止当前会话的流式生成。 */
    fun stopStreaming() {
        val sid = _activeSessionId.value ?: return
        viewModelScope.launch(Dispatchers.IO) {
            repository.stopStreaming(sid)
        }
    }

    /** 4A 勾选 / 取消勾选单条提案并即时落库。 */
    fun toggleProposalSelection(messageId: String, proposalId: String) {
        viewModelScope.launch(Dispatchers.IO) {
            repository.updateProposalEnvelope(messageId) { env ->
                env.copy(
                    proposals = env.proposals.map { item ->
                        if (item.id == proposalId) item.copy(selected = !item.selected) else item
                    }
                )
            }
        }
    }

    /** 4A 点单行弹窗就地微调并即时落库（落库后 Room 流会自动触发 13A 重校验）。 */
    fun saveEditedProposal(messageId: String, updatedItem: ProposalItem) {
        viewModelScope.launch(Dispatchers.IO) {
            repository.updateProposalItem(messageId, updatedItem)
                .onFailure { err ->
                    _snackbarEvents.tryEmit(
                        AiChatSnackbarEvent.Notice(
                            text = err.message ?: "保存修改失败",
                            isError = true
                        )
                    )
                }
        }
    }

    /** 4A + 10A 批量确认写入，成功后留在对话页并弹 4 秒「已写入 · 撤销」Snackbar。 */
    fun commitProposals(messageId: String) {
        if (_committingMessageId.value != null) return
        _committingMessageId.value = messageId
        viewModelScope.launch(Dispatchers.IO) {
            val result = repository.commitMessageProposals(messageId)
            _committingMessageId.value = null
            result.fold(
                onSuccess = { outcome ->
                    _snackbarEvents.tryEmit(
                        AiChatSnackbarEvent.CommittedWithUndo(
                            messageId = messageId,
                            count = outcome.committedRefs.size,
                            summary = "已写入 ${outcome.committedRefs.size} 项"
                        )
                    )
                },
                onFailure = { err ->
                    _snackbarEvents.tryEmit(
                        AiChatSnackbarEvent.Notice(
                            text = err.message ?: "写入失败，请核对内容",
                            isError = true
                        )
                    )
                }
            )
        }
    }

    /** 10A 方案 A：按业务 ID 事务回滚并解锁卡片回退至 PENDING。 */
    fun undoCommit(messageId: String) {
        if (_rollingBackMessageId.value != null) return
        _rollingBackMessageId.value = messageId
        viewModelScope.launch(Dispatchers.IO) {
            val result = repository.rollbackCommittedProposals(messageId)
            _rollingBackMessageId.value = null
            result.fold(
                onSuccess = {
                    // 清除校验指纹以便解锁回 PENDING 后立即重新做 13A 校验
                    lastValidatedFingerprint.remove(messageId)
                    _snackbarEvents.tryEmit(AiChatSnackbarEvent.Notice("已撤销写入，卡片已解锁"))
                },
                onFailure = { err ->
                    _snackbarEvents.tryEmit(
                        AiChatSnackbarEvent.Notice(
                            text = err.message ?: "撤销失败",
                            isError = true
                        )
                    )
                }
            )
        }
    }

    /** 10A 解析锁灰卡右上角「去查看 ›」跳转目标。 */
    fun resolveDestination(message: AiMessageEntity): ProposalDestination? =
        repository.resolveDestinationForMessage(message)

    fun deleteSession(sessionId: String) {
        viewModelScope.launch(Dispatchers.IO) {
            repository.deleteSession(sessionId)
            if (_activeSessionId.value == sessionId) {
                withContext(Dispatchers.Main) {
                    startNewSession(contextModule = _draftContextModule.value)
                }
            }
        }
    }

    private fun parseContextTab(raw: String?): AiContextTab? {
        if (raw.isNullOrBlank()) return null
        return AiContextTab.entries.firstOrNull {
            it.name.equals(raw, ignoreCase = true) || it.route.equals(raw, ignoreCase = true)
        }
    }

    private fun todayIso(): String = LocalDate.now().format(DateTimeFormatter.ISO_LOCAL_DATE)

    private data class CoreSlice(
        val activeSessionId: String?,
        val activeSession: AiSessionEntity?,
        val sessions: List<AiSessionEntity>,
        val messages: List<AiMessageEntity>,
        val streamingOverlay: AiStreamingUiOverlay?
    )

    private data class DraftSlice(
        val draftModule: AiContextTab?,
        val draftDateIso: String,
        val validations: Map<String, Map<String, ProposalValidationResult>>,
        val committingId: String?,
        val rollingBackId: String?
    )
}
