package com.svaga.archive

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.io.IOException
import kotlinx.coroutines.runBlocking

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class LibrarySyncRepositoryTest {
    private class FakeLibraryApi : LibraryApi {
        var serverLibrary: List<LibraryItem> = emptyList()
        val updatedIds = mutableListOf<Int>()
        val playtimeUpdates = mutableListOf<Pair<Int, Double>>()
        var updateFailure: ((Int) -> Exception?)? = null
        var playtimeFailure: Exception? = null
        var conditional = false
        val revisions = mutableListOf<String?>()
        private var nextRevision = 0
        override suspend fun libraryState() = LibraryEnvelope(serverLibrary, conditional)
        override suspend fun updateLibraryConditional(gameId: Int, fields: JSONObject, revision: String?): LibraryItem {
            revisions += revision
            val current = serverLibrary.firstOrNull { it.gameId == gameId }
            if (conditional && revision != null && revision != (current?.revision ?: "missing"))
                throw ApiException("library_conflict", 409)
            if (!conditional) return updateLibrary(gameId, fields)
            val changed = (current ?: LibraryItem(gameId, null, null, null, false, "")).withEdit(fields)
                .copy(revision = (++nextRevision).toString(16).padStart(32, '0'))
            serverLibrary = serverLibrary.filterNot { it.gameId == gameId } + changed
            return changed
        }

        override suspend fun library(): List<LibraryItem> = serverLibrary

        override suspend fun updateLibrary(gameId: Int, fields: JSONObject): LibraryItem {
            updatedIds += gameId
            updateFailure?.invoke(gameId)?.let { throw it }
            return LibraryItem(
                gameId = gameId,
                status = fields.optString("status").takeIf { fields.has("status") },
                rating = fields.optInt("rating").takeIf { fields.has("rating") },
                note = fields.optString("note").takeIf { fields.has("note") },
                favorite = fields.optBoolean("favorite", false),
                updatedAt = "server-acknowledged",
            )
        }

        override suspend fun setPlaytimeTotal(gameId: Int, hours: Double): Long {
            playtimeUpdates += gameId to hours
            playtimeFailure?.let { throw it }
            return (hours * 3600).toLong()
        }
    }

    private fun store(): OfflineStore =
        OfflineStore(RuntimeEnvironment.getApplication()).also { it.clear() }

    @Test
    fun serverSnapshotIsSavedBeforePendingEditsAreOverlaid() = runBlocking {
        val store = store()
        val api = FakeLibraryApi()
        val serverItem = LibraryItem(5, "backlog", 6, "server note", false, "server-time")
        api.serverLibrary = listOf(serverItem)
        store.enqueue(5, JSONObject().put("status", "completed").put("note", "offline note"), 100L)

        val result = LibrarySyncRepository(api, store).loadLibrary()

        assertEquals(serverItem, store.loadLibrary().single())
        assertEquals("completed", result.getValue(5).status)
        assertEquals("offline note", result.getValue(5).note)
        assertEquals(1, store.pending().size)
    }

    @Test
    fun acknowledgedEntriesAreSnapshottedWhenLaterMutationHitsNetworkFailure() = runBlocking {
        val store = store()
        val api = FakeLibraryApi()
        store.saveLibrary(emptyList())
        store.setPendingHours(mapOf(99 to 1.5))
        store.enqueue(1, JSONObject().put("status", "completed"), 10L)
        store.enqueue(2, JSONObject().put("status", "playing"), 20L)
        api.updateFailure = { gameId -> if (gameId == 2) IOException("offline") else null }

        val result = LibrarySyncRepository(api, store).flushPending(emptyMap(), wasOffline = false)

        assertTrue(result.offline)
        assertTrue(result.sentAny)
        assertTrue(result.playtimeChanged)
        assertEquals(listOf(1, 2), api.updatedIds)
        assertEquals(listOf(99 to 1.5), api.playtimeUpdates)
        assertEquals(1, result.pendingCount)
        assertEquals(listOf(2), store.pending().map { it.gameId })
        assertEquals("completed", store.loadLibrary().single().status)
        assertTrue(store.pendingHours().isEmpty())
    }

    @Test
    fun authorizationFailureRetainsTheUnacknowledgedMutation() = runBlocking {
        val store = store()
        val api = FakeLibraryApi()
        store.enqueue(7, JSONObject().put("favorite", true), 70L)
        api.updateFailure = { ApiException("unauthorized", 401) }

        val result = LibrarySyncRepository(api, store).flushPending(emptyMap(), wasOffline = false)

        assertEquals(401, result.blockedByError?.http)
        assertEquals(1, result.pendingCount)
        assertEquals(1, store.pending().size)
        assertFalse(result.sentAny)
        assertNotNull(result.blockedByError)
    }

    @Test
    fun permanentClientRejectionDoesNotBlockLaterQueueEntries() = runBlocking {
        val store = store()
        val api = FakeLibraryApi()
        store.enqueue(7, JSONObject().put("favorite", true), 70L)
        store.enqueue(8, JSONObject().put("status", "playing"), 80L)
        api.updateFailure = { gameId -> if (gameId == 7) ApiException("invalid_field", 422) else null }

        val result = LibrarySyncRepository(api, store).flushPending(emptyMap(), wasOffline = false)

        assertEquals(listOf(7, 8), api.updatedIds)
        assertTrue(store.pending().isEmpty())
        assertEquals(0, result.pendingCount)
        assertTrue(result.sentAny)
        assertEquals("playing", result.library.getValue(8).status)
    }

    @Test
    fun protectedEditSurvivesRestartAndCanKeepServerVersion() = runBlocking {
        val store = store()
        val api = FakeLibraryApi()
        api.conditional = true
        val a = "a".repeat(32)
        val b = "b".repeat(32)
        api.serverLibrary = listOf(LibraryItem(5, "playing", 3, null, false, "", revision = a))
        val initial = LibrarySyncRepository(api, store).loadLibrary()
        store.enqueue(5, JSONObject().put("rating", 9), 100L)
        api.serverLibrary = listOf(api.serverLibrary.single().copy(rating = 8, revision = b))
        val restarted = OfflineStore(RuntimeEnvironment.getApplication())
        val repo = LibrarySyncRepository(api, restarted)
        val result = repo.flushPending(initial, false)
        val conflict = requireNotNull(result.conflict)
        assertEquals(a, restarted.pending().single().baseRevision)
        assertEquals(8, conflict.server?.rating)
        assertEquals(9, result.library.getValue(5).rating)
        assertEquals(8, repo.resolveConflict(conflict, false)?.get(5)?.rating)
        assertTrue(restarted.pending().isEmpty())
        assertEquals(listOf(a), api.revisions)
    }

    @Test
    fun protectedEditWaitsWhenOldServerDoesNotAdvertiseCapability() = runBlocking {
        val store = store()
        val api = FakeLibraryApi()
        api.conditional = true
        val a = "a".repeat(32)
        api.serverLibrary = listOf(LibraryItem(5, "playing", 3, null, false, "", revision = a))
        val repo = LibrarySyncRepository(api, store)
        val initial = repo.loadLibrary()
        store.enqueue(5, JSONObject().put("rating", 9), 100L)
        api.conditional = false
        val blocked = repo.flushPending(initial, false)
        assertEquals("conditional_writes_unavailable", blocked.blockedByError?.code)
        assertTrue(api.revisions.isEmpty())
        assertEquals(a, store.pending().single().baseRevision)
        api.conditional = true
        assertEquals(0, repo.flushPending(initial, false).pendingCount)
        assertEquals(9, api.serverLibrary.single().rating)
    }

    @Test
    fun applyingLocalChangeUsesReviewedRevisionAndConflictsAgainIfServerChanged() = runBlocking {
        val store = store()
        val api = FakeLibraryApi()
        api.conditional = true
        val a = "a".repeat(32)
        val b = "b".repeat(32)
        val c = "c".repeat(32)
        api.serverLibrary = listOf(LibraryItem(5, "playing", 3, null, false, "", revision = a))
        val repo = LibrarySyncRepository(api, store)
        val initial = repo.loadLibrary()
        store.enqueue(5, JSONObject().put("rating", 9), 100L)
        api.serverLibrary = listOf(api.serverLibrary.single().copy(rating = 8, revision = b))
        val first = requireNotNull(repo.flushPending(initial, false).conflict)
        api.serverLibrary = listOf(api.serverLibrary.single().copy(rating = 6, revision = c))
        val resolved = requireNotNull(repo.resolveConflict(first, true))
        val second = requireNotNull(repo.flushPending(resolved, false).conflict)
        assertEquals(b, second.edit.baseRevision)
        assertEquals(6, second.server?.rating)
        assertEquals(listOf(a, b), api.revisions)
        val retry = requireNotNull(repo.resolveConflict(second, true))
        assertEquals(0, repo.flushPending(retry, false).pendingCount)
        assertEquals(9, api.serverLibrary.single().rating)
        assertEquals(listOf(a, b, c), api.revisions)
    }
}
