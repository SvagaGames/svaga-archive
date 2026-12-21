package com.svaga.archive

import org.junit.Test
import org.junit.Assert.*
import java.io.File

class StorageDownloadManagerTest {

    private val expected = StorageFile(
        storageId = "test-file",
        title = "Test",
        language = "ru",
        region = "World",
        format = "zip",
        size = 3L,
        sha256 = "ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad",
        fileCount = 1,
        multipart = false,
        downloadEnabled = true
    )

    @Test
    fun validFile() {
        val file = File.createTempFile("storage-test", ".tmp")
        try {
            file.writeText("abc")
            assertTrue(StorageDownloadManager.verify(file, expected))
        } finally {
            file.delete()
        }
    }

    @Test
    fun corruptedFile() {
        val file = File.createTempFile("storage-test", ".tmp")
        try {
            file.writeText("xyz")
            assertFalse(StorageDownloadManager.verify(file, expected))
        } finally {
            file.delete()
        }
    }

    @Test
    fun wrongSize() {
        val file = File.createTempFile("storage-test", ".tmp")
        try {
            file.writeText("abcd")
            assertFalse(StorageDownloadManager.verify(file, expected))
        } finally {
            file.delete()
        }
    }

    @Test
    fun missingFile() {
        val file = File.createTempFile("storage-test", ".tmp")
        file.delete()
        assertFalse(StorageDownloadManager.verify(file, expected))
    }
}
