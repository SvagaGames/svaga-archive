package com.svaga.archive.desktop

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.net.URI
import java.net.URLEncoder
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.time.Duration

/** The same server as the Android app: one account, one library. */
/** SVAGA_API points the app at a test server (used only for checks before a release). */
val BASE_URL: String = System.getenv("SVAGA_API")?.trimEnd('/') ?: "https://103-114-43-66.sslip.io:8443"
const val APP_VERSION = "1.0.5"

val STATUSES = listOf("playing", "backlog", "completed", "dropped", "wont_play")

class ApiException(val code: String, val http: Int) : Exception(code)

data class Game(
    val id: Int,
    val name: String,
    val summary: String?,
    val releaseDate: String?,
    val rating: Int?,
    val cover: String?,
    val genres: List<String>,
    val platforms: List<String>,
    val screenshots: List<String>,
    val developers: List<String>,
    val platformIds: List<Int>,
) {
    val year: Int? get() = releaseDate?.take(4)?.toIntOrNull()
}

data class LibraryItem(
    val gameId: Int,
    val status: String?,
    val rating: Int?,
    val note: String?,
    val favorite: Boolean,
    val updatedAt: String,
    val revision: String? = null,
    val completedOn: List<String> = emptyList(),
    val plannedOn: List<String> = emptyList(),
)

data class ActivityDay(val day: String, val count: Int, val library: Int, val friends: Int, val comments: Int, val likes: Int, val seconds: Long = 0)
data class MyEvent(val kind: String, val at: String, val userId: String?, val name: String?, val gameId: Int?, val ref: Long?, val text: String?)
data class Identity(val provider: String, val name: String?, val email: String?)
data class Identities(val hasPassword: Boolean, val items: List<Identity>)

data class Platform(val id: Int, val name: String, val short: String, val logo: String?, val games: Int?)
data class Profile(val id: String, val email: String, val displayName: String, val avatarVersion: Int, val role: String, val sp: Int, val level: Int,
    val emailVerified: Boolean = true, val mailOn: Boolean = false)
data class AchTier(val tier: Int, val goal: Int, val sp: Int, val unlockedAt: String?)
data class AchItem(
    val code: String, val category: String, val secret: Boolean, val hidden: Boolean, val tier: Int, val tiers: List<AchTier>,
    val progress: Int, val goal: Int, val maxed: Boolean, val unlockedAt: String?, val rarity: Double,
    val title: String?, val description: String?, val emoji: String?,
)
data class Achievements(val sp: Int, val level: Int, val levelFrom: Int, val levelTo: Int, val stats: Map<String, Int>, val items: List<AchItem>)
data class Page(val items: List<Game>, val nextOffset: Int, val hasMore: Boolean)
data class DeviceCode(val code: String, val pollToken: String, val expiresIn: Int, val interval: Int)


// ---- wave 2: season, bingo, friends, events ----
data class SeasonQuest(val id: String, val title: String, val emoji: String, val goal: Int, val progress: Int, val done: Boolean, val xp: Int)
data class SeasonReward(val level: Int, val kind: String, val code: String, val unlocked: Boolean)
data class SeasonSource(val kind: String, val count: Int, val xp: Int)
data class NextSeason(val number: Int, val season: String, val startsAt: String)
data class SeasonPass(
    val number: Int, val started: Boolean, val startsAt: String, val season: String, val endsAt: String, val xp: Int, val level: Int,
    val levelXp: Int, val maxLevel: Int, val sources: List<SeasonSource>, val quests: List<SeasonQuest>, val weekEndsAt: String,
    val rewards: List<SeasonReward>, val next: NextSeason?, val perDay: Map<String, Int>?, val bonusEvery: Int, val bonusSp: Int,
    val bonusGot: Int, val bonusToNext: Int?,
)
data class TopRow(val rank: Int, val userId: String, val name: String, val avatarVersion: Int, val xp: Int, val level: Int, val me: Boolean)
data class BingoCell(val id: String, val title: String, val emoji: String, val goal: Int, val progress: Int, val done: Boolean)
data class Bingo(val started: Boolean, val startsAt: String, val season: String, val endsAt: String, val cells: List<BingoCell>,
    val lines: List<Int>, val linesTotal: Int, val full: Boolean, val next: NextSeason?)
data class Person(val id: String, val name: String, val avatarVersion: Int, val relation: String, val library: Int, val completed: Int,
    val level: Int, val creator: Boolean, val mutual: Int = 0, val requestedAt: String? = null)
data class PeoplePage(val items: List<Person>, val total: Int, val nextOffset: Int, val hasMore: Boolean)
data class Face(val id: String, val name: String, val avatarVersion: Int)
// the Creator's reports: one format, drawn the same way in every app
data class ReportField(val name: String, val label: String, val multiline: Boolean, val value: String)
data class ReportAction(val label: String, val method: String, val path: String, val body: JSONObject, val fields: List<ReportField>,
    val optionsName: String?, val options: List<Pair<String, String>>, val confirm: String?)
data class ReportRow(val cells: List<String>, val tone: String?, val actions: List<ReportAction>)
data class ReportSection(val title: String, val note: String?, val columns: List<String>, val rows: List<ReportRow>, val actions: List<ReportAction>)
data class Report(val id: String, val title: String, val summary: List<Triple<String, String, String?>>, val sections: List<ReportSection>, val actions: List<ReportAction>)
data class Friends(val friends: List<Person>, val incoming: List<Person>, val outgoing: List<Person>)
data class FeedEvent(val userId: String, val name: String, val avatarVersion: Int, val gameId: Int, val status: String?, val rating: Int?,
    val favorite: Boolean, val at: String)
data class PublicProfile(val person: Person, val achievements: Int, val library: List<LibraryItem>?, val sp: Int, val level: Int,
    val levelFrom: Int, val levelTo: Int, val friendsCount: Int = 0, val mutualFriends: List<Face> = emptyList(), val lastSeen: String? = null)
data class QuestSummary(val id: String, val kind: String, val emoji: String, val colors: List<Long>, val title: String, val subtitle: String,
    val startsAt: String?, val endsAt: String?, val phase: String, val dateConfirmed: Boolean, val tasksDone: Int, val tasksTotal: Int, val achievementsGot: Int)
data class QuestTask(val title: String, val need: Int, val have: Int, val done: Boolean)
data class EventAch(val code: String, val gold: Boolean, val title: String, val description: String, val emoji: String, val unlockedAt: String?)
data class QuestGoal(val target: Int, val done: Int, val people: Int, val reached: Boolean, val mine: Int, val what: String? = null, val whatEn: String? = null)
data class QuestDetail(val summary: QuestSummary, val platformId: Int?, val players: Int, val tasks: List<QuestTask>, val achievements: List<EventAch>, val goal: QuestGoal?)
data class Nominee(val id: String, val name: String, val studio: String?, val gameId: Int?, val picks: Int?)
data class EventCategory(val id: String, val name: String, val points: Int, val myPick: String?, val winner: String?, val nominees: List<Nominee>)
data class PredictEvent(val id: String, val series: String, val title: String, val subtitle: String, val lockAt: String, val ceremonyAt: String,
    val locked: Boolean, val dateConfirmed: Boolean, val participants: Int, val categories: List<EventCategory>,
    val predicted: Int, val points: Int, val guessed: Int, val decided: Int, val achievements: List<EventAch>)

// ---- wave 3: quiz, stats, collection, lists, notifications, comments ----
data class QuizState(val day: String, val image: String, val fx: Float, val fy: Float, val maxAttempts: Int, val attempts: Int, val finished: Boolean,
    val solved: Boolean, val points: Int, val guesses: List<Pair<Int, String>>, val year: Int?, val platform: String?, val genre: String?,
    val developer: String?, val answer: Game?, val streak: Int, val playedToday: Int, val solvedToday: Int)
data class LeaderRow(val rank: Int, val userId: String, val name: String, val avatarVersion: Int, val value: Long, val me: Boolean)
data class YearGame(val id: Int, val name: String?, val rating: Int?)
data class YearSummary(val year: Int, val completed: Int, val added: Int, val rated: Int, val dropped: Int, val activeDays: Int,
    val achievements: Int, val sp: Int, val comments: Int, val months: List<Int>, val bestMonth: Int?, val platforms: List<Pair<String, Int>>,
    val decade: Int?, val top: List<YearGame>, val first: YearGame?, val last: YearGame?, val seconds: Long, val longest: YearGame?, val longestSeconds: Long, val genre: String?)
data class Copy(val id: Long, val gameId: Int, val platform: String?, val region: String?, val hasCart: Boolean, val hasBox: Boolean,
    val hasManual: Boolean, val sealed: Boolean, val condition: String?, val price: Double?, val currency: String?, val acquiredOn: String?, val note: String?)
data class CollectionData(val items: List<Copy>, val copies: Int, val games: Int, val complete: Int, val totals: List<Triple<String, Double, Int>>)
data class GameList(val id: Long, val title: String, val description: String?, val public: Boolean, val count: Int, val likes: Int,
    val liked: Boolean, val preview: List<Int>, val mine: Boolean, val ownerId: String, val ownerName: String, val ownerAvatar: Int, val hasGame: Boolean)
data class ListDetail(val list: GameList, val items: List<Pair<Int, String?>>)
data class Notice(val id: Long, val kind: String, val payload: JSONObject, val read: Boolean, val createdAt: String)
data class Comment(val id: Long, val userId: String, val name: String, val avatarVersion: Int, val body: String, val createdAt: String,
    val rating: Int?, val likes: Int, val liked: Boolean, val gameId: Int, val gameName: String?)

// ---- wave 4: messages, news, Steam, RetroAchievements, cosmetics, Creator tools ----
data class ChatMessage(val id: Long, val mine: Boolean, val body: String, val gameId: Int?, val createdAt: String, val read: Boolean)
data class Conversation(val userId: String, val name: String, val avatarVersion: Int, val unread: Int, val last: ChatMessage)
data class ChatThread(val userId: String, val name: String, val avatarVersion: Int, val items: List<ChatMessage>, val canWrite: Boolean, val blockedByMe: Boolean? = null)
data class NewsItem(val id: Long, val title: String, val body: String, val imageUrl: String?, val gameId: Int?, val author: String?,
    val createdAt: String, val likes: Int, val liked: Boolean, val comments: Int,
    val issue: Int? = null, val category: String = "news", val partsTitle: String? = null, val part: Int? = null)
