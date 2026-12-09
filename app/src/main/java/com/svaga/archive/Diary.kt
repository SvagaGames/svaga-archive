package com.svaga.archive

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringArrayResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import kotlinx.coroutines.CancellationException
import java.time.Instant
import java.time.ZoneId

private val MSK = ZoneId.of("Europe/Moscow")

/** The completion diary: every completed game by month, with stats by genre, series and platform. */
@Composable
fun DiaryScreen(vm: AppViewModel, nav: Nav) {
    var year by rememberSaveable { mutableStateOf<Int?>(null) }
    var data by remember { mutableStateOf<Diary?>(null) }
    var failed by remember { mutableStateOf(false) }
    var tab by rememberSaveable { mutableIntStateOf(0) }
    LaunchedEffect(year) {
        data = null
        failed = false
        try { data = vm.api.diary(year) } catch (e: CancellationException) { throw e } catch (e: Exception) { failed = true }
    }
    val months = stringArrayResource(R.array.year_months)
    Column(Modifier.fillMaxSize().background(Bg)) {
        TopBar(stringResource(R.string.diary_title), nav::back, subtitle = year?.toString() ?: stringResource(R.string.diary_all))
        ChipRow(Modifier.padding(vertical = 4.dp)) {
            SvChip(stringResource(R.string.diary_all), year == null, { year = null })
            summaryYears().forEach { y -> SvChip(y.toString(), year == y, { year = y }) }
        }
        val d = data
        when {
            failed -> Caption(stringResource(R.string.year_failed), Modifier.padding(20.dp), maxLines = 4)
            d == null -> Caption(stringResource(R.string.loading), Modifier.padding(20.dp))
            d.total == 0 -> EmptyState(stringResource(R.string.diary_empty), Modifier.padding(top = 24.dp), hint = stringResource(R.string.diary_hint))
            else -> LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(bottom = 24.dp)) {
                item {
                    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        StatTile(d.total.toString(), stringResource(R.string.diary_total), Modifier.weight(1f), accent = Green)
                        StatTile(d.avgRating?.let { "%.1f".format(it) } ?: "—", stringResource(R.string.diary_avg), Modifier.weight(1f), accent = Amber)
                        StatTile((d.seconds / 3600).toString(), stringResource(R.string.diary_hours), Modifier.weight(1f), accent = Cyan)
                    }
                    UnderlineTabs(
                        listOf(stringResource(R.string.diary_tab_list), stringResource(R.string.diary_tab_stats)), tab, { tab = it },
                        Modifier.padding(horizontal = 16.dp),
                    )
                }
                if (tab == 0) {
                    val groups = d.entries.groupBy { e ->
                        e.completedAt?.let { runCatching { Instant.parse(it).atZone(MSK).let { z -> z.year * 100 + z.monthValue } }.getOrNull() } ?: 0
                    }
                    groups.forEach { (key, list) ->
                        item(key = "m$key") {
                            val title = if (key == 0) "—" else months.getOrElse(key % 100 - 1) { "" } + " " + key / 100
                            SectionHeader(title, Modifier.padding(top = 10.dp), count = list.size)
                        }
                        items(list, key = { "e" + it.id }) { e -> DiaryRow(e) { nav.game(e.id) } }
                    }
                } else {
                    item { DiaryStats(stringResource(R.string.diary_genres), d.byGenre, Purple) }
                    item { DiaryStats(stringResource(R.string.diary_series), d.bySeries, Pink) { s -> s.gameId?.let { nav.go(Routes.series(it)) } } }
                    item { DiaryStats(stringResource(R.string.diary_platforms), d.byPlatform, Cyan) }
                }
            }
        }
    }
}

@Composable
private fun DiaryRow(e: DiaryEntry, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(44.dp, 58.dp).clip(RoundedCornerShape(8.dp)).background(Panel2)) {
            AsyncImage(e.cover, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Body(e.name ?: "#${e.id}", weight = FontWeight.SemiBold, maxLines = 1, size = 15.sp)
            val day = e.completedAt?.let { runCatching { Instant.parse(it).atZone(MSK).toLocalDate() }.getOrNull() }
            Caption(listOfNotNull(day?.let { "%02d.%02d".format(it.dayOfMonth, it.monthValue) }, e.platform, e.releaseYear?.toString(),
                if (e.seconds >= 60) hoursText(e.seconds) else null).joinToString(" · "), maxLines = 1)
            if (e.genres.isNotEmpty()) Caption(e.genres.joinToString(", "), maxLines = 1, color = Faint)
            e.note?.let { Caption("“$it”", maxLines = 2, color = Ink.copy(alpha = 0.8f)) }
        }
        e.rating?.let {
            Spacer(Modifier.width(8.dp))
            Pill("★ $it", Amber)
        }
    }
}

