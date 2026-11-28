package video.peach.android

import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import video.peach.android.data.*

class DataSingleSourceTest {
    @Test fun jsonRecordHelpersAreConsistentAcrossAllCallers() {
        val local = JSONObject().put("id", 42).put("location", "local").put("catalog_title", "Test Title")
        assertTrue(local.isLocalAsset())
        assertFalse(local.isFollowRecord())
        assertEquals("42", local.mediaIdentity())
        assertEquals("Test Title", local.displayTitle())
        assertEquals("42", local.itemIdentity())

        val follow = JSONObject().put("id", "99").put("follow_item_id", "ext-99").put("location", "online")
        assertFalse(follow.isLocalAsset())
        assertTrue(follow.isFollowRecord())
        assertEquals("ext-99", follow.mediaIdentity())
        assertEquals("未命名", JSONObject().displayTitle())

        assertEquals("0:05", formatClock(5_000))
        assertEquals("1:01:05", formatClock(3_665_000))
        assertEquals("TEST%20001", urlEncodeComponent("TEST 001"))
    }

    @Test fun apiRoutesClassifyPagesAndSubTabsConsistently() {
        assertEquals(PageLayout.TASKS, ApiRoutes.classifyPage("/api/tasks", emptyMap()))
        assertEquals(PageLayout.PLAYLISTS, ApiRoutes.classifyPage("/api/playlists", emptyMap()))
        assertEquals(PageLayout.DOWNLOADS, ApiRoutes.classifyPage("/api/downloads", emptyMap()))
        assertEquals(PageLayout.FOLLOW_SOURCES, ApiRoutes.classifyPage("/api/follow", mapOf("summary" to "1")))
        assertEquals(PageLayout.CATALOG_GRID, ApiRoutes.classifyPage("/api/follow", emptyMap()))
        assertEquals(PageLayout.INDEX_GRID, ApiRoutes.classifyPage("/api/index", mapOf("kind" to "performers")))
        assertEquals(PageLayout.RECORD, ApiRoutes.classifyPage("/api/stats", emptyMap()))

        val javTabs = ApiRoutes.sectionSubTabs("jav")
        assertEquals(listOf("全部馆藏", "发现", "想要"), javTabs.map { it.label })
        assertTrue(ApiRoutes.isSubTabSelected(javTabs[1], "jav", "/api/jav/discoveries", emptyMap()))
        assertFalse(ApiRoutes.isSubTabSelected(javTabs[0], "jav", "/api/jav/discoveries", emptyMap()))

        val followTabs = ApiRoutes.sectionSubTabs("follow")
        assertTrue(ApiRoutes.isSubTabSelected(followTabs[0], "follow", "/api/follow", emptyMap()))
        assertFalse(ApiRoutes.isSubTabSelected(followTabs[0], "follow", "/api/follow", mapOf("summary" to "1")))
        assertTrue(ApiRoutes.isSubTabSelected(followTabs[2], "follow", "/api/follow", mapOf("summary" to "1")))
    }

    @Test fun artworkResolvesImagePathAndSharedCoverCacheKey() {
        val scraped = JSONObject().put("id", 7).put("has_cover", true).put("code", "ABC 001")
        assertEquals("/cover?code=ABC%20001&thumb=1", Artwork.imagePath(scraped))
        val customThumb = JSONObject().put("id", 8).put("thumb", JSONObject().put("src", "/custom/thumb.jpg"))
        assertEquals("/custom/thumb.jpg", Artwork.imagePath(customThumb))
        assertEquals(Artwork.coverCacheKey(scraped), Artwork.coverCacheKey(JSONObject(scraped.toString())))
    }

    @Test fun presentationAndLabelsAreConsistentWithoutCycle() {
        assertEquals(Labels.of("progress_current"), Presentation.label("progress_current"))
        assertEquals(Labels.known("flagged"), Presentation.knownLabel("flagged"))
        assertEquals("已完成", Presentation.value("status", "succeeded"))
        assertEquals("是", Presentation.value("enabled", true))
    }

    @Test fun bottomBarSectionsDeriveFromAppNavigation() {
        assertEquals(listOf("首页", "关注", "JAV", "管理"), AppNavigation.bottomBarSections.map { it.title })
    }
}