val JOURNAL_CATS = listOf("news", "history", "review", "research", "analytics", "series", "platforms", "studio")
data class SteamStatus(val configured: Boolean, val steamId: String?, val importedAt: String?)
data class SteamResult(val owned: Int, val matched: Int, val added: Int, val already: Int, val hours: Int, val unmatched: List<String>)
data class RaGame(val title: String, val console: String, val icon: String?, val total: Int, val earned: Int, val award: String?, val raId: Int = 0)
data class RaConsole(val console: String, val games: Int, val beaten: Int, val mastered: Int, val earned: Int, val total: Int)
data class RaGameAch(val title: String, val description: String, val points: Int, val badge: String?, val earned: Boolean, val hardcore: Boolean, val at: String?, val rarity: Double?)
data class RaGameDetail(val title: String, val console: String, val players: Int, val total: Int, val earned: Int, val points: Int, val pointsEarned: Int, val achievements: List<RaGameAch>)
data class DiaryEntry(val id: Int, val name: String?, val rating: Int?, val note: String?, val completedAt: String?, val platform: String?, val releaseYear: Int?, val seconds: Long, val genres: List<String>)
data class DiaryStat(val id: Int?, val name: String, val count: Int, val avgRating: Double?, val gameId: Int? = null)
data class Diary(val total: Int, val avgRating: Double?, val seconds: Long, val byGenre: List<DiaryStat>, val bySeries: List<DiaryStat>, val byPlatform: List<DiaryStat>, val entries: List<DiaryEntry>)
data class RaAch(val title: String, val description: String, val points: Int, val hardcore: Boolean, val badge: String?, val game: String, val at: String)
data class RaSummary(val user: String, val avatar: String?, val points: Int, val truePoints: Int, val gamesCount: Int, val beaten: Int,
    val mastered: Int, val games: List<RaGame>, val recent: List<RaAch>, val byConsole: List<RaConsole> = emptyList())
data class RaState(val configured: Boolean, val linked: Boolean, val summary: RaSummary?)
data class CosItem(val code: String, val unlocked: Boolean, val progress: Int, val goal: Int, val month: String?, val kind: String?, val name: String?, val emoji: String?, val hint: String? = null)
data class HolidayDoor(val day: Int, val date: String, val state: String, val emoji: String?, val sp: Int?)
data class HolidayItem(val name: String, val style: String?, val emoji: String?, val hint: String, val kind: String, val goal: Int)
data class Holiday(val opened: Int, val doors: List<HolidayDoor>, val stats: Map<String, Int>, val items: List<HolidayItem>)
data class Cosmetics(val frame: String, val background: String, val badge: String, val frames: List<CosItem>, val backgrounds: List<CosItem>, val badges: List<CosItem>)
data class ModItem(val kind: String, val id: Long, val body: String, val gameId: Int?, val gameName: String?, val authorId: String,
    val authorName: String, val reports: Int, val reasons: List<String>, val createdAt: String)
data class DupCandidate(val id: Int, val name: String, val year: Int?, val platforms: List<String>, val why: List<String>)
data class UserGameEntry(val game: Game, val addedBy: String?, val createdAt: String, val inLibraries: Int, val suspect: Boolean, val duplicates: List<DupCandidate>)
data class HiddenGame(val id: Int, val name: String?, val reason: String?, val at: String, val by: String?)
data class AdminUser(val id: String, val email: String, val name: String, val role: String, val banned: Boolean, val banReason: String?, val avatarVersion: Int)

private fun JSONObject.str(k: String): String? = if (isNull(k)) null else optString(k)
private fun JSONObject.intOrNull(k: String): Int? = if (isNull(k)) null else optInt(k)
private fun JSONArray?.strings(): List<String> = if (this == null) emptyList() else List(length()) { optString(it) }
private fun JSONArray?.ints(): List<Int> = if (this == null) emptyList() else List(length()) { optInt(it) }
internal fun JSONArray?.objects(): List<JSONObject> = if (this == null) emptyList() else List(length()) { getJSONObject(it) }

fun parseGame(o: JSONObject) = Game(
    o.getInt("id"), o.optString("name"), o.str("summary"), o.str("releaseDate"), o.intOrNull("rating"), o.str("cover"),
    o.optJSONArray("genres").strings(), o.optJSONArray("platforms").strings(), o.optJSONArray("screenshots").strings(),
    o.optJSONArray("developers").strings(), o.optJSONArray("platformIds").ints(),
)

internal fun completedPlatforms(o: JSONObject, field: String = "completedOnList"): List<String> {
    val raw = o.opt(field)
    val values = when (raw) {
        is JSONArray -> (0 until raw.length()).mapNotNull { raw.opt(it) as? String }
        is String -> raw.split('\n')
        else -> if (field == "completedOnList" && !o.has(field)) o.str("completedOn")?.split('\n').orEmpty() else emptyList()
    }
    return values.map { it.trim().replace('\n',' ') }.filter { it.isNotBlank() }.distinct()
}

private fun parseLib(o: JSONObject) = LibraryItem(
    o.getInt("gameId"), o.str("status"), o.intOrNull("rating"), o.str("note"), o.optBoolean("favorite", false), o.str("updatedAt") ?: "", o.str("revision"), completedPlatforms(o), completedPlatforms(o,"plannedOn"),
)

fun avatarUrl(userId: String, version: Int) = "$BASE_URL/v1/users/$userId/avatar?v=$version"

/** Where the app keeps its files: %APPDATA%\SvagaArchive on Windows. */
/** Errors that reached the top, kept in a small file so a bug report can carry them. */
object ErrorLog {
    private val file get() = java.io.File(AppDirs.root, "errors.log")
    fun install() {
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { t, e ->
            runCatching {
                val old = if (file.exists()) file.readText().takeLast(12000) else ""
                file.writeText(old + "\n" + java.time.LocalDateTime.now().withNano(0) + " " + t.name + ": " + e.stackTraceToString().take(3000))
            }
            previous?.uncaughtException(t, e)
        }
    }
    fun read(): String? = runCatching { file.takeIf { it.exists() }?.readText()?.takeLast(15000) }.getOrNull()
}

object AppDirs {
    val root: File by lazy {
        val base = System.getenv("APPDATA")?.let { File(it) } ?: File(System.getProperty("user.home"), ".svaga")
        File(base, "SvagaArchive").apply { mkdirs() }
    }
    val cache: File by lazy {
        val base = System.getenv("LOCALAPPDATA")?.let { File(it, "SvagaArchive") } ?: File(root, "cache-root")
        File(base, "cache").apply { mkdirs() }
    }
}

/** Tokens and settings, saved to a small JSON file. */
internal data class DesktopSession(val identity: String?, val userId: String, val access: String?, val refresh: String?)

/** Copy-on-write session file: settings and a complete token pair are committed together. */
internal class DesktopSessionFile(private val file: File) {
    private var data: JSONObject = if (file.exists()) JSONObject(file.readText(Charsets.UTF_8)) else JSONObject()

    @Synchronized
    fun snapshot(): DesktopSession {
        val access = data.str("access")
        val id = data.optString("userId")
        return DesktopSession(if (access == null) null else data.str("sessionIdentity") ?: "legacy:$id", id, access, data.str("refresh"))
    }

    @Synchronized
    fun same(expected: DesktopSession): Boolean = snapshot().let {
        it.identity == expected.identity && it.userId == expected.userId
    }

    @Synchronized
    fun change(work: (JSONObject) -> Unit) {
        val next = JSONObject(data.toString())
        work(next)
        val parent = file.absoluteFile.parentFile
        if (!parent.exists() && !parent.mkdirs()) throw java.io.IOException("Cannot create session directory")
        val tmp = java.nio.file.Files.createTempFile(parent.toPath(), "session-", ".tmp")
        try {
            java.nio.file.Files.writeString(tmp, next.toString(), Charsets.UTF_8)
            try {
                java.nio.file.Files.move(tmp, file.toPath(), java.nio.file.StandardCopyOption.ATOMIC_MOVE, java.nio.file.StandardCopyOption.REPLACE_EXISTING)
            } catch (_: java.nio.file.AtomicMoveNotSupportedException) {
                java.nio.file.Files.move(tmp, file.toPath(), java.nio.file.StandardCopyOption.REPLACE_EXISTING)
            }
            data = next
        } finally { java.nio.file.Files.deleteIfExists(tmp) }
    }

    @Synchronized
    fun string(key: String, default: String) = data.optString(key, default)
    @Synchronized
    fun bool(key: String, default: Boolean) = data.optBoolean(key, default)

    @Synchronized
    fun replace(expected: DesktopSession, response: JSONObject) {
        if (!same(expected)) throw ApiException("session_changed", 0)
        val id = response.optJSONObject("user")?.str("id").orEmpty()
        val access = response.str("accessToken").orEmpty()
        val refresh = response.str("refreshToken").orEmpty()
        if (id.isBlank() || access.isBlank() || refresh.isBlank()) throw ApiException("invalid_response", 0)
        change { it.put("access", access).put("refresh", refresh).put("userId", id)
            .put("sessionIdentity", java.util.UUID.randomUUID().toString()) }
    }

    @Synchronized
    fun rotate(expected: DesktopSession, response: JSONObject) {
        if (!same(expected) || snapshot().refresh != expected.refresh) throw ApiException("session_changed", 0)
        val access = response.str("accessToken").orEmpty()
        val refresh = response.str("refreshToken").orEmpty()
        if (access.isBlank() || refresh.isBlank()) throw ApiException("invalid_response", 0)
        change { it.put("access", access).put("refresh", refresh) }
    }

    @Synchronized
    fun clear(expected: DesktopSession): Boolean {
        if (!same(expected)) return false
        change { o -> listOf("access", "refresh", "userId", "sessionIdentity").forEach { o.remove(it) } }
        return true
    }
}

