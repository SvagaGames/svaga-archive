package com.svaga.archive.desktop

import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.nio.file.Files

class OfflineStoreTest {
    private lateinit var root: java.io.File

    @Before
    fun setUp() {
        root = Files.createTempDirectory("svaga-offline-test").toFile()
    }

    @After
    fun tearDown() {
        root.deleteRecursively()
    }

    @Test
    fun snapshotAndQueuedEditsSurviveAProcessRestart() {
        val original = LibraryItem(
            gameId = 42,
            status = "completed",
            rating = 10,
            note = "Finished",
            favorite = true,
            updatedAt = "2026-12-01T10:00:00Z",
            completedOn = listOf("PlayStation"),
        )
        val game = Game(
            id = 42,
            name = "Test Game",
            summary = "Offline card",
            releaseDate = "1998-01-01",
            rating = 80,
            cover = null,
            genres = listOf("Adventure"),
            platforms = listOf("PlayStation"),
            screenshots = emptyList(),
            developers = listOf("Svaga"),
            platformIds = listOf(7),
        )

        val firstProcess = OfflineStore(root, "account-a")
        firstProcess.saveSnapshot(listOf(original), listOf(game), mapOf(42 to 7200L))
        firstProcess.enqueueUpdate(42, JSONObject().put("note", "Edited offline"), 100L)
        firstProcess.enqueueUpdate(42, JSONObject().put("rating", 9), 200L)
        firstProcess.enqueueHours(42, 3.5)

        // A new repository instance represents launching the desktop app again.
        val afterRestart = OfflineStore(root, "account-a")
        val snapshot = afterRestart.load()
        assertEquals(1, snapshot.library.size)
        assertEquals("Test Game", snapshot.games.single().name)
        assertEquals(7200L, snapshot.playtime[42])
        assertEquals(2, afterRestart.pendingLibrary().size)
        assertEquals(3.5, afterRestart.pendingHours()[42]!!, 0.0001)

        // The retry queue preserves partial-update order and does not lose fields.
        val merged = applyPendingLibraryChanges(snapshot.library, afterRestart.pendingLibrary()).single()
        assertEquals("completed", merged.status)
        assertEquals(9, merged.rating)
        assertEquals("Edited offline", merged.note)
        assertEquals(listOf("PlayStation"), merged.completedOn)

        // An acknowledgement for an old edit must not remove the newer one.
        afterRestart.acknowledgeLibrary(42, 100L)
        assertEquals(1, afterRestart.pendingLibrary().size)
        afterRestart.acknowledgeLibrary(42, 200L)
        afterRestart.acknowledgeHours(42, 3.5)
        assertTrue(afterRestart.pendingLibrary().isEmpty())
        assertTrue(afterRestart.pendingHours().isEmpty())
    }

    @Test
    fun deleteIsDurableAndAccountScoped() {
        val original = LibraryItem(5, "playing", null, null, false, "2026-12-01")
        val accountA = OfflineStore(root, "account-a")
        accountA.saveSnapshot(listOf(original), emptyList(), emptyMap())
        accountA.enqueueDelete(5, 300L)

        val restoredA = OfflineStore(root, "account-a")
        assertTrue(applyPendingLibraryChanges(restoredA.load().library, restoredA.pendingLibrary()).isEmpty())

        val accountB = OfflineStore(root, "account-b")
        assertTrue(accountB.load().library.isEmpty())
        assertTrue(accountB.pendingLibrary().isEmpty())
    }

    @Test
    fun updateAfterDeleteReplacesTheDelete() {
        val store = OfflineStore(root, "account-a")
        store.enqueueDelete(7, 100L)
        store.enqueueUpdate(7, JSONObject().put("status", "backlog"), 200L)
        val pending = store.pendingLibrary()
        assertEquals(1, pending.size)
        assertTrue(!pending.single().deleted)
        assertEquals("backlog", pending.single().fields.getString("status"))
    }
}

class ApiContractTest {
    private lateinit var server: MockWebServer
    private lateinit var api: Api
    private var previousAccess: String? = null
    private var previousRefresh: String? = null

    @Before
    fun setUp() {
        previousAccess = Store.access
        previousRefresh = Store.refresh
        Store.access = "offline-contract-test-token"
        Store.refresh = null
        server = MockWebServer()
        server.start()
        api = Api(server.url("/").toString().removeSuffix("/"))
    }

    @After
    fun tearDown() {
        server.shutdown()
        Store.access = previousAccess
        Store.refresh = previousRefresh
    }

    @Test
    fun libraryReadAndUpdateUseTheSharedApiContract() = runBlocking {
        server.enqueue(
            MockResponse().setBody(
                """{"items":[{"gameId":42,"status":"completed","rating":10,"note":"Finished","favorite":true,"updatedAt":"2026-12-01T10:00:00Z","completedOn":["PlayStation"]}]}"""
            )
        )
        val items = api.library()
        val get = server.takeRequest()
        assertEquals("GET", get.method)
        assertEquals("/v1/library", get.path)
        assertEquals("Bearer offline-contract-test-token", get.getHeader("Authorization"))
        assertEquals("completed", items.single().status)
        assertEquals(listOf("PlayStation"), items.single().completedOn)

        server.enqueue(
            MockResponse().setBody(
                """{"status":"playing","rating":9,"note":"Offline edit","favorite":true,"completedOn":[]}"""
            )
        )
        val updated = api.updateLibrary(42, JSONObject().put("status", "playing").put("rating", 9).put("note", "Offline edit"))
        val put = server.takeRequest()
        assertEquals("PUT", put.method)
        assertEquals("/v1/library/42", put.path)
        val body = JSONObject(put.body.readUtf8())
        assertEquals("playing", body.getString("status"))
        assertEquals(9, body.getInt("rating"))
        assertEquals("Offline edit", body.getString("note"))
        assertEquals("playing", updated.status)
        assertEquals(emptyList<String>(), updated.completedOn)
    }

    @Test
    fun deleteAndPlaytimeMethodsKeepTheirCanonicalRoutes() = runBlocking {
        server.enqueue(MockResponse().setBody("""{}"""))
        api.removeFromLibrary(42)
        val delete = server.takeRequest()
        assertEquals("DELETE", delete.method)
        assertEquals("/v1/library/42", delete.path)

        server.enqueue(MockResponse().setBody("""{"seconds":12600}"""))
        assertEquals(12600L, api.setPlaytimeTotal(42, 3.5))
        val playtime = server.takeRequest()
        assertEquals("PUT", playtime.method)
        assertEquals("/v1/me/playtime/42/total", playtime.path)
        assertEquals(3.5, JSONObject(playtime.body.readUtf8()).getDouble("hours"), 0.0001)
    }
}
