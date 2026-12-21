package com.svaga.archive

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class StorageFormatTest {

    @Test
    fun bytes() {
        assertEquals("512 Б", StorageFormat.size(512))
    }

    @Test
    fun kilobytes() {
        assertTrue(
            StorageFormat.size(1024).endsWith("КиБ")
        )
    }

    @Test
    fun megabytes() {
        assertTrue(
            StorageFormat.size(1048576).endsWith("МиБ")
        )
    }

    @Test
    fun gigabytes() {
        assertTrue(
            StorageFormat.size(1073741824).endsWith("ГиБ")
        )
    }

    @Test
    fun russian() {
        assertEquals(
            "Русский",
            StorageFormat.language("ru")
        )
    }

    @Test
    fun english() {
        assertEquals(
            "Английский",
            StorageFormat.language("en")
        )
    }

    @Test
    fun japanese() {
        assertEquals(
            "Японский",
            StorageFormat.language("ja")
        )
    }

    @Test
    fun unknownLanguage() {
        assertEquals(
            "XYZ",
            StorageFormat.language("xyz")
        )
    }

    @Test
    fun invalidSize() {
        assertEquals("—", StorageFormat.size(-1))
    }
}
