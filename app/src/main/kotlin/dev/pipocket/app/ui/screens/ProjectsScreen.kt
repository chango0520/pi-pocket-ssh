package dev.pipocket.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.automirrored.rounded.Logout
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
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
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.pipocket.app.ui.AppUiState
import dev.pipocket.app.ui.theme.AmberWarn
import dev.pipocket.app.ui.theme.EmeraldAccent
import dev.pipocket.app.ui.theme.IndigoAccent
import dev.pipocket.app.ui.theme.RoseError
import dev.pipocket.app.ui.theme.SlateBg
import dev.pipocket.app.ui.theme.SlateBorder
import dev.pipocket.app.ui.theme.SlateSurface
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
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        // Header
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column {
                Text(
                    text = state.savedProfile?.label ?: "Pi 服务器",
                    fontSize = 19.sp,
                    fontWeight = FontWeight.Bold,
                    color = TextPrimary,
                )
                Text(
                    text = "${state.probe?.whoami ?: "dev"} · ${state.probe?.piVersion ?: "未检测到 pi"}",
                    fontSize = 12.sp,
                    color = if (state.probe?.piVersion != null) EmeraldAccent else AmberWarn,
                )
            }
            Row {
                IconButton(onClick = onOpenTerminal) {
                    Icon(Icons.Rounded.Terminal, contentDescription = "应急终端", tint = TextPrimary)
                }
                IconButton(onClick = onRefresh) {
                    Icon(Icons.Rounded.Refresh, contentDescription = "刷新", tint = TextPrimary)
                }
                IconButton(onClick = onDisconnect) {
                    Icon(Icons.AutoMirrored.Rounded.Logout, contentDescription = "断开", tint = RoseError)
                }
            }
        }

        // Memory card
        state.memory?.let { mem ->
            val barColor = when {
                mem.ramFraction > 0.85f -> RoseError
                mem.ramFraction > 0.65f -> AmberWarn
                else -> EmeraldAccent
            }
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(SlateSurface)
                    .border(1.dp, SlateBorder, RoundedCornerShape(12.dp))
                    .padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        "RAM ${mem.ramUsedMb}/${mem.ramTotalMb} MB",
                        fontSize = 12.sp,
                        fontFamily = FontFamily.Monospace,
                        color = TextPrimary,
                    )
                    Text(
                        "Swap ${mem.swapUsedMb}/${mem.swapTotalMb} MB",
                        fontSize = 12.sp,
                        fontFamily = FontFamily.Monospace,
                        color = TextSecondary,
                    )
                }
                LinearProgressIndicator(
                    progress = { mem.ramFraction },
                    modifier = Modifier.fillMaxWidth(),
                    color = barColor,
                    trackColor = SlateBorder,
                )
                state.probe?.diskSummary?.takeIf { it.isNotBlank() }?.let {
                    Text("磁盘: $it", fontSize = 11.sp, color = TextSecondary)
                }
            }
        }

        // Projects header + add button
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "项目 (${state.savedProfile?.workspaceRoot ?: "~/code"})",
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
                color = TextPrimary,
            )
            TextButton(onClick = { showCreateDialog = true }) {
                Icon(Icons.Rounded.Add, null, modifier = Modifier.size(16.dp))
                Text("新建项目")
            }
        }

        LazyColumn(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (state.projects.isEmpty()) {
                item {
                    Text(
                        text = "还没有项目文件夹，点右上角「新建项目」创建一个并自动 git init。",
                        fontSize = 13.sp,
                        color = TextSecondary,
                        modifier = Modifier.padding(vertical = 24.dp),
                    )
                }
            }
            items(state.projects, key = { it.fullPath }) { project ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(SlateSurface)
                        .border(1.dp, SlateBorder, RoundedCornerShape(12.dp))
                        .clickable { onOpenProject(project, false) }
                        .padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.weight(1f),
                    ) {
                        Icon(Icons.Rounded.Folder, null, tint = IndigoAccent)
                        Column {
                            Text(project.name, fontWeight = FontWeight.SemiBold, color = TextPrimary)
                            Text(
                                text = if (project.isGitRepo) "Git 仓库" else "普通目录",
                                fontSize = 11.sp,
                                color = TextSecondary,
                            )
                        }
                    }
                    TextButton(onClick = { onOpenProject(project, true) }) {
                        Icon(Icons.Rounded.History, null, modifier = Modifier.size(15.dp))
                        Text("续聊", fontSize = 12.sp)
                    }
                }
            }

            if (state.recentSessions.isNotEmpty()) {
                item {
                    Text(
                        text = "最近会话文件 (${state.recentSessions.size})",
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = TextSecondary,
                        modifier = Modifier.padding(top = 12.dp, bottom = 4.dp),
                    )
                }
                items(state.recentSessions.take(5), key = { it.path }) { sess ->
                    Text(
                        text = "• ${sess.name}",
                        fontSize = 11.sp,
                        fontFamily = FontFamily.Monospace,
                        color = TextSecondary,
                        modifier = Modifier.padding(horizontal = 4.dp),
                    )
                }
            }
        }
    }

    if (showCreateDialog) {
        AlertDialog(
            onDismissRequest = { showCreateDialog = false },
            title = { Text("新建项目") },
            text = {
                OutlinedTextField(
                    value = newProjectName,
                    onValueChange = { newProjectName = it },
                    label = { Text("文件夹名（字母/数字/-/_）") },
                    singleLine = true,
                )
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
                ) { Text("创建") }
            },
            dismissButton = {
                TextButton(onClick = { showCreateDialog = false }) { Text("取消") }
            },
        )
    }
}
