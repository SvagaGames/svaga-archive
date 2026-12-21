package com.svaga.archive

import org.json.JSONArray
import org.json.JSONObject

internal object StorageLibraryJson {

    private fun strings(array: JSONArray?): List<String> {
        if (array == null) return emptyList()

        return (0 until array.length())
            .mapNotNull { array.opt(it) as? String }
            .filter { it.isNotBlank() }
            .distinct()
    }

    private fun positiveId(
        json: JSONObject,
        key: String
    ): Int? = json.optInt(key, 0)
        .takeIf { it > 0 }

    private fun optionalString(
        json: JSONObject,
        key: String
    ): String? {
        if (json.isNull(key)) return null

        return json.optString(key)
            .takeIf { it.isNotBlank() }
    }

    fun stats(json: JSONObject): StorageLibraryStats =
        StorageLibraryStats(
            totalArchives = json.optInt("totalArchives"),
            totalGroups = json.optInt("totalGroups"),
            availableArchives = json.optInt("availableArchives"),
            pendingArchives = json.optInt("pendingArchives"),
            availableGroups = json.optInt("availableGroups"),
            multipleVersionGroups =
                json.optInt("multipleVersionGroups"),
            russianGroups = json.optInt("russianGroups"),
        )

    fun game(json: JSONObject): StorageLibraryGame {
        val id = json.getString("libraryId")

        require(id.matches(Regex("[a-f0-9]{64}")))

        return StorageLibraryGame(
            libraryId = id,
            title = json.getString("title"),
            platform = json.optString("platform", "NES"),
            catalogGameId = positiveId(json, "catalogGameId"),
            versionCount = json.optInt("versionCount"),
            availableVersions = json.optInt("availableVersions"),
            preferredStorageId =
                optionalString(json, "preferredStorageId"),
            languages = strings(json.optJSONArray("languages")),
            flags = strings(json.optJSONArray("flags")),
        )
    }

    fun version(json: JSONObject): StorageLibraryVersion {
        val id = json.getString("storageId")

        require(id.matches(Regex("[a-z0-9-]{1,100}")))

        val size = json.optLong("size", -1)
        val sha = json.optString("sha256")
        val verified = json.optBoolean("verified")

        val available =
            json.optBoolean("downloadEnabled") &&
            verified &&
            size in 1L..20L * 1024L * 1024L &&
            sha.matches(Regex("[a-f0-9]{64}")) &&
            json.optString("format") == "zip" &&
            json.optInt("catalogPlatformId") == 18

        return StorageLibraryVersion(
            storageId = id,
            title = json.getString("title"),
            size = size,
            sha256 = sha,
            catalogGameId = positiveId(json, "catalogGameId"),
            languages = strings(json.optJSONArray("languages")),
            regions = strings(json.optJSONArray("regions")),
            flags = strings(json.optJSONArray("flags")),
            verified = verified,
            downloadEnabled = available,
            status = json.optString("status"),
        )
    }

    fun page(json: JSONObject): StorageLibraryPage {
        val array = json.optJSONArray("items") ?: JSONArray()

        val items = (0 until array.length()).map {
            game(array.getJSONObject(it))
        }

        return StorageLibraryPage(
            items = items,
            total = json.optInt("total"),
            hasMore = json.optBoolean("hasMore"),
            nextOffset = json.optInt("nextOffset"),
        )
    }

    fun details(json: JSONObject): StorageLibraryDetails {
        val array = json.optJSONArray("versions") ?: JSONArray()

        val versions = (0 until array.length()).map {
            version(array.getJSONObject(it))
        }

        require(
            versions.map { it.storageId }.distinct().size ==
                versions.size
        )

        return StorageLibraryDetails(
            game = game(json),
            versions = versions,
        )
    }
}
