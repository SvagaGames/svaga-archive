package com.svaga.archive

import android.content.Context
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.assertThrows
import java.io.File
import java.io.IOException
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class OfflineStoreTest {
    private fun store(): OfflineStore {
        val context = RuntimeEnvironment.getApplication() as Context
        return OfflineStore(context).also { it.clear() }
    }

    @org.junit.Test
    fun libraryGameCardsAndPlaytimeSurviveStoreRecreation() {
        val first = store()
        val library = LibraryItem(42, "playing", 8, "local note", true, "2026-12-12T10:00:00Z")
        val game = Game(
            42, "Cached game", "Description", "2001-01-01", 80, null,
            listOf("Action"), listOf("PC"), emptyList(), listOf("Studio"), platformIds = listOf(6),
        )
        first.saveLibrary(listOf(library))
        first.saveGames(listOf(game))
        first.savePlaytime(mapOf(42 to 7200L), 7200L)

        val restored = OfflineStore(RuntimeEnvironment.getApplication())
        assertEquals(listOf(library), restored.loadLibrary())
        assertEquals(listOf(game), restored.loadGames())
        assertEquals(7200L, restored.loadPlaytime()[42])
        assertEquals(7200L, restored.playtimeTotal())
    }

    @org.junit.Test
    fun successiveEditsArePersistedAsOneQueueEntry() {
        val first = store()
        first.enqueue(7, JSONObject().put("status", "playing"), 10)
        first.enqueue(7, JSONObject().put("note", "write this later"), 20)
        first.enqueue(7, JSONObject().put("favorite", true), 30)

        val restored = OfflineStore(RuntimeEnvironment.getApplication()).pending()
        assertEquals(1, restored.size)
        assertEquals("playing", restored.single().fields.optString("status"))
        assertEquals("write this later", restored.single().fields.optString("note"))
        assertTrue(restored.single().fields.optBoolean("favorite"))
        assertEquals(30L, restored.single().at)
    }

    @org.junit.Test
    fun pendingHoursPersistIndependentlyFromLibraryChanges() {
        val first = store()
        first.enqueue(9, JSONObject().put("status", "completed"), 10)
        first.setPendingHours(mapOf(9 to 3.5))

        val restored = OfflineStore(RuntimeEnvironment.getApplication())
        assertEquals("completed", restored.pending().single().fields.optString("status"))
        assertEquals(3.5, restored.pendingHours()[9] ?: 0.0, 0.0001)
    }

    @org.junit.Test
    fun gameCacheWriteFailureIsReportedInsteadOfSilentlyDroppingOfflineData() {
        val context = RuntimeEnvironment.getApplication()
        val blocker = File(context.cacheDir, "offline-cache-parent-is-a-file")
        blocker.writeText("not a directory")
        val store = OfflineStore(context, File(blocker, "offline_games.json"))
        val game = Game(1, "Must persist", null, null, null, null, emptyList(), emptyList(), emptyList(), emptyList())

        assertThrows(IOException::class.java) { store.saveGames(listOf(game)) }
    }

    @org.junit.Test
    fun overlayAppliesFieldsAndCanClearAnEntry() {
        val base = LibraryItem(18, "playing", 7, "note", true, "old")
        val updated = base.withEdit(JSONObject().put("rating", 9))
        assertEquals("playing", updated.status)
        assertEquals(9, updated.rating)
        assertEquals("note", updated.note)
        assertTrue(updated.favorite)

        val cleared = updated.withEdit(JSONObject()
            .put("status", JSONObject.NULL)
            .put("rating", JSONObject.NULL)
            .put("note", JSONObject.NULL)
            .put("favorite", false))
        assertFalse(cleared.status != null || cleared.rating != null || cleared.note != null || cleared.favorite)
    }
}
