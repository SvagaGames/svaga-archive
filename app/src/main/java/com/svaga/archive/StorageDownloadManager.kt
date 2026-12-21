package com.svaga.archive

import java.io.File
import java.security.MessageDigest

object StorageDownloadManager {
    const val MAX_FILE_SIZE = 20L * 1024 * 1024

    fun verify(file: File, expected: StorageFile): Boolean {
        if (!file.isFile) return false
        if (file.length() != expected.size) return false
        if (file.length() > MAX_FILE_SIZE) return false

        val digest = MessageDigest.getInstance("SHA-256")

        file.inputStream().use { input ->
            val buffer = ByteArray(65536)
            while (true) {
                val count = input.read(buffer)
                if (count < 0) break
                digest.update(buffer, 0, count)
            }
        }

        val hash = digest.digest().joinToString("") {
            "%02x".format(it.toInt() and 0xff)
        }

        return hash.equals(expected.sha256, ignoreCase = true)
    }
}
