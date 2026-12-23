package com.example.focusreminder.ai

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Send
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.CalendarToday
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.DocumentScanner
import androidx.compose.material.icons.outlined.Menu
import androidx.compose.material.icons.outlined.PhotoCamera
import androidx.compose.material.icons.outlined.PhotoLibrary
import androidx.compose.material.icons.outlined.Stop
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.DatePickerState
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.focusreminder.core.database.AiMessageEntity
import com.example.focusreminder.core.database.AiSessionEntity
import java.io.File
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private val AmberBadgeColor = Color(0xFFF59E0B)

/**
 * 独立 AI 助手全屏对话页（严格落地已定稿的 13 项交互规范）：
 * - 1A：底部上推全屏页，顶栏左 ≡ 历史抽屉、中标题、右 + 新建 / × 关闭（抽屉关闭态禁用左边缘滑出）
 * - 2B：空状态极简留白（无快捷胶囊）
 * - 3C：AI 正文全宽无边框 + 下方带左侧主题强调色条的独立提案卡片
 * - 4A / 9A / 10A / 13A：批量勾选写入、单行微调落库、追改旧卡 SUPERSEDED 锁灰、4 秒撤销 Snackbar、去查看 ›、本地并行校验标黄
 * - 5A：双行输入栏（上行 1-5 行自适应；下行左上下文胶囊 + 预留 OCR 位，右发送/停止）
 * - 6B：仿 DeepSeek 每次点 ✨ 新开空白会话不入库，历史进抽屉，未确认提案标琥珀色角标
 * - 7A：流式生成中途点 × 退出不掐断，后台跑完自动落库
 * - 8B：进空白页默认收起软键盘
 * - 11A：上下文胶囊点 × 取消，点主体弹菜单原地切模块或参考日期
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AiFullScreenChat(
    request: AiAssistantOverlayRequest,
    viewModel: AiChatViewModel,
    onClose: () -> Unit
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val drawerState = rememberDrawerState(initialValue = DrawerValue.Closed)
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val listState = rememberLazyListState()
    val context = LocalContext.current
    val keyboardController = LocalSoftwareKeyboardController.current
    val focusManager = LocalFocusManager.current

    var inputText by remember { mutableStateOf("") }
    var showDatePicker by remember { mutableStateOf(false) }
    var pendingCameraFile by remember { mutableStateOf<File?>(null) }
    var viewerState by remember { mutableStateOf<Pair<List<String>, Int>?>(null) }

    val pickImagesLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickMultipleVisualMedia(AiImagePolicy.MAX_IMAGES_PER_MESSAGE)
    ) { uris ->
        if (uris.isNotEmpty()) {
            viewModel.addImagesFromUris(uris)
        }
    }

    val takePictureLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.TakePicture()
    ) { success ->
        val tempFile = pendingCameraFile
        pendingCameraFile = null
        if (success && tempFile != null) {
            viewModel.addCameraImage(tempFile)
        } else {
            tempFile?.let { runCatching { it.delete() } }
        }
    }

    fun showTransientNotice(message: String) {
        scope.launch {
            snackbarHostState.currentSnackbarData?.dismiss()
            snackbarHostState.showSnackbar(
                message = message,
                duration = SnackbarDuration.Short
            )
        }
    }

    fun launchCameraCapture() {
        if (state.pendingImageFiles.size >= AiImagePolicy.MAX_IMAGES_PER_MESSAGE) {
            showTransientNotice("每次最多附带 ${AiImagePolicy.MAX_IMAGES_PER_MESSAGE} 张图片")
            return
        }
        val tempFile = viewModel.imageStore.newTempCameraFile()
        pendingCameraFile = tempFile
        val launchRes = runCatching {
            val uri = viewModel.imageStore.contentUriFor(tempFile)
            takePictureLauncher.launch(uri)
        }
        if (launchRes.isFailure) {
            pendingCameraFile = null
            runCatching { tempFile.delete() }
            showTransientNotice("无法拉起相机，请检查相机状态")
        }
    }

    val cameraPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            launchCameraCapture()
        } else {
            showTransientNotice("需要相机权限")
        }
    }

    fun requestCameraCapture() {
        val granted = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.CAMERA
        ) == PackageManager.PERMISSION_GRANTED
        if (granted) {
            launchCameraCapture()
        } else {
            cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
        }
    }

    // 同步每次打开请求（6B 空白新会话 / 12A 后台横幅直达 sessionId）
    LaunchedEffect(request.requestId) {
        viewModel.applyOpenRequest(request)
        if (request.sessionId.isNullOrBlank()) {
            // 8B：进空白页默认收起软键盘
            focusManager.clearFocus(force = true)
            keyboardController?.hide()
        }
    }

    // 离开全屏页时释放可见标记（7A 不断流，12A 后台完成时可弹主页 5 秒横幅）
    DisposableEffect(Unit) {
        onDispose {
            viewModel.onOverlayHidden()
        }
    }

    // 返回键：抽屉打开时先收起抽屉，否则关闭全屏页（不断流）
    BackHandler {
        if (drawerState.isOpen) {
            scope.launch { drawerState.close() }
        } else {
            onClose()
        }
    }

    // 10A：4 秒自动消失的「已写入 · 撤销」Snackbar 与提示条
    LaunchedEffect(Unit) {
        viewModel.snackbarEvents.collect { event ->
            snackbarHostState.currentSnackbarData?.dismiss()
            when (event) {
                is AiChatSnackbarEvent.CommittedWithUndo -> {
                    val dismissJob = launch {
                        delay(4_000L)
                        snackbarHostState.currentSnackbarData?.dismiss()
                    }
                    val res = snackbarHostState.showSnackbar(
                        message = event.summary,
                        actionLabel = "撤销",
                        duration = SnackbarDuration.Indefinite
                    )
                    dismissJob.cancel()
                    if (res == SnackbarResult.ActionPerformed) {
                        viewModel.undoCommit(event.messageId)
                    }
                }

                is AiChatSnackbarEvent.Notice -> {
                    val dismissJob = launch {
                        delay(2_800L)
                        snackbarHostState.currentSnackbarData?.dismiss()
                    }
                    snackbarHostState.showSnackbar(
                        message = event.text,
                        duration = SnackbarDuration.Indefinite
                    )
                    dismissJob.cancel()
                }
            }
        }
    }

    // 新消息或流式输出时柔和滚至底部
    LaunchedEffect(state.messages.size, state.streamingOverlay?.displayText?.length) {
        if (state.messages.isNotEmpty()) {
            runCatching {
                listState.animateScrollToItem(state.messages.lastIndex)
            }
        }
    }

    ModalNavigationDrawer(
        drawerState = drawerState,
        // 1A：抽屉关闭态禁用左边缘滑出，避免与系统返回手势冲突
        gesturesEnabled = drawerState.isOpen,
        drawerContent = {
            AiSessionHistoryDrawer(
                sessions = state.sessions,
                activeSessionId = state.activeSessionId,
                onNewSession = {
                    viewModel.startNewSession(contextModule = state.contextModule)
                    focusManager.clearFocus(force = true)
                    keyboardController?.hide()
                    scope.launch { drawerState.close() }
                },
                onSelectSession = { sid ->
                    viewModel.selectSession(sid)
                    scope.launch { drawerState.close() }
                },
                onDeleteSession = { sid ->
                    viewModel.deleteSession(sid)
                }
            )
        }
    ) {
        Scaffold(
            modifier = Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background),
            contentWindowInsets = WindowInsets(0, 0, 0, 0),
            topBar = {
                AiChatTopBar(
                    title = state.activeSession?.title ?: "AI 助手",
                    hasAnyPending = state.hasAnyPendingSession,
                    onOpenDrawer = {
                        focusManager.clearFocus(force = true)
                        keyboardController?.hide()
                        scope.launch { drawerState.open() }
                    },
                    onNewSession = {
                        viewModel.startNewSession(contextModule = state.contextModule)
                        inputText = ""
                        focusManager.clearFocus(force = true)
                        keyboardController?.hide()
                    },
                    onClose = {
                        focusManager.clearFocus(force = true)
                        keyboardController?.hide()
                        onClose()
                    }
                )
            },
            snackbarHost = {
                SnackbarHost(hostState = snackbarHostState) { data ->
                    Snackbar(
                        snackbarData = data,
                        shape = RoundedCornerShape(12.dp)
                    )
                }
            },
            bottomBar = {
                AiDualRowInputBar(
                    text = inputText,
                    onTextChange = { inputText = it },
                    contextModule = state.contextModule,
                    referenceDateIso = state.referenceDateIso,
                    isStreaming = state.isStreaming,
                    pendingImageFiles = state.pendingImageFiles,
                    isStagingImages = state.isStagingImages,
                    imageSendMode = state.imageSendMode,
                    imageStore = viewModel.imageStore,
                    onClearContextModule = { viewModel.updateContextModule(null) },
                    onSelectContextModule = { mod -> viewModel.updateContextModule(mod) },
                    onSelectQuickDate = { iso -> viewModel.updateReferenceDate(iso) },
                    onOpenCustomDatePicker = { showDatePicker = true },
                    onPickFromGallery = {
                        if (state.pendingImageFiles.size >= AiImagePolicy.MAX_IMAGES_PER_MESSAGE) {
                            showTransientNotice("每次最多附带 ${AiImagePolicy.MAX_IMAGES_PER_MESSAGE} 张图片")
                        } else {
                            pickImagesLauncher.launch(
                                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                            )
                        }
                    },
                    onCapturePhoto = ::requestCameraCapture,
                    onRemovePendingImage = { fileName -> viewModel.removePendingImage(fileName) },
                    onToggleImageSendMode = { viewModel.toggleImageSendMode() },
                    onPreviewPendingImage = { files, idx -> viewerState = files to idx },
                    onSend = {
                        val toSend = inputText.trim()
                        if (toSend.isNotEmpty() || state.pendingImageFiles.isNotEmpty()) {
                            inputText = ""
                            viewModel.sendMessage(toSend)
                        }
                    },
                    onStop = { viewModel.stopStreaming() }
                )
            }
        ) { innerPadding ->
            val density = LocalDensity.current
            val edgeGuardPx = remember(density) { with(density) { 36.dp.toPx() } }
            val triggerDistancePx = remember(density) { with(density) { 56.dp.toPx() } }
            val verticalCancelPx = remember(density) { with(density) { 32.dp.toPx() } }

            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .pointerInput(drawerState) {
                        // 方案 1：屏幕中间向右滑拉出左侧历史抽屉，避开最左 36dp 系统边缘返回区
                        awaitEachGesture {
                            val down = awaitFirstDown(requireUnconsumed = false)
                            if (drawerState.isOpen || down.position.x < edgeGuardPx) return@awaitEachGesture
                            val startX = down.position.x
                            val startY = down.position.y
                            var opened = false
                            while (true) {
                                val event = awaitPointerEvent()
                                val change = event.changes.firstOrNull { it.id == down.id } ?: break
                                if (!change.pressed) break
                                val dx = change.position.x - startX
                                val dy = change.position.y - startY
                                if (kotlin.math.abs(dy) > verticalCancelPx &&
                                    kotlin.math.abs(dy) > kotlin.math.abs(dx)
                                ) {
                                    // 垂直滚动优先，不截获
                                    break
                                }
                                if (dx < -verticalCancelPx) {
                                    break
                                }
                                if (!opened && dx >= triggerDistancePx && dx > kotlin.math.abs(dy) * 1.4f) {
                                    opened = true
                                    change.consume()
                                    focusManager.clearFocus(force = true)
                                    keyboardController?.hide()
                                    scope.launch { drawerState.open() }
                                    break
                                }
                            }
                        }
                    }
            ) {
                if (state.messages.isEmpty()) {
                    // 2B：空状态极简留白（无快捷胶囊）
                    AiMinimalEmptyState()
                } else {
                    LazyColumn(
                        state = listState,
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(
                            start = 18.dp,
                            end = 18.dp,
                            top = 16.dp,
                            bottom = 20.dp
                        ),
                        verticalArrangement = Arrangement.spacedBy(18.dp)
                    ) {
                        items(
                            items = state.messages,
                            key = { it.id }
                        ) { msg ->
                            val liveOverlay = if (
                                msg.status == AiMessageEntity.STATUS_STREAMING &&
                                state.streamingOverlay?.messageId == msg.id
                            ) {
                                state.streamingOverlay
                            } else {
                                null
                            }

                            if (msg.role == AiMessageEntity.ROLE_USER) {
                                val imageFiles = remember(msg.imageFileNamesJson) {
                                    AiImagePolicy.decodeFileNamesJson(msg.imageFileNamesJson)
                                }
                                UserMessageBubble(
                                    content = msg.content,
                                    imageFileNames = imageFiles,
                                    imageStore = viewModel.imageStore,
                                    onClickImage = { files, idx -> viewerState = files to idx }
                                )
                            } else {
                                AssistantMessageBlock(
                                    message = msg,
                                    liveOverlay = liveOverlay,
                                    validations = state.validationsByMessageId[msg.id].orEmpty(),
                                    isCommitting = state.committingMessageId == msg.id,
                                    destination = viewModel.resolveDestination(msg),
                                    accounts = state.accounts,
                                    categories = state.categories,
                                    checkinGoals = state.checkinGoals,
                                    onToggleItem = { pid ->
                                        viewModel.toggleProposalSelection(msg.id, pid)
                                    },
                                    onSaveEditedItem = { edited ->
                                        viewModel.saveEditedProposal(msg.id, edited)
                                    },
                                    onCommit = {
                                        viewModel.commitProposals(msg.id)
                                    },
                                    onNavigateToDestination = { dest ->
                                        AiAssistantNavigation.navigateToDestination(dest)
                                    }
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    if (showDatePicker) {
        ReferenceDatePickerDialog(
            initialDateIso = state.referenceDateIso,
            onDismiss = { showDatePicker = false },
            onConfirm = { newIso ->
                viewModel.updateReferenceDate(newIso)
                showDatePicker = false
            }
        )
    }

    viewerState?.let { (files, idx) ->
        AiImageViewerDialog(
            fileNames = files,
            initialIndex = idx,
            imageStore = viewModel.imageStore,
            onDismiss = { viewerState = null }
        )
    }
}

/**
 * 1A 顶栏：左 ≡ 历史抽屉、中标题、右 + 新建 / × 关闭。
 */
