package com.svaga.archive

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.glance.appwidget.updateAll
import java.util.concurrent.TimeUnit

/**
 * Push notifications without Google services (works in GitHub, RuStore and GetApps builds alike): every 30 minutes
 * WorkManager asks the server for new notifications and shows them as system notifications.
 */
object Push {
    private const val CHANNEL = "svaga_main"
    private const val WORK = "svaga_push"
    private fun prefs(ctx: Context) = ctx.getSharedPreferences("svaga_push", Context.MODE_PRIVATE)

    fun enabled(ctx: Context) = prefs(ctx).getBoolean("enabled", true)

    // ---------- which notifications, and quiet hours ----------
    /** Categories the player can switch off; each notification kind belongs to one. */
    val CATEGORIES = listOf("messages", "friends", "releases", "achievements", "season", "likes", "news", "reminders")

    fun categoryOf(kind: String): String = when (kind) {
        "message" -> "messages"
        "friend_request", "friend_accepted", "invite_joined" -> "friends"
        "release", "release_soon" -> "releases"
        "achievement", "level_up" -> "achievements"
        "season_level", "season_start", "bingo_line", "bingo_full", "season_bonus" -> "season"
        "monthly_drop", "quest_start", "holiday" -> "news"
        "event_achievement" -> "achievements"
        "comment_like", "list_like" -> "likes"
        "news" -> "news"
        else -> "reminders" // anniversary, comeback
    }

    fun categoryOn(ctx: Context, cat: String) = prefs(ctx).getBoolean("cat_$cat", true)
    fun setCategory(ctx: Context, cat: String, on: Boolean) = prefs(ctx).edit().putBoolean("cat_$cat", on).apply()

    fun quietOn(ctx: Context) = prefs(ctx).getBoolean("quiet", false)
    fun quietFrom(ctx: Context) = prefs(ctx).getInt("quiet_from", 23)
    fun quietTo(ctx: Context) = prefs(ctx).getInt("quiet_to", 8)
    fun setQuiet(ctx: Context, on: Boolean, from: Int, to: Int) =
        prefs(ctx).edit().putBoolean("quiet", on).putInt("quiet_from", from).putInt("quiet_to", to).apply()

    /** Inside quiet hours (they may cross midnight, 23 → 8). */
    fun isQuiet(ctx: Context, hour: Int = java.time.LocalTime.now().hour): Boolean {
        if (!quietOn(ctx)) return false
        val a = quietFrom(ctx)
        val b = quietTo(ctx)
        return if (a == b) false else if (a < b) hour in a until b else hour >= a || hour < b
    }

    fun setEnabled(ctx: Context, on: Boolean) {
        prefs(ctx).edit().putBoolean("enabled", on).apply()
        schedule(ctx)
    }

    fun schedule(ctx: Context) {
        val wm = WorkManager.getInstance(ctx)
        if (!enabled(ctx)) {
            wm.cancelUniqueWork(WORK)
            return
        }
        val req = PeriodicWorkRequestBuilder<PushWorker>(30, TimeUnit.MINUTES)
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
            .build()
        wm.enqueueUniquePeriodicWork(WORK, ExistingPeriodicWorkPolicy.KEEP, req)
    }

