package video.peach.android.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import video.peach.android.R
import video.peach.android.data.AppActions
import video.peach.android.data.ScreenState
import video.peach.android.data.ServerProfile
import video.peach.android.data.readBounded
import video.peach.android.ui.common.Notice
import video.peach.android.ui.common.PeachColors
import video.peach.android.ui.common.StatusPill

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun ConnectionScreen(actions: AppActions, state: ScreenState, close: (() -> Unit)? = null) {
    var name by remember { mutableStateOf("") }
    var url by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var passwordVisible by remember { mutableStateOf(false) }
    var ca by remember { mutableStateOf("") }
    var editing by remember { mutableStateOf<ServerProfile?>(null) }
    var inputError by remember { mutableStateOf<String?>(null) }
    val context = LocalContext.current
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri?.let {
            runCatching { context.contentResolver.readBounded(it, 1024 * 1024).toString(Charsets.US_ASCII) }
                .onSuccess { ca = it }
                .onFailure { inputError = "无法读取 CA 证书" }
        }
    }
    val fieldShape = RoundedCornerShape(14.dp)
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).imePadding().padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Spacer(Modifier.height(8.dp))
        Surface(
            shape = RoundedCornerShape(20.dp),
            color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Image(painterResource(R.drawable.peach_logo), "Peach", Modifier.size(48.dp))
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text("Peach 蜜桃", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
                        Text("你的馆藏，随手可看", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
                    }
                    close?.let { IconButton(onClick = it) { Icon(Icons.Rounded.Close, "关闭连接设置") } }
                }
                Text(
                    "连接电脑上的 Peach，浏览馆藏、追更和管理资源。手机与电脑需要能够互相访问。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        state.profiles.forEach { profile ->
            val connected = state.connected?.id == profile.id
            val insecure = profile.url.startsWith("http://")
            OutlinedCard(
                shape = RoundedCornerShape(14.dp),
                border = BorderStroke(
                    if (connected) 1.5.dp else 1.dp,
                    if (connected) MaterialTheme.colorScheme.primary.copy(alpha = 0.45f) else MaterialTheme.colorScheme.outlineVariant
                ),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(Modifier.fillMaxWidth().padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(
                        Modifier.weight(1f).clickable { actions.connect(profile, null); close?.invoke() },
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text(profile.name, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                            if (connected) StatusPill("当前连接", PeachColors.Success)
                            StatusPill(if (insecure) "HTTP" else "HTTPS", if (insecure) PeachColors.Warning else PeachColors.Success)
                        }
                        Text(
                            profile.url,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    IconButton(onClick = { editing = profile; name = profile.name; url = profile.url; ca = profile.caPem; password = "" }) {
                        Icon(Icons.Rounded.Edit, "重新登录或编辑服务器")
                    }
                    IconButton(onClick = { actions.forget(profile) }) {
                        Icon(Icons.Rounded.DeleteOutline, "移除此服务器")
                    }
                }
            }
        }
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        Text(if (editing == null) "添加服务器" else "编辑 ${editing!!.name}", style = MaterialTheme.typography.titleMedium)
        OutlinedTextField(
            name, { name = it },
            label = { Text("服务器名称") },
            placeholder = { Text("家里的 Peach") },
            shape = fieldShape,
            modifier = Modifier.fillMaxWidth(),
            singleLine = true
        )
        OutlinedTextField(
            url, { url = it; inputError = null },
            label = { Text("服务器地址") },
            placeholder = { Text("http://电脑的局域网地址:8900") },
            shape = fieldShape,
            modifier = Modifier.fillMaxWidth(),
            singleLine = true
        )
        if (url.startsWith("http://")) Notice("当前连接未加密，请在可信局域网内使用。")
        OutlinedTextField(
            password, { password = it },
            label = { Text("访问口令") },
            supportingText = { Text("口令仅用于登录，不会保存明文。") },
            visualTransformation = if (passwordVisible) VisualTransformation.None else PasswordVisualTransformation(),
            trailingIcon = {
                IconButton(onClick = { passwordVisible = !passwordVisible }) {
                    Icon(
                        if (passwordVisible) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                        contentDescription = if (passwordVisible) "隐藏口令" else "显示口令"
                    )
                }
            },
            shape = fieldShape,
            modifier = Modifier.fillMaxWidth(),
            singleLine = true
        )
        OutlinedButton(onClick = { launcher.launch(arrayOf("*/*")) }, shape = fieldShape, modifier = Modifier.fillMaxWidth()) {
            Icon(Icons.Rounded.VerifiedUser, null, Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            Text(if (ca.isBlank()) "导入私有 CA 证书（可选）" else "已导入 CA 证书，点击替换")
        }
        if (ca.isNotEmpty()) TextButton(onClick = { ca = "" }, shape = RoundedCornerShape(10.dp)) { Text("移除导入的 CA") }
        (inputError ?: state.error)?.let { Notice(it, error = true) }
        Button(
            onClick = {
                runCatching { actions.buildProfile(name, url, ca, editing?.id) }
                    .onSuccess { actions.connect(it, password) }
                    .onFailure { inputError = it.localizedMessage ?: "请检查服务器地址" }
            },
            shape = fieldShape,
            modifier = Modifier.fillMaxWidth().height(50.dp),
            enabled = !state.busy && url.isNotBlank()
        ) {
            if (state.busy) {
                CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                Spacer(Modifier.width(8.dp))
            }
            Text(if (state.busy) "正在验证连接…" else "连接 Peach")
        }
        Text("Mac 端需在首次设置中允许局域网访问。系统配置、自启和卸载等本机操作仍需在电脑完成。", color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
        Spacer(Modifier.height(16.dp))
    }
}
