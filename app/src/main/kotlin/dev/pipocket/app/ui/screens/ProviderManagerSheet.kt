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
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ModalBottomSheet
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
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.pipocket.app.data.CustomProviderEntry
import dev.pipocket.app.data.ModelsJsonStore
import dev.pipocket.app.ui.theme.AccentSoft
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
    diagnostic: String?,
    isBusy: Boolean,
    onDismiss: () -> Unit,
    onRefresh: () -> Unit,
    onSaveProvider: (CustomProviderEntry) -> Unit,
    onDeleteProvider: (String) -> Unit,
    onOpenPiInTerminal: () -> Unit,
) {
    var editing by remember { mutableStateOf<CustomProviderEntry?>(null) }
    var showForm by remember { mutableStateOf(false) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = SlateSurface,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 18.dp)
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
                        text = if (showForm) "配置中转站 / 提供商" else "管理中转站与模型",
                        fontSize = 17.sp,
                        fontWeight = FontWeight.Bold,
                        color = TextPrimary,
                    )
                    Text(
                        text = "~/.pi/agent/models.json",
                        fontSize = 11.sp,
                        fontFamily = FontFamily.Monospace,
                        color = TextMuted,
                    )
                }
                if (!showForm) {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        IconButton(onClick = onRefresh, enabled = !isBusy) {
                            if (isBusy) {
                                CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp, color = EmeraldAccent)
                            } else {
                                Icon(Icons.Rounded.Refresh, "刷新", tint = EmeraldAccent)
                            }
                        }
                        Button(
                            onClick = {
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
                    onCancel = { showForm = false },
                    onSave = { entry ->
                        onSaveProvider(entry)
                        showForm = false
                    },
                )
            } else {
                if (providers.isEmpty()) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(18.dp))
                            .background(SlateBg)
                            .border(1.dp, SlateBorder, RoundedCornerShape(18.dp))
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Text(
                            text = if (isBusy) "正在读取 ~/.pi/agent/models.json…" else "未在 ~/.pi/agent/models.json 中找到自定义提供商",
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = TextPrimary,
                        )
                        Text(
                            text = "点右上角「添加」直接写入中转站配置（会自动 chmod 600 并重启当前会话），或打开终端运行交互式 pi（/provider 或 /login）。",
                            fontSize = 12.sp,
                            color = TextSecondary,
                        )
                    }
                } else {
                    providers.forEach { p ->
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(18.dp))
                                .background(SlateBg)
                                .border(1.dp, SlateBorder, RoundedCornerShape(18.dp))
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
                                    )
                                    Text(
                                        text = p.api,
                                        fontSize = 10.sp,
                                        fontFamily = FontFamily.Monospace,
                                        color = EmeraldAccent,
                                        modifier = Modifier
                                            .clip(CircleShape)
                                            .background(AccentSoft)
                                            .padding(horizontal = 7.dp, vertical = 2.dp),
                                    )
                                }
                                Row {
                                    IconButton(
                                        onClick = {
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
                                text = "${p.baseUrl}  ·  key: ${p.maskedKey}",
                                fontSize = 11.sp,
                                fontFamily = FontFamily.Monospace,
                                color = TextSecondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = if (p.modelIds.isEmpty()) "模型: (未配置)" else "模型: ${p.modelIds.joinToString(", ")}",
                                fontSize = 11.sp,
                                fontFamily = FontFamily.Monospace,
                                color = TextMuted,
                            )
                        }
                    }
                }

                if (!diagnostic.isNullOrBlank()) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(SlateBg)
                            .border(1.dp, SlateBorder, RoundedCornerShape(14.dp))
                            .padding(10.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Text("pi --list-models 诊断", fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = TextSecondary)
                        Text(
                            text = diagnostic,
                            fontSize = 10.sp,
                            lineHeight = 14.sp,
                            fontFamily = FontFamily.Monospace,
                            color = TextMuted,
                        )
                    }
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(CircleShape)
                        .background(SlateSurfaceHigh)
                        .border(1.dp, SlateBorder, CircleShape)
                        .clickable { onOpenPiInTerminal() }
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(Icons.Rounded.Terminal, null, tint = EmeraldAccent, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = "在终端打开交互式 pi（运行 /provider 或 /login）",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium,
                        color = TextPrimary,
                    )
                }
            }
        }
    }
}

@Composable
private fun ProviderForm(
    initial: CustomProviderEntry?,
    isBusy: Boolean,
    onCancel: () -> Unit,
    onSave: (CustomProviderEntry) -> Unit,
) {
    var id by remember(initial) { mutableStateOf(initial?.id ?: "my-relay") }
    var baseUrl by remember(initial) { mutableStateOf(initial?.baseUrl ?: "https://api.example.com/v1") }
    var api by remember(initial) { mutableStateOf(initial?.api ?: "openai-completions") }
    var apiKey by remember(initial) { mutableStateOf(initial?.apiKey ?: "") }
    var modelsText by remember(initial) { mutableStateOf(initial?.modelIds?.joinToString(", ") ?: "") }
    var localError by remember { mutableStateOf<String?>(null) }

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        OutlinedTextField(
            value = id,
            onValueChange = { id = it },
            label = { Text("提供商 ID（如 my-relay）") },
            enabled = initial == null,
            singleLine = true,
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier.fillMaxWidth(),
        )
        OutlinedTextField(
            value = baseUrl,
            onValueChange = { baseUrl = it },
            label = { Text("Base URL") },
            singleLine = true,
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier.fillMaxWidth(),
        )
        Text(
            text = if (api == "anthropic-messages") {
                "提示：anthropic-messages 通常不要以 /v1 结尾"
            } else {
                "提示：openai-completions / responses 通常以 /v1 结尾"
            },
            fontSize = 11.sp,
            color = TextMuted,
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
                        .padding(horizontal = 10.dp, vertical = 6.dp),
                ) {
                    Text(
                        text = option,
                        fontSize = 11.sp,
                        fontFamily = FontFamily.Monospace,
                        color = if (selected) EmeraldAccent else TextSecondary,
                    )
                }
            }
        }
        OutlinedTextField(
            value = apiKey,
            onValueChange = { apiKey = it },
            label = { Text("API Key（或 \$ENV_VAR）") },
            visualTransformation = PasswordVisualTransformation(),
            singleLine = true,
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier.fillMaxWidth(),
        )
        OutlinedTextField(
            value = modelsText,
            onValueChange = { modelsText = it },
            label = { Text("模型 ID（逗号分隔多个）") },
            placeholder = { Text("例: claude-sonnet-4-5, gpt-5, deepseek-chat") },
            minLines = 2,
            shape = RoundedCornerShape(14.dp),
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
                    val cleanUrl = baseUrl.trim()
                    val modelIds = modelsText.split(',', '\n', ' ').map { it.trim() }.filter { it.isNotEmpty() }.distinct()
                    when {
                        !cleanId.matches(Regex("^[a-zA-Z0-9._-]+$")) -> localError = "提供商 ID 只能含字母、数字、点、下划线、短横线"
                        !cleanUrl.startsWith("http://") && !cleanUrl.startsWith("https://") -> localError = "Base URL 需以 http:// 或 https:// 开头"
                        modelIds.isEmpty() -> localError = "请至少填写一个模型 ID"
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
}
