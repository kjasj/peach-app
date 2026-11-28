package video.peach.android.data

enum class PageLayout {
    TASKS,
    PLAYLISTS,
    DOWNLOADS,
    FOLLOW_SOURCES,
    CATALOG_GRID,
    INDEX_GRID,
    RECORD
}

data class SubTab(
    val label: String,
    val path: String,
    val query: Map<String, String> = emptyMap(),
    val section: String,
    val isSectionSelect: Boolean = false
)

/** 所有服务端路由、页面布局分类、轮询页、批量操作页与二级标签的唯一权威来源。 */
object ApiRoutes {
    const val HEALTHZ = "/healthz"
    const val LOGIN = "/login"

    const val ITEMS = "/api/items"
    const val ITEM = "/api/item"
    const val INDEX = "/api/index"
    const val ENTITY = "/api/entity"
    const val ENTITY_IMAGE = "/entity-image"
    const val RELATED = "/api/related"
    const val TOPS = "/api/tops"
    const val PARTS = "/api/parts"
    const val EDITIONS = "/api/editions"
    const val FACETS = "/api/facets"
    const val LIBRARIES = "/api/libraries"

    const val FOLLOW = "/api/follow"
    const val FOLLOW_AUTHORS = "/api/follow/authors"
    const val FOLLOW_SCHEDULE = "/api/follow/schedule"
    const val FOLLOW_CHECK = "/api/follow/check"
    const val FOLLOW_RESOLVE = "/api/follow/resolve"
    const val FOLLOW_CREDENTIAL = "/api/follow/credential"
    const val FOLLOW_PLAY = "/api/follow/play"
    const val FOLLOW_ACTIVITY = "/api/follow/activity"
    const val FOLLOW_STREAM = "/follow-stream"
    const val FOLLOW_QUALITIES = "/follow-qualities"
    const val FOLLOW_IMAGE = "/follow-image"
    const val FOLLOW_COVER = "/follow-cover"

    const val FEEDS_DISCOVERIES = "/api/feeds/discoveries"
    const val JAV_DISCOVERIES = "/api/jav/discoveries"
    const val WANTS = "/api/wants"
    const val DUPLICATES = "/api/duplicates"
    const val QUALITY_GOALS = "/api/quality-goals"

    const val TASKS = "/api/tasks"
    const val DOWNLOADS = "/api/downloads"
    const val DOWNLOADS_CANCEL = "/api/downloads/cancel"
    const val DOWNLOADS_POSTPROCESS = "/api/downloads/postprocess"
    const val LIBRARY_PROCESSING = "/api/library-processing"
    const val LIBRARY_PROCESSING_ISSUES = "/api/library-processing/issues"
    const val THUMBNAIL_JOBS = "/api/thumbnail-jobs"
    const val MEDIA_PROCESSING = "/api/media-processing"
    const val MEDIA_REPAIR = "/api/media-repair"
    const val SCRAPING_COVER = "/api/scraping/cover"
    const val LINKS_PRUNE = "/api/links/prune"
    const val RESOURCE_SYNC_APPLY = "/api/resource-sync/apply"
    const val ORGANIZE = "/api/organize"
    const val ORGANIZE_PREVIEW = "/api/organize/preview"
    const val ORGANIZE_APPLY = "/api/organize/apply"

    const val PLAYLISTS = "/api/playlists"
    const val PLAYLIST = "/api/playlist"

    const val STREAM_PLAN = "/api/stream-plan"
    const val STREAM_CANCEL = "/api/stream-cancel"
    const val EXTERNAL_PLAYBACK = "/api/external-playback"
    const val PLAY = "/api/play"
    const val ACTIVITY = "/api/activity"
    const val TIMELINE = "/api/timeline"
    const val STATS = "/api/stats"

    const val BATCH = "/api/batch"
    const val WATCH_LATER = "/api/watch-later"
    const val PREFERENCE = "/api/preference"
    const val FEEDBACK = "/api/feedback"
    const val COVER = "/cover"
    const val COVER_CROP = "/api/cover-crop"
    const val POSTER = "/poster"
    const val THUMB = "/thumb"

