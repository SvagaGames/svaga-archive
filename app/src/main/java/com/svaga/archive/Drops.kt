package com.svaga.archive

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

// =====================================================================
// Monthly drops: frames, backgrounds and badges that arrive on the 1st of each month, and the names of
// the profile levels that open each month. The server describes them (style + colours + emoji), so new
// months appear without an app update. The description is kept on the phone for offline use.
// =====================================================================

data class DynItem(val code: String, val ru: String, val en: String, val style: String?, val colors: List<Color>, val emoji: String?, val month: String?)
data class DynRank(val from: Int, val to: Int, val ru: String, val en: String)

object Drops {
    val frames = mutableStateMapOf<String, DynItem>()
    val backgrounds = mutableStateMapOf<String, DynItem>()
    val badges = mutableStateMapOf<String, DynItem>()
    val ranks = mutableStateListOf<DynRank>()
    var nextAt by mutableStateOf<String?>(null)
    var nextTheme by mutableStateOf<String?>(null)
    var nextRank by mutableStateOf<DynRank?>(null)

    private val ru: Boolean get() = Locale.getDefault().language == "ru"
    fun name(i: DynItem) = if (ru) i.ru else i.en
    fun rankName(r: DynRank) = if (ru) r.ru else r.en

    private fun color(s: String): Color = runCatching { Color(android.graphics.Color.parseColor(s)) }.getOrDefault(Color(0xFF3EE0FF))

    private fun item(o: JSONObject, month: String?) = DynItem(
        o.optString("code"), o.optString("ru"), o.optString("en"), o.str("style"),
        (o.optJSONArray("colors") ?: JSONArray()).let { a -> (0 until a.length()).map { color(a.optString(it)) } },
        o.str("emoji"), month,
    )

    fun apply(o: JSONObject) {
        val drops = o.optJSONArray("drops") ?: JSONArray()
        for (i in 0 until drops.length()) {
            val d = drops.getJSONObject(i)
            val key = d.optString("key")
            d.optJSONObject("frame")?.let { frames[it.optString("code")] = item(it, key) }
            d.optJSONObject("background")?.let { backgrounds[it.optString("code")] = item(it, key) }
            d.optJSONObject("badge")?.let { badges[it.optString("code")] = item(it, key) }
        }
        ranks.clear()
        val rs = o.optJSONObject("levels")?.optJSONArray("ranks") ?: JSONArray()
        for (i in 0 until rs.length()) rs.getJSONObject(i).let { ranks += DynRank(it.optInt("from"), it.optInt("to"), it.optString("ru"), it.optString("en")) }
        o.optJSONObject("next")?.let { n ->
            nextAt = n.optString("at")
            nextTheme = n.optJSONObject("theme")?.let { if (ru) it.optString("ru") else it.optString("en") }
            nextRank = n.optJSONObject("rank")?.let { DynRank(it.optInt("from"), it.optInt("to"), it.optString("ru"), it.optString("en")) }
        }
    }

    fun load(ctx: Context) {
        val s = ctx.getSharedPreferences("svaga_settings", Context.MODE_PRIVATE).getString("drops", null) ?: return
        runCatching { apply(JSONObject(s)) }
    }

    fun save(ctx: Context, raw: JSONObject) {
        ctx.getSharedPreferences("svaga_settings", Context.MODE_PRIVATE).edit().putString("drops", raw.toString()).apply()
        apply(raw)
    }

    /** The rank name for a level above 100, or null if that level is not open yet. */
    fun levelName(level: Int): String? = ranks.firstOrNull { level in it.from..it.to }?.let { rankName(it) + " " + ROMAN10[(level - it.from).coerceIn(0, 9)] }
}

private val ROMAN10 = listOf("I", "II", "III", "IV", "V", "VI", "VII", "VIII", "IX", "X")

