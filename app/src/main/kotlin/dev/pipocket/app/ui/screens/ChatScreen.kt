package dev.pipocket.app.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AddComment
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.Compress
import androidx.compose.material.icons.rounded.Hub
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Menu
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import dev.pipocket.app.ui.AppUiState
import dev.pipocket.app.ui.components.DisplayTurnItem
import dev.pipocket.app.ui.components.MarkdownText
import dev.pipocket.app.ui.components.ProcessStep
import dev.pipocket.app.ui.components.TurnProcessSection
import dev.pipocket.app.ui.components.buildDisplayItems
import dev.pipocket.app.ui.components.currentActivityLabel
import dev.pipocket.app.ui.theme.AccentSoft
import dev.pipocket.app.ui.theme.AmberSoft
import dev.pipocket.app.ui.theme.AmberWarn
import dev.pipocket.app.ui.theme.AppRadius
import dev.pipocket.app.ui.theme.AppSpace
import dev.pipocket.app.ui.theme.EmeraldAccent
import dev.pipocket.app.ui.theme.RoseError
import dev.pipocket.app.ui.theme.SlateBg
import dev.pipocket.app.ui.theme.SlateBorder
import dev.pipocket.app.ui.theme.SlateSurface
import dev.pipocket.app.ui.theme.SlateSurfaceHigh
import dev.pipocket.app.ui.theme.TextMuted
import dev.pipocket.app.ui.theme.TextPrimary
import dev.pipocket.app.ui.theme.TextSecondary
import dev.pipocket.rpc.ChatEntry
import dev.pipocket.rpc.ModelInfo
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChatScreen(
    state: AppUiState,
    onOpenDrawer: () -> Unit,
    onOpenHostSettings: () -> Unit,
    onReconnect: () -> Unit,
    onSendPrompt: (String, String?) -> Unit,
    onAbort: () -> Unit,
    onNewSession: () -> Unit,
    onSwitchModel: (ModelInfo) -> Unit,
    onReloadModels: () -> Unit,
    onOpenProviderManager: () -> Unit,
    onSetThinking: (String) -> Unit,
    onCompact: () -> Unit,
    onUiConfirm: (Boolean) -> Unit,
    onUiValue: (String) -> Unit,
    onUiCancel: () -> Unit,
) {
    var input by remember { mutableStateOf("") }
    var inputFocused by remember { mutableStateOf(false) }
    var showModelSheet by remember { mutableStateOf(false) }
    var showPlusMenu by remember { mutableStateOf(false) }
    var modelSearch by remember { mutableStateOf("") }
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()
    val focusManager = LocalFocusManager.current
    val keyboardController = LocalSoftwareKeyboardController.current
    val lifecycleOwner = LocalLifecycleOwner.current

    // Clear composer focus when app moves to background so returning never pops up the keyboard.
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP) {
                focusManager.clearFocus(force = true)
                keyboardController?.hide()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val entries = state.transcript.entries
    val isRunning = state.transcript.isAgentRunning
    val isCompacting = state.transcript.isCompacting
    val displayItems = remember(entries, isRunning) { buildDisplayItems(entries, isRunning) }
    val activityLabel = remember(entries, isRunning, isCompacting) {
        currentActivityLabel(entries, isRunning, isCompacting)
    }

    var followTail by remember { mutableStateOf(true) }
    val isAtBottom by remember {
        derivedStateOf {
            val info = listState.layoutInfo
            if (info.totalItemsCount == 0) return@derivedStateOf true
            val last = info.visibleItemsInfo.lastOrNull() ?: return@derivedStateOf true
            last.index >= info.totalItemsCount - 1 &&
                last.offset + last.size + info.afterContentPadding <= info.viewportEndOffset + 80
        }
    }

    // Track user scrolling: pause tail-follow when scrolled up, resume when back at the bottom.
    LaunchedEffect(listState.isScrollInProgress, isAtBottom) {
        if (listState.isScrollInProgress && !isAtBottom) {
            followTail = false
        } else if (!listState.isScrollInProgress && isAtBottom) {
            followTail = true
        }
    }

    val tailKey = remember(displayItems) {
        val last = displayItems.lastOrNull()
        val measure = when (last) {
            is DisplayTurnItem.Reply -> last.text.length + (if (last.errorMessage != null) 1 else 0)
            is DisplayTurnItem.Process -> last.steps.sumOf { step ->
                when (step) {
                    is ProcessStep.Tool -> step.execution.output.length + step.execution.status.ordinal
                    is ProcessStep.Thinking -> step.text.length
                    is ProcessStep.Narration -> step.text.length
                }
            }
            else -> displayItems.size
        }
        (last?.id ?: "") to measure
    }

    // Scroll by exact bottom delta so tall streaming replies never snap back up to their top edge.
    LaunchedEffect(displayItems.size, tailKey, followTail) {
        if (!followTail || listState.isScrollInProgress || displayItems.isEmpty()) return@LaunchedEffect
        withFrameNanos { }
        if (!followTail || listState.isScrollInProgress) return@LaunchedEffect
        val info = listState.layoutInfo
        val lastIndex = info.totalItemsCount - 1
        if (lastIndex < 0) return@LaunchedEffect
        val lastVisible = info.visibleItemsInfo.lastOrNull()
        if (lastVisible == null || lastVisible.index < lastIndex) {
            listState.scrollToItem(lastIndex)
            withFrameNanos { }
        }
        if (!followTail || listState.isScrollInProgress) return@LaunchedEffect
        val updated = listState.layoutInfo
        val target = updated.visibleItemsInfo.lastOrNull { it.index == lastIndex }
        if (target != null) {
            val delta = (target.offset + target.size + updated.afterContentPadding) - updated.viewportEndOffset
            if (delta > 0) {
                listState.scrollBy(delta.toFloat())
            }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(SlateBg)
            .imePadding(),
    ) {
        // Minimal top header (no heavy colored ribbon or stacked chip bar)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = AppSpace.md, vertical = AppSpace.sm),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(SlateSurface)
                    .border(1.dp, SlateBorder.copy(alpha = 0.7f), CircleShape)
                    .clickable(onClick = onOpenDrawer),
                contentAlignment = Alignment.Center,
            ) {
                Icon(Icons.Rounded.Menu, contentDescription = "打开菜单", tint = TextPrimary, modifier = Modifier.size(20.dp))
                if (state.hasProviderWarning) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(8.dp)
                            .size(7.dp)
                            .clip(CircleShape)
                            .background(AmberWarn),
                    )
                }
            }

            Column(
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(AppRadius.md))
                    .clickable(onClick = onOpenDrawer)
                    .padding(horizontal = 4.dp, vertical = 2.dp),
            ) {
                Text(
                    text = state.activeProject?.name ?: state.savedProfile?.label ?: "Pi Pocket",
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                ) {
                    val (dotColor, statusText) = when {
                        state.isConnecting -> AmberWarn to "连接服务器…"
                        state.isStartingRpc -> AmberWarn to "启动 pi…"
                        isCompacting -> AmberWarn to "压缩中…"
                        isRunning -> EmeraldAccent to "运行中"
                        state.rpcConnected -> EmeraldAccent to "就绪"
                        state.isConnected -> TextMuted to "待选择项目"
                        else -> RoseError to "未连接"
                    }
                    Box(
                        modifier = Modifier
                            .size(6.dp)
                            .clip(CircleShape)
                            .background(dotColor),
                    )
                    Text(
                        text = statusText,
                        fontSize = 11.sp,
                        color = if (isRunning) EmeraldAccent else TextSecondary,
                        maxLines = 1,
                    )
                }
            }

            // Combined Model + Thinking pill (capped so project title stays legible)
            val m = state.currentModel
            val modelLabel = if (m != null && m.id != "unknown") {
                val base = m.displayName
                if (state.thinkingLevel != "off") "$base · ${state.thinkingLevel}" else base
            } else {
                "选模型"
            }
            val missingModels = state.availableModels.isEmpty() && state.rpcConnected
            Row(
                modifier = Modifier
                    .height(36.dp)
                    .widthIn(max = 152.dp)
                    .clip(CircleShape)
                    .background(if (missingModels) AmberSoft else SlateSurface)
                    .border(
                        1.dp,
                        if (missingModels) AmberWarn.copy(alpha = 0.45f) else SlateBorder.copy(alpha = 0.7f),
                        CircleShape,
                    )
                    .clickable { showModelSheet = true }
                    .padding(horizontal = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                if (missingModels) {
                    Box(
                        modifier = Modifier
                            .size(6.dp)
                            .clip(CircleShape)
                            .background(AmberWarn),
                    )
                    Spacer(Modifier.width(2.dp))
                }
                Text(
                    text = modelLabel,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Medium,
                    color = if (missingModels) AmberWarn else TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
                Icon(
                    imageVector = Icons.Rounded.KeyboardArrowDown,
                    contentDescription = "切换模型",
                    tint = TextSecondary,
                    modifier = Modifier.size(16.dp),
                )
            }

            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(SlateSurface)
                    .border(1.dp, SlateBorder.copy(alpha = 0.7f), CircleShape)
                    .clickable(enabled = state.rpcConnected || state.activeProject != null, onClick = onNewSession),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    Icons.Rounded.AddComment,
                    contentDescription = "新会话",
                    tint = if (state.rpcConnected) TextPrimary else TextMuted,
                    modifier = Modifier.size(18.dp),
                )
            }
        }

        state.transcript.retryStatus?.let { retry ->
            Text(
                text = retry,
                fontSize = 11.sp,
                color = AmberWarn,
                modifier = Modifier
                    .fillMaxWidth()
                    .background(AmberSoft)
                    .padding(horizontal = AppSpace.gutter, vertical = 5.dp),
            )
        }

        // Message canvas
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
        ) {
            when {
                state.isConnecting || state.isStartingRpc -> {
                    Column(
                        modifier = Modifier.align(Alignment.Center),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        CircularProgressIndicator(
                            color = EmeraldAccent,
                            strokeWidth = 2.5.dp,
                            modifier = Modifier.size(28.dp),
                        )
                        Text(
                            text = if (state.isConnecting) "正在连接服务器…" else "正在启动 pi --mode rpc…",
                            fontSize = 13.sp,
                            color = TextSecondary,
                        )
                    }
                }

                !state.isConnected -> {
                    Column(
                        modifier = Modifier
                            .align(Alignment.Center)
                            .padding(horizontal = 28.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Text("尚未连接到服务器", fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = TextPrimary)
                        Text(
                            text = "检查网络或 SSH 密钥配置后点击重连。",
                            fontSize = 13.sp,
                            color = TextSecondary,
                            textAlign = TextAlign.Center,
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Button(
                                onClick = onReconnect,
                                shape = CircleShape,
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = EmeraldAccent,
                                    contentColor = Color(0xFF0B1F1C),
                                ),
                            ) { Text("重试连接", fontWeight = FontWeight.SemiBold) }
                            OutlinedButton(onClick = onOpenHostSettings, shape = CircleShape) {
                                Text("服务器设置", color = TextPrimary)
                            }
                        }
                    }
                }

                state.activeProject == null -> {
                    Column(
                        modifier = Modifier
                            .align(Alignment.Center)
                            .padding(horizontal = 28.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Text("还没有项目目录", fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = TextPrimary)
                        Text(
                            text = "打开左侧抽屉创建一个项目目录，即可开始与 Pi 对话。",
                            fontSize = 13.sp,
                            color = TextSecondary,
                            textAlign = TextAlign.Center,
                        )
                        Button(
                            onClick = onOpenDrawer,
                            shape = CircleShape,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = EmeraldAccent,
                                contentColor = Color(0xFF0B1F1C),
                            ),
                        ) { Text("打开项目菜单", fontWeight = FontWeight.SemiBold) }
                    }
                }

                displayItems.isEmpty() -> {
                    Column(
                        modifier = Modifier
                            .align(Alignment.Center)
                            .padding(horizontal = 28.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .size(52.dp)
                                .clip(RoundedCornerShape(AppRadius.md))
                                .background(SlateSurface)
                                .border(1.dp, SlateBorder, RoundedCornerShape(AppRadius.md)),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = "π",
                                fontSize = 26.sp,
                                fontWeight = FontWeight.Bold,
                                fontFamily = FontFamily.Serif,
                                color = EmeraldAccent,
                            )
                        }
                        Text(
                            text = state.activeProject.name,
                            fontSize = 17.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = TextPrimary,
                        )
                        Text(
                            text = "发送消息开始与服务器上的 Pi 对话",
                            fontSize = 13.sp,
                            color = TextSecondary,
                        )
                        if (state.availableModels.isEmpty() && state.rpcConnected) {
                            Row(
                                modifier = Modifier
                                    .padding(top = 6.dp)
                                    .clip(CircleShape)
                                    .background(AmberSoft)
                                    .border(1.dp, AmberWarn.copy(alpha = 0.4f), CircleShape)
                                    .clickable { onOpenProviderManager() }
                                    .padding(horizontal = 14.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Icon(Icons.Rounded.Hub, null, tint = AmberWarn, modifier = Modifier.size(15.dp))
                                Text(
                                    text = if (state.hasProviderWarning) "中转站缺少环境变量 · 点此修复" else "暂无可用模型 · 添加中转站",
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Medium,
                                    color = AmberWarn,
                                )
                            }
                        }
                    }
                }

                else -> {
                    LazyColumn(
                        state = listState,
                        contentPadding = PaddingValues(
                            start = AppSpace.gutter,
                            end = AppSpace.gutter,
                            top = AppSpace.sm,
                            bottom = AppSpace.lg,
                        ),
                        modifier = Modifier.fillMaxSize(),
                    ) {
                        itemsIndexed(
                            items = displayItems,
                            key = { _, item -> item.id },
                            contentType = { _, item -> item::class },
                        ) { idx, item ->
                            val topGap = when {
                                idx == 0 -> 0.dp
                                item.startsNewTurn -> AppSpace.betweenTurns
                                else -> AppSpace.inTurn
                            }
                            Box(modifier = Modifier.padding(top = topGap)) {
                                when (item) {
                                    is DisplayTurnItem.User -> UserBubble(item.msg)
                                    is DisplayTurnItem.Process -> TurnProcessSection(item)
                                    is DisplayTurnItem.Reply -> AssistantReply(item)
                                    is DisplayTurnItem.Notice -> NoticePill(item.notice)
                                }
                            }
                        }
                    }
                }
            }

            // Floating jump-to-bottom button when scrolled up during streaming or reading history
            androidx.compose.animation.AnimatedVisibility(
                visible = displayItems.isNotEmpty() && !isAtBottom,
                enter = fadeIn() + scaleIn(initialScale = 0.85f),
                exit = fadeOut() + scaleOut(targetScale = 0.85f),
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(end = 16.dp, bottom = 10.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(36.dp)
                        .shadow(6.dp, CircleShape)
                        .clip(CircleShape)
                        .background(SlateSurfaceHigh)
                        .border(1.dp, SlateBorder, CircleShape)
                        .clickable {
                            followTail = true
                            scope.launch {
                                val lastIndex = listState.layoutInfo.totalItemsCount - 1
                                if (lastIndex >= 0) {
                                    listState.scrollToItem(lastIndex)
                                    withFrameNanos { }
                                    val info = listState.layoutInfo
                                    val target = info.visibleItemsInfo.lastOrNull { it.index == lastIndex }
                                    if (target != null) {
                                        val delta = (target.offset + target.size + info.afterContentPadding) - info.viewportEndOffset
                                        if (delta > 0) listState.scrollBy(delta.toFloat())
                                    }
                                }
                            }
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.ArrowDownward,
                        contentDescription = "回到底部",
                        tint = EmeraldAccent,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
        }

        // Live activity strip above the composer while running / compacting
        AnimatedVisibility(
            visible = activityLabel != null,
            enter = slideInVertically { it / 2 } + fadeIn(),
            exit = slideOutVertically { it / 2 } + fadeOut(),
        ) {
            ActivityStrip(label = activityLabel.orEmpty())
        }

        // Unified floating-style capsule composer (28dp radius, 1-6 lines auto-grow)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(
                    start = AppSpace.md,
                    end = AppSpace.md,
                    top = 6.dp,
                    bottom = AppSpace.md,
                )
                .clip(RoundedCornerShape(AppRadius.xl))
                .background(SlateSurface)
                .border(
                    1.dp,
                    if (inputFocused) EmeraldAccent.copy(alpha = 0.45f) else SlateBorder,
                    RoundedCornerShape(AppRadius.xl),
                )
                .padding(horizontal = 8.dp, vertical = 6.dp),
            verticalAlignment = Alignment.Bottom,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Box {
                Box(
                    modifier = Modifier
                        .size(36.dp)
                        .clip(CircleShape)
                        .background(SlateSurfaceHigh)
                        .clickable { showPlusMenu = true },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(Icons.Rounded.Add, contentDescription = "更多操作", tint = TextPrimary, modifier = Modifier.size(20.dp))
                }
                DropdownMenu(
                    expanded = showPlusMenu,
                    onDismissRequest = { showPlusMenu = false },
                    containerColor = SlateSurfaceHigh,
                ) {
                    val ctxPct = state.sessionStats?.contextUsage?.percent?.toInt()
                    DropdownMenuItem(
                        text = {
                            Text(
                                text = if (ctxPct != null) "压缩上下文 ($ctxPct%)" else "压缩上下文",
                                color = TextPrimary,
                                fontSize = 14.sp,
                            )
                        },
                        leadingIcon = { Icon(Icons.Rounded.Compress, null, tint = EmeraldAccent, modifier = Modifier.size(18.dp)) },
                        enabled = state.rpcConnected,
                        onClick = {
                            showPlusMenu = false
                            onCompact()
                        },
                    )
                    DropdownMenuItem(
                        text = { Text("管理中转站与模型", color = TextPrimary, fontSize = 14.sp) },
                        leadingIcon = { Icon(Icons.Rounded.Hub, null, tint = if (state.hasProviderWarning) AmberWarn else TextSecondary, modifier = Modifier.size(18.dp)) },
                        onClick = {
                            showPlusMenu = false
                            onOpenProviderManager()
                        },
                    )
                    DropdownMenuItem(
                        text = { Text("刷新模型列表", color = TextPrimary, fontSize = 14.sp) },
                        leadingIcon = { Icon(Icons.Rounded.Refresh, null, tint = TextSecondary, modifier = Modifier.size(18.dp)) },
                        enabled = state.rpcConnected,
                        onClick = {
                            showPlusMenu = false
                            onReloadModels()
                        },
                    )
                    DropdownMenuItem(
                        text = { Text("服务器设置", color = TextPrimary, fontSize = 14.sp) },
                        leadingIcon = { Icon(Icons.Rounded.Settings, null, tint = TextSecondary, modifier = Modifier.size(18.dp)) },
                        onClick = {
                            showPlusMenu = false
                            onOpenHostSettings()
                        },
                    )
                }
            }

            Box(
                modifier = Modifier
                    .weight(1f)
                    .padding(vertical = 8.dp),
                contentAlignment = Alignment.CenterStart,
            ) {
                if (input.isEmpty()) {
                    Text(
                        text = if (isRunning) "运行中：输入可插话 (Steer)…" else "给 Pi 发消息…",
                        fontSize = 14.sp,
                        color = TextMuted,
                    )
                }
                BasicTextField(
                    value = input,
                    onValueChange = { input = it },
                    textStyle = TextStyle(
                        color = TextPrimary,
                        fontSize = 14.sp,
                        lineHeight = 20.sp,
                    ),
                    maxLines = 6,
                    cursorBrush = SolidColor(EmeraldAccent),
                    modifier = Modifier
                        .fillMaxWidth()
                        .onFocusChanged { inputFocused = it.isFocused },
                )
            }

            val showStop = isRunning && input.isBlank()
            val canSend = input.isNotBlank() && state.rpcConnected && !state.isStartingRpc
            Box(
                modifier = Modifier
                    .size(36.dp)
                    .clip(CircleShape)
                    .background(
                        when {
                            showStop -> RoseError
                            canSend -> EmeraldAccent
                            else -> SlateSurfaceHigh
                        },
                    )
                    .clickable(enabled = showStop || canSend) {
                        if (showStop) {
                            onAbort()
                        } else {
                            val msg = input
                            input = ""
                            followTail = true
                            onSendPrompt(msg, if (isRunning) "steer" else null)
                        }
                    },
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = if (showStop) Icons.Rounded.Stop else Icons.Rounded.ArrowUpward,
                    contentDescription = if (showStop) "停止" else "发送",
                    tint = when {
                        showStop -> Color(0xFF2A090F)
                        canSend -> Color(0xFF0B1F1C)
                        else -> TextMuted
                    },
                    modifier = Modifier.size(19.dp),
                )
            }
        }
    }

    // Model & Thinking Sheet
    if (showModelSheet) {
        ModalBottomSheet(
            onDismissRequest = { showModelSheet = false },
            containerColor = SlateSurface,
            shape = RoundedCornerShape(topStart = AppRadius.xl, topEnd = AppRadius.xl),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = AppSpace.lg, vertical = AppSpace.sm),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("模型与思考", fontWeight = FontWeight.Bold, fontSize = 17.sp, color = TextPrimary)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        TextButton(
                            onClick = {
                                showModelSheet = false
                                onOpenProviderManager()
                            },
                        ) {
                            Text("管理中转站", fontSize = 13.sp, color = EmeraldAccent)
                        }
                        IconButton(onClick = onReloadModels, enabled = state.rpcConnected) {
                            Icon(Icons.Rounded.Refresh, "刷新模型列表", tint = EmeraldAccent)
                        }
                    }
                }

                if (state.availableThinkingLevels.size > 1 || state.thinkingLevel != "off") {
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        state.availableThinkingLevels.forEach { lvl ->
                            val selected = lvl == state.thinkingLevel
                            Box(
                                modifier = Modifier
                                    .clip(CircleShape)
                                    .background(if (selected) AccentSoft else SlateBg)
                                    .border(
                                        1.dp,
                                        if (selected) EmeraldAccent else SlateBorder,
                                        CircleShape,
                                    )
                                    .clickable { onSetThinking(lvl) }
                                    .padding(horizontal = 12.dp, vertical = 6.dp),
                            ) {
                                Text(
                                    text = "思考: $lvl",
                                    fontSize = 12.sp,
                                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                                    color = if (selected) EmeraldAccent else TextSecondary,
                                )
                            }
                        }
                    }
                }

                if (state.availableModels.size > 5) {
                    OutlinedTextField(
                        value = modelSearch,
                        onValueChange = { modelSearch = it },
                        placeholder = { Text("搜索 provider 或模型 ID") },
                        singleLine = true,
                        shape = RoundedCornerShape(AppRadius.md),
                        modifier = Modifier.fillMaxWidth(),
                    )
                }

                val filtered = state.availableModels.filter { m ->
                    val q = modelSearch.trim().lowercase()
                    q.isEmpty() ||
                        m.qualifiedId.lowercase().contains(q) ||
                        m.displayName.lowercase().contains(q)
                }

                if (filtered.isEmpty()) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = 24.dp)
                            .clip(RoundedCornerShape(AppRadius.lg))
                            .background(SlateBg)
                            .border(1.dp, SlateBorder, RoundedCornerShape(AppRadius.lg))
                            .padding(AppSpace.lg),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        val warningText = if (state.hasProviderWarning) {
                            "检测到已配置的中转站引用了未在非交互 SSH 中导出的环境变量（如 ~/.bashrc 中的 \$KEY），Pi 会隐藏其模型。点下方打开中转站，直接改成明文 Key 最简单。"
                        } else {
                            "点下方「管理中转站」添加 Base URL、明文 API Key 和模型，保存后会自动重载。"
                        }
                        Text(
                            text = if (state.availableModels.isEmpty()) "当前没有可用模型" else "没有匹配的模型",
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 14.sp,
                            color = TextPrimary,
                        )
                        Text(text = warningText, fontSize = 12.sp, lineHeight = 18.sp, color = TextSecondary)
                        Button(
                            onClick = {
                                showModelSheet = false
                                onOpenProviderManager()
                            },
                            shape = CircleShape,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = EmeraldAccent,
                                contentColor = Color(0xFF0B1F1C),
                            ),
                        ) {
                            Text("打开中转站管理", fontWeight = FontWeight.SemiBold)
                        }
                    }
                } else {
                    val grouped = filtered.groupBy { it.provider.ifBlank { "default" } }
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f, fill = false),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                        contentPadding = PaddingValues(bottom = 28.dp),
                    ) {
                        grouped.forEach { (provider, models) ->
                            item(key = "hdr-$provider") {
                                Text(
                                    text = provider,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    fontFamily = FontFamily.Monospace,
                                    color = TextMuted,
                                    modifier = Modifier.padding(top = 8.dp, bottom = 2.dp, start = 4.dp),
                                )
                            }
                            itemsIndexed(models, key = { _, m -> m.qualifiedId }) { _, m ->
                                val isCurrent = m.provider == state.currentModel?.provider &&
                                    m.id == state.currentModel?.id
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(AppRadius.md))
                                        .background(if (isCurrent) AccentSoft else SlateBg)
                                        .border(
                                            1.dp,
                                            if (isCurrent) EmeraldAccent else SlateBorder,
                                            RoundedCornerShape(AppRadius.md),
                                        )
                                        .clickable {
                                            onSwitchModel(m)
                                            showModelSheet = false
                                        }
                                        .padding(horizontal = 14.dp, vertical = 11.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = m.displayName,
                                            fontSize = 13.sp,
                                            fontWeight = FontWeight.Medium,
                                            color = if (isCurrent) EmeraldAccent else TextPrimary,
                                        )
                                        if (m.displayName != m.id) {
                                            Text(
                                                text = m.id,
                                                fontSize = 11.sp,
                                                fontFamily = FontFamily.Monospace,
                                                color = TextSecondary,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                        }
                                    }
                                    if (m.contextWindow > 0) {
                                        Text(
                                            text = "${m.contextWindow / 1000}K",
                                            fontSize = 11.sp,
                                            fontFamily = FontFamily.Monospace,
                                            color = TextMuted,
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

    // Extension UI dialog forwarding
    state.pendingUiRequest?.let { req ->
        var textInput by remember(req.id) { mutableStateOf(req.prefill.orEmpty()) }
        AlertDialog(
            onDismissRequest = onUiCancel,
            containerColor = SlateSurface,
            shape = RoundedCornerShape(AppRadius.xl),
            title = { Text(req.title, color = TextPrimary) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (req.message.isNotBlank()) Text(req.message, fontSize = 13.sp, color = TextSecondary)
                    when (req.method) {
                        "select" -> req.options.forEach { option ->
                            TextButton(
                                onClick = { onUiValue(option) },
                                modifier = Modifier.fillMaxWidth(),
                            ) { Text(option, color = EmeraldAccent) }
                        }
                        "input", "editor" -> OutlinedTextField(
                            value = textInput,
                            onValueChange = { textInput = it },
                            placeholder = { Text(req.placeholder.orEmpty()) },
                            shape = RoundedCornerShape(AppRadius.md),
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
            },
            confirmButton = {
                when (req.method) {
                    "confirm" -> Button(onClick = { onUiConfirm(true) }, shape = CircleShape) { Text("确认") }
                    "input", "editor" -> Button(onClick = { onUiValue(textInput) }, shape = CircleShape) { Text("提交") }
                    else -> {}
                }
            },
            dismissButton = {
                TextButton(
                    onClick = {
                        if (req.method == "confirm") onUiConfirm(false) else onUiCancel()
                    },
                ) { Text("取消", color = TextSecondary) }
            },
        )
    }
}

@Composable
private fun ActivityStrip(label: String) {
    var elapsedSec by remember { mutableLongStateOf(0L) }
    LaunchedEffect(Unit) {
        elapsedSec = 0L
        while (true) {
            delay(1_000L)
            elapsedSec++
        }
    }
    val clock = "${elapsedSec / 60}:${"%02d".format(elapsedSec % 60)}"
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = AppSpace.md, vertical = 2.dp),
        contentAlignment = Alignment.Center,
    ) {
        Row(
            modifier = Modifier
                .clip(CircleShape)
                .background(SlateSurface)
                .border(1.dp, EmeraldAccent.copy(alpha = 0.28f), CircleShape)
                .padding(horizontal = 12.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            CircularProgressIndicator(
                modifier = Modifier.size(11.dp),
                strokeWidth = 1.6.dp,
                color = EmeraldAccent,
            )
            Text(
                text = label,
                fontSize = 11.sp,
                color = TextPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.widthIn(max = 220.dp),
            )
            Text(
                text = clock,
                fontSize = 11.sp,
                fontFamily = FontFamily.Monospace,
                color = TextMuted,
            )
        }
    }
}

@Composable
private fun UserBubble(msg: ChatEntry.UserMessage) {
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
        Column(
            modifier = Modifier
                .widthIn(max = 300.dp)
                .clip(RoundedCornerShape(AppRadius.lg))
                .background(if (msg.isSteer) AmberSoft else SlateSurfaceHigh)
                .border(
                    1.dp,
                    if (msg.isSteer) AmberWarn.copy(alpha = 0.4f) else SlateBorder.copy(alpha = 0.8f),
                    RoundedCornerShape(AppRadius.lg),
                )
                .padding(horizontal = 14.dp, vertical = 10.dp),
        ) {
            if (msg.isSteer) {
                Text("Steer 插话", fontSize = 10.sp, color = AmberWarn, fontWeight = FontWeight.SemiBold)
            }
            Text(msg.text, fontSize = 14.sp, lineHeight = 20.sp, color = TextPrimary)
        }
    }
}

@Composable
private fun AssistantReply(reply: DisplayTurnItem.Reply) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 2.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        if (reply.text.isNotBlank()) {
            MarkdownText(reply.text)
        }
        reply.errorMessage?.let { err ->
            Text(
                text = "错误: $err",
                fontSize = 12.sp,
                color = RoseError,
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(AppRadius.sm))
                    .background(RoseError.copy(alpha = 0.1f))
                    .padding(horizontal = 10.dp, vertical = 6.dp),
            )
        }
        if (reply.isStreaming && reply.text.isBlank()) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.padding(vertical = 4.dp),
            ) {
                CircularProgressIndicator(
                    modifier = Modifier.size(14.dp),
                    strokeWidth = 1.8.dp,
                    color = EmeraldAccent,
                )
                Text("生成中…", fontSize = 12.sp, color = TextSecondary)
            }
        }
    }
}

@Composable
private fun NoticePill(notice: ChatEntry.SystemNotice) {
    Text(
        text = notice.text,
        fontSize = 11.sp,
        color = if (notice.isError) RoseError else TextSecondary,
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(AppRadius.sm))
            .background(if (notice.isError) RoseError.copy(alpha = 0.12f) else SlateSurface)
            .padding(horizontal = 10.dp, vertical = 6.dp),
    )
}
