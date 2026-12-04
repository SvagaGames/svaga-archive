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
const val BASE_URL = "https://45-151-106-142.sslip.io:8443"
const val APP_VERSION = "1.0.1"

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
)

data class Platform(val id: Int, val name: String, val short: String, val logo: String?, val games: Int?)
data class Profile(val id: String, val email: String, val displayName: String, val avatarVersion: Int, val role: String, val sp: Int, val level: Int)
data class AchTier(val tier: Int, val goal: Int, val sp: Int, val unlockedAt: String?)
data class AchItem(
    val code: String, val category: String, val secret: Boolean, val hidden: Boolean, val tier: Int, val tiers: List<AchTier>,
    val progress: Int, val goal: Int, val maxed: Boolean, val unlockedAt: String?, val rarity: Double,
    val title: String?, val description: String?, val emoji: String?,
)
data class Achievements(val sp: Int, val level: Int, val levelFrom: Int, val levelTo: Int, val stats: Map<String, Int>, val items: List<AchItem>)
data class Page(val items: List<Game>, val nextOffset: Int, val hasMore: Boolean)
data class DeviceCode(val code: String, val pollToken: String, val expiresIn: Int, val interval: Int)

private fun JSONObject.str(k: String): String? = if (isNull(k)) null else optString(k)
private fun JSONObject.intOrNull(k: String): Int? = if (isNull(k)) null else optInt(k)
private fun JSONArray?.strings(): List<String> = if (this == null) emptyList() else List(length()) { optString(it) }
private fun JSONArray?.ints(): List<Int> = if (this == null) emptyList() else List(length()) { optInt(it) }
private fun JSONArray?.objects(): List<JSONObject> = if (this == null) emptyList() else List(length()) { getJSONObject(it) }

fun parseGame(o: JSONObject) = Game(
    o.getInt("id"), o.optString("name"), o.str("summary"), o.str("releaseDate"), o.intOrNull("rating"), o.str("cover"),
    o.optJSONArray("genres").strings(), o.optJSONArray("platforms").strings(), o.optJSONArray("screenshots").strings(),
    o.optJSONArray("developers").strings(), o.optJSONArray("platformIds").ints(),
)

private fun parseLib(o: JSONObject) = LibraryItem(
    o.getInt("gameId"), o.str("status"), o.intOrNull("rating"), o.str("note"), o.optBoolean("favorite", false), o.str("updatedAt") ?: "",
)

fun avatarUrl(userId: String, version: Int) = "$BASE_URL/v1/users/$userId/avatar?v=$version"

/** Where the app keeps its files: %APPDATA%\SvagaArchive on Windows. */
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
object Store {
    private val file get() = File(AppDirs.root, "session.json")
    private var data: JSONObject = runCatching { JSONObject(file.readText()) }.getOrDefault(JSONObject())

    @Synchronized
    private fun save() = runCatching { file.writeText(data.toString()) }

    var access: String?
        get() = data.str("access")
        set(v) { data.put("access", v ?: JSONObject.NULL); save() }
    var refresh: String?
        get() = data.str("refresh")
        set(v) { data.put("refresh", v ?: JSONObject.NULL); save() }
    var userId: String
        get() = data.optString("userId")
        set(v) { data.put("userId", v); save() }
    var lang: String
        get() = data.optString("lang", "ru")
        set(v) { data.put("lang", v); save() }

    fun clearSession() {
        listOf("access", "refresh", "userId").forEach { data.remove(it) }
        save()
    }
}