object Store {
    private val state by lazy { DesktopSessionFile(File(AppDirs.root, "session.json")) }
    internal val refreshLock = Any()
    internal fun snapshot() = state.snapshot()
    internal fun same(expected: DesktopSession) = state.same(expected)
    internal fun replace(expected: DesktopSession, response: JSONObject) = state.replace(expected, response)
    internal fun rotate(expected: DesktopSession, response: JSONObject) = state.rotate(expected, response)
    internal fun clearIfCurrent(expected: DesktopSession) = state.clear(expected)
    val access: String? get() = snapshot().access
    val refresh: String? get() = snapshot().refresh
    val userId: String get() = snapshot().userId
    var lang: String
        get() = state.string("lang", "ru")
        set(v) { state.change { it.put("lang", v) } }
    var nyDecor: Boolean
        get() = state.bool("nyDecor", true)
        set(v) { state.change { it.put("nyDecor", v) } }
    var nySnow: Boolean
        get() = state.bool("nySnow", true)
        set(v) { state.change { it.put("nySnow", v) } }
    var hideAdded: Boolean
        get() = state.bool("hideAdded", false)
        set(v) { state.change { it.put("hideAdded", v) } }
    fun clearSession() { state.clear(snapshot()) }
}

class Api : LibraryApi {
    private val http: HttpClient = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(15)).followRedirects(HttpClient.Redirect.NORMAL).build()
    private val refreshLock = Store.refreshLock
    private val requestSession = ThreadLocal<DesktopSession>()

    /** Called when the server definitively rejected the session (sign-in needed again). */
    var onSignedOut: () -> Unit = {}

    private fun execute(method: String, path: String, body: JSONObject?, auth: Boolean, raw: ByteArray? = null, accessToken: String? = null): JSONObject {
        val b = HttpRequest.newBuilder(URI.create(BASE_URL + path)).timeout(Duration.ofSeconds(30))
            .header("Accept", "application/json").header("X-Client", "svaga-archive-desktop/$APP_VERSION")
            .header("Accept-Language", Store.lang)
        if (auth) accessToken?.let { b.header("Authorization", "Bearer $it") }
        val pub = when {
            raw != null -> HttpRequest.BodyPublishers.ofByteArray(raw)
            body != null -> HttpRequest.BodyPublishers.ofString(body.toString())
            else -> HttpRequest.BodyPublishers.noBody()
        }
        if (raw != null) b.header("Content-Type", "image/jpeg") else if (body != null) b.header("Content-Type", "application/json")
        b.method(method, pub)
        val resp = try {
            http.send(b.build(), HttpResponse.BodyHandlers.ofString())
        } catch (e: java.io.IOException) {
            throw ApiException("network", 0)
        }
        val text = resp.body().orEmpty()
        val ok = resp.statusCode() in 200..299
        val obj = try {
            if (text.isBlank() && ok && resp.statusCode() !in listOf(204, 205)) throw ApiException("invalid_response", 0)
            JSONObject(text.ifBlank { "{}" })
        } catch (_: Exception) {
            if (ok) throw ApiException("invalid_response", 0)
            JSONObject()
        }
        if (!ok) throw ApiException(obj.optString("error", "http_${resp.statusCode()}"), resp.statusCode())
        return obj
    }

    private fun assertSession(expected: DesktopSession) {
        if (!Store.same(expected)) throw ApiException("session_changed", 0)
    }

    private fun endSession(expected: DesktopSession) {
        if (Store.clearIfCurrent(expected)) onSignedOut()
    }

    private fun refreshTokens(used: DesktopSession): Boolean = synchronized(refreshLock) {
        assertSession(used)
        val current = Store.snapshot()
        if (current.identity != used.identity || current.userId != used.userId) throw ApiException("session_changed", 0)
        if (current.access != null && current.access != used.access) return@synchronized true
        val rt = current.refresh
        if (rt == null) {
            endSession(current)
            return@synchronized false
        }
        try {
            val o = execute("POST", "/v1/auth/refresh", JSONObject().put("refreshToken", rt), false)
            Store.rotate(current, o)
            true
        } catch (e: ApiException) {
            assertSession(used)
            if (e.http == 401 || e.http == 403) {
                endSession(current)
                false
            } else throw e
        }
    }

    private fun call(method: String, path: String, body: JSONObject? = null, raw: ByteArray? = null): JSONObject {
        val used = requestSession.get() ?: Store.snapshot()
        assertSession(used)
        try {
            val result = execute(method, path, body, true, raw, used.access)
            assertSession(used)
            return result
        } catch (e: ApiException) {
            assertSession(used)
            if (e.http == 401 && used.access != null) {
                if (refreshTokens(used)) {
                    val retry = Store.snapshot()
                    if (retry.identity != used.identity || retry.userId != used.userId) throw ApiException("session_changed", 0)
                    val result = execute(method, path, body, true, raw, retry.access)
                    assertSession(used)
                    return result
                }
            } else if (e.http == 403 && e.code == "banned") {
                endSession(used)
            }
            throw e
        }
    }

    private suspend fun <T> io(block: () -> T): T {
        val expected = Store.snapshot()
        return withContext(Dispatchers.IO) {
            requestSession.set(expected)
            try {
                assertSession(expected)
                block()
            } finally { requestSession.remove() }
        }
    }
    private fun enc(s: String) = URLEncoder.encode(s, "UTF-8")

    private fun saveSession(o: JSONObject) = Store.replace(requestSession.get() ?: Store.snapshot(), o)

    // ---- sign-in ----
    suspend fun login(email: String, password: String) = io {
        saveSession(execute("POST", "/v1/auth/login", JSONObject().put("email", email.trim()).put("password", password), false))
    }

    suspend fun register(email: String, password: String, name: String) = io {
        val b = JSONObject().put("email", email.trim()).put("password", password)
        if (name.isNotBlank()) b.put("displayName", name.trim())
        saveSession(execute("POST", "/v1/auth/register", b, false))
    }

    suspend fun deviceStart(): DeviceCode = io {
        val name = "Windows · " + (System.getenv("COMPUTERNAME") ?: runCatching { java.net.InetAddress.getLocalHost().hostName }.getOrNull() ?: "ПК")
        val o = execute("POST", "/v1/auth/device/start", JSONObject().put("name", name), false)
        DeviceCode(o.getString("code"), o.getString("pollToken"), o.optInt("expiresIn", 600), o.optInt("interval", 3))
    }

    /** The Telegram bot's @name when Telegram is on at the server: the code can be confirmed there too. */
    suspend fun feedback(kind: String, text: String, log: String?) = io {
        val b = JSONObject().put("kind", kind).put("text", text).put("version", APP_VERSION)
            .put("device", "${System.getProperty("os.name")} ${System.getProperty("os.version")}".take(80))
        if (!log.isNullOrBlank()) b.put("log", log)
        execute("POST", "/v1/feedback", b, requestSession.get()?.access != null, accessToken = requestSession.get()?.access)
    }

    suspend fun telegramBot(): String? = io {
        val o = execute("GET", "/v1/telegram/info", null, false)
        if (o.optBoolean("enabled")) o.str("bot") else null
    }

    suspend fun maxBot(): String? = io {
        val o = execute("GET", "/v1/max/info", null, false)
        o.optString("botUsername").trim().trimStart('@').takeIf { o.optBoolean("enabled") && it.isNotBlank() }
    }

    /** Google / VK in the browser: they confirm the device code this PC is waiting on. */
    fun oauthUrl(provider: String, code: String) = "$BASE_URL/v1/auth/oauth/$provider/start?device=${code.replace("-", "")}"

    /** Enabled sign-in services and the ones not connected on the server yet (Yandex). */
    suspend fun providers(): Pair<List<String>, List<String>> = io {
        val o = execute("GET", "/v1/auth/providers", null, false)
        o.optJSONArray("providers").strings() to o.optJSONArray("paused").strings()
    }

    suspend fun identities(): Identities = io {
        val o = call("GET", "/v1/me/identities")
        Identities(o.optBoolean("hasPassword", true), o.optJSONArray("items").objects().map { Identity(it.optString("provider"), it.str("name"), it.str("email")) })
    }

    suspend fun identityLinkUrl(provider: String): String = io {
        call("POST", "/v1/me/identities/$provider/start", JSONObject().put("ret", "page")).getString("url")
    }

    suspend fun unlinkIdentity(provider: String) = io { call("DELETE", "/v1/me/identities/$provider"); Unit }

    suspend fun telegramLinkUrl(): String = io { call("POST", "/v1/telegram/link-start", JSONObject()).getString("url") }

    suspend fun activity(days: Int = 182): List<ActivityDay> = io {
        call("GET", "/v1/me/activity?days=$days").optJSONArray("days").objects().map {
            ActivityDay(it.optString("day"), it.optInt("count"), it.optInt("library"), it.optInt("friends"), it.optInt("comments"), it.optInt("likes"), it.optLong("seconds"))
        }
    }

    suspend fun myEvents(limit: Int = 20): List<MyEvent> = io {
        call("GET", "/v1/me/events?limit=$limit").optJSONArray("items").objects().map {
            MyEvent(it.optString("kind"), it.optString("at"), it.str("userId"), it.str("name"), it.intOrNull("gameId"),
                if (it.isNull("ref")) null else it.optLong("ref"), it.str("text"))
        }
    }

    /** "pending", "expired" or "ok" (the session is saved). */
    suspend fun devicePoll(token: String): String = io {
        val o = execute("POST", "/v1/auth/device/poll", JSONObject().put("pollToken", token), false)
        val st = o.optString("status")
        if (st == "ok") saveSession(o)
        st
    }

    suspend fun logout() = io {
        val expected = requestSession.get() ?: Store.snapshot()
        synchronized(refreshLock) {
            if (Store.same(expected)) {
                val current = Store.snapshot()
                runCatching { current.refresh?.let { execute("POST", "/v1/auth/logout", JSONObject().put("refreshToken", it), false) } }
                Store.clearIfCurrent(expected)
            }
        }
        Unit
    }

    // ---- profile ----
    suspend fun me(): Profile = io {
        val o = call("GET", "/v1/me")
        Profile(o.optString("id"), o.optString("email"), o.str("displayName") ?: "", o.optInt("avatarVersion"), o.optString("role", "user"),
            o.optInt("sp"), o.optInt("level", 1), o.optBoolean("emailVerified", true), o.optBoolean("mailOn", false))
    }

    suspend fun forgot(email: String) = io { execute("POST", "/v1/auth/forgot", JSONObject().put("email", email), false) }
    suspend fun reset(email: String, code: String, password: String) =
        io { execute("POST", "/v1/auth/reset", JSONObject().put("email", email).put("code", code).put("password", password), false) }

    internal fun sessionIdentity(): String? = Store.snapshot().identity

    suspend fun activeSessions(): List<ActiveIdSession> = io {
        parseActiveIdSessions(call("GET", "/v1/me/sessions"))
    }
    suspend fun revokeSession(id: String) = io {
        if (!activeSessionId.matches(id)) throw ApiException("invalid_session_id", 0)
        if (!call("DELETE", "/v1/me/sessions/$id").optBoolean("ok", false))
            throw ApiException("invalid_response", 0)
    }

    suspend fun accountSecurity(): AccountSecurityStatus = io {
        val o = call("GET", "/v1/me/account/security")
        AccountSecurityStatus(o.optString("email").takeIf { !o.isNull("email") && it.isNotBlank() },
            o.getBoolean("emailVerified"), o.getBoolean("hasPassword"), o.getBoolean("mailOn"), o.getBoolean("canDelete"))
    }
    suspend fun emailLinkSend(email: String, currentPassword: String) = io {
        call("POST", "/v1/me/email/link/send-code", JSONObject().put("email", email.trim()).put("currentPassword", currentPassword))
    }
    suspend fun emailLinkConfirm(email: String, code: String) = io {
        check(call("POST", "/v1/me/email/link/confirm", JSONObject().put("email", email.trim()).put("code", code)).optBoolean("ok"))
    }
    suspend fun passwordSet(password: String) = io {
        val o = call("POST", "/v1/me/password/set", JSONObject().put("password", password))
        check(o.optBoolean("ok") && o.optBoolean("reauthenticate"))
    }
    suspend fun passwordChange(currentPassword: String, password: String) = io {
        val o = call("POST", "/v1/me/password/change", JSONObject().put("currentPassword", currentPassword).put("password", password))
        check(o.optBoolean("ok") && o.optBoolean("reauthenticate"))
    }
    suspend fun deleteAccount(currentPassword: String = "") = io {
        check(call("DELETE", "/v1/me", JSONObject().put("confirm", "DELETE").put("currentPassword", currentPassword)).optBoolean("ok"))
    }

    suspend fun emailSendCode() = io { call("POST", "/v1/me/email/send-code", JSONObject()) }
    suspend fun emailConfirm(code: String) = io { call("POST", "/v1/me/email/confirm", JSONObject().put("code", code)) }

    suspend fun achievements(): Achievements = io {
        val o = call("GET", "/v1/me/achievements")
        val st = o.optJSONObject("stats") ?: JSONObject()
        Achievements(
            o.optInt("sp"), o.optInt("level", 1), o.optInt("levelFrom"), o.optInt("levelTo", 100),
            st.keys().asSequence().associateWith { st.optInt(it) },
            o.optJSONArray("items").objects().map { a ->
                AchItem(
                    a.optString("code"), a.optString("category"), a.optBoolean("secret"), a.optBoolean("hidden"), a.optInt("tier"),
                    a.optJSONArray("tiers").objects().map { AchTier(it.optInt("tier"), it.optInt("goal", 1), it.optInt("sp"), it.str("unlockedAt")) },
                    a.optInt("progress"), a.optInt("goal", 1), a.optBoolean("maxed"), a.str("unlockedAt"),
                    a.optDouble("rarity", 0.0).let { if (it.isNaN()) 0.0 else it }, a.str("title"), a.str("description"), a.str("emoji"),
                )
            },
        )
    }

    // ---- catalog ----
    suspend fun releaseFollows(): Set<Int> = io {
        val ids = call("GET", "/v1/me/release-follows").optJSONArray("ids") ?: throw ApiException("invalid_response", 0)
        (0 until ids.length()).map { i ->
            val n = ids.opt(i) as? Number ?: throw ApiException("invalid_response", 0)
            val id = n.toInt()
            if (id <= 0 || n.toDouble() != id.toDouble()) throw ApiException("invalid_response", 0)
            id
        }.toSet()
    }

    suspend fun setReleaseFollow(id: Int, on: Boolean) = io {
        if (id <= 0) throw ApiException("invalid_id", 0)
        if (call(if (on) "PUT" else "DELETE", "/v1/me/release-follows/$id").opt("following") != on)
            throw ApiException("invalid_response", 0)
    }
    private fun discoveryRows(o: JSONObject): List<JSONObject> {
        val rows = o.optJSONArray("items") ?: throw ApiException("invalid_response", 0)
        return (0 until rows.length()).map { i ->
            val row = rows.optJSONObject(i) ?: throw ApiException("invalid_response", 0)
            if (row.optInt("id",0) <= 0 || row.opt("name") !is String) throw ApiException("invalid_response", 0)
            row
        }
    }
    suspend fun recommendations(): DiscoveryRecommendations = io {
        val o = call("GET", "/v1/me/recommendations")
        DiscoveryRecommendations(discoveryRows(o).map(::parseGame), o.opt("personal") == true)
    }
    suspend fun onThisDay(): DiscoveryAnniversaries = io {
        val o = call("GET", "/v1/onthisday")
        val consoles = o.optJSONArray("platforms") ?: throw ApiException("invalid_response", 0)
        val platforms = (0 until consoles.length()).map { i ->
            val p = consoles.optJSONObject(i) ?: throw ApiException("invalid_response", 0)
            if (p.opt("name") !is String || p.optInt("yearsAgo",-1) < 0 || p.optInt("year",0) <= 0)
                throw ApiException("invalid_response", 0)
            DiscoveryConsole(p.optString("name"),p.optString("region"),p.optInt("year"),p.optInt("yearsAgo"))
        }
        val games = discoveryRows(o).map {
            if (it.optInt("yearsAgo",-1) < 0) throw ApiException("invalid_response", 0)
            DiscoveryAnniversary(parseGame(it),it.optInt("yearsAgo"))
        }
        DiscoveryAnniversaries(games,platforms)
    }

    suspend fun browse(section: String, platform: Int?, offset: Int): Page = io {
        val q = StringBuilder("/v1/catalog/browse?section=$section&offset=$offset")
        platform?.let { q.append("&platform=").append(it) }
        val o = call("GET", q.toString())
        val items = o.optJSONArray("items").objects().map { parseGame(it) }
        Page(items, o.optInt("nextOffset", -1), if (o.has("hasMore")) o.optBoolean("hasMore") else items.isNotEmpty())
    }

    suspend fun search(query: String, platform: Int?, offset: Int): Page = io {
        val q = StringBuilder("/v1/catalog/search?q=").append(enc(query)).append("&offset=").append(offset)
        platform?.let { q.append("&platform=").append(it) }
        val o = call("GET", q.toString())
        val items = o.optJSONArray("items").objects().map { parseGame(it) }
        Page(items, o.optInt("nextOffset", -1), if (o.has("hasMore")) o.optBoolean("hasMore") else items.isNotEmpty())
    }

    suspend fun game(id: Int): Game = io { parseGame(call("GET", "/v1/catalog/games/$id")) }

    suspend fun translation(id: Int, lang: String): String? = io {
        runCatching { call("GET", "/v1/catalog/games/$id/translation?lang=$lang").str("summary") }.getOrNull()
    }

    suspend fun platformMap(): PlatformMap = io { parsePlatformMap(call("GET", "/v1/me/platform-map")) }

    suspend fun series(id: Int): Series = io { parseSeries(call("GET", "/v1/catalog/games/$id/series")) }

    suspend fun similar(id: Int): List<Game> = io {
        runCatching { call("GET", "/v1/catalog/games/$id/similar").optJSONArray("similar").objects().map { parseGame(it) } }.getOrDefault(emptyList())
    }

    override suspend fun gamesByIds(ids: List<Int>): List<Game> = io {
        ids.chunked(50).flatMap { part -> call("GET", "/v1/catalog/games?ids=" + part.joinToString(",")).optJSONArray("items").objects().map { parseGame(it) } }
    }

    suspend fun platforms(): List<Platform> = io {
        call("GET", "/v1/catalog/platforms").optJSONArray("items").objects().map {
            Platform(it.getInt("id"), it.optString("name"), it.optString("short"), it.str("logo"), it.intOrNull("games"))
        }
    }

    // ---- library ----
    override suspend fun library(): List<LibraryItem> = libraryState().items

    override suspend fun libraryState(): DesktopLibraryEnvelope = io {
        val o = call("GET", "/v1/library")
        val arr = o.optJSONArray("items") ?: throw ApiException("invalid_response", 0)
        val items = arr.objects().map { parseLib(it) }
        val supported = o.optBoolean("conditionalWrites", false)
        if (supported && items.any { !validLibraryRevision(it.revision) }) throw ApiException("invalid_response", 0)
        DesktopLibraryEnvelope(items, supported)
    }

    override suspend fun updateLibrary(gameId: Int, fields: JSONObject): LibraryItem =
        updateLibraryConditional(gameId, fields, null)

    override suspend fun updateLibraryConditional(gameId: Int, fields: JSONObject, revision: String?): LibraryItem = io {
        val path = if (fields.has("plannedOn")) "/v1/library/$gameId/platform-plan" else "/v1/library/$gameId"
        val o = call("PUT", path + (revision?.let { "?ifRevision=$it" } ?: ""), fields)
        if (fields.has("plannedOn") && o.optJSONArray("plannedOn") == null) throw ApiException("invalid_response", 0)
        val item = LibraryItem(gameId, o.str("status"), o.intOrNull("rating"), o.str("note"), o.optBoolean("favorite"), java.time.Instant.now().toString(), o.str("revision"), completedPlatforms(o), completedPlatforms(o,"plannedOn"))
        if (revision != null && !validLibraryRevision(item.revision)) throw ApiException("invalid_response", 0)
        item
    }

    override suspend fun removeFromLibrary(gameId: Int) = removeLibraryConditional(gameId, null)

    override suspend fun removeLibraryConditional(gameId: Int, revision: String?) = io {
        call("DELETE", "/v1/library/$gameId" + (revision?.let { "?ifRevision=$it" } ?: "")); Unit
    }

    override suspend fun playtime(): Map<Int, Long> = io {
        call("GET", "/v1/me/playtime").optJSONArray("items").objects().associate { it.optInt("gameId") to it.optLong("seconds") }
    }

    override suspend fun setPlaytimeTotal(gameId: Int, hours: Double): Long = io {
        call("PUT", "/v1/me/playtime/$gameId/total", JSONObject().put("hours", hours)).optLong("seconds")
    }
    // ---- season and bingo ----
    private fun nextSeason(o: JSONObject): NextSeason? = o.optJSONObject("next")?.let { NextSeason(it.optInt("number"), it.optString("season"), it.optString("startsAt")) }

    suspend fun season(): SeasonPass = io {
        val o = call("GET", "/v1/season")
        val lang = if (L.ru) "ru" else "en"
        val b = o.optJSONObject("bonus")
        SeasonPass(
            o.optInt("number", 1), o.optBoolean("started", true), o.optString("startsAt"), o.optString("season"), o.optString("endsAt"),
            o.optInt("xp"), o.optInt("level"), o.optInt("levelXp", 250), o.optInt("maxLevel", 30),
            o.optJSONArray("sources").objects().map { SeasonSource(it.optString("kind"), it.optInt("count"), it.optInt("xp")) },
            o.optJSONArray("quests").objects().map { SeasonQuest(it.optString("id"), it.optString(lang), it.optString("emoji"), it.optInt("goal"), it.optInt("progress"), it.optBoolean("done"), it.optInt("xp")) },
            o.optString("weekEndsAt"),
            o.optJSONArray("rewards").objects().map { SeasonReward(it.optInt("level"), it.optString("kind"), it.optString("code"), it.optBoolean("unlocked")) },
            nextSeason(o), o.optJSONObject("perDay")?.let { pd -> pd.keys().asSequence().associateWith { pd.optInt(it) } },
            b?.optInt("every", 5000) ?: 5000, b?.optInt("sp", 250) ?: 250, b?.optInt("got") ?: 0, b?.let { if (it.isNull("toNext")) null else it.optInt("toNext") },
        )
    }

    suspend fun seasonTop(friends: Boolean): List<TopRow> = io {
        call("GET", "/v1/season/top?scope=" + if (friends) "friends" else "all").optJSONArray("items").objects().map {
            TopRow(it.optInt("rank"), it.optString("userId"), it.optString("name"), it.optInt("avatarVersion"), it.optInt("xp"), it.optInt("level"), it.optBoolean("me"))
        }
    }

    suspend fun bingo(): Bingo = io {
        val o = call("GET", "/v1/bingo")
        val lang = if (L.ru) "ru" else "en"
        Bingo(
            o.optBoolean("started", true), o.optString("startsAt"), o.optString("season"), o.optString("endsAt"),
            o.optJSONArray("cells").objects().map { BingoCell(it.optString("id"), it.optString(lang), it.optString("emoji"), it.optInt("goal"), it.optInt("progress"), it.optBoolean("done")) },
            o.optJSONArray("lines").ints(), o.optInt("linesTotal", 12), o.optBoolean("full"), nextSeason(o),
        )
    }

    // ---- friends ----
    private fun parsePerson(o: JSONObject) = Person(
        o.optString("id"), o.optString("name"), o.optInt("avatarVersion"), o.optString("relation", "none"), o.optInt("library"), o.optInt("completed"),
        o.optInt("level", 1), o.optBoolean("creator"), o.optInt("mutual"), o.str("requestedAt"),
    )

    suspend fun friends(): Friends = io {
        val o = call("GET", "/v1/friends")
        Friends(o.optJSONArray("friends").objects().map { parsePerson(it) }, o.optJSONArray("incoming").objects().map { parsePerson(it) },
            o.optJSONArray("outgoing").objects().map { parsePerson(it) })
    }

    suspend fun users(query: String): List<Person> = io {
        call("GET", "/v1/users?q=" + enc(query) + "&offset=0").optJSONArray("items").objects().map { parsePerson(it) }
    }

    /** All players: sort = new | random | name; the same seed keeps a shuffled order while paging. */
    suspend fun people(query: String, offset: Int, sort: String, seed: String): PeoplePage = io {
        val o = call("GET", "/v1/users?q=" + enc(query) + "&offset=$offset&sort=$sort&seed=" + enc(seed))
        val items = o.optJSONArray("items").objects().map { parsePerson(it) }
        PeoplePage(items, o.optInt("total", items.size), o.optInt("nextOffset", offset + items.size), o.optBoolean("hasMore"))
    }

    suspend fun userLists(id: String): List<GameList> = io {
        if(!activeSessionId.matches(id))throw ApiException("invalid_id",0)
        val o=call("GET","/v1/users/$id/lists")
        val rows=o.optJSONArray("items")?:throw ApiException("invalid_response",0)
        rows.objects().map { row ->
            if(row.optLong("id")<=0||row.opt("title") !is String||row.opt("public") !is Boolean)throw ApiException("invalid_response",0)
            parseList(row)
        }.filter { it.public || id.equals(Store.userId,ignoreCase=true) }
    }
    suspend fun userComments(id: String, offset: Int=0): List<Comment> = io {
        if(!activeSessionId.matches(id)||offset !in 0..2000)throw ApiException("invalid_id",0)
        val rows=call("GET","/v1/users/$id/comments?offset=$offset").optJSONArray("items")?:throw ApiException("invalid_response",0)
        rows.objects().map {
            if(it.optLong("id")<=0||it.opt("body") !is String||it.optString("userId")!=id)throw ApiException("invalid_response",0)
            parseComment(it)
        }
    }
    suspend fun compatibility(id:String): ProfileCompatibility = io {
        if(!activeSessionId.matches(id))throw ApiException("invalid_id",0)
        val o=call("GET","/v1/users/$id/compat")
        if(o.opt("hidden")==true)ProfileCompatibility(true)
        else {
            val percent=o.optInt("percent",-1)
            val shared=o.optInt("shared",-1)
            if(o.opt("hidden")!=false||percent !in 0..100||shared<0)throw ApiException("invalid_response",0)
            fun ids(key:String):List<Int>{
                val arr=o.optJSONArray(key)?:throw ApiException("invalid_response",0)
                if(arr.length()>12)throw ApiException("invalid_response",0)
                return (0 until arr.length()).map { i ->
                    val n=arr.opt(i) as? Number?:throw ApiException("invalid_response",0)
                    val v=n.toInt()
                    if(v<=0||v.toDouble()!=n.toDouble())throw ApiException("invalid_response",0)
                    v
                }
            }
            ProfileCompatibility(false,percent,shared,ids("lovedBoth"),ids("theyHave"),ids("iHave"))
        }
    }
    suspend fun userFriends(id: String): List<Person> = io { call("GET", "/v1/users/$id/friends").optJSONArray("items").objects().map { parsePerson(it) } }
    suspend fun readAllMessages() = io { call("POST", "/v1/messages/read-all", JSONObject()); Unit }
    suspend fun clearReadNotifications() = io { call("DELETE", "/v1/notifications"); Unit }

    // ---- the Creator's reports ----
    suspend fun reports(): List<Triple<String, String, String>> = io {
        call("GET", "/v1/admin/reports").optJSONArray("items").objects().map { Triple(it.optString("id"), it.optString("title"), it.optString("icon")) }
    }
    private fun strings(a: org.json.JSONArray?): List<String> = if (a == null) emptyList() else List(a.length()) { a.optString(it) }
    private fun actions(a: org.json.JSONArray?): List<ReportAction> = a.objects().map { x ->
        val opt = x.optJSONObject("options")
        ReportAction(x.optString("label"), x.optString("method", "POST"), x.optString("path"), x.optJSONObject("body") ?: JSONObject(),
            x.optJSONArray("fields").objects().map { ReportField(it.optString("name"), it.optString("label"), it.optBoolean("multiline"), it.optString("value")) },
            opt?.optString("name"), opt?.optJSONArray("items").objects().map { it.optString("label") to it.optString("value") }, x.str("confirm"))
    }
    suspend fun cardEditor(id: Int): ReportAction = io {
        val o = call("GET", "/v1/admin/catalog/cards/$id/editor")
        actions(org.json.JSONArray().put(o.getJSONObject("action"))).single()
    }
    suspend fun report(id: String, query: String = "", offset: Int = 0): Report = io {
        val suffix = if (id == "catalog-search") "?q=" + enc(query) + "&offset=$offset" else ""
        val o = call("GET", "/v1/admin/reports/$id" + suffix)
        Report(o.optString("id"), o.optString("title"),
            o.optJSONArray("summary").objects().map { Triple(it.optString("label"), it.optString("value"), it.str("tone")) },
            o.optJSONArray("sections").objects().map { sc ->
                ReportSection(sc.optString("title"), sc.str("note"), strings(sc.optJSONArray("columns")),
                    sc.optJSONArray("rows").objects().map { r -> ReportRow(strings(r.optJSONArray("cells")), r.str("tone"), actions(r.optJSONArray("actions"))) },
                    actions(sc.optJSONArray("actions")))
            },
            actions(o.optJSONArray("actions")))
    }
    suspend fun runReportAction(a: ReportAction, values: Map<String, String>) = io {
        val body = JSONObject(a.body.toString())
        values.forEach { (k, v) -> body.put(k, v) }
        call(a.method, a.path, body)
        Unit
    }

    /** add / accept / remove (also declines a request and cancels an own one). */
    suspend fun friendAction(id: String, action: String) = io {
        when (action) {
            "add" -> call("POST", "/v1/friends/$id")
            "accept" -> call("POST", "/v1/friends/$id/accept")
            else -> call("DELETE", "/v1/friends/$id")
        }
        Unit
    }

    suspend fun feed(offset: Int): List<FeedEvent> = io {
        call("GET", "/v1/feed/friends?offset=$offset").optJSONArray("items").objects().map {
            FeedEvent(it.optString("userId"), it.optString("name"), it.optInt("avatarVersion"), it.optInt("gameId"), it.str("status"),
                it.intOrNull("rating"), it.optBoolean("favorite"), it.optString("at"))
        }
    }

    suspend fun publicProfile(id: String): PublicProfile = io {
        val o = call("GET", "/v1/users/$id/profile")
        PublicProfile(
            parsePerson(o.getJSONObject("person")), o.optInt("achievements"),
            if (o.isNull("library")) null else o.getJSONArray("library").objects().map { parseLib(it) },
            o.optInt("sp"), o.optInt("level", 1), o.optInt("levelFrom"), o.optInt("levelTo", 100),
            o.optInt("friendsCount"), o.optJSONArray("mutualFriends").objects().map { Face(it.optString("id"), it.optString("name"), it.optInt("avatarVersion")) },
            o.str("lastSeen"),
        )
    }

    // ---- events ----
    private fun parseEventAch(a: JSONObject) = EventAch(
        a.optString("code"), a.optBoolean("gold"), a.optString(if (L.ru) "title" else "titleEn").ifBlank { a.optString("title") },
        a.optString(if (L.ru) "description" else "descriptionEn").ifBlank { a.optString("description") }, a.optString("emoji", "🏅"), a.str("unlockedAt"),
    )

    private fun parseQuestSummary(o: JSONObject): QuestSummary {
        val colors = o.optJSONArray("colors").strings().mapNotNull { runCatching { 0xFF000000L or it.removePrefix("#").toLong(16) }.getOrNull() }
            .ifEmpty { listOf(0xFF4F7CFFL, 0xFFB98BFFL) }
        return QuestSummary(
            o.optString("id"), o.optString("kind"), o.optString("emoji", "🎉"), colors,
            o.optString(if (L.ru) "title" else "titleEn").ifBlank { o.optString("title") },
            o.optString(if (L.ru) "subtitle" else "subtitleEn").ifBlank { o.optString("subtitle") },
            o.str("startsAt"), o.str("endsAt"), o.optString("phase"), o.optBoolean("dateConfirmed", true),
            o.optInt("tasksDone"), o.optInt("tasksTotal"), o.optInt("achievementsGot"),
        )
    }

    suspend fun quests(): List<QuestSummary> = io { call("GET", "/v1/quests").optJSONArray("items").objects().map { parseQuestSummary(it) } }

    suspend fun quest(id: String): QuestDetail = io {
        val o = call("GET", "/v1/quests/$id")
        QuestDetail(
            parseQuestSummary(o), o.intOrNull("platformId"), o.optInt("players"),
            o.optJSONArray("tasks").objects().map {
                QuestTask(it.optString(if (L.ru) "title" else "titleEn").ifBlank { it.optString("title") }, it.optInt("need"), it.optInt("have"), it.optBoolean("done"))
            },
            o.optJSONArray("achievements").objects().map { parseEventAch(it) },
            o.optJSONObject("goal")?.let { g -> QuestGoal(g.optInt("target"), g.optInt("done"), g.optInt("people"), g.optBoolean("reached"), g.optInt("mine"),
                g.optString("what").takeIf { it.isNotBlank() }, g.optString("whatEn").takeIf { it.isNotBlank() }) },
        )
    }

    suspend fun event(id: String): PredictEvent = io {
        val o = call("GET", "/v1/events/$id")
        val me = o.optJSONObject("me") ?: JSONObject()
        PredictEvent(
            o.optString("id"), o.optString("series", "awards"), o.optString("title"),
            o.optString(if (L.ru) "subtitle" else "subtitleEn").ifBlank { o.optString("subtitle") },
            o.optString("lockAt"), o.optString("ceremonyAt"), o.optBoolean("locked"), o.optBoolean("dateConfirmed", true), o.optInt("participants"),
            o.optJSONArray("categories").objects().map { c ->
                EventCategory(
                    c.optString("id"), c.optString(if (L.ru) "name" else "nameEn").ifBlank { c.optString("name") }, c.optInt("points"), c.str("myPick"), c.str("winner"),
                    c.optJSONArray("nominees").objects().map { n ->
                        Nominee(n.optString("id"), n.optString(if (L.ru) "name" else "nameEn").ifBlank { n.optString("name") }, n.str("studio"), n.intOrNull("gameId"), n.intOrNull("picks"))
                    },
                )
            },
            me.optInt("predicted"), me.optInt("points"), me.optInt("guessed"), me.optInt("decided"),
            o.optJSONArray("achievements").objects().map { parseEventAch(it) },
        )
    }

    suspend fun eventVisit(id: String) = io { runCatching { call("POST", "/v1/events/$id/visit") }; Unit }

    suspend fun predict(id: String, category: String, nominee: String?) = io {
        if (nominee == null) call("DELETE", "/v1/events/$id/predictions/$category")
        else call("PUT", "/v1/events/$id/predictions/$category", JSONObject().put("nomineeId", nominee))
        Unit
    }
    // ---- quiz ----
    private fun parseQuiz(o: JSONObject): QuizState {
        val h = o.optJSONObject("hints") ?: JSONObject()
        val f = o.optJSONObject("focus") ?: JSONObject()
        return QuizState(
            o.optString("day"), o.optString("image"), f.optDouble("x", 0.5).toFloat(), f.optDouble("y", 0.5).toFloat(),
            o.optInt("maxAttempts", 5), o.optInt("attempts"), o.optBoolean("finished"), o.optBoolean("solved"), o.optInt("points"),
            o.optJSONArray("guesses").objects().map { it.optInt("gameId") to it.optString("name") },
            h.intOrNull("year"), h.str("platform"), h.str("genre"), h.str("developer"),
            o.optJSONObject("answer")?.let { parseGame(it) }, o.optInt("streak"), o.optInt("playedToday"), o.optInt("solvedToday"),
        )
    }
    suspend fun quizToday(): QuizState = io { parseQuiz(call("GET", "/v1/quiz/today")) }
    suspend fun quizGuess(gameId: Int): QuizState = io { parseQuiz(call("POST", "/v1/quiz/today/guess", JSONObject().put("gameId", gameId))) }
    suspend fun quizBoard(week: Boolean): List<LeaderRow> = io {
        call("GET", "/v1/quiz/leaderboard?period=" + if (week) "week" else "all").optJSONArray("items").objects().map {
            LeaderRow(it.optInt("rank"), it.optString("userId"), it.optString("name"), it.optInt("avatarVersion"), it.optLong("value"), it.optBoolean("me"))
        }
    }

    // ---- my year ----
    suspend fun year(year: Int): YearSummary = io {
        val o = call("GET", "/v1/me/year?year=$year")
        fun g(x: JSONObject?) = x?.let { YearGame(it.optInt("id"), it.str("name"), it.intOrNull("rating")) }
        val lg = o.optJSONObject("longest")
        YearSummary(
            o.optInt("year", year), o.optInt("completed"), o.optInt("added"), o.optInt("rated"), o.optInt("dropped"), o.optInt("activeDays"),
            o.optInt("achievements"), o.optInt("sp"), o.optInt("comments"), o.optJSONArray("months").ints(), o.intOrNull("bestMonth"),
            o.optJSONArray("platforms").objects().map { it.optString("name") to it.optInt("count") }, o.intOrNull("decade"),
            o.optJSONArray("top").objects().map { g(it)!! }, g(o.optJSONObject("first")), g(o.optJSONObject("last")), o.optLong("seconds"),
            lg?.let { YearGame(it.optInt("id"), it.str("name"), null) }, lg?.optLong("seconds") ?: 0, o.optJSONObject("genre")?.str("name"),
        )
    }

    // ---- collection ----
    private fun parseCopy(o: JSONObject) = Copy(
        o.optLong("id"), o.optInt("gameId"), o.str("platform"), o.str("region"), o.optBoolean("hasCart", true), o.optBoolean("hasBox"),
        o.optBoolean("hasManual"), o.optBoolean("sealed"), o.str("condition"), if (o.isNull("price")) null else o.optDouble("price"),
        o.str("currency"), o.str("acquiredOn"), o.str("note"),
    )
    private fun copyJson(c: Copy) = JSONObject().put("gameId", c.gameId).put("platform", c.platform ?: JSONObject.NULL)
        .put("region", c.region ?: JSONObject.NULL).put("hasCart", c.hasCart).put("hasBox", c.hasBox).put("hasManual", c.hasManual)
        .put("sealed", c.sealed).put("condition", c.condition ?: JSONObject.NULL).put("price", c.price ?: JSONObject.NULL)
        .put("currency", c.currency ?: JSONObject.NULL).put("acquiredOn", c.acquiredOn ?: JSONObject.NULL).put("note", c.note ?: JSONObject.NULL)

    suspend fun collection(): CollectionData = io {
        val o = call("GET", "/v1/me/collection")
        CollectionData(o.optJSONArray("items").objects().map { parseCopy(it) }, o.optInt("copies"), o.optInt("games"), o.optInt("complete"),
            o.optJSONArray("totals").objects().map { Triple(it.optString("currency"), it.optDouble("sum", 0.0), it.optInt("count")) })
    }
    suspend fun gameCopies(gameId: Int): List<Copy> = io { call("GET", "/v1/games/$gameId/collection").optJSONArray("items").objects().map { parseCopy(it) } }
    suspend fun saveCopy(c: Copy): Copy = io {
        if (c.gameId<=0 || c.id<0 || c.price?.let { !it.isFinite()||it<0||it>1e9 }==true ||
            c.condition?.let { it !in listOf("mint","good","fair","poor") }==true ||
            c.acquiredOn?.let { runCatching { java.time.LocalDate.parse(it).toString()==it }.getOrDefault(false).not() }==true)
            throw ApiException("invalid_copy",0)
        val saved=parseCopy(if (c.id > 0) call("PUT", "/v1/me/collection/${c.id}", copyJson(c)) else call("POST", "/v1/me/collection", copyJson(c)))
        if(saved.id<=0||saved.gameId!=c.gameId||(c.id>0&&saved.id!=c.id))throw ApiException("invalid_response",0)
        saved
    }
    suspend fun deleteCopy(id: Long) = io { call("DELETE", "/v1/me/collection/$id"); Unit }

    // ---- lists ----
    private fun parseList(o: JSONObject): GameList {
        val ow = o.optJSONObject("owner") ?: JSONObject()
        return GameList(o.optLong("id"), o.optString("title"), o.str("description"), o.optBoolean("public", true), o.optInt("count"), o.optInt("likes"),
            o.optBoolean("liked"), o.optJSONArray("preview").ints(), o.optBoolean("mine"), ow.optString("id"), ow.optString("name"), ow.optInt("avatarVersion"),
            o.optBoolean("hasGame"))
    }
    private fun lists(o: JSONObject) = o.optJSONArray("items").objects().map { parseList(it) }
    suspend fun popularLists(): List<GameList> = io { lists(call("GET", "/v1/lists/popular?offset=0")) }
    suspend fun myLists(gameId: Int? = null): List<GameList> = io { lists(call("GET", "/v1/me/lists" + (gameId?.let { "?gameId=$it" } ?: ""))) }
    suspend fun gameList(id: Long): ListDetail = io {
        val o = call("GET", "/v1/lists/$id")
        ListDetail(parseList(o), o.optJSONArray("items").objects().map { it.optInt("gameId") to it.str("note") })
    }
    suspend fun createList(title: String, description: String?, public: Boolean, gameId: Int?): Long = io {
        val b = JSONObject().put("title", title).put("public", public)
        description?.let { b.put("description", it) }
        gameId?.let { b.put("gameId", it) }
        call("POST", "/v1/lists", b).optLong("id")
    }
    suspend fun updateList(id: Long, title: String, description: String, public: Boolean) = io {
        if (id <= 0 || title.isBlank() || title.trim().length > 80 || description.trim().length > 500) throw ApiException("invalid_list",0)
        val fields = JSONObject().put("title",title.trim()).put("description",description.trim().ifBlank { null } ?: JSONObject.NULL).put("public",public)
        if (call("PUT","/v1/lists/$id",fields).opt("ok") != true) throw ApiException("invalid_response",0)
    }
    suspend fun reorderList(id: Long, before: List<Int>, after: List<Int>): ListDetail {
        val identity = sessionIdentity()
        fun active() { if (identity == null || sessionIdentity() != identity) throw ApiException("session_changed",0) }
        if (id <= 0 || before.size > 200 || before.any { it <= 0 } || before.distinct().size != before.size ||
            after.size != before.size || after.toSet() != before.toSet()) throw ApiException("invalid_list_order",0)
        active()
        val current = gameList(id)
        active()
        if (!current.list.mine || current.items.map { it.first } != before) throw ApiException("list_changed",409)
        io {
            active()
            if (call("PUT","/v1/lists/$id/order",JSONObject().put("gameIds",JSONArray(after))).opt("ok") != true)
                throw ApiException("invalid_response",0)
        }
        active()
        val confirmed = gameList(id)
        active()
        if (!confirmed.list.mine || confirmed.items.map { it.first } != after) throw ApiException("list_changed",409)
        return confirmed
    }
    suspend fun deleteList(id: Long) = io { call("DELETE", "/v1/lists/$id"); Unit }
    suspend fun addToList(id: Long, gameId: Int) = io { call("PUT", "/v1/lists/$id/items/$gameId", JSONObject()); Unit }
    suspend fun removeFromList(id: Long, gameId: Int) = io { call("DELETE", "/v1/lists/$id/items/$gameId"); Unit }
    suspend fun likeList(id: Long): Pair<Boolean, Int> = io { call("POST", "/v1/lists/$id/like").let { it.optBoolean("liked") to it.optInt("likes") } }

    // ---- notifications ----
    suspend fun notifications(): Pair<Int, List<Notice>> = io {
        val o = call("GET", "/v1/notifications?offset=0")
        o.optInt("unread") to o.optJSONArray("items").objects().map {
            Notice(it.optLong("id"), it.optString("kind"), it.optJSONObject("payload") ?: JSONObject(), it.optBoolean("read"), it.str("createdAt") ?: "")
        }
    }
    suspend fun unreadCount(): Int = io { call("GET", "/v1/notifications/count").optInt("unread") }
    suspend fun readAll() = io { call("POST", "/v1/notifications/read", JSONObject()); Unit }

    // ---- comments ----
    private fun parseComment(c: JSONObject) = Comment(
        c.optLong("id"), c.optString("userId"), c.optString("name"), c.optInt("avatarVersion"), c.optString("body"), c.str("createdAt") ?: "",
        c.intOrNull("rating"), c.optInt("likes"), c.optBoolean("liked"), c.optInt("gameId"), c.str("gameName"),
    )
    suspend fun comments(gameId: Int): List<Comment> = io { call("GET", "/v1/games/$gameId/comments").optJSONArray("items").objects().map { parseComment(it) } }
    suspend fun allComments(): List<Comment> = io { call("GET", "/v1/comments?offset=0").optJSONArray("items").objects().map { parseComment(it) } }
    suspend fun postComment(gameId: Int, text: String) = io { call("POST", "/v1/games/$gameId/comments", JSONObject().put("body", text)); Unit }
    suspend fun setLike(id: Long, like: Boolean) = io { call(if (like) "POST" else "DELETE", "/v1/comments/$id/like"); Unit }
    suspend fun deleteComment(id: Long) = io { call("DELETE", "/v1/comments/$id"); Unit }
    // ---- avatar ----
    suspend fun uploadAvatar(jpeg: ByteArray): Int = io { call("PUT", "/v1/me/avatar", raw = jpeg).optInt("avatarVersion") }
    suspend fun deleteAvatar() = io { call("DELETE", "/v1/me/avatar"); Unit }
    suspend fun rename(name: String): String? = io { call("PATCH", "/v1/me", JSONObject().put("displayName", name)).str("displayName") }

    // ---- messages ----
    private fun parseMsg(o: JSONObject) = ChatMessage(o.optLong("id"), o.optBoolean("mine"), o.optString("body"), o.intOrNull("gameId"), o.optString("createdAt"), o.optBoolean("read"))
    suspend fun conversations(): List<Conversation> = io {
        call("GET", "/v1/messages").optJSONArray("items").objects().map {
            Conversation(it.optString("userId"), it.optString("name"), it.optInt("avatarVersion"), it.optInt("unread"), parseMsg(it.optJSONObject("last") ?: JSONObject()))
        }
    }
    suspend fun thread(userId: String): ChatThread = io {
        val o = call("GET", "/v1/messages/$userId")
        val u = o.optJSONObject("user") ?: JSONObject()
        ChatThread(u.optString("id"), u.optString("name"), u.optInt("avatarVersion"), o.optJSONArray("items").objects().map { parseMsg(it) }, o.optBoolean("canWrite", false), o.opt("blockedByMe") as? Boolean)
    }
    suspend fun setBlocked(userId: String, on: Boolean) = io {
        if (!activeSessionId.matches(userId) || userId.equals(Store.userId, ignoreCase = true)) throw ApiException("invalid_id", 0)
        val result = call(if (on) "PUT" else "DELETE", "/v1/blocks/$userId")
        if (result.opt("blocked") != on) throw ApiException("invalid_response", 0)
    }
    suspend fun hideMessage(id: Long) = io {
        if (id <= 0) throw ApiException("invalid_id", 0)
        if (call("DELETE", "/v1/messages/item/$id").opt("ok") != true) throw ApiException("invalid_response", 0)
    }
    suspend fun reportMessage(id: Long) = io {
        if (id <= 0) throw ApiException("invalid_id", 0)
        if (call("POST", "/v1/messages/item/$id/report", JSONObject()).opt("ok") != true) throw ApiException("invalid_response", 0)
    }
    suspend fun reportComment(id: Long, news: Boolean = false) = io {
        if (id <= 0) throw ApiException("invalid_id", 0)
        if (call("POST", if (news) "/v1/news-comments/$id/report" else "/v1/comments/$id/report", JSONObject()).opt("ok") != true)
            throw ApiException("invalid_response", 0)
    }
    suspend fun sendMessage(userId: String, body: String): ChatMessage = io { parseMsg(call("POST", "/v1/messages/$userId", JSONObject().put("body", body))) }
    suspend fun readThread(userId: String) = io { runCatching { call("POST", "/v1/messages/$userId/read", JSONObject()) }; Unit }
    suspend fun unreadMessages(): Int = io { call("GET", "/v1/notifications/count").optInt("messages") }

    // ---- news ----
    private fun parseNews(o: JSONObject) = NewsItem(o.optLong("id"), o.optString("title"), o.optString("body"), o.str("imageUrl"), o.intOrNull("gameId"),
        o.str("author"), o.optString("createdAt"), o.optInt("likes"), o.optBoolean("liked"), o.optInt("comments"),
        o.intOrNull("issue"), o.str("category") ?: "news", o.str("partsTitle"), o.intOrNull("part"))
    suspend fun news(q: String = "", category: String? = null, parts: String? = null): List<NewsItem> = io {
        val qs = StringBuilder("offset=0")
        if (q.isNotBlank()) qs.append("&q=").append(java.net.URLEncoder.encode(q.trim(), "UTF-8"))
        if (category != null) qs.append("&category=").append(category)
        if (parts != null) qs.append("&parts=").append(java.net.URLEncoder.encode(parts, "UTF-8"))
        call("GET", "/v1/news?$qs").optJSONArray("items").objects().map { parseNews(it) }
    }
    suspend fun setNewsLike(id: Long, like: Boolean): Int = io { call(if (like) "POST" else "DELETE", "/v1/news/$id/like").optInt("likes") }
    suspend fun newsComments(id: Long): List<Comment> = io {
        call("GET", "/v1/news/$id/comments?offset=0").optJSONArray("items").objects().map {
            Comment(it.optLong("id"), it.optString("userId"), it.optString("name"), it.optInt("avatarVersion"), it.optString("body"), it.str("createdAt") ?: "",
                null, it.optInt("likes"), it.optBoolean("liked"), 0, null)
        }
    }
    suspend fun postNewsComment(id: Long, text: String) = io { call("POST", "/v1/news/$id/comments", JSONObject().put("body", text)); Unit }
    suspend fun deleteNewsComment(id: Long) = io { call("DELETE", "/v1/news-comments/$id"); Unit }
    suspend fun postNews(title: String, body: String, imageUrl: String?, category: String = "news", partsTitle: String? = null, part: Int? = null) = io {
        val o = JSONObject().put("title", title).put("body", body).put("category", category)
        if (!imageUrl.isNullOrBlank()) o.put("imageUrl", imageUrl)
        if (!partsTitle.isNullOrBlank()) { o.put("partsTitle", partsTitle); part?.let { o.put("part", it) } }
        call("POST", "/v1/news", o); Unit
    }
    suspend fun deleteNews(id: Long) = io { call("DELETE", "/v1/news/$id"); Unit }

    // ---- Steam ----
    suspend fun steamStatus(): SteamStatus = io { call("GET", "/v1/import/steam").let { SteamStatus(it.optBoolean("configured"), it.str("steamId"), it.str("importedAt")) } }
    suspend fun importSteam(profile: String, playtime: Boolean): SteamResult = io {
        val o = call("POST", "/v1/import/steam", JSONObject().put("profile", profile).put("playtime", playtime))
        SteamResult(o.optInt("owned"), o.optInt("matched"), o.optInt("added"), o.optInt("already"), o.optInt("hours"), o.optJSONArray("unmatched").strings())
    }

    // ---- RetroAchievements ----
    private fun parseRa(o: JSONObject): RaState {
        val x = o.optJSONObject("summary")
        return RaState(o.optBoolean("configured"), o.optBoolean("linked"), x?.let {
            RaSummary(it.optString("user"), it.str("avatar"), it.optInt("points"), it.optInt("truePoints"), it.optInt("gamesCount"), it.optInt("beaten"), it.optInt("mastered"),
                it.optJSONArray("games").objects().map { g -> RaGame(g.optString("title"), g.optString("console"), g.str("icon"), g.optInt("total"), g.optInt("earned"), g.str("award"), g.optInt("raId")) },
                it.optJSONArray("recent").objects().map { a -> RaAch(a.optString("title"), a.optString("description"), a.optInt("points"), a.optBoolean("hardcore"), a.str("badge"), a.optString("game"), a.optString("at")) },
                it.optJSONArray("byConsole").objects().map { c -> RaConsole(c.optString("console"), c.optInt("games"), c.optInt("beaten"), c.optInt("mastered"), c.optInt("earned"), c.optInt("total")) })
        })
    }
    suspend fun raGame(raId: Int): RaGameDetail = io {
        val o = call("GET", "/v1/me/ra/games/$raId")
        RaGameDetail(o.optString("title"), o.optString("console"), o.optInt("players"), o.optInt("total"), o.optInt("earned"), o.optInt("points"), o.optInt("pointsEarned"),
            o.optJSONArray("achievements").objects().map { a ->
                RaGameAch(a.optString("title"), a.optString("description"), a.optInt("points"), a.str("badge"), a.optBoolean("earned"), a.optBoolean("hardcore"), a.str("at"),
                    if (a.isNull("rarity")) null else a.optDouble("rarity"))
            })
    }
    suspend fun holiday(): Holiday = io {
        val o = call("GET", "/v1/holiday")
        val a = o.optJSONObject("advent") ?: JSONObject()
        val st = o.optJSONObject("stats")
        val it0 = o.optJSONObject("items") ?: JSONObject()
        Holiday(
            a.optInt("opened"),
            a.optJSONArray("doors").objects().map { HolidayDoor(it.optInt("day"), it.optString("date"), it.optString("state"), it.str("emoji"), it.intOrNull("sp")) },
            st?.let { s -> s.keys().asSequence().associateWith { s.optInt(it) } } ?: emptyMap(),
            listOf("frames", "backgrounds", "badges").flatMap { k ->
                it0.optJSONArray(k).objects().map { x ->
                    HolidayItem(x.optString(if (L.ru) "ru" else "en"), x.str("style"), x.str("emoji"), x.optString(if (L.ru) "hintRu" else "hintEn"), x.optString("kind"), x.optInt("goal"))
                }
            },
        )
    }
    suspend fun openDoor(day: Int): Pair<Int, String> = io {
        val o = call("POST", "/v1/holiday/doors/$day")
        o.optInt("sp") to (o.optString("emoji") + " " + o.optString(if (L.ru) "ru" else "en"))
    }
    suspend fun diary(year: Int?): Diary = io {
        val o = call("GET", "/v1/me/diary?year=" + (year?.toString() ?: "all"))
        fun stats(k: String) = o.optJSONArray(k).objects().map { DiaryStat(it.intOrNull("id"), it.optString("name"), it.optInt("count"), if (it.isNull("avgRating")) null else it.optDouble("avgRating"), it.intOrNull("gameId")) }
        Diary(o.optInt("total"), if (o.isNull("avgRating")) null else o.optDouble("avgRating"), o.optLong("seconds"), stats("byGenre"), stats("bySeries"), stats("byPlatform"),
            o.optJSONArray("entries").objects().map { e ->
                DiaryEntry(e.optInt("id"), e.str("name"), e.intOrNull("rating"), e.str("note"), e.str("completedAt"), e.str("platform"), e.intOrNull("releaseYear"), e.optLong("seconds"),
                    e.optJSONArray("genres").strings())
            })
    }
    suspend fun ra(refresh: Boolean = false): RaState = io { parseRa(call("GET", "/v1/me/ra" + if (refresh) "?refresh=true" else "")) }
    suspend fun linkRa(username: String): RaState = io { parseRa(call("PUT", "/v1/me/ra", JSONObject().put("username", username))) }
    suspend fun unlinkRa() = io { call("DELETE", "/v1/me/ra"); Unit }
    suspend fun importRa(): Triple<Int, Int, List<String>> = io {
        val o = call("POST", "/v1/me/ra/import")
        Triple(o.optInt("added"), o.optInt("updated"), o.optJSONArray("unmatched").strings())
    }

    // ---- cosmetics ----
    suspend fun cosmetics(): Cosmetics = io {
        val o = call("GET", "/v1/me/cosmetics")
        fun items(a: JSONArray?) = a.objects().map {
            val m = it.optJSONObject("meta")
            CosItem(it.optString("code"), it.optBoolean("unlocked"), it.optInt("progress"), it.optInt("goal"), m?.str("month"), it.str("kind"),
                m?.let { x -> x.str(if (L.ru) "ru" else "en") ?: x.str("ru") }, m?.str("emoji"), m?.str(if (L.ru) "hintRu" else "hintEn"))
        }
        Cosmetics(o.optString("frame", "none"), o.optString("background", "none"), o.optString("badge", "none").ifBlank { "none" },
            items(o.optJSONArray("frames")), items(o.optJSONArray("backgrounds")), items(o.optJSONArray("badges")))
    }
    suspend fun setCosmetics(frame: String? = null, background: String? = null, badge: String? = null) = io {
        val b = JSONObject()
        frame?.let { b.put("frame", it) }
        background?.let { b.put("background", it) }
        badge?.let { b.put("badge", it) }
        call("PUT", "/v1/me/cosmetics", b); Unit
    }

    // ---- Creator and moderators ----
    suspend fun modQueue(): Pair<List<ModItem>, Int> = io {
        val o = call("GET", "/v1/admin/mod-queue")
        o.optJSONArray("items").objects().map {
            val a = it.optJSONObject("author") ?: JSONObject()
            ModItem(it.optString("kind"), it.optLong("id"), it.optString("body"), it.intOrNull("gameId"), it.str("gameName"), a.optString("id"), a.optString("name"),
                it.optInt("reports"), it.optJSONArray("reasons").strings(), it.optString("createdAt"))
        } to o.optInt("pendingGames")
    }
    suspend fun modAction(kind: String, id: Long, remove: Boolean) = io { call("POST", "/v1/admin/mod/$kind/$id", JSONObject().put("action", if (remove) "remove" else "keep")); Unit }
    suspend fun userGamesQueue(): List<UserGameEntry> = io {
        call("GET", "/v1/admin/user-games").optJSONArray("items").objects().map { x ->
            UserGameEntry(parseGame(x.getJSONObject("game")), x.str("addedBy"), x.optString("createdAt"), x.optInt("inLibraries"), x.optBoolean("suspect"),
                x.optJSONArray("duplicates").objects().map { d -> DupCandidate(d.optInt("id"), d.optString("name"), d.intOrNull("year"), d.optJSONArray("platforms").strings(), d.optJSONArray("why").strings()) })
        }
    }
    suspend fun keepUserGame(id: Int) = io { call("POST", "/v1/admin/user-games/$id/keep"); Unit }
    suspend fun previewUserGameMerge(id: Int, into: Int): Pair<Boolean, String> = io {
        val o = call("POST", "/v1/admin/user-games/$id/merge-preview", JSONObject().put("intoId", into))
        o.optBoolean("allowed") to o.optString("message")
    }

    suspend fun mergeUserGame(id: Int, into: Int) = io { call("POST", "/v1/admin/user-games/$id/merge", JSONObject().put("intoId", into)); Unit }
    suspend fun deleteGame(id: Int, reason: String = "") = io { call("DELETE", "/v1/admin/games/$id" + if (reason.isNotBlank()) "?reason=" + enc(reason.take(200)) else ""); Unit }
    suspend fun hiddenGames(): List<HiddenGame> = io {
        call("GET", "/v1/admin/hidden-games").optJSONArray("items").objects().map { HiddenGame(it.optInt("id"), it.str("name"), it.str("reason"), it.optString("at"), it.str("by")) }
    }
    suspend fun restoreGame(id: Int) = io { call("DELETE", "/v1/admin/hidden-games/$id"); Unit }
    suspend fun adminUsers(q: String): List<AdminUser> = io {
        call("GET", "/v1/admin/users?q=" + enc(q)).optJSONArray("items").objects().map {
            AdminUser(it.optString("id"), it.optString("email"), it.optString("name"), it.optString("role", "user"), it.optBoolean("banned"), it.str("banReason"), it.optInt("avatarVersion"))
        }
    }
    suspend fun ban(id: String, reason: String) = io { call("POST", "/v1/admin/users/$id/ban", JSONObject().put("reason", reason)); Unit }
    suspend fun unban(id: String) = io { call("POST", "/v1/admin/users/$id/unban", JSONObject()); Unit }
    suspend fun setModerator(id: String, on: Boolean) = io { call("PUT", "/v1/admin/users/$id/role", JSONObject().put("role", if (on) "moderator" else "user")); Unit }
}


