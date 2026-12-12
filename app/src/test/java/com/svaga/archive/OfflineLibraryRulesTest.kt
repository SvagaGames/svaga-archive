package com.svaga.archive

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class OfflineLibraryRulesTest {
    @Test
    fun partialOfflineEditPreservesUntouchedProgress() {
        val original = LibraryItem(
            gameId = 81,
            status = "completed",
            rating = 10,
            note = "First playthrough",
            favorite = true,
            updatedAt = "2026-12-01T12:00:00Z",
            completedOn = listOf("PlayStation", "PC"),
        )

        val updated = original.withEdit(JSONObject().put("note", "Edited without internet"))

        assertEquals("completed", updated.status)
        assertEquals(10, updated.rating)
        assertEquals("Edited without internet", updated.note)
        assertTrue(updated.favorite)
        assertEquals(listOf("PlayStation", "PC"), updated.completedOn)
    }

    @Test
    fun leavingCompletedStatusClearsCompletionPlatforms() {
        val original = LibraryItem(
            gameId = 82,
            status = "completed",
            rating = null,
            note = null,
            favorite = false,
            updatedAt = "2026-12-01T12:00:00Z",
            completedOn = listOf("PlayStation"),
        )

        val updated = original.withEdit(JSONObject().put("status", "playing"))

        assertEquals("playing", updated.status)
        assertTrue(updated.completedOn.isEmpty())
    }

    @Test
    fun clearingEveryLibraryFieldRemovesTheEntryInTheUiReducer() {
        val original = LibraryItem(83, "backlog", null, null, false, "2026-12-01")
        val updated = original.withEdit(
            JSONObject()
                .put("status", JSONObject.NULL)
                .put("rating", JSONObject.NULL)
                .put("note", JSONObject.NULL)
                .put("favorite", false)
        )
        assertNull(updated.status)
        assertNull(updated.rating)
        assertNull(updated.note)
        assertTrue(!updated.favorite)
    }
}
