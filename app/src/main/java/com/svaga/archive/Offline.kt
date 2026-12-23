package com.svaga.archive

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.StandardCopyOption

/** A library change made while the server was unreachable; it is sent when the connection is back. */
data class PendingEdit(
    val gameId: Int, val fields: JSONObject, val at: Long,
    val baseRevision: String? = null,
    val id: String = java.util.UUID.randomUUID().toString(),
)

/** Small on-device cache: library, games seen recently and the queue of changes waiting to be synchronised. */
internal fun accountCacheSuffix(id: String): String = java.security.MessageDigest.getInstance("SHA-256")
    .digest(id.toByteArray(Charsets.UTF_8)).joinToString("") { "%02x".format(it) }

class OfflineStore(
    private val context: Context,
    /** Injectable only to make storage failures deterministic in tests. */
    gamesFile: File = File(context.filesDir, "offline_games.json"),
    initialAccount: String? = null,
) {
    private val legacyGamesFile = gamesFile
    // null is the legacy/test store; empty string is detached.
    private var account = initialAccount
    private var prefs = preferences(account)
    private var gamesFile = gamesPath(account)
    private fun preferences(id: String?) = context.getSharedPreferences(
        if (id == null) "svaga_offline" else "svaga_offline_" + accountCacheSuffix(id), Context.MODE_PRIVATE)
    private fun gamesPath(id: String?) = if (id == null) legacyGamesFile
        else File(context.filesDir, "offline_games_" + accountCacheSuffix(id) + ".json")

    init {
        if (!initialAccount.isNullOrBlank()) migrateLegacy(initialAccount)
        else if (initialAccount == "") {
            // A later process restart after a new login must not misidentify an
            // old anonymous queue as belonging to that new account.
            val legacy = preferences(null)
            if (!legacy.contains("migration_owner") &&
                (legacy.all.isNotEmpty() || legacyGamesFile.isFile))
                requireCommit(legacy.edit().putString("migration_owner", "unclaimed"))
        }
    }

    // Only a known signed-in upgrade owner may claim an old unscoped record.
    private fun migrateLegacy(id: String) {
        val legacy = preferences(null)
        val owner = legacy.getString("migration_owner", null)
        if (owner != null && owner != id) return
        if (prefs.getBoolean("legacy_import_done", false)) return
        val keys = listOf("library", "library_revisions", "games", "playtime", "playtime_total", "pending", "pending_hours")
        if (!keys.any { legacy.contains(it) } && !legacyGamesFile.isFile) return
        requireCommit(legacy.edit().putString("migration_owner", id))
        val editor = prefs.edit()
        keys.filterNot { prefs.contains(it) }.forEach { key ->
            when (val value = legacy.all[key]) {
                is String -> editor.putString(key, value)
                is Long -> editor.putLong(key, value)
            }
        }
        if (legacyGamesFile.isFile && !gamesFile.exists()) {
            val tmp = File(gamesFile.parentFile, gamesFile.name + ".migration")
            legacyGamesFile.copyTo(tmp, overwrite = true)
            Files.move(tmp.toPath(), gamesFile.toPath(), StandardCopyOption.REPLACE_EXISTING)
        }
        requireCommit(editor.putBoolean("legacy_import_done", true))
        requireCommit(legacy.edit().apply { keys.forEach { remove(it) } })
        runCatching { legacyGamesFile.delete() }
    }

    @Synchronized
    internal fun bindAccount(id: String) {
        generation++
        account = id
        prefs = preferences(id)
        gamesFile = gamesPath(id)
    }
    internal fun ownsAccount(id: String): Boolean = account == id && id.isNotBlank()
    @Volatile internal var generation: Long = 0
        private set

    private fun requireCommit(editor: android.content.SharedPreferences.Editor) {
        if (!editor.commit()) throw IOException("Cannot persist offline library")
    }

    private fun libraryJson(items: Collection<LibraryItem>) = JSONArray(items.map(::libraryItemToJson)).toString()
    private fun pendingJson(list: List<PendingEdit>) = JSONArray(list.map {
        JSONObject().put("gameId", it.gameId).put("fields", it.fields).put("at", it.at)
            .put("baseRevision", it.baseRevision ?: JSONObject.NULL).put("id", it.id)
    }).toString()

    private fun revisions(): JSONObject? = prefs.getString("library_revisions", null)?.let { JSONObject(it) }

    @Synchronized
    internal fun saveServerLibrary(envelope: LibraryEnvelope) {
        val editor = prefs.edit().putString("library", libraryJson(envelope.items))
        if (envelope.conditionalWrites) {
            val revisions = JSONObject()
            envelope.items.forEach {
                if (!validLibraryRevision(it.revision)) throw ApiException("invalid_response", 0)
                revisions.put(it.gameId.toString(), it.revision)
            }
            editor.putString("library_revisions", revisions.toString())
        }
        requireCommit(editor)
    }

    @Synchronized
    internal fun acknowledge(entry: PendingEdit, server: LibraryItem) {
        val list = pending()
        if (list.none { it.id == entry.id }) return
        val library = loadLibrary().associateBy { it.gameId }.toMutableMap()
        library[server.gameId] = server
        val editor = prefs.edit().putString("library", libraryJson(library.values))
            .putString("pending", pendingJson(list.filterNot { it.id == entry.id }))
        revisions()?.let { revisions ->
            if (validLibraryRevision(server.revision)) revisions.put(server.gameId.toString(), server.revision)
            else revisions.remove(server.gameId.toString())
            editor.putString("library_revisions", revisions.toString())
        }
        requireCommit(editor)
    }

    @Synchronized
    internal fun resolveConflict(entry: PendingEdit, server: LibraryItem?, keepLocal: Boolean): Boolean {
        val list = pending().toMutableList()
        val current = list.firstOrNull() ?: return false
        if (current.id != entry.id || current.baseRevision == null ||
            (server != null && (server.gameId != entry.gameId || !validLibraryRevision(server.revision)))) return false
        val library = loadLibrary().associateBy { it.gameId }.toMutableMap()
        val revisions = revisions() ?: JSONObject()
        if (server == null) {
            library.remove(entry.gameId)
            revisions.remove(entry.gameId.toString())
        } else {
            library[entry.gameId] = server
            revisions.put(entry.gameId.toString(), server.revision)
        }
        if (keepLocal) list[0] = current.copy(baseRevision = server?.revision ?: "missing", id = java.util.UUID.randomUUID().toString())
        else list.removeAt(0)
        requireCommit(prefs.edit().putString("library", libraryJson(library.values))
            .putString("library_revisions", revisions.toString()).putString("pending", pendingJson(list)))
        return true
    }

    fun saveLibrary(items: Collection<LibraryItem>) {
        val arr = JSONArray()
        items.forEach { arr.put(libraryItemToJson(it)) }
        prefs.edit().putString("library", arr.toString()).apply()
    }

    fun loadLibrary(): List<LibraryItem> = try {
        val arr = JSONArray(prefs.getString("library", "[]") ?: "[]")
        (0 until arr.length()).map { parseLibraryItem(arr.getJSONObject(it)) }
    } catch (e: Exception) {
        emptyList()
    }

    /** Every game of the library is kept (so its page opens without internet), plus a few recently seen ones. */
    fun saveGames(games: Collection<Game>) {
        val arr = JSONArray()
        games.take(5000).forEach { arr.put(gameToJson(it)) }
        val parent = gamesFile.parentFile ?: throw IOException("Offline game cache has no parent directory")
        if (!parent.exists() && !parent.mkdirs() && !parent.isDirectory) {
            throw IOException("Cannot create offline game cache directory: $parent")
        }
        val tmp = File(parent, gamesFile.name + ".tmp")
        try {
            tmp.writeText(arr.toString(), Charsets.UTF_8)
            try {
                Files.move(tmp.toPath(), gamesFile.toPath(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
            } catch (_: AtomicMoveNotSupportedException) {
                Files.move(tmp.toPath(), gamesFile.toPath(), StandardCopyOption.REPLACE_EXISTING)
            }
        } catch (e: Exception) {
            throw IOException("Cannot persist offline game cache: $gamesFile", e)
        } finally {
            if (tmp.exists()) tmp.delete()
        }
        if (prefs.contains("games")) prefs.edit().remove("games").apply()
    }

    fun loadGames(): List<Game> = try {
        val text = if (gamesFile.exists()) gamesFile.readText() else prefs.getString("games", "[]") ?: "[]"
        val arr = JSONArray(text)
        (0 until arr.length()).map { parseGame(arr.getJSONObject(it)) }
    } catch (e: Exception) {
        emptyList()
    }

    /** Hours per game, so they are shown without internet too. */
    fun savePlaytime(map: Map<Int, Long>, total: Long) {
        val o = JSONObject()
        map.forEach { (k, v) -> o.put(k.toString(), v) }
        prefs.edit().putString("playtime", o.toString()).putLong("playtime_total", total).apply()
    }

    fun loadPlaytime(): Map<Int, Long> = try {
        val o = JSONObject(prefs.getString("playtime", "{}") ?: "{}")
        o.keys().asSequence().associate { it.toInt() to o.optLong(it) }
    } catch (e: Exception) {
        emptyMap()
    }

    fun playtimeTotal(): Long = prefs.getLong("playtime_total", 0)

    /** Hours typed in without internet: game -> hours, sent when the connection is back. */
    fun pendingHours(): Map<Int, Double> = try {
        val o = JSONObject(prefs.getString("pending_hours", "{}") ?: "{}")
        o.keys().asSequence().associate { it.toInt() to o.optDouble(it) }
    } catch (e: Exception) {
        emptyMap()
    }

    fun setPendingHours(map: Map<Int, Double>) {
        val o = JSONObject()
        map.forEach { (k, v) -> o.put(k.toString(), v) }
        requireCommit(prefs.edit().putString("pending_hours", o.toString()))
    }

    fun pending(): List<PendingEdit> = try {
        val arr = JSONArray(prefs.getString("pending", "[]") ?: "[]")
        (0 until arr.length()).map {
            val o = arr.getJSONObject(it)
            val gameId = o.getInt("gameId")
            val at = o.optLong("at", 0L)
            PendingEdit(gameId, o.getJSONObject("fields"), at,
                if (o.isNull("baseRevision")) null else o.getString("baseRevision"),
                o.optString("id", "legacy:$gameId:$at"))
        }
    } catch (e: Exception) {
        emptyList()
    }

    @Synchronized
    fun setPending(list: List<PendingEdit>) {
        requireCommit(prefs.edit().putString("pending", pendingJson(list)))
    }

    /** Adds a change to the queue; several changes of one game are folded into one. */
    @Synchronized
    fun enqueue(gameId: Int, fields: JSONObject, at: Long): List<PendingEdit> {
        val list = pending().toMutableList()
        val i = list.indexOfFirst { it.gameId == gameId }
        if (i >= 0) {
            val merged = JSONObject(list[i].fields.toString())
            fields.keys().forEach { merged.put(it, fields.get(it)) }
            if (fields.has("status") && fields.optString("status") != "completed") { merged.put("completedOn", JSONArray()); if (merged.has("plannedOn")) merged.put("plannedOn", JSONArray()) }
            if (merged.has("plannedOn") && fields.has("completedOn") && (fields.isNull("completedOn") || fields.optJSONArray("completedOn")?.length() == 0)) merged.put("plannedOn", JSONArray())
            list[i] = PendingEdit(gameId, merged, at, list[i].baseRevision)
        } else {
            val base = revisions()?.optString(gameId.toString(), "missing")
            list.add(PendingEdit(gameId, JSONObject(fields.toString()), at, base))
        }
        setPending(list)
        return list
    }

    @Synchronized
    fun clear() {
        generation++
        requireCommit(prefs.edit().clear())
        runCatching { gamesFile.delete() }
    }
}

/** Applies a queued change on top of a library entry. */
fun LibraryItem.withEdit(fields: JSONObject): LibraryItem {
    val changed = copy(
    status = if (fields.has("status")) (if (fields.isNull("status")) null else fields.optString("status")) else status,
    rating = if (fields.has("rating")) (if (fields.isNull("rating")) null else fields.optInt("rating")) else rating,
    note = if (fields.has("note")) (if (fields.isNull("note")) null else fields.optString("note")) else note,
    favorite = if (fields.has("favorite")) fields.optBoolean("favorite") else favorite,
    completedOn = when {
        fields.has("status") && fields.optString("status") != "completed" -> emptyList()
        fields.has("completedOn") -> fields.optJSONArray("completedOn")?.let { a -> (0 until a.length()).map { a.optString(it) } }
            ?: (if (fields.isNull("completedOn")) emptyList() else listOf(fields.optString("completedOn")))
        else -> completedOn
    },
    updatedAt = java.time.Instant.now().toString(),
    plannedOn = if (fields.has("plannedOn")) fields.plannedOnOf() else plannedOn,
    )
    return if (changed.status != "completed" || changed.completedOn.isEmpty()) changed.copy(plannedOn = emptyList()) else changed
}
