package com.svaga.archive

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.net.URLEncoder
import java.util.TimeZone
import java.util.concurrent.TimeUnit

const val BASE_URL = "https://103-114-43-66.sslip.io:8443"

val STATUSES = listOf("backlog", "playing", "completed", "dropped", "wont_play")


/** Speedrun records (speedrun.com): one per main category. */
data class SpeedrunRecord(val category: String, val seconds: Double, val runner: String, val date: String?, val url: String?)
data class Speedruns(val gameName: String?, val gameUrl: String?, val records: List<SpeedrunRecord>)

/** Private messages. */
data class ChatMessage(val id: Long, val mine: Boolean, val body: String, val gameId: Int?, val createdAt: String, val read: Boolean)
data class Conversation(val userId: String, val name: String, val avatarVersion: Int, val unread: Int, val last: ChatMessage)
data class ChatThread(val userId: String, val name: String, val avatarVersion: Int, val items: List<ChatMessage>, val more: Boolean, val canWrite: Boolean, val blockedByMe: Boolean)

data class Profile(
    val id: String,
    val email: String,
    val displayName: String,
    val createdAt: String,
    val avatarVersion: Int,
    val role: String = "user",
    val libraryPublic: Boolean = true,
    val sp: Int = 0,
    val level: Int = 1,
    val featured: List<String> = emptyList(),
    val notifyComeback: Boolean = true,
    val emailVerified: Boolean = true,
    val mailOn: Boolean = false,
)

data class AchTier(val tier: Int, val goal: Int, val sp: Int, val unlockedAt: String?)

data class AchItem(
    val code: String,
    val category: String,
    val secret: Boolean,
    val hidden: Boolean,
    val tier: Int,
    val tiers: List<AchTier>,
    val progress: Int,
    val goal: Int,
    val maxed: Boolean,
    val earnedSp: Int,
    val unlockedAt: String?,
    val rarity: Double,
    val featured: Boolean,
    /** Themed and seasonal achievements come with their own title and look from the server. */
    val title: String? = null,
    val description: String? = null,
    val emoji: String? = null,
    val colors: List<Long> = emptyList(),
    val endsAt: String? = null,
)

/** Titles and looks of server-defined achievements (themes, seasons), by code. */
object DynAch {
    data class Look(val title: String, val description: String?, val emoji: String, val a: Long, val b: Long)
    val map = java.util.concurrent.ConcurrentHashMap<String, Look>()
    fun put(code: String, title: String?, description: String?, emoji: String?, colors: List<Long>) {
        if (title.isNullOrBlank()) return
        map[code] = Look(title, description, emoji ?: "🎮", colors.getOrElse(0) { 0xFF3EE0FF }, colors.getOrElse(1) { 0xFF4F7CFF })
    }
}

fun parseHexColor(s: String?): Long? = s?.removePrefix("#")?.takeIf { it.length == 6 }?.toLongOrNull(16)?.let { 0xFF000000 or it }

data class LeaderRow(val rank: Int, val userId: String, val name: String, val avatarVersion: Int, val level: Int, val value: Long, val me: Boolean, val badge: String? = null)
data class Leaderboard(val items: List<LeaderRow>, val me: LeaderRow?)

data class SeasonChallenge(
    val id: Int, val code: String, val title: String, val description: String?, val emoji: String, val colors: List<Long>,
    val progress: Int, val goal: Int, val endsAt: String?, val sp: Int,
)

data class AdminChallenge(
    val id: Int, val kind: String, val title: String, val description: String?, val emoji: String, val metric: String,
    val pattern: String?, val gameIds: List<Int>, val goals: List<Int>, val sp: Int, val endsAt: String?, val active: Boolean, val builtin: Boolean,
)

data class AchievementsResult(
    val sp: Int,
    val level: Int,
    val levelFrom: Int,
    val levelTo: Int,
    val stats: Map<String, Int>,
    val items: List<AchItem>,
    val featured: List<String>,
)

data class NotificationItem(val id: Long, val kind: String, val payload: JSONObject, val read: Boolean, val createdAt: String)

data class NotificationsResult(val unread: Int, val items: List<NotificationItem>)

data class NotifCount(val unread: Int, val lastId: Long, val lastAchievementId: Long, val messages: Int = 0)

data class StatsResult(
    val period: String,
    val window: Map<String, Int>,
    val series: List<Pair<String, Int>>,
    val byStatus: Map<String, Int>,
    val total: Map<String, Int>,
    val avgRating: Double?,
    val sp: Int,
    val level: Int,
)

data class Comment(
    val id: Long,
    val userId: String,
    val name: String,
    val avatarVersion: Int,
    val body: String,
    val createdAt: String,
    val rating: Int?,
    val likes: Int,
    val liked: Boolean,
    val gameId: Int = 0,
    val gameName: String? = null,
    val badge: String? = null,
)

data class GameStats(val avgRating: Double?, val ratingCount: Int, val inLibrary: Int, val completed: Int, val playing: Int = 0, val backlog: Int = 0, val dropped: Int = 0)

data class Platform(
    val id: Int,
    val name: String,
    val short: String,
    val family: String? = null,
    val generation: Int? = null,
    val logo: String? = null,
    val year: Int? = null,
    val games: Int? = null,
    val custom: Boolean = false,
)

data class PlatformsResult(val pinned: List<Int>, val items: List<Platform>)

data class Person(
    val id: String,
    val name: String,
    val avatarVersion: Int,
    val createdAt: String,
    val relation: String,
    val library: Int,
    val completed: Int,
    val level: Int = 1,
    val creator: Boolean = false,
    val badge: String? = null,
    /** Friends in common with me. */
    val mutual: Int = 0,
    /** When a pending request was sent (incoming or outgoing). */
    val requestedAt: String? = null,
    /** Since when we are friends. */
    val friendsSince: String? = null,
)

/** One page of all players. */
data class PeoplePage(val items: List<Person>, val total: Int, val nextOffset: Int, val hasMore: Boolean)

/** A small face for a row of mutual friends. */
data class Face(val id: String, val name: String, val avatarVersion: Int)

// ---- the Creator's reports: one format drawn the same way everywhere ----
data class ReportField(val name: String, val label: String, val multiline: Boolean, val value: String)
data class ReportOption(val label: String, val value: String)
data class ReportAction(val label: String, val method: String, val path: String, val body: JSONObject, val fields: List<ReportField>,
    val optionsName: String?, val options: List<ReportOption>, val confirm: String?)
data class ReportRow(val cells: List<String>, val tone: String?, val actions: List<ReportAction>)
data class ReportSection(val title: String, val note: String?, val columns: List<String>, val rows: List<ReportRow>, val actions: List<ReportAction>)
data class ReportLine(val label: String, val value: String, val tone: String?)
data class Report(val id: String, val title: String, val summary: List<ReportLine>, val sections: List<ReportSection>, val actions: List<ReportAction>)
data class ReportItem(val id: String, val title: String, val icon: String)

data class FriendsResult(val friends: List<Person>, val incoming: List<Person>, val outgoing: List<Person>)

data class FeaturedAch(val code: String, val tier: Int)

data class PublicProfile(
    val person: Person,
    val achievements: Int,
    val library: List<LibraryItem>?,
    val libraryPublic: Boolean = true,
    val sp: Int = 0,
    val level: Int = 1,
    val levelFrom: Int = 0,
    val levelTo: Int = 100,
    val featured: List<FeaturedAch> = emptyList(),
    val frame: String = "none",
    val background: String = "none",
    val badge: String? = null,
    val friendsCount: Int = 0,
    val mutualFriends: List<Face> = emptyList(),
    /** today | week | month | long | null */
    val lastSeen: String? = null,
)

// ---- 1.1: retro bingo, profile frames and backgrounds ----
data class BingoCell(val id: String, val title: String, val emoji: String, val goal: Int, val progress: Int, val done: Boolean)
data class Bingo(val started: Boolean, val startsAt: String, val season: String, val endsAt: String, val cells: List<BingoCell>, val lines: List<Int>, val linesTotal: Int, val full: Boolean, val next: NextSeason? = null)
/** The season that starts right when the current one ends. */
data class NextSeason(val number: Int, val season: String, val startsAt: String)
data class Ttb(val main: Double?, val extra: Double?, val full: Double?)
data class Forecast(val games: Int, val known: Int, val hours: Int)
data class Compat(val hidden: Boolean, val percent: Int, val shared: Int, val lovedBoth: List<Int>, val theyHave: List<Int>, val iHave: List<Int>)
data class CosItem(val code: String, val unlocked: Boolean, val kind: String?, val progress: Int, val goal: Int, val month: String? = null, val hint: String? = null)

data class HolidayDoor(val day: Int, val date: String, val state: String, val emoji: String?, val sp: Int?)
data class HolidayItem(val code: String, val name: String, val style: String?, val emoji: String?, val hint: String, val kind: String, val goal: Int)
data class Holiday(
    val today: String, val decor: Boolean, val active: Boolean, val from: String, val to: String, val opened: Int, val doors: List<HolidayDoor>,
    val stats: Map<String, Int>, val frames: List<HolidayItem>, val backgrounds: List<HolidayItem>, val badges: List<HolidayItem>,
)
data class DoorGift(val day: Int, val sp: Int, val emoji: String, val name: String, val fresh: Boolean, val opened: Int)
data class Cosmetics(val frame: String, val background: String, val frames: List<CosItem>, val backgrounds: List<CosItem>, val badge: String = "none", val badges: List<CosItem> = emptyList())
data class SeasonQuest(val id: String, val title: String, val emoji: String, val goal: Int, val progress: Int, val done: Boolean, val xp: Int)
data class SeasonSource(val kind: String, val count: Int, val xp: Int)
data class SeasonReward(val level: Int, val kind: String, val code: String, val unlocked: Boolean)
data class SeasonPass(val number: Int, val started: Boolean, val startsAt: String, val season: String, val endsAt: String, val xp: Int, val level: Int, val levelXp: Int, val maxLevel: Int, val sources: List<SeasonSource>, val quests: List<SeasonQuest>, val weekEndsAt: String, val rewards: List<SeasonReward>, val next: NextSeason? = null,
    /** Daily limits of this season (null in season 1): completed, rated, achievements, comments. */
    val perDay: Map<String, Int>? = null,
    /** Profile SP past the last level: every [bonusEvery] XP gives [bonusSp] SP. */
    val bonusEvery: Int = 5000, val bonusSp: Int = 250, val bonusGot: Int = 0, val bonusToNext: Int? = null)
data class SeasonTopRow(val rank: Int, val userId: String, val name: String, val avatarVersion: Int, val badge: String?, val xp: Int, val level: Int, val me: Boolean)

// ---- 1.0.1: Svaga Archive statistics (the whole community) ----
data class StatPlatform(val id: Int, val name: String, val games: Int, val users: Int)
data class StatGame(val id: Int, val name: String, val cover: String?, val count: Int, val completed: Int, val seconds: Long, val players: Int)
data class StatPerson(val id: String, val name: String, val avatarVersion: Int, val value: Long)
data class StatYear(val year: Int, val added: Int, val completed: Int, val users: Int)
data class StatMonth(val month: String, val users: Int, val completed: Int)
data class CommunityStats(
    val catalogGames: Long?, val platforms: Int?, val byPlatform: List<StatPlatform>,
    val users: Int, val newUsers30: Int,
    val added: Int, val unique: Int, val completed: Int, val completedUnique: Int, val playing: Int, val backlog: Int, val dropped: Int,
    val ratings: Int, val notes: Int, val reviews: Int,
    val seconds: Long, val players: Int, val perPlayer: Long,
    val topGames: List<StatGame>, val longest: StatGame?, val topPlatforms: List<StatPlatform>,
    val topHours: List<StatPerson>, val topActive: List<StatPerson>, val years: List<StatYear>, val months: List<StatMonth>,
    val updatedAt: String,
)

data class WebProfile(val enabled: Boolean, val slug: String?) {
    val url: String? get() = slug?.let { "$BASE_URL/u/$it" }
}

data class ModItem(
    val kind: String, val id: Long, val body: String, val gameId: Int?, val gameName: String?, val newsId: Long?, val url: String?,
    val authorId: String, val authorName: String, val reports: Int, val reasons: List<String>, val createdAt: String,
)
data class InviteInfo(val code: String, val link: String, val invited: Int, val invitedBy: String?, val canRedeem: Boolean)
data class HiddenGame(val id: Int, val name: String?, val reason: String?, val at: String, val by: String?)
data class ModQueue(val items: List<ModItem>, val pendingGames: Int)

data class Similar(val similar: List<Game>, val together: List<Game>)

data class BrowseResult(val items: List<Game>, val rawCount: Int, val nextOffset: Int = -1, val hasMore: Boolean? = null)

data class Related(val prequels: List<Game>, val sequels: List<Game>)
data class SeriesPoint(val id: Int, val kind: String, val year: Int?)
data class Series(val name: String?, val kind: String?, val main: List<Game>, val spinoffs: List<Game>, val remakes: List<Game>,
    val related: List<Game>, val timeline: List<SeriesPoint>, val story: List<Int> = emptyList()) {
    val all: List<Game> get() = main + spinoffs + remakes + related
    val size: Int get() = main.size + spinoffs.size + remakes.size + related.size
}
data class PlatformExp(val platform: String, val games: Int, val completed: Int, val playing: Int, val seconds: Long)
data class GenStep(val generation: Int, val games: Int, val completed: Int, val platforms: List<String>)
data class PlatformMap(val items: List<PlatformExp>, val unassigned: Int, val total: Int, val hidden: Boolean, val path: List<GenStep> = emptyList())

data class RuTranslation(
    val id: Long,
    val studio: String,
    val platform: String?,
    val version: String?,
    val url: String?,
    val svaga: Boolean,
    val addedBy: String?,
    val mine: Boolean,
)

data class IdentityItem(val provider: String, val name: String?, val email: String?)

data class DeviceStart(val code: String, val pollToken: String, val interval: Int, val expiresIn: Int)
data class MaxInfo(val enabled: Boolean, val botUsername: String?)

data class IdentitiesResult(val hasPassword: Boolean, val available: List<String>, val items: List<IdentityItem>, val paused: List<String> = emptyList())

data class AdminUser(
    val id: String,
    val email: String,
    val name: String,
    val role: String,
    val banned: Boolean,
    val banReason: String?,
    val avatarVersion: Int,
)

