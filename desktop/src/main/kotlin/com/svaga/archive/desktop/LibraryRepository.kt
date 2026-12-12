package com.svaga.archive.desktop

import org.json.JSONObject

interface LibraryApi {
    suspend fun library(): List<LibraryItem>
    suspend fun updateLibrary(gameId: Int, fields: JSONObject): LibraryItem
    suspend fun removeFromLibrary(gameId: Int)
    suspend fun playtime(): Map<Int, Long>
    suspend fun setPlaytimeTotal(gameId: Int, hours: Double): Long
    suspend fun gamesByIds(ids: List<Int>): List<Game>
}
data class DesktopLibraryState(
    val library: Map<Int, LibraryItem>,
    val games: Map<Int, Game>,
    val playtime: Map<Int, Long>,
    val pendingCount: Int,
)

data class DesktopLibraryWrite(val item: LibraryItem?, val queued: Boolean, val pendingCount: Int)

/** Owns desktop library persistence, optimistic edits and server reconciliation. */
class LibraryRepository(
    private val api: LibraryApi,
    private val offline: OfflineStore,
) {
    fun cached(): DesktopLibraryState? {
        val saved = offline.load()
        if (!saved.hasSnapshot && saved.pending.isEmpty()) return null
        var library = saved.library.toMutableMap()
        for (edit in saved.pending.sortedBy { it.at }) {
            when (edit.kind) {
                "remove" -> library.remove(edit.gameId)
                "update" -> applyLibraryEdit(library[edit.gameId], edit.gameId, edit.fields, edit.at)
                    ?.let { library[edit.gameId] = it } ?: library.remove(edit.gameId)
            }
        }
        return DesktopLibraryState(library, saved.games, saved.playtime, saved.pending.size)
    }

    suspend fun sync(existingGames: Map<Int, Game>): DesktopLibraryState {
        flushPending()
        val remote = api.library().associateBy { it.gameId }.toMutableMap()
        val remaining = offline.pending()
        for (edit in remaining.sortedBy { it.at }) {
            when (edit.kind) {
                "remove" -> remote.remove(edit.gameId)
                "update" -> applyLibraryEdit(remote[edit.gameId], edit.gameId, edit.fields, edit.at)
                    ?.let { remote[edit.gameId] = it } ?: remote.remove(edit.gameId)
            }
        }

        val saved = offline.load()
        val games = (saved.games + existingGames).toMutableMap()
        val missing = remote.keys.filterNot(games::containsKey)
        missing.chunked(50).forEach { ids ->
            runCatching { api.gamesByIds(ids) }.getOrNull()?.forEach { games[it.id] = it }
        }
        val playtime = runCatching { api.playtime() }.getOrElse { saved.playtime }
        offline.saveSnapshot(remote.values, games.values, playtime)
        return DesktopLibraryState(remote, games, playtime, offline.pending().size)
    }

    suspend fun update(
        gameId: Int,
        fields: JSONObject,
        library: Map<Int, LibraryItem>,
        games: Map<Int, Game>,
        playtime: Map<Int, Long>,
    ): DesktopLibraryWrite {
        val pending = offline.enqueueUpdate(gameId, fields)
        val optimistic = applyLibraryEdit(library[gameId], gameId, fields, pending.at)
        val local = library.toMutableMap().apply { if (optimistic == null) remove(gameId) else put(gameId, optimistic) }
        offline.saveSnapshot(local.values, games.values, playtime)
        return try {
            val server = api.updateLibrary(gameId, fields)
            offline.acknowledge(pending.id)
            val later = offline.pending().filter { it.gameId == gameId && it.kind != "hours" }.sortedBy { it.at }
            val final = later.fold(server as LibraryItem?) { acc, change ->
                if (change.kind == "remove") null else applyLibraryEdit(acc, gameId, change.fields, change.at)
            }
            val result = local.toMutableMap().apply { if (final == null) remove(gameId) else put(gameId, final) }
            offline.saveSnapshot(result.values, games.values, playtime)
            DesktopLibraryWrite(final, false, offline.pending().size)
        } catch (e: Exception) {
            if (isRetryableOfflineError(e)) DesktopLibraryWrite(optimistic, true, offline.pending().size)
            else {
                offline.acknowledge(pending.id)
                offline.saveSnapshot(library.values, games.values, playtime)
                throw e
            }
        }
    }

    suspend fun remove(
        gameId: Int,
        library: Map<Int, LibraryItem>,
        games: Map<Int, Game>,
        playtime: Map<Int, Long>,
    ): DesktopLibraryWrite {
        val pending = offline.enqueueRemove(gameId)
        val local = library.toMutableMap().apply { remove(gameId) }
        offline.saveSnapshot(local.values, games.values, playtime)
        return try {
            api.removeFromLibrary(gameId)
            offline.acknowledge(pending.id)
            DesktopLibraryWrite(null, false, offline.pending().size)
        } catch (e: Exception) {
            if (isRetryableOfflineError(e)) DesktopLibraryWrite(null, true, offline.pending().size)
            else {
                offline.acknowledge(pending.id)
                offline.saveSnapshot(library.values, games.values, playtime)
                throw e
            }
        }
    }

    suspend fun setHours(
        gameId: Int,
        hours: Double,
        library: Map<Int, LibraryItem>,
        games: Map<Int, Game>,
        playtime: Map<Int, Long>,
    ): DesktopLibraryWrite {
        val pending = offline.enqueueHours(gameId, hours)
        val localTime = playtime.toMutableMap().apply {
            if (hours > 0) put(gameId, (hours * 3600).toLong()) else remove(gameId)
        }
        offline.saveSnapshot(library.values, games.values, localTime)
        return try {
            api.setPlaytimeTotal(gameId, hours)
            offline.acknowledge(pending.id)
            DesktopLibraryWrite(null, false, offline.pending().size)
        } catch (e: Exception) {
            if (isRetryableOfflineError(e)) DesktopLibraryWrite(null, true, offline.pending().size)
            else {
                offline.acknowledge(pending.id)
                offline.saveSnapshot(library.values, games.values, playtime)
                throw e
            }
        }
    }

    private suspend fun flushPending() {
        for (edit in offline.pending().sortedBy { it.at }) {
            try {
                when (edit.kind) {
                    "update" -> api.updateLibrary(edit.gameId, JSONObject(edit.fields.toString()))
                    "remove" -> api.removeFromLibrary(edit.gameId)
                    "hours" -> api.setPlaytimeTotal(edit.gameId, edit.hours ?: 0.0)
                }
                offline.acknowledge(edit.id)
            } catch (e: Exception) {
                if (isRetryableOfflineError(e)) return
                // Retain the rejected mutation and stop: later writes may depend on its order.
                return
            }
        }
    }
}
