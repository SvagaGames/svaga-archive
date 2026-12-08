package com.svaga.archive

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private fun kindColor(kind: String): Color = when (kind) {
    "main" -> Cyan
    "spinoff" -> Purple
    "remake" -> Amber
    else -> Pink
}

@Composable
private fun kindLabel(kind: String): String = stringResource(
    when (kind) {
        "main" -> R.string.series_main
        "spinoff" -> R.string.series_spinoffs
        "remake" -> R.string.series_remakes
        else -> R.string.series_related
    },
)

/** On the game page: the whole series in tabs, plus the timeline. */
@Composable
fun SeriesBlock(vm: AppViewModel, nav: Nav, gameId: Int, s: Series) {
    val tabs = listOf("main" to s.main, "spinoff" to s.spinoffs, "remake" to s.remakes, "related" to s.related).filter { it.second.isNotEmpty() }
    if (tabs.isEmpty()) return
    var tab by rememberSaveable(gameId) { mutableStateOf(tabs.first().first) }
    val cur = tabs.firstOrNull { it.first == tab } ?: tabs.first()
    val done = s.all.count { vm.library[it.id]?.status == "completed" }
    SectionHeader(
        stringResource(R.string.series_title, s.name ?: ""),
        Modifier.padding(top = 10.dp),
        count = s.size,
        onMore = if (s.timeline.size >= 2) ({ nav.go(Routes.series(gameId)) }) else null,
    )
    Caption(stringResource(R.string.series_progress, done, s.size), Modifier.padding(horizontal = 20.dp), color = if (done == s.size) Green else Muted)
    ChipRow(Modifier.padding(vertical = 6.dp)) {
        tabs.forEach { (k, list) -> SvChip("${kindLabel(k)} · ${list.size}", cur.first == k, { tab = k }, accent = kindColor(k)) }
        if (s.timeline.size >= 2) SvChip(stringResource(R.string.series_timeline), false, { nav.go(Routes.series(gameId)) }, accent = Green)
    }
    LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        items(cur.second, key = { it.id }) { g ->
            Box {
                PosterCard(g, { if (g.id != gameId) nav.game(g.id) }, status = vm.library[g.id]?.status, caption = g.year?.toString(), width = 112.dp)
                if (g.id == gameId) Pill(stringResource(R.string.series_this), Cyan, Modifier.padding(6.dp), filled = true)
            }
        }
    }
}

/** The series as a vertical timeline from the first game to the last. */
@Composable
fun SeriesTimelineScreen(vm: AppViewModel, nav: Nav, gameId: Int) {
    LaunchedEffect(gameId) { vm.loadSeries(gameId) }
    val s = vm.series[gameId]
    var only by rememberSaveable { mutableStateOf<String?>(null) }
    var byStory by rememberSaveable { mutableStateOf(false) }
    Column(Modifier.fillMaxSize().background(Bg)) {
        TopBar(stringResource(R.string.series_timeline), nav::back, subtitle = s?.name)
        if (s == null) {
            LoadingBox()
            return@Column
        }
        // the order of events inside the game world, when it differs from the release order
        if (s.story.isNotEmpty()) {
            Segmented(
                listOf(stringResource(R.string.series_by_release), stringResource(R.string.series_by_story)),
                if (byStory) 1 else 0, { byStory = it == 1 }, Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
            )
        }
        val story = byStory && s.story.isNotEmpty()
        ChipRow(Modifier.padding(vertical = 4.dp)) {
            SvChip(stringResource(R.string.series_all), only == null, { only = null })
            listOf("main", "spinoff", "remake").forEach { k ->
                if (s.timeline.any { it.kind == k }) SvChip(kindLabel(k), only == k, { only = if (only == k) null else k }, accent = kindColor(k))
            }
        }
        val base = if (story) s.story.map { id -> s.timeline.firstOrNull { it.id == id } ?: SeriesPoint(id, "main", null) } else s.timeline
        val points = base.filter { only == null || it.kind == only }
        val first = points.firstNotNullOfOrNull { it.year }
        val last = points.lastOrNull { it.year != null }?.year
        if (story) {
            Caption(stringResource(R.string.series_story_note, s.timeline.size - s.story.size), Modifier.padding(horizontal = 20.dp, vertical = 4.dp), maxLines = 3)
        } else if (first != null && last != null) {
            Caption(stringResource(R.string.series_span, first, last, last - first), Modifier.padding(horizontal = 20.dp, vertical = 4.dp), maxLines = 2)
        }
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 32.dp)) {
            items(points.size, key = { points[it].id }) { i ->
                val p = points[i]
                val g = vm.gamesCache[p.id] ?: return@items
                val prevYear = if (story) -1 else points.getOrNull(i - 1)?.year
                val color = kindColor(p.kind)
                val status = vm.library[p.id]?.status
                val isThis = p.id == gameId
                Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min)) {
                    // year + rail
                    Column(Modifier.width(56.dp), horizontalAlignment = Alignment.End) {
                        if (story) Text("${i + 1}", color = if (isThis) Cyan else Ink, fontSize = 15.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 18.dp))
                        else if (p.year != prevYear) Text(p.year?.toString() ?: "—", color = if (isThis) Cyan else Ink, fontSize = 15.sp, fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(top = 18.dp))
                    }
                    Box(Modifier.width(28.dp).fillMaxHeight(), contentAlignment = Alignment.TopCenter) {
                        val lineColor = Stroke
                        Canvas(Modifier.fillMaxSize()) {
                            val x = size.width / 2
                            drawLine(lineColor, Offset(x, if (i == 0) size.height * 0.2f else 0f), Offset(x, if (i == points.lastIndex) size.height * 0.2f else size.height), 4f)
                        }
                        Box(
                            Modifier.padding(top = 20.dp).size(if (isThis) 18.dp else 14.dp).clip(CircleShape)
                                .background(if (status == "completed") color else Bg).border(3.dp, color, CircleShape),
                        )
                    }
                    Row(
                        Modifier.weight(1f).padding(vertical = 6.dp).clip(RoundedCornerShape(16.dp))
                            .background(if (isThis) Cyan.copy(alpha = 0.10f) else Panel)
                            .border(1.dp, if (isThis) Cyan else Stroke, RoundedCornerShape(16.dp))
                            .clickable { if (!isThis) nav.game(p.id) }.padding(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Cover(g.cover, Modifier.width(46.dp).aspectRatio(0.75f), RoundedCornerShape(8.dp))
                        Spacer(Modifier.width(10.dp))
                        Column(Modifier.weight(1f)) {
                            Body(g.name, size = 15.sp, weight = FontWeight.SemiBold, maxLines = 2)
                            Caption(listOfNotNull(kindLabel(p.kind), if (story) p.year?.toString() else null, g.platforms.take(3).joinToString(", ").ifBlank { null }).joinToString(" · "), color = color, maxLines = 1)
                            status?.let { Caption(statusLabel(it), color = statusColor(it), maxLines = 1) }
                        }
                    }
                }
            }
        }
    }
}