    fun canPost(ctx: Context): Boolean =
        Build.VERSION.SDK_INT < 33 || ContextCompat.checkSelfPermission(ctx, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED

    private fun channel(ctx: Context) {
        if (Build.VERSION.SDK_INT >= 26) {
            val nm = ctx.getSystemService(NotificationManager::class.java)
            if (nm.getNotificationChannel(CHANNEL) == null) {
                nm.createNotificationChannel(NotificationChannel(CHANNEL, ctx.getString(R.string.push_channel), NotificationManager.IMPORTANCE_DEFAULT))
            }
        }
    }

    private fun text(ctx: Context, n: NotificationItem): String? {
        val p = n.payload
        val name = p.optString("name")
        return when (n.kind) {
            "achievement" -> ctx.getString(R.string.push_achievement, p.optString("title").ifBlank { DynAch.map[p.optString("code")]?.title ?: ctx.getString(R.string.push_new_achievement) }, p.optInt("sp"))
            "level_up" -> ctx.getString(R.string.push_level, p.optInt("level", 1))
            "friend_request" -> ctx.getString(R.string.n_friend_request, name)
            "friend_accepted" -> ctx.getString(R.string.n_friend_accepted, name)
            "invite_joined" -> ctx.getString(R.string.n_invite_joined, name)
            "season_bonus" -> ctx.getString(R.string.n_season_bonus, p.optInt("sp"))
            "holiday" -> p.optString(if (java.util.Locale.getDefault().language == "ru") "text" else "textEn").ifBlank { p.optString("text") }
            "monthly_drop" -> ctx.getString(R.string.n_monthly_drop, p.optString(if (java.util.Locale.getDefault().language == "ru") "name" else "nameEn"), p.optInt("from"), p.optInt("to"))
            "event_achievement" -> ctx.getString(R.string.n_event_achievement, p.optString("emoji"), p.optString(if (java.util.Locale.getDefault().language == "ru") "title" else "titleEn").ifBlank { p.optString("title") })
            "quest_start" -> ctx.getString(R.string.n_quest_start, p.optString("emoji"), p.optString(if (java.util.Locale.getDefault().language == "ru") "title" else "titleEn").ifBlank { p.optString("title") })
            "comment_like" -> ctx.getString(R.string.n_comment_like, name)
            "release" -> ctx.getString(R.string.n_release, name)
            "release_soon" -> ctx.getString(R.string.n_release_soon, name)
            "message" -> ctx.getString(R.string.n_message, name, p.optString("text"))
            "news" -> ctx.getString(R.string.n_news, p.optString("title"))
            "anniversary" -> ctx.getString(R.string.n_anniversary, name, ctx.resources.getQuantityString(R.plurals.years_count, p.optInt("years"), p.optInt("years")))
            "list_like" -> ctx.getString(R.string.n_list_like, name, p.optString("title"))
            "comeback" -> ctx.getString(R.string.n_comeback, name, p.optInt("days"))
            "bingo_line" -> ctx.getString(R.string.n_bingo_line, p.optInt("lines"), p.optInt("total", 12))
            "bingo_full" -> ctx.getString(R.string.n_bingo_full)
            "season_level" -> ctx.getString(R.string.n_season_level, p.optInt("level"))
            "season_start" -> ctx.getString(R.string.n_season_start)
            else -> null
        }
    }

    /** Shows notifications newer than the last one shown; the first run only remembers where we are. */
    suspend fun check(ctx: Context) {
        if (!enabled(ctx)) return
        val store = TokenStore(ctx)
        if (store.access == null) return
        // quiet hours: nothing is shown now, the notifications wait and come after (the newest five)
        if (isQuiet(ctx)) return
        val items = runCatching { ApiClient(store).notifications(0).items }.getOrNull() ?: return
        val key = "last_" + store.userId
        val last = prefs(ctx).getLong(key, -1L)
        val maxId = items.maxOfOrNull { it.id } ?: 0L
        prefs(ctx).edit().putLong(key, maxOf(maxId, last)).apply()
        if (last < 0 || !canPost(ctx)) return
        channel(ctx)
        val open = PendingIntent.getActivity(
            ctx, 0, Intent(ctx, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        items.filter { it.id > last && !it.read && categoryOn(ctx, categoryOf(it.kind)) }.sortedBy { it.id }.takeLast(5).forEach { n ->
            val body = text(ctx, n) ?: return@forEach
            // a notification about a game opens that game's page, a message opens the chat
            val gameId = n.payload.optInt("gameId", 0)
            val chatWith = if (n.kind == "message") n.payload.optString("userId") else ""
            val tap = if (chatWith.isNotEmpty()) PendingIntent.getActivity(
                ctx, n.id.toInt(),
                Intent(ctx, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                    .putExtra(EXTRA_OPEN_CHAT, chatWith),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            ) else if (gameId > 0) PendingIntent.getActivity(
                ctx, n.id.toInt(),
                Intent(ctx, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                    .putExtra(EXTRA_OPEN_GAME, gameId),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            ) else open
            val notif = NotificationCompat.Builder(ctx, CHANNEL)
                .setSmallIcon(R.drawable.ic_launcher_monochrome)
                .setContentTitle("Svaga Archive")
                .setContentText(body)
                .setStyle(NotificationCompat.BigTextStyle().bigText(body))
                .setContentIntent(tap)
                .setAutoCancel(true)
                .build()
            try {
                NotificationManagerCompat.from(ctx).notify(n.id.toInt(), notif)
            } catch (e: SecurityException) {
                return
            }
        }
    }
}

class PushWorker(ctx: Context, params: WorkerParameters) : CoroutineWorker(ctx, params) {
    override suspend fun doWork(): Result {
        Push.check(applicationContext)
        // the widget counts days (season, next release): keep it current even when the app is closed
        runCatching { com.svaga.archive.widget.NowPlayingWidget().updateAll(applicationContext) }
        return Result.success()
    }
}