class Api {
    private val http: HttpClient = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(15)).followRedirects(HttpClient.Redirect.NORMAL).build()
    private val refreshLock = Any()

    /** Called when the server definitively rejected the session (sign-in needed again). */
    var onSignedOut: () -> Unit = {}

    private fun execute(method: String, path: String, body: JSONObject?, auth: Boolean): JSONObject {
        val b = HttpRequest.newBuilder(URI.create(BASE_URL + path)).timeout(Duration.ofSeconds(30))
            .header("Accept", "application/json").header("X-Client", "svaga-archive-desktop/$APP_VERSION")
            .header("Accept-Language", Store.lang)
        if (auth) Store.access?.let { b.header("Authorization", "Bearer $it") }
        val pub = if (body != null) HttpRequest.BodyPublishers.ofString(body.toString()) else HttpRequest.BodyPublishers.noBody()
        if (body != null) b.header("Content-Type", "application/json")
        b.method(method, pub)
        val resp = try {
            http.send(b.build(), HttpResponse.BodyHandlers.ofString())
        } catch (e: java.io.IOException) {
            throw ApiException("network", 0)
        }
        val text = resp.body().orEmpty()
        val obj = runCatching { JSONObject(text.ifBlank { "{}" }) }.getOrDefault(JSONObject())
        if (resp.statusCode() !in 200..299) throw ApiException(obj.optString("error", "http_${resp.statusCode()}"), resp.statusCode())
        return obj
    }

    private fun refreshTokens(used: String?): Boolean = synchronized(refreshLock) {
        val cur = Store.access
        if (cur != null && cur != used) return true
        val rt = Store.refresh ?: return false
        try {
            val o = execute("POST", "/v1/auth/refresh", JSONObject().put("refreshToken", rt), false)
            Store.access = o.getString("accessToken")
            Store.refresh = o.getString("refreshToken")
            true
        } catch (e: ApiException) {
            if (e.http == 401 || e.http == 403) false else throw e
        }
    }

    private fun call(method: String, path: String, body: JSONObject? = null): JSONObject {
        val used = Store.access
        try {
            return execute(method, path, body, true)
        } catch (e: ApiException) {
            if (e.http == 401) {
                if (refreshTokens(used)) return execute(method, path, body, true)
                Store.clearSession()
                onSignedOut()
            } else if (e.http == 403 && e.code == "banned") {
                Store.clearSession()
                onSignedOut()
            }
            throw e
        }
    }

    private suspend fun <T> io(block: () -> T): T = withContext(Dispatchers.IO) { block() }
    private fun enc(s: String) = URLEncoder.encode(s, "UTF-8")

    private fun saveSession(o: JSONObject) {
        Store.access = o.getString("accessToken")
        Store.refresh = o.getString("refreshToken")
        Store.userId = o.getJSONObject("user").optString("id")
    }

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

    /** "pending", "expired" or "ok" (the session is saved). */
    suspend fun devicePoll(token: String): String = io {
        val o = execute("POST", "/v1/auth/device/poll", JSONObject().put("pollToken", token), false)
        val st = o.optString("status")
        if (st == "ok") saveSession(o)
        st
    }

    suspend fun logout() = io {
        runCatching { Store.refresh?.let { execute("POST", "/v1/auth/logout", JSONObject().put("refreshToken", it), false) } }
        Store.clearSession()
    }

    // ---- profile ----
    suspend fun me(): Profile = io {
        val o = call("GET", "/v1/me")
        Profile(o.optString("id"), o.optString("email"), o.str("displayName") ?: "", o.optInt("avatarVersion"), o.optString("role", "user"),
            o.optInt("sp"), o.optInt("level", 1))
    }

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

    suspend fun similar(id: Int): List<Game> = io {
        runCatching { call("GET", "/v1/catalog/games/$id/similar").optJSONArray("similar").objects().map { parseGame(it) } }.getOrDefault(emptyList())
    }

    suspend fun gamesByIds(ids: List<Int>): List<Game> = io {
        ids.chunked(50).flatMap { part -> call("GET", "/v1/catalog/games?ids=" + part.joinToString(",")).optJSONArray("items").objects().map { parseGame(it) } }
    }

    suspend fun platforms(): List<Platform> = io {
        call("GET", "/v1/catalog/platforms").optJSONArray("items").objects().map {
            Platform(it.getInt("id"), it.optString("name"), it.optString("short"), it.str("logo"), it.intOrNull("games"))
        }
    }

    // ---- library ----
    suspend fun library(): List<LibraryItem> = io { call("GET", "/v1/library").optJSONArray("items").objects().map { parseLib(it) } }

    suspend fun updateLibrary(gameId: Int, fields: JSONObject): LibraryItem = io {
        val o = call("PUT", "/v1/library/$gameId", fields)
        LibraryItem(gameId, o.str("status"), o.intOrNull("rating"), o.str("note"), o.optBoolean("favorite"), java.time.Instant.now().toString())
    }

    suspend fun removeFromLibrary(gameId: Int) = io { call("DELETE", "/v1/library/$gameId"); Unit }

    suspend fun playtime(): Map<Int, Long> = io {
        call("GET", "/v1/me/playtime").optJSONArray("items").objects().associate { it.optInt("gameId") to it.optLong("seconds") }
    }

    suspend fun setPlaytimeTotal(gameId: Int, hours: Double): Long = io {
        call("PUT", "/v1/me/playtime/$gameId/total", JSONObject().put("hours", hours)).optLong("seconds")
    }
}