data class NewGame(
    val name: String,
    val year: Int?,
    val summary: String,
    val coverUrl: String,
    val developers: List<String>,
    val genres: List<String>,
    val platformIds: List<Int>,
)

data class ActivityDay(val day: String, val count: Int, val library: Int = 0, val friends: Int = 0, val comments: Int = 0, val likes: Int = 0, val seconds: Long = 0)

/** "My events" besides the library: friend, comment, news_comment, like_comment, like_list, like_news. */
data class MyEvent(val kind: String, val at: String, val userId: String?, val name: String?, val gameId: Int?, val ref: Long?, val text: String?)

data class FriendEvent(
    val userId: String,
    val name: String,
    val avatarVersion: Int,
    val gameId: Int,
    val status: String?,
    val rating: Int?,
    val favorite: Boolean,
    val at: String,
    val badge: String? = null,
)

data class NewsItem(
    val id: Long,
    val title: String,
    val body: String,
    val imageUrl: String?,
    val gameId: Int?,
    val author: String?,
    val createdAt: String,
    val likes: Int = 0,
    val liked: Boolean = false,
    val comments: Int = 0,
    val issue: Int? = null,
    val category: String = "news",
    val partsTitle: String? = null,
    val part: Int? = null,
)

val JOURNAL_CATS = listOf("news", "history", "review", "research", "analytics", "series", "platforms", "studio")

// ---- events (The Game Awards predictions) ----
data class EventBannerInfo(val id: String, val title: String, val subtitle: String, val lockAt: String, val ceremonyAt: String,
    val locked: Boolean, val predicted: Int, val total: Int, val decided: Int, val series: String = "awards")
data class EventNominee(val id: String, val name: String, val studio: String?, val gameId: Int?, val picks: Int?, val nameEn: String = name) {
    val label: String get() = if (isRussian()) name else nameEn
}
data class EventCategory(val id: String, val name: String, val nameEn: String, val points: Int, val kind: String,
    val myPick: String?, val winner: String?, val nominees: List<EventNominee>)
data class EventScore(val predicted: Int, val total: Int, val points: Int, val guessed: Int, val decided: Int, val accuracy: Int?)
data class EventAch(val code: String, val gold: Boolean, val title: String, val titleEn: String, val description: String,
    val descriptionEn: String, val emoji: String, val unlockedAt: String?, val event: String = "", val eventTitle: String = "", val eventTitleEn: String = eventTitle)
data class EventInfo(val id: String, val title: String, val subtitle: String, val place: String, val lockAt: String, val ceremonyAt: String,
    val locked: Boolean, val participants: Int, val categories: List<EventCategory>, val me: EventScore, val achievements: List<EventAch>,
    val series: String = "awards", val dateConfirmed: Boolean = true) {
    val isShow: Boolean get() = series == "show"
}

// ---- seasonal quest events (Halloween, jubilees, community goal...) and the events list ----
data class QuestSummary(val id: String, val kind: String, val type: String, val emoji: String, val colors: List<Long>, val title: String,
    val titleEn: String, val subtitle: String, val subtitleEn: String, val startsAt: String?, val endsAt: String?, val phase: String,
    val dateConfirmed: Boolean, val tasksDone: Int, val tasksTotal: Int, val achievementsGot: Int, val achievementsTotal: Int?) {
    val name: String get() = if (isRussian()) title else titleEn
    val sub: String get() = if (isRussian()) subtitle else subtitleEn
}
data class QuestTask(val id: String, val title: String, val titleEn: String, val need: Int, val have: Int, val done: Boolean)
data class QuestGoalRow(val rank: Int, val userId: String, val name: String, val avatarVersion: Int, val badge: String?, val count: Int, val me: Boolean)
data class QuestGoal(
    val target: Int, val done: Int, val people: Int, val reached: Boolean, val mine: Int, val top: List<QuestGoalRow>,
    val what: String? = null, val whatEn: String? = null, val hint: String? = null, val hintEn: String? = null,
)
data class QuestDetail(val summary: QuestSummary, val platformId: Int?, val players: Int, val tasks: List<QuestTask>,
    val achievements: List<EventAch>, val goal: QuestGoal?)
data class EventBoardRow(val userId: String, val name: String, val avatarVersion: Int, val badge: String?, val place: Int,
    val predicted: Int, val points: Int, val guessed: Int, val decided: Int, val accuracy: Int?, val me: Boolean)
data class EventBoard(val locked: Boolean, val decided: Int, val total: Int, val items: List<EventBoardRow>, val me: EventBoardRow?)
data class EventUserPicks(val userId: String, val name: String, val avatarVersion: Int, val picks: Map<String, String>, val points: Int, val guessed: Int, val accuracy: Int?)

// ---- the Creator's queue of games added by players ----
data class DupCandidate(val id: Int, val name: String, val year: Int?, val platforms: List<String>, val source: String, val why: List<String>)
data class UserGameEntry(val game: Game, val addedBy: String?, val createdAt: String, val inLibraries: Int, val suspect: Boolean, val duplicates: List<DupCandidate>)

data class PlaytimeItem(val gameId: Int, val seconds: Long, val sessions: Int, val lastPlayed: String)

data class PlaytimeResult(val totalSeconds: Long, val items: List<PlaytimeItem>)

data class CollectionCopy(
    val id: Long,
    val gameId: Int,
    val platform: String?,
    val region: String?,
    val hasCart: Boolean,
    val hasBox: Boolean,
    val hasManual: Boolean,
    val sealed: Boolean,
    val condition: String?,
    val price: Double?,
    val currency: String?,
    val acquiredOn: String?,
    val note: String?,
) {
    val complete: Boolean get() = hasCart && hasBox && hasManual
}

data class MoneyTotal(val currency: String, val sum: Double, val count: Int)

data class CollectionResult(val items: List<CollectionCopy>, val copies: Int, val games: Int, val complete: Int, val totals: List<MoneyTotal>)

data class SteamStatus(val configured: Boolean, val steamId: String?, val importedAt: String?)

data class SteamImportResult(val owned: Int, val matched: Int, val added: Int, val already: Int, val hours: Int, val unmatched: List<String>)

data class RaGame(
    val raId: Int, val title: String, val console: String, val icon: String?,
    val total: Int, val earned: Int, val earnedHardcore: Int, val award: String?,
) {
    val beaten: Boolean get() = award != null
    val mastered: Boolean get() = award == "mastered" || award == "completed"
}

data class RaAch(val id: Int, val title: String, val description: String, val points: Int, val hardcore: Boolean, val badge: String?, val game: String, val console: String, val at: String)

data class RaSummary(
    val user: String, val avatar: String?, val memberSince: String?, val points: Int, val softPoints: Int, val truePoints: Int,
    val presence: String?, val gamesCount: Int, val beaten: Int, val mastered: Int, val games: List<RaGame>, val recent: List<RaAch>,
    val stale: Boolean, val byConsole: List<RaConsole> = emptyList(), val achievementsEarned: Int = 0,
)

data class RaConsole(val console: String, val games: Int, val beaten: Int, val mastered: Int, val earned: Int, val total: Int)

data class RaGameAch(
    val id: Int, val title: String, val description: String, val points: Int, val truePoints: Int, val badge: String?,
    val earned: Boolean, val hardcore: Boolean, val at: String?, val rarity: Double?,
)

data class RaGameDetail(
    val raId: Int, val title: String, val console: String, val icon: String?, val released: String?, val developer: String?, val genre: String?,
    val players: Int, val total: Int, val earned: Int, val earnedHardcore: Int, val points: Int, val pointsEarned: Int, val award: String?,
    val achievements: List<RaGameAch>,
)

data class DiaryEntry(
    val id: Int, val name: String?, val rating: Int?, val note: String?, val completedAt: String?, val platform: String?,
    val releaseYear: Int?, val seconds: Long, val cover: String?, val genres: List<String>,
)

data class DiaryStat(val id: Int?, val name: String, val count: Int, val avgRating: Double?, val gameId: Int? = null)

data class Diary(
    val year: Int?, val total: Int, val avgRating: Double?, val seconds: Long,
    val byGenre: List<DiaryStat>, val bySeries: List<DiaryStat>, val byPlatform: List<DiaryStat>, val entries: List<DiaryEntry>,
)

data class RaState(val configured: Boolean, val linked: Boolean, val summary: RaSummary?)

data class EmulatorInfo(val enabled: Boolean, val romUrl: String?, val romName: String?)

data class RaImportResult(val added: Int, val updated: Int, val unmatched: List<String>)

fun avatarUrl(userId: String, version: Int) = "$BASE_URL/v1/users/$userId/avatar?v=$version"

fun formatDate(iso: String?): String {
    if (iso.isNullOrBlank()) return ""
    return try {
        java.time.OffsetDateTime.parse(iso).format(java.time.format.DateTimeFormatter.ofPattern("dd.MM.yyyy"))
    } catch (e: Exception) {
        iso.take(10)
    }
}

class ApiException(val code: String, val http: Int, val body: JSONObject = JSONObject()) : Exception(code)

class TokenStore(context: Context) {
    private val prefs = context.getSharedPreferences("svaga_session", Context.MODE_PRIVATE)

    var access: String?
        get() = prefs.getString("access", null)
        set(value) { prefs.edit().putString("access", value).apply() }

    var refresh: String?
        get() = prefs.getString("refresh", null)
        set(value) { prefs.edit().putString("refresh", value).apply() }

    /** One-time secret of a sign-in started in the browser (see ApiClient.oauthStartUrl). */
    var oauthVerifier: String?
        get() = prefs.getString("oauth_verifier", null)
        set(value) { prefs.edit().apply { if (value == null) remove("oauth_verifier") else putString("oauth_verifier", value) }.apply() }

    var email: String
        get() = prefs.getString("email", "") ?: ""
        set(value) { prefs.edit().putString("email", value).apply() }

    var displayName: String
        get() = prefs.getString("displayName", "") ?: ""
        set(value) { prefs.edit().putString("displayName", value).apply() }

    var userId: String
        get() = prefs.getString("userId", "") ?: ""
        set(value) { prefs.edit().putString("userId", value).apply() }

    var createdAt: String
        get() = prefs.getString("createdAt", "") ?: ""
        set(value) { prefs.edit().putString("createdAt", value).apply() }

    var avatarVersion: Int
        get() = prefs.getInt("avatarVersion", 0)
        set(value) { prefs.edit().putInt("avatarVersion", value).apply() }

    var role: String
        get() = prefs.getString("role", "user") ?: "user"
        set(value) { prefs.edit().putString("role", value).apply() }

    fun clear() {
        prefs.edit().clear().apply()
    }
}

internal fun JSONObject.str(name: String): String? = if (isNull(name)) null else optString(name)

/** completedOnList from the server; older servers and caches send one platform as a string. */
fun JSONObject.completedOnOf(): List<String> =
    optJSONArray("completedOnList")?.let { a -> (0 until a.length()).map { a.optString(it) }.filter { it.isNotBlank() } }
        ?: str("completedOn")?.split('\n')?.map { it.trim() }?.filter { it.isNotBlank() }.orEmpty()

internal fun JSONObject.intOrNull(name: String): Int? = if (isNull(name)) null else optInt(name)

internal fun JSONArray.strings(): List<String> =
    (0 until length()).mapNotNull { i -> if (isNull(i)) null else optString(i) }

data class YearGame(val id: Int, val name: String?, val rating: Int?)
data class YearSummary(
    val year: Int, val completed: Int, val added: Int, val rated: Int, val dropped: Int, val activeDays: Int,
    val achievements: Int, val sp: Int, val comments: Int, val months: List<Int>, val bestMonth: Int?,
    val platforms: List<Pair<String, Int>>, val decade: Int?, val top: List<YearGame>, val first: YearGame?, val last: YearGame?,
    val games: List<Int>,
    val seconds: Long = 0, val longest: YearLongest? = null, val genre: String? = null,
)
data class YearLongest(val id: Int, val name: String?, val seconds: Long)

internal fun JSONArray.ints(): List<Int> = (0 until length()).map { optInt(it) }

internal fun JSONArray.objects(): List<JSONObject> = (0 until length()).map { getJSONObject(it) }

private fun JSONObject.intMap(): Map<String, Int> = keys().asSequence().associateWith { optInt(it) }




private fun parsePerson(o: JSONObject): Person = Person(
    id = o.optString("id"),
    name = o.optString("name"),
    avatarVersion = o.optInt("avatarVersion", 0),
    createdAt = o.str("createdAt") ?: "",
    relation = o.optString("relation", "none"),
    library = o.optInt("library", 0),
    completed = o.optInt("completed", 0),
    level = o.optInt("level", 1),
    creator = o.optBoolean("creator", false),
    badge = o.str("badge"),
    mutual = o.optInt("mutual", 0),
    requestedAt = o.str("requestedAt"),
    friendsSince = o.str("friendsSince"),
)

private fun parseComment(c: JSONObject): Comment = Comment(
    id = c.optLong("id"),
    userId = c.optString("userId"),
    name = c.optString("name"),
    avatarVersion = c.optInt("avatarVersion", 0),
    body = c.optString("body"),
    createdAt = c.str("createdAt") ?: "",
    rating = c.intOrNull("rating"),
    likes = c.optInt("likes", 0),
    liked = c.optBoolean("liked", false),
    gameId = c.optInt("gameId", 0),
    gameName = c.str("gameName"),
    badge = c.str("badge"),
)

private fun parseComments(o: JSONObject): List<Comment> =
    (o.optJSONArray("items") ?: JSONArray()).objects().map { parseComment(it) }

private fun parseAchItem(a: JSONObject): AchItem = AchItem(
    code = a.optString("code"),
    category = a.optString("category"),
    secret = a.optBoolean("secret", false),
    hidden = a.optBoolean("hidden", false),
    tier = a.optInt("tier", 0),
    tiers = (a.optJSONArray("tiers") ?: JSONArray()).objects().map {
        AchTier(it.optInt("tier"), it.optInt("goal", 1), it.optInt("sp"), it.str("unlockedAt"))
    },
    progress = a.optInt("progress", 0),
    goal = a.optInt("goal", 1),
    maxed = a.optBoolean("maxed", false),
    earnedSp = a.optInt("earnedSp", 0),
    unlockedAt = a.str("unlockedAt"),
    rarity = a.optDouble("rarity", 0.0).let { if (it.isNaN()) 0.0 else it },
    featured = a.optBoolean("featured", false),
    title = a.str("title"),
    description = a.str("description"),
    emoji = a.str("emoji"),
    colors = (a.optJSONArray("colors") ?: JSONArray()).strings().mapNotNull { parseHexColor(it) },
    endsAt = a.optJSONObject("season")?.str("endsAt"),
).also { DynAch.put(it.code, it.title, it.description, it.emoji, it.colors) }