/** Which screens are opened: once per screen per app start, sent without the account. Totals only, for the creator. */
object Sections {
    private val seen = java.util.Collections.synchronizedSet(mutableSetOf<String>())
    private val queue = java.util.Collections.synchronizedList(mutableListOf<String>())
    @Volatile private var started = false

    fun opened(s: Screen) {
        val n = s::class.simpleName?.replace(Regex("([a-z])([A-Z])"), "$1_$2")?.lowercase() ?: return
        if (!seen.add(n)) return
        queue.add(n)
        if (!started) {
            started = true
            Thread { while (true) { Thread.sleep(30_000); flush() } }.apply { isDaemon = true }.start()
        }
    }

    private fun flush() {
        val list = synchronized(queue) { queue.toList().also { queue.clear() } }
        if (list.isEmpty()) return
        runCatching {
            val req = java.net.http.HttpRequest.newBuilder(java.net.URI.create("$BASE_URL/v1/pulse/views"))
                .header("Content-Type", "application/json").header("X-Client", "svaga-archive-desktop/$APP_VERSION")
                .POST(java.net.http.HttpRequest.BodyPublishers.ofString(JSONObject().put("sections", org.json.JSONArray(list)).toString())).build()
            java.net.http.HttpClient.newHttpClient().send(req, java.net.http.HttpResponse.BodyHandlers.discarding())
        }
    }
}
