package video.peach.android.data

data class AppSection(val key: String, val title: String, val path: String, val query: Map<String, String> = emptyMap())

/** 对齐网页 DEFAULT_SIDEBAR_ORDER；索引接口 kind 使用复数，实体接口使用单数。 */
object AppNavigation {
    val primary = listOf(
        AppSection("home", "首页", ApiRoutes.ITEMS),
        AppSection("follow", "关注", ApiRoutes.FOLLOW),
        AppSection("jav", "JAV", ApiRoutes.ITEMS, mapOf("jav" to "1")),
        AppSection("performers", "艺人", ApiRoutes.INDEX, mapOf("kind" to "performers")),
        AppSection("tags", "标签", ApiRoutes.INDEX, mapOf("kind" to "tags")),
        AppSection("studios", "厂牌", ApiRoutes.INDEX, mapOf("kind" to "studios")),
        AppSection("flagged", "已标记", ApiRoutes.ITEMS, mapOf("state" to "flagged")),
        AppSection("manage", "管理", ApiRoutes.TASKS)
    )
    val extras = listOf(
        AppSection("playlists", "播放列表", ApiRoutes.PLAYLISTS),
        AppSection("immerse", "沉浸模式", ApiRoutes.ITEMS)
    )
    val bottomBarKeys = listOf("home", "follow", "jav", "manage")
    val bottomBarSections: List<AppSection> = bottomBarKeys.mapNotNull { key -> primary.firstOrNull { it.key == key } }

    fun title(key: String) = (primary + extras).firstOrNull { it.key == key }?.title

    fun infer(path: String, query: Map<String, String>): String = when {
        path == ApiRoutes.INDEX -> query["kind"] ?: "home"
        path.startsWith(ApiRoutes.FOLLOW) -> "follow"
        path.startsWith("/api/jav") || path.startsWith(ApiRoutes.WANTS) || query["jav"] == "1" -> "jav"
        path == ApiRoutes.ITEMS && query["state"] == "flagged" -> "flagged"
        path == ApiRoutes.ITEMS -> "home"
        path.startsWith(ApiRoutes.PLAYLIST) -> "playlists"
        else -> "manage"
    }

    fun entityKind(index: String) = mapOf(
        "performers" to "performer",
        "tags" to "tag",
        "studios" to "studio",
        "creators" to "creator",
        "series" to "series",
        "agencies" to "agency"
    )[index] ?: "performer"
}