private fun tzMinutes(): Int = TimeZone.getDefault().getOffset(System.currentTimeMillis()) / 60000


// ---- 1.7: on this day, daily quiz, game lists ----
data class AnnivGame(val game: Game, val yearsAgo: Int, val inLibrary: Boolean)
data class AnnivConsole(val name: String, val region: String, val year: Int, val yearsAgo: Int, val platformId: Int?, val logo: String?)
data class OnThisDay(val games: List<AnnivGame>, val consoles: List<AnnivConsole>)
data class QuizGuess(val gameId: Int, val name: String)
data class QuizState(
    val day: String, val image: String, val fx: Float, val fy: Float, val maxAttempts: Int, val attempts: Int,
    val finished: Boolean, val solved: Boolean, val points: Int, val guesses: List<QuizGuess>,
    val year: Int?, val platform: String?, val genre: String?, val developer: String?,
    val answer: Game?, val streak: Int, val playedToday: Int, val solvedToday: Int,
)
data class GameList(
    val id: Long, val title: String, val description: String?, val public: Boolean, val count: Int, val likes: Int,
    val liked: Boolean, val preview: List<Int>, val mine: Boolean, val ownerId: String, val ownerName: String,
    val ownerAvatar: Int, val hasGame: Boolean = false,
)
data class ListEntry(val gameId: Int, val note: String?)
data class ListDetail(val list: GameList, val items: List<ListEntry>)

class ApiClient(private val store: TokenStore) : LibraryApi {
    private val http = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .addInterceptor { chain ->
            chain.proceed(chain.request().newBuilder().header("X-TZ-Offset", tzMinutes().toString()).build())
        }
        .build()
    private val jsonType = "application/json; charset=utf-8".toMediaType()
    private val refreshLock = Any()

    private fun execute(
        method: String,
        path: String,
        body: JSONObject?,
        auth: Boolean,
        raw: ByteArray? = null,
    ): JSONObject {
        val builder = Request.Builder().url(BASE_URL + path).header("X-Client", "svaga-archive-android/${BuildConfig.VERSION_NAME}")
        if (auth) store.access?.let { builder.header("Authorization", "Bearer $it") }
        when (method) {
            "GET" -> builder.get()
            "DELETE" -> if (body != null) builder.delete(body.toString().toRequestBody(jsonType)) else builder.delete()
            else -> builder.method(
                method,
                raw?.toRequestBody("image/jpeg".toMediaType())
                    ?: (body ?: JSONObject()).toString().toRequestBody(jsonType),
            )
        }
        http.newCall(builder.build()).execute().use { resp ->
            val text = resp.body?.string().orEmpty()
            val obj = try {
                JSONObject(if (text.isBlank()) "{}" else text)
            } catch (e: Exception) {
                JSONObject()
            }
            if (!resp.isSuccessful) {
                throw ApiException(obj.optString("error", "http_${resp.code}"), resp.code, obj)
            }
            return obj
        }
    }

    private fun saveSession(o: JSONObject) {
        store.access = o.getString("accessToken")
        store.refresh = o.getString("refreshToken")
        val user = o.getJSONObject("user")
        store.email = user.optString("email")
        store.displayName = user.str("displayName") ?: ""
        store.userId = user.optString("id")
        store.role = user.optString("role", "user")
    }

    /**
     * Only one refresh runs at a time (the refresh token is single-use). Returns false only when the server
     * definitively rejected the refresh token; network errors and 5xx/429 are thrown, so the session survives them.
     */
    private fun refreshTokens(usedAccess: String?): Boolean {
        synchronized(refreshLock) {
            val current = store.access
            if (current != null && current != usedAccess) return true // someone has just refreshed
            val rt = store.refresh ?: return false
            try {
                val o = execute("POST", "/v1/auth/refresh", JSONObject().put("refreshToken", rt), false)
                store.access = o.getString("accessToken")
                store.refresh = o.getString("refreshToken")
                return true
            } catch (e: ApiException) {
                if (e.http == 401 || e.http == 403) return false else throw e
            }
        }
    }

    private fun call(method: String, path: String, body: JSONObject? = null, raw: ByteArray? = null): JSONObject {
        val used = store.access
        // a guest (no account) can only read: anything that changes data needs an account
        if (used == null && method != "GET") throw ApiException("account_required", 401)
        try {
            return execute(method, path, body, true, raw)
        } catch (e: ApiException) {
            if (e.http == 401) {
                if (refreshTokens(used)) return execute(method, path, body, true, raw)
                store.clear()
            } else if (e.http == 403 && e.code == "banned") {
                store.clear()
            }
            throw e
        }
    }

    private suspend fun <T> io(block: () -> T): T = withContext(Dispatchers.IO) { block() }

    private fun enc(s: String) = URLEncoder.encode(s, "UTF-8")


    // ---- Svaga Storage ----

    suspend fun storageAccess(): Boolean = io {
        if (store.access == null) false
        else call("GET", "/v1/storage/access")
            .optBoolean("enabled", false)
    }


    suspend fun storageLibraryStats(): StorageLibraryStats = io {
        if (store.access == null) {
            throw ApiException("account_required", 401)
        }

        StorageLibraryJson.stats(
            call("GET", "/v1/storage/library/stats")
        )
    }

    suspend fun storageLibraryPage(
        query: String = "",
        filter: StorageLibraryFilter = StorageLibraryFilter.ALL,
        offset: Int = 0,
        limit: Int = 50,
    ): StorageLibraryPage = io {
        if (store.access == null) {
            throw ApiException("account_required", 401)
        }

        require(offset >= 0)
        require(limit in 1..100)

        val path = "/v1/storage/library" +
            "?q=" + enc(query.take(120)) +
            "&filter=" + enc(filter.key) +
            "&offset=" + offset +
            "&limit=" + limit

        StorageLibraryJson.page(
            call("GET", path)
        )
    }

    suspend fun storageLibraryDetails(
        libraryId: String,
    ): StorageLibraryDetails = io {
        if (store.access == null) {
            throw ApiException("account_required", 401)
        }

        require(libraryId.matches(Regex("[a-f0-9]{64}")))

        StorageLibraryJson.details(
            call("GET", "/v1/storage/library/$libraryId")
        )
    }

    suspend fun storageAvailability(
        gameId: Int,
    ): StorageAvailability = io {
        if (store.access == null) {
            StorageAvailability()
        } else {
            val result = call(
                "GET",
                "/v1/storage/availability/$gameId",
            )
            val array = result.optJSONArray("files") ?: JSONArray()
            val files = (0 until array.length()).mapNotNull { i ->
                val f = array.optJSONObject(i) ?: return@mapNotNull null
                StorageFile(
                    storageId = f.optString("storageId"),
                    title = f.optString("title"),
                    language = f.optString("language"),
                    region = f.optString("region"),
                    format = f.optString("format"),
                    size = f.optLong("size"),
                    sha256 = f.optString("sha256"),
                    fileCount = f.optInt("fileCount", 1),
                    multipart = f.optBoolean("multipart"),
                    downloadEnabled = f.optBoolean("downloadEnabled"),
                    catalogGameId = f.optInt("catalogGameId"),
                    catalogPlatformId = f.optInt("catalogPlatformId"),
                    platform = f.optString("platform"),
                )
            }.filter {
                it.downloadEnabled &&
                it.storageId.matches(Regex("[a-z0-9-]{1,100}")) &&
                it.size in 1L..StorageDownloadManager.MAX_FILE_SIZE &&
                it.catalogGameId == gameId &&
                it.catalogPlatformId > 0 &&
                it.platform.isNotBlank() &&
                it.fileCount == 1 &&
                !it.multipart &&
                it.format.equals("zip", true) &&
                it.sha256.matches(Regex("[a-fA-F0-9]{64}"))
            }

            StorageAvailability(
                available = result.optBoolean("available") &&
                    files.isNotEmpty(),
                files = files,
            )
        }
    }

    suspend fun storageDownload(
        file: StorageFile,
        target: java.io.File,
    ): Unit = io {
        require(file.downloadEnabled)
        require(!file.multipart && file.fileCount == 1)
        require(file.format.equals("zip", true))
        require(file.storageId.matches(Regex("[a-z0-9-]{1,100}")))
        require(file.size in 1L..StorageDownloadManager.MAX_FILE_SIZE)

        val owner = store.userId
        val token = store.access
            ?: throw ApiException("account_required", 401)

        val client = http.newBuilder()
            .callTimeout(120, java.util.concurrent.TimeUnit.SECONDS)
            .readTimeout(100, java.util.concurrent.TimeUnit.SECONDS)
            .followRedirects(false)
            .followSslRedirects(false)
            .build()

        fun request(access: String): okhttp3.Response {
            check(store.userId == owner)
            val req = Request.Builder()
                .url(BASE_URL + "/v1/storage/games/${file.storageId}/download")
                .header("Authorization", "Bearer $access")
                .header("Accept", "application/zip")
                .get()
                .build()
            return client.newCall(req).execute()
        }

        var response = request(token)

        if (response.code == 401) {
            response.close()
            check(store.userId == owner)
            if (!refreshTokens(token)) {
                throw ApiException("account_required", 401)
            }
            response = request(
                store.access ?: throw ApiException("account_required", 401)
            )
        }

        try {
            response.use { resp ->
                if (!resp.isSuccessful) {
                    throw ApiException("storage_download_failed", resp.code)
                }

                val body = resp.body ?: error("Empty response")
                check(body.contentLength() == -1L ||
                    body.contentLength() == file.size)

                body.byteStream().use { input ->
                    target.outputStream().use { output ->
                        val buffer = ByteArray(65536)
                        var total = 0L

                        while (true) {
                            check(store.userId == owner)
                            val count = input.read(buffer)
                            if (count < 0) break
                            total += count
                            check(total <= file.size)
                            output.write(buffer, 0, count)
                        }
                        check(total == file.size)
                    }
                }
            }

            check(store.userId == owner)
            check(StorageDownloadManager.verify(target, file))
        } catch (e: Exception) {
            target.delete()
            throw e
        }
    }

    // ---- auth ----
    suspend fun login(email: String, password: String) = io {
        val body = JSONObject().put("email", email).put("password", password)
        saveSession(execute("POST", "/v1/auth/login", body, false))
    }

    suspend fun register(email: String, password: String, name: String) = io {
        val body = JSONObject().put("email", email).put("password", password)
        if (name.isNotBlank()) body.put("displayName", name)
        saveSession(execute("POST", "/v1/auth/register", body, false))
    }

    // ---- Svaga ID (Google / Yandex / VK through the system browser) ----
    /** Enabled providers and the ones shown with a "not enabled yet" note. */
    suspend fun oauthProviders(): Pair<List<String>, List<String>> = io {
        val o = execute("GET", "/v1/auth/providers", null, false)
        fun list(k: String) = (o.optJSONArray(k) ?: JSONArray()).let { a -> List(a.length()) { a.getString(it) } }
        list("providers") to list("paused")
    }

    /**
     * The sign-in in the browser returns to the app by a svagaarchive:// link. Another app could catch that link,
     * so the code in it only works together with a secret that never leaves this app (like PKCE).
     */
    suspend fun feedback(kind: String, text: String, log: String?) = io {
        val b = JSONObject().put("kind", kind).put("text", text).put("version", BuildConfig.VERSION_NAME)
            .put("device", "${android.os.Build.MANUFACTURER} ${android.os.Build.MODEL} · Android ${android.os.Build.VERSION.RELEASE}".take(80))
        if (!log.isNullOrBlank()) b.put("log", log)
        execute("POST", "/v1/feedback", b, store.access != null)
    }

    fun oauthStartUrl(provider: String): String {
        val verifier = android.util.Base64.encodeToString(ByteArray(32).also { java.security.SecureRandom().nextBytes(it) },
            android.util.Base64.URL_SAFE or android.util.Base64.NO_PADDING or android.util.Base64.NO_WRAP)
        store.oauthVerifier = verifier
        val challenge = android.util.Base64.encodeToString(java.security.MessageDigest.getInstance("SHA-256").digest(verifier.toByteArray()),
            android.util.Base64.URL_SAFE or android.util.Base64.NO_PADDING or android.util.Base64.NO_WRAP)
        return "$BASE_URL/v1/auth/oauth/$provider/start?cc=$challenge"
    }

    suspend fun oauthExchange(code: String) = io {
        val body = JSONObject().put("code", code)
        store.oauthVerifier?.let { body.put("verifier", it) }
        try {
            saveSession(execute("POST", "/v1/auth/oauth/exchange", body, false))
        } finally {
            store.oauthVerifier = null
        }
    }

    /**
     * Yandex through the phone: our server cannot reach Yandex, so the app asks Yandex for the profile itself.
     * Yandex answers with a JWT signed with the app's secret; the server checks the signature and finishes the sign-in.
     * Returns the same answer as the deep link: code / linked / error.
     */
    suspend fun yandexViaPhone(token: String, state: String): JSONObject = io {
        val req = Request.Builder().url("https://login.yandex.ru/info?format=jwt")
            .header("Authorization", "OAuth $token").get().build()
        val jwt = http.newCall(req).execute().use { r ->
            val t = r.body?.string().orEmpty().trim()
            if (!r.isSuccessful || t.count { it == '.' } != 2) throw ApiException("provider", r.code)
            t
        }
        execute("POST", "/v1/auth/oauth/yandex/jwt", JSONObject().put("state", state).put("jwt", jwt), false)
    }

    // ---- Telegram: the phone shows a code, the Svaga Archive bot in Telegram confirms it ----
    /** The bot's @name when Telegram is on at the server, else null. */
    suspend fun telegramBot(): String? = io {
        val o = execute("GET", "/v1/telegram/info", null, false)
        if (o.optBoolean("enabled")) o.str("bot") else null
    }

    /** The MAX bot name used for device-code sign-in from the app. */
    suspend fun maxBot(): String? = io {
        val o = execute("GET", "/v1/max/info", null, false)
        o.optString("botUsername").trim().trimStart('@').takeIf { o.optBoolean("enabled") && it.isNotBlank() }
    }

