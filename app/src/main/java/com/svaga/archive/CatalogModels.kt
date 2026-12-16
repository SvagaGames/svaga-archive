package com.svaga.archive

/** Catalog game model shared by API parsing, screens, search and offline cache. */
data class Game(
    val id: Int,
    val name: String,
    val summary: String?,
    val releaseDate: String?,
    val rating: Int?,
    val cover: String?,
    val genres: List<String>,
    val platforms: List<String>,
    val screenshots: List<String>,
    val developers: List<String>,
    val languages: GameLanguages? = null,
    val platformIds: List<Int> = emptyList(),
    val custom: Boolean = false,
    val variantIds: List<Int> = emptyList(),
    val addedBy: String? = null,
    val stores: List<StoreLink> = emptyList(),
    /** Trailers and gameplay videos (YouTube ids). */
    val videos: List<GameVideo> = emptyList(),
) {
    val year: Int? get() = releaseDate?.take(4)?.toIntOrNull()
}

data class GameVideo(val id: String, val name: String)
data class StoreLink(val store: String, val url: String, val search: Boolean)
data class GameLanguages(val audio: List<String>, val subtitles: List<String>, val ui: List<String>)
