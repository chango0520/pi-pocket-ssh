package dev.pipocket.app.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ChatBubbleOutline
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Hub
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalDrawerSheet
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
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.pipocket.app.ui.AppUiState
import dev.pipocket.app.ui.theme.AccentSoft
import dev.pipocket.app.ui.theme.AmberWarn
import dev.pipocket.app.ui.theme.AppRadius
import dev.pipocket.app.ui.theme.AppSpace
import dev.pipocket.app.ui.theme.EmeraldAccent
import dev.pipocket.app.ui.theme.RoseError
import dev.pipocket.app.ui.theme.RoseSoft
import dev.pipocket.app.ui.theme.SlateBg
import dev.pipocket.app.ui.theme.SlateBorder
import dev.pipocket.app.ui.theme.SlateSurface
import dev.pipocket.app.ui.theme.SlateSurfaceHigh
import dev.pipocket.app.ui.theme.TextMuted
import dev.pipocket.app.ui.theme.TextPrimary
import dev.pipocket.app.ui.theme.TextSecondary
import dev.pipocket.ssh.ProjectDir
import dev.pipocket.ssh.RemoteSessionFile
import dev.pipocket.ssh.ServerOps
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun AppDrawerContent(
    state: AppUiState,
    onRefresh: () -> Unit,
    onCreateProject: (String) -> Unit,
    onDeleteProject: (ProjectDir) -> Unit,
    onNewChatInProject: (ProjectDir) -> Unit,
    onSelectSession: (ProjectDir, RemoteSessionFile) -> Unit,
    onSelectOrphanSession: (RemoteSessionFile) -> Unit,
    onDeleteSession: (RemoteSessionFile) -> Unit,
    onOpenProviders: () -> Unit,
    onOpenHostSettings: () -> Unit,
) {
    val haptics = LocalHapticFeedback.current
    var showCreateDialog by remember { mutableStateOf(false) }
    var newProjectName by remember { mutableStateOf("") }
    var expandedProjectPath by remember { mutableStateOf(state.activeProject?.fullPath) }
    var menuProject by remember { mutableStateOf<ProjectDir?>(null) }
    var menuSession by remember { mutableStateOf<Pair<ProjectDir?, RemoteSessionFile>?>(null) }
    var confirmDeleteProject by remember { mutableStateOf<ProjectDir?>(null) }
    var confirmDeleteSession by remember { mutableStateOf<RemoteSessionFile?>(null) }

    LaunchedEffect(state.activeProject?.fullPath) {
        if (expandedProjectPath == null && state.activeProject != null) {
            expandedProjectPath = state.activeProject.fullPath
        }
    }

    val sessionsByProject = remember(state.projects, state.recentSessions) {
        state.projects.associate { proj ->
            proj.fullPath to state.recentSessions.filter { ServerOps.sessionMatchesProject(it, proj) }
        }
    }
    val matchedSessionPaths = remember(sessionsByProject) {
        sessionsByProject.values.flatten().map { it.path }.toSet()
    }
    val orphanSessions = remember(state.recentSessions, matchedSessionPaths) {
        state.recentSessions.filterNot { it.path in matchedSessionPaths }
    }

    ModalDrawerSheet(
        drawerContainerColor = SlateSurface,
        drawerShape = RoundedCornerShape(topEnd = AppRadius.xl, bottomEnd = AppRadius.xl),
        modifier = Modifier.width(304.dp),
    ) {
        Column(
            modifier = Modifier
                .fillMaxHeight()
                .padding(horizontal = AppSpace.md, vertical = AppSpace.md),
        ) {
            // Header
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 4.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.weight(1f),
                ) {
                    Box(
                        modifier = Modifier
                            .size(36.dp)
                            .clip(RoundedCornerShape(AppRadius.sm))
                            .background(SlateSurfaceHigh)
                            .border(1.dp, SlateBorder, RoundedCornerShape(AppRadius.sm)),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = "π",
                            fontSize = 19.sp,
                            fontWeight = FontWeight.Bold,
                            fontFamily = FontFamily.Serif,
                            color = EmeraldAccent,
                        )
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = state.savedProfile?.label ?: "Pi Pocket",
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Bold,
                            color = TextPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp),
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(6.dp)
                                    .clip(CircleShape)
                                    .background(
                                        when {
                                            state.isConnected -> EmeraldAccent
                                            state.isConnecting -> AmberWarn
                                            else -> TextMuted
                                        },
                                    ),
                            )
                            val subtitle = when {
                                state.isConnecting -> "连接中…"
                                state.isConnected -> state.probe?.piVersion?.let { "pi $it" } ?: "已连接"
                                else -> "未连接"
                            }
                            Text(
                                text = subtitle,
                                fontSize = 11.sp,
                                fontFamily = FontFamily.Monospace,
                                color = TextSecondary,
                                maxLines = 1,
                            )
                        }
                    }
                }
                Box(
                    modifier = Modifier
                        .size(34.dp)
                        .clip(CircleShape)
                        .background(SlateSurfaceHigh)
                        .clickable(enabled = !state.isRefreshing, onClick = onRefresh),
                    contentAlignment = Alignment.Center,
                ) {
                    if (state.isRefreshing) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(15.dp),
                            strokeWidth = 2.dp,
                            color = EmeraldAccent,
                        )
                    } else {
                        Icon(
                            imageVector = Icons.Rounded.Refresh,
                            contentDescription = "刷新",
                            tint = TextSecondary,
                            modifier = Modifier.size(17.dp),
                        )
                    }
                }
            }

            Spacer(Modifier.height(AppSpace.lg))

            // Expandable projects & inline sessions (clean rows, long-press for actions)
            LazyColumn(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                item(key = "hdr-projects") {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 4.dp, vertical = 4.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = "项目与对话",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = TextSecondary,
                        )
                        Row(
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(AccentSoft)
                                .clickable { showCreateDialog = true }
                                .padding(horizontal = 9.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(3.dp),
                        ) {
                            Icon(Icons.Rounded.Add, null, tint = EmeraldAccent, modifier = Modifier.size(14.dp))
                            Text("新建项目", fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = EmeraldAccent)
                        }
                    }
                }

                if (state.projects.isEmpty()) {
                    item(key = "empty-projects") {
                        Text(
                            text = if (state.isConnecting || state.isRefreshing) "正在读取项目…" else "暂无项目，点上方「新建项目」创建",
                            fontSize = 12.sp,
                            color = TextMuted,
                            modifier = Modifier.padding(vertical = 10.dp, horizontal = 8.dp),
                        )
                    }
                } else {
                    items(state.projects, key = { it.fullPath }) { project ->
                        val isActiveProj = state.activeProject?.fullPath == project.fullPath
                        val isExpanded = expandedProjectPath == project.fullPath
                        val sessions = sessionsByProject[project.fullPath].orEmpty()
                        val chevronDeg by animateFloatAsState(
                            targetValue = if (isExpanded) 90f else 0f,
                            animationSpec = tween(durationMillis = 200, easing = FastOutSlowInEasing),
                            label = "projectChevron",
                        )

                        Column(modifier = Modifier.fillMaxWidth()) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(AppRadius.sm))
                                    .background(
                                        when {
                                            isActiveProj -> AccentSoft
                                            isExpanded -> SlateSurfaceHigh.copy(alpha = 0.55f)
                                            else -> Color.Transparent
                                        },
                                    )
                                    .combinedClickable(
                                        onClick = {
                                            expandedProjectPath = if (isExpanded) null else project.fullPath
                                        },
                                        onLongClick = {
                                            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                            menuProject = project
                                        },
                                    )
                                    .padding(horizontal = 8.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.ChevronRight,
                                    contentDescription = null,
                                    tint = if (isActiveProj) EmeraldAccent else TextMuted,
                                    modifier = Modifier
                                        .size(16.dp)
                                        .rotate(chevronDeg),
                                )
                                Icon(
                                    imageVector = if (isExpanded || isActiveProj) Icons.Rounded.FolderOpen else Icons.Rounded.Folder,
                                    contentDescription = null,
                                    tint = if (isActiveProj) EmeraldAccent else TextSecondary,
                                    modifier = Modifier.size(18.dp),
                                )
                                Spacer(Modifier.width(2.dp))
                                Text(
                                    text = project.name,
                                    fontSize = 14.sp,
                                    fontWeight = if (isActiveProj) FontWeight.SemiBold else FontWeight.Normal,
                                    color = if (isActiveProj) EmeraldAccent else TextPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f),
                                )
                                if (sessions.isNotEmpty()) {
                                    Text(
                                        text = "${sessions.size}",
                                        fontSize = 11.sp,
                                        fontFamily = FontFamily.Monospace,
                                        color = if (isActiveProj) EmeraldAccent else TextMuted,
                                    )
                                }
                            }

                            AnimatedVisibility(
                                visible = isExpanded,
                                enter = expandVertically(tween(220, easing = FastOutSlowInEasing)) + fadeIn(tween(180)),
                                exit = shrinkVertically(tween(180, easing = FastOutSlowInEasing)) + fadeOut(tween(120)),
                            ) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(start = 24.dp, top = 3.dp, bottom = 6.dp),
                                    verticalArrangement = Arrangement.spacedBy(2.dp),
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(RoundedCornerShape(AppRadius.sm))
                                            .clickable { onNewChatInProject(project) }
                                            .padding(horizontal = 10.dp, vertical = 8.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.Add,
                                            contentDescription = null,
                                            tint = EmeraldAccent,
                                            modifier = Modifier.size(15.dp),
                                        )
                                        Text(
                                            text = "新对话",
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.Medium,
                                            color = EmeraldAccent,
                                        )
                                    }

                                    if (sessions.isEmpty()) {
                                        Text(
                                            text = "暂无历史对话",
                                            fontSize = 11.sp,
                                            color = TextMuted,
                                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                                        )
                                    } else {
                                        sessions.forEach { sess ->
                                            SessionRow(
                                                session = sess,
                                                isActive = state.activeSessionFile == sess.path,
                                                onClick = { onSelectSession(project, sess) },
                                                onLongClick = {
                                                    haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                                    menuSession = project to sess
                                                },
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                if (orphanSessions.isNotEmpty()) {
                    item(key = "hdr-other") {
                        Text(
                            text = "其他会话",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = TextMuted,
                            modifier = Modifier.padding(top = AppSpace.md, bottom = 2.dp, start = 8.dp),
                        )
                    }
                    items(orphanSessions.take(8), key = { it.path }) { sess ->
                        SessionRow(
                            session = sess,
                            isActive = state.activeSessionFile == sess.path,
                            showProjectPrefix = true,
                            onClick = { onSelectOrphanSession(sess) },
                            onLongClick = {
                                haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                menuSession = null to sess
                            },
                        )
                    }
                }

                item(key = "hint-longpress") {
                    Text(
                        text = "长按项目或对话可管理 / 删除",
                        fontSize = 10.sp,
                        color = TextMuted.copy(alpha = 0.75f),
                        modifier = Modifier.padding(top = 12.dp, start = 8.dp, bottom = 4.dp),
                    )
                }
            }

            HorizontalDivider(color = SlateBorder, modifier = Modifier.padding(vertical = AppSpace.sm))

            DrawerFooterItem(
                icon = Icons.Rounded.Hub,
                label = "中转站与模型",
                trailingDotColor = if (state.hasProviderWarning) AmberWarn else null,
                onClick = onOpenProviders,
            )
            DrawerFooterItem(
                icon = Icons.Rounded.Settings,
                label = "服务器与连接",
                onClick = onOpenHostSettings,
            )
        }
    }

    // Long-press action dialog: Project
    menuProject?.let { proj ->
        AlertDialog(
            onDismissRequest = { menuProject = null },
            containerColor = SlateSurface,
            shape = RoundedCornerShape(AppRadius.xl),
            title = {
                Text(
                    text = proj.name,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold,
                    color = TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    ActionDialogRow(
                        icon = Icons.Rounded.Add,
                        label = "在此项目新建对话",
                        tint = EmeraldAccent,
                        bg = AccentSoft,
                        onClick = {
                            menuProject = null
                            onNewChatInProject(proj)
                        },
                    )
                    ActionDialogRow(
                        icon = Icons.Rounded.DeleteOutline,
                        label = "删除项目",
                        tint = RoseError,
                        bg = RoseSoft,
                        onClick = {
                            menuProject = null
                            confirmDeleteProject = proj
                        },
                    )
                }
            },
            confirmButton = {},
            dismissButton = {
                TextButton(onClick = { menuProject = null }) {
                    Text("取消", color = TextSecondary)
                }
            },
        )
    }

    // Long-press action dialog: Session
    menuSession?.let { (proj, sess) ->
        AlertDialog(
            onDismissRequest = { menuSession = null },
            containerColor = SlateSurface,
            shape = RoundedCornerShape(AppRadius.xl),
            title = {
                Text(
                    text = sess.title.ifBlank { sess.name },
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold,
                    color = TextPrimary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    ActionDialogRow(
                        icon = Icons.Rounded.ChatBubbleOutline,
                        label = "打开此对话",
                        tint = EmeraldAccent,
                        bg = AccentSoft,
                        onClick = {
                            menuSession = null
                            if (proj != null) onSelectSession(proj, sess) else onSelectOrphanSession(sess)
                        },
                    )
                    ActionDialogRow(
                        icon = Icons.Rounded.DeleteOutline,
                        label = "删除对话",
                        tint = RoseError,
                        bg = RoseSoft,
                        onClick = {
                            menuSession = null
                            confirmDeleteSession = sess
                        },
                    )
                }
            },
            confirmButton = {},
            dismissButton = {
                TextButton(onClick = { menuSession = null }) {
                    Text("取消", color = TextSecondary)
                }
            },
        )
    }

    // Create project dialog
    if (showCreateDialog) {
        val previewName = newProjectName.trim().ifBlank { "my-app" }
        val rootPath = (state.savedProfile?.workspaceRoot ?: "~/code").trimEnd('/')
        AlertDialog(
            onDismissRequest = { showCreateDialog = false },
            containerColor = SlateSurface,
            shape = RoundedCornerShape(AppRadius.xl),
            title = { Text("新建项目", fontWeight = FontWeight.Bold, color = TextPrimary) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = newProjectName,
                        onValueChange = { newProjectName = it },
                        label = { Text("文件夹名（字母 / 数字 / - / _）") },
                        singleLine = true,
                        shape = RoundedCornerShape(AppRadius.md),
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Text(
                        text = "$rootPath/$previewName · git init",
                        fontSize = 11.sp,
                        fontFamily = FontFamily.Monospace,
                        color = TextSecondary,
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(SlateBg)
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
                    colors = ButtonDefaults.buttonColors(
                        containerColor = EmeraldAccent,
                        contentColor = Color(0xFF0B1F1C),
                    ),
                ) {
                    Text("创建", fontWeight = FontWeight.SemiBold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showCreateDialog = false }) {
                    Text("取消", color = TextSecondary)
                }
            },
        )
    }

    // Confirm delete project
    confirmDeleteProject?.let { proj ->
        AlertDialog(
            onDismissRequest = { confirmDeleteProject = null },
            containerColor = SlateSurface,
            shape = RoundedCornerShape(AppRadius.xl),
            title = { Text("确认删除项目？", fontWeight = FontWeight.Bold, color = TextPrimary) },
            text = {
                Text(
                    text = "将删除服务器目录 ${proj.fullPath} 及其中的所有文件，无法恢复。",
                    fontSize = 13.sp,
                    lineHeight = 19.sp,
                    color = TextSecondary,
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        onDeleteProject(proj)
                        confirmDeleteProject = null
                    },
                    shape = CircleShape,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = RoseError,
                        contentColor = Color(0xFF2A090F),
                    ),
                ) { Text("删除", fontWeight = FontWeight.SemiBold) }
            },
            dismissButton = {
                TextButton(onClick = { confirmDeleteProject = null }) {
                    Text("取消", color = TextSecondary)
                }
            },
        )
    }

    // Confirm delete session
    confirmDeleteSession?.let { sess ->
        AlertDialog(
            onDismissRequest = { confirmDeleteSession = null },
            containerColor = SlateSurface,
            shape = RoundedCornerShape(AppRadius.xl),
            title = { Text("确认删除对话？", fontWeight = FontWeight.Bold, color = TextPrimary) },
            text = {
                Text(
                    text = "将删除「${sess.title.ifBlank { sess.name }}」对应的会话记录文件，无法恢复。",
                    fontSize = 13.sp,
                    lineHeight = 19.sp,
                    color = TextSecondary,
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        onDeleteSession(sess)
                        confirmDeleteSession = null
                    },
                    shape = CircleShape,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = RoseError,
                        contentColor = Color(0xFF2A090F),
                    ),
                ) { Text("删除", fontWeight = FontWeight.SemiBold) }
            },
            dismissButton = {
                TextButton(onClick = { confirmDeleteSession = null }) {
                    Text("取消", color = TextSecondary)
                }
            },
        )
    }
}

