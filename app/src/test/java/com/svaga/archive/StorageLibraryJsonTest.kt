package com.svaga.archive

import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class StorageLibraryJsonTest {

    private fun version(): JSONObject =
        JSONObject()
            .put("storageId", "private-nes-test")
            .put("title", "Private NES game")
            .put("catalogGameId", JSONObject.NULL)
            .put("catalogPlatformId", 18)
            .put("format", "zip")
            .put("size", 32768)
            .put("sha256", "a".repeat(64))
            .put("verified", true)
            .put("downloadEnabled", true)
            .put("status", "active")

    @Test
    fun privateVersionWithoutCatalogId() {
        val parsed = StorageLibraryJson.version(version())

        assertNull(parsed.catalogGameId)
        assertTrue(parsed.downloadEnabled)
    }

    @Test
    fun invalidHashDisablesDownload() {
        val parsed = StorageLibraryJson.version(
            version().put("sha256", "invalid")
        )

        assertFalse(parsed.downloadEnabled)
    }

    @Test
    fun oversizedArchiveDisablesDownload() {
        val parsed = StorageLibraryJson.version(
            version().put("size", 21L * 1024L * 1024L)
        )

        assertFalse(parsed.downloadEnabled)
    }

    @Test
    fun unverifiedArchiveDisablesDownload() {
        val parsed = StorageLibraryJson.version(
            version().put("verified", false)
        )

        assertFalse(parsed.downloadEnabled)
    }

    @Test
    fun incorrectPlatformDisablesDownload() {
        val parsed = StorageLibraryJson.version(
            version().put("catalogPlatformId", 19)
        )

        assertFalse(parsed.downloadEnabled)
    }

    @Test
    fun incorrectFormatDisablesDownload() {
        val parsed = StorageLibraryJson.version(
            version().put("format", "exe")
        )

        assertFalse(parsed.downloadEnabled)
    }

    @Test
    fun disabledArchiveRemainsDisabled() {
        val parsed = StorageLibraryJson.version(
            version().put("downloadEnabled", false)
        )

        assertFalse(parsed.downloadEnabled)
    }
}
