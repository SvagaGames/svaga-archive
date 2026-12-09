package com.svaga.archive.desktop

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
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
import java.time.LocalDate
import kotlin.math.sin
import kotlin.random.Random

/** New Year 2027: the look from 15 December to 14 January (garland and snow, both can be turned off). */
object Festive {
    private val FROM = LocalDate.of(2026, 12, 15)
    private val TO = LocalDate.of(2027, 1, 14)
    private val CAL_TO = LocalDate.of(2027, 1, 8)
    var decor by mutableStateOf(Store.nyDecor)
    var snow by mutableStateOf(Store.nySnow)
    fun season(d: LocalDate = LocalDate.now()) = !d.isBefore(FROM) && !d.isAfter(TO)
    fun on() = decor && season()
    fun calendarOn(d: LocalDate = LocalDate.now()) = !d.isBefore(FROM) && !d.isAfter(CAL_TO)
}

private val Bulbs = listOf(Color(0xFFFF5A6A), Color(0xFFFFD36A), Color(0xFF3DDC84), Color(0xFF3EE0FF), Color(0xFFB98BFF))

@Composable
fun Snowfall(modifier: Modifier = Modifier, count: Int = 60) {
    val flakes = remember { val r = Random(2027); List(count) { floatArrayOf(r.nextFloat(), r.nextFloat(), 1f + r.nextFloat() * 2f, 0.4f + r.nextFloat() * 0.6f) } }
    val t by rememberInfiniteTransition().animateFloat(0f, 1f, infiniteRepeatable(tween(20000, easing = LinearEasing)))
    Canvas(modifier) {
        flakes.forEach { f ->
            val y = ((f[1] + t * f[3] * 2f) % 1f) * size.height
            val x = f[0] * size.width + sin(t * 12.566f + f[1] * 10f) * 16f
            drawCircle(Color.White.copy(alpha = 0.2f + 0.45f * f[3]), f[2].dp.toPx(), Offset(x, y))
        }
    }
}

@Composable
fun Garland(modifier: Modifier = Modifier) {
    val blink by rememberInfiniteTransition().animateFloat(0f, 1f, infiniteRepeatable(tween(1400), RepeatMode.Reverse))
    Canvas(modifier.fillMaxWidth().height(14.dp)) {
        val step = 26.dp.toPx()
        val n = (size.width / step).toInt() + 1
        for (i in 0 until n) {
            val x0 = i * step
            val sag = size.height * 0.3f
            drawLine(Color(0xFF2A3A2E), Offset(x0, 1f), Offset(x0 + step / 2, sag), 2f)
            drawLine(Color(0xFF2A3A2E), Offset(x0 + step / 2, sag), Offset(x0 + step, 1f), 2f)
            val c = Bulbs[i % Bulbs.size]
            val on = if (i % 2 == 0) blink else 1f - blink
            val p = Offset(x0 + step / 2, sag + 4.dp.toPx())
            drawCircle(c.copy(alpha = 0.25f * on), 7.dp.toPx(), p)
            drawCircle(c.copy(alpha = 0.55f + 0.45f * on), 3.5f.dp.toPx(), p)
        }
    }
}

/** The New Year calendar and the holiday collection. */
@Composable
fun HolidayScreen(app: AppState) {
    var reload by remember { mutableIntStateOf(0) }
    val (h, error, retry) = rememberLoad(reload) { app.api.holiday() }
    val scope = rememberCoroutineScope()
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(24.dp)) {
        Title("🎄 " + L.a("ny_title"))
        Caption(L.a("ny_subtitle"))
        Spacer(Modifier.height(12.dp))
        when {
            h == null && error != null -> ErrorBox(error, retry, Modifier.height(300.dp))
            h == null -> Loading(Modifier.height(300.dp))
            else -> {
                Caption(L.a("ny_calendar_hint", h.opened))
                Spacer(Modifier.height(10.dp))
                h.doors.chunked(10).forEach { row ->
                    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        row.forEach { d ->
                            val can = d.state == "today" || d.state == "late"
                            val bg = when (d.state) {
                                "opened" -> Green.copy(alpha = 0.16f)
                                "today" -> Color(0xFFFF5A6A).copy(alpha = 0.4f)
                                "late" -> Color(0xFFFFD36A).copy(alpha = 0.22f)
                                else -> Panel
                            }
                            Column(
                                Modifier.weight(1f).clip(RoundedCornerShape(14.dp)).background(bg)
                                    .border(if (d.state == "today") 2.dp else 1.dp, if (d.state == "today") Color(0xFFFFD36A) else Panel2, RoundedCornerShape(14.dp))
                                    .then(if (can) Modifier.clickable {
                                        scope.launch {
                                            try { val (sp, name) = app.api.openDoor(d.day); app.toast = "$name · +$sp SP"; reload++ } catch (e: Exception) { app.toast = errorText(e) }
                                        }
                                    }.pointerHoverIcon(PointerIcon.Hand) else Modifier).padding(vertical = 10.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                            ) {
                                Text(when (d.state) { "opened" -> d.emoji ?: "🎁"; "locked", "missed" -> d.emoji ?: "🔒"; else -> "🎁" }, fontSize = 22.sp)
                                Text("${d.day}", color = Ink, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                                Caption(d.date.takeLast(5).split('-').reversed().joinToString("."))
                                d.sp?.let { Caption("+$it SP", color = Green) }
                            }
                        }
                    }
                }
                SectionTitle(L.a("ny_collection"))
                Caption(L.a("ny_collection_hint"))
                Spacer(Modifier.height(8.dp))
                h.items.forEach { x ->
                    val have = h.stats[x.kind] ?: 0
                    Card(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(x.emoji ?: when (x.style) { "garland" -> "💡"; "snowcap" -> "❄️"; "snow" -> "🌨️"; else -> "🎆" }, fontSize = 26.sp, modifier = Modifier.width(44.dp))
                            Column(Modifier.weight(1f)) {
                                Body(x.name, weight = FontWeight.SemiBold)
                                Caption(x.hint)
                                Spacer(Modifier.height(4.dp))
                                ProgressLine((have.toFloat() / x.goal).coerceIn(0f, 1f), if (have >= x.goal) Green else Cyan)
                            }
                            Spacer(Modifier.width(10.dp))
                            Caption(if (have >= x.goal) "✅" else "${have.coerceAtMost(x.goal)}/${x.goal}")
                        }
                    }
                }
                Spacer(Modifier.height(12.dp))
                Card(Modifier.fillMaxWidth()) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Body(L.a("ny_decor"), Modifier.weight(1f))
                        Switch(Festive.decor, { Festive.decor = it; Store.nyDecor = it })
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Body(L.a("ny_snow"), Modifier.weight(1f))
                        Switch(Festive.snow, { Festive.snow = it; Store.nySnow = it })
                    }
                }
            }
        }
    }
}
