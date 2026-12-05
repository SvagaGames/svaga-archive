package com.svaga.archive.desktop

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.json.JSONObject

data class SeriesPoint(val id: Int, val kind: String, val year: Int?)
data class Series(
    val name: String?, val main: List<Game>, val spinoffs: List<Game>, val remakes: List<Game>, val related: List<Game>,
    val timeline: List<SeriesPoint>,
) {
    val all: List<Game> get() = main + spinoffs + remakes + related
}

fun parseSeries(o: JSONObject): Series {
    fun list(k: String) = o.optJSONArray(k).objects().map { parseGame(it) }
    return Series(
        o.optString("name").takeIf { it.isNotBlank() && it != "null" }, list("main"), list("spinoffs"), list("remakes"), list("related"),
        o.optJSONArray("timeline").objects().map { SeriesPoint(it.optInt("id"), it.optString("kind"), if (it.isNull("year")) null else it.optInt("year")) },
    )
}

object SeriesCache { val map = mutableStateMapOf<Int, Series>() }

private fun kindColor(k: String): Color = when (k) { "main" -> Cyan; "spinoff" -> Purple; "remake" -> Amber; else -> Pink }
private fun kindLabel(k: String): String = L.a(when (k) { "main" -> "series_main"; "spinoff" -> "series_spinoffs"; "remake" -> "series_remakes"; else -> "series_related" })

@Composable
private fun loadSeries(app: AppState, id: Int): Series? {
    LaunchedEffect(id) {
        if (id !in SeriesCache.map) runCatching { app.api.series(id) }.getOrNull()?.let { app.remember(it.all); SeriesCache.map[id] = it }
    }
    return SeriesCache.map[id]
}

/** On the game page: the series in tabs, progress and a way to the timeline. */
@Composable
fun SeriesBlock(app: AppState, gameId: Int) {
    val s = loadSeries(app, gameId) ?: return
    val tabs = listOf("main" to s.main, "spinoff" to s.spinoffs, "remake" to s.remakes, "related" to s.related).filter { it.second.isNotEmpty() }
    if (tabs.isEmpty() || s.all.size < 2) return
    var tab by remember(gameId) { mutableStateOf(tabs.first().first) }
    val cur = tabs.firstOrNull { it.first == tab } ?: tabs.first()
    val done = s.all.count { app.library[it.id]?.status == "completed" }
    Row(verticalAlignment = Alignment.CenterVertically) {
        SectionTitle(L.a("series_title", s.name ?: "") + " · " + s.all.size, Modifier.weight(1f))
        if (s.timeline.size >= 2) SvButton(L.a("series_timeline"), { app.open(Screen.SeriesPage(gameId)) }, kind = BtnKind.Secondary)
    }
    Caption(L.a("series_progress", done, s.all.size), color = if (done == s.all.size) Green else Muted)
    Spacer(Modifier.height(6.dp))
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        tabs.forEach { (k, list) -> Chip("${kindLabel(k)} · ${list.size}", cur.first == k, { tab = k }, accent = kindColor(k)) }
    }
    Spacer(Modifier.height(8.dp))
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        cur.second.forEach { g ->
            Box(Modifier.width(150.dp)) {
                GameTile(g, app.library[g.id], { if (g.id != gameId) app.open(Screen.GamePage(g.id)) }, Modifier.fillMaxWidth())
                if (g.id == gameId) Text0(L.a("series_this"), Modifier.padding(8.dp).clip(RoundedCornerShape(50)).background(Cyan).padding(horizontal = 8.dp, vertical = 2.dp))
            }
        }
    }
}

@Composable
private fun Text0(text: String, modifier: Modifier) =
    androidx.compose.material3.Text(text, modifier, color = Bg, fontSize = 11.sp, fontWeight = FontWeight.Bold)

/** The series as a timeline from the first game to the last. */
@Composable
fun SeriesScreen(app: AppState, gameId: Int) {
    val s = loadSeries(app, gameId)
    var only by remember { mutableStateOf<String?>(null) }
    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            SvButton(L.t("back"), { app.back() }, kind = BtnKind.Secondary, icon = Icons.AutoMirrored.Filled.ArrowBack)
        }
        if (s == null) { Loading(); return@Column }
        Column(Modifier.padding(horizontal = 24.dp)) {
            Title(L.a("series_timeline"))
            s.name?.let { Caption(it) }
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Chip(L.a("series_all"), only == null, { only = null })
                listOf("main", "spinoff", "remake").filter { k -> s.timeline.any { it.kind == k } }
                    .forEach { k -> Chip(kindLabel(k), only == k, { only = if (only == k) null else k }, accent = kindColor(k)) }
            }
        }
        val pts = s.timeline.filter { only == null || it.kind == only }
        val years = pts.mapNotNull { it.year }
        if (years.size > 1) Caption(L.a("series_span", years.first(), years.last(), years.last() - years.first()), Modifier.padding(horizontal = 24.dp, vertical = 6.dp))
        LazyColumn(Modifier.fillMaxSize().padding(horizontal = 16.dp), contentPadding = PaddingValues(bottom = 32.dp)) {
            items(pts.size) { i ->
                val p = pts[i]
                val g = s.all.firstOrNull { it.id == p.id } ?: return@items
                val color = kindColor(p.kind)
                val status = app.library[p.id]?.status
                val me = p.id == gameId
                Row(Modifier.fillMaxWidth().widthIn(max = 820.dp).height(IntrinsicSize.Min)) {
                    Box(Modifier.width(60.dp).padding(top = 18.dp), contentAlignment = Alignment.TopEnd) {
                        if (p.year != pts.getOrNull(i - 1)?.year) Body(p.year?.toString() ?: "—", weight = FontWeight.Bold, color = if (me) Cyan else Ink)
                    }
                    Box(Modifier.width(30.dp).fillMaxHeight(), contentAlignment = Alignment.TopCenter) {
                        Box(Modifier.width(3.dp).fillMaxHeight().background(Stroke))
                        Box(Modifier.padding(top = 20.dp).size(14.dp).clip(CircleShape).background(if (status == "completed") color else Bg).border(3.dp, color, CircleShape))
                    }
                    Row(
                        Modifier.weight(1f).padding(vertical = 6.dp).clip(RoundedCornerShape(16.dp))
                            .background(if (me) Cyan.copy(alpha = 0.08f) else Panel).border(1.dp, if (me) Cyan else Stroke, RoundedCornerShape(16.dp))
                            .clickable(enabled = !me) { app.open(Screen.GamePage(p.id)) }.padding(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Cover(g.cover, g.name, Modifier.width(46.dp).aspectRatio(0.75f), corner = 8.dp)
                        Spacer(Modifier.width(10.dp))
                        Column(Modifier.weight(1f)) {
                            Body(g.name, weight = FontWeight.SemiBold, maxLines = 2)
                            Caption(listOfNotNull(kindLabel(p.kind), g.platforms.take(3).joinToString(", ").ifBlank { null }).joinToString(" · "), color = color, maxLines = 1)
                            status?.let { Caption(statusName(it), color = statusColor(it), maxLines = 1) }
                        }
                    }
                }
            }
        }
    }
}
