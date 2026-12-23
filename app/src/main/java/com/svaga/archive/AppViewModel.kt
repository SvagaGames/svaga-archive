package com.svaga.archive

import android.app.Application
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.ExifInterface
import android.net.Uri
import android.content.Intent
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.IOException

/** Pop-up about a fresh achievement or a new level. */
data class UiToast(val kind: String, val code: String, val tier: Int, val sp: Int, val level: Int)

/** Intent extra: the id of a game page to open (from the widget or a notification). */
const val EXTRA_OPEN_GAME = "svaga_open_game"
/** Intent extra: open the chat with this user (from a message notification). */
const val EXTRA_OPEN_CHAT = "svaga_open_chat"

class AppViewModel(app: Application) : AndroidViewModel(app) {
    private val store = TokenStore(app)
    internal val api = ApiClient(store)
    val extras by lazy { Extras(this) }
    val play by lazy { Play(this) }
    val flair by lazy { Flair(this) }
    val chat by lazy { Chat(this) }

    // ---------- play session timer ----------
    var session by mutableStateOf(SessionTimer.current(app))
        private set
    /** A session longer than 12 hours: the player decides what to count. */
    var longSession by mutableStateOf<Pair<PlaySession, Long>?>(null)

    fun startSession(gameId: Int, name: String) {
        if (!loggedIn) {
            askAccount = true
            return
        }
        session = SessionTimer.start(getApplication(), gameId, name)
        val st = library[gameId]?.status
        if (st == null || st == "backlog") setStatus(gameId, "playing")
    }

    fun stopSession() {
        val r = SessionTimer.stop(getApplication())
        session = null
        if (r == null) return
        if (r.second > SessionTimer.MAX_SECONDS) {
            longSession = r
            return
        }
        addSessionTime(r.first.gameId, r.second)
    }

    fun addSessionTime(gameId: Int, seconds: Long) {
        longSession = null
        if (seconds < 60) {
            showNotice(R.string.session_too_short)
            return
        }
        val total = (playtimeByGame[gameId] ?: 0L) + seconds
        setHoursOffline(gameId, total / 3600.0)
        showNotice(R.string.session_added)
    }

    /** Monthly drops (frames, backgrounds, badges, level names): loaded at start, kept on the phone. */
    fun loadDrops() {
        viewModelScope.launch {
            try { Drops.save(getApplication(), api.dropsRaw()) } catch (e: CancellationException) { throw e } catch (e: Exception) { /* the saved copy is used */ }
        }
    }

    /** Unread private messages (badge on the chat button). */
    var unreadMessages by mutableStateOf(0)
    private val settings = app.getSharedPreferences("svaga_settings", Context.MODE_PRIVATE)
    internal val offlineStore = OfflineStore(app, initialAccount = store.userId.takeIf { store.access != null }.orEmpty())
    private val librarySyncRepository = LibrarySyncRepository(api, offlineStore)

    var loggedIn by mutableStateOf(store.access != null)
        private set

    /** Looking around without an account: catalog, game pages, statistics, news. */
    var guest by mutableStateOf(store.access == null && app.getSharedPreferences("svaga_settings", Context.MODE_PRIVATE).getBoolean("guest", false))
        private set
    /** A guest tried something that needs an account: the app offers to sign in. */
    var askAccount by mutableStateOf(false)

    fun enterGuest() {
        guest = true
        settings.edit().putBoolean("guest", true).apply()
        loadPlatforms()
    }

    /** Back to the sign-in screen (from guest mode). */
    fun leaveGuest() {
        askAccount = false
        guest = false
        settings.edit().putBoolean("guest", false).apply()
    }
    var email by mutableStateOf(store.email)
        private set
    var displayName by mutableStateOf(store.displayName)
        private set
    var userId by mutableStateOf(store.userId)
        private set
    var createdAt by mutableStateOf(store.createdAt)
        private set
    var avatarVersion by mutableStateOf(store.avatarVersion)
        private set
    var role by mutableStateOf(store.role)
        private set
    var libraryPublic by mutableStateOf(true)
        private set
    var notifyComeback by mutableStateOf(true)
    var sp by mutableStateOf(0)
        private set
    var level by mutableStateOf(1)
        private set
    var profileBusy by mutableStateOf(false)
        private set
    var profileError by mutableStateOf<Int?>(null)
        private set
    var ach by mutableStateOf<AchievementsResult?>(null)
        private set
    val comments = mutableStateMapOf<Int, List<Comment>>()
    val gameStats = mutableStateMapOf<Int, GameStats>()
    var commentError by mutableStateOf<Int?>(null)
        private set

    var authBusy by mutableStateOf(false)
        private set
    var authError by mutableStateOf<Int?>(null)
        private set
    var bannedReason by mutableStateOf<String?>(null)
        private set
    var resetStage by mutableStateOf(0)
        private set
    var resetMail by mutableStateOf(true)
        private set

    var section by mutableStateOf("popular")
        private set
    var filter by mutableStateOf(GameFilter())
        private set
    var libFilter by mutableStateOf(GameFilter())
        private set
    var gridMode by mutableStateOf(settings.getBoolean("grid_mode", true))
        private set
    var browse by mutableStateOf<List<Game>>(emptyList())
        private set
    var browseLoading by mutableStateOf(false)
        private set
    var browseLoaded by mutableStateOf(false)
        private set
    var canLoadMore by mutableStateOf(false)
        private set
    var listError by mutableStateOf(false)
        private set
    var listErrorRes by mutableStateOf(R.string.err_network)
        private set

    var searchResults by mutableStateOf<List<Game>?>(null)
        private set
    var searching by mutableStateOf(false)
        private set

    var library by mutableStateOf<Map<Int, LibraryItem>>(emptyMap())
        private set
    val gamesCache = mutableStateMapOf<Int, Game>()
    val translations = mutableStateMapOf<String, String>()
    /** Keys "id:lang" being translated right now, and the error shown under the description when it failed. */
    val translating = mutableStateMapOf<String, Boolean>()
    val translationErrors = mutableStateMapOf<String, Int>()
    val related = mutableStateMapOf<Int, Related>()
    val similar = mutableStateMapOf<Int, Similar>()
    val series = mutableStateMapOf<Int, Series>()
    val ruList = mutableStateMapOf<Int, List<RuTranslation>>()

    var platforms by mutableStateOf<List<Platform>>(emptyList())
        private set
    var pinnedPlatforms by mutableStateOf<List<Platform>>(emptyList())
        private set
    var hideAdded by mutableStateOf(settings.getBoolean("hide_added", false))
        private set

    var offline by mutableStateOf(false)
        private set
    var pendingCount by mutableStateOf(offlineStore.pending().size)
        private set
    var libraryConflict by mutableStateOf<AndroidLibraryConflict?>(null)
        private set
    var libraryConflictBusy by mutableStateOf(false)
        private set

    var toast by mutableStateOf<UiToast?>(null)
        private set
    private val toastQueue = ArrayDeque<UiToast>()
    var notice by mutableStateOf<Int?>(null)
        private set
    var unread by mutableStateOf(0)
        private set
    var notifications by mutableStateOf<List<NotificationItem>>(emptyList())
        private set

    var people by mutableStateOf<List<Person>>(emptyList())
        private set
    var friends by mutableStateOf(FriendsResult(emptyList(), emptyList(), emptyList()))
        private set
    var viewedProfile by mutableStateOf<PublicProfile?>(null)
        private set
    var viewedComments by mutableStateOf<List<Comment>>(emptyList())
        private set
    private var peopleJob: Job? = null
    private var lastPeopleQuery = ""
    /** All players: new (by registration), random (shuffled, the same order while paging) or name. */
    var peopleSort by mutableStateOf("new")
        private set
    var peopleTotal by mutableStateOf(0)
        private set
    var peopleHasMore by mutableStateOf(false)
        private set
    private var peopleOffset = 0
    private var peopleSeed = java.lang.Long.toString(System.currentTimeMillis(), 36)
    /** The friends of a viewed profile. */
    var viewedFriends by mutableStateOf<List<Person>?>(null)
        private set

    var feed by mutableStateOf<List<Comment>>(emptyList())
        private set
    var feedLoading by mutableStateOf(false)
        private set
    var feedMore by mutableStateOf(false)
        private set
    var myComments by mutableStateOf<List<Comment>>(emptyList())
        private set

    var stats by mutableStateOf<StatsResult?>(null)
        private set
    var statsPeriod by mutableStateOf("week")
        private set

    var adminUsers by mutableStateOf<List<AdminUser>>(emptyList())
        private set
    var adminCode by mutableStateOf<Pair<String, String>?>(null)
        private set