@Composable
private fun AiChatTopBar(
    title: String,
    hasAnyPending: Boolean,
    onOpenDrawer: () -> Unit,
    onNewSession: () -> Unit,
    onClose: () -> Unit
) {
    Surface(
        color = MaterialTheme.colorScheme.background,
        tonalElevation = 0.dp
    ) {
        Column(modifier = Modifier.statusBarsPadding()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp)
                    .padding(horizontal = 4.dp)
            ) {
                Box(modifier = Modifier.align(Alignment.CenterStart)) {
                    IconButton(onClick = onOpenDrawer) {
                        Icon(
                            imageVector = Icons.Outlined.Menu,
                            contentDescription = "历史会话",
                            modifier = Modifier.size(22.dp)
                        )
                    }
                    if (hasAnyPending) {
                        Box(
                            modifier = Modifier
                                .align(Alignment.TopEnd)
                                .padding(top = 10.dp, end = 10.dp)
                                .size(8.dp)
                                .clip(CircleShape)
                                .background(AmberBadgeColor)
                        )
                    }
                }

                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium.copy(
                        fontSize = 16.sp,
                        letterSpacing = 0.1.sp
                    ),
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = TextAlign.Center,
                    modifier = Modifier
                        .align(Alignment.Center)
                        .padding(horizontal = 96.dp)
                )

                Row(
                    modifier = Modifier.align(Alignment.CenterEnd),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(onClick = onNewSession) {
                        Icon(
                            imageVector = Icons.Outlined.Add,
                            contentDescription = "新建对话",
                            modifier = Modifier.size(22.dp)
                        )
                    }
                    IconButton(onClick = onClose) {
                        Icon(
                            imageVector = Icons.Outlined.Close,
                            contentDescription = "关闭",
                            modifier = Modifier.size(22.dp)
                        )
                    }
                }
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.28f))
        }
    }
}