/** Statistics: where the player plays — horizontal bars by platform, completed part highlighted. */
@Composable
fun PlatformMapSection(vm: AppViewModel, nav: Nav) {
    var map by remember { mutableStateOf<PlatformMap?>(null) }
    var all by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(Unit) { map = runCatching { vm.api.platformMap() }.getOrNull() }
    val m = map ?: return
    SectionHeader(stringResource(R.string.pmap_title), Modifier.padding(top = 10.dp), count = m.items.size)
    if (m.items.isEmpty()) {
        Caption(stringResource(R.string.pmap_empty), Modifier.padding(horizontal = 20.dp), maxLines = 3)
        return
    }
    if (m.path.isNotEmpty()) {
        Caption(stringResource(R.string.pmap_path_hint), Modifier.padding(horizontal = 20.dp), maxLines = 2)
        LazyRow(contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically) {
            items(m.path.size) { i ->
                val g = m.path[i]
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (i > 0) Text("→", color = Muted, modifier = Modifier.padding(end = 8.dp))
                    Column(Modifier.clip(RoundedCornerShape(14.dp)).background(Panel).border(1.dp, Stroke, RoundedCornerShape(14.dp)).padding(10.dp).widthIn(min = 120.dp)) {
                        Body(stringResource(R.string.pmap_gen, g.generation), size = 14.sp, weight = FontWeight.Bold)
                        Caption(g.platforms.take(3).joinToString(", ") + if (g.platforms.size > 3) "…" else "", color = Ink, maxLines = 1)
                        Caption(stringResource(R.string.pmap_gen_row, g.games, g.completed), maxLines = 1)
                    }
                }
            }
        }
    }
    val max = m.items.maxOf { it.games }.coerceAtLeast(1)
    val shown = if (all) m.items else m.items.take(10)
    Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        shown.forEachIndexed { i, p ->
            Column {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Body(p.platform, Modifier.weight(1f), size = 14.sp, weight = FontWeight.SemiBold, maxLines = 1)
                    Caption(
                        stringResource(R.string.pmap_row, p.games, p.completed) + (if (p.seconds >= 3600) " · " + stringResource(R.string.pmap_hours, hours(p.seconds)) else ""),
                        maxLines = 1,
                    )
                }
                Spacer(Modifier.height(4.dp))
                val color = listOf(Cyan, Purple, Amber, Green, Pink)[i % 5]
                Box(Modifier.fillMaxWidth().height(14.dp).clip(RoundedCornerShape(7.dp)).background(Panel2)) {
                    Box(Modifier.fillMaxWidth(p.games / max.toFloat()).fillMaxHeight().clip(RoundedCornerShape(7.dp)).background(color.copy(alpha = 0.35f)))
                    Box(Modifier.fillMaxWidth(p.completed / max.toFloat()).fillMaxHeight().clip(RoundedCornerShape(7.dp)).background(color))
                }
            }
        }
        if (m.items.size > 10) {
            Text(
                stringResource(if (all) R.string.pmap_less else R.string.pmap_more, m.items.size),
                color = Cyan, fontSize = 14.sp, modifier = Modifier.clickable { all = !all }.padding(vertical = 4.dp),
            )
        }
        Caption(stringResource(R.string.pmap_legend), maxLines = 3)
        if (m.unassigned > 0) Caption(stringResource(R.string.pmap_unassigned, m.unassigned), color = Amber, maxLines = 3)
    }
}
