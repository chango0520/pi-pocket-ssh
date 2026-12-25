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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.rounded.Logout
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.pipocket.app.ui.AppUiState
import dev.pipocket.app.ui.theme.AccentSoft
import dev.pipocket.app.ui.theme.AmberWarn
import dev.pipocket.app.ui.theme.EmeraldAccent
import dev.pipocket.app.ui.theme.RoseError
import dev.pipocket.app.ui.theme.SlateBg
import dev.pipocket.app.ui.theme.SlateBorder
import dev.pipocket.app.ui.theme.SlateSurface
import dev.pipocket.app.ui.theme.SlateSurfaceHigh
import dev.pipocket.app.ui.theme.TextMuted
import dev.pipocket.app.ui.theme.TextPrimary
import dev.pipocket.app.ui.theme.TextSecondary
import dev.pipocket.ssh.ProjectDir

@Composable
fun ProjectsScreen(
    state: AppUiState,
    onRefresh: () -> Unit,
    onCreateProject: (String) -> Unit,
    onOpenProject: (ProjectDir, Boolean) -> Unit,
    onOpenTerminal: () -> Unit,
    onDisconnect: () -> Unit,
) {
    var showCreateDialog by remember { mutableStateOf(false) }
    var newProjectName by remember { mutableStateOf("") }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(SlateBg)
            .padding(horizontal = 18.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        // Header
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.weight(1f),
            ) {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(SlateSurface)
                        .border(1.dp, SlateBorder, RoundedCornerShape(14.dp)),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = "π",
                        fontSize = 20.sp,
                        fontWeight = FontWeight.Bold,
                        fontFamily = FontFamily.Serif,
                        color = EmeraldAccent,
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = state.savedProfile?.label ?: "Pi Server",
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = (-0.3).sp,
                        color = TextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = state.savedProfile?.let { "${it.username}@${it.host}" } ?: "已连接",
                        fontSize = 11.sp,
                        fontFamily = FontFamily.Monospace,
                        color = TextMuted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                HeaderIconPill(
                    icon = Icons.Rounded.Terminal,
                    contentDescription = "终端",
                    tint = TextPrimary,
                    onClick = onOpenTerminal,
                )
                HeaderIconPill(
                    icon = Icons.Rounded.Refresh,
                    contentDescription = "刷新",
                    tint = TextPrimary,
                    isLoading = state.isRefreshing,
                    onClick = onRefresh,
                )
                HeaderIconPill(
                    icon = Icons.AutoMirrored.Rounded.Logout,
                    contentDescription = "断开",
                    tint = RoseError,
                    onClick = onDisconnect,
                )
            }
        }

        // Compact status capsules (replaces the old oversized RAM card)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val piVersion = state.probe?.piVersion
            StatusPill(
                dotColor = if (piVersion != null) EmeraldAccent else AmberWarn,
                label = if (piVersion != null) "pi $piVersion" else "pi 未找到",
                bg = if (piVersion != null) AccentSoft else SlateSurface,
                border = if (piVersion != null) EmeraldAccent.copy(alpha = 0.28f) else AmberWarn.copy(alpha = 0.3f),
                textColor = if (piVersion != null) EmeraldAccent else AmberWarn,
            )

            state.memory?.let { mem ->
                val memColor = when {
                    mem.ramFraction > 0.85f -> RoseError
                    mem.ramFraction > 0.65f -> AmberWarn
                    else -> EmeraldAccent
                }
                Row(
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(SlateSurface)
                        .border(1.dp, SlateBorder, CircleShape)
                        .padding(horizontal = 10.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(7.dp),
                ) {
                    Text(
                        text = "RAM ${mem.ramUsedMb}/${mem.ramTotalMb}M",
                        fontSize = 11.sp,
                        fontFamily = FontFamily.Monospace,
                        color = TextPrimary,
                    )
                    Box(
                        modifier = Modifier
                            .width(34.dp)
                            .height(5.dp)
                            .clip(CircleShape)
                            .background(SlateSurfaceHigh),
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth(mem.ramFraction.coerceIn(0.05f, 1f))
                                .height(5.dp)
                                .clip(CircleShape)
                                .background(memColor),
                        )
                    }
                }

                if (mem.swapTotalMb > 0) {
                    StatusPill(
                        dotColor = if (mem.swapUsedMb > 0) AmberWarn else TextMuted,
                        label = "Swap ${mem.swapUsedMb}/${mem.swapTotalMb}M",
                    )
                }
            }

            state.probe?.diskSummary?.takeIf { it.isNotBlank() }?.let { disk ->
                val shortDisk = Regex("\\(([^)]+)\\)").find(disk)?.groupValues?.getOrNull(1)
                    ?.let { "磁盘 $it" } ?: disk
                StatusPill(dotColor = TextMuted, label = shortDisk)
            }
        }

        // Projects section header
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 4.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = "项目",
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = TextPrimary,
                )
                Text(
                    text = state.savedProfile?.workspaceRoot ?: "~/code",
                    fontSize = 11.sp,
                    fontFamily = FontFamily.Monospace,
                    color = TextSecondary,
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(SlateSurface)
                        .border(1.dp, SlateBorder, CircleShape)
                        .padding(horizontal = 8.dp, vertical = 2.dp),
                )
            }
            Button(
                onClick = { showCreateDialog = true },
                shape = CircleShape,
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = EmeraldAccent,
                    contentColor = Color(0xFF0B1F1C),
                ),
                modifier = Modifier.height(34.dp),
            ) {
                Icon(Icons.Rounded.Add, null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(4.dp))
                Text("新建", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
            }
        }

        // Projects & Sessions List
        LazyColumn(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(10.dp),
            contentPadding = PaddingValues(bottom = 16.dp),
        ) {
            if (state.projects.isEmpty()) {
                item {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(22.dp))
                            .background(SlateSurface)
                            .border(1.dp, SlateBorder, RoundedCornerShape(22.dp))
                            .padding(horizontal = 20.dp, vertical = 28.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .size(48.dp)
                                .clip(RoundedCornerShape(16.dp))
                                .background(SlateSurfaceHigh),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                Icons.Rounded.Folder,
                                contentDescription = null,
                                tint = TextMuted,
                                modifier = Modifier.size(24.dp),
                            )
                        }
                        Text(
                            text = if (state.isRefreshing) "正在读取项目目录…" else "还没有项目",
                            fontSize = 15.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = TextPrimary,
                        )
                        Text(
                            text = "在 ${state.savedProfile?.workspaceRoot ?: "~/code"} 中创建新项目，会自动初始化 Git。",
                            fontSize = 12.sp,
                            color = TextSecondary,
                        )
                        Spacer(Modifier.height(2.dp))
                        Button(
                            onClick = { showCreateDialog = true },
                            shape = CircleShape,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = AccentSoft,
                                contentColor = EmeraldAccent,
                            ),
                        ) {
                            Icon(Icons.Rounded.Add, null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("创建第一个项目", fontSize = 12.sp, fontWeight = FontWeight.Medium)
                        }
                    }
                }
            }

            items(state.projects, key = { it.fullPath }) { project ->
                ProjectCard(
                    project = project,
                    onOpen = { onOpenProject(project, false) },
                    onContinue = { onOpenProject(project, true) },
                )
            }

            if (state.recentSessions.isNotEmpty()) {
                item {
                    Text(
                        text = "最近会话",
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = TextSecondary,
                        modifier = Modifier.padding(top = 12.dp, bottom = 2.dp, start = 2.dp),
                    )
                }
                items(state.recentSessions.take(5), key = { it.path }) { sess ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(16.dp))
                            .background(SlateSurface.copy(alpha = 0.7f))
                            .border(1.dp, SlateBorder.copy(alpha = 0.8f), RoundedCornerShape(16.dp))
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Icon(
                            Icons.Rounded.History,
                            contentDescription = null,
                            tint = TextMuted,
                            modifier = Modifier.size(15.dp),
                        )
                        Text(
                            text = sess.name,
                            fontSize = 11.sp,
                            fontFamily = FontFamily.Monospace,
                            color = TextSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }
        }
    }

    if (showCreateDialog) {
        val previewName = newProjectName.trim().ifBlank { "my-app" }
        val rootPath = (state.savedProfile?.workspaceRoot ?: "~/code").trimEnd('/')
        AlertDialog(
            onDismissRequest = { showCreateDialog = false },
            containerColor = SlateSurface,
            shape = RoundedCornerShape(24.dp),
            title = {
                Text("新建项目", fontWeight = FontWeight.Bold, color = TextPrimary)
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = newProjectName,
                        onValueChange = { newProjectName = it },
                        label = { Text("文件夹名（字母 / 数字 / - / _）") },
                        singleLine = true,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Text(
                        text = "$rootPath/$previewName · git init",
                        fontSize = 11.sp,
                        fontFamily = FontFamily.Monospace,
                        color = TextSecondary,
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(SlateSurfaceHigh)
                            .padding(horizontal = 10.dp, vertical = 4.dp),
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        if (newProjectName.isNotBlank()) {
                            onCreateProject(newProjectName.trim())
                            newProjectName = ""
                            showCreateDialog = false
                        }
                    },
                    enabled = newProjectName.isNotBlank(),
                    shape = CircleShape,
                ) {
                    Text("创建")
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { showCreateDialog = false },
                    shape = CircleShape,
                ) {
                    Text("取消", color = TextSecondary)
                }
            },
        )
    }
}

