package video.peach.android

import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import video.peach.android.data.PeachClient
import video.peach.android.data.ServerProfile
import video.peach.android.data.SessionStorage
import video.peach.android.player.StreamResolver

class StreamResolverTest {
    private class Memory : SessionStorage {
        val values = mutableMapOf<String, String>()
        override fun read(name: String) = values[name].orEmpty()
        override fun write(name: String, value: String) { values[name] = value }
    }

    @Test fun resolvesFollowStreamDirectlyWithoutStreamPlan() = runBlocking {
        val client = PeachClient(ServerProfile("s", "Test", "http://127.0.0.1:8900/"), Memory())
        val item = JSONObject().put("id", "99").put("_follow", true).put("_media_index", 2)
        val resolved = StreamResolver.resolve(client, item, "auto", "sess-1") {}
        assertEquals("http://127.0.0.1:8900/follow-stream?id=99&media=2", resolved.uri)
        assertNull(resolved.mimeType)
        assertFalse(resolved.isDirect)
        assertFalse(resolved.usedExternalTicket)
        assertEquals("sess-1", resolved.activeSession)
    }

    @Test fun resolvesExplicitHlsModeWithoutExternalTicket() = runBlocking {
        MockWebServer().use { server ->
            server.enqueue(MockResponse().setBody("""{"protocol":"hls","src":"/stream/hls/1/index.m3u8","mime_type":"application/x-mpegURL"}"""))
            server.start()
            val client = PeachClient(ServerProfile("s", "Test", server.url("/").toString()), Memory())
            val resolved = StreamResolver.resolve(client, JSONObject().put("id", 1), "hls", "sess-2") {}
            assertEquals(server.url("/stream/hls/1/index.m3u8").toString(), resolved.uri)
            assertEquals("application/x-mpegURL", resolved.mimeType)
            assertFalse(resolved.isDirect)
            assertFalse(resolved.usedExternalTicket)
            assertEquals("sess-2", resolved.activeSession)
        }
    }

    @Test fun resolvesRangeDirectPlanWithoutExternalTicket() = runBlocking {
        MockWebServer().use { server ->
            server.enqueue(MockResponse().setBody("""{"protocol":"range","src":"/stream?id=5","mime_type":"video/mp4"}"""))
            server.start()
            val client = PeachClient(ServerProfile("s", "Test", server.url("/").toString()), Memory())
            val resolved = StreamResolver.resolve(client, JSONObject().put("id", 5), "auto", "sess-3") {}
            assertEquals(server.url("/stream?id=5").toString(), resolved.uri)
            assertEquals("video/mp4", resolved.mimeType)
            assertTrue(resolved.isDirect)
            assertFalse(resolved.usedExternalTicket)
            assertEquals("sess-3", resolved.activeSession)
        }
    }

    @Test fun upgradesAutoHlsToExternalTicketAndCancelsUnusedSession() = runBlocking {
        MockWebServer().use { server ->
            server.enqueue(MockResponse().setBody("""{"protocol":"hls","src":"/stream/hls/7/index.m3u8"}"""))
            server.enqueue(MockResponse().setBody("""{"url":"/external/direct/7.mp4"}"""))
            server.start()
            val client = PeachClient(ServerProfile("s", "Test", server.url("/").toString()), Memory())
            var cancelled = ""
            val resolved = StreamResolver.resolve(client, JSONObject().put("id", 7), "auto", "sess-4") { cancelled = it }
            assertEquals(server.url("/external/direct/7.mp4").toString(), resolved.uri)
            assertNull(resolved.mimeType)
            assertTrue(resolved.isDirect)
            assertTrue(resolved.usedExternalTicket)
            assertEquals("", resolved.activeSession)
            assertEquals("sess-4", cancelled)
        }
    }

    @Test fun fallsBackToHlsWhenExternalTicketFails() = runBlocking {
        MockWebServer().use { server ->
            server.enqueue(MockResponse().setBody("""{"protocol":"hls","src":"/stream/hls/8/index.m3u8"}"""))
            server.enqueue(MockResponse().setResponseCode(404).setBody("""{"error":"not supported"}"""))
            server.start()
            val client = PeachClient(ServerProfile("s", "Test", server.url("/").toString()), Memory())
            var cancelled = ""
            val resolved = StreamResolver.resolve(client, JSONObject().put("id", 8), "auto", "sess-5") { cancelled = it }
            assertEquals(server.url("/stream/hls/8/index.m3u8").toString(), resolved.uri)
            assertEquals("application/x-mpegURL", resolved.mimeType)
            assertFalse(resolved.isDirect)
            assertFalse(resolved.usedExternalTicket)
            assertEquals("sess-5", resolved.activeSession)
            assertEquals("", cancelled)
        }
    }
}
