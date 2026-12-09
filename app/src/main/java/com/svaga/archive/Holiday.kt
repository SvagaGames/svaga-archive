package com.svaga.archive

import android.content.Context
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import java.time.LocalDate
import kotlin.math.sin
import kotlin.random.Random

// =====================================================================
// New Year 2027: the festive look (15 December – 14 January), the New Year calendar with a door a day
// (20 December – 8 January) and the holiday collection of frames, backgrounds and badges.
// =====================================================================

object Festive {
    private val FROM = LocalDate.of(2026, 12, 15)
    private val TO = LocalDate.of(2027, 1, 14)
    val CALENDAR_FROM: LocalDate = LocalDate.of(2026, 12, 20)
    val CALENDAR_TO: LocalDate = LocalDate.of(2027, 1, 8)
    private fun p(ctx: Context) = ctx.getSharedPreferences("svaga_settings", Context.MODE_PRIVATE)
    var decor by mutableStateOf(true)
    var snow by mutableStateOf(true)
    fun load(ctx: Context) { decor = p(ctx).getBoolean("ny_decor", true); snow = p(ctx).getBoolean("ny_snow", true) }
    fun setDecor(ctx: Context, v: Boolean) { decor = v; p(ctx).edit().putBoolean("ny_decor", v).apply() }
    fun setSnow(ctx: Context, v: Boolean) { snow = v; p(ctx).edit().putBoolean("ny_snow", v).apply() }
    fun season(day: LocalDate = LocalDate.now()) = !day.isBefore(FROM) && !day.isAfter(TO)
    fun on(day: LocalDate = LocalDate.now()) = decor && season(day)
    fun calendarOn(day: LocalDate = LocalDate.now()) = !day.isBefore(FROM) && !day.isAfter(CALENDAR_TO)
}

private val Bulbs = listOf(Color(0xFFFF5A6A), Color(0xFFFFD36A), Color(0xFF3DDC84), Color(0xFF3EE0FF), Color(0xFFB98BFF))

/** Soft falling snow; a Canvas takes no touches, so everything under it still works. */
@Composable
fun Snowfall(modifier: Modifier = Modifier, count: Int = 40) {
    // battery saver: no endless animation
    val saver = (LocalContext.current.getSystemService(android.content.Context.POWER_SERVICE) as? android.os.PowerManager)?.isPowerSaveMode == true
    if (saver) return
    val flakes = remember { val r = Random(2027); List(count) { floatArrayOf(r.nextFloat(), r.nextFloat(), 0.7f + r.nextFloat() * 1.8f, 0.4f + r.nextFloat() * 0.6f) } }
    val t by rememberInfiniteTransition(label = "snow").animateFloat(0f, 1f, infiniteRepeatable(tween(18000, easing = LinearEasing)), label = "t")
    Canvas(modifier) {
        flakes.forEach { f ->
            val y = ((f[1] + t * f[3] * 2f) % 1f) * size.height
            val x = f[0] * size.width + sin(t * 12.566f + f[1] * 10f) * 14f
            drawCircle(Color.White.copy(alpha = 0.2f + 0.45f * f[3]), f[2].dp.toPx(), Offset(x, y))
        }
    }
}

/** A string of blinking bulbs along the top of the app. */
@Composable
fun Garland(modifier: Modifier = Modifier) {
    val blink by rememberInfiniteTransition(label = "garland").animateFloat(0f, 1f, infiniteRepeatable(tween(1400), RepeatMode.Reverse), label = "b")
    Canvas(modifier.fillMaxWidth().height(12.dp)) {
        val step = 24.dp.toPx()
        val n = (size.width / step).toInt() + 1
        for (i in 0 until n) {
            val x0 = i * step
            val sag = size.height * 0.3f
            drawLine(Color(0xFF2A3A2E), Offset(x0, 1f), Offset(x0 + step / 2, sag), 2f)
            drawLine(Color(0xFF2A3A2E), Offset(x0 + step / 2, sag), Offset(x0 + step, 1f), 2f)
            val c = Bulbs[i % Bulbs.size]
            val on = if (i % 2 == 0) blink else 1f - blink
            val p = Offset(x0 + step / 2, sag + 3.5f.dp.toPx())
            drawCircle(c.copy(alpha = 0.25f * on), 6.dp.toPx(), p)
            drawCircle(c.copy(alpha = 0.55f + 0.45f * on), 3.dp.toPx(), p)
        }
    }
}

/** The tile on the Play screen while the calendar runs. */
@Composable
fun HolidayTile(nav: Nav, modifier: Modifier = Modifier) {
    if (!Festive.calendarOn()) return
    val shape = RoundedCornerShape(20.dp)
    Column(
        modifier.clip(shape).background(Brush.linearGradient(listOf(Color(0xFFFF5A6A).copy(alpha = 0.35f), Color(0xFF3DDC84).copy(alpha = 0.2f), Panel)))
            .border(1.dp, Color(0xFFFFD36A).copy(alpha = 0.6f), shape).clickable { nav.go(Routes.HOLIDAY) },
    ) {
        Garland()
        Row(Modifier.padding(horizontal = 14.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("🎄", fontSize = 32.sp)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Body(stringResource(R.string.ny_title), weight = FontWeight.Bold, maxLines = 1)
                Caption(
                    if (LocalDate.now().isBefore(Festive.CALENDAR_FROM)) stringResource(R.string.ny_soon)
                    else stringResource(R.string.ny_tile), maxLines = 2,
                )
            }
        }
    }
}

