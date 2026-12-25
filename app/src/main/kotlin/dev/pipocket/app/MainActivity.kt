package dev.pipocket.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.pipocket.app.ui.AppScreen
import dev.pipocket.app.ui.MainViewModel
import dev.pipocket.app.ui.screens.ChatScreen
import dev.pipocket.app.ui.screens.HostSetupScreen
import dev.pipocket.app.ui.screens.ProjectsScreen
import dev.pipocket.app.ui.screens.TerminalScreen
import dev.pipocket.app.ui.theme.EmeraldAccent
import dev.pipocket.app.ui.theme.PiPocketTheme
import dev.pipocket.app.ui.theme.RoseError
import dev.pipocket.app.ui.theme.SlateBg

class MainActivity : ComponentActivity() {
    private val viewModel: MainViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            PiPocketTheme {
                val state by viewModel.state.collectAsStateWithLifecycle()
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(SlateBg)
                        .safeDrawingPadding(),
                ) {
                    val bannerText = state.errorBanner ?: state.infoBanner
                    val isError = state.errorBanner != null
                    if (bannerText != null) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(
                                    if (isError) RoseError.copy(alpha = 0.22f)
                                    else EmeraldAccent.copy(alpha = 0.16f),
                                )
                                .clickable { viewModel.clearBanners() }
                                .padding(horizontal = 12.dp, vertical = 7.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text(
                                text = bannerText,
                                fontSize = 12.sp,
                                color = if (isError) Color(0xFFFDA4AF) else EmeraldAccent,
                                modifier = Modifier.weight(1f),
                            )
                            Text("关闭", fontSize = 11.sp, color = Color.White.copy(alpha = 0.7f))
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
                        title = { Text("确认 SSH 主机指纹") },
                        text = { Text("${prompt.host}\n\n${prompt.message}", fontSize = 12.sp) },
                        confirmButton = {
                            Button(onClick = { viewModel.resolveHostKey(true) }) { Text("信任并连接") }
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
