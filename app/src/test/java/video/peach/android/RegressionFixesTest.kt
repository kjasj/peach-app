package video.peach.android

import androidx.media3.common.MimeTypes
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import video.peach.android.data.CatalogPaging
import video.peach.android.data.Labels
import video.peach.android.data.ProtocolRegistry
import video.peach.android.data.idOrNull
import video.peach.android.data.idOrRaw
import video.peach.android.player.inferSubtitleMimeType
import java.io.File

class RegressionFixesTest {

    private fun loadProtocolRegistry(): ProtocolRegistry {
        val asset = File("src/main/assets/protocol.json").takeIf { it.exists() }
            ?: File("app/src/main/assets/protocol.json")
        assertTrue("Expected protocol.json at ${asset.absolutePath}", asset.exists())
        return ProtocolRegistry(asset.readText())
    }

    @Test fun protocolRegistryMatchesFeedActionsAndCatalogFilterFields() {
        val registry = loadProtocolRegistry()

        val feedsActions = registry.actions("/api/feeds").map { it.path }
        val feedActions = registry.actions("/api/feed").map { it.path }
        assertTrue("Expected /api/feeds/* actions for /api/feeds", feedsActions.any { it.startsWith("/api/feeds") })
        assertTrue("Expected /api/feeds/* actions for /api/feed", feedActions.any { it.startsWith("/api/feeds") })

        val itemsEndpoint = registry.get("/api/items")
        assertNotNull(itemsEndpoint)
        val fieldsByKey = registry.filterFields(itemsEndpoint!!).associateBy { it.key }
        assertTrue(fieldsByKey.containsKey("dir"))
        assertTrue(fieldsByKey.containsKey("sort"))
        assertTrue(fieldsByKey.containsKey("state"))
        assertTrue(fieldsByKey.containsKey("orient"))
        assertTrue(fieldsByKey.getValue("dir").choices.isNotEmpty())
        assertTrue(fieldsByKey.getValue("sort").choices.isNotEmpty())
        assertTrue(fieldsByKey.getValue("state").choices.isNotEmpty())
        assertTrue(fieldsByKey.getValue("orient").choices.isNotEmpty())
        assertEquals("boolean", fieldsByKey.getValue("jav").type)
        assertEquals("boolean", fieldsByKey.getValue("exclude_vertical").type)
        assertFalse(fieldsByKey.containsKey("offset"))
        assertFalse(fieldsByKey.containsKey("limit"))
        assertFalse(fieldsByKey.containsKey("seed"))
        assertFalse(fieldsByKey.containsKey("count"))
        assertTrue(fieldsByKey.containsKey("q"))
    }

    @Test fun pollingPagesContainsExpectedBackgroundEndpoints() {
        val expected = setOf(
            "/api/tasks", "/api/downloads", "/api/follow/check", "/api/library-processing",
            "/api/thumbnail-jobs", "/api/scraping/cover", "/api/follow/resolve", "/api/links/prune",
            "/api/taste/refresh", "/api/resource-sync/apply", "/api/media-repair", "/api/organize",
            "/api/media-processing"
        )
        assertEquals(expected, AppViewModel.POLLING_PAGES)
    }

    @Test fun inferSubtitleMimeTypeSupportsCommonFormatsAndHints() {
        assertEquals(MimeTypes.TEXT_VTT, inferSubtitleMimeType("/subtitles/1.vtt"))
        assertEquals(MimeTypes.APPLICATION_SUBRIP, inferSubtitleMimeType("/subtitles/1.srt"))
        assertEquals(MimeTypes.TEXT_SSA, inferSubtitleMimeType("/subtitles/1.ass"))
        assertEquals(MimeTypes.TEXT_SSA, inferSubtitleMimeType("/subtitles/1.ssa"))
        assertEquals(MimeTypes.APPLICATION_TTML, inferSubtitleMimeType("/subtitles/1.ttml"))
        assertEquals(MimeTypes.APPLICATION_SUBRIP, inferSubtitleMimeType("/api/subtitle?id=10", "srt"))
        assertEquals(MimeTypes.TEXT_SSA, inferSubtitleMimeType("/api/subtitle?id=10", "ass"))
        assertEquals(MimeTypes.APPLICATION_TTML, inferSubtitleMimeType("/api/subtitle?id=10", "dfxp"))
        assertEquals(MimeTypes.TEXT_VTT, inferSubtitleMimeType("/api/subtitle?id=10", ""))
    }

    @Test fun idHelpersHandleNumericStringAndBlankValuesSafely() {
        assertEquals(12345L, "12345".idOrRaw())
        assertEquals(42L, " 42 ".idOrRaw())
        assertEquals("online-item-abc", "online-item-abc".idOrRaw())
        assertEquals("", "   ".idOrRaw())

        assertEquals(99L, JSONObject().put("id", "99").idOrNull())
        assertEquals("ext-7", JSONObject().put("id", "ext-7").idOrNull())
        assertNull(JSONObject().put("id", "   ").idOrNull())
        assertNull(JSONObject().idOrNull())
    }

    @Test fun catalogPagingAppendDeduplicatesAcrossIdentityKeysWithoutDeepReparse() {
        val first = JSONObject().put(
            "items",
            JSONArray()
                .put(JSONObject().put("id", 1).put("title", "One"))
                .put(JSONObject().put("id", "ext-2").put("title", "Two"))
        )
        val second = JSONObject()
            .put("total", 3)
            .put(
                "items",
                JSONArray()
                    .put(JSONObject().put("id", "ext-2").put("title", "Two Duplicate"))
                    .put(JSONObject().put("id", 3).put("title", "Three"))
            )
        val merged = CatalogPaging.append(first, second)
        val items = merged.getJSONArray("items")
        assertEquals(3, items.length())
        assertEquals(1, items.getJSONObject(0).getInt("id"))
        assertEquals("ext-2", items.getJSONObject(1).getString("id"))
        assertEquals(3, items.getJSONObject(2).getInt("id"))
        assertEquals(3, merged.getInt("total"))
    }

    @Test fun labelsTranslateFilterAndSourceTerms() {
        assertTrue(Labels.known("flagged"))
        assertEquals("已标记", Labels.of("flagged"))
        assertTrue(Labels.known("disposed"))
        assertTrue(Labels.known("local"))
        assertEquals("本地磁盘", Labels.of("local"))
        assertTrue(Labels.known("115"))
        assertTrue(Labels.known("pikpak"))
    }
}
