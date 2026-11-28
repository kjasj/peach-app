package video.peach.android.data

import org.json.JSONArray
import org.json.JSONObject
import java.net.URLEncoder

fun JSONArray.objects(): List<JSONObject> = (0 until length()).mapNotNull { optJSONObject(it) }

fun JSONObject.values(): List<Pair<String, Any>> = keys().asSequence().map { it to get(it) }.toList()

fun JSONObject.text(vararg names: String): String = names.firstNotNullOfOrNull { name ->
    opt(name)?.takeIf { it != JSONObject.NULL && it !is JSONObject && it !is JSONArray && it.toString().isNotBlank() }?.toString()
}.orEmpty()

fun JSONObject.flag(key: String): Boolean = when (val value = opt(key)) {
    is Boolean -> value
    is Number -> value.toInt() != 0
    is String -> value == "1" || value.equals("true", ignoreCase = true)
    else -> false
}

fun String.idOrRaw(): Any = trim().let { it.toLongOrNull() ?: it }

fun JSONObject.idOrNull(vararg keys: String = arrayOf("id")): Any? =
    text(*keys).takeIf { it.isNotBlank() }?.idOrRaw()

fun JSONObject.itemIdentity(): String =
    text("id", "entity_id", "release_key", "k", "canonical_name", "name", "code", "path").ifBlank { toString() }

fun JSONObject.isFollowRecord(): Boolean =
    optBoolean("_follow") || text("follow_item_id").isNotBlank() || optString("location") == "online"

fun JSONObject.mediaIdentity(): String =
    if (isFollowRecord()) text("follow_item_id", "id") else text("id")

fun JSONObject.isLocalAsset(): Boolean =
    has("id") && has("location") && optString("location") != "online"

fun JSONObject.displayTitle(): String =
    text("catalog_title", "title", "name", "canonical_name", "author", "code", "label").ifBlank { "未命名" }

fun formatClock(milliseconds: Long): String {
    val seconds = milliseconds.coerceAtLeast(0) / 1000
    return if (seconds >= 3600) "%d:%02d:%02d".format(seconds / 3600, seconds / 60 % 60, seconds % 60)
    else "%d:%02d".format(seconds / 60, seconds % 60)
}

fun urlEncodeComponent(value: String): String =
    URLEncoder.encode(value, "UTF-8").replace("+", "%20")
