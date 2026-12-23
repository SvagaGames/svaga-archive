package com.svaga.archive.desktop

import org.json.JSONObject
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class OfflineStoreTest {
    private fun tempStore(user: String = "test-user"): Pair<OfflineStore, java.io.File> {
        val dir = Files.createTempDirectory("svaga-offline-test").toFile()
        return OfflineStore(dir) { user } to dir
    }

    @Test
    fun snapshotSurvivesStoreRecreation() {
        val (store, dir) = tempStore()
        val library = LibraryItem(42, "playing", 8, "local note", true, "2026-12-12T10:00:00Z")
        val game = Game(
            42, "Test game", "Description", "2001-01-01", 80, null,
            listOf("Action"), listOf("PC"), emptyList(), listOf("Studio"), listOf(6),
        )
        store.saveSnapshot(listOf(library), listOf(game), mapOf(42 to 7200L))

        val restored = OfflineStore(dir) { "test-user" }.load()
        assertTrue(restored.hasSnapshot)
        assertEquals(library, restored.library[42])
        assertEquals(game, restored.games[42])
        assertEquals(7200L, restored.playtime[42])
    }

    @Test
    fun updatesForOneGameAreCompactedWithoutLosingFields() {
        val (store, _) = tempStore()
        store.enqueueUpdate(7, JSONObject().put("status", "playing"))
        store.enqueueUpdate(7, JSONObject().put("note", "remember this"))
        store.enqueueUpdate(7, JSONObject().put("favorite", true))

        val pending = store.pending()
        assertEquals(1, pending.size)
        assertEquals("playing", pending.single().fields.optString("status"))
        assertEquals("remember this", pending.single().fields.optString("note"))
        assertTrue(pending.single().fields.optBoolean("favorite"))
    }

    @Test
    fun removeSupersedesQueuedLibraryEditsButKeepsIndependentPlaytime() {
        val (store, _) = tempStore()
        store.enqueueUpdate(9, JSONObject().put("status", "completed"))
        store.enqueueHours(9, 2.5)
        store.enqueueRemove(9)

        assertEquals(listOf("hours", "remove"), store.pending().map { it.kind })
    }

    @Test
    fun cacheFilesAreIsolatedPerAccount() {
        val dir = Files.createTempDirectory("svaga-offline-users").toFile()
        OfflineStore(dir) { "user-a" }.saveSnapshot(
            listOf(LibraryItem(1, "playing", null, null, false, "a")), emptyList(), emptyMap(),
        )
        val a = OfflineStore(dir) { "user-a" }.load()
        val b = OfflineStore(dir) { "user-b" }.load()
        assertTrue(a.hasSnapshot)
        assertFalse(b.hasSnapshot)
        assertNull(b.library[1])
    }

    @Test
    fun acknowledgingOneMutationLeavesOtherPendingChanges() {
        val (store, _) = tempStore()
        val one = store.enqueueUpdate(1, JSONObject().put("status", "playing"))
        store.enqueueUpdate(2, JSONObject().put("status", "backlog"))
        store.acknowledge(one.id)
        assertEquals(listOf(2), store.pending().map { it.gameId })
    }

    @Test
    fun editOverlayPreservesOtherFieldsAndRemovesEmptyEntries() {
        val base = LibraryItem(18, "playing", 7, "note", true, "old")
        val updated = applyLibraryEdit(base, 18, JSONObject().put("rating", 9), 1000)
        assertEquals("playing", updated?.status)
        assertEquals(9, updated?.rating)
        assertEquals("note", updated?.note)
        assertTrue(updated?.favorite == true)

        val removed = applyLibraryEdit(updated, 18, JSONObject()
            .put("status", JSONObject.NULL)
            .put("rating", JSONObject.NULL)
            .put("note", JSONObject.NULL)
            .put("favorite", false), 2000)
        assertNull(removed)
    }
}


    @Test
    fun failedDiskWriteIsReportedInsteadOfSilentlyAcknowledged() {
        val parent = Files.createTempDirectory("svaga-offline-not-directory")
        val blocker = parent.resolve("not-a-directory").toFile().apply { writeText("file") }
        val store = OfflineStore(blocker) { "user-1" }
        kotlin.test.assertFails {
            store.saveSnapshot(emptyList(), emptyList(), emptyMap())
        }
    }


