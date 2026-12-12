package com.svaga.archive.desktop

import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.security.MessageDigest
import kotlin.math.abs

data class PendingLibraryChange(
    val gameId: Int,
    val fields: JSONObject,
    val deleted: Boolean,
    val at: Long,
)

data class OfflineSnapshot(
    val library: List<LibraryItem>,
    val games: List<Game>,
    val playtime: Map<Int, Long>,
    val hasLibrary: Boolean,
)

/**
 * Durable, account-scoped cache for the Windows client.
 *
 * The snapshot and its write queue share one atomically replaced JSON file. A partial write
 * can therefore never replace a good snapshot with half-written JSON.
 */
class OfflineStore(root: File, userId: String) {
    private val accountId = userId.ifBlank { "unknown" }
    private val safeAccount = MessageDigest.getInstance("SHA-256")
        .digest(accountId.toByteArray(Charsets.UTF_8))
        .joinToString("") { "%02x".format(it) }
    private val file = File(root, "offline-$safeAccount.json")

    @Synchronized
    private fun read(): JSONObject {
        if (!file.exists()) return JSONObject()
        return try {
            JSONObject(file.readText(Charsets.UTF_8))
        } catch (e: Exception) {
            val backup = File(file.parentFile, file.name + ".bak")
            if (backup.exists()) runCatching { JSONObject(backup.readText(Charsets.UTF_8)) }.getOrNull() ?: JSONObject()
            else JSONObject()
        }
    }