@Composable
private fun DiaryStats(title: String, rows: List<DiaryStat>, color: Color, onClick: ((DiaryStat) -> Unit)? = null) {
    if (rows.isEmpty()) return
    SectionHeader(title, Modifier.padding(top = 12.dp))
    val max = rows.maxOf { it.count }.coerceAtLeast(1)
    SvCard(Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
        rows.forEach { r ->
            Column(
                Modifier.fillMaxWidth().then(if (onClick != null && r.gameId != null) Modifier.clickable { onClick(r) } else Modifier).padding(vertical = 5.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Body(r.name, Modifier.weight(1f), size = 14.sp, maxLines = 1)
                    r.avgRating?.let { Caption("★ %.1f".format(it), color = Amber); Spacer(Modifier.width(10.dp)) }
                    Text(r.count.toString(), color = color, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                }
                Spacer(Modifier.height(4.dp))
                ProgressLine(r.count.toFloat() / max, color)
            }
        }
    }
}

/** One RetroAchievements game in detail: every achievement, earned or not, with points and how rare it is. */
@Composable
fun RaGameSheet(vm: AppViewModel, raId: Int, userId: String? = null, onClose: () -> Unit) {
    var d by remember { mutableStateOf<RaGameDetail?>(null) }
    var failed by remember { mutableStateOf(false) }
    LaunchedEffect(raId) {
        try { d = vm.api.raGame(raId, userId) } catch (e: CancellationException) { throw e } catch (e: Exception) { failed = true }
    }
    AlertDialog(
        onDismissRequest = onClose, containerColor = Panel,
        confirmButton = { TextButton(onClose) { Text(stringResource(R.string.close), color = Cyan) } },
        title = { Text(d?.title ?: stringResource(R.string.loading), color = Ink, fontSize = 18.sp, fontWeight = FontWeight.Bold, maxLines = 2) },
        text = {
            val g = d
            when {
                failed -> Caption(stringResource(R.string.year_failed), maxLines = 3)
                g == null -> Caption(stringResource(R.string.loading))
                else -> LazyColumn(Modifier.heightIn(max = 480.dp)) {
                    item {
                        Caption(listOfNotNull(g.console, g.released?.take(4), g.developer, g.genre).joinToString(" · "), maxLines = 2)
                        Spacer(Modifier.height(8.dp))
                        Body(stringResource(R.string.ra_points_of, g.earned, g.total, g.pointsEarned, g.points), size = 14.sp)
                        if (g.players > 0) Caption(stringResource(R.string.ra_players, g.players))
                        Spacer(Modifier.height(6.dp))
                        ProgressLine(if (g.total > 0) g.earned.toFloat() / g.total else 0f, if (g.earned == g.total && g.total > 0) Amber else Cyan)
                        Spacer(Modifier.height(8.dp))
                    }
                    items(g.achievements, key = { it.id }) { a ->
                        Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                            Box(
                                Modifier.size(40.dp).clip(RoundedCornerShape(8.dp)).background(Panel2)
                                    .border(if (a.hardcore) 2.dp else 0.dp, RaGold, RoundedCornerShape(8.dp)),
                            ) {
                                AsyncImage(a.badge, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop, alpha = if (a.earned) 1f else 0.35f)
                            }
                            Spacer(Modifier.width(10.dp))
                            Column(Modifier.weight(1f)) {
                                Body(a.title, weight = FontWeight.SemiBold, size = 14.sp, maxLines = 1, color = if (a.earned) Ink else Muted)
                                Caption(a.description, maxLines = 2)
                                Caption(listOfNotNull(
                                    a.rarity?.let { stringResource(R.string.ra_rarity, "%.1f".format(it)) },
                                    if (a.earned) a.at?.take(10) else stringResource(R.string.ra_locked),
                                ).joinToString(" · "), maxLines = 1, color = Faint)
                            }
                            Text("${a.points}", color = if (a.earned) RaGold else Faint, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                        }
                    }
                }
            }
        },
    )
}

/** Achievements by console, at the top of the RetroAchievements screen. */
@Composable
fun RaConsoles(list: List<RaConsole>) {
    if (list.isEmpty()) return
    SectionHeader(stringResource(R.string.ra_by_console), Modifier.padding(top = 8.dp))
    SvCard(Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
        list.take(8).forEach { c ->
            Column(Modifier.padding(vertical = 5.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Body(c.console, Modifier.weight(1f), size = 14.sp, maxLines = 1)
                    Caption(stringResource(R.string.ra_console_line, c.games, c.beaten, c.mastered))
                }
                Spacer(Modifier.height(4.dp))
                ProgressLine(if (c.total > 0) c.earned.toFloat() / c.total else 0f, if (c.mastered > 0) Amber else Cyan)
            }
        }
    }
}