/**
 * 2B 空状态极简留白（无快捷胶囊）。
 */
@Composable
private fun AiMinimalEmptyState() {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 32.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Icon(
                imageVector = Icons.Outlined.AutoAwesome,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary.copy(alpha = 0.65f),
                modifier = Modifier.size(30.dp)
            )
            Text(
                text = "需要我为你做些什么？",
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.85f)
            )
        }
    }
}

@Composable
private fun UserMessageBubble(
    content: String,
    imageFileNames: List<String>,
    imageStore: AiImageStore,
    onClickImage: (List<String>, Int) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.End
    ) {
        Column(
            modifier = Modifier.widthIn(max = 296.dp),
            horizontalAlignment = Alignment.End,
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            if (imageFileNames.isNotEmpty()) {
                if (imageFileNames.size == 1) {
                    AiImageThumbnail(
                        fileName = imageFileNames[0],
                        imageStore = imageStore,
                        modifier = Modifier
                            .size(164.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .clickable { onClickImage(imageFileNames, 0) }
                    )
                } else {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        imageFileNames.forEachIndexed { idx, fileName ->
                            AiImageThumbnail(
                                fileName = fileName,
                                imageStore = imageStore,
                                modifier = Modifier
                                    .size(88.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .clickable { onClickImage(imageFileNames, idx) }
                            )
                        }
                    }
                }
            }

            if (content.isNotBlank()) {
                Surface(
                    shape = RoundedCornerShape(
                        topStart = 18.dp,
                        topEnd = 18.dp,
                        bottomStart = 18.dp,
                        bottomEnd = 6.dp
                    ),
                    color = MaterialTheme.colorScheme.primaryContainer
                ) {
                    Text(
                        text = content,
                        style = TextStyle(
                            fontSize = 15.sp,
                            lineHeight = 22.sp,
                            letterSpacing = 0.1.sp,
                            color = MaterialTheme.colorScheme.onPrimaryContainer
                        ),
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 9.dp)
                    )
                }
            }
        }
    }
}

