package com.svaga.archive.widget

import android.content.Context
import android.content.Intent
import java.time.Instant
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import com.svaga.archive.EXTRA_OPEN_GAME
import androidx.glance.appwidget.action.actionStartActivity as startGame
import android.graphics.Bitmap
import android.graphics.drawable.BitmapDrawable
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.action.actionStartActivity
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.provideContent
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.ContentScale
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.layout.width
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider
import coil.imageLoader
import coil.request.ImageRequest
import com.svaga.archive.Extras
import com.svaga.archive.MainActivity
import com.svaga.archive.R
import org.json.JSONArray

private data class WidgetGame(val id: Int, val name: String, val cover: Bitmap?, val hours: Long)

/** Home-screen widget "Svaga Archive": what is being played now and the nearest release from the library. */
class NowPlayingWidget : GlanceAppWidget() {
    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val p = context.getSharedPreferences(Extras.WIDGET_PREFS, Context.MODE_PRIVATE)
        val arr = runCatching { JSONArray(p.getString("playing", "[]")) }.getOrDefault(JSONArray())
        val games = (0 until minOf(arr.length(), 3)).map { i ->
            val o = arr.getJSONObject(i)
            WidgetGame(o.optInt("id"), o.optString("name"), loadCover(context, o.optString("cover")), o.optLong("seconds") / 3600)
        }
        val today = LocalDate.now()
        // the next release, counted down to the day (the date is checked again on every widget update)
        val nextDate = p.getString("next_date", null)?.let { runCatching { LocalDate.parse(it.take(10)) }.getOrNull() }
        val next = p.getString("next_name", null)?.takeIf { nextDate != null && !nextDate.isBefore(today) }?.let { name ->
            val days = ChronoUnit.DAYS.between(today, nextDate).toInt()
            val whenText = when (days) {
                0 -> context.getString(R.string.widget_today)
                1 -> context.getString(R.string.widget_tomorrow)
                else -> context.resources.getQuantityString(R.plurals.widget_in_days, days, days)
            }
            Triple(name, whenText, p.getInt("next_id", 0))
        }
        // the season: number, level, days left
        val seasonNo = p.getInt("season_number", 0)
        val seasonEnds = p.getString("season_ends", null)?.let { runCatching { Instant.parse(it) }.getOrNull() }
        val season = if (seasonNo > 0 && seasonEnds != null && seasonEnds.isAfter(Instant.now())) {
            val left = ChronoUnit.DAYS.between(Instant.now(), seasonEnds).toInt().coerceAtLeast(0)
            context.getString(R.string.widget_season, seasonNo, p.getInt("season_level", 0), left)
        } else null
        provideContent { Content(context, games, next, season) }
    }

    private suspend fun loadCover(context: Context, url: String): Bitmap? {
        if (url.isBlank()) return null
        return runCatching {
            val req = ImageRequest.Builder(context).data(url).size(120, 160).allowHardware(false).build()
            (context.imageLoader.execute(req).drawable as? BitmapDrawable)?.bitmap
        }.getOrNull()
    }

    private fun openGame(context: Context, id: Int): Intent =
        Intent(context, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            .putExtra(EXTRA_OPEN_GAME, id)
            .setData(android.net.Uri.parse("svagawidget://game/$id")) // each game gets its own tap

    @Composable
    private fun Content(context: Context, games: List<WidgetGame>, next: Triple<String, String, Int>?, season: String?) {
        val ink = ColorProvider(Color(0xFFF3F5F9))
        val muted = ColorProvider(Color(0xFF9AA3B5))
        val cyan = ColorProvider(Color(0xFF3EE0FF))
        val amber = ColorProvider(Color(0xFFFFC24A))
        Column(
            GlanceModifier.fillMaxSize().background(Color(0xFF14171F)).cornerRadius(22.dp).padding(14.dp)
                .clickable(actionStartActivity<MainActivity>()),
        ) {
            Row(GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text("SVAGA", style = TextStyle(color = cyan, fontSize = 13.sp, fontWeight = FontWeight.Bold))
                Spacer(GlanceModifier.width(6.dp))
                Text(context.getString(R.string.widget_now_playing), style = TextStyle(color = ink, fontSize = 13.sp, fontWeight = FontWeight.Bold))
                if (season != null) {
                    Spacer(GlanceModifier.defaultWeight())
                    Text(season, style = TextStyle(color = amber, fontSize = 11.sp, fontWeight = FontWeight.Bold), maxLines = 1)
                }
            }
            Spacer(GlanceModifier.height(10.dp))
            if (games.isEmpty()) {
                Text(context.getString(R.string.widget_empty), style = TextStyle(color = muted, fontSize = 13.sp))
            } else {
                Row(GlanceModifier.fillMaxWidth()) {
                    games.forEachIndexed { i, g ->
                        if (i > 0) Spacer(GlanceModifier.width(10.dp))
                        Column(GlanceModifier.width(76.dp).clickable(startGame(openGame(context, g.id)))) {
                            Box(GlanceModifier.size(76.dp, 100.dp).background(Color(0xFF1C2029)).cornerRadius(10.dp)) {
                                if (g.cover != null) {
                                    Image(ImageProvider(g.cover), g.name, GlanceModifier.fillMaxSize().cornerRadius(10.dp), contentScale = ContentScale.Crop)
                                }
                            }
                            Spacer(GlanceModifier.height(4.dp))
                            Text(g.name, style = TextStyle(color = ink, fontSize = 11.sp), maxLines = 1)
                            if (g.hours > 0) Text(context.getString(R.string.widget_hours, g.hours), style = TextStyle(color = muted, fontSize = 10.sp))
                        }
                    }
                }
            }
            if (next != null) {
                Spacer(GlanceModifier.height(8.dp))
                val mod = if (next.third > 0) GlanceModifier.clickable(startGame(openGame(context, next.third))) else GlanceModifier
                Text(
                    context.getString(R.string.widget_next, next.first, next.second),
                    style = TextStyle(color = muted, fontSize = 11.sp), maxLines = 1, modifier = mod,
                )
            }
        }
    }
}

class NowPlayingReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = NowPlayingWidget()
}
