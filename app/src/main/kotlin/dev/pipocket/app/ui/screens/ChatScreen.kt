package dev.pipocket.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.AddComment
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.pipocket.app.ui.AppUiState
import dev.pipocket.app.ui.components.MarkdownText
import dev.pipocket.app.ui.components.ThinkingCard
import dev.pipocket.app.ui.components.ToolExecutionCard
import dev.pipocket.app.ui.theme.AmberWarn
import dev.pipocket.app.ui.theme.EmeraldAccent
import dev.pipocket.app.ui.theme.IndigoAccent
import dev.pipocket.app.ui.theme.RoseError
import dev.pipocket.app.ui.theme.SlateBg
import dev.pipocket.app.ui.theme.SlateBorder
import dev.pipocket.app.ui.theme.SlateSurface
import dev.pipocket.app.ui.theme.SlateSurfaceHigh
import dev.pipocket.app.ui.theme.TextPrimary
import dev.pipocket.app.ui.theme.TextSecondary
import dev.pipocket.rpc.ChatEntry
import dev.pipocket.rpc.ContentBlock
import dev.pipocket.rpc.ModelInfo

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChatScreen(
    state: AppUiState,
    onBack: () -> Unit,
    onSendPrompt: (String, String?) -> Unit,
    onAbort: () -> Unit,
    onNewSession: () -> Unit,
    onSwitchModel: (ModelInfo) -> Unit,
    onReloadModels: () -> Unit,
    onOpenProviderManager: () -> Unit,
    onSetThinking: (String) -> Unit,
    onCompact: () -> Unit,
    onQuickCommand: (command: String, label: String) -> Unit,
    onOpenTerminal: () -> Unit,
    onUiConfirm: (Boolean) -> Unit,
    onUiValue: (String) -> Unit,
    onUiCancel: () -> Unit,
) {
    var input by remember { mutableStateOf("") }
    var showModelSheet by remember { mutableStateOf(false) }
    var modelSearch by remember { mutableStateOf("") }
    val listState = rememberLazyListState()

    val entries = state.transcript.entries
    LaunchedEffect(entries.size, entries.lastOrNull()) {
        if (entries.isNotEmpty()) {
            listState.animateScrollToItem(entries.lastIndex)
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(SlateBg)
            .imePadding(),
    ) {
        // Top Bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(SlateSurface)
                .padding(horizontal = 6.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.weight(1f),
            ) {
                IconButton(onClick = onBack) {
                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, "返回项目", tint = TextPrimary)
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = state.activeProject?.name ?: "Pi 会话",
                        fontSize = 15.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = TextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    val memLabel = state.memory?.let { "RAM ${it.ramUsedMb}/${it.ramTotalMb}M" }.orEmpty()
                    val statusLabel = when {
                        state.isStartingRpc -> "启动 pi 中…"
                        state.transcript.isCompacting -> "正在压缩上下文…"
                        state.transcript.isAgentRunning -> "运行中…"
                        else -> "就绪"
                    }
                    Text(
                        text = listOf(statusLabel, memLabel).filter { it.isNotBlank() }.joinToString(" · "),
                        fontSize = 11.sp,
                        color = if (state.transcript.isAgentRunning) EmeraldAccent else TextSecondary,
                        maxLines = 1,
                    )
                }
            }
            Row {
                IconButton(onClick = onNewSession) {
                    Icon(Icons.Rounded.AddComment, "新会话", tint = TextPrimary)
                }
                IconButton(onClick = onOpenTerminal) {
                    Icon(Icons.Rounded.Terminal, "终端", tint = TextPrimary)
                }
            }
        }

        // Model & Thinking quick pill bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(SlateSurfaceHigh.copy(alpha = 0.6f))
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 10.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            AssistChip(
                onClick = { showModelSheet = true },
                label = {
                    val m = state.currentModel
                    Text(
                        text = if (m != null && m.id != "unknown") m.displayName else "选择模型",
                        fontSize = 11.sp,
                        maxLines = 1,
                    )
                },
                leadingIcon = {
                    Icon(Icons.Rounded.Tune, null, modifier = Modifier.size(14.dp), tint = EmeraldAccent)
                },
            )
            AssistChip(
                onClick = onOpenProviderManager,
                label = { Text("中转站", fontSize = 11.sp) },
            )
            AssistChip(
                onClick = { showModelSheet = true },
                label = { Text("思考: ${state.thinkingLevel}", fontSize = 11.sp) },
            )
            state.sessionStats?.contextUsage?.percent?.let { pct ->
                AssistChip(
                    onClick = onCompact,
                    label = { Text("ctx ${pct.toInt()}%", fontSize = 11.sp) },
                    leadingIcon = {
                        Icon(Icons.Rounded.Memory, null, modifier = Modifier.size(14.dp))
                    },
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
                    .background(AmberWarn.copy(alpha = 0.12f))
                    .padding(horizontal = 12.dp, vertical = 4.dp),
            )
        }

        // Messages
        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
            if (state.isStartingRpc) {
                Column(
                    modifier = Modifier.align(Alignment.Center),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    CircularProgressIndicator(color = EmeraldAccent)
                    Text("正在通过 SSH 启动 pi --mode rpc…", fontSize = 13.sp, color = TextSecondary)
                }
            } else if (entries.isEmpty()) {
                Text(
                    text = "已连接 ${state.activeProject?.name ?: ""}\n发送指令开始写代码（重型编译将交由 GitHub Actions）。",
                    fontSize = 13.sp,
                    color = TextSecondary,
                    modifier = Modifier
                        .align(Alignment.Center)
                        .padding(24.dp),
                )
            } else {
                LazyColumn(
                    state = listState,
                    contentPadding = PaddingValues(12.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.fillMaxSize(),
                ) {
                    items(entries, key = { it.id }) { entry ->
                        when (entry) {
                            is ChatEntry.UserMessage -> UserBubble(entry)
                            is ChatEntry.AssistantMessage -> AssistantBubble(entry)
                            is ChatEntry.ToolExecution -> ToolExecutionCard(entry)
                            is ChatEntry.SystemNotice -> NoticePill(entry)
                        }
                    }
                }
            }
        }

        HorizontalDivider(color = SlateBorder)

        // Quick command chips
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(SlateSurface)
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 10.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            AssistChip(onClick = onCompact, label = { Text("/compact", fontSize = 11.sp) })
            AssistChip(
                onClick = { onQuickCommand("git status -s", "git status") },
                label = { Text("git status", fontSize = 11.sp) },
            )
            AssistChip(
                onClick = { onQuickCommand("git diff --stat", "git diff") },
                label = { Text("git diff", fontSize = 11.sp) },
            )
            AssistChip(
                onClick = { onQuickCommand("git push", "git push") },
                label = { Text("git push", fontSize = 11.sp) },
            )
            AssistChip(
                onClick = { onQuickCommand("free -h", "free -h") },
                label = { Text("内存", fontSize = 11.sp) },
            )
            AssistChip(
                onClick = onOpenProviderManager,
                label = { Text("/provider", fontSize = 11.sp) },
            )
        }

        // Composer
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(SlateSurface)
                .padding(start = 10.dp, end = 10.dp, bottom = 10.dp, top = 4.dp),
            verticalAlignment = Alignment.Bottom,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            OutlinedTextField(
                value = input,
                onValueChange = { input = it },
                placeholder = {
                    Text(
                        if (state.transcript.isAgentRunning) "运行中：输入可 Steer 插话…" else "给 Pi 下达指令…",
                        fontSize = 13.sp,
                    )
                },
                shape = RoundedCornerShape(24.dp),
                maxLines = 5,
                modifier = Modifier.weight(1f),
            )
            if (state.transcript.isAgentRunning && input.isBlank()) {
                FilledIconButton(
                    onClick = onAbort,
                    colors = IconButtonDefaults.filledIconButtonColors(containerColor = RoseError),
                    modifier = Modifier.size(48.dp),
                ) {
                    Icon(Icons.Rounded.Stop, "停止", tint = Color(0xFF2A090F))
                }
            } else {
                FilledIconButton(
                    onClick = {
                        val msg = input
                        input = ""
                        onSendPrompt(msg, if (state.transcript.isAgentRunning) "steer" else null)
                    },
                    enabled = input.isNotBlank() && !state.isStartingRpc,
                    colors = IconButtonDefaults.filledIconButtonColors(containerColor = EmeraldAccent),
                    modifier = Modifier.size(48.dp),
                ) {
                    Icon(Icons.AutoMirrored.Rounded.Send, "发送", tint = Color(0xFF0B1F1C))
                }
            }
        }
    }

    // Model & Thinking Bottom Sheet
    if (showModelSheet) {
        ModalBottomSheet(
            onDismissRequest = { showModelSheet = false },
            containerColor = SlateSurface,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("切换模型与思考等级", fontWeight = FontWeight.SemiBold, fontSize = 16.sp, color = TextPrimary)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        TextButton(
                            onClick = {
                                showModelSheet = false
                                onOpenProviderManager()
                            },
                        ) {
                            Text("管理中转站", fontSize = 12.sp, color = EmeraldAccent)
                        }
                        IconButton(onClick = onReloadModels) {
                            Icon(Icons.Rounded.Refresh, "刷新模型列表", tint = EmeraldAccent)
                        }
                    }
                }

                // Thinking levels
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    state.availableThinkingLevels.forEach { lvl ->
                        val selected = lvl == state.thinkingLevel
                        AssistChip(
                            onClick = { onSetThinking(lvl) },
                            label = {
                                Text(
                                    lvl,
                                    color = if (selected) EmeraldAccent else TextPrimary,
                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                                )
                            },
                        )
                    }
                }

                OutlinedTextField(
                    value = modelSearch,
                    onValueChange = { modelSearch = it },
                    placeholder = { Text("搜索 provider 或模型 ID") },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth(),
                )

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
                            .clip(RoundedCornerShape(18.dp))
                            .background(SlateBg)
                            .border(1.dp, SlateBorder, RoundedCornerShape(18.dp))
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            text = if (state.availableModels.isEmpty()) "当前没有可用模型" else "没有匹配的模型",
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 13.sp,
                            color = TextPrimary,
                        )
                        Text(
                            text = "如果已安装 @blueocean223/pi-provider，请点下方「管理中转站」检查 ~/.pi/agent/models.json 是否存在、apiKey 是否填好（避免 \$ENV_VAR 未导出）或直接添加中转站。",
                            fontSize = 12.sp,
                            color = TextSecondary,
                        )
                        Button(
                            onClick = {
                                showModelSheet = false
                                onOpenProviderManager()
                            },
                            shape = androidx.compose.foundation.shape.CircleShape,
                        ) {
                            Text("打开中转站管理 / 诊断")
                        }
                    }
                } else {
                LazyColumn(
                    modifier = Modifier.fillMaxWidth().weight(1f, fill = false),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                    contentPadding = PaddingValues(bottom = 24.dp),
                ) {
                    items(filtered, key = { it.qualifiedId }) { m ->
                        val isCurrent = m.provider == state.currentModel?.provider &&
                            m.id == state.currentModel?.id
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .background(if (isCurrent) EmeraldAccent.copy(alpha = 0.14f) else SlateBg)
                                .border(
                                    1.dp,
                                    if (isCurrent) EmeraldAccent else SlateBorder,
                                    RoundedCornerShape(10.dp),
                                )
                                .clickable {
                                    onSwitchModel(m)
                                    showModelSheet = false
                                }
                                .padding(12.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(m.displayName, fontSize = 13.sp, fontWeight = FontWeight.Medium, color = TextPrimary)
                                Text(
                                    text = "${m.provider} · ${m.id}",
                                    fontSize = 11.sp,
                                    fontFamily = FontFamily.Monospace,
                                    color = TextSecondary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            if (m.contextWindow > 0) {
                                Text(
                                    text = "${m.contextWindow / 1000}K",
                                    fontSize = 10.sp,
                                    color = TextSecondary,
                                )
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
            title = { Text(req.title) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (req.message.isNotBlank()) Text(req.message, fontSize = 13.sp)
                    when (req.method) {
                        "select" -> {
                            req.options.forEach { option ->
                                TextButton(
                                    onClick = { onUiValue(option) },
                                    modifier = Modifier.fillMaxWidth(),
                                ) { Text(option) }
                            }
                        }
                        "input", "editor" -> {
                            OutlinedTextField(
                                value = textInput,
                                onValueChange = { textInput = it },
                                placeholder = { Text(req.placeholder.orEmpty()) },
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                    }
                }
            },
            confirmButton = {
                when (req.method) {
                    "confirm" -> Button(onClick = { onUiConfirm(true) }) { Text("确认") }
                    "input", "editor" -> Button(onClick = { onUiValue(textInput) }) { Text("提交") }
                    else -> {}
                }
            },
            dismissButton = {
                TextButton(
                    onClick = {
                        if (req.method == "confirm") onUiConfirm(false) else onUiCancel()
                    },
                ) { Text("取消") }
            },
        )
    }
}

@Composable
private fun UserBubble(msg: ChatEntry.UserMessage) {
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
        Column(
            modifier = Modifier
                .widthIn(max = 310.dp)
                .clip(RoundedCornerShape(18.dp))
                .background(if (msg.isSteer) AmberWarn.copy(alpha = 0.18f) else SlateSurfaceHigh)
                .border(
                    1.dp,
                    if (msg.isSteer) AmberWarn.copy(alpha = 0.45f) else EmeraldAccent.copy(alpha = 0.35f),
                    RoundedCornerShape(18.dp),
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
private fun AssistantBubble(msg: ChatEntry.AssistantMessage) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(SlateSurface)
            .border(1.dp, SlateBorder, RoundedCornerShape(18.dp))
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        msg.blocks.forEach { block ->
            when (block) {
                is ContentBlock.Thinking -> if (block.text.isNotBlank()) ThinkingCard(block.text)
                is ContentBlock.Text -> if (block.text.isNotBlank()) MarkdownText(block.text)
                is ContentBlock.ToolCall -> {
                    Text(
                        text = "调用工具: ${block.name}",
                        fontSize = 11.sp,
                        fontFamily = FontFamily.Monospace,
                        color = TextSecondary,
                    )
                }
            }
        }
        msg.errorMessage?.let { err ->
            Text(
                text = "错误: $err",
                fontSize = 12.sp,
                color = RoseError,
            )
        }
        if (msg.isStreaming && msg.blocks.isEmpty()) {
            CircularProgressIndicator(
                modifier = Modifier.size(16.dp),
                strokeWidth = 2.dp,
                color = EmeraldAccent,
            )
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
            .clip(RoundedCornerShape(8.dp))
            .background(if (notice.isError) RoseError.copy(alpha = 0.12f) else SlateSurfaceHigh.copy(alpha = 0.5f))
            .padding(horizontal = 10.dp, vertical = 6.dp),
    )
}
