package com.svaga.archive.desktop

import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class LibraryRepositoryTest {
    private class FakeApi : LibraryApi {
        val serverLibrary = linkedMapOf<Int, LibraryItem>()
        val serverHours = linkedMapOf<Int, Double>()
        var online = true
        var beforeUpdate: () -> Unit = {}
        var conditional = false
        val revisions = mutableListOf<String?>()
        private var nextRevision = 0
        override suspend fun libraryState() = DesktopLibraryEnvelope(library(), conditional)
        override suspend fun updateLibraryConditional(gameId: Int, fields: JSONObject, revision: String?): LibraryItem {
            requireOnline()
            revisions.add(revision)
            if (conditional && revision != null && revision != (serverLibrary[gameId]?.revision ?: "missing"))
                throw ApiException("library_conflict", 409)
            val changed = updateLibrary(gameId, fields)
            if (!conditional) return changed
            val revised = changed.copy(revision = (++nextRevision).toString(16).padStart(32, '0'))
            serverLibrary[gameId] = revised
            return revised
        }
        override suspend fun removeLibraryConditional(gameId: Int, revision: String?) {
            requireOnline()
            revisions.add(revision)
            if (conditional && revision != null && revision != (serverLibrary[gameId]?.revision ?: "missing"))
                throw ApiException("library_conflict", 409)
            removeFromLibrary(gameId)
        }

        private fun requireOnline() {
            if (!online) throw ApiException("network", 0)
        }

        override suspend fun library(): List<LibraryItem> {
            requireOnline()
            return serverLibrary.values.toList()
        }

        override suspend fun updateLibrary(gameId: Int, fields: JSONObject): LibraryItem {
            requireOnline()
            beforeUpdate()
            val changed = applyLibraryEdit(serverLibrary[gameId], gameId, fields)
            if (changed == null) {
                serverLibrary.remove(gameId)
                return LibraryItem(gameId, null, null, null, false, "deleted")
            }
            serverLibrary[gameId] = changed
            return changed
        }

        override suspend fun removeFromLibrary(gameId: Int) {
            requireOnline()
            serverLibrary.remove(gameId)
        }

        override suspend fun playtime(): Map<Int, Long> {
            requireOnline()
            return serverHours.mapValues { (_, hours) -> (hours * 3600).toLong() }
        }

        override suspend fun setPlaytimeTotal(gameId: Int, hours: Double): Long {
            requireOnline()
            if (hours > 0) serverHours[gameId] = hours else serverHours.remove(gameId)
            return (hours * 3600).toLong()
        }

        override suspend fun gamesByIds(ids: List<Int>): List<Game> = emptyList()
    }

    private data class Fixture(
        val api: FakeApi,
        val directory: java.io.File,
        val store: OfflineStore,
        val repository: LibraryRepository,
    )

    private fun fixture(): Fixture {
        val directory = Files.createTempDirectory("svaga-library-repo").toFile()
        val api = FakeApi()
        val store = OfflineStore(directory) { "user-1" }
        return Fixture(api, directory, store, LibraryRepository(api, store))
    }

    @Test
    fun offlineLibraryEditSurvivesRestartAndSynchronizesWhenOnline() = runBlocking {
        val f = fixture()
        val game = Game(10, "Local game", null, null, null, null, emptyList(), emptyList(), emptyList(), emptyList(), emptyList())
        f.api.serverLibrary[10] = LibraryItem(10, "backlog", null, null, false, "server")

        f.api.online = false
        val write = f.repository.update(
            10, JSONObject().put("status", "playing").put("rating", 9),
            f.api.serverLibrary, mapOf(10 to game), emptyMap(),
        )
        assertTrue(write.queued)
        assertEquals(1, write.pendingCount)
        assertEquals("playing", write.item?.status)

        val restartedStore = OfflineStore(f.directory) { "user-1" }
        val restartedRepository = LibraryRepository(f.api, restartedStore)
        val cached = restartedRepository.cached()
        assertEquals("playing", cached?.library?.get(10)?.status)
        assertEquals(9, cached?.library?.get(10)?.rating)
        assertEquals(1, cached?.pendingCount)

        f.api.online = true
        val synchronized = restartedRepository.sync(cached?.games.orEmpty())
        assertEquals("playing", f.api.serverLibrary[10]?.status)
        assertEquals(9, f.api.serverLibrary[10]?.rating)
        assertEquals("playing", synchronized.library[10]?.status)
        assertEquals(0, synchronized.pendingCount)
    }

    @Test
    fun offlinePlaytimeIsPersistedAndReplayed() = runBlocking {
        val f = fixture()
        f.api.online = false
        val write = f.repository.setHours(21, 3.5, emptyMap(), emptyMap(), emptyMap())
        assertTrue(write.queued)
        assertEquals(1, write.pendingCount)
        assertEquals(12600L, f.store.load().playtime[21])

        f.api.online = true
        val result = f.repository.sync(emptyMap())
        assertEquals(3.5, f.api.serverHours[21])
        assertEquals(0, result.pendingCount)
        assertFalse(f.store.pending().any { it.kind == "hours" })
    }

    @Test
    fun removalIsVisibleOfflineAndAppliedOnNextSync() = runBlocking {
        val f = fixture()
        f.api.serverLibrary[32] = LibraryItem(32, "completed", 10, null, false, "server")
        f.api.online = false
        val result = f.repository.remove(32, f.api.serverLibrary, emptyMap(), emptyMap())
        assertTrue(result.queued)
        assertEquals(1, result.pendingCount)

        val restarted = LibraryRepository(f.api, OfflineStore(f.directory) { "user-1" })
        assertNull(restarted.cached()?.library?.get(32))

        f.api.online = true
        val synced = restarted.sync(emptyMap())
        assertNull(f.api.serverLibrary[32])
        assertNull(synced.library[32])
        assertEquals(0, synced.pendingCount)
    }

    @Test
    fun conflictingDesktopEditSurvivesRestartAndCanKeepServer() = runBlocking {
        val f = fixture()
        val a = "a".repeat(32)
        f.api.conditional = true
        f.api.serverLibrary[10] = LibraryItem(10, "playing", 3, null, false, "", a)
        val initial = f.repository.sync(emptyMap())
        f.api.serverLibrary[10] = f.api.serverLibrary.getValue(10).copy(rating = 8, revision = "b".repeat(32))
        assertTrue(f.repository.update(10, JSONObject().put("rating", 9), initial.library, emptyMap(), emptyMap()).queued)
        val restarted = LibraryRepository(f.api, OfflineStore(f.directory) { "user-1" })
        val result = restarted.sync(emptyMap())
        val conflict = requireNotNull(result.conflict)
        assertEquals(a, conflict.edit.baseRevision)
        assertEquals(8, conflict.server?.rating)
        assertEquals(9, result.library[10]?.rating)
        assertTrue(restarted.resolveConflict(conflict, false))
        assertEquals(8, restarted.sync(emptyMap()).library[10]?.rating)
        assertTrue(f.store.pending().isEmpty())
    }

    @Test
    fun protectedDesktopRemovalWaitsWhenCapabilityIsUnavailable() = runBlocking {
        val f = fixture()
        f.api.conditional = true
        f.api.serverLibrary[10] = LibraryItem(10, "playing", 3, null, false, "", "a".repeat(32))
        val initial = f.repository.sync(emptyMap())
        f.api.conditional = false
        assertTrue(f.repository.remove(10, initial.library, emptyMap(), emptyMap()).queued)
        assertTrue(f.api.revisions.isEmpty())
        assertEquals("a".repeat(32), f.store.pending().single().baseRevision)
        f.api.conditional = true
        assertNull(f.repository.sync(emptyMap()).library[10])
        assertTrue(f.store.pending().isEmpty())
    }

    @Test
    fun accountSwitchDuringReplayKeepsOldQueueAndDoesNotTouchOtherAccount() = runBlocking {
        val dir = Files.createTempDirectory("svaga-switch").toFile()
        val a = OfflineStore(dir) { "a" }
        val b = OfflineStore(dir) { "b" }
        var active = true
        val fake = FakeApi()
        fake.beforeUpdate = { active = false }
        a.enqueueUpdate(1, JSONObject().put("rating", 9))
        b.enqueueHours(2, 3.0)
        val repo = LibraryRepository(fake, a) { active }
        kotlin.test.assertFailsWith<ApiException> { repo.sync(emptyMap()) }
        assertEquals(1, a.pending().single().gameId)
        assertEquals(2, b.pending().single().gameId)
    }
}