    @Synchronized
    private fun write(data: JSONObject) {
        file.parentFile?.mkdirs()
        val tmp = File(file.parentFile, file.name + ".tmp")
        val backup = File(file.parentFile, file.name + ".bak")
        tmp.writeText(data.toString(), Charsets.UTF_8)
        if (file.exists()) runCatching { Files.copy(file.toPath(), backup.toPath(), StandardCopyOption.REPLACE_EXISTING) }
        try {
            Files.move(tmp.toPath(), file.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
        } catch (_: Exception) {
            Files.move(tmp.toPath(), file.toPath(), StandardCopyOption.REPLACE_EXISTING)
        }
    }

    @Synchronized
    fun load(): OfflineSnapshot {
        val data = read()
        val libraryJson = data.optJSONArray("library")
        val library = libraryJson?.let { a ->
            (0 until a.length()).mapNotNull { i -> runCatching { parseLibrary(a.getJSONObject(i)) }.getOrNull() }
        } ?: emptyList()
        val gamesJson = data.optJSONArray("games")
        val games = gamesJson?.let { a ->
            (0 until a.length()).mapNotNull { i -> runCatching { parseGame(a.getJSONObject(i)) }.getOrNull() }
        } ?: emptyList()
        val playtimeJson = data.optJSONObject("playtime") ?: JSONObject()
        val playtime = playtimeJson.keys().asSequence().mapNotNull { key ->
            key.toIntOrNull()?.let { it to playtimeJson.optLong(key).coerceAtLeast(0) }
        }.toMap()
        return OfflineSnapshot(library, games, playtime, data.has("library"))
    }

    @Synchronized
    fun saveSnapshot(library: Collection<LibraryItem>, games: Collection<Game>, playtime: Map<Int, Long>) {
        val data = read()
        val lib = JSONArray()
        library.forEach { lib.put(libraryToJson(it)) }
        val cards = JSONArray()
        // Keep every library card plus the most recently remembered catalog cards.
        val byId = linkedMapOf<Int, Game>()
        games.forEach { byId[it.id] = it }
        val required = library.map { it.gameId }.toSet()
        val kept = byId.values.filter { it.id in required } + byId.values.filter { it.id !in required }.takeLast(1000)
        kept.distinctBy { it.id }.take(5000).forEach { cards.put(gameToJson(it)) }
        val hours = JSONObject()
        playtime.forEach { (id, seconds) -> hours.put(id.toString(), seconds.coerceAtLeast(0)) }
        data.put("format", 1).put("userId", accountId).put("library", lib).put("games", cards).put("playtime", hours)
        write(data)
    }

    @Synchronized
    fun pendingLibrary(): List<PendingLibraryChange> {
        val arr = read().optJSONArray("pendingLibrary") ?: JSONArray()
        return (0 until arr.length()).mapNotNull { i ->
            runCatching {
                val o = arr.getJSONObject(i)
                PendingLibraryChange(
                    o.getInt("gameId"),
                    JSONObject(o.optJSONObject("fields")?.toString() ?: "{}"),
                    o.optBoolean("deleted"),
                    o.optLong("at"),
                )
            }.getOrNull()
        }.sortedBy { it.at }
    }

    @Synchronized
    fun enqueueUpdate(gameId: Int, fields: JSONObject, at: Long = System.currentTimeMillis()) {
        val data = read()
        val arr = data.optJSONArray("pendingLibrary") ?: JSONArray()
        val kept = (0 until arr.length()).mapNotNull { i -> runCatching { arr.getJSONObject(i) }.getOrNull() }
            .filterNot { it.optInt("gameId") == gameId }
        val old = (0 until arr.length()).mapNotNull { i -> runCatching { arr.getJSONObject(i) }.getOrNull() }
            .firstOrNull { it.optInt("gameId") == gameId && !it.optBoolean("deleted") }
        val merged = JSONObject(old?.optJSONObject("fields")?.toString() ?: "{}")
        fields.keys().forEach { key -> merged.put(key, fields.get(key)) }
        kept.add(JSONObject().put("gameId", gameId).put("fields", merged).put("deleted", false).put("at", at))
        val out = JSONArray()
        kept.sortedBy { it.optLong("at") }.forEach { out.put(it) }
        data.put("pendingLibrary", out)
        write(data)
    }

    @Synchronized
    fun enqueueDelete(gameId: Int, at: Long = System.currentTimeMillis()) {
        val data = read()
        val arr = data.optJSONArray("pendingLibrary") ?: JSONArray()
        val kept = (0 until arr.length()).mapNotNull { i -> runCatching { arr.getJSONObject(i) }.getOrNull() }
            .filterNot { it.optInt("gameId") == gameId }
        kept.add(JSONObject().put("gameId", gameId).put("fields", JSONObject()).put("deleted", true).put("at", at))
        val out = JSONArray()
        kept.sortedBy { it.optLong("at") }.forEach { out.put(it) }
        data.put("pendingLibrary", out)
        write(data)
    }

    @Synchronized
    fun acknowledgeLibrary(gameId: Int, expectedAt: Long) {
        val data = read()
        val arr = data.optJSONArray("pendingLibrary") ?: JSONArray()
        val out = JSONArray()
        for (i in 0 until arr.length()) {
            val item = arr.optJSONObject(i) ?: continue
            if (item.optInt("gameId") != gameId || item.optLong("at") != expectedAt) out.put(item)
        }
        data.put("pendingLibrary", out)
        write(data)
    }

    @Synchronized
    fun pendingHours(): Map<Int, Double> {
        val o = read().optJSONObject("pendingHours") ?: JSONObject()
        return o.keys().asSequence().mapNotNull { key ->
            key.toIntOrNull()?.let { id -> id to o.optDouble(key, Double.NaN) }
        }.filter { it.second.isFinite() && it.second >= 0.0 }.toMap()
    }

    @Synchronized
    fun enqueueHours(gameId: Int, hours: Double) {
        require(hours.isFinite() && hours >= 0.0) { "Hours must be a finite non-negative number" }
        val data = read()
        val pending = data.optJSONObject("pendingHours") ?: JSONObject()
        pending.put(gameId.toString(), hours)
        data.put("pendingHours", pending)
        write(data)
    }

    @Synchronized
    fun acknowledgeHours(gameId: Int, expectedHours: Double) {
        val data = read()
        val pending = data.optJSONObject("pendingHours") ?: JSONObject()
        val key = gameId.toString()
        if (pending.has(key) && abs(pending.optDouble(key) - expectedHours) < 0.000001) pending.remove(key)
        data.put("pendingHours", pending)
        write(data)
    }

    @Synchronized
    fun clear() {
        listOf(file, File(file.parentFile, file.name + ".tmp"), File(file.parentFile, file.name + ".bak"))
            .forEach { runCatching { it.delete() } }
    }

    private fun parseLibrary(o: JSONObject) = LibraryItem(
        o.getInt("gameId"), nullableString(o, "status"), nullableInt(o, "rating"), nullableString(o, "note"),
        o.optBoolean("favorite"), o.optString("updatedAt"),
        o.optJSONArray("completedOn")?.let { a -> (0 until a.length()).map { a.optString(it) } } ?: emptyList(),
    )

    private fun libraryToJson(item: LibraryItem) = JSONObject()
        .put("gameId", item.gameId)
        .put("status", item.status ?: JSONObject.NULL)
        .put("rating", item.rating ?: JSONObject.NULL)
        .put("note", item.note ?: JSONObject.NULL)
        .put("favorite", item.favorite)
        .put("updatedAt", item.updatedAt)
        .put("completedOn", JSONArray(item.completedOn))

    private fun gameToJson(game: Game) = JSONObject()
        .put("id", game.id).put("name", game.name)
        .put("summary", game.summary ?: JSONObject.NULL).put("releaseDate", game.releaseDate ?: JSONObject.NULL)
        .put("rating", game.rating ?: JSONObject.NULL).put("cover", game.cover ?: JSONObject.NULL)
        .put("genres", JSONArray(game.genres)).put("platforms", JSONArray(game.platforms))
        .put("screenshots", JSONArray(game.screenshots)).put("developers", JSONArray(game.developers))
        .put("platformIds", JSONArray(game.platformIds))

    private fun nullableString(o: JSONObject, key: String): String? = if (o.isNull(key)) null else o.optString(key)
    private fun nullableInt(o: JSONObject, key: String): Int? = if (o.isNull(key)) null else o.optInt(key)
}

/** Apply the same partial-update semantics as the Android offline queue. */
fun LibraryItem.withOfflineEdit(fields: JSONObject, at: Long = System.currentTimeMillis()): LibraryItem = copy(
    status = if (fields.has("status")) (if (fields.isNull("status")) null else fields.optString("status")) else status,
    rating = if (fields.has("rating")) (if (fields.isNull("rating")) null else fields.optInt("rating")) else rating,
    note = if (fields.has("note")) (if (fields.isNull("note")) null else fields.optString("note")) else note,
    favorite = if (fields.has("favorite")) fields.optBoolean("favorite") else favorite,
    completedOn = when {
        fields.has("status") && fields.optString("status") != "completed" -> emptyList()
        fields.has("completedOn") -> fields.optJSONArray("completedOn")?.let { a -> (0 until a.length()).map { a.optString(it) } } ?: emptyList()
        else -> completedOn
    },
    updatedAt = java.time.Instant.ofEpochMilli(at).toString(),
)

fun applyPendingLibraryChanges(
    current: Collection<LibraryItem>,
    pending: Collection<PendingLibraryChange>,
): List<LibraryItem> {
    val map = current.associateBy { it.gameId }.toMutableMap()
    pending.sortedBy { it.at }.forEach { change ->
        if (change.deleted) map.remove(change.gameId)
        else {
            val base = map[change.gameId] ?: LibraryItem(change.gameId, null, null, null, false, "")
            val edited = base.withOfflineEdit(change.fields, change.at)
            if (edited.status == null && edited.rating == null && edited.note == null && !edited.favorite) map.remove(change.gameId)
            else map[change.gameId] = edited
        }
    }
    return map.values.toList()
}
