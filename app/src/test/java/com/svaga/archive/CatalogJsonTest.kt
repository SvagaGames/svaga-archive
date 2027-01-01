package com.svaga.archive

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class CatalogJsonTest {

    @Test
    fun catalogEnvelopeParserHandlesMissingAndPresentItems() {
        assertTrue(parseGames(JSONObject()).isEmpty())
        val envelope = JSONObject().put("items", org.json.JSONArray()
            .put(JSONObject().put("id", 1).put("name", "First"))
            .put(JSONObject().put("id", 2).put("name", "Second")))
        assertEquals(listOf(1, 2), parseGames(envelope).map { it.id })
    }

    @Test
    fun gameParserReadsCatalogFieldsAndSerializerPreservesSupportedCacheFields() {
        val source = JSONObject()
            .put("id", 42)
            .put("name", "Test game")
            .put("summary", "A test description")
            .put("releaseDate", "2001-05-17")
            .put("rating", 87)
            .put("cover", "https://example.test/cover.jpg")
            .put("genres", org.json.JSONArray(listOf("Action", "Adventure")))
            .put("platforms", org.json.JSONArray(listOf("PlayStation 2")))
            .put("screenshots", org.json.JSONArray(listOf("https://example.test/shot.jpg")))
            .put("developers", org.json.JSONArray(listOf("Studio")))
            .put("platformIds", org.json.JSONArray(listOf(8, 9)))
            .put("variantIds", org.json.JSONArray(listOf(100, 101)))
            .put("custom", true)
            .put("languages", JSONObject()
                .put("audio", org.json.JSONArray(listOf("English")))
                .put("subtitles", org.json.JSONArray(listOf("Russian")))
                .put("interface", org.json.JSONArray(listOf("English", "Russian"))))
            .put("addedBy", "creator")
            .put("stores", org.json.JSONArray().put(JSONObject()
                .put("store", "Store")
                .put("url", "https://example.test/game")
                .put("search", false)))
            .put("videos", org.json.JSONArray().put(JSONObject()
                .put("id", "video123").put("name", "Trailer")))

        val parsed = parseGame(source)
        assertEquals(42, parsed.id)
        assertEquals("Test game", parsed.name)
        assertEquals(listOf("Action", "Adventure"), parsed.genres)
        assertEquals(listOf("PlayStation 2"), parsed.platforms)
        assertEquals(listOf("https://example.test/shot.jpg"), parsed.screenshots)
        assertEquals(GameLanguages(listOf("English"), listOf("Russian"), listOf("English", "Russian")), parsed.languages)
        assertEquals(listOf(8, 9), parsed.platformIds)
        assertEquals(listOf(100, 101), parsed.variantIds)
        assertTrue(parsed.custom)
        assertEquals("creator", parsed.addedBy)
        assertEquals(1, parsed.stores.size)
        assertEquals(listOf(GameVideo("video123", "Trailer")), parsed.videos)

        val cached = parseGame(gameToJson(parsed))
        assertEquals(parsed.id, cached.id)
        assertEquals(parsed.name, cached.name)
        assertEquals(parsed.summary, cached.summary)
        assertEquals(parsed.releaseDate, cached.releaseDate)
        assertEquals(parsed.rating, cached.rating)
        assertEquals(parsed.cover, cached.cover)
        assertEquals(parsed.genres, cached.genres)
        assertEquals(parsed.platforms, cached.platforms)
        assertEquals(parsed.developers, cached.developers)
        assertEquals(parsed.platformIds, cached.platformIds)
        assertEquals(parsed.variantIds, cached.variantIds)
        assertEquals(parsed.custom, cached.custom)
    }

    @Test
    fun libraryItemRoundTripsAndSupportsLegacyCompletedOnString() {
        val original = LibraryItem(
            gameId = 77,
            status = "completed",
            rating = 9,
            note = "Finished twice",
            favorite = true,
            updatedAt = "2026-12-12T10:00:00Z",
            completedOn = listOf("PlayStation 2", "PC"),
            plannedOn = listOf("PlayStation 3", "PC"),
        )
        val restored = parseLibraryItem(libraryItemToJson(original))
        assertEquals(original, restored)

        val legacy = parseLibraryItem(JSONObject()
            .put("gameId", 78)
            .put("status", "completed")
            .put("completedOn", "PlayStation 2\nPC"))
        assertEquals(listOf("PlayStation 2", "PC"), legacy.completedOn)
        assertFalse(legacy.favorite)
        assertTrue(legacy.plannedOn.isEmpty())
    }
}
