package com.svaga.archive

import org.json.JSONObject

/**
 * Narrow server contract used by the local-library synchronizer.
 * Keeping this separate from ApiClient lets the synchronization policy be tested
 * without making network requests or changing the shared REST contract.
 */
internal fun validLibraryRevision(value: String?): Boolean = value != null && value.matches(Regex("[a-f0-9]{32}"))

data class LibraryEnvelope(val items: List<LibraryItem>, val conditionalWrites: Boolean)

interface LibraryApi {
    suspend fun library(): List<LibraryItem>
    suspend fun updateLibrary(gameId: Int, fields: JSONObject): LibraryItem
    suspend fun libraryState(): LibraryEnvelope = LibraryEnvelope(library(), false)
    suspend fun updateLibraryConditional(gameId: Int, fields: JSONObject, revision: String?): LibraryItem {
        if (revision != null) throw ApiException("conditional_writes_unavailable", 409)
        return updateLibrary(gameId, fields)
    }
    suspend fun setPlaytimeTotal(gameId: Int, hours: Double): Long
}
