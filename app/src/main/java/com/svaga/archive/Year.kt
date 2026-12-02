package com.svaga.archive

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.CancellationException
import java.time.LocalDate

/** Archive appeared in 2026: no summaries before it. */
const val FIRST_SUMMARY_YEAR = 2026

/** The year shown by default: the past year in January, the current one the rest of the time. */
fun defaultSummaryYear(): Int {
    val now = LocalDate.now()
    return maxOf(FIRST_SUMMARY_YEAR, if (now.monthValue == 1) now.year - 1 else now.year)
}

/** 2026 up to the coming year: the next one is always there as an empty slot. */
fun summaryYears(): List<Int> = (FIRST_SUMMARY_YEAR..maxOf(FIRST_SUMMARY_YEAR, LocalDate.now().year) + 1).toList()

private val MONTHS_SHORT = listOf("Я", "Ф", "М", "А", "М", "И", "И", "А", "С", "О", "Н", "Д")

/** "My year in games": completions by month, platforms, the best games, a card to share. */
@Composable
fun YearScreen(vm: AppViewModel, nav: Nav) {
    val thisYear = LocalDate.now().year
    var year by rememberSaveable { mutableIntStateOf(defaultSummaryYear()) }
    var data by remember { mutableStateOf<YearSummary?>(null) }
    var failed by remember { mutableStateOf(false) }
    var share by remember { mutableStateOf(false) }
    LaunchedEffect(year) {
        data = null
        failed = false
        try {
            val y = vm.api.year(year)
            val missing = (y.games + y.top.map { it.id }).distinct().filter { !vm.gamesCache.containsKey(it) }
            data = y
            missing.chunked(50).forEach { chunk -> vm.api.gamesByIds(chunk).forEach { vm.gamesCache[it.id] = it } }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            failed = true
        }
    }
    Column(Modifier.fillMaxSize().background(Bg)) {
        TopBar(stringResource(R.string.year_title), nav::back, subtitle = year.toString()) {
            if (data != null && (data!!.completed > 0 || data!!.added > 0)) IconBtn(Icons.Filled.Share, { share = true })
        }
        ChipRow(Modifier.padding(vertical = 4.dp)) {
            summaryYears().forEach { y -> SvChip(y.toString(), year == y, { year = y }) }
        }
        val d = data
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(bottom = 24.dp)) {
            when {
                failed -> Caption(stringResource(R.string.year_failed), Modifier.padding(20.dp), maxLines = 4)
                d == null -> Caption(stringResource(R.string.loading), Modifier.padding(20.dp))
                d.year > thisYear -> EmptyState(stringResource(R.string.year_future, d.year), Modifier.padding(top = 24.dp), hint = stringResource(R.string.year_future_hint))
                d.completed == 0 && d.added == 0 -> Caption(stringResource(R.string.year_empty, d.year), Modifier.padding(20.dp), maxLines = 4)
                else -> YearBody(vm, nav, d)
            }
        }
    }
    val d = data
    if (share && d != null) {
        ShareDialog(stringResource(R.string.year_share_text, d.year, d.completed) + " — " + DOWNLOAD_PAGE, { share = false }) {
            YearShareCard(vm, d, vm.displayName)
        }
    }
}