@Composable
private fun ActionDialogRow(
    icon: ImageVector,
    label: String,
    tint: Color,
    bg: Color,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(AppRadius.md))
            .background(bg)
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(18.dp))
        Text(label, fontSize = 14.sp, fontWeight = FontWeight.Medium, color = tint)
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun SessionRow(
    session: RemoteSessionFile,
    isActive: Boolean,
    showProjectPrefix: Boolean = false,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
) {
    val timeLabel = remember(session.modifiedEpochSec) { formatSessionTime(session.modifiedEpochSec) }
    val displayTitle = remember(session.title, session.projectHint, showProjectPrefix, timeLabel) {
        val core = session.title.ifBlank { timeLabel.ifBlank { session.name } }
        if (showProjectPrefix && session.projectHint.isNotBlank()) "${session.projectHint} · $core" else core
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(AppRadius.sm))
            .background(if (isActive) SlateSurfaceHigh else Color.Transparent)
            .combinedClickable(onClick = onClick, onLongClick = onLongClick)
            .padding(horizontal = 10.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Icon(
            imageVector = if (showProjectPrefix) Icons.Rounded.History else Icons.Rounded.ChatBubbleOutline,
            contentDescription = null,
            tint = if (isActive) EmeraldAccent else TextMuted,
            modifier = Modifier.size(14.dp),
        )
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = displayTitle,
                fontSize = 12.sp,
                fontWeight = if (isActive) FontWeight.Medium else FontWeight.Normal,
                color = if (isActive) EmeraldAccent else TextPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (session.title.isNotBlank() && timeLabel.isNotBlank()) {
                Text(
                    text = timeLabel,
                    fontSize = 10.sp,
                    fontFamily = FontFamily.Monospace,
                    color = TextMuted,
                    maxLines = 1,
                )
            }
        }
    }
}

@Composable
private fun DrawerFooterItem(
    icon: ImageVector,
    label: String,
    trailingDotColor: Color? = null,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(AppRadius.sm))
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Icon(icon, contentDescription = null, tint = TextSecondary, modifier = Modifier.size(19.dp))
        Text(
            text = label,
            fontSize = 14.sp,
            color = TextPrimary,
            modifier = Modifier.weight(1f),
        )
        if (trailingDotColor != null) {
            Box(
                modifier = Modifier
                    .size(7.dp)
                    .clip(CircleShape)
                    .background(trailingDotColor),
            )
        }
    }
}

private fun formatSessionTime(epochSec: Long): String {
    if (epochSec <= 0L) return ""
    val fmt = SimpleDateFormat("MM-dd HH:mm", Locale.getDefault())
    return fmt.format(Date(epochSec * 1000L))
}
