package dev.pipocket.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.pipocket.app.ui.AppScreen
import dev.pipocket.app.ui.MainViewModel
import dev.pipocket.app.ui.screens.ChatScreen
import dev.pipocket.app.ui.screens.HostSetupScreen
import dev.pipocket.app.ui.screens.ProjectsScreen
import dev.pipocket.app.ui.screens.TerminalScreen
import dev.pipocket.app.ui.theme.AccentSoft
import dev.pipocket.app.ui.theme.EmeraldAccent
import dev.pipocket.app.ui.theme.PiPocketTheme
import dev.pipocket.app.ui.theme.RoseError
import dev.pipocket.app.ui.theme.SlateBg
import dev.pipocket.app.ui.theme.SlateBorder
import dev.pipocket.app.ui.theme.SlateSurface
import dev.pipocket.app.ui.theme.TextPrimary
import dev.pipocket.app.ui.theme.TextSecondary
import kotlinx.coroutines.delay

class MainActivity : ComponentActivity() {
    private val viewModel: MainViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            PiPocketTheme {
                val state by viewModel.state.collectAsStateWithLifecycle()
                val bannerText = state.errorBanner ?: state.infoBanner
                val isError = state.errorBanner != null

                LaunchedEffect(state.infoBanner, state.errorBanner) {
                    if (state.errorBanner == null && state.infoBanner != null) {
                        delay(2_800)
                        viewModel.clearBanners()
                    }
                }

                androidx.compose.foundation.layout.Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(SlateBg)
                        .safeDrawingPadding(),
                ) {
                    AnimatedVisibility(
                        visible = bannerText != null,
                        enter = slideInVertically { -it } + fadeIn(),
                        exit = slideOutVertically { -it } + fadeOut(),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 6.dp),
                    ) {
                        val shape = if (isError) RoundedCornerShape(18.dp) else CircleShape
                        Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                            Row(
                                modifier = Modifier
                                    .clip(shape)
                                    .background(if (isError) SlateSurface else AccentSoft)
                                    .border(
                                        1.dp,
                                        if (isError) RoseError.copy(alpha = 0.55f) else EmeraldAccent.copy(alpha = 0.45f),
                                        shape,
                                    )
                                    .clickable { viewModel.clearBanners() }
                                    .padding(horizontal = 14.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(7.dp)
                                        .clip(CircleShape)
                                        .background(if (isError) RoseError else EmeraldAccent),
                                )
                                Text(
                                    text = bannerText.orEmpty(),
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Medium,
                                    color = if (isError) RoseError else TextPrimary,
                                    modifier = Modifier.weight(1f, fill = false),
                                )
                                Icon(
                                    imageVector = Icons.Rounded.Close,
                                    contentDescription = "关闭",
                                    tint = TextSecondary,
                                    modifier = Modifier.size(14.dp),
                                )
                            }
                        }
                    }

                    Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                        when (state.screen) {
                            AppScreen.HOST_SETUP -> HostSetupScreen(
                                state = state,
                                onConnect = viewModel::saveAndConnect,
                                onQuickConnect = viewModel::quickConnectSaved,
                            )

                            AppScreen.PROJECTS -> ProjectsScreen(
                                state = state,
                                onRefresh = viewModel::refreshProjects,
                                onCreateProject = viewModel::createProject,
                                onOpenProject = { proj, cont -> viewModel.openProject(proj, continueLast = cont) },
                                onOpenTerminal = { viewModel.navigateTo(AppScreen.TERMINAL) },
                                onDisconnect = viewModel::disconnect,
                            )

                            AppScreen.CHAT -> ChatScreen(
                                state = state,
                                onBack = { viewModel.navigateTo(AppScreen.PROJECTS) },
                                onSendPrompt = viewModel::sendPrompt,
                                onAbort = viewModel::abortRun,
                                onNewSession = viewModel::newSession,
                                onSwitchModel = viewModel::switchModel,
                                onReloadModels = viewModel::reloadModels,
                                onSetThinking = viewModel::setThinkingLevel,
                                onCompact = viewModel::compactContext,
                                onQuickCommand = viewModel::runQuickCommand,
                                onOpenTerminal = { viewModel.navigateTo(AppScreen.TERMINAL) },
                                onUiConfirm = viewModel::answerExtensionUiConfirm,
                                onUiValue = viewModel::answerExtensionUiValue,
                                onUiCancel = viewModel::cancelExtensionUi,
                            )

                            AppScreen.TERMINAL -> TerminalScreen(
                                state = state,
                                onBack = {
                                    val back = if (state.activeProject != null) AppScreen.CHAT else AppScreen.PROJECTS
                                    viewModel.navigateTo(back)
                                },
                                onReconnect = { viewModel.openTerminal() },
                                onSendLine = viewModel::sendTerminalLine,
                                onSendRaw = viewModel::sendTerminalRaw,
                            )
                        }
                    }
                }

                state.pendingHostKeyPrompt?.let { prompt ->
                    AlertDialog(
                        onDismissRequest = { viewModel.resolveHostKey(false) },
                        containerColor = SlateSurface,
                        shape = RoundedCornerShape(24.dp),
                        title = { Text("确认 SSH 主机指纹") },
                        text = { Text("${prompt.host}\n\n${prompt.message}", fontSize = 12.sp, color = TextSecondary) },
                        confirmButton = {
                            Button(
                                onClick = { viewModel.resolveHostKey(true) },
                                shape = CircleShape,
                            ) { Text("信任并连接") }
                        },
                        dismissButton = {
                            TextButton(onClick = { viewModel.resolveHostKey(false) }) { Text("拒绝") }
                        },
                    )
                }
            }
        }
    }
}
