package com.svaga.archive

import org.json.JSONObject

/**
 * Narrow server contract used by the local-library synchronizer.
 * Keeping this separate from ApiClient lets the synchronization policy be tested
 * without making network requests or changing the shared REST contract.
 */
interface LibraryApi {
    suspend fun library(): List<LibraryItem>
    suspend fun updateLibrary(gameId: Int, fields: JSONObject): LibraryItem
    suspend fun setPlaytimeTotal(gameId: Int, hours: Double): Long
}