/** Draws a monthly frame by its style and colours. */
internal fun DrawScope.drawDynFrame(d: DynItem, spin: Float, pulse: Float) {
    val w = size.minDimension * 0.055f
    val cols = (d.colors.ifEmpty { listOf(Cyan, Purple) }).let { it + it.first() }
    fun ring(brush: Brush, width: Float, inset: Float = 0f) {
        val r = size.minDimension / 2 - width / 2 - inset
        drawCircle(brush, radius = r, style = Stroke(width))
    }
    when (d.style) {
        "pulse" -> {
            drawCircle(cols[0].copy(alpha = 0.32f * pulse), radius = size.minDimension / 2, style = Stroke(w * 2.4f))
            rotate(spin / 2) { ring(Brush.sweepGradient(cols), w * 1.3f) }
        }
        "dots" -> {
            rotate(spin / 2) { ring(Brush.sweepGradient(cols), w * 1.1f) }
            val n = 10
            for (i in 0 until n) {
                val a = Math.toRadians(i * 360.0 / n + spin)
                val r = size.minDimension / 2 - w * 0.6f
                drawCircle(cols[i % (cols.size - 1)].copy(alpha = 0.6f + 0.4f * pulse), w * 0.34f, Offset(center.x + (r * cos(a)).toFloat(), center.y + (r * sin(a)).toFloat()))
            }
        }
        // New Year: a wire with blinking bulbs
        "garland" -> {
            ring(Brush.sweepGradient(listOf(Color(0xFF1F5A35), Color(0xFF2E7D4A), Color(0xFF1F5A35))), w * 0.7f)
            val n = 14
            val base = d.colors.ifEmpty { listOf(Color.Red, Color.Yellow, Color.Green) }
            for (i in 0 until n) {
                val a = Math.toRadians(i * 360.0 / n + spin / 6)
                val r = size.minDimension / 2 - w * 0.35f
                val on = if (i % 2 == 0) pulse else 1f - pulse
                val p = Offset(center.x + (r * cos(a)).toFloat(), center.y + (r * sin(a)).toFloat())
                val c = base[i % base.size]
                drawCircle(c.copy(alpha = 0.25f * on), w * 0.9f, p)
                drawCircle(c.copy(alpha = 0.55f + 0.45f * on), w * 0.42f, p)
            }
        }
        // New Year: an icy ring with snow lying on top
        "snowcap" -> {
            rotate(spin / 3) { ring(Brush.sweepGradient(cols), w * 1.2f) }
            val r = size.minDimension / 2 - w * 0.6f
            drawArc(Color.White, 200f, 140f, false, Offset(center.x - r, center.y - r), androidx.compose.ui.geometry.Size(r * 2, r * 2), style = Stroke(w * 2.2f, cap = androidx.compose.ui.graphics.StrokeCap.Round))
            for (k in listOf(-40, -10, 25)) {
                val a = Math.toRadians(270.0 + k)
                drawCircle(Color.White, w * 0.55f, Offset(center.x + ((r + w * 0.3f) * cos(a)).toFloat(), center.y + ((r + w * 1.3f) * sin(a)).toFloat()))
            }
        }
        "double" -> {
            rotate(spin) { ring(Brush.sweepGradient(cols), w * 1.2f) }
            rotate(-spin) { ring(Brush.sweepGradient(cols.reversed()), w * 0.55f, inset = w * 1.5f) }
        }
        else -> rotate(spin) { ring(Brush.sweepGradient(cols), w * 1.4f) }
    }
}

