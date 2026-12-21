package com.svaga.archive

import android.content.Context
import android.net.Uri
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

object StorageFileSaver {

    suspend fun save(
        context: Context,
        source: File,
        destination: Uri,
        expected: StorageFile,
    ): Unit = withContext(Dispatchers.IO) {
        check(StorageDownloadManager.verify(source, expected))

        val resolver = context.contentResolver

        resolver.openOutputStream(destination, "wt")?.use { output ->
            source.inputStream().use { input ->
                input.copyTo(output)
            }
        } ?: error("Cannot open destination")
    }
}
