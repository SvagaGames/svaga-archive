package com.svaga.archive.desktop

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.TextStyle
import java.util.Locale

private val MSK = ZoneId.of("Europe/Moscow")

/** The completion diary: every completed game by month, plus stats by genre, series and platform. */
@Composable
fun DiaryScreen(app: AppState) {
    val now = maxOf(2026, LocalDate.now().year)
    var year by remember { mutableStateOf<Int?>(null) }
    var stats by remember { mutableStateOf(false) }
    val (d, error, retry) = rememberLoad(year) { app.api.diary(year) }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(24.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Title(L.a("diary_title"))
            Spacer(Modifier.weight(1f))
            Chip(L.a("diary_all"), year == null, { year = null }); Spacer(Modifier.width(6.dp))
            (2026..now + 1).forEach { yy -> Chip("$yy", year == yy, { year = yy }); Spacer(Modifier.width(6.dp)) }
        }
        Spacer(Modifier.height(14.dp))
        when {
            d == null && error != null -> ErrorBox(error, retry, Modifier.height(300.dp))
            d == null -> Loading(Modifier.height(300.dp))
            d.total == 0 -> { Body(L.a("diary_empty")); Caption(L.a("diary_hint")) }
            else -> {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    DStat("${d.total}", L.a("diary_total"), Green, Modifier.weight(1f))
                    DStat(d.avgRating?.let { "%.1f".format(it) } ?: "—", L.a("diary_avg"), Amber, Modifier.weight(1f))
                    DStat("${d.seconds / 3600}", L.a("diary_hours"), Cyan, Modifier.weight(1f))
                }
                Spacer(Modifier.height(12.dp))
                Row {
                    Chip(L.a("diary_tab_list"), !stats, { stats = false }); Spacer(Modifier.width(6.dp))
                    Chip(L.a("diary_tab_stats"), stats, { stats = true })
                }
                if (!stats) {
                    d.entries.groupBy { e -> e.completedAt?.let { runCatching { Instant.parse(it).atZone(MSK).let { z -> z.year * 100 + z.monthValue } }.getOrNull() } ?: 0 }
                        .forEach { (k, list) ->
                            val title = if (k == 0) "—" else java.time.Month.of(k % 100).getDisplayName(TextStyle.FULL_STANDALONE, Locale.forLanguageTag(L.lang))
                                .replaceFirstChar { it.uppercase() } + " " + k / 100
                            SectionTitle("$title · ${list.size}")
                            list.forEach { e -> DiaryRow(app, e) }
                        }
                } else {
                    DStats(L.a("diary_genres"), d.byGenre, Purple) { null }
                    DStats(L.a("diary_series"), d.bySeries, Pink) { s -> s.gameId?.let { { app.open(Screen.SeriesPage(it)) } } }
                    DStats(L.a("diary_platforms"), d.byPlatform, Cyan) { null }
                }
            }
        }
    }
}

@Composable
private fun DStat(v: String, label: String, c: Color, m: Modifier) = Card(m, padding = 12.dp) {
    Text(v, color = c, fontSize = 26.sp, fontWeight = FontWeight.Black)
    Caption(label)
}

@Composable
private fun DiaryRow(app: AppState, e: DiaryEntry) {
    val day = e.completedAt?.let { runCatching { Instant.parse(it).atZone(MSK).toLocalDate() }.getOrNull() }
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).clickable { app.open(Screen.GamePage(e.id)) }.pointerHoverIcon(PointerIcon.Hand)
            .padding(horizontal = 8.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Body(e.name ?: "#${e.id}", weight = FontWeight.SemiBold, maxLines = 1)
            Caption(listOfNotNull(day?.let { "%02d.%02d".format(it.dayOfMonth, it.monthValue) }, e.platform, e.releaseYear?.toString(),
                if (e.seconds >= 3600) "${e.seconds / 3600} ${if (L.ru) "ч" else "h"}" else null, e.genres.takeIf { it.isNotEmpty() }?.joinToString(", ")).joinToString(" · "), maxLines = 1)
            e.note?.let { Caption("“$it”", color = Ink.copy(alpha = 0.8f), maxLines = 2) }
        }
        e.rating?.let { Pill("★ $it", Amber) }
    }
}

@Composable
private fun DStats(title: String, rows: List<DiaryStat>, color: Color, link: (DiaryStat) -> (() -> Unit)?) {
    if (rows.isEmpty()) return
    SectionTitle(title)
    val max = rows.maxOf { it.count }.coerceAtLeast(1)
    Card(Modifier.fillMaxWidth()) {
        rows.forEach { r ->
            val go = link(r)
            Column(Modifier.fillMaxWidth().then(if (go != null) Modifier.clickable(onClick = go).pointerHoverIcon(PointerIcon.Hand) else Modifier).padding(vertical = 5.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Body(r.name, Modifier.weight(1f), size = 14.sp, maxLines = 1, color = if (go != null) Cyan else Ink)
                    r.avgRating?.let { Caption("★ %.1f".format(it), color = Amber); Spacer(Modifier.width(10.dp)) }
                    Text("${r.count}", color = color, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                }
                Spacer(Modifier.height(4.dp))
                ProgressLine(r.count.toFloat() / max, color)
            }
        }
    }
}

/** RA achievements by console. */
@Composable
fun RaConsoles(list: List<RaConsole>) {
    if (list.isEmpty()) return
    SectionTitle(L.a("ra_by_console"))
    list.take(8).forEach { c ->
        Column(Modifier.padding(vertical = 4.dp)) {
            Row { Body(c.console, Modifier.weight(1f), size = 14.sp, maxLines = 1); Caption(L.a("ra_console_line", c.games, c.beaten, c.mastered)) }
            Spacer(Modifier.height(3.dp))
            ProgressLine(c.earned / c.total.coerceAtLeast(1).toFloat(), if (c.mastered > 0) Gold else Cyan)
        }
    }
}

/** One RA game opened under its row: every achievement, earned or not, with rarity. */
@Composable
fun RaGameDetails(app: AppState, raId: Int) {
    val (g, error, retry) = rememberLoad(raId) { app.api.raGame(raId) }
    Column(Modifier.fillMaxWidth().padding(start = 44.dp, top = 4.dp, bottom = 10.dp)) {
        when {
            g == null && error != null -> ErrorBox(error, retry, Modifier.height(120.dp))
            g == null -> Loading(Modifier.height(80.dp))
            else -> {
                Caption(L.a("ra_points_of", g.earned, g.total, g.pointsEarned, g.points) + if (g.players > 0) " · " + L.a("ra_players", g.players) else "")
                g.achievements.forEach { a ->
                    Row(Modifier.padding(vertical = 3.dp).alpha(if (a.earned) 1f else 0.55f), verticalAlignment = Alignment.CenterVertically) {
                        a.badge?.let { Box(Modifier.size(32.dp).clip(RoundedCornerShape(6.dp))) { NetImage(it, Modifier.fillMaxSize()) } }
                        Spacer(Modifier.width(8.dp))
                        Column(Modifier.weight(1f)) {
                            Body(a.title, size = 14.sp, weight = FontWeight.SemiBold, maxLines = 1)
                            Caption(listOfNotNull(a.description, a.rarity?.let { L.a("ra_rarity", "%.1f".format(it)) },
                                if (a.earned) a.at?.take(10) else L.a("ra_locked")).joinToString(" · "), maxLines = 2)
                        }
                        Pill("${a.points}", if (a.hardcore) Gold else if (a.earned) Cyan else Faint)
                    }
                }
            }
        }
    }
}
