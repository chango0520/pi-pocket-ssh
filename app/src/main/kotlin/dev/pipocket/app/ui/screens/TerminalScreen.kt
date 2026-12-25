package dev.pipocket.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.pipocket.app.ui.AppUiState
import dev.pipocket.app.ui.theme.EmeraldAccent
import dev.pipocket.app.ui.theme.SlateBg
import dev.pipocket.app.ui.theme.SlateSurface
import dev.pipocket.app.ui.theme.TextPrimary
import dev.pipocket.app.ui.theme.TextSecondary

@Composable
fun TerminalScreen(
    state: AppUiState,
    onBack: () -> Unit,
    onReconnect: () -> Unit,
    onSendLine: (String) -> Unit,
    onSendRaw: (String) -> Unit,
) {
    var cmd by remember { mutableStateOf("") }
    val scroll = rememberScrollState()

    LaunchedEffect(state.terminalOutput.length) {
        scroll.animateScrollTo(scroll.maxValue)
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(SlateBg)
            .imePadding(),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(SlateSurface)
                .padding(horizontal = 6.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onBack) {
                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, "返回", tint = TextPrimary)
                }
                Column {
                    Text("应急终端", fontWeight = FontWeight.SemiBold, color = TextPrimary, fontSize = 15.sp)
                    Text(
                        text = if (state.terminalConnected) "Shell 已连接" else "未连接",
                        fontSize = 11.sp,
                        color = if (state.terminalConnected) EmeraldAccent else TextSecondary,
                    )
                }
            }
            IconButton(onClick = onReconnect) {
                Icon(Icons.Rounded.Refresh, "重连终端", tint = TextPrimary)
            }
        }

        Text(
            text = state.terminalOutput.ifEmpty { "正在连接交互式 SSH Shell…" },
            fontFamily = FontFamily.Monospace,
            fontSize = 12.sp,
            lineHeight = 16.sp,
            color = Color(0xFFE2E8F0),
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .verticalScroll(scroll)
                .padding(10.dp),
        )

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(SlateSurface)
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 8.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            AssistChip(onClick = { onSendRaw("\u0003") }, label = { Text("Ctrl+C", fontSize = 11.sp) })
            AssistChip(onClick = { onSendRaw("\u001B") }, label = { Text("Esc", fontSize = 11.sp) })
            AssistChip(onClick = { onSendRaw("\t") }, label = { Text("Tab", fontSize = 11.sp) })
            AssistChip(onClick = { onSendLine("free -h") }, label = { Text("free -h", fontSize = 11.sp) })
            AssistChip(onClick = { onSendLine("tmux new-session -A -s pi 'cd ~/code && pi'") }, label = { Text("tmux pi", fontSize = 11.sp) })
            AssistChip(onClick = { onSendLine("pi --list-models") }, label = { Text("list-models", fontSize = 11.sp) })
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(SlateSurface)
                .padding(8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            OutlinedTextField(
                value = cmd,
                onValueChange = { cmd = it },
                placeholder = { Text("输入命令…", fontSize = 13.sp) },
                singleLine = true,
                shape = androidx.compose.foundation.shape.RoundedCornerShape(20.dp),
                textStyle = androidx.compose.ui.text.TextStyle(
                    fontFamily = FontFamily.Monospace,
                    fontSize = 13.sp,
                ),
                modifier = Modifier.weight(1f),
            )
            IconButton(
                onClick = {
                    onSendLine(cmd)
                    cmd = ""
                },
            ) {
                Icon(Icons.AutoMirrored.Rounded.Send, "发送命令", tint = EmeraldAccent)
            }
        }
    }
}
