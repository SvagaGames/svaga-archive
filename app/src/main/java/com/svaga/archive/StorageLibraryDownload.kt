package com.svaga.archive

internal fun StorageLibraryVersion.toDownloadFile(): StorageFile {

    require(downloadEnabled)
    require(verified)

    require(
        storageId.matches(Regex("[a-z0-9-]{1,100}"))
    )

    require(
        size in 1L..StorageDownloadManager.MAX_FILE_SIZE
    )

    require(
        sha256.matches(Regex("[a-f0-9]{64}"))
    )

    val language = listOf("ru", "en", "ja")
        .firstOrNull { it in languages }
        ?: languages.firstOrNull()
        ?: "unknown"

    return StorageFile(
        storageId = storageId,
        title = title,
        language = language,
        region = regions.firstOrNull() ?: "unknown",
        format = "zip",
        size = size,
        sha256 = sha256,
        fileCount = 1,
        multipart = false,
        downloadEnabled = true,
        catalogGameId = catalogGameId ?: 0,
        catalogPlatformId = 18,
        platform = "NES",
    )
}
