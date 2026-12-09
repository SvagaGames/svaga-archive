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

    fun remember(list: List<Game>) = list.forEach { games[it.id] = it }

    fun onSignedIn() {
        signedIn = true
        go(Screen.Library)
    }

    private fun signedOutLocally() {
        signedIn = false
        profile = null
        library.clear()
        playtime.clear()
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

    /** Pulls the library from the server; games we have not seen yet are fetched in batches. */
    fun sync() = scope.launch {
        if (!signedIn) return@launch
        syncLock.withLock {
            syncing = true
            try {
                val items = api.library()
                val ids = items.map { it.gameId }.toSet()
                library.keys.filter { it !in ids }.forEach { library.remove(it) }
                items.forEach { library[it.gameId] = it }
                val missing = ids.filter { it !in games }
                if (missing.isNotEmpty()) remember(api.gamesByIds(missing))
                runCatching { api.playtime() }.onSuccess { pt -> playtime.clear(); playtime.putAll(pt) }
                libraryLoaded = true
                syncError = null
                syncedAt = LocalTime.now().format(DateTimeFormatter.ofPattern("HH:mm"))
            } catch (e: Exception) {
                syncError = errorText(e)
            } finally {
                syncing = false
            }
        }
    }

    /** Changes a library entry on the server and here; returns false on error (shown as a toast). */
    suspend fun update(gameId: Int, fields: JSONObject): Boolean = try {
        val r = api.updateLibrary(gameId, fields)
        if (r.status == null && r.rating == null && r.note == null && !r.favorite) library.remove(gameId) else library[gameId] = r
        true
    } catch (e: Exception) {
        toast = errorText(e)
        false
    }

    suspend fun remove(gameId: Int): Boolean = try {
        api.removeFromLibrary(gameId)
        library.remove(gameId)
        true
    } catch (e: Exception) {
        toast = errorText(e)
        false
    }

    suspend fun setHours(gameId: Int, hours: Double): Boolean = try {
        playtime[gameId] = api.setPlaytimeTotal(gameId, hours)
        true
    } catch (e: Exception) {
        toast = errorText(e)
        false
    }
}
