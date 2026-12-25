package dev.pipocket.app.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.pipocket.app.data.ApiKeyMode
import dev.pipocket.app.data.CustomProviderEntry
import dev.pipocket.app.data.ModelsJsonStore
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

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ProviderManagerSheet(
    providers: List<CustomProviderEntry>,
    envStatus: Map<String, Boolean>,
    diagnostic: String?,
    isBusy: Boolean,
    isDiscovering: Boolean,
    discoveredModelIds: List<String>?,
    discoverError: String?,
    onDismiss: () -> Unit,
    onRefresh: () -> Unit,
    onSaveProvider: (CustomProviderEntry) -> Unit,
    onDeleteProvider: (String) -> Unit,
    onDiscoverModels: (api: String, baseUrl: String, apiKey: String) -> Unit,
    onClearDiscovery: () -> Unit,
) {
    var editing by remember { mutableStateOf<CustomProviderEntry?>(null) }
    var showForm by remember { mutableStateOf(false) }
    val hasWarning = providers.any { it.missingEnvVars(envStatus).isNotEmpty() || it.apiKeyMode == ApiKeyMode.EMPTY }
    var diagExpanded by remember(hasWarning) { mutableStateOf(hasWarning) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = SlateSurface,
        shape = RoundedCornerShape(topStart = AppRadius.xl, topEnd = AppRadius.xl),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = AppSpace.lg)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = if (showForm) (if (editing == null) "添加中转站" else "编辑中转站") else "中转站与模型",
                        fontSize = 17.sp,
                        fontWeight = FontWeight.Bold,
                        color = TextPrimary,
                    )
                    Text(
                        text = "~/.pi/agent/models.json · chmod 600",
                        fontSize = 11.sp,
                        fontFamily = FontFamily.Monospace,
                        color = TextMuted,
                    )
                }
                if (!showForm) {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                        IconButton(onClick = onRefresh, enabled = !isBusy) {
                            if (isBusy) {
                                CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp, color = EmeraldAccent)
                            } else {
                                Icon(Icons.Rounded.Refresh, "刷新", tint = EmeraldAccent)
                            }
                        }
                        Button(
                            onClick = {
                                onClearDiscovery()
                                editing = null
                                showForm = true
                            },
                            shape = CircleShape,
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = EmeraldAccent,
                                contentColor = Color(0xFF0B1F1C),
                            ),
                            modifier = Modifier.height(34.dp),
                        ) {
                            Icon(Icons.Rounded.Add, null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("添加", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
            }

            if (showForm) {
                ProviderForm(
                    initial = editing,
                    isBusy = isBusy,
                    isDiscovering = isDiscovering,
                    discoveredModelIds = discoveredModelIds,
                    discoverError = discoverError,
                    onDiscoverModels = onDiscoverModels,
                    onClearDiscovery = onClearDiscovery,
                    onCancel = {
                        onClearDiscovery()
                        showForm = false
                    },
                    onSave = { entry ->
                        onClearDiscovery()
                        onSaveProvider(entry)
                        showForm = false
                    },
                )
            } else {
                if (providers.isEmpty()) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(AppRadius.lg))
                            .background(SlateBg)
                            .border(1.dp, SlateBorder, RoundedCornerShape(AppRadius.lg))
                            .padding(AppSpace.lg),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Text(
                            text = if (isBusy) "正在读取 ~/.pi/agent/models.json…" else "还没有自定义中转站",
                            fontSize = 14.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = TextPrimary,
                        )
                        Text(
                            text = "点右上角「添加」，填入 Base URL、明文 API Key（支持一键拉取模型），保存后会自动重载会话。",
                            fontSize = 12.sp,
                            lineHeight = 18.sp,
                            color = TextSecondary,
                        )
                    }
                } else {
                    providers.forEach { p ->
                        val missingVars = p.missingEnvVars(envStatus)
                        val isMissingKey = p.apiKeyMode == ApiKeyMode.EMPTY
                        val hasIssue = missingVars.isNotEmpty() || isMissingKey
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(AppRadius.lg))
                                .background(SlateBg)
                                .border(
                                    1.dp,
                                    if (hasIssue) AmberWarn.copy(alpha = 0.5f) else SlateBorder,
                                    RoundedCornerShape(AppRadius.lg),
                                )
                                .padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    modifier = Modifier.weight(1f),
                                ) {
                                    Text(
                                        text = p.id,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 14.sp,
                                        color = TextPrimary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    val (badgeBg, badgeColor, badgeText) = when {
                                        missingVars.isNotEmpty() -> Triple(AmberSoft, AmberWarn, "缺少 \$${missingVars.first()}")
                                        isMissingKey -> Triple(AmberSoft, AmberWarn, "缺少 Key")
                                        else -> Triple(AccentSoft, EmeraldAccent, "就绪")
                                    }
                                    Row(
                                        modifier = Modifier
                                            .clip(CircleShape)
                                            .background(badgeBg)
                                            .padding(horizontal = 8.dp, vertical = 2.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .size(5.dp)
                                                .clip(CircleShape)
                                                .background(badgeColor),
                                        )
                                        Text(
                                            text = badgeText,
                                            fontSize = 10.sp,
                                            fontWeight = FontWeight.Medium,
                                            color = badgeColor,
                                            maxLines = 1,
                                        )
                                    }
                                }
                                Row {
                                    IconButton(
                                        onClick = {
                                            onClearDiscovery()
                                            editing = p
                                            showForm = true
                                        },
                                        modifier = Modifier.size(32.dp),
                                    ) {
                                        Icon(Icons.Rounded.Edit, "编辑", tint = TextSecondary, modifier = Modifier.size(16.dp))
                                    }
                                    IconButton(
                                        onClick = { onDeleteProvider(p.id) },
                                        modifier = Modifier.size(32.dp),
                                    ) {
                                        Icon(Icons.Rounded.DeleteOutline, "删除", tint = RoseError, modifier = Modifier.size(16.dp))
                                    }
                                }
                            }

                            Text(
                                text = "${ModelsJsonStore.apiShortLabel(p.api)} · ${p.baseUrl} · key: ${p.maskedKey}",
                                fontSize = 11.sp,
                                fontFamily = FontFamily.Monospace,
                                color = TextSecondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = if (p.modelIds.isEmpty()) "模型: (未配置)" else "模型 (${p.modelIds.size}): ${p.modelIds.joinToString(", ")}",
                                fontSize = 11.sp,
                                fontFamily = FontFamily.Monospace,
                                color = TextMuted,
                            )
                            if (missingVars.isNotEmpty()) {
                                Text(
                                    text = "非交互式 SSH 不会读取 ~/.bashrc，Pi 会隐藏该中转站模型。点右上角编辑，直接填入明文 Key 最简单。",
                                    fontSize = 11.sp,
                                    lineHeight = 16.sp,
                                    color = AmberWarn,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(AppRadius.sm))
                                        .background(AmberSoft)
                                        .padding(horizontal = 10.dp, vertical = 6.dp),
                                )
                            }
                        }
                    }
                }

                if (!diagnostic.isNullOrBlank()) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(AppRadius.md))
                            .background(SlateBg)
                            .border(1.dp, SlateBorder, RoundedCornerShape(AppRadius.md))
                            .clickable { diagExpanded = !diagExpanded }
                            .padding(horizontal = 12.dp, vertical = 9.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text("查看 pi --list-models 诊断", fontSize = 11.sp, fontWeight = FontWeight.Medium, color = TextSecondary)
                            Icon(
                                imageVector = if (diagExpanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                                contentDescription = null,
                                tint = TextMuted,
                                modifier = Modifier.size(16.dp),
                            )
                        }
                        AnimatedVisibility(visible = diagExpanded) {
                            Text(
                                text = diagnostic,
                                fontSize = 10.sp,
                                lineHeight = 14.sp,
                                fontFamily = FontFamily.Monospace,
                                color = TextMuted,
                                modifier = Modifier.padding(top = 6.dp),
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ProviderForm(
    initial: CustomProviderEntry?,
    isBusy: Boolean,
    isDiscovering: Boolean,
    discoveredModelIds: List<String>?,
    discoverError: String?,
    onDiscoverModels: (api: String, baseUrl: String, apiKey: String) -> Unit,
    onClearDiscovery: () -> Unit,
    onCancel: () -> Unit,
    onSave: (CustomProviderEntry) -> Unit,
) {
    val clipboard = LocalClipboardManager.current
    var id by remember(initial) { mutableStateOf(initial?.id ?: "my-relay") }
    var baseUrl by remember(initial) { mutableStateOf(initial?.baseUrl ?: "https://") }
    var api by remember(initial) { mutableStateOf(initial?.api ?: "openai-completions") }
    var apiKey by remember(initial) { mutableStateOf(initial?.apiKey.orEmpty()) }
    var showKey by remember(initial) {
        mutableStateOf(initial?.apiKeyMode == ApiKeyMode.ENV_VAR || initial?.apiKeyMode == ApiKeyMode.COMMAND)
    }
    var modelsText by remember(initial) { mutableStateOf(initial?.modelIds?.joinToString(", ") ?: "") }
    var localError by remember { mutableStateOf<String?>(null) }

    val currentModelSet = remember(modelsText) {
        modelsText.split(',', '\n', ' ').map { it.trim() }.filter { it.isNotEmpty() }.toSet()
    }
    val looksLikeEnvRef = apiKey.trim().startsWith("$") || apiKey.trim().startsWith("!")

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        OutlinedTextField(
            value = id,
            onValueChange = { id = it },
            label = { Text("提供商 ID（如 cdut-acm）") },
            enabled = initial == null,
            singleLine = true,
            shape = RoundedCornerShape(AppRadius.md),
            modifier = Modifier.fillMaxWidth(),
        )

        Row(
            modifier = Modifier.horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            ModelsJsonStore.supportedApis.forEach { option ->
                val selected = api == option
                Box(
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(if (selected) AccentSoft else SlateBg)
                        .border(1.dp, if (selected) EmeraldAccent else SlateBorder, CircleShape)
                        .clickable { api = option }
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                ) {
                    Text(
                        text = ModelsJsonStore.apiShortLabel(option),
                        fontSize = 12.sp,
                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                        color = if (selected) EmeraldAccent else TextSecondary,
                    )
                }
            }
        }

        OutlinedTextField(
            value = baseUrl,
            onValueChange = { baseUrl = it },
            label = { Text("Base URL") },
            placeholder = { Text("https://api.example.com/v1") },
            singleLine = true,
            shape = RoundedCornerShape(AppRadius.md),
            modifier = Modifier.fillMaxWidth(),
        )
        Text(
            text = when (api) {
                "anthropic-messages" -> "Anthropic 协议通常不要以 /v1 结尾"
                "google-generative-ai" -> "Gemini 兼容地址（如 .../v1beta）"
                else -> "OpenAI / Responses 协议通常以 /v1 结尾"
            },
            fontSize = 11.sp,
            color = TextMuted,
        )

        OutlinedTextField(
            value = apiKey,
            onValueChange = { apiKey = it },
            label = { Text("API Key（推荐直接填明文）") },
            visualTransformation = if (showKey || looksLikeEnvRef) VisualTransformation.None else PasswordVisualTransformation(),
            trailingIcon = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(
                        onClick = {
                            val pasted = clipboard.getText()?.text.orEmpty()
                            if (pasted.isNotBlank()) {
                                apiKey = ModelsJsonStore.cleanClipboardApiKey(pasted)
                            }
                        },
                        modifier = Modifier.size(34.dp),
                    ) {
                        Icon(Icons.Rounded.ContentPaste, "粘贴", tint = EmeraldAccent, modifier = Modifier.size(17.dp))
                    }
                    IconButton(
                        onClick = { showKey = !showKey },
                        modifier = Modifier.size(34.dp),
                    ) {
                        Icon(
                            imageVector = if (showKey || looksLikeEnvRef) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                            contentDescription = "显隐密钥",
                            tint = TextSecondary,
                            modifier = Modifier.size(17.dp),
                        )
                    }
                }
            },
            singleLine = true,
            shape = RoundedCornerShape(AppRadius.md),
            modifier = Modifier.fillMaxWidth(),
        )
        if (looksLikeEnvRef) {
            Text(
                text = "注意：写在 ~/.bashrc 里的 \$VAR 不会被非交互 SSH 读取，建议直接替换成明文 Key。",
                fontSize = 11.sp,
                color = AmberWarn,
            )
        } else {
            Text(
                text = "保存时写入服务器 ~/.pi/agent/models.json 并自动设为 chmod 600。",
                fontSize = 11.sp,
                color = TextMuted,
            )
        }

        // Discover models button
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text("模型列表", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = TextSecondary)
            OutlinedButton(
                onClick = {
                    val cleanUrl = ModelsJsonStore.normalizeBaseUrl(baseUrl, api)
                    if (cleanUrl.startsWith("http://") || cleanUrl.startsWith("https://")) {
                        baseUrl = cleanUrl
                    }
                    onDiscoverModels(api, baseUrl, apiKey)
                },
                enabled = !isDiscovering && !isBusy,
                shape = CircleShape,
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                modifier = Modifier.height(32.dp),
            ) {
                if (isDiscovering) {
                    CircularProgressIndicator(modifier = Modifier.size(13.dp), strokeWidth = 1.8.dp, color = EmeraldAccent)
                    Spacer(Modifier.width(6.dp))
                    Text("拉取中…", fontSize = 11.sp, color = TextPrimary)
                } else {
                    Icon(Icons.Rounded.Search, null, tint = EmeraldAccent, modifier = Modifier.size(14.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("从 /models 拉取", fontSize = 11.sp, color = EmeraldAccent)
                }
            }
        }
        discoverError?.let {
            Text(it, fontSize = 11.sp, color = RoseError)
        }

        OutlinedTextField(
            value = modelsText,
            onValueChange = { modelsText = it },
            label = { Text("模型 ID（逗号或换行分隔）") },
            placeholder = { Text("例: deepseek-v4.1-flash-1214, gpt-5") },
            minLines = 2,
            shape = RoundedCornerShape(AppRadius.md),
            modifier = Modifier.fillMaxWidth(),
        )
        localError?.let {
            Text(it, fontSize = 11.sp, color = RoseError)
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.End,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            TextButton(onClick = onCancel, shape = CircleShape) {
                Text("取消", color = TextSecondary)
            }
            Spacer(Modifier.width(8.dp))
            Button(
                onClick = {
                    val cleanId = id.trim()
                    val cleanUrl = ModelsJsonStore.normalizeBaseUrl(baseUrl, api)
                    val modelIds = modelsText.split(',', '\n', ' ').map { it.trim() }.filter { it.isNotEmpty() }.distinct()
                    when {
                        !cleanId.matches(Regex("^[a-zA-Z0-9._-]+$")) -> localError = "提供商 ID 只能含字母、数字、点、下划线、短横线"
                        !cleanUrl.startsWith("http://") && !cleanUrl.startsWith("https://") -> localError = "Base URL 需以 http:// 或 https:// 开头"
                        modelIds.isEmpty() -> localError = "请先拉取或手动填写至少一个模型 ID"
                        else -> {
                            localError = null
                            onSave(
                                CustomProviderEntry(
                                    id = cleanId,
                                    baseUrl = cleanUrl,
                                    api = api,
                                    apiKey = apiKey.trim(),
                                    modelIds = modelIds,
                                ),
                            )
                        }
                    }
                },
                enabled = !isBusy,
                shape = CircleShape,
                colors = ButtonDefaults.buttonColors(
                    containerColor = EmeraldAccent,
                    contentColor = Color(0xFF0B1F1C),
                ),
            ) {
                Text("保存并重载", fontWeight = FontWeight.SemiBold)
            }
        }
    }

    if (discoveredModelIds != null) {
        ModelDiscoveryDialog(
            candidates = discoveredModelIds,
            alreadyAdded = currentModelSet,
            onDismiss = onClearDiscovery,
            onConfirm = { picked ->
                val merged = (currentModelSet + picked).toList()
                modelsText = merged.joinToString(", ")
                onClearDiscovery()
            },
        )
    }
}

@Composable
private fun ModelDiscoveryDialog(
    candidates: List<String>,
    alreadyAdded: Set<String>,
    onDismiss: () -> Unit,
    onConfirm: (List<String>) -> Unit,
) {
    var search by remember { mutableStateOf("") }
    var selected by remember { mutableStateOf(alreadyAdded.intersect(candidates.toSet())) }
    val filtered = remember(candidates, search) {
        val q = search.trim().lowercase()
        if (q.isEmpty()) candidates else candidates.filter { it.lowercase().contains(q) }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = SlateSurface,
        shape = RoundedCornerShape(AppRadius.xl),
        title = {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("选择模型 (${selected.size})", fontWeight = FontWeight.Bold, fontSize = 16.sp, color = TextPrimary)
                IconButton(onClick = onDismiss, modifier = Modifier.size(28.dp)) {
                    Icon(Icons.Rounded.Close, "关闭", tint = TextSecondary, modifier = Modifier.size(18.dp))
                }
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = search,
                    onValueChange = { search = it },
                    placeholder = { Text("筛选模型 ID") },
                    singleLine = true,
                    shape = RoundedCornerShape(AppRadius.md),
                    modifier = Modifier.fillMaxWidth(),
                )
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 320.dp)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    filtered.forEach { mid ->
                        val isPicked = mid in selected
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(AppRadius.sm))
                                .background(if (isPicked) AccentSoft else SlateBg)
                                .clickable {
                                    selected = if (isPicked) selected - mid else selected + mid
                                }
                                .padding(horizontal = 10.dp, vertical = 9.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(18.dp)
                                    .clip(RoundedCornerShape(5.dp))
                                    .background(if (isPicked) EmeraldAccent else SlateSurfaceHigh),
                                contentAlignment = Alignment.Center,
                            ) {
                                if (isPicked) {
                                    Icon(Icons.Rounded.Check, null, tint = Color(0xFF0B1F1C), modifier = Modifier.size(13.dp))
                                }
                            }
                            Text(
                                text = mid,
                                fontSize = 12.sp,
                                fontFamily = FontFamily.Monospace,
                                color = if (isPicked) EmeraldAccent else TextPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onConfirm(selected.toList()) },
                enabled = selected.isNotEmpty(),
                shape = CircleShape,
                colors = ButtonDefaults.buttonColors(
                    containerColor = EmeraldAccent,
                    contentColor = Color(0xFF0B1F1C),
                ),
            ) { Text("添加已选", fontWeight = FontWeight.SemiBold) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("取消", color = TextSecondary) }
        },
    )
}