/** Draws a monthly profile background by its style and colours. */
internal fun DrawScope.drawDynBg(d: DynItem) {
    val c = d.colors.ifEmpty { listOf(Cyan, Purple, Blue) }
    val c0 = c[0]
    val c1 = c.getOrElse(1) { c0 }
    val c2 = c.getOrElse(2) { c1 }
    val fade = Color(0x000A0C11)
    when (d.style) {
        "stars" -> {
            drawRect(Brush.verticalGradient(listOf(c2.copy(alpha = 0.45f), c1.copy(alpha = 0.18f), fade)))
            val r = Random(d.code.hashCode())
            repeat(50) {
                drawCircle(Color.White.copy(alpha = 0.3f + r.nextFloat() * 0.6f), 0.8f + r.nextFloat() * 1.6f, Offset(r.nextFloat() * size.width, r.nextFloat() * size.height * 0.7f))
            }
        }
        // New Year: a night sky with snow and a drift at the bottom
        "snow" -> {
            drawRect(Brush.verticalGradient(listOf(Color(0xFF1B3A6B).copy(alpha = 0.75f), c2.copy(alpha = 0.25f), fade)))
            val r = Random(2027)
            repeat(70) {
                drawCircle(Color.White.copy(alpha = 0.35f + r.nextFloat() * 0.6f), 1.2f + r.nextFloat() * 2.4f, Offset(r.nextFloat() * size.width, r.nextFloat() * size.height * 0.8f))
            }
            drawOval(Color.White.copy(alpha = 0.18f), Offset(-size.width * 0.2f, size.height * 0.78f), androidx.compose.ui.geometry.Size(size.width * 0.9f, size.height * 0.5f))
            drawOval(Color.White.copy(alpha = 0.12f), Offset(size.width * 0.45f, size.height * 0.82f), androidx.compose.ui.geometry.Size(size.width * 0.8f, size.height * 0.5f))
        }
        // New Year: fireworks over the night
        "fireworks" -> {
            drawRect(Brush.verticalGradient(listOf(Color(0xFF140B33).copy(alpha = 0.85f), c2.copy(alpha = 0.25f), fade)))
            val bursts = listOf(Offset(0.22f, 0.25f) to c0, Offset(0.7f, 0.18f) to c1, Offset(0.52f, 0.45f) to c2, Offset(0.88f, 0.42f) to c0)
            bursts.forEachIndexed { i, (o, c) ->
                val p = Offset(size.width * o.x, size.height * o.y)
                val len = size.minDimension * (0.12f + 0.04f * (i % 2))
                for (k in 0 until 12) {
                    val a = Math.toRadians(k * 30.0 + i * 7)
                    val e = Offset(p.x + (len * cos(a)).toFloat(), p.y + (len * sin(a)).toFloat())
                    drawLine(c.copy(alpha = 0.7f), Offset(p.x + (len * 0.3f * cos(a)).toFloat(), p.y + (len * 0.3f * sin(a)).toFloat()), e, 2.2f)
                    drawCircle(c, 2.6f, e)
                }
            }
        }
        "stripes" -> {
            drawRect(Brush.verticalGradient(listOf(c0.copy(alpha = 0.4f), fade)))
            val step = 16.dp.toPx()
            var y = 0f
            var i = 0
            while (y < size.height * 0.7f) {
                drawRect(c[i % c.size].copy(alpha = 0.12f), Offset(0f, y), androidx.compose.ui.geometry.Size(size.width, step / 2))
                y += step; i++
            }
        }
        "grid" -> {
            drawRect(Brush.verticalGradient(listOf(c2.copy(alpha = 0.4f), fade)))
            val horizon = size.height * 0.45f
            val line = c0.copy(alpha = 0.4f)
            for (i in 0..8) {
                val y = horizon + (size.height - horizon) * (i / 8f) * (i / 8f)
                drawLine(line, Offset(0f, y), Offset(size.width, y), 1.5f)
            }
            for (i in -10..10) drawLine(line, Offset(size.width / 2 + i * size.width / 20f, horizon), Offset(size.width / 2 + i * size.width / 4f, size.height), 1.5f)
            drawCircle(Brush.verticalGradient(listOf(c1, c0)), size.height * 0.16f, Offset(size.width * 0.82f, horizon - size.height * 0.04f))
        }
        "glow" -> {
            drawRect(Brush.verticalGradient(listOf(c2.copy(alpha = 0.3f), fade)))
            drawCircle(Brush.radialGradient(listOf(c0.copy(alpha = 0.5f), Color.Transparent), Offset(size.width * 0.2f, size.height * 0.2f), size.width * 0.5f),
                size.width * 0.5f, Offset(size.width * 0.2f, size.height * 0.2f))
            drawCircle(Brush.radialGradient(listOf(c1.copy(alpha = 0.4f), Color.Transparent), Offset(size.width * 0.85f, size.height * 0.35f), size.width * 0.45f),
                size.width * 0.45f, Offset(size.width * 0.85f, size.height * 0.35f))
        }
        else -> drawRect(Brush.verticalGradient(listOf(c0.copy(alpha = 0.45f), c1.copy(alpha = 0.3f), c2.copy(alpha = 0.12f), fade)))
    }
}