    var addBusy by mutableStateOf(false)
        private set
    var addError by mutableStateOf<Int?>(null)
        private set
    var addDuplicates by mutableStateOf<List<Game>>(emptyList())
        private set
    var ruError by mutableStateOf<Int?>(null)
        private set

    private var searchJob: Job? = null
    private var browseJob: Job? = null
    private var bgJob: Job? = null

    // ---------- redesign: home rows, release calendar, activity, play time, friends' feed, news ----------
    /** Horizontal rows on the home screen, by catalog section. */
    val homeRows = mutableStateMapOf<String, List<Game>>()
    var homeRowsError by mutableStateOf(false)
        private set

    fun loadHomeRows(force: Boolean = false) {
        listOf("popular", "svaga", "new", "top", "retro").forEach { key ->
            if (!force && homeRows.containsKey(key)) return@forEach
            viewModelScope.launch {
                try {
                    val r = api.browse(key, null, null, null, null, null, 0)
                    r.items.forEach { gamesCache[it.id] = it }
                    homeRows[key] = r.items
                    homeRowsError = false
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    homeRowsError = true
                    handle(e)
                }
            }
        }
    }

    /** Upcoming releases for the calendar (catalog section "upcoming"). */
    var upcoming by mutableStateOf<List<Game>>(emptyList())
        private set
    var upcomingLoading by mutableStateOf(false)
        private set
    var upcomingMore by mutableStateOf(false)
        private set

    fun loadUpcoming(append: Boolean = false) {
        if (upcomingLoading || (append && !upcomingMore)) return
        viewModelScope.launch {
            upcomingLoading = true
            try {
                val r = api.browse("upcoming", null, null, null, null, null, if (append) upcoming.size else 0)
                r.items.forEach { gamesCache[it.id] = it }
                upcoming = if (append) upcoming + r.items.filter { g -> upcoming.none { it.id == g.id } } else r.items
                upcomingMore = r.rawCount >= 30
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                handle(e)
            } finally {
                upcomingLoading = false
            }
        }
    }

    /** Own activity per day (null: not loaded yet or the server is older than 0.8.0). */
    var activity by mutableStateOf<List<ActivityDay>?>(null)
        private set
    var viewedActivity by mutableStateOf<List<ActivityDay>?>(null)
        private set

    /** Friends added, comments and likes for "My events" (the library part comes from the library itself). */
    var myEvents by mutableStateOf<List<MyEvent>>(emptyList())
        private set

    fun loadMyEvents() {
        viewModelScope.launch {
            try {
                val ev = api.myEvents(20)
                val missing = ev.mapNotNull { it.gameId }.distinct().filter { !gamesCache.containsKey(it) }
                if (missing.isNotEmpty()) api.gamesByIds(missing).forEach { gamesCache[it.id] = it }
                myEvents = ev
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // the profile works without them
            }
        }
    }

    fun loadActivity() {
        loadMyEvents()
        viewModelScope.launch {
            try {
                activity = api.activity(null, 182)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                handle(e)
            }
        }
    }

    fun loadActivityOf(id: String) {
        viewedActivity = null
        viewModelScope.launch {
            try {
                viewedActivity = api.activity(id, 182)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                handle(e)
            }
        }
    }

    /** Total play time in seconds (null: unknown). */
    var playSeconds by mutableStateOf<Long?>(null)
        private set
    val playtimeByGame = mutableStateMapOf<Int, Long>()

    fun loadPlaytime() {
        viewModelScope.launch {
            try {
                if (!loggedIn || !offlineStore.ownsAccount(store.userId)) return@launch
                val generation = offlineStore.generation
                val r = api.playtime()
                if (!loggedIn || generation != offlineStore.generation || !offlineStore.ownsAccount(store.userId)) return@launch
                playSeconds = r.totalSeconds
                playtimeByGame.clear()
                r.items.forEach { playtimeByGame[it.gameId] = it.seconds }
                // hours typed in offline win until they are sent
                offlineStore.pendingHours().forEach { (g, h) -> if (h > 0) playtimeByGame[g] = (h * 3600).toLong() else playtimeByGame.remove(g) }
                offlineStore.savePlaytime(playtimeByGame.toMap(), playSeconds ?: 0L)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                handle(e)
            }
        }
    }

    var friendFeed by mutableStateOf<List<FriendEvent>>(emptyList())
        private set
    var friendFeedLoading by mutableStateOf(false)
        private set
    var friendFeedMore by mutableStateOf(false)
        private set
    var friendFeedLoaded by mutableStateOf(false)
        private set

    fun loadFriendFeed(append: Boolean = false) {
        if (friendFeedLoading) return
        viewModelScope.launch {
            friendFeedLoading = true
            try {
                val list = api.friendsFeed(if (append) friendFeed.size else 0)
                friendFeed = if (append) friendFeed + list else list
                friendFeedMore = list.size >= 30
                val missing = list.map { it.gameId }.distinct().filter { !gamesCache.containsKey(it) }
                missing.chunked(50).forEach { chunk -> api.gamesByIds(chunk).forEach { gamesCache[it.id] = it } }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                handle(e)
            } finally {
                friendFeedLoading = false
                friendFeedLoaded = true
            }
        }
    }

    var news by mutableStateOf<List<NewsItem>>(emptyList())
        private set
    var newsLoading by mutableStateOf(false)
        private set
    var newsMore by mutableStateOf(false)
        private set
    var newsLoaded by mutableStateOf(false)
        private set
    var newsError by mutableStateOf<Int?>(null)

    var newsQuery by mutableStateOf("")
        private set
    var newsCategory by mutableStateOf<String?>(null)
        private set
    var newsParts by mutableStateOf<String?>(null)
        private set
    private var newsSearchJob: kotlinx.coroutines.Job? = null

    /** The Journal's filters: a word or a number, a section, or all parts of one cycle. */
    fun setNewsFilter(q: String = newsQuery, category: String? = newsCategory, parts: String? = newsParts) {
        newsQuery = q; newsCategory = category; newsParts = parts
        newsSearchJob?.cancel()
        newsSearchJob = viewModelScope.launch {
            kotlinx.coroutines.delay(300)
            newsLoading = false
            loadNews()
        }
    }

    fun loadNews(append: Boolean = false) {
        if (newsLoading) return
        viewModelScope.launch {
            newsLoading = true
            try {
                val list = api.news(if (append) news.size else 0, newsQuery, newsCategory, newsParts)
                news = if (append) news + list else list
                newsMore = list.size >= 20
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                handle(e)
            } finally {
                newsLoading = false
                newsLoaded = true
            }
        }
    }

    fun postNews(title: String, body: String, imageUrl: String, category: String = "news", partsTitle: String = "", part: Int? = null, onDone: () -> Unit) {
        newsError = null
        viewModelScope.launch {
            try {
                val item = api.postNews(title.trim(), body.trim(), imageUrl.trim().ifBlank { null }, category, partsTitle.trim().ifBlank { null }, part)
                news = listOf(item) + news
                onDone()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                newsError = errorRes(e)
                handle(e)
            }
        }
    }

    fun replaceNews(n: NewsItem) {
        news = news.map { if (it.id == n.id) n else it }
    }

    /** Heart on a news item: optimistic, then the server's count. */
    fun toggleNewsLike(n: NewsItem, onChange: (NewsItem) -> Unit = {}) {
        val want = !n.liked
        val opt = n.copy(liked = want, likes = (n.likes + if (want) 1 else -1).coerceAtLeast(0))
        replaceNews(opt)
        onChange(opt)
        viewModelScope.launch {
            try {
                val likes = api.setNewsLike(n.id, want)
                val fixed = opt.copy(likes = likes)
                replaceNews(fixed)
                onChange(fixed)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                replaceNews(n)
                onChange(n)
                handle(e)
            }
        }
    }

    fun deleteNews(id: Long) {
        viewModelScope.launch {
            try {
                api.deleteNews(id)
                news = news.filter { it.id != id }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                handle(e)
            }
        }
    }

    init {
        if (loggedIn) {
            restoreAccountCache()
            loadAll()
        } else if (guest) {
            loadPlatforms()
        }
        Drops.load(app)
        loadDrops()
    }

