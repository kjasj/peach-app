package video.peach.android.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import video.peach.android.R
import video.peach.android.data.AppActions
import video.peach.android.data.ScreenState
import video.peach.android.data.ServerProfile
import video.peach.android.data.readBounded
import video.peach.android.ui.common.Notice

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ConnectionScreen(actions: AppActions, state: ScreenState, close: (() -> Unit)? = null) {
    var name by remember { mutableStateOf("") }
    var url by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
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
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).imePadding().padding(24.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Spacer(Modifier.height(18.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Image(painterResource(R.drawable.peach_logo), "Peach", Modifier.size(48.dp))
            Spacer(Modifier.width(12.dp))
            Text("Peach 蜜桃", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
            Spacer(Modifier.weight(1f))
            close?.let { IconButton(onClick = it) { Icon(Icons.Rounded.Close, "关闭连接设置") } }
        }
        Text("你的馆藏，随手可看", style = MaterialTheme.typography.headlineSmall)
        Text("连接电脑上的 Peach，浏览馆藏、追更和管理资源。手机与电脑需要能够互相访问。", color = MaterialTheme.colorScheme.onSurfaceVariant)
        state.profiles.forEach { profile ->
            OutlinedCard(Modifier.fillMaxWidth()) {
                Row(Modifier.fillMaxWidth().padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f).clickable { actions.connect(profile, null); close?.invoke() }) {
                        Text(profile.name, fontWeight = FontWeight.Medium)
                        Text(profile.url, style = MaterialTheme.typography.bodySmall)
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
        HorizontalDivider()
        Text(if (editing == null) "添加服务器" else "编辑 ${editing!!.name}", style = MaterialTheme.typography.titleMedium)
        OutlinedTextField(name, { name = it }, label = { Text("服务器名称") }, placeholder = { Text("家里的 Peach") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
        OutlinedTextField(url, { url = it; inputError = null }, label = { Text("服务器地址") }, placeholder = { Text("http://电脑的局域网地址:8900") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
        if (url.startsWith("http://")) Notice("当前连接未加密，请在可信局域网内使用。")
        OutlinedTextField(password, { password = it }, label = { Text("访问口令") }, supportingText = { Text("口令仅用于登录，不会保存明文。") }, visualTransformation = PasswordVisualTransformation(), modifier = Modifier.fillMaxWidth(), singleLine = true)
        OutlinedButton(onClick = { launcher.launch(arrayOf("*/*")) }, modifier = Modifier.fillMaxWidth()) {
            Icon(Icons.Rounded.VerifiedUser, null)
            Spacer(Modifier.width(8.dp))
            Text(if (ca.isBlank()) "导入私有 CA 证书（可选）" else "已导入 CA 证书，点击替换")
        }
        if (ca.isNotEmpty()) TextButton(onClick = { ca = "" }) { Text("移除导入的 CA") }
        (inputError ?: state.error)?.let { Notice(it, error = true) }
        Button(
            onClick = {
                runCatching { actions.buildProfile(name, url, ca, editing?.id) }
                    .onSuccess { actions.connect(it, password) }
                    .onFailure { inputError = it.localizedMessage ?: "请检查服务器地址" }
            },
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