// =====================================================================
// The profile level ladder
// =====================================================================

data class LevelLadder(val cap: Int, val sp: List<Long>, val mySp: Long?, val myLevel: Int?, val nextAt: String?, val nextFrom: Int, val nextTo: Int, val nextName: String, val nextSp: Long)

@Composable
fun LevelsScreen(vm: AppViewModel, nav: Nav) {
    var data by remember { mutableStateOf<LevelLadder?>(null) }
    var error by remember { mutableStateOf<Int?>(null) }
    fun load() {
        vm.viewModelScope.launch {
            try {
                error = null
                data = vm.api.levels()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                vm.handle(e)
                error = vm.errorRes(e)
            }
        }
    }
    LaunchedEffect(Unit) { load() }
    Column(Modifier.fillMaxSize().background(Bg)) {
        TopBar(stringResource(R.string.levels_title), nav::back, subtitle = stringResource(R.string.levels_subtitle))
        val d = data
        if (d == null) {
            if (error != null) ErrorState(stringResource(error!!), { load() }) else LoadingBox()
            return@Column
        }
        val me = d.myLevel ?: 0
        val state = rememberLazyListState()
        LaunchedEffect(me) { if (me > 3) state.scrollToItem((me - 3).coerceAtLeast(0)) }
        LazyColumn(Modifier.fillMaxSize(), state = state, contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            item {
                SvCard(Modifier.fillMaxWidth()) {
                    Body(stringResource(R.string.levels_how), size = 14.sp)
                    d.mySp?.let { Caption(stringResource(R.string.levels_me, me, it), maxLines = 2) }
                }
            }
            items(d.sp.size, key = { it }) { i ->
                val level = i + 1
                val reached = level <= me
                val current = level == me
                val shape = RoundedCornerShape(14.dp)
                Row(
                    Modifier.fillMaxWidth().clip(shape).background(if (current) Cyan.copy(alpha = 0.16f) else Panel)
                        .then(if (current) Modifier.border(1.5.dp, Cyan, shape) else Modifier).padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(level.toString(), color = if (reached) Cyan else Muted, fontSize = 16.sp, fontWeight = FontWeight.Black, modifier = Modifier.width(44.dp))
                    Column(Modifier.weight(1f)) {
                        Text(levelName(level), color = if (reached) Ink else Muted, fontSize = 15.sp, fontWeight = if (current) FontWeight.Bold else FontWeight.SemiBold, maxLines = 1)
                        if (current) Caption(stringResource(R.string.levels_you))
                    }
                    Text(compactSp(d.sp[i]) + " SP", color = if (reached) Green else Muted, fontSize = 13.sp)
                }
            }
            item {
                Spacer(Modifier.height(8.dp))
                SvCard(Modifier.fillMaxWidth(), border = Amber.copy(alpha = 0.5f)) {
                    Body("🔒 " + stringResource(R.string.levels_next_title, formatDate(d.nextAt ?: "").ifBlank { d.nextAt ?: "" }), weight = FontWeight.SemiBold)
                    Caption(stringResource(R.string.levels_next_text, d.nextFrom, d.nextTo, d.nextName, compactSp(d.nextSp)), maxLines = 4)
                }
            }
        }
    }
}

fun compactSp(v: Long): String = java.text.NumberFormat.getIntegerInstance(Locale.getDefault()).format(v)

suspend fun ApiClient.levels(): LevelLadder = levelsRaw().let { o ->
    val a = o.optJSONArray("levels") ?: JSONArray()
    val me = o.optJSONObject("me")
    val n = o.optJSONObject("next") ?: JSONObject()
    val ru = Locale.getDefault().language == "ru"
    LevelLadder(
        o.optInt("cap"), (0 until a.length()).map { a.getJSONObject(it).optLong("sp") },
        me?.optLong("sp"), me?.optInt("level"), n.str("at"), n.optInt("from"), n.optInt("to"),
        if (ru) n.optString("ru") else n.optString("en"), n.optLong("sp"),
    )
}
