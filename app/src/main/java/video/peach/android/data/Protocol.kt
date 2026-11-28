package video.peach.android.data

import android.content.Context
import org.json.JSONObject

data class ProtocolField(val key: String, val type: String = "string", val default: Any? = null, val choices: List<String> = emptyList())

data class Endpoint(val path: String, val method: String, val title: String, val group: String, val fields: List<ProtocolField>, val localOnly: Boolean = false) {
    val destructive get() = listOf("delete", "trash/empty", "purge", "organize/apply", "resource-sync/apply", "links/prune").any { path.contains(it) }
}

class ProtocolRegistry(rawJson: String) {
    constructor(context: Context) : this(context.assets.open("protocol.json").bufferedReader().use { it.readText() })

    val endpoints: List<Endpoint>
    val commit: String
    val credentialGuides: Map<String, List<String>>

    init {
        val root = JSONObject(rawJson)
        commit = root.getString("source_commit")
        credentialGuides = root.optJSONObject("credential_guides")?.values()?.associate { (key, value) ->
            val fields = (value as? JSONObject)?.optJSONArray("fields")
            key to (fields?.let { (0 until it.length()).map(it::getString) }.orEmpty())
        }.orEmpty()
        val dedicated = setOf("/api/avatar-choices", "/api/avatar-frame", "/api/avatar-pick", "/api/avatar-code-cover", "/api/providers/opencode-go/models")
        endpoints = root.getJSONArray("routes").objects().filter { it.optBoolean("dynamic") || it.optString("path") in dedicated }.map { row ->
            val path = row.getString("path")
            val fields = row.optJSONArray("fields")?.objects().orEmpty().map { field ->
                val choices = field.optJSONArray("choices")
                ProtocolField(field.getString("key"), field.optString("type", "string"), field.opt("default")?.takeUnless { it == JSONObject.NULL }, choices?.let { (0 until it.length()).map(it::getString) }.orEmpty())
            }
            Endpoint(path, row.getString("method"), Labels.of(path), group(path), fields, row.optBoolean("local_only"))
        } + listOf("providers", "sources", "libraries", "configuration", "diagnostics").map {
            Endpoint("/api/$it", "GET", Labels.of(it), "manage", emptyList(), it in listOf("configuration", "diagnostics"))
        }
    }

    fun get(path: String) = endpoints.firstOrNull { it.path == path && it.method == "GET" }

    fun post(path: String) = endpoints.firstOrNull { it.path == path && it.method == "POST" }

    fun postOrFallback(path: String, title: String, group: String): Endpoint =
        post(path) ?: Endpoint(path, "POST", title, group, emptyList())

    fun actions(page: String): List<Endpoint> {
        val key = page.removePrefix("/api/")
        val family = when {
            key in setOf("items", "item", "duplicates", "ads", "quality-goals") -> "catalog"
            key in setOf("playlists", "playlist") -> "playlist"
            key.startsWith("feed") -> "feeds"
            else -> key.substringBefore('/')
        }
        return endpoints.filter {
            it.method == "POST" && when (family) {
                "catalog" -> it.path.removePrefix("/api/") in listOf("feedback", "watch-later", "preference", "quality-goal", "item-tag", "batch", "trash/empty")
                "playlist" -> it.path == ApiRoutes.PLAYLIST
                "feeds" -> it.path.startsWith("/api/feeds/")
                "follow" -> it.path.startsWith("/api/follow/") && !it.path.endsWith("activity") && !it.path.endsWith("image-dims") && !it.path.endsWith("play")
                "entity", "index", "photos", "photo-set", "avatar-choices" -> it.path in setOf("/api/entity-name", "/api/entity-alias", "/api/library-shortcuts", "/api/avatar-frame", "/api/avatar-pick", "/api/avatar-code-cover")
                "orphan-records" -> it.path in setOf("/api/orphan-records/attach", "/api/purge-missing")
                else -> it.path.removePrefix("/api/").substringBefore('/') == family
            }
        }
    }

    fun filterFields(endpoint: Endpoint): List<ProtocolField> {
        val base = endpoint.fields
            .filterNot { it.key in setOf("offset", "limit", "seed", "count") }
            .distinctBy { it.key }
            .ifEmpty { listOf(ProtocolField("q", "string")) }
        return base.map { field ->
            val type = if (field.key in setOf("jav", "exclude_vertical", "folder_recursive", "thumb")) "boolean" else field.type
            val choices = if (field.choices.isNotEmpty()) field.choices else when (field.key) {
                "dir" -> listOf("desc", "asc")
                "sort" -> when (endpoint.path) {
                    ApiRoutes.FOLLOW -> listOf("new", "published_at", "author")
                    ApiRoutes.ITEMS -> listOf("new", "release_date", "play_count", "rating", "duration", "size", "random")
                    else -> emptyList()
                }
                "state" -> if (endpoint.path == ApiRoutes.ITEMS) listOf("unseen", "seen", "flagged", "liked", "watch_later", "disposed") else emptyList()
                "orient" -> listOf("landscape", "portrait", "square")
                "tag_match" -> listOf("all", "any")
                "loc" -> listOf("local", "115", "pikpak", "online")
                else -> emptyList()
            }
            field.copy(type = type, choices = choices)
        }
    }

    companion object {
        fun group(path: String): String = when {
            listOf(ApiRoutes.FOLLOW, "/api/feeds").any(path::startsWith) -> "follow"
            listOf("/api/jav", ApiRoutes.WANTS, "/api/resources", ApiRoutes.TASTE, ApiRoutes.TOPS).any(path::startsWith) -> "discover"
            path.removePrefix("/api/") in listOf("items", "item", "folders", "parts", "editions", "entity", "photos", "photo-set", "index", "related", "playlists", "playlist", "facets", "suggest", "search-history") -> "library"
            else -> "manage"
        }
    }
}