    /** A one-time t.me link: pressing "Start" in the bot links that Telegram account to this one. */
    suspend fun telegramLinkUrl(): String = io { call("POST", "/v1/telegram/link-start", JSONObject()).getString("url") }

    suspend fun deviceStart(name: String): DeviceStart = io {
        val o = execute("POST", "/v1/auth/device/start", JSONObject().put("name", name), false)
        DeviceStart(o.getString("code"), o.getString("pollToken"), o.optInt("interval", 3), o.optInt("expiresIn", 600))
    }

    /** "pending", "expired" or "ok" (then the session is saved). */
    suspend fun devicePoll(pollToken: String): String = io {
        val o = execute("POST", "/v1/auth/device/poll", JSONObject().put("pollToken", pollToken), false)
        val st = o.optString("status", "pending")
        if (st == "ok") saveSession(o)
        st
    }

    /** Confirms a sign-in on the PC app by the code it shows; returns the PC's name. */
    suspend fun approvePcLogin(code: String): String = io {
        call("POST", "/v1/auth/device/approve", JSONObject().put("code", code)).optString("name", "ПК")
    }

    suspend fun identities(): IdentitiesResult = io {
        val o = call("GET", "/v1/me/identities")
        val items = o.optJSONArray("items")
        val av = o.optJSONArray("available")
        IdentitiesResult(
            hasPassword = o.optBoolean("hasPassword", true),
            available = List(av?.length() ?: 0) { av!!.getString(it) },
            paused = (o.optJSONArray("paused") ?: JSONArray()).let { a -> List(a.length()) { a.getString(it) } },
            items = List(items?.length() ?: 0) {
                val r = items!!.getJSONObject(it)
                IdentityItem(r.getString("provider"), r.str("name"), r.str("email"))
            },
        )
    }

    suspend fun identityLinkUrl(provider: String): String = io {
        call("POST", "/v1/me/identities/$provider/start", JSONObject()).getString("url")
    }

    suspend fun unlinkIdentity(provider: String) = io {
        call("DELETE", "/v1/me/identities/$provider")
        Unit
    }

    suspend fun forgot(email: String): Boolean = io {
        execute("POST", "/v1/auth/forgot", JSONObject().put("email", email), false).optBoolean("mail", false)
    }

    suspend fun resetPassword(email: String, code: String, password: String) = io {
        execute(
            "POST", "/v1/auth/reset",
            JSONObject().put("email", email).put("code", code).put("password", password), false,
        )
        Unit
    }

    suspend fun logout() = io {
        try {
            store.refresh?.let {
                execute("POST", "/v1/auth/logout", JSONObject().put("refreshToken", it), false)
            }
        } catch (e: Exception) {
            // ignore: local logout still happens
        }
        store.clear()
    }

    // ---- catalog ----
    suspend fun browse(
        section: String,
        genre: Int?,
        platform: Int?,
        yearFrom: Int?,
        yearTo: Int?,
        minRating: Int?,
        offset: Int = 0,
    ): BrowseResult = io {
        val q = StringBuilder("/v1/catalog/browse?section=$section&offset=$offset")
        if (genre != null) q.append("&genre=").append(genre)
        if (platform != null) q.append("&platform=").append(platform)
        if (yearFrom != null) q.append("&yearFrom=").append(yearFrom)
        if (yearTo != null) q.append("&yearTo=").append(yearTo)
        if (minRating != null) q.append("&minRating=").append(minRating)
        val o = call("GET", q.toString())
        val items = parseGames(o)
        BrowseResult(
            items, o.optInt("rawCount", items.size), o.optInt("nextOffset", -1),
            if (o.has("hasMore")) o.optBoolean("hasMore") else null,
        )
    }

    suspend fun translation(gameId: Int, lang: String): String? = io {
        call("GET", "/v1/catalog/games/$gameId/translation?lang=$lang").str("summary")
    }

    suspend fun gameDetail(id: Int): Game = io { parseGame(call("GET", "/v1/catalog/games/$id")) }

    suspend fun series(id: Int): Series = io {
        val o = call("GET", "/v1/catalog/games/$id/series")
        fun list(k: String) = parseGames(JSONObject().put("items", o.optJSONArray(k) ?: JSONArray()))
        Series(o.str("name"), o.str("kind"), list("main"), list("spinoffs"), list("remakes"), list("related"),
            (o.optJSONArray("timeline") ?: JSONArray()).objects().map { SeriesPoint(it.optInt("id"), it.optString("kind"), it.intOrNull("year")) },
            (o.optJSONArray("story") ?: JSONArray()).let { a -> (0 until a.length()).map { a.optInt(it) } })
    }

    suspend fun platformMap(userId: String? = null): PlatformMap = io {
        val o = call("GET", if (userId == null) "/v1/me/platform-map" else "/v1/users/$userId/platform-map")
        PlatformMap(
            (o.optJSONArray("items") ?: JSONArray()).objects().map {
                PlatformExp(it.optString("platform"), it.optInt("games"), it.optInt("completed"), it.optInt("playing"), it.optLong("seconds"))
            },
            o.optInt("unassigned"), o.optInt("total"), o.optBoolean("hidden"),
            (o.optJSONArray("path") ?: JSONArray()).objects().map { g ->
                GenStep(g.optInt("generation"), g.optInt("games"), g.optInt("completed"),
                    (g.optJSONArray("platforms") ?: JSONArray()).let { a -> List(a.length()) { a.optString(it) } })
            },
        )
    }

    /** Similar games (IGDB) and games kept by players who have this one. */
    suspend fun similar(id: Int): Similar = io {
        val o = call("GET", "/v1/catalog/games/$id/similar")
        fun list(key: String) = (o.optJSONArray(key) ?: JSONArray()).objects().map { parseGame(it) }
        Similar(list("similar"), list("together"))
    }

    suspend fun related(id: Int): Related = io {
        val o = call("GET", "/v1/catalog/games/$id/related")
        fun list(key: String) = (o.optJSONArray(key) ?: JSONArray()).objects().map { parseGame(it) }
        Related(list("prequels"), list("sequels"))
    }

    suspend fun platforms(): PlatformsResult = io {
        val o = call("GET", "/v1/catalog/platforms")
        val items = (o.optJSONArray("items") ?: JSONArray()).objects().map {
            Platform(
                id = it.getInt("id"),
                name = it.optString("name"),
                short = it.optString("short"),
                family = it.str("family"),
                generation = it.intOrNull("generation"),
                logo = it.str("logo"),
                year = it.intOrNull("year"),
                games = it.intOrNull("games"),
                custom = it.optBoolean("custom", false),
            )
        }
        val pinnedArr = o.optJSONArray("pinned") ?: JSONArray()
        PlatformsResult((0 until pinnedArr.length()).map { pinnedArr.getInt(it) }, items)
    }

    suspend fun search(query: String): List<Game> = searchPage(query, GameFilter(), 0).items

    /** Search by name with the catalog filters applied on the server, page by page. */
    suspend fun searchPage(query: String, f: GameFilter, offset: Int): BrowseResult = io {
        val q = StringBuilder("/v1/catalog/search?q=").append(enc(query)).append("&offset=").append(offset)
        f.genre?.let { q.append("&genre=").append(it) }
        f.platform?.let { q.append("&platform=").append(it) }
        f.yearFrom?.let { q.append("&yearFrom=").append(it) }
        f.yearTo?.let { q.append("&yearTo=").append(it) }
        f.minRating?.let { q.append("&minRating=").append(it) }
        val o = call("GET", q.toString())
        val items = parseGames(o)
        BrowseResult(items, items.size, o.optInt("nextOffset", -1), if (o.has("hasMore")) o.optBoolean("hasMore") else null)
    }

    suspend fun gamesByIds(ids: List<Int>): List<Game> = io {
        if (ids.isEmpty()) emptyList() else parseGames(call("GET", "/v1/catalog/games?ids=" + ids.joinToString(",")))
    }

    // ---- library ----
    override suspend fun library(): List<LibraryItem> = io {
        val arr = call("GET", "/v1/library").optJSONArray("items") ?: JSONArray()
        (0 until arr.length()).map { parseLibraryItem(arr.getJSONObject(it)) }
    }

    override suspend fun updateLibrary(gameId: Int, fields: JSONObject): LibraryItem = io {
        val o = call("PUT", "/v1/library/$gameId", fields)
        LibraryItem(
            gameId = gameId,
            status = o.str("status"),
            rating = o.intOrNull("rating"),
            note = o.str("note"),
            favorite = o.optBoolean("favorite", false),
            updatedAt = java.time.Instant.now().toString(),
            completedOn = o.completedOnOf(),
        )
    }

