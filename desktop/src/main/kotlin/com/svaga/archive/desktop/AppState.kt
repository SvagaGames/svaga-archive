package com.svaga.archive.desktop

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.json.JSONObject
import java.time.LocalTime
import java.time.format.DateTimeFormatter

sealed class Screen {
    data object Catalog : Screen()
    data object Library : Screen()
    data object Profile : Screen()
    data object Achievements : Screen()
    data object Settings : Screen()
    data object Season : Screen()
    data object Bingo : Screen()
    data object Friends : Screen()
    data object Events : Screen()
    data class GamePage(val id: Int) : Screen()
    data class User(val id: String) : Screen()
    data class Quest(val id: String) : Screen()
    data class Predict(val id: String) : Screen()
    data class ListPage(val id: Long) : Screen()
    data class SeriesPage(val id: Int) : Screen()
    data object Quiz : Screen()
    data object Wheel : Screen()
    data object Year : Screen()
    data object Diary : Screen()
    data object Holiday : Screen()
    data object Collection : Screen()
    data object Lists : Screen()
    data object Notifications : Screen()
    data object Comments : Screen()
    data object Messages : Screen()
    data object News : Screen()
    data object Integrations : Screen()
    data object Flair : Screen()
    data object Creator : Screen()
    data class Chat(val userId: String) : Screen()
}

/** Everything the window shows; the library is kept in sync with the server (and so with the phone). */
class AppState {
    val api = Api()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var offlineUserId = Store.userId
    private var offlineStore = OfflineStore(AppDirs.cache, offlineUserId)

    var signedIn by mutableStateOf(Store.access != null)
        private set
    var profile by mutableStateOf<Profile?>(null)
    /** A picture shown over the whole window (a Journal cover); null when closed. */
    var zoomImage by mutableStateOf<String?>(null)

    /** Library entries by game id. */
    val library = mutableStateMapOf<Int, LibraryItem>()
    /** Catalog data of games we have seen. */
    val games = mutableStateMapOf<Int, Game>()
    val playtime = mutableStateMapOf<Int, Long>()
    var libraryLoaded by mutableStateOf(false)
        private set
    var syncing by mutableStateOf(false)
        private set
    var syncedAt by mutableStateOf<String?>(null)
        private set
    var syncError by mutableStateOf<String?>(null)
        private set
    var pendingSyncCount by mutableStateOf(0)
        private set

    // navigation: a main section plus a stack of opened games
    var section by mutableStateOf<Screen>(Screen.Library)
        private set
    val stack = mutableStateListOf<Screen>()
    val current: Screen get() = stack.lastOrNull() ?: section

    var toast by mutableStateOf<String?>(null)
    var unread by mutableStateOf(0)
    var unreadMessages by mutableStateOf(0)
    val isCreator: Boolean get() = profile?.role == "creator"
    val isStaff: Boolean get() = profile?.role == "creator" || profile?.role == "moderator"

    fun checkUnread() = scope.launch {
        if (signedIn) {
            runCatching { unread = api.unreadCount() }
            runCatching { unreadMessages = api.unreadMessages() }
        }
    }

    /** Opens a page over the current section, or switches the section. */
    fun navigate(s: Screen) = when (s) {
        is Screen.GamePage, is Screen.User, is Screen.Quest, is Screen.Predict, is Screen.ListPage, is Screen.Chat -> open(s)
        else -> go(s)
    }

    private val syncLock = Mutex()

    init {
        restoreOffline()
        api.onSignedOut = { scope.launch { signedOutLocally() } }
    }

    fun go(s: Screen) {
        Sections.opened(s)
        section = s
        stack.clear()
    }

    fun open(s: Screen) {
        Sections.opened(s)
        if (stack.lastOrNull() != s) stack.add(s)
    }

    /** Opens the catalog filtered by a platform (from a console jubilee). */
    fun catalogPlatform(id: Int) {
        CatalogMemory.pendingPlatform = id
        CatalogMemory.query = ""
        go(Screen.Catalog)
    }

    fun back() {
        if (stack.isNotEmpty()) stack.removeAt(stack.size - 1)
    }

    fun remember(list: List<Game>) {
        list.forEach { games[it.id] = it }
        persistOffline()
    }

    private fun ensureOfflineAccount() {
        if (offlineUserId == Store.userId) return
        offlineUserId = Store.userId
        offlineStore = OfflineStore(AppDirs.cache, offlineUserId)
        library.clear()
        games.clear()
        playtime.clear()
        libraryLoaded = false
        pendingSyncCount = 0
        restoreOffline()
    }

    private fun restoreOffline() {
        runCatching { offlineStore.load() }.onSuccess { snapshot ->
            library.clear()
            games.clear()
            playtime.clear()
            snapshot.library.forEach { library[it.gameId] = it }
            snapshot.games.forEach { games[it.id] = it }
            playtime.putAll(snapshot.playtime)
            val pending = offlineStore.pendingLibrary()
            val visible = applyPendingLibraryChanges(library.values.toList(), pending)
            library.clear()
            visible.forEach { library[it.gameId] = it }
            offlineStore.pendingHours().forEach { (id, hours) ->
                if (hours > 0) playtime[id] = (hours * 3600.0).toLong() else playtime.remove(id)
            }
            libraryLoaded = snapshot.hasLibrary
            pendingSyncCount = pending.size + offlineStore.pendingHours().size
        }
    }

