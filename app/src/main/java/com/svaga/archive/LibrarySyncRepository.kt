package com.svaga.archive

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.json.JSONObject
import java.io.IOException

data class AndroidLibraryConflict(val edit: PendingEdit, val server: LibraryItem?)

/** Result of one attempt to replay all durable library and playtime mutations. */
internal data class LibraryFlushResult(
    val library: Map<Int, LibraryItem>,
    val offline: Boolean,
    val pendingCount: Int,
    val playtimeChanged: Boolean,
    val sentAny: Boolean,
    val blockedByError: ApiException? = null,
    val conflict: AndroidLibraryConflict? = null,
)

/**
 * Owns Android's durable library snapshot and ordered mutation replay.
 *
 * The UI remains responsible for presenting state and handling account-wide
 * authentication errors. This repository only coordinates the local store and
 * the narrow LibraryApi contract.
 */
internal class LibrarySyncRepository(
    private val api: LibraryApi,
    private val store: OfflineStore,
) {
    private val flushMutex = Mutex()

    /** Applies unacknowledged local edits over a server or cached snapshot. */
    fun applyPending(items: Collection<LibraryItem>): Map<Int, LibraryItem> {
        val map = items.associateBy { it.gameId }.toMutableMap()
        store.pending().forEach { pending ->
            val current = map[pending.gameId]
                ?: LibraryItem(pending.gameId, null, null, null, false, "")
            map[pending.gameId] = current.withEdit(pending.fields)
        }
        return map
    }

    /** Fetches a fresh server snapshot, persists it, then overlays pending local edits. */
    suspend fun loadLibrary(): Map<Int, LibraryItem> {
        val generation = store.generation
        return flushMutex.withLock {
            checkGeneration(generation)
            val envelope = api.libraryState()
            checkGeneration(generation)
            store.saveServerLibrary(envelope)
            applyPending(envelope.items)
        }
    }

    private fun checkGeneration(generation: Long) {
        if (store.generation != generation) throw CancellationException("Library account changed")
    }

    suspend fun resolveConflict(conflict: AndroidLibraryConflict, keepLocal: Boolean): Map<Int, LibraryItem>? {
        val generation = store.generation
        return flushMutex.withLock {
            checkGeneration(generation)
            if (!store.resolveConflict(conflict.edit, conflict.server, keepLocal)) null
            else applyPending(store.loadLibrary())
        }
    }

    /**
     * Replays playtime totals and then library edits in durable order.
     * A mutation is removed only after the server acknowledges it. Confirmed
     * entries are snapshotted even when a later entry fails, so a process restart
     * cannot lose already-acknowledged progress.
     */
    suspend fun flushPending(
        currentLibrary: Map<Int, LibraryItem>,
        wasOffline: Boolean,
    ): LibraryFlushResult {
        val generation = store.generation
        return flushMutex.withLock {
        checkGeneration(generation)
        var updatedLibrary = currentLibrary
        var isOffline = wasOffline

        val originalHours = store.pendingHours()
        val hours = originalHours.toMutableMap()
        for ((gameId, value) in hours.toMap()) {
            try {
                api.setPlaytimeTotal(gameId, value)
                checkGeneration(generation)
                hours.remove(gameId)
                isOffline = false
            } catch (error: CancellationException) {
                throw error
            } catch (_: IOException) {
                isOffline = true
                break
            } catch (error: ApiException) {
                checkGeneration(generation)
                if (error.http == 0 || error.http == 401 || (error.http == 403 && error.code == "banned") || error.http >= 500 || error.http == 429) break
                hours.remove(gameId) // the server rejected this value permanently
            }
        }
        val playtimeChanged = originalHours.size != hours.size
        checkGeneration(generation)
        // Preserve a newer value entered during a suspended network request.
        val latestHours = store.pendingHours().toMutableMap()
        originalHours.forEach { (id, value) ->
            if (!hours.containsKey(id) && latestHours[id] == value) latestHours.remove(id)
        }
        store.setPendingHours(latestHours)

        var pending = store.pending()
        var pendingCount = pending.size
        var sentAny = false
        var blockedByError: ApiException? = null
        var stopReplay = false
        var conflict: AndroidLibraryConflict? = null

        while (pending.isNotEmpty()) {
            val entry = pending.first()
            val serializedFields = entry.fields.toString()
            try {
                val body = JSONObject(serializedFields).put("at", entry.at)
                if (entry.baseRevision != null) {
                    val envelope = api.libraryState()
                    checkGeneration(generation)
                    if (!envelope.conditionalWrites) throw ApiException("conditional_writes_unavailable", 409)
                }
                val updated = api.updateLibraryConditional(entry.gameId, body, entry.baseRevision)
                checkGeneration(generation)
                store.acknowledge(entry, updated)
                updatedLibrary = updatedLibrary + (entry.gameId to updated)
                sentAny = true
                isOffline = false
            } catch (error: CancellationException) {
                throw error
            } catch (_: IOException) {
                isOffline = true
                stopReplay = true
            } catch (error: ApiException) {
                checkGeneration(generation)
                when {
                    error.code == "library_conflict" && entry.baseRevision != null -> {
                        blockedByError = error
                        stopReplay = true
                        try {
                            val envelope = api.libraryState()
                            checkGeneration(generation)
                            if (envelope.conditionalWrites && store.pending().firstOrNull()?.id == entry.id)
                                conflict = AndroidLibraryConflict(entry, envelope.items.firstOrNull { it.gameId == entry.gameId })
                        } catch (e: CancellationException) { throw e }
                        catch (_: Exception) { /* Keep the queue until the current server row can be reviewed. */ }
                    }
                    error.http == 404 && entry.fields.has("plannedOn") -> {
                        // A client may be updated before the platform-plan route exists.
                        // Retain the queued data for a later retry rather than discarding it.
                        blockedByError = error
                        stopReplay = true
                    }
                    entry.baseRevision != null -> {
                        blockedByError = error
                        stopReplay = true
                    }
                    error.http == 0 || error.http == 401 || (error.http == 403 && error.code == "banned") -> {
                        blockedByError = error
                        stopReplay = true
                    }
                    error.http >= 500 || error.http == 429 -> stopReplay = true
                    // Other 4xx responses are permanent validation/policy failures.
                    // Drop only this rejected mutation so later entries can proceed.
                }
            }

            if (stopReplay) break

            // Do not erase a newer edit that arrived while this request was in flight.
            val latest = store.pending().toMutableList()
            val index = latest.indexOfFirst { it.id == entry.id }
            if (index >= 0 && latest[index].fields.toString() == serializedFields) {
                latest.removeAt(index)
            }
            store.setPending(latest)
            pending = latest
            pendingCount = latest.size
        }

        checkGeneration(generation)
        LibraryFlushResult(
            library = applyPending(updatedLibrary.values),
            offline = isOffline,
            pendingCount = pendingCount,
            playtimeChanged = playtimeChanged,
            sentAny = sentAny,
            blockedByError = blockedByError,
            conflict = conflict,
        )
        }
    }
}