@Composable
private fun YearBody(vm: AppViewModel, nav: Nav, d: YearSummary) {
    // hero
    Column(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp).clip(RoundedCornerShape(24.dp))
            .background(Brush.linearGradient(listOf(Color(0xFF4F7CFF), Color(0xFFB98BFF), Color(0xFFFF6EA9))))
            .padding(20.dp),
    ) {
        Text(stringResource(R.string.year_hero, d.year), color = Color.White.copy(alpha = 0.85f), fontSize = 15.sp)
        Text(d.completed.toString(), color = Color.White, fontSize = 64.sp, fontWeight = FontWeight.Black)
        Text(stringResource(R.string.year_completed_label), color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
        d.bestMonth?.let { m ->
            Spacer(Modifier.height(6.dp))
            Text(stringResource(R.string.year_best_month, monthName(m)), color = Color.White.copy(alpha = 0.9f), fontSize = 14.sp)
        }
    }
    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        StatTile(d.added.toString(), stringResource(R.string.year_added), Modifier.weight(1f), accent = Cyan)
        StatTile(d.rated.toString(), stringResource(R.string.year_rated), Modifier.weight(1f), accent = Amber)
        StatTile(d.activeDays.toString(), stringResource(R.string.year_days), Modifier.weight(1f), accent = Green)
    }
    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        StatTile(d.achievements.toString(), stringResource(R.string.year_achievements), Modifier.weight(1f), accent = Purple)
        StatTile(d.sp.toString(), "SP", Modifier.weight(1f), accent = Pink)
        StatTile(d.dropped.toString(), stringResource(R.string.year_dropped), Modifier.weight(1f), accent = Muted)
    }
    if (d.seconds > 0 || d.genre != null) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            StatTile(if (d.seconds > 0) (d.seconds / 3600).toString() else "—", stringResource(R.string.year_hours), Modifier.weight(1f), accent = Cyan)
            StatTile(d.genre?.let { genreLabel(it) } ?: "—", stringResource(R.string.year_genre), Modifier.weight(2f), accent = Amber)
        }
    }
    d.longest?.let { l ->
        LaunchedEffect(l.id) { vm.ensureGame(l.id) }
        SectionHeader(stringResource(R.string.year_longest), Modifier.padding(top = 10.dp))
        val g = vm.gamesCache[l.id]
        Row(
            Modifier.fillMaxWidth().clickable { nav.game(l.id) }.padding(horizontal = 16.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Cover(g?.cover, Modifier.width(48.dp).aspectRatio(0.75f), RoundedCornerShape(8.dp))
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Body(g?.name ?: l.name ?: "#${l.id}", weight = FontWeight.SemiBold, maxLines = 2)
                Caption(stringResource(R.string.year_longest_hours, l.seconds / 3600))
            }
        }
    }

    SectionHeader(stringResource(R.string.year_by_month), Modifier.padding(top = 10.dp))
    MonthBars(d.months, Modifier.fillMaxWidth().height(150.dp).padding(horizontal = 16.dp))

    if (d.platforms.isNotEmpty()) {
        SectionHeader(stringResource(R.string.year_platforms), Modifier.padding(top = 10.dp))
        val max = d.platforms.maxOf { it.second }.coerceAtLeast(1)
        Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            d.platforms.forEachIndexed { i, (name, n) ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Body(name, Modifier.width(130.dp), size = 14.sp, maxLines = 1)
                    Box(Modifier.weight(1f).height(18.dp).clip(RoundedCornerShape(9.dp)).background(Panel)) {
                        Box(
                            Modifier.fillMaxWidth(n / max.toFloat()).fillMaxHeight().clip(RoundedCornerShape(9.dp))
                                .background(listOf(Cyan, Purple, Pink, Amber, Green)[i % 5]),
                        )
                    }
                    Spacer(Modifier.width(8.dp))
                    Body(n.toString(), size = 14.sp, weight = FontWeight.Bold)
                }
            }
        }
    } else if (d.completed > 0) {
        Caption(stringResource(R.string.year_platforms_hint), Modifier.padding(horizontal = 20.dp, vertical = 8.dp), maxLines = 3)
    }

    if (d.top.isNotEmpty()) {
        SectionHeader(stringResource(R.string.year_top), Modifier.padding(top = 10.dp))
        LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            items(d.top, key = { it.id }) { t ->
                val g = vm.gamesCache[t.id]
                if (g != null) PosterCard(g, { nav.game(t.id) }, myRating = t.rating, width = 124.dp)
            }
        }
    }

    val first = d.first
    val last = d.last
    if (first != null) {
        SectionHeader(stringResource(R.string.year_bookends), Modifier.padding(top = 10.dp))
        Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Body(stringResource(R.string.year_first, vm.gamesCache[first.id]?.name ?: first.name ?: "—"), size = 15.sp, maxLines = 2)
            if (last != null && last.id != first.id) Body(stringResource(R.string.year_last, vm.gamesCache[last.id]?.name ?: last.name ?: "—"), size = 15.sp, maxLines = 2)
            d.decade?.let { Body(stringResource(R.string.year_decade, it), size = 15.sp) }
        }
    }
}