    private fun restoreAccountCache() {
        if (!offlineStore.ownsAccount(store.userId)) return
        gamesCache.clear()
        playtimeByGame.clear()
        offlineStore.loadGames().forEach { gamesCache[it.id] = it }
        library = offlineStore.loadLibrary().associateBy { it.gameId }
        playtimeByGame.putAll(offlineStore.loadPlaytime())
        offlineStore.pendingHours().forEach { (g, h) -> if (h > 0) playtimeByGame[g] = (h * 3600).toLong() else playtimeByGame.remove(g) }
        playSeconds = offlineStore.playtimeTotal().takeIf { it > 0 }
        applyPendingToLibrary()
        pendingCount = offlineStore.pending().size + offlineStore.pendingHours().size
    }

    // ---------- auth ----------
    fun login(email: String, password: String) = auth { api.login(email, password) }

    fun register(email: String, password: String, name: String) = auth { api.register(email, password, name) }

    // ---------- Svaga ID ----------
    var providers by mutableStateOf<List<String>>(emptyList())
        private set
    var pausedProviders by mutableStateOf<List<String>>(emptyList())
        private set
    var identities by mutableStateOf<IdentitiesResult?>(null)
        private set

    /** The Telegram bot's @name (sign-in through Telegram), null when the server has no bot. */
    var tgBot by mutableStateOf<String?>(null)
        private set
    /** The MAX bot name used for sign-in through the MAX Mini App. */
    var maxBot by mutableStateOf<String?>(null)
        private set
    /** The code being confirmed in Telegram right now ("ABCD-EFGH"), null when not waiting. */
    var tgCode by mutableStateOf<String?>(null)
        private set
    private var tgJob: Job? = null
    /** The code being confirmed in MAX right now ("ABCD-EFGH"), null when not waiting. */
    var maxCode by mutableStateOf<String?>(null)
        private set
    private var maxJob: Job? = null

    /** Sign-in through Telegram: opens the bot with a one-time code and waits until it is confirmed there. */
    fun startTelegramLogin() {
        val bot = tgBot ?: return
        tgJob?.cancel()
        authError = null
        tgJob = viewModelScope.launch {
            val start = try { api.deviceStart("Android") } catch (e: CancellationException) { throw e } catch (e: Exception) { authError = errorRes(e); return@launch }
            tgCode = start.code
            openInBrowser(getApplication<Application>(), "https://t.me/$bot?start=login_${start.code.replace("-", "")}")
            try {
                val until = System.currentTimeMillis() + start.expiresIn * 1000L
                while (System.currentTimeMillis() < until) {
                    delay(start.interval.coerceAtLeast(2) * 1000L)
                    val st = try {
                        api.devicePoll(start.pollToken)
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: ApiException) {
                        if (e.code == "banned") { authError = errorRes(e); return@launch }
                        "pending"
                    } catch (e: Exception) { "pending" }
                    if (st == "ok") { auth { }; return@launch }
                    if (st == "expired") break
                }
                authError = R.string.tg_login_expired
            } finally {
                tgCode = null
            }
        }
    }

    fun cancelTelegramLogin() {
        tgJob?.cancel()
        tgJob = null
        tgCode = null
    }

    /** Sign-in through MAX: opens the MAX Mini App with a one-time device code and polls for confirmation. */
    fun startMaxLogin() {
        val bot = maxBot ?: return
        maxJob?.cancel()
        authError = null
        maxJob = viewModelScope.launch {
            val start = try { api.deviceStart("Android") } catch (e: CancellationException) { throw e } catch (e: Exception) { authError = errorRes(e); return@launch }
            maxCode = start.code
            openInBrowser(getApplication<Application>(), "https://max.ru/$bot?startapp=login_${start.code.replace("-", "")}")
            try {
                val until = System.currentTimeMillis() + start.expiresIn * 1000L
                while (System.currentTimeMillis() < until) {
                    delay(start.interval.coerceAtLeast(2) * 1000L)
                    val st = try {
                        api.devicePoll(start.pollToken)
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: ApiException) {
                        if (e.code == "banned") { authError = errorRes(e); return@launch }
                        "pending"
                    } catch (e: Exception) { "pending" }
                    if (st == "ok") { auth { }; return@launch }
                    if (st == "expired") break
                }
                authError = R.string.max_login_expired
            } finally {
                maxCode = null
            }
        }
    }

    fun cancelMaxLogin() {
        maxJob?.cancel()
        maxJob = null
        maxCode = null
    }

    fun loadProviders() {
        viewModelScope.launch {
            try { tgBot = api.telegramBot() } catch (e: CancellationException) { throw e } catch (e: Exception) { /* no bot */ }
        }
        viewModelScope.launch {
            try { maxBot = api.maxBot() } catch (e: CancellationException) { throw e } catch (e: Exception) { /* no MAX bot */ }
        }
        viewModelScope.launch {
            try { api.oauthProviders().let { (on, off) -> providers = on; pausedProviders = off } } catch (e: CancellationException) { throw e } catch (e: Exception) { /* offline: buttons stay hidden */ }
        }
    }

    fun startOauth(context: Context, provider: String) {
        authError = null
        openInBrowser(context, api.oauthStartUrl(provider))
    }

    fun loadIdentities() {
        viewModelScope.launch {
            try { identities = api.identities() } catch (e: CancellationException) { throw e } catch (e: Exception) { /* keep old */ }
        }
    }

    fun linkIdentity(context: Context, provider: String) {
        viewModelScope.launch {
            try {
                openInBrowser(context, api.identityLinkUrl(provider))
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                showNotice(errorRes(e))
            }
        }
    }

