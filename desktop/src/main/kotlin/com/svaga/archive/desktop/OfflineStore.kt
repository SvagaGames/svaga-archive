package com.svaga.archive.desktop

import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.security.MessageDigest
import java.time.Instant
import java.util.UUID

data class PendingLibraryChange(
    val id: String,
    val kind: String,
    val gameId: Int,
    val fields: JSONObject = JSONObject(),
    val hours: Double? = null,
    val at: Long = System.currentTimeMillis(),
    val baseRevision: String? = null,
)

data class DesktopOfflineSnapshot(
    val library: Map<Int, LibraryItem>,
    val games: Map<Int, Game>,
    val playtime: Map<Int, Long>,
    val pending: List<PendingLibraryChange>,
    val hasSnapshot: Boolean,
)

/** Durable, account-scoped desktop cache. All writes use a temporary file and atomic replacement. */
class OfflineStore(
    private val directory: File = AppDirs.root,
    private val accountId: () -> String = { Store.userId },
) {
    private fun file(): File? {
        val id = accountId().trim()
        if (id.isEmpty()) return null
        val digest = MessageDigest.getInstance("SHA-256").digest(id.toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it) }
        return File(directory, "offline-$digest.json")
    }

    @Synchronized
    private fun read(): JSONObject {
        val f = file() ?: return JSONObject()
        // An unreadable queue is not empty; never replace it with fresh data.
        return if (f.exists()) JSONObject(f.readText(Charsets.UTF_8)) else JSONObject()
    }

    @Synchronized
    private fun write(root: JSONObject) {
        val f = file() ?: throw java.io.IOException("Offline account required")
        if (!directory.exists() && !directory.mkdirs()) {
            throw java.io.IOException("Cannot create offline storage directory: ${directory.absolutePath}")
        }
        val tmp = File(directory, f.name + ".tmp")
        try {
            tmp.writeText(root.toString(), Charsets.UTF_8)
            try {
                Files.move(tmp.toPath(), f.toPath(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
            } catch (_: java.nio.file.AtomicMoveNotSupportedException) {
                Files.move(tmp.toPath(), f.toPath(), StandardCopyOption.REPLACE_EXISTING)
            }
        } catch (e: Exception) {
            runCatching { tmp.delete() }
            throw e
        }
    }

    @Synchronized
    fun load(): DesktopOfflineSnapshot {
        val root = read()
        val library = root.optJSONArray("library").objects().associate { it.optInt("gameId") to parseLibrary(it) }
        val games = root.optJSONArray("games").objects().associate { it.optInt("id") to parseGame(it) }
        val play = root.optJSONObject("playtime") ?: JSONObject()
        val playtime = play.keys().asSequence().associate { it.toInt() to play.optLong(it) }
        val pending = root.optJSONArray("pending").objects().mapNotNull { parsePending(it) }
        return DesktopOfflineSnapshot(library, games, playtime, pending, root.optBoolean("snapshotSaved"))
    }

    @Synchronized
    fun saveSnapshot(
        library: Collection<LibraryItem>,
        games: Collection<Game>,
        playtime: Map<Int, Long>,
    ) {
        val root = read()
        root.put("snapshotSaved", true)
        root.put("savedAt", System.currentTimeMillis())
        root.put("library", JSONArray(library.map(::libraryJson)))
        root.put("games", JSONArray(games.distinctBy { it.id }.take(5000).map(::gameJson)))
        val hours = JSONObject()
        playtime.forEach { (id, seconds) -> hours.put(id.toString(), seconds) }
        root.put("playtime", hours)
        write(root)
    }

    @Synchronized
    fun pending(): List<PendingLibraryChange> = read().optJSONArray("pending").objects().mapNotNull { parsePending(it) }

    // Server revisions are separate from the optimistic library snapshot.
    @Synchronized
    fun rememberRevisions(items: List<LibraryItem>) {
        val root = read()
        val revisions = JSONObject()
        items.forEach { revisions.put(it.gameId.toString(), it.revision ?: throw ApiException("invalid_response", 0)) }
        root.put("revisions", revisions)
        write(root)
    }

    private fun baseRevision(root: JSONObject, gameId: Int, list: List<PendingLibraryChange>): String? {
        val existing = list.firstOrNull { it.gameId == gameId && it.kind != "hours" }
        if (existing != null) return existing.baseRevision
        return root.optJSONObject("revisions")?.optString(gameId.toString(), "missing")
    }

    @Synchronized
    fun resolveConflict(id: String, server: LibraryItem?, keepLocal: Boolean): Boolean {
        val root = read()
        val list = root.optJSONArray("pending").objects().mapNotNull { parsePending(it) }.toMutableList()
        val index = list.indexOfFirst { it.id == id }
        if (index < 0) return false
        val edit = list[index]
        if (edit.baseRevision == null || (server != null && (server.gameId != edit.gameId || !validLibraryRevision(server.revision)))) return false
        val library = root.optJSONArray("library").objects().map(::parseLibrary).associateBy { it.gameId }.toMutableMap()
        if (server == null) library.remove(edit.gameId) else library[edit.gameId] = server
        root.put("library", JSONArray(library.values.map(::libraryJson)))
        root.put("snapshotSaved", true)
        val revisions = root.optJSONObject("revisions") ?: JSONObject()
        if (server == null) revisions.remove(edit.gameId.toString()) else revisions.put(edit.gameId.toString(), server.revision)
        root.put("revisions", revisions)
        if (keepLocal) list[index] = edit.copy(id = UUID.randomUUID().toString(), baseRevision = server?.revision ?: "missing")
        else list.removeAt(index)
        root.put("pending", JSONArray(list.map(::pendingJson)))
        write(root)
        return true
    }

    @Synchronized
    fun enqueueUpdate(gameId: Int, fields: JSONObject): PendingLibraryChange {
        val root = read()
        val list = root.optJSONArray("pending").objects().mapNotNull { parsePending(it) }.toMutableList()
        val previousIndex = list.indexOfLast { it.gameId == gameId && it.kind != "hours" }
        val merged = if (previousIndex >= 0 && list[previousIndex].kind == "update") {
            val previous = list[previousIndex]
            val body = JSONObject(previous.fields.toString())
            fields.keys().forEach { body.put(it, fields.get(it)) }
            if (fields.has("status") && fields.optString("status") != "completed") { body.put("completedOn",JSONArray()); if (body.has("plannedOn")) body.put("plannedOn",JSONArray()) }
            if (body.has("plannedOn") && fields.has("completedOn") && completedPlatforms(fields,"completedOn").isEmpty()) body.put("plannedOn",JSONArray())
            PendingLibraryChange(UUID.randomUUID().toString(), "update", gameId, body, at = System.currentTimeMillis(), baseRevision = previous.baseRevision)
                .also { list[previousIndex] = it }
        } else {
            PendingLibraryChange(UUID.randomUUID().toString(), "update", gameId, JSONObject(fields.toString()), baseRevision = baseRevision(root, gameId, list))
                .also(list::add)
        }
        root.put("pending", JSONArray(list.map(::pendingJson)))
        write(root)
        return merged
    }

    @Synchronized
    fun enqueueRemove(gameId: Int): PendingLibraryChange {
        val root = read()
        val previous = root.optJSONArray("pending").objects().mapNotNull { parsePending(it) }
        val list = previous.filter { it.gameId != gameId || it.kind == "hours" }.toMutableList()
        val item = PendingLibraryChange(UUID.randomUUID().toString(), "remove", gameId, baseRevision = baseRevision(root, gameId, previous))
        list.add(item)
        root.put("pending", JSONArray(list.map(::pendingJson)))
        write(root)
        return item
    }

    @Synchronized
    fun enqueueHours(gameId: Int, hours: Double): PendingLibraryChange {
        val root = read()
        val list = root.optJSONArray("pending").objects().mapNotNull { parsePending(it) }
            .filterNot { it.gameId == gameId && it.kind == "hours" }.toMutableList()
        val item = PendingLibraryChange(UUID.randomUUID().toString(), "hours", gameId, hours = hours)
        list.add(item)
        root.put("pending", JSONArray(list.map(::pendingJson)))
        write(root)
        return item
    }

    @Synchronized
    fun acknowledge(id: String, server: LibraryItem? = null) {
        val root = read()
        val pending = root.optJSONArray("pending").objects().mapNotNull { parsePending(it) }
        val edit = pending.firstOrNull { it.id == id } ?: return
        val revisions = root.optJSONObject("revisions")
        if (revisions != null && edit.kind != "hours") {
            if (edit.kind == "remove") revisions.remove(edit.gameId.toString())
            else if (validLibraryRevision(server?.revision)) revisions.put(edit.gameId.toString(), server?.revision)
            else revisions.remove(edit.gameId.toString())
        }
        if (edit.kind != "hours") {
            val library = root.optJSONArray("library").objects().map(::parseLibrary).associateBy { it.gameId }.toMutableMap()
            if (edit.kind == "remove") library.remove(edit.gameId)
            else {
                val confirmed = server ?: applyLibraryEdit(library[edit.gameId], edit.gameId, edit.fields, edit.at)
                if (confirmed != null && (confirmed.status != null || confirmed.rating != null || !confirmed.note.isNullOrBlank() || confirmed.favorite))
                    library[edit.gameId] = confirmed
                else library.remove(edit.gameId)
            }
            root.put("library",JSONArray(library.values.map(::libraryJson)))
        }
        root.put("pending", JSONArray(pending.filterNot { it.id == id }.map(::pendingJson)))
        write(root)
    }

    @Synchronized
    fun clearAccountCache() {
        file()?.let { runCatching { it.delete(); File(it.parentFile, it.name + ".tmp").delete() } }
    }

    private fun parsePending(o: JSONObject): PendingLibraryChange? = runCatching {
        PendingLibraryChange(
            o.optString("id"), o.optString("kind"), o.getInt("gameId"),
            JSONObject((o.optJSONObject("fields") ?: JSONObject()).toString()),
            if (o.has("hours") && !o.isNull("hours")) o.optDouble("hours") else null,
            o.optLong("at", System.currentTimeMillis()),
            o.nullString("baseRevision"),
        )
    }.getOrNull()

    private fun pendingJson(p: PendingLibraryChange) = JSONObject()
        .put("id", p.id).put("kind", p.kind).put("gameId", p.gameId)
        .put("fields", p.fields).put("hours", p.hours ?: JSONObject.NULL).put("at", p.at).put("baseRevision", p.baseRevision ?: JSONObject.NULL)

    private fun libraryJson(i: LibraryItem) = JSONObject()
        .put("gameId", i.gameId).put("status", i.status ?: JSONObject.NULL)
        .put("rating", i.rating ?: JSONObject.NULL).put("note", i.note ?: JSONObject.NULL)
        .put("favorite", i.favorite).put("updatedAt", i.updatedAt)
        .put("revision",i.revision ?: JSONObject.NULL).put("completedOnList",JSONArray(i.completedOn)).put("plannedOn",JSONArray(i.plannedOn))

    private fun parseLibrary(o: JSONObject) = LibraryItem(
        o.getInt("gameId"), o.nullString("status"), o.nullInt("rating"), o.nullString("note"),
        o.optBoolean("favorite"), o.optString("updatedAt"), o.nullString("revision"), completedPlatforms(o), completedPlatforms(o,"plannedOn"),
    )

    private fun gameJson(g: Game) = JSONObject()
        .put("id", g.id).put("name", g.name).put("summary", g.summary ?: JSONObject.NULL)
        .put("releaseDate", g.releaseDate ?: JSONObject.NULL).put("rating", g.rating ?: JSONObject.NULL)
        .put("cover", g.cover ?: JSONObject.NULL).put("genres", JSONArray(g.genres))
        .put("platforms", JSONArray(g.platforms)).put("screenshots", JSONArray(g.screenshots))
        .put("developers", JSONArray(g.developers)).put("platformIds", JSONArray(g.platformIds))

    private fun parseGame(o: JSONObject) = Game(
        o.getInt("id"), o.optString("name"), o.nullString("summary"), o.nullString("releaseDate"),
        o.nullInt("rating"), o.nullString("cover"), o.optJSONArray("genres").strings(),
        o.optJSONArray("platforms").strings(), o.optJSONArray("screenshots").strings(),
        o.optJSONArray("developers").strings(), o.optJSONArray("platformIds").ints(),
    )

    private fun JSONObject.nullString(key: String): String? = if (isNull(key)) null else optString(key).takeIf { it.isNotBlank() }
    private fun JSONObject.nullInt(key: String): Int? = if (isNull(key)) null else optInt(key)
    private fun JSONArray?.objects(): List<JSONObject> = if (this == null) emptyList() else (0 until length()).map { optJSONObject(it) ?: JSONObject() }
    private fun JSONArray?.strings(): List<String> = if (this == null) emptyList() else (0 until length()).map { optString(it) }
    private fun JSONArray?.ints(): List<Int> = if (this == null) emptyList() else (0 until length()).map { optInt(it) }
}

/** Applies one local edit without mutating the base model. */
internal fun applyLibraryEdit(base: LibraryItem?, gameId: Int, fields: JSONObject, at: Long = System.currentTimeMillis()): LibraryItem? {
    val current = base ?: LibraryItem(gameId, null, null, null, false, "")
    val status = if (fields.has("status")) (if (fields.isNull("status")) null else fields.optString("status")) else current.status
    val rating = if (fields.has("rating")) (if (fields.isNull("rating")) null else fields.optInt("rating")) else current.rating
    val note = if (fields.has("note")) (if (fields.isNull("note")) null else fields.optString("note")) else current.note
    val favorite = if (fields.has("favorite")) fields.optBoolean("favorite") else current.favorite
    val platforms = if (status != "completed") emptyList()
        else if (fields.has("completedOn")) completedPlatforms(fields,"completedOn") else current.completedOn
    val plans = if (status != "completed" || platforms.isEmpty()) emptyList()
        else if (fields.has("plannedOn")) completedPlatforms(fields,"plannedOn") else current.plannedOn
    val changed = current.copy(status = status, rating = rating, note = note, favorite = favorite,
        updatedAt = Instant.ofEpochMilli(at).toString(), completedOn = platforms, plannedOn = plans)
    return changed.takeIf { it.status != null || it.rating != null || !it.note.isNullOrBlank() || it.favorite }
}

internal fun isRetryableOfflineError(error: Throwable): Boolean {
    if (error is ApiException) return error.http == 0 || error.http == 401 || error.http == 429 || error.http >= 500 || (error.http == 403 && error.code == "banned")
    return error is java.io.IOException
}

