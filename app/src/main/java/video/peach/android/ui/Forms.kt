package video.peach.android.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import org.json.JSONArray
import org.json.JSONObject
import video.peach.android.data.*

private val DialogShape = RoundedCornerShape(20.dp)
private val FieldShape = RoundedCornerShape(12.dp)

@OptIn(ExperimentalLayoutApi::class)
@Composable fun ActionDialog(endpoint: Endpoint, seed: JSONObject?, busy: Boolean, error: String?, onClose: () -> Unit, credentialGuides: Map<String, List<String>> = emptyMap(), onSubmit: (JSONObject) -> Unit) {
    val body = remember(endpoint, seed) { mutableStateMapOf<String, Any>() }
    var confirm by remember(endpoint) { mutableStateOf(false) }
    val fields = remember(endpoint) { endpoint.fields.distinctBy { it.key }.sortedBy { when(it.key) { "action" -> 0; "id", "ids" -> 1; else -> 2 } } }
    LaunchedEffect(endpoint, seed) {
        for (field in fields) {
            val value = when {
                field.key in listOf("id", "item", "asset_id", "entity_id") && seed?.has("id") == true -> seed.opt("id")
                field.key in listOf("ids", "items", "asset_ids") && seed?.has("id") == true -> JSONArray().put(seed.opt("id"))
                field.key == "revision" && seed?.has("mutation_revision") == true -> seed.opt("mutation_revision")
                field.key == "action" && field.choices.isNotEmpty() -> field.choices.first()
                seed?.has(field.key) == true && field.key !in listOf("action", "kind") -> seed.opt(field.key)
                else -> field.default
            }
            if (value != null && value != JSONObject.NULL) body[field.key] = if (field.type == "boolean" && value is Number) value.toInt() != 0 else value
        }
    }
    fun submit() {
        val result = JSONObject()
        body.forEach { (key, value) -> result.put(key, value) }
        onSubmit(result)
    }
    AlertDialog(
        onDismissRequest = { if (!busy) onClose() },
        shape = DialogShape,
        title = { Text(endpoint.title, fontWeight = FontWeight.SemiBold) },
        text = {
            Column(Modifier.heightIn(max = 520.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                if (seed != null) {
                    Text(seed.displayTitle(), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                }
                if (endpoint.destructive) Text("此操作会修改服务器数据或文件，请先确认预览结果和操作范围。", color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                if (fields.isEmpty()) Text("确认后将在当前服务器执行此操作。", style = MaterialTheme.typography.bodyMedium)
                for (field in fields) {
                    if (field.key == "provider" && endpoint.path == ApiRoutes.FOLLOW_CREDENTIAL) {
                        Text("凭据来源", style = MaterialTheme.typography.titleSmall)
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            credentialGuides.filterValues { it.isNotEmpty() }.forEach { (provider, keys) ->
                                FilterChip(selected = body["provider"] == provider, onClick = {
                                    body["provider"] = provider
                                    body["values"] = JSONObject().apply { keys.forEach { put(it, "") } }
                                }, label = { Text(provider) })
                            }
                        }
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))
                    } else if (field.choices.isNotEmpty()) {
                        Text(Labels.of(field.key), style = MaterialTheme.typography.labelLarge)
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            field.choices.forEach { option -> FilterChip(selected = body[field.key] == option, onClick = { body[field.key] = option }, label = { Text(Labels.of(option)) }) }
                        }
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))
                    } else NativeField(field.key, body[field.key] ?: when(field.type) { "boolean" -> false; "array" -> JSONArray(); "object" -> JSONObject(); else -> "" }, field.type) { value -> body[field.key] = value }
                }
                if (error != null) Text(error, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    if (endpoint.destructive || body["action"] in listOf("delete", "remove", "dispose", "apply") || body["operation"] in listOf("delete", "dispose", "clear")) confirm = true
                    else submit()
                },
                shape = FieldShape,
                enabled = !busy
            ) { Text(if (busy) "正在提交…" else "确认提交") }
        },
        dismissButton = { TextButton(onClick = onClose, shape = FieldShape, enabled = !busy) { Text("取消") } }
    )
    if (confirm) AlertDialog(
        onDismissRequest = { confirm = false },
        shape = DialogShape,
        title = { Text("确认服务器操作") },
        text = { Text("即将在当前连接的服务器执行“${endpoint.title}”。请确认选择范围，执行结果以服务器返回为准。") },
        confirmButton = { Button(onClick = { confirm = false; submit() }, shape = FieldShape) { Text("确认执行") } },
        dismissButton = { TextButton(onClick = { confirm = false }, shape = FieldShape) { Text("返回检查") } }
    )
}