@Test
fun desktopSessionRotationIsAtomicAndOldLoginCannotClearNewLogin() {
    val file = Files.createTempDirectory("svaga-session").resolve("session.json").toFile()
    val store = DesktopSessionFile(file)
    fun response(token: String) = JSONObject().put("accessToken", token).put("refreshToken", "r-$token")
        .put("user", JSONObject().put("id", "same-user"))
    store.change { it.put("lang", "en") }
    store.replace(store.snapshot(), response("first"))
    val old = store.snapshot()
    store.rotate(old, JSONObject().put("accessToken", "rotated").put("refreshToken", "r-rotated"))
    assertTrue(store.same(old))
    assertEquals("r-rotated", DesktopSessionFile(file).snapshot().refresh)
    store.replace(store.snapshot(), response("second"))
    assertFalse(store.clear(old))
    kotlin.test.assertFailsWith<ApiException> { store.rotate(old, response("late")) }
    assertEquals("second", DesktopSessionFile(file).snapshot().access)
    assertEquals("en", store.string("lang", "ru"))
}

@Test
fun corruptOfflineRecordIsPreservedInsteadOfOverwritten() {
    val dir = Files.createTempDirectory("svaga-corrupt").toFile()
    val store = OfflineStore(dir) { "user-a" }
    store.enqueueHours(1, 2.0)
    val file = dir.listFiles()!!.single()
    file.writeText("{broken")
    kotlin.test.assertFails { store.enqueueHours(2, 3.0) }
    assertEquals("{broken", file.readText())
}


@Test
fun completionPlatformsSurviveCheckpointAndResetWhenStatusChanges() {
    val dir=Files.createTempDirectory("svaga-platforms").toFile()
    val store=OfflineStore(dir){"a"}
    val base=LibraryItem(1,"completed",8,null,false,"old",completedOn=listOf("NES","SNES"))
    store.saveSnapshot(listOf(base),emptyList(),emptyMap())
    assertEquals(base,OfflineStore(dir){"a"}.load().library[1])
    val edit=store.enqueueUpdate(1,JSONObject().put("completedOn",org.json.JSONArray(listOf("PC"))))
    store.acknowledge(edit.id,base.copy(completedOn=listOf("PC")))
    assertEquals(listOf("PC"),OfflineStore(dir){"a"}.load().library[1]?.completedOn)
    assertEquals(emptyList<String>(),applyLibraryEdit(base,1,JSONObject().put("status","playing"))?.completedOn)
}

@Test
fun platformPlansSurviveCheckpointAndResetWithMainStatus() {
    val dir=Files.createTempDirectory("svaga-plans").toFile()
    val store=OfflineStore(dir){"a"}
    val base=LibraryItem(1,"completed",8,"one note",false,"old",completedOn=listOf("PC"),plannedOn=listOf("PS3","PC"))
    store.saveSnapshot(listOf(base),emptyList(),emptyMap())
    val restored=OfflineStore(dir){"a"}.load().library[1]
    assertEquals(base,restored)
    val changed=applyLibraryEdit(restored,1,JSONObject().put("rating",9))
    assertEquals(base.plannedOn,changed?.plannedOn)
    assertEquals(base.completedOn,changed?.completedOn)
    assertEquals(emptyList<String>(),applyLibraryEdit(base,1,JSONObject().put("status","playing"))?.plannedOn)
    val edit=store.enqueueUpdate(1,JSONObject().put("plannedOn",org.json.JSONArray(listOf("PS3"))))
    store.acknowledge(edit.id,base.copy(plannedOn=listOf("PS3")))
    assertEquals(listOf("PS3"),OfflineStore(dir){"a"}.load().library[1]?.plannedOn)
}
