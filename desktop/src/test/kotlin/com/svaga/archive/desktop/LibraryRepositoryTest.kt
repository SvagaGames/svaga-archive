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

        private fun requireOnline() {
            if (!online) throw ApiException("network", 0)
        }

        override suspend fun library(): List<LibraryItem> {
            requireOnline()
            return serverLibrary.values.toList()
        }

        override suspend fun updateLibrary(gameId: Int, fields: JSONObject): LibraryItem {
            requireOnline()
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
}
