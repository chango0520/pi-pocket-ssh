package dev.pipocket.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.pipocket.app.ui.AppScreen
import dev.pipocket.app.ui.MainViewModel
import dev.pipocket.app.ui.screens.AppDrawerContent
import dev.pipocket.app.ui.screens.ChatScreen
import dev.pipocket.app.ui.screens.HostSetupScreen
import dev.pipocket.app.ui.screens.ProviderManagerSheet
import dev.pipocket.app.ui.theme.AccentSoft
import dev.pipocket.app.ui.theme.AppRadius
import dev.pipocket.app.ui.theme.EmeraldAccent
import dev.pipocket.app.ui.theme.PiPocketTheme
import dev.pipocket.app.ui.theme.RoseError
import dev.pipocket.app.ui.theme.SlateBg
import dev.pipocket.app.ui.theme.SlateSurface
import dev.pipocket.app.ui.theme.TextPrimary
import dev.pipocket.app.ui.theme.TextSecondary
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    private val viewModel: MainViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            PiPocketTheme {
                val state by viewModel.state.collectAsStateWithLifecycle()
                val clipboard = LocalClipboardManager.current
                val drawerState = rememberDrawerState(DrawerValue.Closed)
                val scope = rememberCoroutineScope()
                val drawerWidthPx = with(LocalDensity.current) { 304.dp.toPx() }
                val bannerText = state.errorBanner ?: state.infoBanner
                val isError = state.errorBanner != null
                var expandedError by remember { mutableStateOf<String?>(null) }

                LaunchedEffect(state.infoBanner, state.errorBanner) {
                    if (state.errorBanner == null && state.infoBanner != null) {
                        delay(2_600)
                        viewModel.clearBanners()
                    }
                }

                // Root Box so toast/error banners float over content without pushing the header down.
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(SlateBg)
                        .safeDrawingPadding(),
                ) {
                    if (state.isBooting) {
                        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            Text(
                                text = "π",
                                fontSize = 36.sp,
                                fontWeight = FontWeight.Bold,
                                fontFamily = FontFamily.Serif,
                                color = EmeraldAccent,
                            )
                        }
                    } else AnimatedContent(
                        targetState = state.screen,
                        transitionSpec = {
                            if (targetState == AppScreen.CHAT) {
                                (fadeIn(tween(220, easing = FastOutSlowInEasing)) +
                                    slideInHorizontally(tween(260, easing = FastOutSlowInEasing)) { -it / 6 }) togetherWith
                                    (fadeOut(tween(180)) +
                                        slideOutHorizontally(tween(220)) { it / 6 })
                            } else {
                                (fadeIn(tween(220, easing = FastOutSlowInEasing)) +
                                    slideInHorizontally(tween(260, easing = FastOutSlowInEasing)) { it / 6 }) togetherWith
                                    (fadeOut(tween(180)) +
                                        slideOutHorizontally(tween(220)) { -it / 6 })
                            }
                        },
                        label = "screenTransition",
                    ) { targetScreen ->
                        when (targetScreen) {
                            AppScreen.HOST_SETUP -> HostSetupScreen(
                                state = state,
                                onBack = if (state.savedProfile != null && state.savedKeyPresent) {
                                    viewModel::backToChat
                                } else {
                                    null
                                },
                                onDisconnect = viewModel::disconnect,
                                onConnect = viewModel::saveAndConnect,
                                onQuickConnect = viewModel::quickConnectSaved,
                            )

                            AppScreen.CHAT -> ModalNavigationDrawer(
                                drawerState = drawerState,
                                scrimColor = Color.Black.copy(alpha = 0.52f),
                                drawerContent = {
                                    AppDrawerContent(
                                        state = state,
                                        onRefresh = viewModel::refreshWorkspace,
                                        onCreateProject = { name ->
                                            scope.launch { drawerState.close() }
                                            viewModel.createProject(name)
                                        },
                                        onDeleteProject = viewModel::deleteProject,
                                        onNewChatInProject = { proj ->
                                            scope.launch { drawerState.close() }
                                            viewModel.openProject(proj, continueLast = false)
                                        },
                                        onSelectSession = { proj, sess ->
                                            scope.launch { drawerState.close() }
                                            viewModel.openRecentSession(proj, sess)
                                        },
                                        onSelectOrphanSession = { sess ->
                                            scope.launch { drawerState.close() }
                                            viewModel.openOrphanSession(sess)
                                        },
                                        onDeleteSession = viewModel::deleteSession,
                                        onOpenProviders = {
                                            scope.launch { drawerState.close() }
                                            viewModel.openProviderManager()
                                        },
                                        onOpenHostSettings = {
                                            scope.launch { drawerState.close() }
                                            viewModel.openHostSettings()
                                        },
                                    )
                                },
                            ) {
                                // Read drawer offset in graphicsLayer for zero-recomposition swipe parallax.
                                Box(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .graphicsLayer {
                                            val raw = drawerState.currentOffset
                                            val p = if (raw.isNaN() || drawerWidthPx <= 0f) {
                                                0f
                                            } else {
                                                (1f + raw / drawerWidthPx).coerceIn(0f, 1f)
                                            }
                                            val scale = 1f - 0.04f * p
                                            scaleX = scale
                                            scaleY = scale
                                            translationX = 24.dp.toPx() * p
                                            shape = RoundedCornerShape((24f * p).dp)
                                            clip = p > 0.005f
                                        },
                                ) {
                                    ChatScreen(
                                        state = state,
                                        onOpenDrawer = {
                                            viewModel.refreshWorkspaceIfStale()
                                            scope.launch { drawerState.open() }
                                        },
                                        onOpenHostSettings = viewModel::openHostSettings,
                                        onReconnect = viewModel::quickConnectSaved,
                                        onSendPrompt = viewModel::sendPrompt,
                                        onAbort = viewModel::abortRun,
                                        onNewSession = viewModel::newSession,
                                        onSwitchModel = viewModel::switchModel,
                                        onReloadModels = viewModel::reloadModels,
                                        onOpenProviderManager = viewModel::openProviderManager,
                                        onSetThinking = viewModel::setThinkingLevel,
                                        onCompact = viewModel::compactContext,
                                        onUiConfirm = viewModel::answerExtensionUiConfirm,
                                        onUiValue = viewModel::answerExtensionUiValue,
                                        onUiCancel = viewModel::cancelExtensionUi,
                                    )
                                }
                            }
                        }
                    }

                    // Floating overlay banner positioned below header bar so it never shifts layout.
                    AnimatedVisibility(
                        visible = bannerText != null,
                        enter = slideInVertically(tween(220, easing = FastOutSlowInEasing)) { -it / 2 } + fadeIn(tween(180)),
                        exit = slideOutVertically(tween(180, easing = FastOutSlowInEasing)) { -it / 2 } + fadeOut(tween(140)),
                        modifier = Modifier
                            .align(Alignment.TopCenter)
                            .fillMaxWidth()
                            .padding(
                                top = if (state.screen == AppScreen.CHAT) 60.dp else 10.dp,
                                start = 16.dp,
                                end = 16.dp,
                            ),
                    ) {
                        Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                            Row(
                                modifier = Modifier
                                    .shadow(elevation = 10.dp, shape = CircleShape)
                                    .clip(CircleShape)
                                    .background(if (isError) SlateSurface else AccentSoft)
                                    .border(
                                        1.dp,
                                        if (isError) RoseError.copy(alpha = 0.55f) else EmeraldAccent.copy(alpha = 0.45f),
                                        CircleShape,
                                    )
                                    .clickable {
                                        if (isError && (bannerText?.length ?: 0) > 40) {
                                            expandedError = bannerText
                                        } else {
                                            viewModel.clearBanners()
                                        }
                                    }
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
                                    text = bannerText.orEmpty().replace('\n', ' '),
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Medium,
                                    color = if (isError) RoseError else TextPrimary,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f, fill = false),
                                )
                                Icon(
                                    imageVector = Icons.Rounded.Close,
                                    contentDescription = "关闭",
                                    tint = TextSecondary,
                                    modifier = Modifier
                                        .size(16.dp)
                                        .clickable { viewModel.clearBanners() },
                                )
                            }
                        }
                    }
                }

                if (state.showProviderSheet) {
                    ProviderManagerSheet(
                        providers = state.customProviders,
                        envStatus = state.envStatus,
                        diagnostic = state.modelsDiagnostic,
                        isBusy = state.isManagingProviders,
                        isDiscovering = state.isDiscoveringModels,
                        discoveredModelIds = state.discoveredModelIds,
                        discoverError = state.discoverError,
                        onDismiss = viewModel::dismissProviderManager,
                        onRefresh = viewModel::refreshProviders,
                        onSaveProvider = viewModel::saveProvider,
                        onDeleteProvider = viewModel::deleteProvider,
                        onDiscoverModels = viewModel::discoverModels,
                        onClearDiscovery = viewModel::clearDiscovery,
                    )
                }

                expandedError?.let { fullErr ->
                    AlertDialog(
                        onDismissRequest = { expandedError = null },
                        containerColor = SlateSurface,
                        shape = RoundedCornerShape(AppRadius.xl),
                        title = { Text("错误详情", color = RoseError, fontWeight = FontWeight.Bold) },
                        text = {
                            Text(
                                text = fullErr,
                                fontSize = 12.sp,
                                fontFamily = FontFamily.Monospace,
                                color = TextPrimary,
                                modifier = Modifier.verticalScroll(rememberScrollState()),
                            )
                        },
                        confirmButton = {
                            Button(
                                onClick = {
                                    clipboard.setText(AnnotatedString(fullErr))
                                    expandedError = null
                                },
                                shape = CircleShape,
                            ) { Text("复制") }
                        },
                        dismissButton = {
                            TextButton(
                                onClick = {
                                    expandedError = null
                                    viewModel.clearBanners()
                                },
                                shape = CircleShape,
                            ) { Text("关闭") }
                        },
                    )
                }

                state.pendingHostKeyPrompt?.let { prompt ->
                    AlertDialog(
                        onDismissRequest = { viewModel.resolveHostKey(false) },
                        containerColor = SlateSurface,
                        shape = RoundedCornerShape(AppRadius.xl),
                        title = { Text("确认 SSH 主机指纹", color = TextPrimary) },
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
