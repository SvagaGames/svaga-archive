package com.svaga.archive

data class StorageLibraryStats(
    val totalArchives: Int = 0,
    val totalGroups: Int = 0,
    val availableArchives: Int = 0,
    val pendingArchives: Int = 0,
    val availableGroups: Int = 0,
    val multipleVersionGroups: Int = 0,
    val russianGroups: Int = 0,
)

data class StorageLibraryGame(
    val libraryId: String,
    val title: String,
    val platform: String = "NES",
    val catalogGameId: Int? = null,
    val versionCount: Int = 0,
    val availableVersions: Int = 0,
    val preferredStorageId: String? = null,
    val languages: List<String> = emptyList(),
    val flags: List<String> = emptyList(),
)

data class StorageLibraryPage(
    val items: List<StorageLibraryGame> = emptyList(),
    val total: Int = 0,
    val hasMore: Boolean = false,
    val nextOffset: Int = 0,
)

data class StorageLibraryVersion(
    val storageId: String,
    val title: String,
    val size: Long,
    val sha256: String,
    val catalogGameId: Int? = null,
    val languages: List<String> = emptyList(),
    val regions: List<String> = emptyList(),
    val flags: List<String> = emptyList(),
    val verified: Boolean = false,
    val downloadEnabled: Boolean = false,
    val status: String = "",
)

data class StorageLibraryDetails(
    val game: StorageLibraryGame,
    val versions: List<StorageLibraryVersion> = emptyList(),
)

enum class StorageLibraryFilter(
    val key: String,
    val label: String,
) {
    ALL("all", "Все"),
    AVAILABLE("available", "Доступные"),
    RUSSIAN("russian", "Русские"),
    MULTIPLE("multiple", "Версии"),
    PENDING("pending", "На проверке"),
    QUALITY_REVIEW("quality_review", "Качество"),
}