@Composable fun NativeField(key: String, value: Any, type: String = "string", depth: Int = 0, onChange: (Any) -> Unit) {
    when {
        type == "boolean" || value is Boolean -> Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Text(Labels.of(key), Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
            Switch(checked = value as? Boolean ?: false, onCheckedChange = onChange)
        }
        value is JSONObject -> {
            var adding by remember(key) { mutableStateOf(false) }
            var newKey by remember(key) { mutableStateOf("") }
            Text(Labels.of(key), style = MaterialTheme.typography.titleSmall)
            Column(Modifier.padding(start = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                for ((childKey, child) in value.values()) NativeField(childKey, child, depth = depth + 1) { updated -> onChange(JSONObject(value.toString()).put(childKey, updated)) }
                if (key != "values") TextButton(onClick = { adding = true }, shape = FieldShape) { Text("添加映射字段") }
                else if (value.length() == 0) Text("请先选择凭据来源。", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if (adding) AlertDialog(
                onDismissRequest = { adding = false },
                shape = DialogShape,
                title = { Text("添加映射字段") },
                text = { OutlinedTextField(newKey, { newKey = it }, label = { Text("字段名称") }, singleLine = true, shape = FieldShape, modifier = Modifier.fillMaxWidth()) },
                confirmButton = { Button(onClick = { if (newKey.isNotBlank()) { onChange(JSONObject(value.toString()).put(newKey.trim(), "")); adding = false; newKey = "" } }, shape = FieldShape) { Text("添加") } },
                dismissButton = { TextButton(onClick = { adding = false }, shape = FieldShape) { Text("取消") } }
            )
        }
        value is JSONArray && (value.length() == 0 || value.opt(0) !is JSONObject) -> {
            var input by remember(key, value.toString()) { mutableStateOf((0 until value.length()).joinToString(", ") { value.get(it).toString() }) }
            OutlinedTextField(
                input,
                { input = it; onChange(JSONArray(it.split(',', '，').map(String::trim).filter(String::isNotBlank).map { entry -> if (key.endsWith("ids") || key == "ids") entry.toLongOrNull() ?: entry else entry })) },
                label = { Text(Labels.of(key)) },
                supportingText = { Text("多项用逗号分隔") },
                shape = FieldShape,
                modifier = Modifier.fillMaxWidth()
            )
        }
        value is JSONArray -> {
            Text(Labels.of(key), style = MaterialTheme.typography.titleSmall)
            for (index in 0 until value.length()) NativeField("${Labels.of(key)} ${index + 1}", value.get(index), depth = depth + 1) { updated -> onChange(JSONArray(value.toString()).put(index, updated)) }
        }
        else -> {
            var input by remember(key, value.toString()) { mutableStateOf(value.takeUnless { it == JSONObject.NULL }?.toString().orEmpty()) }
            val secret = key.lowercase().let { it.contains("token") || it.contains("password") || it.contains("cookie") || it.contains("secret") }
            OutlinedTextField(
                input,
                { raw -> input = raw; onChange(if (type == "number" || value is Number) raw.toLongOrNull() ?: raw.toDoubleOrNull() ?: raw else raw) },
                label = { Text(Labels.of(key)) },
                shape = FieldShape,
                modifier = Modifier.fillMaxWidth(),
                minLines = if (key in listOf("reason", "description", "template")) 2 else 1,
                keyboardOptions = KeyboardOptions(keyboardType = if (type == "number" || value is Number) KeyboardType.Decimal else KeyboardType.Text),
                visualTransformation = if (secret) PasswordVisualTransformation() else VisualTransformation.None
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable fun FilterDialog(
    endpoint: Endpoint,
    fields: List<ProtocolField>,
    query: Map<String, String>,
    client: PeachClient? = null,
    onClose: () -> Unit,
    loadFacets: (suspend (Map<String, String>) -> FilterFacets)? = null,
    onApply: (Map<String, String>) -> Unit
) {
    val values = remember(endpoint, query) { mutableStateMapOf<String, String>().apply { putAll(query) } }
    var libraryChoices by remember(endpoint.path, client) { mutableStateOf<List<String>>(emptyList()) }
    var regionChoices by remember(endpoint.path, client) { mutableStateOf<List<String>>(emptyList()) }
    var tagSuggestions by remember(endpoint.path, client) { mutableStateOf<List<String>>(emptyList()) }
    LaunchedEffect(endpoint.path, client) {
        if (endpoint.path == ApiRoutes.ITEMS && client != null && loadFacets != null) {
            val facets = runCatching { loadFacets(values.toMap()) }.getOrNull() ?: FilterFacets()
            if (facets.libraries.isNotEmpty()) libraryChoices = facets.libraries
            if (facets.regions.isNotEmpty()) regionChoices = facets.regions
            if (facets.tags.isNotEmpty()) tagSuggestions = facets.tags
        }
    }
    AlertDialog(
        onDismissRequest = onClose,
        shape = DialogShape,
        title = { Text("${endpoint.title} · 筛选", fontWeight = FontWeight.SemiBold) },
        text = {
            Column(Modifier.heightIn(max = 480.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                fields.forEachIndexed { idx, field ->
                    val choices = when {
                        field.choices.isNotEmpty() -> field.choices
                        field.key == "library" -> libraryChoices
                        field.key == "region" -> regionChoices
                        else -> emptyList()
                    }
                    when {
                        field.type == "boolean" -> {
                            val checked = values[field.key].let { it == "1" || it.equals("true", ignoreCase = true) }
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                Text(Labels.of(field.key), Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                                Switch(checked = checked, onCheckedChange = { on -> if (on) values[field.key] = "1" else values.remove(field.key) })
                            }
                        }
                        choices.isNotEmpty() -> {
                            Text(Labels.of(field.key), style = MaterialTheme.typography.labelLarge)
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                choices.forEach { option ->
                                    val selected = values[field.key] == option
                                    FilterChip(
                                        selected = selected,
                                        onClick = { if (selected) values.remove(field.key) else values[field.key] = option },
                                        label = { Text(Labels.of(option)) }
                                    )
                                }
                            }
                            if (idx < fields.lastIndex) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))
                        }
                        else -> {
                            OutlinedTextField(
                                value = values[field.key].orEmpty(),
                                onValueChange = { values[field.key] = it },
                                label = { Text(Labels.of(field.key)) },
                                shape = FieldShape,
                                modifier = Modifier.fillMaxWidth(),
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(keyboardType = if (field.type == "number") KeyboardType.Decimal else KeyboardType.Text)
                            )
                            if (field.key == "tag" && tagSuggestions.isNotEmpty()) {
                                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    tagSuggestions.forEach { tag ->
                                        val selected = values["tag"] == tag
                                        FilterChip(
                                            selected = selected,
                                            onClick = { if (selected) values.remove("tag") else values["tag"] = tag },
                                            label = { Text(tag) }
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = { Button(onClick = { onApply(values.toMap().filterValues { it.isNotBlank() } + ("offset" to "0")) }, shape = FieldShape) { Text("应用筛选") } },
        dismissButton = { TextButton(onClick = { onApply(emptyMap()) }, shape = FieldShape) { Text("清除筛选") } }
    )
}
