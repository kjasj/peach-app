package video.peach.android.data

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject

interface CatalogCacheStore {
    suspend fun cache(server: String, key: String): CacheRecord?
    suspend fun cache(record: CacheRecord)
    suspend fun clear(server: String)
    suspend fun clearPositions(server: String)
    suspend fun pruneCache(server: String, keep: Int = 100)
}

class RoomCatalogCacheStore(private val dao: PeachDao) : CatalogCacheStore {
    override suspend fun cache(server: String, key: String): CacheRecord? = dao.cache(server, key)
    override suspend fun cache(record: CacheRecord) = dao.cache(record)
    override suspend fun clear(server: String) = dao.clear(server)
    override suspend fun clearPositions(server: String) = dao.clearPositions(server)
    override suspend fun pruneCache(server: String, keep: Int) = dao.pruneCache(server, keep)
}

sealed interface PageLoadOutcome {
    data class Success(
        val payload: JSONObject,
        val loadedCount: Int,
        val nextOffset: Int?,
        val earlyReturn: Boolean = false
    ) : PageLoadOutcome

    data class AppendFailure(val message: String) : PageLoadOutcome

    data class InitialFailure(
        val cachedPayload: JSONObject?,
        val loadedCount: Int,
        val nextOffset: Int?,
        val stale: Boolean,
        val message: String
    ) : PageLoadOutcome
}

data class FilterFacets(
    val libraries: List<String> = emptyList(),
    val regions: List<String> = emptyList(),
    val tags: List<String> = emptyList()
)

/** 统一封装目录分页请求、特殊端点规范化、离线缓存读写、筛选面及播放列表查询。 */
class CatalogRepository(private val cacheStore: CatalogCacheStore) {
    fun cacheKey(page: String, query: Map<String, String>): String =
        page + query.toSortedMap()

    suspend fun loadPage(
        client: PeachClient,
        page: String,
        query: Map<String, String>,
        append: Boolean,
        previousPayload: JSONObject?,
        supportsLimit: Boolean
    ): PageLoadOutcome {
        val requestQuery = if (supportsLimit) mapOf("limit" to "60") + query else query
        val cacheQuery = if (append) query else requestQuery - "offset"
        try {
            val resolvedQuery = if (page == ApiRoutes.LIBRARY_PROCESSING_ISSUES && query["job_id"].isNullOrBlank()) {
                val task = client.get(ApiRoutes.LIBRARY_PROCESSING)
                val id = task.text("job_id")
                if (id.isBlank()) {
                    return PageLoadOutcome.Success(
                        payload = JSONObject().put("message", "当前没有可查询问题的入库任务"),
                        loadedCount = 0,
                        nextOffset = null,
                        earlyReturn = true
                    )
                }
                query + ("job_id" to id)
            } else {
                requestQuery
            }
            val incoming = client.get(page, resolvedQuery)
            val offset = resolvedQuery["offset"]?.toIntOrNull() ?: 0
            val limit = resolvedQuery["limit"]?.toIntOrNull() ?: 60
            val (merged, nextOffset, count, cacheJson) = withContext(Dispatchers.Default) {
                val normalized = normalizePagePayload(page, incoming)
                val next = CatalogPaging.next(normalized, offset, limit)
                val combined = if (append && previousPayload != null) CatalogPaging.append(previousPayload, normalized) else normalized
                val pageCount = CatalogPaging.count(normalized)
                val json = if (!append) combined.toString() else null
                ComputedPage(combined, next, pageCount, json)
            }
            if (cacheJson != null) {
                cacheStore.cache(CacheRecord(client.profile.id, cacheKey(page, cacheQuery), cacheJson))
                cacheStore.pruneCache(client.profile.id, 100)
            }
            return PageLoadOutcome.Success(
                payload = merged,
                loadedCount = offset + count,
                nextOffset = nextOffset
            )
        } catch (error: Exception) {
            if (error is CancellationException) throw error
            if (append) {
                return PageLoadOutcome.AppendFailure(error.localizedMessage ?: "下一页加载失败")
            }
            val isAuth = error is PeachError && error.status in listOf(401, 403)
            val cache = if (isAuth) null else cacheStore.cache(client.profile.id, cacheKey(page, cacheQuery))
            val cached = cache?.let { record ->
                withContext(Dispatchers.Default) { runCatching { JSONObject(record.payload) }.getOrNull() }
            }
            val limit = requestQuery["limit"]?.toIntOrNull() ?: 60
            val (cachedCount, cachedNext) = if (cached != null) {
                withContext(Dispatchers.Default) { CatalogPaging.count(cached) to CatalogPaging.next(cached, 0, limit) }
            } else {
                0 to null
            }
            return PageLoadOutcome.InitialFailure(
                cachedPayload = cached,
                loadedCount = cachedCount,
                nextOffset = cachedNext,
                stale = cached != null,
                message = error.localizedMessage ?: "加载失败"
            )
        }
    }

