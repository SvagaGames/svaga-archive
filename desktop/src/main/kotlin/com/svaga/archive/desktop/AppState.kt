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
    private var boundSession = Store.snapshot()
    private fun accountStore(session: DesktopSession) = OfflineStore(accountId = { session.userId })
    private fun repository(session: DesktopSession, offline: OfflineStore) = LibraryRepository(api, offline) { Store.same(session) && session.access != null }
    private var offlineStore = accountStore(boundSession)
    private var libraryRepository = repository(boundSession, offlineStore)
    private fun active(session: DesktopSession) = signedIn && boundSession.identity == session.identity && Store.same(session)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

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
    var libraryConflict by mutableStateOf<DesktopLibraryConflict?>(null)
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
        val expected = boundSession
        if (active(expected)) {
            runCatching { val count = api.unreadCount(); if (active(expected)) unread = count }
            if (active(expected)) runCatching { val count = api.unreadMessages(); if (active(expected)) unreadMessages = count }
        }
    }

    /** Opens a page over the current section, or switches the section. */
    fun navigate(s: Screen) = when (s) {
        is Screen.GamePage, is Screen.User, is Screen.Quest, is Screen.Predict, is Screen.ListPage, is Screen.Chat -> open(s)
        else -> go(s)
    }

    private val syncLock = Mutex()

    init {
        api.onSignedOut = { scope.launch { if (Store.access == null) signedOutLocally() } }
        if (signedIn) runCatching { restoreOffline() }.onFailure { syncError = errorText(it as? Exception ?: java.io.IOException(it)) }
    }

    private fun restoreOffline() {
        val cached = libraryRepository.cached() ?: return
        library.clear()
        library.putAll(cached.library)
        games.putAll(cached.games)
        playtime.clear()
        playtime.putAll(cached.playtime)
        pendingSyncCount = cached.pendingCount
        libraryLoaded = true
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
        if (active(boundSession)) runCatching { offlineStore.saveSnapshot(library.values, games.values, playtime.toMap()) }
    }

    fun onSignedIn() {
        signedOutLocally()
        boundSession = Store.snapshot()
        offlineStore = accountStore(boundSession)
        libraryRepository = repository(boundSession, offlineStore)
        signedIn = boundSession.access != null
        if (signedIn) runCatching { restoreOffline() }.onFailure { syncError = errorText(it as? Exception ?: java.io.IOException(it)) }
        go(Screen.Library)
    }

    private fun signedOutLocally() {
        signedIn = false
        profile = null
        library.clear()
        games.clear()
        playtime.clear()
        zoomImage = null
        unread = 0
        unreadMessages = 0
        syncError = null
        syncedAt = null
        syncing = false
        toast = null
        libraryLoaded = false
        pendingSyncCount = 0
        libraryConflict = null
        stack.clear()
    }

    internal fun accountSecurityHasPending() = syncing || offlineStore.pending().isNotEmpty()

    internal fun accountSecuritySignOut(deleted: Boolean) {
        if (!active(boundSession)) return
        if (deleted) offlineStore.clearAccountCache()
        if (Store.clearIfCurrent(boundSession)) signedOutLocally()
    }

    fun logout() = scope.launch {
        api.logout()
        if (Store.access == null) signedOutLocally()
    }

    fun refreshAll() {
        val expected = boundSession
        scope.launch { runCatching { val p = api.me(); if (active(expected)) profile = p } }
        sync()
    }

    /** Reconciles the durable local queue with the shared server library. */
    fun sync(): kotlinx.coroutines.Job {
        val expected = boundSession
        val repo = libraryRepository
        return scope.launch {
        if (!active(expected)) return@launch
        syncLock.withLock {
            if (!active(expected)) return@withLock
            syncing = true
            try {
                val result = repo.sync(games.toMap())
                if (!active(expected)) return@withLock
                library.clear()
                library.putAll(result.library)
                games.putAll(result.games)
                playtime.clear()
                playtime.putAll(result.playtime)
                pendingSyncCount = result.pendingCount
                libraryLoaded = true
                libraryConflict = result.conflict
                syncError = result.error?.let { errorText(it) }
                if (result.error == null && result.pendingCount == 0)
                    syncedAt = LocalTime.now().format(DateTimeFormatter.ofPattern("HH:mm"))
            } catch (e: Exception) {
                if (active(expected)) {
                    libraryConflict = null
                    if (!libraryLoaded) runCatching { restoreOffline() }
                    pendingSyncCount = runCatching { offlineStore.pending().size }.getOrDefault(pendingSyncCount)
                    syncError = errorText(e)
                }
            } finally {
                if (active(expected)) syncing = false
            }
        }
        }
    }

    fun resolveLibraryConflict(reviewed: DesktopLibraryConflict, keepLocal: Boolean) = scope.launch {
        syncLock.withLock {
            if (!active(boundSession) || libraryConflict?.edit?.id != reviewed.edit.id) return@withLock
            try {
                if (libraryRepository.resolveConflict(reviewed, keepLocal)) {
                    libraryConflict = null
                    restoreOffline()
                }
            } catch (e: Exception) { toast = errorText(e) }
        }
        if (signedIn) sync()
    }

    /** The local copy is saved before a request; network failures are queued instead of losing edits. */
    suspend fun update(gameId: Int, fields: JSONObject): Boolean {
        val expected = boundSession
        val repo = libraryRepository
        return try {
        syncLock.withLock {
            if (!active(expected)) return false
            val result = repo.update(gameId, fields, library.toMap(), games.toMap(), playtime.toMap())
            if (!active(expected)) return false
            if (result.item == null) library.remove(gameId) else library[gameId] = result.item
            pendingSyncCount = result.pendingCount
            if (result.queued) { toast = L.a("offline_banner"); sync() }
        }
        true
    } catch (e: Exception) {
        if (active(expected)) toast = errorText(e)
        false
    }
    }

    suspend fun remove(gameId: Int): Boolean {
        val expected = boundSession
        val repo = libraryRepository
        return try {
        syncLock.withLock {
            if (!active(expected)) return false
            val result = repo.remove(gameId, library.toMap(), games.toMap(), playtime.toMap())
            if (!active(expected)) return false
            library.remove(gameId)
            pendingSyncCount = result.pendingCount
            if (result.queued) { toast = L.a("offline_banner"); sync() }
        }
        true
    } catch (e: Exception) {
        if (active(expected)) toast = errorText(e)
        false
    }
    }

    suspend fun setHours(gameId: Int, hours: Double): Boolean {
        val expected = boundSession
        val repo = libraryRepository
        return try {
        syncLock.withLock {
            if (!active(expected)) return false
            val result = repo.setHours(gameId, hours, library.toMap(), games.toMap(), playtime.toMap())
            if (!active(expected)) return false
            if (hours > 0) playtime[gameId] = (hours * 3600).toLong() else playtime.remove(gameId)
            pendingSyncCount = result.pendingCount
            if (result.queued) { toast = L.a("offline_banner"); sync() }
        }
        true
    } catch (e: Exception) {
        if (active(expected)) toast = errorText(e)
        false
    }
    }
}
