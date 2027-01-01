package com.svaga.archive

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import kotlinx.coroutines.delay

/** Intent extra: stop the running play session (the "Stop" button in the notification). */
const val EXTRA_STOP_SESSION = "svaga_stop_session"

data class PlaySession(val gameId: Int, val name: String, val startedAt: Long)

/**
 * "Start playing": the start time is kept on the phone, so the session survives closing the app
 * or restarting the phone; a quiet notification shows a running stopwatch with a Stop button.
 */
object SessionTimer {
    private const val CHANNEL = "svaga_session"
    private const val NOTIF_ID = 4242
    /** Longer than this is surely a forgotten timer: the player is asked to check the time. */
    const val MAX_SECONDS = 12 * 3600L

    private fun prefs(ctx: Context): android.content.SharedPreferences {
        val store = TokenStore(ctx)
        val id = store.userId.takeIf { store.access != null }.orEmpty()
        val p = ctx.getSharedPreferences("svaga_play_timer_" + accountCacheSuffix(id), Context.MODE_PRIVATE)
        val legacy = ctx.getSharedPreferences("svaga_session", Context.MODE_PRIVATE)
        if (id.isNotBlank() && legacy.getInt("game", 0) > 0 && legacy.getLong("at", 0) > 0) {
            if (!p.contains("game") && !p.edit().putInt("game", legacy.getInt("game", 0))
                    .putLong("at", legacy.getLong("at", 0)).putString("name", legacy.getString("name", "")).commit()) return p
            legacy.edit().remove("game").remove("at").remove("name").apply()
        }
        return p
    }
    fun hide(ctx: Context) { NotificationManagerCompat.from(ctx).cancel(NOTIF_ID) }

    fun current(ctx: Context): PlaySession? {
        val p = prefs(ctx)
        val id = p.getInt("game", 0)
        val at = p.getLong("at", 0)
        return if (id > 0 && at > 0) PlaySession(id, p.getString("name", "") ?: "", at) else null
    }

    fun start(ctx: Context, gameId: Int, name: String): PlaySession {
        val s = PlaySession(gameId, name, System.currentTimeMillis())
        prefs(ctx).edit().putInt("game", gameId).putString("name", name).putLong("at", s.startedAt).apply()
        show(ctx, s)
        return s
    }

    /** Ends the session: how many seconds were played. */
    fun stop(ctx: Context): Pair<PlaySession, Long>? {
        val s = current(ctx) ?: return null
        prefs(ctx).edit().clear().apply()
        NotificationManagerCompat.from(ctx).cancel(NOTIF_ID)
        return s to ((System.currentTimeMillis() - s.startedAt) / 1000).coerceAtLeast(0)
    }

    fun cancel(ctx: Context) {
        prefs(ctx).edit().clear().apply()
        NotificationManagerCompat.from(ctx).cancel(NOTIF_ID)
    }

    private fun show(ctx: Context, s: PlaySession) {
        if (!Push.canPost(ctx)) return
        if (Build.VERSION.SDK_INT >= 26) {
            val nm = ctx.getSystemService(NotificationManager::class.java)
            if (nm.getNotificationChannel(CHANNEL) == null) {
                nm.createNotificationChannel(NotificationChannel(CHANNEL, ctx.getString(R.string.session_channel), NotificationManager.IMPORTANCE_LOW))
            }
        }
        val open = PendingIntent.getActivity(
            ctx, 7001, Intent(ctx, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                .putExtra(EXTRA_OPEN_GAME, s.gameId),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val stop = PendingIntent.getActivity(
            ctx, 7002, Intent(ctx, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                .putExtra(EXTRA_STOP_SESSION, true),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val n = NotificationCompat.Builder(ctx, CHANNEL)
            .setSmallIcon(R.drawable.ic_launcher_monochrome)
            .setContentTitle(ctx.getString(R.string.session_playing, s.name))
            .setContentText(ctx.getString(R.string.session_notif_text))
            .setWhen(s.startedAt)
            .setUsesChronometer(true)
            .setShowWhen(true)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setContentIntent(open)
            .addAction(0, ctx.getString(R.string.session_stop), stop)
            .build()
        try {
            NotificationManagerCompat.from(ctx).notify(NOTIF_ID, n)
        } catch (e: SecurityException) {
            // no permission for notifications: the timer still runs inside the app
        }
    }

    /** After a phone restart the notification is gone: show it again if a session is running. */
    fun restore(ctx: Context) {
        current(ctx)?.let { show(ctx, it) }
    }
}

fun clock(seconds: Long): String {
    val h = seconds / 3600
    val m = (seconds % 3600) / 60
    val s = seconds % 60
    return if (h > 0) "%d:%02d:%02d".format(h, m, s) else "%02d:%02d".format(m, s)
}

@Composable
private fun ticking(startedAt: Long): Long {
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(startedAt) {
        while (true) {
            now = System.currentTimeMillis()
            delay(1000)
        }
    }
    return ((now - startedAt) / 1000).coerceAtLeast(0)
}

/** On a game page: start / stop the timer for this game. */
@Composable
fun SessionCard(vm: AppViewModel, gameId: Int, name: String) {
    val s = vm.session
    val shape = RoundedCornerShape(18.dp)
    when {
        s == null -> Row(
            Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp).clip(shape).background(Panel)
                .clickable { vm.startSession(gameId, name) }.padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(Modifier.size(40.dp).clip(RoundedCornerShape(20.dp)).background(Green.copy(alpha = 0.2f)), contentAlignment = Alignment.Center) {
                androidx.compose.material3.Icon(Icons.Filled.PlayArrow, null, tint = Green)
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Body(stringResource(R.string.session_start), weight = FontWeight.SemiBold, size = 15.sp)
                Caption(stringResource(R.string.session_start_hint), maxLines = 2)
            }
        }
        s.gameId == gameId -> {
            val secs = ticking(s.startedAt)
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp).clip(shape).background(Green.copy(alpha = 0.16f)).padding(14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Caption(stringResource(R.string.session_running))
                    Text(clock(secs), color = Green, fontSize = 28.sp, fontWeight = FontWeight.Bold)
                }
                SvButton(stringResource(R.string.session_stop), { vm.stopSession() }, accent = Green)
            }
        }
        else -> Row(
            Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp).clip(shape).background(Panel).padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Caption(stringResource(R.string.session_other, s.name), Modifier.weight(1f), maxLines = 2)
            SvButton(stringResource(R.string.session_stop), { vm.stopSession() }, kind = BtnKind.Ghost)
        }
    }
}

/** A thin line on every screen while a session runs: game, time, Stop. */
@Composable
fun SessionBar(vm: AppViewModel, onOpen: (Int) -> Unit) {
    val s = vm.session ?: return
    val secs = ticking(s.startedAt)
    Row(
        Modifier.fillMaxWidth().background(Green.copy(alpha = 0.18f)).clickable { onOpen(s.gameId) }.padding(horizontal = 14.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text("⏱ " + s.name, color = Ink, fontSize = 13.sp, maxLines = 1, modifier = Modifier.weight(1f))
        Text(clock(secs), color = Green, fontSize = 13.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.width(12.dp))
        Text(stringResource(R.string.session_stop), color = Color(0xFFFF5A6A), fontSize = 13.sp, fontWeight = FontWeight.Bold,
            modifier = Modifier.clickable { vm.stopSession() })
    }
}