    /** Links Telegram through the bot, then watches for the link to appear for two minutes. */
    fun linkTelegram(context: Context) {
        viewModelScope.launch {
            try {
                openInBrowser(context, api.telegramLinkUrl())
                repeat(30) {
                    delay(4000)
                    val ids = api.identities()
                    identities = ids
                    if (ids.items.any { it.provider == "telegram" }) { showNotice(R.string.notice_identity_linked); return@launch }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                showNotice(errorRes(e))
            }
        }
    }

    fun unlinkIdentity(provider: String) {
        viewModelScope.launch {
            try {
                api.unlinkIdentity(provider)
                loadIdentities()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                showNotice(if (e is ApiException && e.code == "last_method") R.string.err_last_method else errorRes(e))
            }
        }
    }

    /** svagaarchive://auth?code=... (sign-in), ?linked=google (account linked) or ?error=... */
    /** A game to open, asked by the widget or a notification (EXTRA_OPEN_GAME). */
    var openGameRequest by mutableStateOf<Int?>(null)

    var openChatRequest by mutableStateOf<String?>(null)

    fun openFromIntent(intent: android.content.Intent) {
        if (intent.getBooleanExtra(EXTRA_STOP_SESSION, false)) {
            intent.removeExtra(EXTRA_STOP_SESSION)
            stopSession()
        }
        intent.getStringExtra(EXTRA_OPEN_CHAT)?.takeIf { it.isNotBlank() }?.let {
            intent.removeExtra(EXTRA_OPEN_CHAT)
            openChatRequest = it
        }
        val id = intent.getIntExtra(EXTRA_OPEN_GAME, 0)
        if (id > 0) {
            intent.removeExtra(EXTRA_OPEN_GAME)
            openGameRequest = id
        }
    }

    /** An invite code from a link (svagaarchive://invite?code=…): used as soon as the player is signed in. */
    var pendingInvite by mutableStateOf(settings.getString("pending_invite", null))
        private set

    fun storeInvite(code: String?) {
        pendingInvite = code
        settings.edit().putString("pending_invite", code).apply()
    }

    /** After sign-in: the invite code from a link or the sign-up form makes the inviter a friend. */
    fun usePendingInvite() {
        val code = pendingInvite ?: return
        if (!loggedIn) return
        viewModelScope.launch {
            try {
                val friend = api.redeemInvite(code)
                storeInvite(null)
                inviteFriend = friend
                loadFriends()
            } catch (e: CancellationException) {
                throw e
            } catch (e: ApiException) {
                // a wrong, own or late code, or the account was already invited: nothing more to do with it
                if (e.http in 400..499 && e.http != 401) storeInvite(null)
                handle(e)
            } catch (e: Exception) {
                handle(e)
            }
        }
    }

    /** Shown once: "You and <name> are friends now". */
    var inviteFriend by mutableStateOf<String?>(null)

    fun handleDeepLink(uri: Uri?) {
        if (uri?.scheme == "svagaarchive" && uri.host == "invite") {
            uri.getQueryParameter("code")?.trim()?.uppercase()?.takeIf { it.matches(Regex("[A-Z0-9]{6}")) }?.let {
                storeInvite(it)
                usePendingInvite()
            }
            return
        }
        if (uri == null || uri.scheme != "svagaarchive" || uri.host != "auth") return
        val ytoken = uri.getQueryParameter("ytoken")
        if (ytoken != null) {
            val state = uri.getQueryParameter("state").orEmpty()
            viewModelScope.launch {
                val answer = try {
                    api.yandexViaPhone(ytoken, state)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    org.json.JSONObject().put("error", "provider")
                }
                val b = Uri.parse("svagaarchive://auth").buildUpon()
                answer.keys().forEach { k -> b.appendQueryParameter(k, answer.optString(k)) }
                handleDeepLink(b.build())
            }
            return
        }
        val code = uri.getQueryParameter("code")
        val linked = uri.getQueryParameter("linked")
        val error = uri.getQueryParameter("error")
        when {
            code != null -> auth { api.oauthExchange(code) }
            linked != null -> {
                showNotice(R.string.notice_identity_linked)
                if (loggedIn) loadIdentities()
            }
            error != null -> {
                val res = when (error) {
                    "denied" -> R.string.err_oauth_denied
                    "banned" -> R.string.err_banned
                    "taken" -> R.string.err_oauth_taken
                    "expired" -> R.string.err_oauth_expired
                    else -> R.string.err_oauth_provider
                }
                if (loggedIn) showNotice(res) else authError = res
            }
        }
    }

    private fun auth(action: suspend () -> Unit) {
        viewModelScope.launch {
            authBusy = true
            authError = null
            bannedReason = null
            try {
                action()
                if (store.access == null || store.userId.isBlank()) throw ApiException("invalid_response", 0)
                offlineStore.bindAccount(store.userId)
                this@AppViewModel.email = store.email
                displayName = store.displayName
                userId = store.userId
                role = store.role
                loggedIn = true
                if (guest) leaveGuest()
                restoreAccountCache()
                session = SessionTimer.current(getApplication())
                SessionTimer.restore(getApplication())
                loadAll()
                usePendingInvite()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (e is ApiException && e.code == "banned") bannedReason = e.body.optString("reason", "")
                authError = errorRes(e)
            } finally {
                authBusy = false
            }
        }
    }

    fun requestReset(email: String) {
        viewModelScope.launch {
            authBusy = true
            authError = null
            try {
                resetMail = api.forgot(email)
                resetStage = 1
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                authError = errorRes(e)
            } finally {
                authBusy = false
            }
        }
    }

    fun submitReset(email: String, code: String, password: String) {
        viewModelScope.launch {
            authBusy = true
            authError = null
            try {
                api.resetPassword(email, code.trim(), password)
                resetStage = 2
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                authError = errorRes(e)
            } finally {
                authBusy = false
            }
        }
    }

    fun clearAuthError() {
        authError = null
    }

    fun leaveReset() {
        resetStage = 0
        authError = null
    }

    fun logout() {
        viewModelScope.launch {
            api.logout()
            if (store.access == null) clearLocal()
        }
    }

    private fun clearLocal(deleted: Boolean = false) {
        bgJob?.cancel()
        if (deleted) {
            offlineStore.clear()
            SessionTimer.cancel(getApplication())
        }
        offlineStore.bindAccount("")
        SessionTimer.hide(getApplication())
        session = null
        longSession = null
        store.clear()
        loggedIn = false
        email = ""
        displayName = ""
        emailUnconfirmed = false
        browse = emptyList()
        browseLoaded = false
        searchResults = null
        library = emptyMap()
        gamesCache.clear()
        translations.clear()
        related.clear()
        series.clear()
        ruList.clear()
        comments.clear()
        gameStats.clear()
        people = emptyList()
        friends = FriendsResult(emptyList(), emptyList(), emptyList())
        viewedProfile = null
        viewedComments = emptyList()
        feed = emptyList()
        myComments = emptyList()
        ach = null
        stats = null
        notifications = emptyList()
        unread = 0
        adminUsers = emptyList()
        adminCode = null
        role = "user"
        sp = 0
        level = 1
        userId = ""
        createdAt = ""
        avatarVersion = 0
        pendingCount = 0
        libraryConflict = null
        libraryConflictBusy = false
        offline = false
        toast = null
        toastQueue.clear()
        authError = null
        homeRows.clear()
        upcoming = emptyList()
        activity = null
        viewedActivity = null
        playSeconds = null
        playtimeByGame.clear()
        friendFeed = emptyList()
        friendFeedLoaded = false
        news = emptyList()
        newsLoaded = false
        extras.reset()
    }

    internal fun forgetLocal(deleted: Boolean = false) = clearLocal(deleted)

    internal fun handle(e: Exception) {
        if (e is IOException) offline = true
        if (!loggedIn) {
            // guest: closed parts of the server just say "account needed"
            if (e is ApiException && e.code == "account_required") askAccount = true
            return
        }
        if (e is ApiException) {
            if (e.http == 401 && store.access == null) {
                clearLocal()
            } else if (e.http == 403 && e.code == "banned" && store.access == null) {
                bannedReason = e.body.optString("reason", "")
                clearLocal()
                authError = R.string.err_banned
            }
        }
    }

    internal fun errorRes(e: Exception): Int = when (e) {
        is ApiException -> when (e.code) {
            "conditional_writes_unavailable" -> R.string.library_conflict_unavailable
            "library_conflict" -> R.string.library_conflict_title
            "invalid_credentials" -> R.string.err_invalid_credentials
            "email_taken" -> R.string.err_email_taken
            "invalid_email" -> R.string.err_invalid_email
            "invalid_password" -> R.string.err_invalid_password
            "invalid_code" -> R.string.err_reset_code
            "invalid_invite" -> R.string.err_invite_invalid
            "already_invited" -> R.string.err_invite_already
            "invite_too_late" -> R.string.err_invite_late
            "own_invite" -> R.string.err_invite_own
            "banned" -> R.string.err_banned
            "catalog_unavailable", "catalog_auth_failed", "catalog_not_configured" -> R.string.err_catalog
            "invalid_comment" -> R.string.err_comment
            "invalid_image" -> R.string.err_image
            "duplicate" -> R.string.err_duplicate
            "invalid_name" -> R.string.err_game_name
            "not_friends" -> R.string.err_not_friends
            "blocked" -> R.string.err_blocked
            "empty_message" -> R.string.err_empty_message
            "invalid_year" -> R.string.err_game_year
            "invalid_cover", "invalid_url" -> R.string.err_url
            "platform_required" -> R.string.err_platform_required
            "already_has" -> R.string.err_already_has
            "reserved_name" -> R.string.err_reserved
            "invalid_studio" -> R.string.err_studio
            "forbidden" -> R.string.err_forbidden
            "last_method" -> R.string.err_last_method
            "provider_disabled" -> R.string.err_oauth_provider
            "steam_not_configured" -> R.string.err_steam_off
            "steam_profile_not_found", "invalid_profile" -> R.string.err_steam_profile
            "steam_profile_private" -> R.string.err_steam_private
            "steam_key_invalid", "steam_unavailable" -> R.string.err_steam_down
            "ra_not_configured" -> R.string.err_ra_off
            "ra_user_not_found", "invalid_username" -> R.string.err_ra_user
            "ra_key_invalid", "ra_unavailable" -> R.string.err_ra_down
            "creator_cannot_delete" -> R.string.err_creator_delete
            "invalid_price" -> R.string.err_price
            "too_many" -> R.string.err_too_many
            "invalid_pattern" -> R.string.err_pattern
            "games_required" -> R.string.err_games_required
            "invalid_dates" -> R.string.err_dates
            "invalid_hours" -> R.string.err_hours
            "too_short" -> R.string.fb_too_short
            "too_soon" -> R.string.ec_wait
            else -> when {
                e.http == 429 -> R.string.err_too_many
                e.http >= 500 -> R.string.err_server
                else -> R.string.err_generic
            }
        }
        is IOException -> R.string.err_network
        else -> R.string.err_generic
    }

    fun showNotice(res: Int) {
        notice = res
    }

    fun dismissNotice() {
        notice = null
    }

    // ---------- loading and background work ----------
    private fun loadAll() {
        loadProfile()
        loadPlatforms()
        loadBrowse()
        loadLibrary()
        loadAchievements()
        loadFriends()
        loadHomeRows()
        loadActivity()
        loadPlaytime()
        loadReleaseFollows()
        startBackground()
    }

    /** Games the player asked to be reminded about when they come out. */
    var releaseFollows by mutableStateOf<Set<Int>>(emptySet())
        private set

    private fun loadReleaseFollows() {
        viewModelScope.launch {
            try { releaseFollows = api.releaseFollows() } catch (e: CancellationException) { throw e } catch (e: Exception) { handle(e) }
        }
    }

    fun toggleReleaseFollow(gameId: Int) {
        val on = gameId !in releaseFollows
        releaseFollows = if (on) releaseFollows + gameId else releaseFollows - gameId
        viewModelScope.launch {
            try {
                api.setReleaseFollow(gameId, on)
                if (on) showNotice(R.string.release_follow_on)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                releaseFollows = if (on) releaseFollows - gameId else releaseFollows + gameId
                handle(e)
            }
        }
    }

    private fun startBackground() {
        bgJob?.cancel()
        bgJob = viewModelScope.launch {
            delay(3000)
            while (true) {
                pollNotifications()
                if (offlineStore.pending().isNotEmpty() || offlineStore.pendingHours().isNotEmpty()) flushPending()
                delay(45_000)
            }
        }
    }

    /** The server checks achievements a moment after an action: look for new ones shortly. */
    fun refreshAfterAchievements() {
        if (!loggedIn) return
        viewModelScope.launch {
            delay(2500)
            pollNotifications()
        }
    }

    /** Called when the app returns to the foreground: pushes queued changes and refreshes the badge. */
    fun resume() {
        if (!loggedIn) return
        viewModelScope.launch {
            flushPending()
            pollNotifications()
        }
    }

    /** Re-reads the unread counters (after a chat was read). */
    fun refreshUnread() {
        viewModelScope.launch {
            try {
                val c = api.notifCount()
                unread = c.unread
                unreadMessages = c.messages
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                handle(e)
            }
        }
    }

    private suspend fun pollNotifications() {
        try {
            val c = api.notifCount()
            offline = false
            unread = c.unread
            unreadMessages = c.messages
            val key = "notif_toast_" + store.userId
            val seen = settings.getLong(key, -1L)
            if (seen < 0) {
                val maxId = api.notifications(0).items.maxOfOrNull { it.id } ?: 0L
                settings.edit().putLong(key, maxId).apply()
                return
            }
            if (c.lastAchievementId > seen) {
                val items = api.notifications(0).items
                items.filter { it.id > seen && !it.read && (it.kind == "achievement" || it.kind == "level_up") }
                    .sortedBy { it.id }
                    .forEach {
                        DynAch.put(it.payload.optString("code"), it.payload.optString("title").ifBlank { null }, null, it.payload.optString("emoji").ifBlank { null }, emptyList())
                        toastQueue.addLast(
                            UiToast(
                                kind = it.kind,
                                code = it.payload.optString("code"),
                                tier = it.payload.optInt("tier", 1),
                                sp = it.payload.optInt("sp", 0),
                                level = it.payload.optInt("level", 0),
                            ),
                        )
                    }
                if (toast == null) toast = toastQueue.removeFirstOrNull()
                settings.edit().putLong(key, maxOf(seen, items.maxOfOrNull { it.id } ?: seen)).apply()
                loadAchievements()
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handle(e)
        }
    }

    fun dismissToast() {
        toast = toastQueue.removeFirstOrNull()
    }

    fun loadNotifications() {
        viewModelScope.launch {
            try {
                val r = api.notifications(0)
                notifications = r.items
                unread = r.unread
                offline = false
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                handle(e)
            }
        }
    }

    fun markAllRead() {
        viewModelScope.launch {
            try {
                api.markNotificationsRead()
                unread = 0
                notifications = notifications.map { it.copy(read = true) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                handle(e)
            }
        }
    }

    fun clearReadNotifications() {
        viewModelScope.launch {
            try {
                api.clearReadNotifications()
                notifications = notifications.filter { !it.read }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                handle(e)
            }
        }
    }

    // ---------- catalog ----------
    fun selectSection(key: String) {
        if (key == section) return
        section = key
        loadBrowse()
    }

    fun setGenre(id: Int?) {
        filter = filter.copy(genre = id)
        loadBrowse()
    }

    fun setPlatform(id: Int?) {
        filter = filter.copy(platform = id)
        loadBrowse()
    }

    fun setYears(from: Int?, to: Int?) {
        filter = filter.copy(yearFrom = from, yearTo = to)
        loadBrowse()
    }

    fun setMinRating(value: Int?) {
        filter = filter.copy(minRating = value)
        loadBrowse()
    }

    fun applyFilter(f: GameFilter) {
        filter = f
        loadBrowse()
        if (searchQuery.length >= 2) search(searchQuery)
    }

    fun clearFilters() {
        filter = GameFilter()
        loadBrowse()
        if (searchQuery.length >= 2) search(searchQuery)
    }

    fun applyLibFilter(f: GameFilter) {
        libFilter = f
    }

    fun toggleGrid() {
        gridMode = !gridMode
        settings.edit().putBoolean("grid_mode", gridMode).apply()
    }

    /** Library and collection as shelves, one per platform. */
    var shelfMode by mutableStateOf(settings.getBoolean("shelf_mode", false))
        private set

    fun toggleShelf() {
        shelfMode = !shelfMode
        settings.edit().putBoolean("shelf_mode", shelfMode).apply()
    }

    /** Where the next catalog page starts on the server (not the number of cards: variants are merged into one card). */
    private var browseOffset = 0

    fun loadBrowse(append: Boolean = false) {
        if (append && (browseLoading || !canLoadMore)) return
        browseJob?.cancel()
        browseJob = viewModelScope.launch {
            browseLoading = true
            browseLoaded = false
            listError = false
            if (!append) {
                browse = emptyList()
                browseOffset = 0
            }
            try {
                val f = filter
                // a page can bring only games that are already shown (merged editions): then take the next one at once
                var tries = 0
                do {
                    val offset = browseOffset
                    val r = api.browse(section, f.genre, f.platform, f.yearFrom, f.yearTo, f.minRating, offset)
                    r.items.forEach { gamesCache[it.id] = it }
                    val before = browse.size
                    browse = if (append || offset > 0) browse + r.items.filter { g -> browse.none { it.id == g.id } } else r.items
                    browseOffset = if (r.nextOffset >= 0) r.nextOffset else offset + r.rawCount
                    canLoadMore = (r.hasMore ?: (r.rawCount >= 30)) && browseOffset > offset
                    tries++
                } while (canLoadMore && browse.size == before && tries < 5)
                browseLoaded = true
                offline = false
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                listError = true
                listErrorRes = errorRes(e)
                handle(e)
            } finally {
                browseLoading = false
            }
        }
    }

    fun ensureTranslation(id: Int) {
        val lang = Lang.code
        val key = "$id:$lang"
        if (lang == "en" || translations.containsKey(key) || translating[key] == true) return
        translationErrors.remove(key)
        translating[key] = true
        viewModelScope.launch {
            try {
                val text = api.translation(id, lang)
                if (text != null) translations[key] = text else translationErrors[key] = R.string.err_translation
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                translationErrors[key] = if (e is IOException) R.string.err_network else R.string.err_translation
                handle(e)
            } finally {
                translating.remove(key)
            }
        }
    }

    private var searchQuery = ""
    private var searchOffset = 0
    var searchHasMore by mutableStateOf(false)
        private set
    var searchingMore by mutableStateOf(false)
        private set

    /** Search by name; the catalog filters (platform, genre, years, rating) are applied on the server. */
    fun search(query: String) {
        searchJob?.cancel()
        val q = query.trim()
        searchQuery = q
        if (q.length < 2) {
            searchResults = null
            searching = false
            searchHasMore = false
            return
        }
        searchJob = viewModelScope.launch {
            delay(400)
            searching = true
            listError = false
            try {
                val r = api.searchPage(q, filter, 0)
                r.items.forEach { gamesCache[it.id] = it }
                searchResults = r.items
                searchOffset = if (r.nextOffset >= 0) r.nextOffset else r.items.size
                searchHasMore = r.hasMore == true
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                listError = true
                listErrorRes = errorRes(e)
                handle(e)
            } finally {
                searching = false
            }
        }
    }

    /** The next page of search results (endless scrolling). */
    fun searchMore() {
        if (searching || searchingMore || !searchHasMore || searchQuery.length < 2) return
        val q = searchQuery
        val f = filter
        searchJob = viewModelScope.launch {
            searchingMore = true
            try {
                var tries = 0
                do {
                    val before = searchResults?.size ?: 0
                    val r = api.searchPage(q, f, searchOffset)
                    r.items.forEach { gamesCache[it.id] = it }
                    val cur = searchResults.orEmpty()
                    searchResults = cur + r.items.filter { g -> cur.none { it.id == g.id } }
                    val next = if (r.nextOffset >= 0) r.nextOffset else searchOffset + r.items.size
                    searchHasMore = r.hasMore == true && next > searchOffset
                    searchOffset = next
                    tries++
                } while (searchHasMore && (searchResults?.size ?: 0) == before && tries < 5)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                handle(e)
            } finally {
                searchingMore = false
            }
        }
    }

    fun ensureGame(id: Int) {
        if (gamesCache.containsKey(id)) return
        viewModelScope.launch {
            try {
                api.gamesByIds(listOf(id)).forEach { gamesCache[it.id] = it }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                handle(e)
            }
        }
    }

    fun loadGameDetail(id: Int) {
        viewModelScope.launch {
            try {
                val g = api.gameDetail(id)
                gamesCache[g.id] = g
                offline = false
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (!gamesCache.containsKey(id)) ensureGame(id)
                handle(e)
            }
        }
    }

    fun loadSeries(id: Int) {
        if (series.containsKey(id)) return
        viewModelScope.launch {
            try {
                val r = api.series(id)
                r.all.forEach { gamesCache[it.id] = it }
                series[id] = r
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // the series block is optional: prequels and sequels stay on the page
            }
        }
    }

    val speedruns = mutableStateMapOf<Int, Speedruns>()

    fun loadSpeedruns(id: Int) {
        if (speedruns.containsKey(id) || id >= 900000000) return
        viewModelScope.launch {
            try {
                speedruns[id] = api.speedruns(id)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                handle(e)
            }
        }
    }

    fun loadSimilar(id: Int) {
        if (similar.containsKey(id)) return
        viewModelScope.launch {
            try {
                val r = api.similar(id)
                (r.similar + r.together).forEach { if (!gamesCache.containsKey(it.id)) gamesCache[it.id] = it }
                similar[id] = r
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                handle(e)
            }
        }
    }

    fun loadRelated(id: Int) {
        if (related.containsKey(id)) return
        viewModelScope.launch {
            try {
                val r = api.related(id)
                (r.prequels + r.sequels).forEach { gamesCache[it.id] = it }
                related[id] = r
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                handle(e)
            }
        }
    }

    fun loadPlatforms() {
        viewModelScope.launch {
            try {
                val r = api.platforms()
                platforms = r.items
                val byId = r.items.associateBy { it.id }
                pinnedPlatforms = r.pinned.mapNotNull { byId[it] }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                handle(e)
            }
        }
    }

    fun updateHideAdded(value: Boolean) {
        hideAdded = value
        settings.edit().putBoolean("hide_added", value).apply()
    }

    // ---------- user contributions ----------
    fun addPlatform(gameId: Int, platformId: Int) {
        viewModelScope.launch {
            try {
                api.addPlatform(gameId, platformId)
                loadGameDetail(gameId)
                notice = R.string.notice_platform_added
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                notice = errorRes(e)
                handle(e)
            }
        }
    }

    fun clearAddState() {
        addError = null
        addDuplicates = emptyList()
    }

    fun createGame(g: NewGame, onCreated: (Int) -> Unit) {
        viewModelScope.launch {
            addBusy = true
            addError = null
            addDuplicates = emptyList()
            try {
                val created = api.createGame(g)
                gamesCache[created.id] = created
                onCreated(created.id)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                addError = errorRes(e)
                if (e is ApiException && e.code == "duplicate") {
                    addDuplicates = e.duplicateMatches()
                    addDuplicates.forEach { gamesCache[it.id] = it }
                }
                handle(e)
            } finally {
                addBusy = false
            }
        }
    }

    fun loadRu(gameId: Int) {
        viewModelScope.launch {
            try {
                ruList[gameId] = api.ruTranslations(gameId)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                handle(e)
            }
        }
    }

    fun addRu(gameId: Int, studio: String, platform: String, version: String, url: String, onDone: () -> Unit) {
        viewModelScope.launch {
            ruError = null
            try {
                api.addRuTranslation(gameId, studio.trim(), platform.trim(), version.trim(), url.trim())
                ruList[gameId] = api.ruTranslations(gameId)
                onDone()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                ruError = errorRes(e)
                handle(e)
            }
        }
    }

    fun deleteRu(gameId: Int, id: Long) {
        viewModelScope.launch {
            try {
                api.deleteRuTranslation(id)
                ruList[gameId] = ruList[gameId].orEmpty().filter { it.id != id }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                handle(e)
            }
        }
    }

    /** The creator or a moderator. */
    val isStaff: Boolean get() = role == "creator" || role == "moderator"

    /** Reports and checks waiting (badge on the moderation panel). */
    var modCount by mutableStateOf(0)

    fun loadModCount() {
        if (!isStaff) return
        viewModelScope.launch {
            try { modCount = api.modCount() } catch (e: CancellationException) { throw e } catch (e: Exception) { handle(e) }
        }
    }

    fun adminSetModerator(u: AdminUser, on: Boolean, query: String) = adminDo(query) { api.setUserRole(u.id, on) }

    fun adminDeleteGame(id: Int, reason: String = "", onDone: () -> Unit) {
        viewModelScope.launch {
            try {
                api.adminDeleteGame(id, reason)
                showNotice(R.string.game_deleted)
                gamesCache.remove(id)
                library = library - id
                offlineStore.saveLibrary(library.values)
                onDone()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                notice = errorRes(e)
                handle(e)
            }
        }
    }

    // ---------- e-mail confirmation ----------
    var emailUnconfirmed by mutableStateOf(false)
        private set
    var emailBusy by mutableStateOf(false)
        private set

    fun confirmEmail(code: String) {
        if (emailBusy) return
        emailBusy = true
        viewModelScope.launch {
            try {
                api.emailConfirm(code.trim())
                emailUnconfirmed = false
                showNotice(R.string.ec_done)
                loadProfile()
            } catch (e: CancellationException) { throw e } catch (e: Exception) { showNotice(errorRes(e)) } finally { emailBusy = false }
        }
    }

    fun resendEmailCode() {
        viewModelScope.launch {
            try { api.emailSendCode(); showNotice(R.string.ec_sent) }
            catch (e: CancellationException) { throw e } catch (e: Exception) { showNotice(errorRes(e)) }
        }
    }

    // ---------- profile ----------
    fun loadProfile() {
        viewModelScope.launch {
            try {
                val expected = store.snapshot()
                val p = api.me()
                if (!store.sameSession(expected) || !loggedIn) return@launch
                val needsBinding = !offlineStore.ownsAccount(p.id)
                if (needsBinding && expected.userId.isNotBlank() && expected.userId != p.id) return@launch
                emailUnconfirmed = !p.emailVerified && p.mailOn
                store.userId = p.id
                store.createdAt = p.createdAt
                store.avatarVersion = p.avatarVersion
                store.displayName = p.displayName
                store.email = p.email
                store.role = p.role
                userId = p.id
                createdAt = p.createdAt
                avatarVersion = p.avatarVersion
                displayName = p.displayName
                email = p.email
                role = p.role
                libraryPublic = p.libraryPublic
                notifyComeback = p.notifyComeback
                sp = p.sp
                level = p.level
                if (needsBinding) {
                    offlineStore.bindAccount(p.id)
                    restoreAccountCache()
                    loadLibrary()
                    loadPlaytime()
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                handle(e)
            }
        }
    }

    var feedbackBusy by mutableStateOf(false)
        private set

    /** A bug report or an idea to the creator; the last crash goes along with a bug report if the player agrees. */
    fun sendFeedback(context: Context, kind: String, text: String, withLog: Boolean, done: () -> Unit = {}) {
        if (feedbackBusy) return
        feedbackBusy = true
        viewModelScope.launch {
            try {
                api.feedback(kind, text.trim(), if (withLog && kind == "bug") CrashLog.read(context) ?: CrashLog.last(context) else null)
                showNotice(R.string.fb_sent)
                done()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                showNotice(errorRes(e))
            } finally {
                feedbackBusy = false
            }
        }
    }

    fun saveName(name: String) {
        viewModelScope.launch {
            profileError = null
            try {
                displayName = api.updateName(name.trim()) ?: ""
                store.displayName = displayName
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                profileError = errorRes(e)
                handle(e)
            }
        }
    }

    fun updateLibraryPublic(value: Boolean) {
        val before = libraryPublic
        libraryPublic = value
        viewModelScope.launch {
            try {
                libraryPublic = api.setLibraryPublic(value)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                libraryPublic = before
                notice = errorRes(e)
                handle(e)
            }
        }
    }

    fun uploadAvatar(uri: Uri) {
        viewModelScope.launch {
            profileBusy = true
            profileError = null
            try {
                val bytes = withContext(Dispatchers.Default) { processAvatar(uri) }
                if (bytes == null) {
                    profileError = R.string.err_image
                } else {
                    avatarVersion = api.uploadAvatar(bytes)
                    store.avatarVersion = avatarVersion
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                profileError = errorRes(e)
                handle(e)
            } finally {
                profileBusy = false
            }
        }
    }

    fun removeAvatar() {
        viewModelScope.launch {
            profileBusy = true
            try {
                api.deleteAvatar()
                avatarVersion = 0
                store.avatarVersion = 0
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                profileError = errorRes(e)
                handle(e)
            } finally {
                profileBusy = false
            }
        }
    }

    private fun processAvatar(uri: Uri): ByteArray? {
        val resolver = getApplication<Application>().contentResolver
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        var sample = 1
        while (bounds.outWidth / (sample * 2) >= 512 && bounds.outHeight / (sample * 2) >= 512) sample *= 2
        val opts = BitmapFactory.Options().apply { inSampleSize = sample }
        val decoded = resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, opts) } ?: return null
        val orientation = try {
            resolver.openInputStream(uri)?.use {
                ExifInterface(it).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)
            } ?: ExifInterface.ORIENTATION_NORMAL
        } catch (e: Exception) {
            ExifInterface.ORIENTATION_NORMAL
        }
        val degrees = when (orientation) {
            ExifInterface.ORIENTATION_ROTATE_90 -> 90f
            ExifInterface.ORIENTATION_ROTATE_180 -> 180f
            ExifInterface.ORIENTATION_ROTATE_270 -> 270f
            else -> 0f
        }
        val bmp = if (degrees != 0f) {
            Bitmap.createBitmap(decoded, 0, 0, decoded.width, decoded.height, Matrix().apply { postRotate(degrees) }, true)
        } else {
            decoded
        }
        val side = minOf(bmp.width, bmp.height)
        val square = Bitmap.createBitmap(bmp, (bmp.width - side) / 2, (bmp.height - side) / 2, side, side)
        val scaled = Bitmap.createScaledBitmap(square, 256, 256, true)
        val out = ByteArrayOutputStream()
        scaled.compress(Bitmap.CompressFormat.JPEG, 88, out)
        return out.toByteArray()
    }

    // ---------- achievements and statistics ----------
    fun loadAchievements() {
        viewModelScope.launch {
            try {
                val r = api.achievements()
                ach = r
                sp = r.sp
                level = r.level
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                handle(e)
            }
        }
    }

    fun toggleFeatured(code: String) {
        val cur = ach?.featured.orEmpty()
        val next = if (code in cur) cur - code else (cur + code).takeLast(3)
        viewModelScope.launch {
            try {
                val saved = api.setFeatured(next)
                ach = ach?.copy(
                    featured = saved,
                    items = ach?.items.orEmpty().map { it.copy(featured = it.code in saved) },
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                notice = errorRes(e)
                handle(e)
            }
        }
    }

    fun loadMyStats(period: String = statsPeriod) {
        statsPeriod = period
        viewModelScope.launch {
            try {
                val r = api.stats(period)
                if (period == statsPeriod) stats = r
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                handle(e)
            }
        }
    }

    // ---------- comments ----------
    fun loadComments(gameId: Int) {
        viewModelScope.launch {
            try {
                comments[gameId] = api.comments(gameId)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                handle(e)
            }
        }
    }

    fun loadFeed(append: Boolean = false) {
        if (feedLoading) return
        viewModelScope.launch {
            feedLoading = true
            try {
                val list = api.allComments(if (append) feed.size else 0)
                feed = if (append) feed + list.filter { c -> feed.none { it.id == c.id } } else list
                feedMore = list.size >= 30
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                handle(e)
            } finally {
                feedLoading = false
            }
        }
    }

    fun loadMyComments() {
        viewModelScope.launch {
            try {
                myComments = api.myComments(0)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                handle(e)
            }
        }
    }

    fun postComment(gameId: Int, text: String) {
        viewModelScope.launch {
            commentError = null
            try {
                api.postComment(gameId, text)
                comments[gameId] = api.comments(gameId)
                pollNotifications()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                commentError = errorRes(e)
                handle(e)
            }
        }
    }

    private fun mapComments(id: Long, change: (Comment) -> Comment) {
        fun List<Comment>.apply2() = map { if (it.id == id) change(it) else it }
        comments.keys.toList().forEach { k -> comments[k] = comments[k].orEmpty().apply2() }
        feed = feed.apply2()
        myComments = myComments.apply2()
        viewedComments = viewedComments.apply2()
    }

    fun toggleLike(c: Comment) {
        val want = !c.liked
        mapComments(c.id) { it.copy(liked = want, likes = (it.likes + if (want) 1 else -1).coerceAtLeast(0)) }
        viewModelScope.launch {
            try {
                api.setLike(c.id, want)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                mapComments(c.id) { c }
                handle(e)
            }
        }
    }

    /** "Report" on someone else's comment (game comments and news comments). */
    fun reportComment(id: Long, news: Boolean = false) {
        if (!loggedIn) {
            askAccount = true
            return
        }
        viewModelScope.launch {
            try {
                api.reportComment(id, news)
                showNotice(R.string.report_sent)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                handle(e)
            }
        }
    }

    fun deleteComment(c: Comment) {
        viewModelScope.launch {
            try {
                api.deleteComment(c.id, asCreator = role == "creator" && c.userId != userId)
                comments.keys.toList().forEach { k -> comments[k] = comments[k].orEmpty().filter { it.id != c.id } }
                feed = feed.filter { it.id != c.id }
                myComments = myComments.filter { it.id != c.id }
                viewedComments = viewedComments.filter { it.id != c.id }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                handle(e)
            }
        }
    }

    fun loadGameStats(gameId: Int) {
        viewModelScope.launch {
            try {
                gameStats[gameId] = api.gameStats(gameId, gamesCache[gameId]?.variantIds.orEmpty())
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                handle(e)
            }
        }
    }

    // ---------- Creator tools ----------
    fun adminSearch(query: String) {
        viewModelScope.launch {
            try {
                adminUsers = api.adminUsers(query.trim())
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                notice = errorRes(e)
                handle(e)
            }
        }
    }

    private fun adminDo(query: String, action: suspend () -> Unit) {
        viewModelScope.launch {
            try {
                action()
                adminUsers = api.adminUsers(query)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                notice = errorRes(e)
                handle(e)
            }
        }
    }

    fun adminBan(id: String, reason: String, query: String) = adminDo(query) { api.adminBan(id, reason.trim()) }

    fun adminUnban(id: String, query: String) = adminDo(query) { api.adminUnban(id) }

    fun adminDelete(id: String, query: String) = adminDo(query) { api.adminDeleteUser(id) }

    fun adminGrant(id: String) {
        viewModelScope.launch {
            try {
                api.adminGrant(id, "supporter")
                notice = R.string.notice_granted
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                notice = errorRes(e)
                handle(e)
            }
        }
    }

    fun adminResetCode(u: AdminUser) {
        viewModelScope.launch {
            try {
                adminCode = u.email to api.adminResetCode(u.id)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                notice = errorRes(e)
                handle(e)
            }
        }
    }

    fun closeAdminCode() {
        adminCode = null
    }

    // ---------- players and friends ----------
    fun searchPeople(query: String) {
        peopleJob?.cancel()
        lastPeopleQuery = query
        peopleJob = viewModelScope.launch {
            delay(300)
            try {
                val page = api.users(query.trim(), 0, peopleSort, peopleSeed)
                people = page.items
                peopleTotal = page.total
                peopleHasMore = page.hasMore
                peopleOffset = page.nextOffset
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                handle(e)
            }
        }
    }

    fun setPeopleOrder(sort: String) {
        if (sort == "random") peopleSeed = java.lang.Long.toString(System.nanoTime(), 36)
        peopleSort = sort
        searchPeople(lastPeopleQuery)
    }

    fun morePeople() {
        if (!peopleHasMore || peopleJob?.isActive == true) return
        peopleJob = viewModelScope.launch {
            try {
                val page = api.users(lastPeopleQuery.trim(), peopleOffset, peopleSort, peopleSeed)
                val have = people.map { it.id }.toSet()
                people = people + page.items.filter { it.id !in have }
                peopleTotal = page.total
                peopleHasMore = page.hasMore
                peopleOffset = page.nextOffset
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                handle(e)
            }
        }
    }

    fun loadUserFriends(id: String) {
        viewedFriends = null
        viewModelScope.launch {
            try {
                viewedFriends = api.userFriends(id)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                viewedFriends = emptyList()
                handle(e)
            }
        }
    }

    fun readAllMessages(done: () -> Unit = {}) {
        viewModelScope.launch {
            try {
                api.readAllMessages()
                done()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                handle(e)
            }
        }
    }

    fun loadFriends() {
        viewModelScope.launch {
            try {
                friends = api.friends()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                handle(e)
            }
        }
    }

    fun friendAction(personId: String, action: String) {
        viewModelScope.launch {
            try {
                api.friendAction(personId, action)
                loadFriends()
                // the list of all players keeps its pages: only this person's button changes
                val rel = when (action) {
                    "add" -> if (people.firstOrNull { it.id == personId }?.relation == "incoming") "friends" else "outgoing"
                    "accept" -> "friends"
                    else -> "none"
                }
                people = people.map { if (it.id == personId) it.copy(relation = rel) else it }
                viewedFriends = viewedFriends?.map { if (it.id == personId) it.copy(relation = rel) else it }
                if (viewedProfile?.person?.id == personId) loadProfileOf(personId, reset = false)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                handle(e)
            }
        }
    }

    fun loadProfileOf(id: String, reset: Boolean = true) {
        if (reset) {
            viewedProfile = null
            viewedComments = emptyList()
        }
        viewModelScope.launch {
            try {
                val prof = api.publicProfile(id)
                viewedProfile = prof
                val missing = prof.library.orEmpty().map { it.gameId }.filter { !gamesCache.containsKey(it) }
                missing.chunked(50).forEach { chunk ->
                    api.gamesByIds(chunk).forEach { gamesCache[it.id] = it }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                handle(e)
            }
        }
        viewModelScope.launch {
            try {
                viewedComments = api.userComments(id)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                handle(e)
            }
        }
    }

    // ---------- library (works offline: changes are queued and sent later) ----------
    private fun applyPendingToLibrary() {
        library = librarySyncRepository.applyPending(library.values)
    }

    fun loadLibrary() {
        viewModelScope.launch {
            if (!loggedIn || !offlineStore.ownsAccount(store.userId)) return@launch
            val generation = offlineStore.generation
            flushPending()
            if (!loggedIn || generation != offlineStore.generation) return@launch
            try {
                val loaded = librarySyncRepository.loadLibrary()
                if (!loggedIn || generation != offlineStore.generation) return@launch
                library = loaded
                offline = false
                val missing = library.keys.filter { !gamesCache.containsKey(it) }
                missing.chunked(50).forEach { chunk ->
                    val cards = api.gamesByIds(chunk)
                    if (!loggedIn || generation != offlineStore.generation) return@launch
                    cards.forEach { gamesCache[it.id] = it }
                }
                saveGamesCache()
                extras.refreshWidget()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                handle(e)
            }
        }
    }

    private fun saveGamesCache() {
        val wanted = library.keys
        val keep = gamesCache.values.filter { it.id in wanted } + gamesCache.values.filter { it.id !in wanted }.take(150)
        offlineStore.saveGames(keep)
    }

    private suspend fun flushPending() {
        if (!loggedIn || !offlineStore.ownsAccount(store.userId)) return
        val generation = offlineStore.generation
        val result = librarySyncRepository.flushPending(library, offline)
        if (!loggedIn || generation != offlineStore.generation) return
        library = result.library
        offline = result.offline
        pendingCount = result.pendingCount
        libraryConflict = result.conflict
        if (result.playtimeChanged) loadPlaytime()
        result.blockedByError?.let {
            if (it.code != "library_conflict" || result.conflict == null) notice = errorRes(it)
            handle(it)
            return
        }
        if (result.sentAny) pollNotifications()
    }

    fun resolveLibraryConflict(reviewed: AndroidLibraryConflict, keepLocal: Boolean) {
        if (!loggedIn || libraryConflictBusy || libraryConflict?.edit?.id != reviewed.edit.id) return
        libraryConflictBusy = true
        viewModelScope.launch {
            try {
                val resolved = librarySyncRepository.resolveConflict(reviewed, keepLocal)
                if (!loggedIn) return@launch
                libraryConflict = null
                if (resolved != null) {
                    library = resolved
                    pendingCount = offlineStore.pending().size + offlineStore.pendingHours().size
                }
                flushPending()
                loadLibrary()
            } catch (e: CancellationException) { throw e }
            catch (e: Exception) { notice = errorRes(e); handle(e) }
            finally { libraryConflictBusy = false }
        }
    }

    /** Hours for a game: saved at once on the phone, sent to the server now or when the connection is back. */
    fun setHoursOffline(gameId: Int, hours: Double) {
        if (!loggedIn) {
            askAccount = true
            return
        }
        if (!offlineStore.ownsAccount(store.userId)) return
        try {
            offlineStore.setPendingHours(offlineStore.pendingHours() + (gameId to hours))
        } catch (e: Exception) { notice = errorRes(e); return }
        if (hours > 0) playtimeByGame[gameId] = (hours * 3600).toLong() else playtimeByGame.remove(gameId)
        offlineStore.savePlaytime(playtimeByGame.toMap(), playSeconds ?: 0L)
        pendingCount = offlineStore.pending().size + offlineStore.pendingHours().size
        viewModelScope.launch { flushPending(); pendingCount = offlineStore.pending().size + offlineStore.pendingHours().size }
        extras.refreshWidget()
    }

    private fun update(gameId: Int, build: JSONObject.() -> Unit) {
        if (!loggedIn) {
            askAccount = true
            return
        }
        if (!offlineStore.ownsAccount(store.userId)) return
        val wasCompleted = library[gameId]?.status == "completed"
        val fields = JSONObject().apply(build)
        val cur = library[gameId] ?: LibraryItem(gameId, null, null, null, false, "")
        try {
            pendingCount = offlineStore.enqueue(gameId, fields, System.currentTimeMillis()).size
        } catch (e: Exception) {
            notice = errorRes(e)
            return
        }
        library = library + (gameId to cur.withEdit(fields))
        viewModelScope.launch { flushPending() }
        if (fields.has("status")) extras.refreshWidget()
        if (!wasCompleted && fields.optString("status") == "completed") suggestNextInSeries(gameId)
    }

    /** "Next in the series": the completed game's name and the game that comes after it. */
    var nextInSeries by mutableStateOf<Pair<String, Game>?>(null)

    /** After a game is completed: the next game of its series (by release date) that is not in the library yet. */
    private fun suggestNextInSeries(gameId: Int) {
        if (gameId >= 900000000) return
        viewModelScope.launch {
            try {
                val done = gamesCache[gameId] ?: return@launch
                val ser = series[gameId] ?: runCatching { api.series(gameId).also { series[gameId] = it } }.getOrNull()
                val main = ser?.main.orEmpty()
                val i = main.indexOfFirst { it.id == gameId }
                val after = if (i >= 0) main.drop(i + 1)
                else (related[gameId] ?: runCatching { api.related(gameId).also { related[gameId] = it } }.getOrNull())?.sequels.orEmpty()
                val today = java.time.LocalDate.now().toString()
                val next = after.firstOrNull { g ->
                    library[g.id]?.status == null && (g.releaseDate == null || g.releaseDate <= today) && g.id != gameId
                } ?: return@launch
                if (!gamesCache.containsKey(next.id)) gamesCache[next.id] = next
                nextInSeries = done.name to next
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                handle(e)
            }
        }
    }

    fun setStatus(gameId: Int, status: String?) = update(gameId) { put("status", status ?: JSONObject.NULL) }

    /** Marks a game completed on the platforms it was finished on (empty: not said). */
    fun setCompleted(gameId: Int, platforms: List<String>) = update(gameId) {
        put("status", "completed")
        put("completedOn", org.json.JSONArray(platforms.distinct()))
    }

    fun setCompletedOn(gameId: Int, platforms: List<String>) = update(gameId) { put("completedOn", org.json.JSONArray(platforms.distinct())) }

    fun setPlatformPlans(gameId: Int, planned: List<String>, completed: List<String>? = null) = update(gameId) {
        put("plannedOn", org.json.JSONArray(planned.distinct()))
        if (completed != null) put("completedOn", org.json.JSONArray(completed.distinct()))
    }

    fun setRating(gameId: Int, rating: Int?) = update(gameId) { put("rating", rating ?: JSONObject.NULL) }

    fun setFavorite(gameId: Int, favorite: Boolean) = update(gameId) { put("favorite", favorite) }

    fun setNote(gameId: Int, note: String) = update(gameId) {
        put("note", if (note.isBlank()) JSONObject.NULL else note.trim())
    }
}
