package com.svaga.archive

/** User-owned library entry returned by the shared Svaga API. */
data class LibraryItem(
    val gameId: Int,
    val status: String?,
    val rating: Int?,
    val note: String?,
    val favorite: Boolean,
    val updatedAt: String,
    /** Platforms the game was completed on (a game may be finished on several). */
    val completedOn: List<String> = emptyList(),
    val plannedOn: List<String> = emptyList(),
    val revision: String? = null,
)
