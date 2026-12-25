package dev.pipocket.app.ui.screens

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.UploadFile
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.pipocket.app.ui.AppUiState
import dev.pipocket.app.ui.theme.AccentSoft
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

@Composable
fun HostSetupScreen(
    state: AppUiState,
    onBack: (() -> Unit)?,
    onDisconnect: (() -> Unit)?,
    onConnect: (
        label: String,
        host: String,
        port: String,
        username: String,
        workspaceRoot: String,
        privateKeyPem: String,
        passphrase: String,
    ) -> Unit,
    onQuickConnect: () -> Unit,
) {
    val context = LocalContext.current
    val saved = state.savedProfile
    val hasSaved = saved != null && state.savedKeyPresent

    var label by remember(saved) { mutableStateOf(saved?.label ?: "Pi Server") }
    var host by remember(saved) { mutableStateOf(saved?.host ?: "") }
    var port by remember(saved) { mutableStateOf((saved?.port ?: 22).toString()) }
    var username by remember(saved) { mutableStateOf(saved?.username ?: "dev") }
    var workspaceRoot by remember(saved) { mutableStateOf(saved?.workspaceRoot ?: "~/code") }
    var privateKeyPem by remember { mutableStateOf("") }
    var passphrase by remember { mutableStateOf("") }
    var configExpanded by remember(hasSaved) { mutableStateOf(!hasSaved) }

    val filePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetContent(),
    ) { uri: Uri? ->
        if (uri != null) {
            runCatching {
                context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
            }.getOrNull()?.let { content ->
                privateKeyPem = content
            }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(SlateBg)
            .verticalScroll(rememberScrollState())
            .padding(AppSpace.lg),
        verticalArrangement = Arrangement.spacedBy(AppSpace.lg),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                if (onBack != null) {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, "返回对话", tint = TextPrimary)
                    }
                }
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(RoundedCornerShape(AppRadius.md))
                        .background(SlateSurface)
                        .border(1.dp, SlateBorder, RoundedCornerShape(AppRadius.md)),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = "π",
                        fontSize = 21.sp,
                        fontWeight = FontWeight.Bold,
                        fontFamily = FontFamily.Serif,
                        color = EmeraldAccent,
                    )
                }
                Column {
                    Text(
                        text = if (onBack != null) "服务器与连接" else "Pi Pocket",
                        fontSize = 20.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = (-0.4).sp,
                        color = TextPrimary,
                    )
                    Text(
                        text = "SSH 直连 · pi --mode rpc",
                        fontSize = 11.sp,
                        color = TextSecondary,
                    )
                }
            }
            if (state.isConnected && onDisconnect != null) {
                TextButton(onClick = onDisconnect) {
                    Text("断开", color = RoseError, fontSize = 13.sp)
                }
            }
        }

        if (hasSaved && saved != null) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(AppRadius.lg))
                    .background(SlateSurface)
                    .border(1.dp, EmeraldAccent.copy(alpha = 0.35f), RoundedCornerShape(AppRadius.lg))
                    .padding(AppSpace.lg),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(3.dp), modifier = Modifier.weight(1f)) {
                        Text(
                            text = saved.label,
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Bold,
                            color = TextPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = "${saved.username}@${saved.host}:${saved.port}",
                            fontFamily = FontFamily.Monospace,
                            fontSize = 12.sp,
                            color = TextSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    Row(
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(AccentSoft)
                            .padding(horizontal = 10.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .size(6.dp)
                                .clip(CircleShape)
                                .background(if (state.isConnected) EmeraldAccent else TextMuted),
                        )
                        Text(
                            text = saved.workspaceRoot,
                            fontSize = 11.sp,
                            fontFamily = FontFamily.Monospace,
                            color = EmeraldAccent,
                        )
                    }
                }
                Button(
                    onClick = onQuickConnect,
                    enabled = !state.isConnecting,
                    shape = CircleShape,
                    modifier = Modifier.fillMaxWidth().height(48.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = EmeraldAccent,
                        contentColor = Color(0xFF0B1F1C),
                    ),
                ) {
                    if (state.isConnecting) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            strokeWidth = 2.dp,
                            color = Color(0xFF0B1F1C),
                        )
                    } else {
                        Text(if (state.isConnected) "重新连接并进入对话" else "一键连接", fontSize = 14.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(AppRadius.lg))
                .background(SlateSurface)
                .border(1.dp, SlateBorder, RoundedCornerShape(AppRadius.lg))
                .padding(AppSpace.lg),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(AppRadius.sm))
                    .clickable(enabled = hasSaved) { configExpanded = !configExpanded }
                    .padding(vertical = 2.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = if (hasSaved) "修改连接配置" else "配置服务器",
                        fontWeight = FontWeight.SemiBold,
                        color = TextPrimary,
                    )
                    if (hasSaved && !configExpanded) {
                        Text(
                            text = "展开修改地址、工作目录或更换私钥",
                            fontSize = 11.sp,
                            color = TextMuted,
                        )
                    }
                }
                if (hasSaved) {
                    Box(
                        modifier = Modifier
                            .size(30.dp)
                            .clip(CircleShape)
                            .background(SlateSurfaceHigh),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = if (configExpanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                            contentDescription = null,
                            tint = TextSecondary,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }
            }
            AnimatedVisibility(visible = configExpanded) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = label,
                        onValueChange = { label = it },
                        label = { Text("备注名") },
                        singleLine = true,
                        shape = RoundedCornerShape(AppRadius.md),
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = host,
                            onValueChange = { host = it },
                            label = { Text("IP 或域名") },
                            placeholder = { Text("例: your.server.ip") },
                            singleLine = true,
                            shape = RoundedCornerShape(AppRadius.md),
                            modifier = Modifier.weight(1f),
                        )
                        OutlinedTextField(
                            value = port,
                            onValueChange = { port = it.filter(Char::isDigit) },
                            label = { Text("端口") },
                            singleLine = true,
                            shape = RoundedCornerShape(AppRadius.md),
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            modifier = Modifier.weight(0.4f),
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = username,
                            onValueChange = { username = it },
                            label = { Text("用户名") },
                            singleLine = true,
                            shape = RoundedCornerShape(AppRadius.md),
                            modifier = Modifier.weight(1f),
                        )
                        OutlinedTextField(
                            value = workspaceRoot,
                            onValueChange = { workspaceRoot = it },
                            label = { Text("代码目录") },
                            singleLine = true,
                            shape = RoundedCornerShape(AppRadius.md),
                            modifier = Modifier.weight(1f),
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Row(
                            modifier = Modifier.weight(1f),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Icon(Icons.Rounded.Key, null, tint = EmeraldAccent, modifier = Modifier.size(16.dp))
                            Text(
                                text = if (state.savedKeyPresent && privateKeyPem.isBlank()) {
                                    "私钥已加密保存（留空保留）"
                                } else {
                                    "SSH 私钥 (OpenSSH / Ed25519)"
                                },
                                fontSize = 12.sp,
                                color = TextSecondary,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        OutlinedButton(
                            onClick = { filePicker.launch("*/*") },
                            shape = CircleShape,
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                        ) {
                            Icon(Icons.Rounded.UploadFile, null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.size(4.dp))
                            Text("导入", fontSize = 12.sp, maxLines = 1, softWrap = false)
                        }
                    }

                    OutlinedTextField(
                        value = privateKeyPem,
                        onValueChange = { privateKeyPem = it },
                        label = { Text("粘贴私钥内容") },
                        placeholder = { Text("-----BEGIN OPENSSH PRIVATE KEY-----") },
                        minLines = 3,
                        maxLines = 5,
                        shape = RoundedCornerShape(AppRadius.md),
                        textStyle = androidx.compose.ui.text.TextStyle(
                            fontFamily = FontFamily.Monospace,
                            fontSize = 11.sp,
                        ),
                        modifier = Modifier.fillMaxWidth(),
                    )
                    OutlinedTextField(
                        value = passphrase,
                        onValueChange = { passphrase = it },
                        label = { Text("私钥密码（无密码留空）") },
                        visualTransformation = PasswordVisualTransformation(),
                        singleLine = true,
                        shape = RoundedCornerShape(AppRadius.md),
                        modifier = Modifier.fillMaxWidth(),
                    )

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Icon(Icons.Rounded.Lock, null, tint = TextSecondary, modifier = Modifier.size(13.dp))
                        Text(
                            text = "私钥通过 Android Keystore AES-256-GCM 加密存本机",
                            fontSize = 11.sp,
                            color = TextSecondary,
                        )
                    }

                    Button(
                        onClick = { onConnect(label, host, port, username, workspaceRoot, privateKeyPem, passphrase) },
                        enabled = !state.isConnecting,
                        shape = CircleShape,
                        modifier = Modifier.fillMaxWidth().height(46.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = EmeraldAccent,
                            contentColor = Color(0xFF0B1F1C),
                        ),
                    ) {
                        if (state.isConnecting) {
                            CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp, color = Color(0xFF0B1F1C))
                        } else {
                            Text("保存并连接", fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
            }
        }
    }
}