@Composable
private fun MonthBars(months: List<Int>, modifier: Modifier) {
    val max = (months.maxOrNull() ?: 0).coerceAtLeast(1)
    val bar = Cyan
    val empty = Panel
    Column(modifier) {
        Canvas(Modifier.fillMaxWidth().weight(1f)) {
            val w = size.width / 12f
            months.forEachIndexed { i, n ->
                val h = if (n == 0) 6f else (size.height - 4f) * n / max
                drawRoundRect(
                    if (n == 0) empty else bar, Offset(i * w + w * 0.18f, size.height - h), Size(w * 0.64f, h), CornerRadius(8f, 8f),
                )
            }
        }
        Row(Modifier.fillMaxWidth()) {
            MONTHS_SHORT.forEachIndexed { i, m ->
                Text(if (months.getOrElse(i) { 0 } > 0) "$m\n${months[i]}" else m, Modifier.weight(1f), color = Muted, fontSize = 11.sp,
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center, lineHeight = 13.sp)
            }
        }
    }
}

@Composable
private fun monthName(m: Int): String = androidx.compose.ui.res.stringArrayResource(R.array.year_months).getOrElse(m - 1) { "" }

@Composable
fun YearShareCard(vm: AppViewModel, d: YearSummary, name: String) {
    Column(
        Modifier.width(320.dp).clip(RoundedCornerShape(24.dp))
            .background(Brush.verticalGradient(listOf(Color(0xFF241A4A), Color(0xFF0A0C11))))
            .padding(18.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text("SVAGA ARCHIVE", color = Color(0xFF3EE0FF), fontSize = 12.sp, fontFamily = Pixel)
        Spacer(Modifier.height(8.dp))
        Text(stringResource(R.string.year_share_title, d.year), color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.Bold)
        if (name.isNotBlank()) Text(name, color = Color(0xFF9AA3B5), fontSize = 13.sp)
        Spacer(Modifier.height(10.dp))
        Text(d.completed.toString(), color = Color.White, fontSize = 56.sp, fontWeight = FontWeight.Black)
        Text(stringResource(R.string.year_completed_label), color = Color(0xFFB98BFF), fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.height(10.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            d.top.take(3).forEach { t ->
                val g = vm.gamesCache[t.id]
                Box(Modifier.weight(1f).aspectRatio(0.75f).clip(RoundedCornerShape(10.dp)).background(Color.White.copy(alpha = 0.08f))) {
                    if (g != null) Cover(g.cover, Modifier.fillMaxSize())
                }
            }
        }
        Spacer(Modifier.height(10.dp))
        val line = listOfNotNull(
            d.platforms.firstOrNull()?.let { stringResource(R.string.year_share_platform, it.first) },
            d.decade?.let { stringResource(R.string.year_decade, it) },
        ).joinToString(" · ")
        if (line.isNotBlank()) Text(line, color = Color.White, fontSize = 13.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
        if (d.seconds >= 3600 || d.genre != null) {
            val extra = listOfNotNull(
                if (d.seconds >= 3600) stringResource(R.string.year_share_hours, d.seconds / 3600) else null,
                d.genre?.let { stringResource(R.string.year_share_genre, genreLabel(it)) },
            ).joinToString(" · ")
            Text(extra, color = Color.White, fontSize = 13.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
        Text(stringResource(R.string.year_share_stats, d.added, d.rated, d.achievements), color = Color(0xFF9AA3B5), fontSize = 12.sp)
    }
}