    // ---- profile ----
    suspend fun me(): Profile = io {
        val o = call("GET", "/v1/me")
        Profile(
            id = o.optString("id"),
            email = o.optString("email"),
            displayName = o.str("displayName") ?: "",
            createdAt = o.str("createdAt") ?: "",
            avatarVersion = o.optInt("avatarVersion", 0),
            role = o.optString("role", "user"),
            libraryPublic = o.optBoolean("libraryPublic", true),
            sp = o.optInt("sp", 0),
            level = o.optInt("level", 1),
            featured = o.optJSONArray("featured")?.strings() ?: emptyList(),
            notifyComeback = o.optBoolean("notifyComeback", true),
            emailVerified = o.optBoolean("emailVerified", true),
            mailOn = o.optBoolean("mailOn", false),
        )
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

    suspend fun updateName(name: String): String? = io {
        call("PATCH", "/v1/me", JSONObject().put("displayName", name)).str("displayName")
    }

    /** Public web profile: on/off and its link (slug). */
    suspend fun webProfile(): WebProfile = io { parseWeb(call("GET", "/v1/me/web")) }
    suspend fun setWebProfile(on: Boolean): WebProfile = io { parseWeb(call("PUT", "/v1/me/web", JSONObject().put("enabled", on))) }
    suspend fun newWebLink(): WebProfile = io { parseWeb(call("POST", "/v1/me/web/new-link")) }
    private fun parseWeb(o: JSONObject) = WebProfile(o.optBoolean("enabled"), o.str("slug"))

    suspend fun setLibraryPublic(value: Boolean): Boolean = io {
        call("PATCH", "/v1/me", JSONObject().put("libraryPublic", value)).optBoolean("libraryPublic", value)
    }

    suspend fun uploadAvatar(bytes: ByteArray): Int = io {
        call("PUT", "/v1/me/avatar", raw = bytes).optInt("avatarVersion", 0)
    }

    suspend fun deleteAvatar() = io {
        call("DELETE", "/v1/me/avatar")
        Unit
    }

    // ---- achievements, notifications, statistics ----
    suspend fun achievements(): AchievementsResult = io {
        val o = call("GET", "/v1/me/achievements")
        AchievementsResult(
            sp = o.optInt("sp", 0),
            level = o.optInt("level", 1),
            levelFrom = o.optInt("levelFrom", 0),
            levelTo = o.optInt("levelTo", 100),
            stats = (o.optJSONObject("stats") ?: JSONObject()).intMap(),
            items = (o.optJSONArray("items") ?: JSONArray()).objects().map { parseAchItem(it) },
            featured = o.optJSONArray("featured")?.strings() ?: emptyList(),
        )
    }

    suspend fun setFeatured(codes: List<String>): List<String> = io {
        call("PUT", "/v1/me/featured", JSONObject().put("codes", JSONArray(codes))).optJSONArray("featured")?.strings()
            ?: emptyList()
    }

    suspend fun notifications(offset: Int = 0): NotificationsResult = io {
        val o = call("GET", "/v1/notifications?offset=$offset")
        NotificationsResult(
            unread = o.optInt("unread", 0),
            items = (o.optJSONArray("items") ?: JSONArray()).objects().map {
                NotificationItem(
                    id = it.optLong("id"),
                    kind = it.optString("kind"),
                    payload = it.optJSONObject("payload") ?: JSONObject(),
                    read = it.optBoolean("read", false),
                    createdAt = it.str("createdAt") ?: "",
                )
            },
        )
    }

    suspend fun notifCount(): NotifCount = io {
        val o = call("GET", "/v1/notifications/count")
        NotifCount(o.optInt("unread", 0), o.optLong("lastId", 0), o.optLong("lastAchievementId", 0), o.optInt("messages", 0))
    }

    suspend fun speedruns(gameId: Int): Speedruns = io {
        val o = call("GET", "/v1/games/$gameId/speedruns")
        val g = o.optJSONObject("game")
        Speedruns(
            g?.str("name"), g?.str("url"),
            (o.optJSONArray("records") ?: JSONArray()).objects().map {
                SpeedrunRecord(it.optString("category"), it.optDouble("seconds"), it.optString("runner"), it.str("date"), it.str("url"))
            },
        )
    }

    // ---- private messages ----
    private fun parseMsg(o: JSONObject) = ChatMessage(o.optLong("id"), o.optBoolean("mine"), o.optString("body"), o.intOrNull("gameId"), o.optString("createdAt"), o.optBoolean("read"))

    suspend fun conversations(): List<Conversation> = io {
        (call("GET", "/v1/messages").optJSONArray("items") ?: JSONArray()).objects().map {
            Conversation(it.optString("userId"), it.optString("name"), it.optInt("avatarVersion"), it.optInt("unread"), parseMsg(it.optJSONObject("last") ?: JSONObject()))
        }
    }

    suspend fun thread(userId: String, before: Long? = null): ChatThread = io {
        val o = call("GET", "/v1/messages/$userId" + (before?.let { "?before=$it" } ?: ""))
        val u = o.optJSONObject("user") ?: JSONObject()
        ChatThread(
            u.optString("id"), u.optString("name"), u.optInt("avatarVersion"),
            (o.optJSONArray("items") ?: JSONArray()).objects().map { parseMsg(it) },
            o.optBoolean("more"), o.optBoolean("canWrite"), o.optBoolean("blockedByMe"),
        )
    }

    suspend fun sendMessage(userId: String, body: String, gameId: Int?): ChatMessage = io {
        val b = JSONObject().put("body", body)
        if (gameId != null) b.put("gameId", gameId)
        parseMsg(call("POST", "/v1/messages/$userId", b))
    }

    suspend fun readThread(userId: String) = io { call("POST", "/v1/messages/$userId/read", JSONObject()); Unit }
    suspend fun hideMessage(id: Long) = io { call("DELETE", "/v1/messages/item/$id"); Unit }
    suspend fun reportMessage(id: Long) = io { call("POST", "/v1/messages/item/$id/report", JSONObject()); Unit }
    suspend fun setBlocked(userId: String, on: Boolean) = io { call(if (on) "PUT" else "DELETE", "/v1/blocks/$userId"); Unit }

    suspend fun childhoodRaw(born: Int): JSONObject = io { call("GET", "/v1/catalog/childhood?born=$born") }

    // ---- invite a friend ----
    suspend fun invite(): InviteInfo = io {
        val o = call("GET", "/v1/me/invite")
        InviteInfo(o.optString("code"), o.optString("link"), o.optInt("invited"), o.str("invitedBy"), o.optBoolean("canRedeem"))
    }

    /** Returns the new friend's name. */
    suspend fun redeemInvite(code: String): String = io {
        call("POST", "/v1/me/invite/redeem", JSONObject().put("code", code.trim().uppercase())).optJSONObject("friend")?.optString("name") ?: ""
    }

    // ---- moderation ----
    suspend fun reportComment(id: Long, news: Boolean) = io {
        call("POST", if (news) "/v1/news-comments/$id/report" else "/v1/comments/$id/report", JSONObject()); Unit
    }
    suspend fun modCount(): Int = io { call("GET", "/v1/admin/mod-count").optInt("count") }
    suspend fun modQueue(): ModQueue = io {
        val o = call("GET", "/v1/admin/mod-queue")
        ModQueue(
            (o.optJSONArray("items") ?: JSONArray()).objects().map {
                val a = it.optJSONObject("author") ?: JSONObject()
                ModItem(
                    it.optString("kind"), it.optLong("id"), it.optString("body"), it.intOrNull("gameId"), it.str("gameName"),
                    if (it.isNull("newsId")) null else it.optLong("newsId"), it.str("url"), a.optString("id"), a.optString("name"),
                    it.optInt("reports"), (it.optJSONArray("reasons") ?: JSONArray()).let { r -> (0 until r.length()).map { i -> r.optString(i) } },
                    it.optString("createdAt"),
                )
            },
            o.optInt("pendingGames"),
        )
    }
    suspend fun modAction(kind: String, id: Long, remove: Boolean) = io {
        call("POST", "/v1/admin/mod/$kind/$id", JSONObject().put("action", if (remove) "remove" else "keep")); Unit
    }

    suspend fun markNotificationsRead() = io {
        call("POST", "/v1/notifications/read", JSONObject())
        Unit
    }

    suspend fun stats(period: String): StatsResult = io {
        val o = call("GET", "/v1/me/stats?period=$period")
        val series = (o.optJSONArray("series") ?: JSONArray()).objects().map { it.optString("at") to it.optInt("count") }
        StatsResult(
            period = o.optString("period", period),
            window = (o.optJSONObject("window") ?: JSONObject()).intMap(),
            series = series,
            byStatus = (o.optJSONObject("byStatus") ?: JSONObject()).intMap(),
            total = (o.optJSONObject("total") ?: JSONObject()).intMap(),
            avgRating = if (o.isNull("avgRating")) null else o.optDouble("avgRating"),
            sp = o.optInt("sp", 0),
            level = o.optInt("level", 1),
        )
    }

    // ---- comments ----
    suspend fun comments(gameId: Int): List<Comment> = io { parseComments(call("GET", "/v1/games/$gameId/comments")) }

    suspend fun allComments(offset: Int = 0): List<Comment> = io { parseComments(call("GET", "/v1/comments?offset=$offset")) }

    suspend fun myComments(offset: Int = 0): List<Comment> = io { parseComments(call("GET", "/v1/me/comments?offset=$offset")) }

    suspend fun userComments(id: String): List<Comment> = io { parseComments(call("GET", "/v1/users/$id/comments")) }

    suspend fun postComment(gameId: Int, text: String) = io {
        call("POST", "/v1/games/$gameId/comments", JSONObject().put("body", text))
        Unit
    }

    suspend fun setLike(commentId: Long, like: Boolean) = io {
        call(if (like) "POST" else "DELETE", "/v1/comments/$commentId/like")
        Unit
    }

    suspend fun deleteComment(id: Long, asCreator: Boolean) = io {
        call("DELETE", if (asCreator) "/v1/admin/comments/$id" else "/v1/comments/$id")
        Unit
    }

    suspend fun gameStats(gameId: Int, variants: List<Int>): GameStats = io {
        val extra = if (variants.isEmpty()) "" else "?ids=" + variants.joinToString(",")
        val o = call("GET", "/v1/games/$gameId/stats$extra")
        GameStats(
            avgRating = if (o.isNull("avgRating")) null else o.optDouble("avgRating"),
            ratingCount = o.optInt("ratingCount", 0),
            inLibrary = o.optInt("inLibrary", 0),
            completed = o.optInt("completed", 0),
            playing = o.optInt("playing", 0),
            backlog = o.optInt("backlog", 0),
            dropped = o.optInt("dropped", 0),
        )
    }

    // ---- user contributions ----
    suspend fun addPlatform(gameId: Int, platformId: Int) = io {
        call("POST", "/v1/games/$gameId/platforms", JSONObject().put("platformId", platformId))
        Unit
    }

    suspend fun createGame(g: NewGame): Game = io {
        val body = JSONObject()
            .put("name", g.name)
            .put("platformIds", JSONArray(g.platformIds))
            .put("developers", JSONArray(g.developers))
            .put("genres", JSONArray(g.genres))
        if (g.year != null) body.put("year", g.year)
        if (g.summary.isNotBlank()) body.put("summary", g.summary)
        if (g.coverUrl.isNotBlank()) body.put("coverUrl", g.coverUrl)
        parseGame(call("POST", "/v1/games", body))
    }

    suspend fun ruTranslations(gameId: Int): List<RuTranslation> = io {
        val o = call("GET", "/v1/games/$gameId/ru-translations")
        (o.optJSONArray("items") ?: JSONArray()).objects().map {
            RuTranslation(
                id = it.optLong("id"),
                studio = it.optString("studio"),
                platform = it.str("platform"),
                version = it.str("version"),
                url = it.str("url"),
                svaga = it.optBoolean("svaga", false),
                addedBy = it.str("addedBy"),
                mine = it.optBoolean("mine", false),
            )
        }
    }

    suspend fun addRuTranslation(gameId: Int, studio: String, platform: String, version: String, url: String) = io {
        val body = JSONObject().put("studio", studio)
        if (platform.isNotBlank()) body.put("platform", platform)
        if (version.isNotBlank()) body.put("version", version)
        if (url.isNotBlank()) body.put("url", url)
        call("POST", "/v1/games/$gameId/ru-translations", body)
        Unit
    }

    suspend fun deleteRuTranslation(id: Long) = io {
        call("DELETE", "/v1/ru-translations/$id")
        Unit
    }

    suspend fun adminDeleteGame(id: Int, reason: String = "") = io {
        call("DELETE", "/v1/admin/games/$id" + if (reason.isNotBlank()) "?reason=" + enc(reason.take(200)) else "")
        Unit
    }

    /** How much a deletion touches: libraries, comments, lists, collection copies. */
    suspend fun gameImpact(id: Int): IntArray = io {
        val o = call("GET", "/v1/admin/games/$id/impact")
        intArrayOf(o.optInt("libraries"), o.optInt("comments"), o.optInt("lists"), o.optInt("collection"))
    }

    suspend fun hiddenGames(): List<HiddenGame> = io {
        (call("GET", "/v1/admin/hidden-games").optJSONArray("items") ?: JSONArray()).objects().map {
            HiddenGame(it.optInt("id"), it.str("name"), it.str("reason"), it.optString("at"), it.str("by"))
        }
    }

    suspend fun restoreGame(id: Int) = io { call("DELETE", "/v1/admin/hidden-games/$id"); Unit }

    suspend fun setUserRole(userId: String, moderator: Boolean) = io {
        call("PUT", "/v1/admin/users/$userId/role", JSONObject().put("role", if (moderator) "moderator" else "user")); Unit
    }

    // ---- Creator tools ----
    suspend fun adminUsers(query: String): List<AdminUser> = io {
        val o = call("GET", "/v1/admin/users?q=" + enc(query))
        (o.optJSONArray("items") ?: JSONArray()).objects().map {
            AdminUser(
                id = it.optString("id"),
                email = it.optString("email"),
                name = it.optString("name"),
                role = it.optString("role", "user"),
                banned = it.optBoolean("banned", false),
                banReason = it.str("banReason"),
                avatarVersion = it.optInt("avatarVersion", 0),
            )
        }
    }

    suspend fun adminBan(id: String, reason: String) = io {
        call("POST", "/v1/admin/users/$id/ban", JSONObject().put("reason", reason))
        Unit
    }

    suspend fun adminUnban(id: String) = io {
        call("POST", "/v1/admin/users/$id/unban", JSONObject())
        Unit
    }

    suspend fun adminDeleteUser(id: String) = io {
        call("DELETE", "/v1/admin/users/$id")
        Unit
    }

    suspend fun adminResetCode(id: String): String = io {
        call("POST", "/v1/admin/users/$id/reset-code", JSONObject()).optString("code")
    }

    suspend fun adminGrant(id: String, code: String) = io {
        call("POST", "/v1/admin/users/$id/grant", JSONObject().put("code", code))
        Unit
    }

    // ---- players and friends ----
    suspend fun users(query: String, offset: Int = 0, sort: String = "name", seed: String = ""): PeoplePage = io {
        val o = call("GET", "/v1/users?q=" + enc(query) + "&offset=$offset&sort=$sort&seed=" + enc(seed))
        val items = (o.optJSONArray("items") ?: JSONArray()).objects().map { parsePerson(it) }
        PeoplePage(items, o.optInt("total", items.size), o.optInt("nextOffset", offset + items.size), o.optBoolean("hasMore", false))
    }

    suspend fun friends(): FriendsResult = io {
        val o = call("GET", "/v1/friends")
        fun list(key: String) = (o.optJSONArray(key) ?: JSONArray()).objects().map { parsePerson(it) }
        FriendsResult(list("friends"), list("incoming"), list("outgoing"))
    }

    suspend fun friendAction(id: String, action: String) = io {
        when (action) {
            "add" -> call("POST", "/v1/friends/$id")
            "accept" -> call("POST", "/v1/friends/$id/accept")
            else -> call("DELETE", "/v1/friends/$id")
        }
        Unit
    }

    suspend fun publicProfile(id: String): PublicProfile = io {
        val o = call("GET", "/v1/users/$id/profile")
        val lib = if (o.isNull("library")) null else o.getJSONArray("library").objects().map { parseLibraryItem(it) }
        PublicProfile(
            person = parsePerson(o.getJSONObject("person")),
            achievements = o.optInt("achievements", 0),
            library = lib,
            libraryPublic = o.optBoolean("libraryPublic", true),
            sp = o.optInt("sp", 0),
            level = o.optInt("level", 1),
            levelFrom = o.optInt("levelFrom", 0),
            levelTo = o.optInt("levelTo", 100),
            featured = (o.optJSONArray("featured") ?: JSONArray()).objects().map { FeaturedAch(it.optString("code"), it.optInt("tier", 1)) },
            frame = o.optString("frame", "none").ifBlank { "none" },
            background = o.optString("background", "none").ifBlank { "none" },
            badge = o.str("badge"),
            friendsCount = o.optInt("friendsCount", 0),
            mutualFriends = (o.optJSONArray("mutualFriends") ?: JSONArray()).objects().map { Face(it.optString("id"), it.optString("name"), it.optInt("avatarVersion")) },
            lastSeen = o.str("lastSeen"),
        )
    }

    suspend fun userFriends(id: String): List<Person> = io {
        (call("GET", "/v1/users/$id/friends").optJSONArray("items") ?: JSONArray()).objects().map { parsePerson(it) }
    }

    suspend fun readAllMessages() = io { call("POST", "/v1/messages/read-all", JSONObject()); Unit }
    suspend fun clearReadNotifications() = io { call("DELETE", "/v1/notifications"); Unit }

    // ---- the Creator's reports ----
    suspend fun reports(): List<ReportItem> = io {
        (call("GET", "/v1/admin/reports").optJSONArray("items") ?: JSONArray()).objects()
            .map { ReportItem(it.optString("id"), it.optString("title"), it.optString("icon")) }
    }

    private fun parseActions(a: JSONArray?): List<ReportAction> = (a ?: JSONArray()).objects().map { x ->
        val opt = x.optJSONObject("options")
        ReportAction(
            x.optString("label"), x.optString("method", "POST"), x.optString("path"), x.optJSONObject("body") ?: JSONObject(),
            (x.optJSONArray("fields") ?: JSONArray()).objects().map { ReportField(it.optString("name"), it.optString("label"), it.optBoolean("multiline"), it.optString("value")) },
            opt?.optString("name"),
            (opt?.optJSONArray("items") ?: JSONArray()).objects().map { ReportOption(it.optString("label"), it.optString("value")) },
            x.str("confirm"),
        )
    }

    suspend fun report(id: String): Report = io {
        val o = call("GET", "/v1/admin/reports/$id")
        Report(
            o.optString("id"), o.optString("title"),
            (o.optJSONArray("summary") ?: JSONArray()).objects().map { ReportLine(it.optString("label"), it.optString("value"), it.str("tone")) },
            (o.optJSONArray("sections") ?: JSONArray()).objects().map { sct ->
                ReportSection(
                    sct.optString("title"), sct.str("note"),
                    (sct.optJSONArray("columns") ?: JSONArray()).let { a -> (0 until a.length()).map { a.optString(it) } },
                    (sct.optJSONArray("rows") ?: JSONArray()).objects().map { r ->
                        ReportRow((r.optJSONArray("cells") ?: JSONArray()).let { a -> (0 until a.length()).map { a.optString(it) } }, r.str("tone"), parseActions(r.optJSONArray("actions")))
                    },
                    parseActions(sct.optJSONArray("actions")),
                )
            },
            parseActions(o.optJSONArray("actions")),
        )
    }

    /** Runs a report button: the action's body plus what the Creator typed or chose. */
    suspend fun runReportAction(a: ReportAction, values: Map<String, String>) = io {
        val body = JSONObject(a.body.toString())
        for ((k, v) in values) body.put(k, v)
        call(a.method, a.path, body)
        Unit
    }

    private fun nextSeason(o: JSONObject): NextSeason? = o.optJSONObject("next")?.let {
        NextSeason(it.optInt("number"), it.optString("season"), it.optString("startsAt"))
    }

    suspend fun communityStats(): CommunityStats = io {
        val o = call("GET", "/v1/stats/community")
        val c = o.optJSONObject("catalog") ?: JSONObject()
        val t = o.optJSONObject("tracker") ?: JSONObject()
        val p = o.optJSONObject("playtime") ?: JSONObject()
        fun plat(a: JSONArray?) = (a ?: JSONArray()).objects().map { StatPlatform(it.optInt("id"), it.optString("name"), it.optInt("games"), it.optInt("users")) }
        fun game(it: JSONObject) = StatGame(it.optInt("id"), it.optString("name"), it.str("cover"), it.optInt("count"), it.optInt("completed"), it.optLong("seconds"), it.optInt("players"))
        fun people(a: JSONArray?) = (a ?: JSONArray()).objects().map { StatPerson(it.optString("id"), it.optString("name"), it.optInt("avatarVersion"), it.optLong("value")) }
        CommunityStats(
            if (c.isNull("games")) null else c.optLong("games"), if (c.isNull("platforms")) null else c.optInt("platforms"), plat(c.optJSONArray("byPlatform")),
            o.optInt("users"), o.optInt("newUsers30"),
            t.optInt("added"), t.optInt("unique"), t.optInt("completed"), t.optInt("completedUnique"), t.optInt("playing"), t.optInt("backlog"), t.optInt("dropped"),
            t.optInt("ratings"), t.optInt("notes"), t.optInt("reviews"),
            p.optLong("seconds"), p.optInt("players"), p.optLong("perPlayer"),
            (o.optJSONArray("topGames") ?: JSONArray()).objects().map(::game), o.optJSONObject("longest")?.let(::game), plat(o.optJSONArray("topPlatforms")),
            people(o.optJSONArray("topHours")), people(o.optJSONArray("topActive")),
            (o.optJSONArray("years") ?: JSONArray()).objects().map { StatYear(it.optInt("year"), it.optInt("added"), it.optInt("completed"), it.optInt("users")) },
            (o.optJSONArray("months") ?: JSONArray()).objects().map { StatMonth(it.optString("month"), it.optInt("users"), it.optInt("completed")) },
            o.optString("updatedAt"),
        )
    }

    suspend fun bingo(): Bingo = io {
        val o = call("GET", "/v1/bingo")
        val ru = java.util.Locale.getDefault().language == "ru"
        Bingo(
            o.optBoolean("started", true), o.optString("startsAt"), o.optString("season"), o.optString("endsAt"),
            (o.optJSONArray("cells") ?: JSONArray()).objects().map {
                BingoCell(it.optString("id"), it.optString(if (ru) "ru" else "en"), it.optString("emoji"), it.optInt("goal"), it.optInt("progress"), it.optBoolean("done"))
            },
            (o.optJSONArray("lines") ?: JSONArray()).ints(), o.optInt("linesTotal", 12), o.optBoolean("full"),
            nextSeason(o),
        )
    }

    private fun parseCos(o: JSONObject): Cosmetics {
        fun items(a: JSONArray?) = (a ?: JSONArray()).objects().map {
            CosItem(it.optString("code"), it.optBoolean("unlocked"), it.str("kind"), it.optInt("progress"), it.optInt("goal"), it.optJSONObject("meta")?.str("month"),
                it.optJSONObject("meta")?.str(if (isRussian()) "hintRu" else "hintEn"))
        }
        return Cosmetics(
            o.optString("frame", "none"), o.optString("background", "none"), items(o.optJSONArray("frames")), items(o.optJSONArray("backgrounds")),
            o.optString("badge", "none").ifBlank { "none" }, items(o.optJSONArray("badges")),
        )
    }

    suspend fun cosmetics(): Cosmetics = io { parseCos(call("GET", "/v1/me/cosmetics")) }
    suspend fun setCosmetics(frame: String?, background: String?, badge: String? = null): Triple<String, String, String> = io {
        val b = JSONObject()
        frame?.let { b.put("frame", it) }
        background?.let { b.put("background", it) }
        badge?.let { b.put("badge", it) }
        val o = call("PUT", "/v1/me/cosmetics", b)
        Triple(o.optString("frame", "none"), o.optString("background", "none"), o.optString("badge", "none").ifBlank { "none" })
    }

    suspend fun season(fresh: Boolean = false): SeasonPass = io {
        val o = call("GET", "/v1/season" + if (fresh) "?fresh=1" else "")
        val ru = java.util.Locale.getDefault().language == "ru"
        SeasonPass(
            o.optInt("number", 1), o.optBoolean("started", true), o.optString("startsAt"), o.optString("season"), o.optString("endsAt"), o.optInt("xp"), o.optInt("level"), o.optInt("levelXp", 250), o.optInt("maxLevel", 30),
            (o.optJSONArray("sources") ?: JSONArray()).objects().map { SeasonSource(it.optString("kind"), it.optInt("count"), it.optInt("xp")) },
            (o.optJSONArray("quests") ?: JSONArray()).objects().map {
                SeasonQuest(it.optString("id"), it.optString(if (ru) "ru" else "en"), it.optString("emoji"), it.optInt("goal"), it.optInt("progress"), it.optBoolean("done"), it.optInt("xp"))
            },
            o.optString("weekEndsAt"),
            (o.optJSONArray("rewards") ?: JSONArray()).objects().map { SeasonReward(it.optInt("level"), it.optString("kind"), it.optString("code"), it.optBoolean("unlocked")) },
            nextSeason(o),
            o.optJSONObject("perDay")?.let { pd -> pd.keys().asSequence().associateWith { pd.optInt(it) } },
            o.optJSONObject("bonus")?.optInt("every", 5000) ?: 5000, o.optJSONObject("bonus")?.optInt("sp", 250) ?: 250,
            o.optJSONObject("bonus")?.optInt("got") ?: 0,
            o.optJSONObject("bonus")?.let { b -> if (b.isNull("toNext")) null else b.optInt("toNext") },
        )
    }

    suspend fun dropsRaw(): JSONObject = io { call("GET", "/v1/drops") }

    suspend fun holiday(): Holiday = io {
        val o = call("GET", "/v1/holiday")
        val ru = isRussian()
        val a = o.optJSONObject("advent") ?: JSONObject()
        val st = o.optJSONObject("stats")
        val items = o.optJSONObject("items") ?: JSONObject()
        fun list(k: String) = (items.optJSONArray(k) ?: JSONArray()).objects().map {
            HolidayItem(it.optString("code"), it.optString(if (ru) "ru" else "en"), it.str("style"), it.str("emoji"), it.optString(if (ru) "hintRu" else "hintEn"), it.optString("kind"), it.optInt("goal"))
        }
        Holiday(
            o.optString("today"), o.optBoolean("decor"), o.optBoolean("active"), o.optString("from"), o.optString("to"), a.optInt("opened"),
            (a.optJSONArray("doors") ?: JSONArray()).objects().map { HolidayDoor(it.optInt("day"), it.optString("date"), it.optString("state"), it.str("emoji"), it.intOrNull("sp")) },
            st?.let { s -> s.keys().asSequence().associateWith { s.optInt(it) } } ?: emptyMap(),
            list("frames"), list("backgrounds"), list("badges"),
        )
    }

    suspend fun openDoor(day: Int): DoorGift = io {
        val o = call("POST", "/v1/holiday/doors/$day")
        DoorGift(o.optInt("day"), o.optInt("sp"), o.optString("emoji"), o.optString(if (isRussian()) "ru" else "en"), o.optBoolean("fresh"), o.optInt("opened"))
    }
    suspend fun levelsRaw(): JSONObject = io { call("GET", "/v1/levels") }

    suspend fun seasonTop(friends: Boolean): List<SeasonTopRow> = io {
        (call("GET", "/v1/season/top?scope=" + if (friends) "friends" else "all").optJSONArray("items") ?: JSONArray()).objects().map {
            SeasonTopRow(it.optInt("rank"), it.optString("userId"), it.optString("name"), it.optInt("avatarVersion"), it.str("badge"), it.optInt("xp"), it.optInt("level"), it.optBoolean("me"))
        }
    }
    suspend fun ttb(gameId: Int): Ttb? = io {
        val t = call("GET", "/v1/games/$gameId/ttb").optJSONObject("ttb") ?: return@io null
        fun d(k: String) = if (t.isNull(k)) null else t.optDouble(k).takeIf { it > 0 }
        Ttb(d("main"), d("extra"), d("full"))
    }
    /** "My year in games" summary (completions, platforms, best games, achievements). */
    suspend fun year(year: Int): YearSummary = io {
        val o = call("GET", "/v1/me/year?year=$year")
        fun g(x: JSONObject?) = x?.let { YearGame(it.getInt("id"), it.str("name"), it.intOrNull("rating")) }
        YearSummary(
            o.optInt("year"), o.optInt("completed"), o.optInt("added"), o.optInt("rated"), o.optInt("dropped"),
            o.optInt("activeDays"), o.optInt("achievements"), o.optInt("sp"), o.optInt("comments"),
            (o.optJSONArray("months") ?: JSONArray()).ints(), o.intOrNull("bestMonth"),
            (o.optJSONArray("platforms") ?: JSONArray()).objects().map { it.optString("name") to it.optInt("count") },
            o.intOrNull("decade"),
            (o.optJSONArray("top") ?: JSONArray()).objects().mapNotNull { g(it) },
            g(o.optJSONObject("first")), g(o.optJSONObject("last")),
            (o.optJSONArray("games") ?: JSONArray()).ints(),
            o.optLong("seconds"),
            o.optJSONObject("longest")?.let { YearLongest(it.optInt("id"), it.str("name"), it.optLong("seconds")) },
            o.optJSONObject("genre")?.str("name"),
        )
    }

    suspend fun backlogForecast(): Forecast = io {
        val o = call("GET", "/v1/me/backlog-forecast")
        Forecast(o.optInt("games"), o.optInt("known"), o.optInt("hours"))
    }
    suspend fun compat(userId: String): Compat = io {
        val o = call("GET", "/v1/users/$userId/compat")
        Compat(
            o.optBoolean("hidden"), o.optInt("percent"), o.optInt("shared"),
            (o.optJSONArray("lovedBoth") ?: JSONArray()).ints(), (o.optJSONArray("theyHave") ?: JSONArray()).ints(),
            (o.optJSONArray("iHave") ?: JSONArray()).ints(),
        )
    }

    suspend fun setNotifyComeback(value: Boolean): Boolean = io {
        call("PATCH", "/v1/me", JSONObject().put("notifyComeback", value)).optBoolean("notifyComeback", value)
    }

    // ---- activity calendar, friends' feed, news, play time (server 0.8.0; older servers answer 404) ----
    suspend fun activity(userId: String?, days: Int = 182): List<ActivityDay> = io {
        val path = if (userId == null) "/v1/me/activity?days=$days" else "/v1/users/$userId/activity?days=$days"
        (call("GET", path).optJSONArray("days") ?: JSONArray()).objects().map {
            ActivityDay(it.optString("day"), it.optInt("count"), it.optInt("library"), it.optInt("friends"), it.optInt("comments"), it.optInt("likes"), it.optLong("seconds"))
        }
    }

    suspend fun myEvents(limit: Int = 20): List<MyEvent> = io {
        (call("GET", "/v1/me/events?limit=$limit").optJSONArray("items") ?: JSONArray()).objects().map {
            MyEvent(it.optString("kind"), it.optString("at"), it.str("userId"), it.str("name"), it.intOrNull("gameId"),
                if (it.isNull("ref")) null else it.optLong("ref"), it.str("text"))
        }
    }

    suspend fun friendsFeed(offset: Int = 0): List<FriendEvent> = io {
        (call("GET", "/v1/feed/friends?offset=$offset").optJSONArray("items") ?: JSONArray()).objects().map {
            FriendEvent(
                userId = it.optString("userId"),
                name = it.optString("name"),
                avatarVersion = it.optInt("avatarVersion"),
                gameId = it.optInt("gameId"),
                status = it.str("status"),
                rating = it.intOrNull("rating"),
                favorite = it.optBoolean("favorite"),
                at = it.optString("at"),
                badge = it.str("badge"),
            )
        }
    }

    private fun parseNews(it: JSONObject) = NewsItem(
        id = it.optLong("id"),
        title = it.optString("title"),
        body = it.optString("body"),
        imageUrl = it.str("imageUrl"),
        gameId = it.intOrNull("gameId"),
        author = it.str("author"),
        createdAt = it.optString("createdAt"),
        issue = it.intOrNull("issue"),
        category = it.str("category") ?: "news",
        partsTitle = it.str("partsTitle"),
        part = it.intOrNull("part"),
        likes = it.optInt("likes", 0),
        liked = it.optBoolean("liked", false),
        comments = it.optInt("comments", 0),
    )

    suspend fun newsItem(id: Long): NewsItem = io { parseNews(call("GET", "/v1/news/$id")) }

    /** Returns the new like count. */
    suspend fun setNewsLike(id: Long, like: Boolean): Int = io { call(if (like) "POST" else "DELETE", "/v1/news/$id/like").optInt("likes") }

    private fun parseNewsComment(c: JSONObject) = Comment(
        id = c.optLong("id"), userId = c.optString("userId"), name = c.optString("name"), avatarVersion = c.optInt("avatarVersion", 0),
        body = c.optString("body"), createdAt = c.str("createdAt") ?: "", rating = null, likes = c.optInt("likes", 0),
        liked = c.optBoolean("liked", false), badge = c.str("badge"),
    )

    suspend fun newsComments(id: Long, offset: Int = 0): List<Comment> = io {
        (call("GET", "/v1/news/$id/comments?offset=$offset").optJSONArray("items") ?: JSONArray()).objects().map { parseNewsComment(it) }
    }

    suspend fun postNewsComment(id: Long, text: String): Comment = io {
        parseNewsComment(call("POST", "/v1/news/$id/comments", JSONObject().put("body", text)))
    }

    suspend fun deleteNewsComment(id: Long) = io { call("DELETE", "/v1/news-comments/$id"); Unit }

    suspend fun setNewsCommentLike(id: Long, like: Boolean) = io { call(if (like) "POST" else "DELETE", "/v1/news-comments/$id/like"); Unit }

    // ---- events ----
    suspend fun activeEvent(): EventBannerInfo? = io {
        call("GET", "/v1/events/active").optJSONObject("event")?.let {
            EventBannerInfo(it.optString("id"), it.optString("title"), if (isRussian()) it.optString("subtitle") else it.optString("subtitleEn", it.optString("subtitle")),
                it.optString("lockAt"), it.optString("ceremonyAt"),
                it.optBoolean("locked"), it.optInt("predicted"), it.optInt("total"), it.optInt("decided"), it.optString("series", "awards"))
        }
    }

    private fun parseEventAch(a: JSONObject) = EventAch(
        a.optString("code"), a.optBoolean("gold"), a.optString("title"), a.optString("titleEn"), a.optString("description"),
        a.optString("descriptionEn"), a.optString("emoji", "🏅"), a.str("unlockedAt"), a.optString("event"), a.optString("eventTitle"),
        a.optString("eventTitleEn", a.optString("eventTitle")),
    )

    suspend fun event(id: String): EventInfo = io {
        val o = call("GET", "/v1/events/$id")
        val me = o.optJSONObject("me") ?: JSONObject()
        EventInfo(
            o.optString("id"), o.optString("title"), if (isRussian()) o.optString("subtitle") else o.optString("subtitleEn", o.optString("subtitle")),
            o.optString("place"), o.optString("lockAt"), o.optString("ceremonyAt"),
            o.optBoolean("locked"), o.optInt("participants"),
            (o.optJSONArray("categories") ?: JSONArray()).objects().map { c ->
                EventCategory(
                    c.optString("id"), c.optString("name"), c.optString("nameEn"), c.optInt("points"), c.optString("kind"),
                    c.str("myPick"), c.str("winner"),
                    (c.optJSONArray("nominees") ?: JSONArray()).objects().map { n ->
                        EventNominee(n.optString("id"), n.optString("name"), n.str("studio"), n.intOrNull("gameId"), n.intOrNull("picks"),
                            n.optString("nameEn", n.optString("name")))
                    },
                )
            },
            EventScore(me.optInt("predicted"), me.optInt("total"), me.optInt("points"), me.optInt("guessed"), me.optInt("decided"), me.intOrNull("accuracy")),
            (o.optJSONArray("achievements") ?: JSONArray()).objects().map { parseEventAch(it) },
            o.optString("series", "awards"), o.optBoolean("dateConfirmed", true),
        )
    }

    suspend fun setEventSchedule(id: String, lockAtIso: String) = io {
        call("PUT", "/v1/events/$id/schedule", JSONObject().put("lockAt", lockAtIso)); Unit
    }

    private fun parseQuestSummary(o: JSONObject): QuestSummary {
        val colors = (o.optJSONArray("colors") ?: JSONArray()).let { a ->
            (0 until a.length()).mapNotNull { i -> runCatching { 0xFF000000L or a.optString(i).removePrefix("#").toLong(16) }.getOrNull() }
        }.ifEmpty { listOf(0xFF4F7CFFL, 0xFFB98BFFL) }
        return QuestSummary(
            o.optString("id"), o.optString("kind"), o.optString("type"), o.optString("emoji", "🎉"), colors,
            o.optString("title"), o.optString("titleEn", o.optString("title")), o.optString("subtitle"), o.optString("subtitleEn", o.optString("subtitle")),
            o.str("startsAt"), o.str("endsAt"), o.optString("phase"), o.optBoolean("dateConfirmed", true),
            o.optInt("tasksDone"), o.optInt("tasksTotal"), o.optInt("achievementsGot"), o.intOrNull("achievementsTotal"),
        )
    }

    suspend fun quests(): List<QuestSummary> = io {
        (call("GET", "/v1/quests").optJSONArray("items") ?: JSONArray()).objects().map { parseQuestSummary(it) }
    }

    suspend fun quest(id: String): QuestDetail = io {
        val o = call("GET", "/v1/quests/$id")
        QuestDetail(
            parseQuestSummary(o), o.intOrNull("platformId"), o.optInt("players"),
            (o.optJSONArray("tasks") ?: JSONArray()).objects().map {
                QuestTask(it.optString("id"), it.optString("title"), it.optString("titleEn"), it.optInt("need"), it.optInt("have"), it.optBoolean("done"))
            },
            (o.optJSONArray("achievements") ?: JSONArray()).objects().map { parseEventAch(it) },
            o.optJSONObject("goal")?.let { g ->
                QuestGoal(g.optInt("target"), g.optInt("done"), g.optInt("people"), g.optBoolean("reached"), g.optInt("mine"),
                    (g.optJSONArray("top") ?: JSONArray()).objects().map { x ->
                        QuestGoalRow(x.optInt("rank"), x.optString("userId"), x.optString("name"), x.optInt("avatarVersion"), x.str("badge"), x.optInt("count"), x.optBoolean("me"))
                    }, g.str("what"), g.str("whatEn"), g.str("hint"), g.str("hintEn"))
            },
        )
    }

    suspend fun eventVisit(id: String) = io { call("POST", "/v1/events/$id/visit"); Unit }

    suspend fun predict(id: String, category: String, nominee: String?) = io {
        if (nominee == null) call("DELETE", "/v1/events/$id/predictions/$category")
        else call("PUT", "/v1/events/$id/predictions/$category", JSONObject().put("nomineeId", nominee))
        Unit
    }

    private fun parseBoardRow(x: JSONObject) = EventBoardRow(
        x.optString("userId"), x.optString("name"), x.optInt("avatarVersion"), x.str("badge"), x.optInt("place"), x.optInt("predicted"),
        x.optInt("points"), x.optInt("guessed"), x.optInt("decided"), x.intOrNull("accuracy"), x.optBoolean("me"),
    )

    suspend fun eventBoard(id: String): EventBoard = io {
        val o = call("GET", "/v1/events/$id/leaderboard")
        EventBoard(o.optBoolean("locked"), o.optInt("decided"), o.optInt("total"),
            (o.optJSONArray("items") ?: JSONArray()).objects().map { parseBoardRow(it) }, o.optJSONObject("me")?.let { parseBoardRow(it) })
    }

    suspend fun eventUserPicks(id: String, userId: String): EventUserPicks = io {
        val o = call("GET", "/v1/events/$id/users/$userId")
        val p = o.optJSONObject("picks") ?: JSONObject()
        EventUserPicks(o.optString("userId"), o.optString("name"), o.optInt("avatarVersion"),
            p.keys().asSequence().associateWith { p.optString(it) }, o.optInt("points"), o.optInt("guessed"), o.intOrNull("accuracy"))
    }

    suspend fun setEventResult(id: String, category: String, nominee: String?) = io {
        call("PUT", "/v1/events/$id/results/$category", JSONObject().put("nomineeId", nominee ?: JSONObject.NULL)); Unit
    }

    suspend fun eventAchievements(userId: String = "me"): List<EventAch> = io {
        (call("GET", "/v1/users/$userId/event-achievements").optJSONArray("items") ?: JSONArray()).objects().map { parseEventAch(it) }
    }

    // ---- the Creator's queue of player-added games ----
    suspend fun userGamesQueue(all: Boolean = false): List<UserGameEntry> = io {
        (call("GET", "/v1/admin/user-games" + if (all) "?all=1" else "").optJSONArray("items") ?: JSONArray()).objects().map { x ->
            UserGameEntry(
                parseGames(JSONObject().put("items", JSONArray().put(x.getJSONObject("game")))).first(),
                x.str("addedBy"), x.optString("createdAt"), x.optInt("inLibraries"), x.optBoolean("suspect"),
                (x.optJSONArray("duplicates") ?: JSONArray()).objects().map { d ->
                    DupCandidate(d.optInt("id"), d.optString("name"), d.intOrNull("year"),
                        (d.optJSONArray("platforms") ?: JSONArray()).let { a -> (0 until a.length()).map { a.optString(it) } },
                        d.optString("source"), (d.optJSONArray("why") ?: JSONArray()).let { a -> (0 until a.length()).map { a.optString(it) } })
                },
            )
        }
    }

    suspend fun keepUserGame(id: Int) = io { call("POST", "/v1/admin/user-games/$id/keep"); Unit }

    suspend fun mergeUserGame(id: Int, into: Int) = io { call("POST", "/v1/admin/user-games/$id/merge", JSONObject().put("intoId", into)); Unit }

    suspend fun rejectUserGame(id: Int) = io { call("DELETE", "/v1/admin/games/$id"); Unit }

    suspend fun news(offset: Int = 0, q: String = "", category: String? = null, parts: String? = null): List<NewsItem> = io {
        val qs = StringBuilder("offset=$offset")
        if (q.isNotBlank()) qs.append("&q=").append(java.net.URLEncoder.encode(q.trim(), "UTF-8"))
        if (category != null) qs.append("&category=").append(category)
        if (parts != null) qs.append("&parts=").append(java.net.URLEncoder.encode(parts, "UTF-8"))
        (call("GET", "/v1/news?$qs").optJSONArray("items") ?: JSONArray()).objects().map { parseNews(it) }
    }

    suspend fun postNews(title: String, body: String, imageUrl: String?, category: String = "news", partsTitle: String? = null, part: Int? = null): NewsItem = io {
        val o = JSONObject().put("title", title).put("body", body).put("category", category)
        if (!imageUrl.isNullOrBlank()) o.put("imageUrl", imageUrl)
        if (!partsTitle.isNullOrBlank()) { o.put("partsTitle", partsTitle); part?.let { o.put("part", it) } }
        parseNews(call("POST", "/v1/news", o))
    }

    suspend fun deleteNews(id: Long) = io {
        call("DELETE", "/v1/news/$id")
        Unit
    }

    /** Sets the total hours played for a game (anywhere). Returns seconds. */
    override suspend fun setPlaytimeTotal(gameId: Int, hours: Double): Long = io {
        call("PUT", "/v1/me/playtime/$gameId/total", JSONObject().put("hours", hours)).optLong("seconds")
    }

    suspend fun playtime(): PlaytimeResult = io {
        val o = call("GET", "/v1/me/playtime")
        PlaytimeResult(
            totalSeconds = o.optLong("totalSeconds"),
            items = (o.optJSONArray("items") ?: JSONArray()).objects().map {
                PlaytimeItem(it.optInt("gameId"), it.optLong("seconds"), it.optInt("sessions"), it.optString("lastPlayed"))
            },
        )
    }

    // ---- collection ----
    private fun parseCopy(o: JSONObject) = CollectionCopy(
        id = o.optLong("id"), gameId = o.optInt("gameId"), platform = o.str("platform"), region = o.str("region"),
        hasCart = o.optBoolean("hasCart", true), hasBox = o.optBoolean("hasBox"), hasManual = o.optBoolean("hasManual"),
        sealed = o.optBoolean("sealed"), condition = o.str("condition"),
        price = if (o.isNull("price")) null else o.optDouble("price"), currency = o.str("currency"),
        acquiredOn = o.str("acquiredOn"), note = o.str("note"),
    )

    fun copyToJson(c: CollectionCopy): JSONObject = JSONObject()
        .put("gameId", c.gameId)
        .put("platform", c.platform ?: JSONObject.NULL)
        .put("region", c.region ?: JSONObject.NULL)
        .put("hasCart", c.hasCart).put("hasBox", c.hasBox).put("hasManual", c.hasManual).put("sealed", c.sealed)
        .put("condition", c.condition ?: JSONObject.NULL)
        .put("price", c.price ?: JSONObject.NULL)
        .put("currency", c.currency ?: JSONObject.NULL)
        .put("acquiredOn", c.acquiredOn ?: JSONObject.NULL)
        .put("note", c.note ?: JSONObject.NULL)

    suspend fun collection(): CollectionResult = io {
        val o = call("GET", "/v1/me/collection")
        CollectionResult(
            items = (o.optJSONArray("items") ?: JSONArray()).objects().map { parseCopy(it) },
            copies = o.optInt("copies"), games = o.optInt("games"), complete = o.optInt("complete"),
            totals = (o.optJSONArray("totals") ?: JSONArray()).objects().map {
                MoneyTotal(it.optString("currency"), it.optDouble("sum", 0.0), it.optInt("count"))
            },
        )
    }

    suspend fun gameCopies(gameId: Int): List<CollectionCopy> = io {
        (call("GET", "/v1/games/$gameId/collection").optJSONArray("items") ?: JSONArray()).objects().map { parseCopy(it) }
    }

    suspend fun saveCopy(c: CollectionCopy): CollectionCopy = io {
        parseCopy(if (c.id > 0) call("PUT", "/v1/me/collection/${c.id}", copyToJson(c)) else call("POST", "/v1/me/collection", copyToJson(c)))
    }

    suspend fun deleteCopy(id: Long) = io {
        call("DELETE", "/v1/me/collection/$id")
        Unit
    }

    // ---- Steam ----
    suspend fun steamStatus(): SteamStatus = io {
        val o = call("GET", "/v1/import/steam")
        SteamStatus(o.optBoolean("configured"), o.str("steamId"), o.str("importedAt"))
    }

    suspend fun importSteam(profile: String, playtime: Boolean): SteamImportResult = io {
        val o = call("POST", "/v1/import/steam", JSONObject().put("profile", profile).put("playtime", playtime))
        SteamImportResult(
            o.optInt("owned"), o.optInt("matched"), o.optInt("added"), o.optInt("already"), o.optInt("hours"),
            (o.optJSONArray("unmatched") ?: JSONArray()).strings(),
        )
    }

    // ---- RetroAchievements ----
    private fun parseRa(o: JSONObject): RaState {
        val s = o.optJSONObject("summary")
        return RaState(
            configured = o.optBoolean("configured"),
            linked = o.optBoolean("linked"),
            summary = s?.let { x ->
                RaSummary(
                    user = x.optString("user"), avatar = x.str("avatar"), memberSince = x.str("memberSince"),
                    points = x.optInt("points"), softPoints = x.optInt("softPoints"), truePoints = x.optInt("truePoints"),
                    presence = x.str("presence"), gamesCount = x.optInt("gamesCount"), beaten = x.optInt("beaten"),
                    mastered = x.optInt("mastered"),
                    games = (x.optJSONArray("games") ?: JSONArray()).objects().map {
                        RaGame(
                            it.optInt("raId"), it.optString("title"), it.optString("console"), it.str("icon"),
                            it.optInt("total"), it.optInt("earned"), it.optInt("earnedHardcore"), it.str("award"),
                        )
                    },
                    recent = (x.optJSONArray("recent") ?: JSONArray()).objects().map {
                        RaAch(
                            it.optInt("id"), it.optString("title"), it.optString("description"), it.optInt("points"),
                            it.optBoolean("hardcore"), it.str("badge"), it.optString("game"), it.optString("console"), it.optString("at"),
                        )
                    },
                    stale = x.optBoolean("stale"),
                    byConsole = (x.optJSONArray("byConsole") ?: JSONArray()).objects().map {
                        RaConsole(it.optString("console"), it.optInt("games"), it.optInt("beaten"), it.optInt("mastered"), it.optInt("earned"), it.optInt("total"))
                    },
                    achievementsEarned = x.optInt("achievementsEarned"),
                )
            },
        )
    }

    suspend fun raGame(raId: Int, userId: String? = null): RaGameDetail = io {
        val o = call("GET", (if (userId == null) "/v1/me" else "/v1/users/$userId") + "/ra/games/$raId")
        RaGameDetail(
            o.optInt("raId"), o.optString("title"), o.optString("console"), o.str("icon"), o.str("released"), o.str("developer"), o.str("genre"),
            o.optInt("players"), o.optInt("total"), o.optInt("earned"), o.optInt("earnedHardcore"), o.optInt("points"), o.optInt("pointsEarned"), o.str("award"),
            (o.optJSONArray("achievements") ?: JSONArray()).objects().map {
                RaGameAch(
                    it.optInt("id"), it.optString("title"), it.optString("description"), it.optInt("points"), it.optInt("truePoints"), it.str("badge"),
                    it.optBoolean("earned"), it.optBoolean("hardcore"), it.str("at"), if (it.isNull("rarity")) null else it.optDouble("rarity"),
                )
            },
        )
    }

    suspend fun diary(year: Int?, userId: String? = null): Diary = io {
        val o = call("GET", (if (userId == null) "/v1/me" else "/v1/users/$userId") + "/diary?year=" + (year?.toString() ?: "all"))
        fun stats(k: String) = (o.optJSONArray(k) ?: JSONArray()).objects().map {
            DiaryStat(it.intOrNull("id"), it.optString("name"), it.optInt("count"), if (it.isNull("avgRating")) null else it.optDouble("avgRating"), it.intOrNull("gameId"))
        }
        Diary(
            o.intOrNull("year"), o.optInt("total"), if (o.isNull("avgRating")) null else o.optDouble("avgRating"), o.optLong("seconds"),
            stats("byGenre"), stats("bySeries"), stats("byPlatform"),
            (o.optJSONArray("entries") ?: JSONArray()).objects().map {
                DiaryEntry(
                    it.optInt("id"), it.str("name"), it.intOrNull("rating"), it.str("note"), it.str("completedAt"), it.str("platform"),
                    it.intOrNull("releaseYear"), it.optLong("seconds"), it.str("cover"),
                    (it.optJSONArray("genres") ?: JSONArray()).let { a -> (0 until a.length()).map { i -> a.optString(i) } },
                )
            },
        )
    }

    suspend fun ra(refresh: Boolean = false): RaState = io { parseRa(call("GET", "/v1/me/ra" + if (refresh) "?refresh=true" else "")) }

    suspend fun userRa(id: String): RaState = io { parseRa(call("GET", "/v1/users/$id/ra")) }

    suspend fun linkRa(username: String): RaState = io { parseRa(call("PUT", "/v1/me/ra", JSONObject().put("username", username))) }

    suspend fun unlinkRa() = io {
        call("DELETE", "/v1/me/ra")
        Unit
    }

    suspend fun importRa(): RaImportResult = io {
        val o = call("POST", "/v1/me/ra/import")
        RaImportResult(o.optInt("added"), o.optInt("updated"), (o.optJSONArray("unmatched") ?: JSONArray()).strings())
    }

    // ---- Svaga Emulator per game ----
    private fun parseEmu(o: JSONObject): EmulatorInfo {
        val d = o.optJSONObject("download")
        return EmulatorInfo(o.optBoolean("enabled"), d?.str("url"), d?.str("name"))
    }

    suspend fun emulatorInfo(gameId: Int): EmulatorInfo = io { parseEmu(call("GET", "/v1/games/$gameId/emulator")) }

    suspend fun setEmulator(gameId: Int, enabled: Boolean, romUrl: String, romName: String): EmulatorInfo = io {
        parseEmu(call("PUT", "/v1/admin/games/$gameId/emulator", JSONObject().put("enabled", enabled).put("romUrl", romUrl).put("romName", romName)))
    }

    /** A separate session for Svaga Emulator (it signs in through this app). */
    suspend fun handoff(): JSONObject = io { call("POST", "/v1/auth/handoff") }

    // ---- leaderboards, recommendations, seasonal challenges ----
    suspend fun leaderboard(metric: String, friends: Boolean): Leaderboard = io {
        val o = call("GET", "/v1/leaderboard?metric=$metric&scope=" + if (friends) "friends" else "all")
        fun row(x: JSONObject) = LeaderRow(x.optInt("rank"), x.optString("userId"), x.optString("name"), x.optInt("avatarVersion"), x.optInt("level", 1), x.optLong("value"), x.optBoolean("me"), x.str("badge"))
        Leaderboard((o.optJSONArray("items") ?: JSONArray()).objects().map { row(it) }, o.optJSONObject("me")?.let { row(it) })
    }

    suspend fun releaseFollows(): Set<Int> = io {
        val a = call("GET", "/v1/me/release-follows").optJSONArray("ids") ?: JSONArray()
        (0 until a.length()).map { a.optInt(it) }.toSet()
    }

    suspend fun setReleaseFollow(gameId: Int, on: Boolean) = io {
        call(if (on) "PUT" else "DELETE", "/v1/me/release-follows/$gameId")
        Unit
    }

    suspend fun recommendations(): List<Game> = io { parseGames(call("GET", "/v1/me/recommendations")) }

    suspend fun seasonChallenges(): List<SeasonChallenge> = io {
        (call("GET", "/v1/challenges/season").optJSONArray("items") ?: JSONArray()).objects().map {
            val colors = (it.optJSONArray("colors") ?: JSONArray()).strings().mapNotNull { c -> parseHexColor(c) }
            DynAch.put(it.optString("code"), it.optString("title"), it.str("description"), it.str("emoji"), colors)
            SeasonChallenge(it.optInt("id"), it.optString("code"), it.optString("title"), it.str("description"), it.optString("emoji", "🎮"),
                colors, it.optInt("progress"), it.optInt("goal", 1), it.str("endsAt"), it.optInt("sp"))
        }
    }

    private fun parseAdminChallenge(o: JSONObject) = AdminChallenge(
        o.optInt("id"), o.optString("kind"), o.optString("title"), o.str("description"), o.optString("emoji", "🎮"), o.optString("metric"),
        o.str("pattern"), (o.optJSONArray("gameIds") ?: JSONArray()).ints(), (o.optJSONArray("goals") ?: JSONArray()).ints(),
        o.optInt("sp", 100), o.str("endsAt"), o.optBoolean("active", true), o.optBoolean("builtin"),
    )

    suspend fun adminChallenges(): List<AdminChallenge> = io {
        (call("GET", "/v1/admin/challenges").optJSONArray("items") ?: JSONArray()).objects().map { parseAdminChallenge(it) }
    }

    suspend fun saveChallenge(id: Int?, body: JSONObject): AdminChallenge = io {
        parseAdminChallenge(if (id == null) call("POST", "/v1/admin/challenges", body) else call("PUT", "/v1/admin/challenges/$id", body))
    }

    suspend fun deleteChallenge(id: Int) = io {
        call("DELETE", "/v1/admin/challenges/$id")
        Unit
    }

    // ---- 1.7: on this day, daily quiz, game lists ----
    suspend fun onThisDay(): OnThisDay = io {
        val o = call("GET", "/v1/onthisday")
        OnThisDay(
            (o.optJSONArray("items") ?: JSONArray()).objects().map {
                AnnivGame(parseGame(it), it.optInt("yearsAgo"), it.optBoolean("inLibrary"))
            },
            (o.optJSONArray("platforms") ?: JSONArray()).objects().map {
                AnnivConsole(it.optString("name"), it.optString("region"), it.optInt("year"), it.optInt("yearsAgo"),
                    if (it.has("platformId") && !it.isNull("platformId")) it.optInt("platformId") else null, it.str("logo"))
            },
        )
    }

    private fun parseQuiz(o: JSONObject): QuizState {
        val h = o.optJSONObject("hints") ?: JSONObject()
        val f = o.optJSONObject("focus") ?: JSONObject()
        return QuizState(
            o.optString("day"), o.optString("image"), f.optDouble("x", 0.5).toFloat(), f.optDouble("y", 0.5).toFloat(),
            o.optInt("maxAttempts", 5), o.optInt("attempts"), o.optBoolean("finished"), o.optBoolean("solved"), o.optInt("points"),
            (o.optJSONArray("guesses") ?: JSONArray()).objects().map { QuizGuess(it.optInt("gameId"), it.optString("name")) },
            if (h.has("year") && !h.isNull("year")) h.optInt("year") else null, h.str("platform"), h.str("genre"), h.str("developer"),
            o.optJSONObject("answer")?.let { parseGame(it) }, o.optInt("streak"), o.optInt("playedToday"), o.optInt("solvedToday"),
        )
    }

    suspend fun quizToday(): QuizState = io { parseQuiz(call("GET", "/v1/quiz/today")) }
    suspend fun quizGuess(gameId: Int): QuizState = io { parseQuiz(call("POST", "/v1/quiz/today/guess", JSONObject().put("gameId", gameId))) }
    suspend fun quizBoard(week: Boolean): Leaderboard = io {
        val o = call("GET", "/v1/quiz/leaderboard?period=" + if (week) "week" else "all")
        fun row(x: JSONObject) = LeaderRow(x.optInt("rank"), x.optString("userId"), x.optString("name"), x.optInt("avatarVersion"), x.optInt("level", 1), x.optLong("value"), x.optBoolean("me"), x.str("badge"))
        Leaderboard((o.optJSONArray("items") ?: JSONArray()).objects().map { row(it) }, o.optJSONObject("me")?.let { row(it) })
    }

    private fun parseList(o: JSONObject): GameList {
        val owner = o.optJSONObject("owner") ?: JSONObject()
        return GameList(
            o.optLong("id"), o.optString("title"), o.str("description"), o.optBoolean("public", true), o.optInt("count"), o.optInt("likes"),
            o.optBoolean("liked"), (o.optJSONArray("preview") ?: JSONArray()).ints(), o.optBoolean("mine"),
            owner.optString("id"), owner.optString("name"), owner.optInt("avatarVersion"), o.optBoolean("hasGame"),
        )
    }
    private fun lists(o: JSONObject) = (o.optJSONArray("items") ?: JSONArray()).objects().map { parseList(it) }

    suspend fun popularLists(offset: Int = 0): List<GameList> = io { lists(call("GET", "/v1/lists/popular?offset=$offset")) }
    suspend fun myLists(gameId: Int? = null): List<GameList> = io { lists(call("GET", "/v1/me/lists" + (gameId?.let { "?gameId=$it" } ?: ""))) }
    suspend fun userLists(userId: String): List<GameList> = io { lists(call("GET", "/v1/users/$userId/lists")) }
    suspend fun gameList(id: Long): ListDetail = io {
        val o = call("GET", "/v1/lists/$id")
        ListDetail(parseList(o), (o.optJSONArray("items") ?: JSONArray()).objects().map { ListEntry(it.optInt("gameId"), it.str("note")) })
    }
    suspend fun createList(title: String, description: String?, public: Boolean, gameId: Int?): Long = io {
        val b = JSONObject().put("title", title).put("public", public)
        description?.let { b.put("description", it) }
        gameId?.let { b.put("gameId", it) }
        call("POST", "/v1/lists", b).optLong("id")
    }
    suspend fun updateList(id: Long, title: String, description: String?, public: Boolean) = io {
        call("PUT", "/v1/lists/$id", JSONObject().put("title", title).put("description", description ?: "").put("public", public)); Unit
    }
    suspend fun deleteList(id: Long) = io { call("DELETE", "/v1/lists/$id"); Unit }
    suspend fun addToList(id: Long, gameId: Int, note: String? = null) = io {
        call("PUT", "/v1/lists/$id/items/$gameId", if (note == null) JSONObject() else JSONObject().put("note", note)); Unit
    }
    suspend fun removeFromList(id: Long, gameId: Int) = io { call("DELETE", "/v1/lists/$id/items/$gameId"); Unit }
    suspend fun reorderList(id: Long, gameIds: List<Int>) = io { call("PUT", "/v1/lists/$id/order", JSONObject().put("gameIds", JSONArray(gameIds))); Unit }
    suspend fun likeList(id: Long): Pair<Boolean, Int> = io {
        val o = call("POST", "/v1/lists/$id/like")
        o.optBoolean("liked") to o.optInt("likes")
    }
}

/** Games the server found when it refused to add a duplicate. */
fun ApiException.duplicateMatches(): List<Game> =
    (body.optJSONArray("matches") ?: JSONArray()).let { arr -> (0 until arr.length()).map { parseGame(arr.getJSONObject(it)) } }


/** Which screens are opened: once per screen per app start, sent without the account. Totals only, for the creator. */
object Sections {
    private val seen = java.util.Collections.synchronizedSet(mutableSetOf<String>())
    private val queue = java.util.Collections.synchronizedList(mutableListOf<String>())
    private val client by lazy { okhttp3.OkHttpClient() }
    private val re = Regex("^[a-z][a-z0-9_]{1,30}$")
    @Volatile private var started = false

    fun opened(name: String) {
        val n = name.lowercase()
        if (!re.matches(n) || !seen.add(n)) return
        queue.add(n)
        if (!started) {
            started = true
            Thread {
                while (true) {
                    Thread.sleep(30_000)
                    flush()
                }
            }.apply { isDaemon = true }.start()
        }
    }

    private fun flush() {
        val list = synchronized(queue) { queue.toList().also { queue.clear() } }
        if (list.isEmpty()) return
        runCatching {
            val body = org.json.JSONObject().put("sections", org.json.JSONArray(list)).toString()
                .toRequestBody("application/json".toMediaType())
            client.newCall(okhttp3.Request.Builder().url("$BASE_URL/v1/pulse/views").post(body)
                .header("X-Client", "svaga-archive-android/${BuildConfig.VERSION_NAME}").build()).execute().close()
        }
    }
}