    suspend fun loadItemDetail(client: PeachClient, itemId: String): JSONObject {
        val result = client.get(ApiRoutes.ITEM, mapOf("id" to itemId))
        if (result.has("error")) throw PeachError(404, result.optString("error"))
        return result.optJSONObject("item") ?: result
    }

    suspend fun fetchFilterFacets(client: PeachClient, baseQuery: Map<String, String>): FilterFacets {
        val libs = runCatching { client.get(ApiRoutes.LIBRARIES) }.getOrNull()
            ?.optJSONArray("libraries")?.objects()
            ?.mapNotNull { it.text("id", "name", "key").takeIf(String::isNotBlank) }
            ?.distinct()
            .orEmpty()
        val facets = runCatching {
            client.get(ApiRoutes.FACETS, baseQuery.filterKeys { it in listOf("jav", "state") })
        }.getOrNull()
        val regions = facets?.optJSONArray("regions")?.let { arr ->
            (0 until arr.length()).mapNotNull { i ->
                when (val row = arr.opt(i)) {
                    is JSONObject -> row.text("value", "k", "name").takeIf(String::isNotBlank)
                    is String -> row.takeIf(String::isNotBlank)
                    else -> null
                }
            }
        }?.distinct()?.take(16).orEmpty()
        val tags = facets?.optJSONArray("tags")?.let { arr ->
            (0 until arr.length()).mapNotNull { i ->
                when (val row = arr.opt(i)) {
                    is JSONObject -> row.text("k", "name", "value").takeIf(String::isNotBlank)
                    is String -> row.takeIf(String::isNotBlank)
                    else -> null
                }
            }
        }?.distinct()?.take(20).orEmpty()
        return FilterFacets(libraries = libs, regions = regions, tags = tags)
    }

    suspend fun fetchPlaylists(client: PeachClient): List<JSONObject> {
        val res = client.get(ApiRoutes.PLAYLISTS)
        return (res.optJSONArray("playlists") ?: res.optJSONArray("items") ?: res.optJSONArray("rows"))?.objects().orEmpty()
    }

    suspend fun clearServerData(profileId: String, includePositions: Boolean = false) {
        cacheStore.clear(profileId)
        if (includePositions) {
            cacheStore.clearPositions(profileId)
        }
    }

    private data class ComputedPage(
        val merged: JSONObject,
        val next: Int?,
        val count: Int,
        val cacheJson: String?
    )

    private fun normalizePagePayload(page: String, incoming: JSONObject): JSONObject {
        if (page !in listOf(ApiRoutes.PARTS, ApiRoutes.EDITIONS) || !incoming.has("error")) {
            return incoming
        }
        return JSONObject().apply {
            val keys = incoming.keys()
            while (keys.hasNext()) {
                val k = keys.next()
                if (k != "error") put(k, incoming.get(k))
            }
            put("message", if (page.endsWith("parts")) "当前作品没有其他分卷" else "当前作品没有其他版本")
        }
    }
}
