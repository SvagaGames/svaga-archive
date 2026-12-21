package com.svaga.archive

data class StorageFile(
    val storageId: String,
    val title: String,
    val language: String,
    val region: String,
    val format: String,
    val size: Long,
    val sha256: String,
    val fileCount: Int,
    val multipart: Boolean,
    val downloadEnabled: Boolean,
    val catalogGameId: Int = 0,
    val catalogPlatformId: Int = 0,
    val platform: String = "",
)

data class StorageAvailability(
    val available: Boolean = false,
    val files: List<StorageFile> = emptyList(),
)