    private fun persistOffline() {
        runCatching { offlineStore.saveSnapshot(library.values.toList(), games.values.toList(), playtime.toMap()) }
            .onFailure { syncError = errorText(it) }
    }

    fun onSignedIn() {
        ensureOfflineAccount()
        signedIn = true
        go(Screen.Library)
        sync()
    }

    private fun signedOutLocally() {
        signedIn = false
        profile = null
        library.clear()
        games.clear()
        playtime.clear()
        pendingSyncCount = 0
        libraryLoaded = false
        stack.clear()
    }

    fun logout() = scope.launch {
        api.logout()
        signedOutLocally()
    }

    fun refreshAll() {
        scope.launch { runCatching { profile = api.me() } }
        sync()
    }

    /** Sends durable offline edits before pulling. Failed edits remain queued and visible locally. */
    private suspend fun flushOfflineQueue(): String? {
        for (change in offlineStore.pendingLibrary()) {
            try {
                if (change.deleted) api.removeFromLibrary(change.gameId)
                else api.updateLibrary(change.gameId, JSONObject(change.fields.toString()).put("at", change.at))
                offlineStore.acknowledgeLibrary(change.gameId, change.at)
                pendingSyncCount = offlineStore.pendingLibrary().size + offlineStore.pendingHours().size
            } catch (e: Exception) {
                return errorText(e)
            }
        }
        for ((gameId, hours) in offlineStore.pendingHours()) {
            try {
                api.setPlaytimeTotal(gameId, hours)
                offlineStore.acknowledgeHours(gameId, hours)
                pendingSyncCount = offlineStore.pendingLibrary().size + offlineStore.pendingHours().size
            } catch (e: Exception) {
                return errorText(e)
            }
        }
        return null
    }

    /** Pulls the server copy after queued edits are acknowledged; local progress is never discarded on failure. */
    fun sync() = scope.launch {
        if (!signedIn) return@launch
        ensureOfflineAccount()
        syncLock.withLock {
            syncing = true
            try {
                val queueError = flushOfflineQueue()
                if (queueError != null) {
                    syncError = queueError
                    libraryLoaded = libraryLoaded || offlineStore.load().hasLibrary
                    return@withLock
                }
                val items = api.library()
                val map = items.associateBy { it.gameId }.toMutableMap()
                val pending = offlineStore.pendingLibrary()
                val merged = applyPendingLibraryChanges(map.values, pending)
                map.clear()
                merged.forEach { map[it.gameId] = it }
                library.clear()
                library.putAll(map)
                val ids = map.keys
                val missing = ids.filter { it !in games }
                if (missing.isNotEmpty()) runCatching { remember(api.gamesByIds(missing)) }
                runCatching { api.playtime() }.onSuccess { pt ->
                    playtime.clear()
                    playtime.putAll(pt)
                    offlineStore.pendingHours().forEach { (id, hours) ->
                        if (hours > 0) playtime[id] = (hours * 3600.0).toLong() else playtime.remove(id)
                    }
                }
                libraryLoaded = true
                syncError = null
                syncedAt = LocalTime.now().format(DateTimeFormatter.ofPattern("HH:mm"))
                pendingSyncCount = offlineStore.pendingLibrary().size + offlineStore.pendingHours().size
                persistOffline()
            } catch (e: Exception) {
                syncError = errorText(e)
                // Keep the last known snapshot and queued edits available for the next retry.
                libraryLoaded = libraryLoaded || offlineStore.load().hasLibrary
            } finally {
                syncing = false
            }
        }
    }

    /** Library edits are persisted locally first, then delivered to the server when possible. */
    suspend fun update(gameId: Int, fields: JSONObject): Boolean {
        if (!signedIn) return false
        ensureOfflineAccount()
        return try {
            val now = System.currentTimeMillis()
            offlineStore.enqueueUpdate(gameId, fields, now)
            val current = library[gameId] ?: LibraryItem(gameId, null, null, null, false, "")
            val edited = current.withOfflineEdit(fields, now)
            if (edited.status == null && edited.rating == null && edited.note == null && !edited.favorite) library.remove(gameId)
            else library[gameId] = edited
            pendingSyncCount = offlineStore.pendingLibrary().size + offlineStore.pendingHours().size
            persistOffline()
            sync()
            true
        } catch (e: Exception) {
            toast = errorText(e)
            false
        }
    }

    suspend fun remove(gameId: Int): Boolean {
        if (!signedIn) return false
        ensureOfflineAccount()
        return try {
            offlineStore.enqueueDelete(gameId)
            library.remove(gameId)
            pendingSyncCount = offlineStore.pendingLibrary().size + offlineStore.pendingHours().size
            persistOffline()
            sync()
            true
        } catch (e: Exception) {
            toast = errorText(e)
            false
        }
    }

    suspend fun setHours(gameId: Int, hours: Double): Boolean {
        if (!signedIn || !hours.isFinite() || hours < 0.0) return false
        ensureOfflineAccount()
        return try {
            if (hours > 0) playtime[gameId] = (hours * 3600.0).toLong() else playtime.remove(gameId)
            offlineStore.enqueueHours(gameId, hours)
            pendingSyncCount = offlineStore.pendingLibrary().size + offlineStore.pendingHours().size
            persistOffline()
            sync()
            true
        } catch (e: Exception) {
            toast = errorText(e)
            false
        }
    }
}
