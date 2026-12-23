package com.svaga.archive

import org.json.JSONArray
import org.json.JSONObject

/** Pure JSON adapters for catalog and personal-library models. */
fun parseGame(o: JSONObject): Game = Game(
    id = o.getInt("id"),
    name = o.optString("name"),
    summary = o.str("summary"),
    releaseDate = o.str("releaseDate"),
    rating = o.intOrNull("rating"),
    cover = o.str("cover"),
    genres = o.optJSONArray("genres")?.strings() ?: emptyList(),
    platforms = o.optJSONArray("platforms")?.strings() ?: emptyList(),
    screenshots = o.optJSONArray("screenshots")?.strings() ?: emptyList(),
    developers = o.optJSONArray("developers")?.strings() ?: emptyList(),
    languages = o.optJSONObject("languages")?.let { l ->
        GameLanguages(
            audio = l.optJSONArray("audio")?.strings() ?: emptyList(),
            subtitles = l.optJSONArray("subtitles")?.strings() ?: emptyList(),
            ui = l.optJSONArray("interface")?.strings() ?: emptyList(),
        )
    },
    platformIds = o.optJSONArray("platformIds")?.ints() ?: emptyList(),
    custom = o.optBoolean("custom", false),
    variantIds = o.optJSONArray("variantIds")?.ints() ?: emptyList(),
    addedBy = o.str("addedBy"),
    stores = (o.optJSONArray("stores") ?: JSONArray()).objects().mapNotNull {
        val u = it.optString("url")
        if (u.startsWith("http")) StoreLink(it.optString("store"), u, it.optBoolean("search")) else null
    },
    videos = (o.optJSONArray("videos") ?: JSONArray()).objects().map { GameVideo(it.optString("id"), it.optString("name")) }
        .filter { it.id.isNotBlank() },
)

fun gameToJson(g: Game): JSONObject = JSONObject()
    .put("id", g.id)
    .put("name", g.name)
    .put("summary", g.summary ?: JSONObject.NULL)
    .put("releaseDate", g.releaseDate ?: JSONObject.NULL)
    .put("rating", g.rating ?: JSONObject.NULL)
    .put("cover", g.cover ?: JSONObject.NULL)
    .put("genres", JSONArray(g.genres))
    .put("platforms", JSONArray(g.platforms))
    .put("platformIds", JSONArray(g.platformIds))
    .put("developers", JSONArray(g.developers))
    .put("custom", g.custom)
    .put("variantIds", JSONArray(g.variantIds))

fun parseLibraryItem(o: JSONObject): LibraryItem = LibraryItem(
    gameId = o.getInt("gameId"),
    status = o.str("status"),
    rating = o.intOrNull("rating"),
    note = o.str("note"),
    favorite = o.optBoolean("favorite", false),
    updatedAt = o.str("updatedAt") ?: "",
    completedOn = o.completedOnOf(),
    plannedOn = o.plannedOnOf(),
    revision = o.str("revision"),
)

fun libraryItemToJson(i: LibraryItem): JSONObject = JSONObject()
    .put("gameId", i.gameId)
    .put("status", i.status ?: JSONObject.NULL)
    .put("rating", i.rating ?: JSONObject.NULL)
    .put("note", i.note ?: JSONObject.NULL)
    .put("favorite", i.favorite)
    .put("updatedAt", i.updatedAt)
    .put("completedOnList", org.json.JSONArray(i.completedOn))
    .put("plannedOn", org.json.JSONArray(i.plannedOn))
    .put("revision", i.revision ?: JSONObject.NULL)

/** Parses the standard catalog envelope without requiring the network API facade. */
internal fun parseGames(o: JSONObject): List<Game> {
    val arr = o.optJSONArray("items") ?: return emptyList()
    return (0 until arr.length()).map { parseGame(arr.getJSONObject(it)) }
}