@Composable
private fun HeaderIconPill(
    icon: ImageVector,
    contentDescription: String,
    tint: Color,
    isLoading: Boolean = false,
    onClick: () -> Unit,
) {
    Box(
        modifier = Modifier
            .size(38.dp)
            .clip(CircleShape)
            .background(SlateSurface)
            .border(1.dp, SlateBorder, CircleShape)
            .clickable(enabled = !isLoading, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        if (isLoading) {
            CircularProgressIndicator(
                modifier = Modifier.size(16.dp),
                strokeWidth = 2.dp,
                color = EmeraldAccent,
            )
        } else {
            Icon(
                imageVector = icon,
                contentDescription = contentDescription,
                tint = tint,
                modifier = Modifier.size(18.dp),
            )
        }
    }
}

@Composable
private fun StatusPill(
    dotColor: Color,
    label: String,
    bg: Color = SlateSurface,
    border: Color = SlateBorder,
    textColor: Color = TextSecondary,
) {
    Row(
        modifier = Modifier
            .clip(CircleShape)
            .background(bg)
            .border(1.dp, border, CircleShape)
            .padding(horizontal = 10.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Box(
            modifier = Modifier
                .size(6.dp)
                .clip(CircleShape)
                .background(dotColor),
        )
        Text(
            text = label,
            fontSize = 11.sp,
            fontFamily = FontFamily.Monospace,
            fontWeight = FontWeight.Medium,
            color = textColor,
            maxLines = 1,
        )
    }
}

@Composable
private fun ProjectCard(
    project: ProjectDir,
    onOpen: () -> Unit,
    onContinue: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .background(SlateSurface)
            .border(1.dp, SlateBorder, RoundedCornerShape(20.dp))
            .clickable(onClick = onOpen)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(
            modifier = Modifier
                .size(42.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(if (project.isGitRepo) AccentSoft else SlateSurfaceHigh),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = Icons.Rounded.Folder,
                contentDescription = null,
                tint = if (project.isGitRepo) EmeraldAccent else TextSecondary,
                modifier = Modifier.size(21.dp),
            )
        }
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text(
                text = project.name,
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold,
                color = TextPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text(
                    text = if (project.isGitRepo) "git" else "dir",
                    fontSize = 10.sp,
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.Medium,
                    color = if (project.isGitRepo) EmeraldAccent else TextSecondary,
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(if (project.isGitRepo) AccentSoft else SlateSurfaceHigh)
                        .padding(horizontal = 7.dp, vertical = 1.dp),
                )
                Text(
                    text = project.fullPath.replace(Regex("^/home/[^/]+"), "~"),
                    fontSize = 11.sp,
                    fontFamily = FontFamily.Monospace,
                    color = TextMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        Row(
            modifier = Modifier
                .clip(CircleShape)
                .background(SlateSurfaceHigh)
                .border(1.dp, SlateBorder, CircleShape)
                .clickable(onClick = onContinue)
                .padding(horizontal = 10.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Icon(Icons.Rounded.History, null, tint = TextPrimary, modifier = Modifier.size(14.dp))
            Text("续聊", fontSize = 11.sp, fontWeight = FontWeight.Medium, color = TextPrimary)
        }
        Icon(
            imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
            contentDescription = null,
            tint = TextMuted,
            modifier = Modifier.size(18.dp),
        )
    }
}
