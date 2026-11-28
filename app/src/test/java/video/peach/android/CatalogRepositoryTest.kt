package video.peach.android

import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import video.peach.android.data.*

class CatalogRepositoryTest {
    private class FakeCacheStore : CatalogCacheStore {
        val records = mutableMapOf<Pair<String, String>, CacheRecord>()
        var clearedPositions = 0

        override suspend fun cache(server: String, key: String): CacheRecord? = records[server to key]
        override suspend fun cache(record: CacheRecord) { records[record.server to record.key] = record }
        override suspend fun clear(server: String) { records.keys.removeAll { it.first == server } }
        override suspend fun clearPositions(server: String) { clearedPositions++ }
        override suspend fun pruneCache(server: String, keep: Int) {}
    }

    private class MemorySecrets : SessionStorage {
        val values = mutableMapOf<String, String>()
        override fun read(name: String) = values[name].orEmpty()
        override fun write(name: String, value: String) { values[name] = value }
    }

    @Test fun normalizesPartsAndEditionsErrorPayloadsToFriendlyMessages() = runBlocking {
        MockWebServer().use { server ->
            server.enqueue(MockResponse().setBody("""{"error":"no parts","items":[]}"""))
            server.enqueue(MockResponse().setBody("""{"error":"edition group not found","items":[]}"""))
            server.start()
            val client = PeachClient(ServerProfile("s1", "Test", server.url("/").toString()), MemorySecrets())
            val repo = CatalogRepository(FakeCacheStore())

            val parts = repo.loadPage(client, ApiRoutes.PARTS, mapOf("id" to "1"), append = false, previousPayload = null, supportsLimit = false) as PageLoadOutcome.Success
            assertFalse(parts.payload.has("error"))
            assertEquals("当前作品没有其他分卷", parts.payload.getString("message"))

            val editions = repo.loadPage(client, ApiRoutes.EDITIONS, mapOf("id" to "1"), append = false, previousPayload = null, supportsLimit = false) as PageLoadOutcome.Success
            assertFalse(editions.payload.has("error"))
            assertEquals("当前作品没有其他版本", editions.payload.getString("message"))
        }
    }

    @Test fun resolvesLibraryProcessingIssuesJobIdAndHandlesEmptyJob() = runBlocking {
        MockWebServer().use { server ->
            server.enqueue(MockResponse().setBody("""{"job_id":""}"""))
            server.enqueue(MockResponse().setBody("""{"job_id":"job-99"}"""))
            server.enqueue(MockResponse().setBody("""{"rows":[{"id":1}]}"""))
            server.start()
            val client = PeachClient(ServerProfile("s1", "Test", server.url("/").toString()), MemorySecrets())
            val repo = CatalogRepository(FakeCacheStore())

            val empty = repo.loadPage(client, ApiRoutes.LIBRARY_PROCESSING_ISSUES, emptyMap(), append = false, previousPayload = null, supportsLimit = false) as PageLoadOutcome.Success
            assertTrue(empty.earlyReturn)
            assertEquals("当前没有可查询问题的入库任务", empty.payload.getString("message"))
            assertEquals("/api/library-processing", server.takeRequest().path)

            val resolved = repo.loadPage(client, ApiRoutes.LIBRARY_PROCESSING_ISSUES, emptyMap(), append = false, previousPayload = null, supportsLimit = false) as PageLoadOutcome.Success
            assertFalse(resolved.earlyReturn)
            assertEquals(1, resolved.loadedCount)
            assertEquals("/api/library-processing", server.takeRequest().path)
            assertEquals("/api/library-processing/issues?job_id=job-99", server.takeRequest().path)
        }
    }

    @Test fun cachesSuccessAndFallsBackOn503ButNotOn401() = runBlocking {
        MockWebServer().use { server ->
            server.enqueue(MockResponse().setBody("""{"total":1,"items":[{"id":1,"name":"A.mp4"}]}"""))
            server.enqueue(MockResponse().setResponseCode(503).setBody("""{"error":"offline"}"""))
            server.enqueue(MockResponse().setResponseCode(401).setBody("""{"error":"expired"}"""))
            server.start()
            val cacheStore = FakeCacheStore()
            val client = PeachClient(ServerProfile("s1", "Test", server.url("/").toString()), MemorySecrets())
            val repo = CatalogRepository(cacheStore)

            val initial = repo.loadPage(client, ApiRoutes.ITEMS, emptyMap(), append = false, previousPayload = null, supportsLimit = true) as PageLoadOutcome.Success
            assertEquals(1, initial.loadedCount)
            assertEquals(1, cacheStore.records.size)

            val fallback = repo.loadPage(client, ApiRoutes.ITEMS, emptyMap(), append = false, previousPayload = null, supportsLimit = true) as PageLoadOutcome.InitialFailure
            assertTrue(fallback.stale)
            assertNotNull(fallback.cachedPayload)
            assertEquals(1, fallback.loadedCount)

            val authFailure = repo.loadPage(client, ApiRoutes.ITEMS, emptyMap(), append = false, previousPayload = null, supportsLimit = true) as PageLoadOutcome.InitialFailure
            assertFalse(authFailure.stale)
            assertNull(authFailure.cachedPayload)
        }
    }

    @Test fun fetchesFilterFacetsAndPlaylists() = runBlocking {
        MockWebServer().use { server ->
            server.enqueue(MockResponse().setBody("""{"libraries":[{"id":"lib1","name":"Main"}]}"""))
            server.enqueue(MockResponse().setBody("""{"regions":[{"value":"JP"},{"value":"US"}],"tags":[{"k":"action"},{"k":"comedy"}]}"""))
            server.enqueue(MockResponse().setBody("""{"playlists":[{"id":7,"name":"Favorites"}]}"""))
            server.start()
            val client = PeachClient(ServerProfile("s1", "Test", server.url("/").toString()), MemorySecrets())
            val repo = CatalogRepository(FakeCacheStore())

            val facets = repo.fetchFilterFacets(client, mapOf("jav" to "1", "q" to "ignored"))
            assertEquals(listOf("lib1"), facets.libraries)
            assertEquals(listOf("JP", "US"), facets.regions)
            assertEquals(listOf("action", "comedy"), facets.tags)
            assertEquals("/api/libraries", server.takeRequest().path)
            assertEquals("/api/facets?jav=1", server.takeRequest().path)

            val playlists = repo.fetchPlaylists(client)
            assertEquals(1, playlists.size)
            assertEquals("Favorites", playlists.single().getString("name"))
        }
    }
}