    const val TASTE = "/api/taste"
    const val TASTE_REFRESH = "/api/taste/refresh"
    const val TASTE_IMPORT = "/api/taste/import"

    const val SUBTITLES_CONVERT = "/api/subtitles/convert"
    const val SUBTITLES_SEARCH = "/api/subtitles/search"
    const val SUBTITLES_CATALOG = "/api/subtitles/subtitlecat"

    fun assetSubtitles(id: String) = "/api/assets/$id/subtitles"

    val pollingPages: Set<String> = setOf(
        TASKS, DOWNLOADS, FOLLOW_CHECK, LIBRARY_PROCESSING,
        THUMBNAIL_JOBS, SCRAPING_COVER, FOLLOW_RESOLVE, LINKS_PRUNE,
        TASTE_REFRESH, RESOURCE_SYNC_APPLY, MEDIA_REPAIR, ORGANIZE,
        MEDIA_PROCESSING
    )

    val catalogGridPages: Set<String> = setOf(
        ITEMS, RELATED, TOPS, PARTS, EDITIONS,
        JAV_DISCOVERIES, FOLLOW, FEEDS_DISCOVERIES,
        PLAYLIST, WANTS, DUPLICATES, QUALITY_GOALS
    )

    val indexGridPages: Set<String> = setOf(INDEX, FOLLOW_AUTHORS)

    val batchSupportedPages: Set<String> = setOf(
        ITEMS, TOPS, RELATED, PARTS, EDITIONS,
        WANTS, DUPLICATES, QUALITY_GOALS, PLAYLIST
    )

    fun classifyPage(path: String, query: Map<String, String>): PageLayout = when {
        path == TASKS -> PageLayout.TASKS
        path == PLAYLISTS -> PageLayout.PLAYLISTS
        path == DOWNLOADS -> PageLayout.DOWNLOADS
        path == FOLLOW && query["summary"] == "1" -> PageLayout.FOLLOW_SOURCES
        path in indexGridPages -> PageLayout.INDEX_GRID
        path in catalogGridPages -> PageLayout.CATALOG_GRID
        else -> PageLayout.RECORD
    }

    fun sectionSubTabs(section: String): List<SubTab> = when (section) {
        "jav" -> listOf(
            SubTab("全部馆藏", ITEMS, mapOf("jav" to "1"), "jav"),
            SubTab("发现", JAV_DISCOVERIES, emptyMap(), "jav"),
            SubTab("想要", WANTS, emptyMap(), "jav")
        )
        "follow" -> listOf(
            SubTab("动态", FOLLOW, emptyMap(), "follow"),
            SubTab("创作者", FOLLOW_AUTHORS, emptyMap(), "follow"),
            SubTab("来源与分组", FOLLOW, mapOf("summary" to "1"), "follow"),
            SubTab("采集计划", FOLLOW_SCHEDULE, emptyMap(), "follow")
        )
        "home", "performers", "tags", "studios", "flagged" -> listOf(
            SubTab("全部", ITEMS, emptyMap(), "home", isSectionSelect = true),
            SubTab("艺人", INDEX, mapOf("kind" to "performers"), "performers", isSectionSelect = true),
            SubTab("标签", INDEX, mapOf("kind" to "tags"), "tags", isSectionSelect = true),
            SubTab("厂牌", INDEX, mapOf("kind" to "studios"), "studios", isSectionSelect = true),
            SubTab("已标记", ITEMS, mapOf("state" to "flagged"), "flagged", isSectionSelect = true)
        )
        else -> emptyList()
    }

    fun isSubTabSelected(
        tab: SubTab,
        currentSection: String,
        currentPage: String,
        currentQuery: Map<String, String>
    ): Boolean {
        if (tab.isSectionSelect) return currentSection == tab.section
        if (currentPage != tab.path) return false
        return if (tab.path == FOLLOW) {
            (tab.query["summary"] == "1") == (currentQuery["summary"] == "1")
        } else {
            true
        }
    }
}
