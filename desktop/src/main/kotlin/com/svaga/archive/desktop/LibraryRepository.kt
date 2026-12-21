package com.svaga.archive.desktop

import org.json.JSONObject

internal fun validLibraryRevision(value: String?): Boolean = value != null && value.matches(Regex("[a-f0-9]{32}"))

data class DesktopLibraryEnvelope(val items: List<LibraryItem>, val conditionalWrites: Boolean)
data class DesktopLibraryConflict(val edit: PendingLibraryChange, val server: LibraryItem?)

interface LibraryApi {
    suspend fun library(): List<LibraryItem>
    suspend fun updateLibrary(gameId: Int, fields: JSONObject): LibraryItem
    suspend fun removeFromLibrary(gameId: Int)
    suspend fun libraryState(): DesktopLibraryEnvelope = DesktopLibraryEnvelope(library(), false)
    suspend fun updateLibraryConditional(gameId: Int, fields: JSONObject, revision: String?): LibraryItem {
        if (revision != null) throw ApiException("conditional_writes_unavailable", 409)
        return updateLibrary(gameId, fields)
    }
    suspend fun removeLibraryConditional(gameId: Int, revision: String?) {
        if (revision != null) throw ApiException("conditional_writes_unavailable", 409)
        removeFromLibrary(gameId)
    }
    suspend fun playtime(): Map<Int, Long>
    suspend fun setPlaytimeTotal(gameId: Int, hours: Double): Long
    suspend fun gamesByIds(ids: List<Int>): List<Game>
}
data class DesktopLibraryState(
    val library: Map<Int, LibraryItem>,
    val games: Map<Int, Game>,
    val playtime: Map<Int, Long>,
    val pendingCount: Int,
    val conflict: DesktopLibraryConflict? = null,
    val error: Exception? = null,
)

data class DesktopLibraryWrite(val item: LibraryItem?, val queued: Boolean, val pendingCount: Int)

/** Owns desktop library persistence, optimistic edits and server reconciliation. */
class LibraryRepository(
    private val api: LibraryApi,
    private val offline: OfflineStore,
    private val active: () -> Boolean = { true },
) {
    private fun checkActive() {
        if (!active()) throw ApiException("session_changed", 0)
    }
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
        checkActive()
        val replay = flushPending()
        checkActive()
        val envelope = api.libraryState()
        checkActive()
        if (envelope.conditionalWrites) offline.rememberRevisions(envelope.items)
        val remote = envelope.items.associateBy { it.gameId }.toMutableMap()
        val remaining = offline.pending()
        val failed = replay.first
        val conflict = if (envelope.conditionalWrites && replay.second is ApiException &&
            (replay.second as ApiException).code == "library_conflict" && failed?.baseRevision != null &&
            remaining.any { it.id == failed.id }) DesktopLibraryConflict(failed, remote[failed.gameId]) else null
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
            checkActive()
            runCatching { api.gamesByIds(ids) }.getOrNull()?.forEach { games[it.id] = it }
            checkActive()
        }
        val playtime = runCatching { api.playtime() }.getOrElse { saved.playtime }.toMutableMap()
        checkActive()
        remaining.filter { it.kind == "hours" }.forEach {
            val hours = it.hours ?: 0.0
            if (hours > 0) playtime[it.gameId] = (hours * 3600).toLong() else playtime.remove(it.gameId)
        }
        offline.saveSnapshot(remote.values, games.values, playtime)
        return DesktopLibraryState(remote, games, playtime, offline.pending().size, conflict, replay.second)
    }

    suspend fun update(
        gameId: Int,
        fields: JSONObject,
        library: Map<Int, LibraryItem>,
        games: Map<Int, Game>,
        playtime: Map<Int, Long>,
    ): DesktopLibraryWrite {
        checkActive()
        val pending = offline.enqueueUpdate(gameId, fields)
        val optimistic = applyLibraryEdit(library[gameId], gameId, fields, pending.at)
        val local = library.toMutableMap().apply { if (optimistic == null) remove(gameId) else put(gameId, optimistic) }
        offline.saveSnapshot(local.values, games.values, playtime)
        val result = flushPending()
        checkActive()
        val remaining = offline.pending()
        return DesktopLibraryWrite(cached()?.library?.get(gameId), result.second != null || remaining.any { it.gameId == gameId }, remaining.size)
    }

    suspend fun remove(
        gameId: Int,
        library: Map<Int, LibraryItem>,
        games: Map<Int, Game>,
        playtime: Map<Int, Long>,
    ): DesktopLibraryWrite {
        checkActive()
        val pending = offline.enqueueRemove(gameId)
        val local = library.toMutableMap().apply { remove(gameId) }
        offline.saveSnapshot(local.values, games.values, playtime)
        val result = flushPending()
        checkActive()
        val remaining = offline.pending()
        return DesktopLibraryWrite(null, result.second != null || remaining.any { it.gameId == gameId }, remaining.size)
    }

    suspend fun setHours(
        gameId: Int,
        hours: Double,
        library: Map<Int, LibraryItem>,
        games: Map<Int, Game>,
        playtime: Map<Int, Long>,
    ): DesktopLibraryWrite {
        checkActive()
        val pending = offline.enqueueHours(gameId, hours)
        val localTime = playtime.toMutableMap().apply {
            if (hours > 0) put(gameId, (hours * 3600).toLong()) else remove(gameId)
        }
        offline.saveSnapshot(library.values, games.values, localTime)
        val result = flushPending()
        checkActive()
        val remaining = offline.pending()
        return DesktopLibraryWrite(null, result.second != null || remaining.any { it.gameId == gameId }, remaining.size)
    }

    fun resolveConflict(conflict: DesktopLibraryConflict, keepLocal: Boolean): Boolean {
        checkActive()
        return offline.resolveConflict(conflict.edit.id, conflict.server, keepLocal)
    }

    private suspend fun flushPending(): Pair<PendingLibraryChange?, Exception?> {
        checkActive()
        val pending = offline.pending().sortedBy { it.at }
        val supported = if (pending.any { it.baseRevision != null }) {
            try { api.libraryState().conditionalWrites }
            catch (e: kotlinx.coroutines.CancellationException) { throw e }
            catch (e: Exception) { return pending.firstOrNull() to e }
        } else false
        for (edit in pending) {
            checkActive()
            try {
                if (edit.baseRevision != null && !supported) throw ApiException("conditional_writes_unavailable", 409)
                val server = when (edit.kind) {
                    "update" -> api.updateLibraryConditional(edit.gameId, JSONObject(edit.fields.toString()), edit.baseRevision)
                    "remove" -> { api.removeLibraryConditional(edit.gameId, edit.baseRevision); null }
                    "hours" -> { api.setPlaytimeTotal(edit.gameId, edit.hours ?: 0.0); null }
                    else -> throw ApiException("invalid_pending_kind", 400)
                }
                checkActive()
                offline.acknowledge(edit.id, server)
            } catch (e: kotlinx.coroutines.CancellationException) { throw e }
            catch (e: Exception) { return edit to e }
        }
        return null to null
    }
}
