package com.aadil.novaupdater

import com.aadil.novaupdater.community.*
import com.aadil.novaupdater.core.FeedItem
import com.aadil.novaupdater.core.InstalledApp
import com.aadil.novaupdater.data.*
import com.aadil.novaupdater.tools.RegionHistory
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.CancellationException
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class PhoneReportsTest {
    private val seen = setOf("China|1", "Global|2")
    @Test fun firstRunIsQuiet() {
        assertTrue(RegionHistory.additions(emptySet(), seen).isEmpty())
    }
    @Test fun resaveAndAddRegion() {
        val kept = RegionHistory.keep(seen, setOf("China", "Global", "Japan"))
        assertEquals(seen, kept)
        assertEquals(listOf("Global|3"), RegionHistory.additions(kept, seen + "Global|3" + "Japan|1"))
    }
    @Test fun removedAndEmpty() {
        assertEquals(setOf("China|1"), RegionHistory.keep(seen, setOf("China")))
        assertTrue(RegionHistory.keep(seen, emptySet()).isEmpty())
        assertTrue(RegionHistory.additions(seen, emptySet()).isEmpty())
    }
    @Test fun notificationGates() {
        for (mask in 0..7) assertEquals(mask == 7,
            RegionHistory.mayPost(mask and 1 != 0, mask and 2 != 0, mask and 4 != 0))
    }
    private fun app(pkg: String) = InstalledApp(pkg, pkg, "1.0", 1L, false, false)
    @Test fun localCoverageWithTenFeeds() {
        val scanned = mutableSetOf<String>()
        val apps = List(340) { app("pkg.$it") }
        val feeds = AppCoverage.plan(apps, false) {
            scanned += it
            if (it.substringAfter('.').toInt() < 10) "/apk/acme/test/" else null
        }
        assertEquals(340, scanned.size)
        assertEquals(10, feeds.size)
        assertEquals(330, apps.size - feeds.size)
    }
    @Test fun extraFeedsRequireOptInAndRespectLinks() {
        val apps = AppCoverage.suggested.keys.map { app(it) }
        assertTrue(AppCoverage.plan(apps, false) { null }.isEmpty())
        assertEquals(26, AppCoverage.plan(apps, true) { null }.size)
        assertEquals(setOf("custom"), AppCoverage.plan(apps, true) { "custom" }.values.toSet())
    }
    @Test fun missingVersionsAreUnknown() {
        val status = ApkMirrorStatus(app("pkg"), null, null)
        assertFalse(AppCoverage.compared(status))
        val candidate = status.copy(latest = FeedItem("Test 2.0", "", null))
        assertTrue(candidate.hasUpdate)
        assertFalse(candidate.copy(error = "offline").hasUpdate)
        assertFalse(candidate.copy(app = status.app.copy(versionName = "unknown")).hasUpdate)
    }
    @Test fun userLinksAcceptOnlyRealAppPages() {
        assertEquals("/apk/acme/test/", AppCoverage.userLink("https://www.apkmirror.com/apk/acme/test"))
        assertEquals("/apk/acme/test/", AppCoverage.userLink("https://apkmirror.com/apk/acme/test/?ref=copy"))
        for (value in listOf(
            "https://fake-apkmirror.com/apk/acme/test/",
            "https://evil.test/apkmirror.com/apk/acme/test/",
            "https://www.apkmirror.com@evil.test/apk/acme/test/",
            "https://www.apkmirror.com:444/apk/acme/test/",
            "http://www.apkmirror.com/apk/acme/test/",
            "https://www.apkmirror.com/apk/acme/test/release/",
            "https://www.apkmirror.com/apk/acme/%2e%2e/"
        )) assertNull(value, AppCoverage.userLink(value))
    }
    @Test fun linksStayWithinFeed() {
        val p = "/apk/acme/test/"
        assertTrue(AppCoverage.feedLink(p, "https://www.apkmirror.com${p}release/"))
        assertFalse(AppCoverage.feedLink(p, "https://example.com${p}release/"))
        assertFalse(AppCoverage.feedLink(p, "https://www.apkmirror.com${p}../other/"))
    }

    private val id = "00000000-0000-0000-0000-000000000001"
    private val room = DirectoryGroup(id, "phone", "Phone", true, "test", null)
    private val directory = Directory.Browse(listOf(room))
    private fun row(key: String) = JSONObject().put("community_id", key).put("id", "a")
        .put("title", "Hello").put("body", "Text").put("created_at", "2026-12-30")
    @Test fun phoneAndTopic() = runBlocking {
        for (phone in listOf(true, false)) {
            val result = loadRoom(Directory.Browse(listOf(room.copy(phone = phone))), id) {
                assertTrue(it.contains("community_id=eq.$id&removed=eq.false"))
                JSONArray().put(row(id))
            }
            assertEquals("Hello", (result as RoomRead.Ready).posts.single().title)
        }
    }
    @Test fun noFallbackReads() = runBlocking {
        assertEquals(RoomRead.Local, loadRoom(Directory.Browse(bundledGroups), "local/help") { fail(); JSONArray() })
        assertEquals(RoomRead.Unavailable, loadRoom(directory, "$id&limit=5") { fail(); JSONArray() })
        assertEquals(RoomRead.Unavailable, loadRoom(directory, id.dropLast(1) + "2") { fail(); JSONArray() })
    }
    @Test fun emptyDeniedOfflineDistinct() = runBlocking {
        assertEquals(RoomRead.Ready(emptyList()), loadRoom(directory, id) { JSONArray() })
        assertEquals(RoomRead.Denied, loadRoom(directory, id) { throw Supa.ApiError(403, "denied") })
        assertEquals(RoomRead.Unavailable, loadRoom(directory, id) { throw Supa.ApiError(400, "schema") })
    }
    @Test fun verifiedRoomMediaRequiresBoundedOwnerPath() = runBlocking {
        val path = "$id/$id.jpg"
        val result = loadRoom(directory, id, verifiedMedia = true) { query ->
            assertTrue(query.contains(",image_paths"))
            JSONArray().put(row(id).put("image_paths", JSONArray().put(path)))
        }
        assertEquals(listOf(path), (result as RoomRead.Ready).posts.single().imagePaths)
        assertEquals(RoomRead.Unavailable, loadRoom(directory, id, verifiedMedia = true) {
            JSONArray().put(row(id).put("image_paths", JSONArray().put("../private.jpg")))
        })
        val basic = loadRoom(directory, id) { JSONArray().put(row(id)) } as RoomRead.Ready
        assertTrue(basic.posts.single().imagePaths.isEmpty())
    }
    @Test fun wrongRoomOrDuplicateCannotRender() = runBlocking {
        assertEquals(RoomRead.Unavailable, loadRoom(directory, id) { JSONArray().put(row("other")) })
        assertEquals(RoomRead.Unavailable, loadRoom(directory, id) { JSONArray().put(row(id)).put(row(id)) })
    }
    @Test(expected = CancellationException::class) fun cancellation() {
        runBlocking { loadRoom(directory, id) { throw CancellationException() } }
    }
}