/** The New Year calendar and the holiday collection. */
@Composable
fun HolidayScreen(vm: AppViewModel, nav: Nav) {
    var data by remember { mutableStateOf<Holiday?>(null) }
    var failed by remember { mutableStateOf(false) }
    var gift by remember { mutableStateOf<DoorGift?>(null) }
    var n by remember { mutableIntStateOf(0) }
    LaunchedEffect(n) {
        try { data = vm.api.holiday(); failed = false } catch (e: CancellationException) { throw e } catch (e: Exception) { failed = true }
    }
    Box(Modifier.fillMaxSize().background(Bg)) {
        Column(Modifier.fillMaxSize()) {
            TopBar(stringResource(R.string.ny_title), nav::back, subtitle = stringResource(R.string.ny_subtitle))
            val d = data
            when {
                failed && d == null -> ErrorState(stringResource(R.string.year_failed), { n++ })
                d == null -> LoadingBox()
                else -> Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(bottom = 24.dp)) {
                    Caption(stringResource(R.string.ny_calendar_hint, d.opened), Modifier.padding(horizontal = 16.dp, vertical = 6.dp), maxLines = 4)
                    d.doors.chunked(5).forEach { row ->
                        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            row.forEach { door ->
                                val canOpen = door.state == "today" || door.state == "late"
                                val bg = when (door.state) {
                                    "opened" -> Green.copy(alpha = 0.16f)
                                    "today" -> Color(0xFFFF5A6A).copy(alpha = 0.4f)
                                    "late" -> Color(0xFFFFD36A).copy(alpha = 0.22f)
                                    else -> Panel
                                }
                                Column(
                                    Modifier.weight(1f).aspectRatio(0.85f).clip(RoundedCornerShape(14.dp)).background(bg)
                                        .border(if (door.state == "today") 2.dp else 1.dp, if (door.state == "today") Color(0xFFFFD36A) else Panel2, RoundedCornerShape(14.dp))
                                        .clickable(enabled = canOpen) {
                                            vm.viewModelScope.launch {
                                                try { gift = vm.api.openDoor(door.day); n++ } catch (e: CancellationException) { throw e } catch (e: Exception) { vm.handle(e) }
                                            }
                                        },
                                    horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center,
                                ) {
                                    Text(
                                        when (door.state) { "opened" -> door.emoji ?: "🎁"; "locked", "missed" -> door.emoji ?: "🔒"; else -> "🎁" },
                                        fontSize = 22.sp,
                                    )
                                    Text("${door.day}", color = Ink, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                                    Text(door.date.takeLast(5).split('-').reversed().joinToString("."), color = Muted, fontSize = 10.sp)
                                    door.sp?.let { Text("+$it SP", color = Green, fontSize = 10.sp) }
                                }
                            }
                        }
                    }
                    SectionHeader(stringResource(R.string.ny_collection), Modifier.padding(top = 14.dp))
                    Caption(stringResource(R.string.ny_collection_hint), Modifier.padding(horizontal = 16.dp), maxLines = 3)
                    Spacer(Modifier.height(6.dp))
                    (d.frames + d.backgrounds + d.badges).forEach { it ->
                        val have = d.stats[it.kind] ?: 0
                        SvCard(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp).clickable { nav.go(Routes.COSMETICS) }) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    it.emoji ?: when (it.style) { "garland" -> "💡"; "snowcap" -> "❄️"; "snow" -> "🌨️"; else -> "🎆" },
                                    fontSize = 26.sp, modifier = Modifier.width(40.dp), textAlign = TextAlign.Center,
                                )
                                Column(Modifier.weight(1f)) {
                                    Body(it.name, weight = FontWeight.SemiBold, size = 15.sp)
                                    Caption(it.hint, maxLines = 2)
                                    Spacer(Modifier.height(4.dp))
                                    ProgressLine((have.toFloat() / it.goal).coerceIn(0f, 1f), if (have >= it.goal) Green else Cyan)
                                }
                                Spacer(Modifier.width(10.dp))
                                Text(if (have >= it.goal) "✅" else "${have.coerceAtMost(it.goal)}/${it.goal}", color = Muted, fontSize = 12.sp)
                            }
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                    FestiveSwitches(Modifier.padding(horizontal = 16.dp))
                }
            }
        }
        if (Festive.on() && Festive.snow) Snowfall(Modifier.fillMaxSize(), 24)
    }
    gift?.let { g ->
        AlertDialog(
            onDismissRequest = { gift = null }, containerColor = Panel,
            confirmButton = { TextButton({ gift = null }) { Text(stringResource(R.string.done), color = Cyan) } },
            title = { Text(g.emoji + " " + g.name, color = Ink, fontWeight = FontWeight.Bold) },
            text = { Body(if (g.fresh) stringResource(R.string.ny_gift_sp, g.sp, g.opened) else stringResource(R.string.ny_gift_again)) },
        )
    }
}

/** The two switches: the New Year look and the snow. */
@Composable
fun FestiveSwitches(modifier: Modifier = Modifier) {
    if (!Festive.season()) return
    val ctx = LocalContext.current
    SvCard(modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Body(stringResource(R.string.ny_decor), weight = FontWeight.SemiBold)
                Caption(stringResource(R.string.ny_decor_hint), maxLines = 2)
            }
            Switch(Festive.decor, { Festive.setDecor(ctx, it) })
        }
        if (Festive.decor) Row(verticalAlignment = Alignment.CenterVertically) {
            Body(stringResource(R.string.ny_snow), Modifier.weight(1f))
            Switch(Festive.snow, { Festive.setSnow(ctx, it) })
        }
    }
}