/**
 * 3C AI 消息块：全宽无边框自然语言正文（支持 Markdown 排版）+ 下方带左侧主题强调色条的独立提案卡片。
 */
@Composable
private fun AssistantMessageBlock(
    message: AiMessageEntity,
    liveOverlay: AiStreamingUiOverlay?,
    validations: Map<String, ProposalValidationResult>,
    isCommitting: Boolean,
    destination: ProposalDestination?,
    accounts: List<com.example.focusreminder.core.database.BookAccountEntity>,
    categories: List<com.example.focusreminder.core.database.BookCategoryEntity>,
    checkinGoals: List<com.example.focusreminder.core.database.FocusCheckinGoalEntity>,
    onToggleItem: (proposalId: String) -> Unit,
    onSaveEditedItem: (ProposalItem) -> Unit,
    onCommit: () -> Unit,
    onNavigateToDestination: (ProposalDestination) -> Unit
) {
    val displayText = liveOverlay?.displayText ?: message.content
    val isStreaming = message.status == AiMessageEntity.STATUS_STREAMING
    val isReceivingProposals = liveOverlay?.isReceivingProposals == true

    val envelope = remember(message.proposalsJson) {
        ProposalEnvelopeCodec.decodeEnvelope(message.proposalsJson)
    }
    val proposalStatus = remember(message.proposalStatus) {
        ProposalCardStatus.fromDb(message.proposalStatus)
    }

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // 全宽无边框 Markdown 正文
        if (displayText.isNotBlank()) {
            AiMarkdownText(
                markdown = displayText,
                isStreaming = isStreaming,
                modifier = Modifier.fillMaxWidth()
            )
        } else if (isStreaming) {
            Text(
                text = "思考中…",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        if (isStreaming && isReceivingProposals) {
            Text(
                text = "正在整理待确认操作卡片…",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.primary
            )
        }

        if (message.status == AiMessageEntity.STATUS_CANCELLED) {
            Text(
                text = "已停止生成",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        if (!message.errorMessage.isNullOrBlank()) {
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.7f),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = message.errorMessage,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onErrorContainer,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                )
            }
        }

        // 下方独立提案卡片（3C）
        if (envelope != null && envelope.proposals.isNotEmpty() && proposalStatus != null) {
            AiProposalCard(
                envelope = envelope,
                status = proposalStatus,
                validations = validations,
                isCommitting = isCommitting,
                destination = destination,
                accounts = accounts,
                categories = categories,
                checkinGoals = checkinGoals,
                onToggleItem = onToggleItem,
                onSaveEditedItem = onSaveEditedItem,
                onCommit = onCommit,
                onNavigateToDestination = onNavigateToDestination
            )
        }
    }
}

