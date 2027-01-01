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

    @org.junit.Test
    fun accountQueuesSurviveDetachAndCannotLeakToAnotherAccount() {
        val context = RuntimeEnvironment.getApplication()
        val scoped = OfflineStore(context, initialAccount = "")
        scoped.bindAccount("test-a")
        scoped.clear()
        scoped.enqueue(42, JSONObject().put("note", "private A"), 10)
        scoped.setPendingHours(mapOf(42 to 2.5))
        scoped.bindAccount("")
        assertTrue(scoped.pending().isEmpty())
        scoped.bindAccount("test-b")
        scoped.clear()
        assertTrue(scoped.pending().isEmpty())
        scoped.enqueue(99, JSONObject().put("rating", 8), 20)
        val restored = OfflineStore(context, initialAccount = "")
        restored.bindAccount("test-a")
        assertEquals("private A", restored.pending().single().fields.optString("note"))
        assertEquals(2.5, restored.pendingHours().getValue(42), 0.0001)
        restored.clear()
        restored.bindAccount("test-b")
        assertEquals(99, restored.pending().single().gameId)
    }

    @org.junit.Test
    fun upgradeMigratesKnownOwnerButNotUnknownLegacyQueueAtNewLogin() {
        val context = RuntimeEnvironment.getApplication()
        val legacy = store()
        legacy.enqueue(7, JSONObject().put("rating", 9), 10)
        val detached = OfflineStore(context, initialAccount = "")
        detached.bindAccount("newly-signed-in")
        detached.clear()
        assertTrue(detached.pending().isEmpty())
        assertEquals(7, legacy.pending().single().gameId)
        assertTrue(OfflineStore(context, initialAccount = "newly-signed-in").pending().isEmpty())
        assertEquals(7, legacy.pending().single().gameId)
        // Independent scenario: upgrade launches while the original account is signed in.
        legacy.clear()
        legacy.enqueue(7, JSONObject().put("rating", 9), 10)
        val owner = OfflineStore(context, initialAccount = "known-upgrade-owner")
        assertEquals(7, owner.pending().single().gameId)
        assertTrue(legacy.pending().isEmpty())
        assertTrue(OfflineStore(context, initialAccount = "different-owner").pending().isEmpty())
    }

    @org.junit.Test
    fun lateRotationAndClearCannotReplaceANewerLogin() {
        val context = RuntimeEnvironment.getApplication()
        val tokenStore = TokenStore(context)
        tokenStore.clear()
        fun response(id: String, token: String) = JSONObject().put("accessToken", token)
            .put("refreshToken", "refresh-$token").put("user", JSONObject().put("id", id))
        tokenStore.replaceSession(response("a", "first"), tokenStore.snapshot())
        val old = tokenStore.snapshot()
        val sibling = TokenStore(context)
        sibling.rotate(old, JSONObject().put("accessToken", "rotated").put("refreshToken", "rotated-refresh"))
        assertTrue(tokenStore.sameSession(old))
        sibling.replaceSession(response("a", "second"), sibling.snapshot())
        assertFalse(tokenStore.sameSession(old))
        assertFalse(tokenStore.clearIfCurrent(old))
        assertThrows(ApiException::class.java) {
            tokenStore.rotate(old, JSONObject().put("accessToken", "late").put("refreshToken", "late-refresh"))
        }
        assertEquals("second", tokenStore.access)
        tokenStore.clear()
    }

    @org.junit.Test
    fun platformPlansSurviveRecreationAndResetWithMainStatus() {
        val store = store()
        val base = LibraryItem(42, "completed", 8, "one note", false, "old",
            completedOn = listOf("PC"), plannedOn = listOf("PS3", "PC"))
        store.saveLibrary(listOf(base))
        val restored = OfflineStore(RuntimeEnvironment.getApplication()).loadLibrary().single()
        assertEquals(base, restored)
        val updated = restored.withEdit(JSONObject().put("rating", 9))
        assertEquals(base.plannedOn, updated.plannedOn)
        assertEquals(base.completedOn, updated.completedOn)
        assertTrue(updated.withEdit(JSONObject().put("status", "playing")).plannedOn.isEmpty())
        store.enqueue(42, JSONObject().put("plannedOn", org.json.JSONArray(listOf("PS3"))), 1)
        store.enqueue(42, JSONObject().put("status", "playing"), 2)
        store.enqueue(42, JSONObject().put("status", "completed"), 3)
        assertEquals(0, store.pending().single().fields.getJSONArray("plannedOn").length())
    }
}