/**
 * 5A 双行输入栏 + 11A 上下文胶囊 + v2.14.0 多图预览条与双模切换：
 * - 预览条（有图或处理中才显示）：横向缩略图（点开全屏，右上角 × 移除）+ 右侧「传原图 / 本地文字」模式胶囊；
 * - 上行：1–5 行自适应文本输入；
 * - 下行左：上下文胶囊（点主体弹菜单原地切模块/参考日期，点 × 取消模块绑定）+ 图片识别菜单（相册多选/拍照）；
 * - 下行右：发送 / 停止按钮（支持仅发图激活发送）。
 */
@Composable
private fun AiDualRowInputBar(
    text: String,
    onTextChange: (String) -> Unit,
    contextModule: AiContextTab?,
    referenceDateIso: String,
    isStreaming: Boolean,
    pendingImageFiles: List<String>,
    isStagingImages: Boolean,
    imageSendMode: AiImageSendMode,
    imageStore: AiImageStore,
    onClearContextModule: () -> Unit,
    onSelectContextModule: (AiContextTab?) -> Unit,
    onSelectQuickDate: (String) -> Unit,
    onOpenCustomDatePicker: () -> Unit,
    onPickFromGallery: () -> Unit,
    onCapturePhoto: () -> Unit,
    onRemovePendingImage: (String) -> Unit,
    onToggleImageSendMode: () -> Unit,
    onPreviewPendingImage: (List<String>, Int) -> Unit,
    onSend: () -> Unit,
    onStop: () -> Unit
) {
    var showContextMenu by remember { mutableStateOf(false) }
    var showImageMenu by remember { mutableStateOf(false) }
    val canAddMoreImages = pendingImageFiles.size < AiImagePolicy.MAX_IMAGES_PER_MESSAGE && !isStagingImages

    Surface(
        color = MaterialTheme.colorScheme.background,
        tonalElevation = 0.dp
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .imePadding()
                .padding(start = 14.dp, end = 14.dp, top = 6.dp, bottom = 10.dp)
        ) {
            Surface(
                shape = RoundedCornerShape(22.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                border = BorderStroke(
                    width = 1.dp,
                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)
                ),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 16.dp, end = 12.dp, top = 12.dp, bottom = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    // v2.14.0：待发图片预览条（多张缩略图 + 模式切换胶囊）
                    if (pendingImageFiles.isNotEmpty() || isStagingImages) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            LazyRow(
                                modifier = Modifier.weight(1f),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                itemsIndexed(
                                    items = pendingImageFiles,
                                    key = { _, fileName -> fileName }
                                ) { idx, fileName ->
                                    Box(modifier = Modifier.size(56.dp)) {
                                        AiImageThumbnail(
                                            fileName = fileName,
                                            imageStore = imageStore,
                                            modifier = Modifier
                                                .fillMaxSize()
                                                .clip(RoundedCornerShape(10.dp))
                                                .clickable { onPreviewPendingImage(pendingImageFiles, idx) }
                                        )
                                        Box(
                                            modifier = Modifier
                                                .align(Alignment.TopEnd)
                                                .padding(2.dp)
                                                .size(18.dp)
                                                .clip(CircleShape)
                                                .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.88f))
                                                .clickable { onRemovePendingImage(fileName) },
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Icon(
                                                imageVector = Icons.Outlined.Close,
                                                contentDescription = "移除图片",
                                                tint = MaterialTheme.colorScheme.onSurface,
                                                modifier = Modifier.size(12.dp)
                                            )
                                        }
                                    }
                                }
                                if (isStagingImages) {
                                    item(key = "staging_indicator") {
                                        Box(
                                            modifier = Modifier
                                                .size(56.dp)
                                                .clip(RoundedCornerShape(10.dp))
                                                .background(MaterialTheme.colorScheme.surfaceContainerHigh),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            CircularProgressIndicator(
                                                modifier = Modifier.size(18.dp),
                                                strokeWidth = 2.dp
                                            )
                                        }
                                    }
                                }
                            }

                            // 双模快捷切换胶囊（传原图 ⇄ 本地文字）
                            val modeBg = if (imageSendMode == AiImageSendMode.VISION) {
                                MaterialTheme.colorScheme.primaryContainer
                            } else {
                                MaterialTheme.colorScheme.tertiaryContainer
                            }
                            val modeFg = if (imageSendMode == AiImageSendMode.VISION) {
                                MaterialTheme.colorScheme.onPrimaryContainer
                            } else {
                                MaterialTheme.colorScheme.onTertiaryContainer
                            }
                            Surface(
                                shape = RoundedCornerShape(999.dp),
                                color = modeBg
                            ) {
                                Text(
                                    text = imageSendMode.shortLabel,
                                    style = MaterialTheme.typography.labelMedium.copy(
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Medium
                                    ),
                                    color = modeFg,
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(999.dp))
                                        .clickable(onClick = onToggleImageSendMode)
                                        .padding(horizontal = 10.dp, vertical = 6.dp)
                                )
                            }
                        }
                    }

                    // 上行：1–5 行自适应输入框
                    val inputStyle = TextStyle(
                        fontSize = 15.sp,
                        lineHeight = 22.sp,
                        letterSpacing = 0.1.sp,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(end = 4.dp)
                    ) {
                        if (text.isEmpty()) {
                            Text(
                                text = "输入消息……",
                                style = inputStyle.copy(
                                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.65f)
                                )
                            )
                        }
                        BasicTextField(
                            value = text,
                            onValueChange = onTextChange,
                            textStyle = inputStyle,
                            cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                            minLines = 1,
                            maxLines = 5,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }

                    // 下行：左上下文胶囊 + 图片识别入口，右发送/停止
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            // 11A 上下文胶囊
                            Box {
                                ContextCapsule(
                                    contextModule = contextModule,
                                    referenceDateIso = referenceDateIso,
                                    onClickBody = { showContextMenu = true },
                                    onClearModule = onClearContextModule
                                )

                                DropdownMenu(
                                    expanded = showContextMenu,
                                    onDismissRequest = { showContextMenu = false }
                                ) {
                                    Text(
                                        text = "切换模块上下文",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                                    )
                                    val moduleChoices: List<Pair<String, AiContextTab?>> = listOf(
                                        "全局" to null,
                                        "记账" to AiContextTab.BOOKKEEPING,
                                        "日历" to AiContextTab.CALENDAR,
                                        "监控" to AiContextTab.MONITOR,
                                        "专注" to AiContextTab.FOCUS,
                                        "统计" to AiContextTab.STATS
                                    )
                                    moduleChoices.forEach { (label, mod) ->
                                        val selected = contextModule == mod
                                        DropdownMenuItem(
                                            text = {
                                                Text(
                                                    text = if (selected) "✓ $label" else label,
                                                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal
                                                )
                                            },
                                            onClick = {
                                                onSelectContextModule(mod)
                                                showContextMenu = false
                                            }
                                        )
                                    }

                                    HorizontalDivider()

                                    Text(
                                        text = "参考日期",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                                    )
                                    val today = LocalDate.now()
                                    val fmt = DateTimeFormatter.ISO_LOCAL_DATE
                                    listOf(
                                        "今天 (${today.monthValue}/${today.dayOfMonth})" to today.format(fmt),
                                        "明天 (${today.plusDays(1).monthValue}/${today.plusDays(1).dayOfMonth})" to today.plusDays(1).format(fmt),
                                        "昨天 (${today.minusDays(1).monthValue}/${today.minusDays(1).dayOfMonth})" to today.minusDays(1).format(fmt)
                                    ).forEach { (label, iso) ->
                                        val selected = referenceDateIso == iso
                                        DropdownMenuItem(
                                            text = {
                                                Text(
                                                    text = if (selected) "✓ $label" else label,
                                                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal
                                                )
                                            },
                                            onClick = {
                                                onSelectQuickDate(iso)
                                                showContextMenu = false
                                            }
                                        )
                                    }
                                    DropdownMenuItem(
                                        text = { Text("选择其他日期…") },
                                        leadingIcon = {
                                            Icon(
                                                Icons.Outlined.CalendarToday,
                                                contentDescription = null,
                                                modifier = Modifier.size(16.dp)
                                            )
                                        },
                                        onClick = {
                                            showContextMenu = false
                                            onOpenCustomDatePicker()
                                        }
                                    )
                                }
                            }

                            // 5A 图片识别入口（相册多选 / 拍照）
                            Box {
                                IconButton(
                                    onClick = { showImageMenu = true },
                                    enabled = !isStreaming,
                                    modifier = Modifier.size(34.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.DocumentScanner,
                                        contentDescription = "添加图片",
                                        tint = if (pendingImageFiles.isNotEmpty()) {
                                            MaterialTheme.colorScheme.primary
                                        } else {
                                            MaterialTheme.colorScheme.onSurfaceVariant
                                        },
                                        modifier = Modifier.size(19.dp)
                                    )
                                }

                                DropdownMenu(
                                    expanded = showImageMenu,
                                    onDismissRequest = { showImageMenu = false }
                                ) {
                                    if (pendingImageFiles.isNotEmpty()) {
                                        Text(
                                            text = "已附 ${pendingImageFiles.size}/${AiImagePolicy.MAX_IMAGES_PER_MESSAGE} 张",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                                        )
                                    }
                                    DropdownMenuItem(
                                        text = { Text("从相册选择（最多 ${AiImagePolicy.MAX_IMAGES_PER_MESSAGE} 张）") },
                                        leadingIcon = {
                                            Icon(
                                                imageVector = Icons.Outlined.PhotoLibrary,
                                                contentDescription = null,
                                                modifier = Modifier.size(18.dp)
                                            )
                                        },
                                        enabled = canAddMoreImages,
                                        onClick = {
                                            showImageMenu = false
                                            onPickFromGallery()
                                        }
                                    )
                                    DropdownMenuItem(
                                        text = { Text("拍照") },
                                        leadingIcon = {
                                            Icon(
                                                imageVector = Icons.Outlined.PhotoCamera,
                                                contentDescription = null,
                                                modifier = Modifier.size(18.dp)
                                            )
                                        },
                                        enabled = canAddMoreImages,
                                        onClick = {
                                            showImageMenu = false
                                            onCapturePhoto()
                                        }
                                    )
                                }
                            }
                        }

                        // 右侧：发送 / 停止按钮
                        if (isStreaming) {
                            FilledIconButton(
                                onClick = onStop,
                                modifier = Modifier.size(36.dp),
                                colors = IconButtonDefaults.filledIconButtonColors(
                                    containerColor = MaterialTheme.colorScheme.errorContainer,
                                    contentColor = MaterialTheme.colorScheme.onErrorContainer
                                )
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.Stop,
                                    contentDescription = "停止生成",
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        } else {
                            FilledIconButton(
                                onClick = onSend,
                                enabled = !isStagingImages && (text.isNotBlank() || pendingImageFiles.isNotEmpty()),
                                modifier = Modifier.size(36.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Outlined.Send,
                                    contentDescription = "发送",
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ContextCapsule(
    contextModule: AiContextTab?,
    referenceDateIso: String,
    onClickBody: () -> Unit,
    onClearModule: () -> Unit
) {
    val dateShort = remember(referenceDateIso) { formatShortReferenceDate(referenceDateIso) }
    val label = if (contextModule != null) {
        "${contextModule.label} · $dateShort"
    } else {
        dateShort
    }

    Surface(
        shape = RoundedCornerShape(999.dp),
        color = if (contextModule != null) {
            MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.72f)
        } else {
            MaterialTheme.colorScheme.surfaceContainerHigh
        }
    ) {
        Row(
            modifier = Modifier
                .clip(RoundedCornerShape(999.dp))
                .clickable(onClick = onClickBody)
                .padding(start = 10.dp, end = if (contextModule != null) 5.dp else 10.dp, top = 5.dp, bottom = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            Icon(
                imageVector = Icons.Outlined.Tune,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.85f),
                modifier = Modifier.size(14.dp)
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium.copy(
                    fontSize = 12.5.sp,
                    letterSpacing = 0.1.sp
                ),
                color = MaterialTheme.colorScheme.onSecondaryContainer,
                maxLines = 1
            )
            if (contextModule != null) {
                Box(
                    modifier = Modifier
                        .size(18.dp)
                        .clip(CircleShape)
                        .clickable(onClick = onClearModule),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Close,
                        contentDescription = "取消模块上下文",
                        tint = MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.8f),
                        modifier = Modifier.size(12.dp)
                    )
                }
            }
        }
    }
}

/**
 * 6B 历史会话抽屉：按最近活跃倒序，未确认提案标琥珀色角标。
 */
@Composable
private fun AiSessionHistoryDrawer(
    sessions: List<AiSessionEntity>,
    activeSessionId: String?,
    onNewSession: () -> Unit,
    onSelectSession: (String) -> Unit,
    onDeleteSession: (String) -> Unit
) {
    ModalDrawerSheet(
        modifier = Modifier
            .widthIn(max = 310.dp)
            .fillMaxHeight()
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(horizontal = 12.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "历史对话",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold
                )
                TextButton(onClick = onNewSession) {
                    Icon(
                        Icons.Outlined.Add,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(Modifier.width(4.dp))
                    Text("新对话")
                }
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))

            if (sessions.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "暂无历史会话",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            } else {
                LazyColumn(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    items(sessions, key = { it.id }) { session ->
                        val isSelected = session.id == activeSessionId
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = if (isSelected) {
                                MaterialTheme.colorScheme.secondaryContainer
                            } else {
                                Color.Transparent
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .clickable { onSelectSession(session.id) }
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 10.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(
                                    modifier = Modifier.weight(1f),
                                    verticalArrangement = Arrangement.spacedBy(3.dp)
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        // 6B 未确认提案琥珀色角标
                                        if (session.hasPendingProposals) {
                                            Box(
                                                modifier = Modifier
                                                    .size(8.dp)
                                                    .clip(CircleShape)
                                                    .background(AmberBadgeColor)
                                            )
                                        }
                                        Text(
                                            text = session.title,
                                            style = MaterialTheme.typography.bodyMedium,
                                            fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    val subtitle = buildString {
                                        if (session.isStreaming) {
                                            append("生成中… · ")
                                        } else if (session.hasPendingProposals) {
                                            append("有待确认提案 · ")
                                        }
                                        append(formatSessionTime(session.updatedAt))
                                    }
                                    Text(
                                        text = subtitle,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = if (session.hasPendingProposals) {
                                            Color(0xFFB45309)
                                        } else {
                                            MaterialTheme.colorScheme.onSurfaceVariant
                                        }
                                    )
                                }
                                IconButton(
                                    onClick = { onDeleteSession(session.id) },
                                    modifier = Modifier.size(32.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.DeleteOutline,
                                        contentDescription = "删除会话",
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ReferenceDatePickerDialog(
    initialDateIso: String,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit
) {
    val initialDate = remember(initialDateIso) {
        runCatching { LocalDate.parse(initialDateIso) }.getOrElse { LocalDate.now() }
    }
    val initialMillis = remember(initialDate) {
        initialDate.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
    }
    val cfgLocale = LocalConfiguration.current.locales[0]
    val pickerLocale = remember(cfgLocale) {
        if (cfgLocale.language == "zh") Locale.TAIWAN else cfgLocale
    }
    val pickerState = remember(pickerLocale, initialMillis) {
        DatePickerState(
            locale = pickerLocale,
            initialSelectedDateMillis = initialMillis
        )
    }
    DatePickerDialog(
        onDismissRequest = onDismiss,
        confirmButton = {
            TextButton(
                onClick = {
                    val millis = pickerState.selectedDateMillis ?: initialMillis
                    val date = Instant.ofEpochMilli(millis).atZone(ZoneOffset.UTC).toLocalDate()
                    onConfirm(date.format(DateTimeFormatter.ISO_LOCAL_DATE))
                }
            ) { Text("确定") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("取消") }
        }
    ) {
        DatePicker(state = pickerState)
    }
}

private fun formatShortReferenceDate(iso: String): String {
    val date = runCatching { LocalDate.parse(iso) }.getOrNull() ?: return iso
    val today = LocalDate.now()
    return when (date) {
        today -> "今天"
        today.plusDays(1) -> "明天"
        today.minusDays(1) -> "昨天"
        else -> "${date.monthValue}/${date.dayOfMonth}"
    }
}

private fun formatSessionTime(millis: Long): String {
    val zone = ZoneId.systemDefault()
    val zdt = Instant.ofEpochMilli(millis).atZone(zone)
    val today = LocalDate.now(zone)
    return if (zdt.toLocalDate() == today) {
        zdt.format(DateTimeFormatter.ofPattern("HH:mm"))
    } else {
        zdt.format(DateTimeFormatter.ofPattern("MM-dd HH:mm"))
    }
}
