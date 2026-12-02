package com.svaga.archive

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.text.NumberFormat
import java.util.Locale

// =====================================================================
// Svaga Archive statistics: the catalog and the whole community
// =====================================================================

private fun full(n: Long): String = NumberFormat.getIntegerInstance(Locale.getDefault()).format(n)
private fun full(n: Int): String = full(n.toLong())

/** 393 012 000 seconds -> "12 лет, 5 месяцев, 3 дня" (a year is 365 days, a month 30). */
@Composable
private fun longTime(seconds: Long): String {
    val res = LocalContext.current.resources
    var days = seconds / 86400
    val y = days / 365; days -= y * 365
    val m = days / 30; days -= m * 30
    val parts = buildList {
        if (y > 0) add(res.getQuantityString(R.plurals.years_count, y.toInt(), y.toInt()))
        if (m > 0) add(res.getQuantityString(R.plurals.months_count, m.toInt(), m.toInt()))
        if (days > 0 || (y == 0L && m == 0L)) add(res.getQuantityString(R.plurals.days_count, days.toInt(), days.toInt()))
    }
    return parts.joinToString(", ")
}

@Composable
private fun hoursOf(seconds: Long): String = stringResource(R.string.cs_hours, full(seconds / 3600))

@Composable
fun CommunityStatsScreen(vm: AppViewModel, nav: Nav) {
    val ex = vm.extras
    LaunchedEffect(Unit) { ex.loadCommunity() }
    val s = ex.community
    Column(Modifier.fillMaxSize().background(Bg)) {
        TopBar(stringResource(R.string.cs_title), nav::back, subtitle = stringResource(R.string.cs_subtitle))
        when {
            s == null && ex.communityError != null -> { ErrorState(stringResource(ex.communityError!!), { ex.loadCommunity() }); return@Column }
            s == null -> { LoadingBox(); return@Column }
        }
        s!!
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
            TimeHero(s)

            // ----- the catalog -----
            SectionHeader(stringResource(R.string.cs_catalog), Modifier.padding(top = 8.dp))
            Caption(stringResource(R.string.cs_catalog_hint), Modifier.padding(horizontal = 20.dp), maxLines = 3)
            Spacer(Modifier.height(8.dp))
            TileRow(
                (s.catalogGames?.let { full(it) } ?: "—") to R.string.cs_catalog_games,
                (s.platforms?.let { full(it) } ?: "—") to R.string.cs_platforms,
                accent = Cyan,
            )
            if (s.byPlatform.isNotEmpty()) {
                Spacer(Modifier.height(10.dp))
                BarList(s.byPlatform.map { it.name to it.games.toLong() }, Cyan) { full(it) }
            }

            // ----- the community tracker -----
            SectionHeader(stringResource(R.string.cs_tracker), Modifier.padding(top = 12.dp))
            Caption(stringResource(R.string.cs_tracker_hint), Modifier.padding(horizontal = 20.dp), maxLines = 3)
            Spacer(Modifier.height(8.dp))
            TileRow(full(s.users) to R.string.cs_users, full(s.added) to R.string.cs_added, accent = Ink)
            TileRow(full(s.unique) to R.string.cs_unique, full(s.completed) to R.string.cs_completed, accent = Green)
            TileRow(full(s.playing) to R.string.cs_playing, full(s.backlog) to R.string.cs_backlog, accent = Amber)
            TileRow(full(s.ratings) to R.string.cs_ratings, full(s.notes) to R.string.cs_notes, accent = Purple)
            TileRow(full(s.reviews) to R.string.cs_reviews, full(s.dropped) to R.string.cs_dropped, accent = Muted)
            if (s.newUsers30 > 0) Caption(stringResource(R.string.cs_new_users, full(s.newUsers30)), Modifier.padding(horizontal = 20.dp, vertical = 4.dp))

            // ----- popular games -----
            if (s.topGames.isNotEmpty()) {
                SectionHeader(stringResource(R.string.cs_top_games), Modifier.padding(top = 12.dp))
                s.topGames.forEachIndexed { i, g ->
                    GameLine(i + 1, g, stringResource(R.string.cs_in_libraries, full(g.count)) +
                        if (g.completed > 0) " · " + stringResource(R.string.cs_completed_n, full(g.completed)) else "") { nav.game(g.id) }
                }
            }
            s.longest?.let { g ->
                SectionHeader(stringResource(R.string.cs_longest), Modifier.padding(top = 12.dp))
                GameLine(null, g, hoursOf(g.seconds) + " · " + stringResource(R.string.cs_players_n, full(g.players))) { nav.game(g.id) }
            }

            // ----- popular platforms -----
            if (s.topPlatforms.isNotEmpty()) {
                SectionHeader(stringResource(R.string.cs_top_platforms), Modifier.padding(top = 12.dp))
                Caption(stringResource(R.string.cs_top_platforms_hint), Modifier.padding(horizontal = 20.dp), maxLines = 2)
                Spacer(Modifier.height(8.dp))
                BarList(s.topPlatforms.map { it.name to it.users.toLong() }, Green) { stringResource(R.string.cs_players_n, full(it)) }
            }

            // ----- people -----
            if (s.topHours.isNotEmpty()) {
                SectionHeader(stringResource(R.string.cs_top_hours), Modifier.padding(top = 12.dp))
                s.topHours.forEachIndexed { i, p -> PersonLine(i + 1, p, hoursOf(p.value)) { nav.user(p.id) } }
            }
            if (s.topActive.isNotEmpty()) {
                SectionHeader(stringResource(R.string.cs_top_active), Modifier.padding(top = 12.dp))
                Caption(stringResource(R.string.cs_top_active_hint), Modifier.padding(horizontal = 20.dp))
                s.topActive.forEachIndexed { i, p -> PersonLine(i + 1, p, stringResource(R.string.cs_days_n, p.value.toInt())) { nav.user(p.id) } }
            }

            // ----- by year and growth -----
            if (s.years.isNotEmpty()) {
                SectionHeader(stringResource(R.string.cs_years), Modifier.padding(top = 12.dp))
                YearsTable(s.years)
            }
            if (s.months.any { it.users > 0 || it.completed > 0 }) {
                SectionHeader(stringResource(R.string.cs_growth), Modifier.padding(top = 12.dp))
                MonthBars(s.months.map { it.month to it.users.toLong() }, Cyan, stringResource(R.string.cs_growth_users))
                Spacer(Modifier.height(10.dp))
                MonthBars(s.months.map { it.month to it.completed.toLong() }, Green, stringResource(R.string.cs_growth_completed))
            }
            Caption(stringResource(R.string.cs_updated), Modifier.padding(20.dp), maxLines = 3)
            Spacer(Modifier.height(BottomBarSpace))
        }
    }
}

@Composable
private fun TimeHero(s: CommunityStats) {
    val shape = RoundedCornerShape(22.dp)
    Column(
        Modifier.padding(16.dp, 4.dp).fillMaxWidth().clip(shape)
            .background(Brush.linearGradient(listOf(Cyan.copy(alpha = 0.28f), Purple.copy(alpha = 0.16f), Panel)))
            .border(1.dp, Cyan.copy(alpha = 0.5f), shape).padding(18.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(stringResource(R.string.cs_time_q), color = Muted, fontSize = 14.sp, textAlign = TextAlign.Center)
        Spacer(Modifier.height(8.dp))
        Text(longTime(s.seconds), color = Ink, fontSize = 26.sp, fontWeight = FontWeight.Black, textAlign = TextAlign.Center, lineHeight = 30.sp)
        Spacer(Modifier.height(4.dp))
        Text(hoursOf(s.seconds), color = Cyan, fontSize = 16.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(12.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
            MiniStat(full(s.players), stringResource(R.string.cs_time_players))
            MiniStat(if (s.players > 0) longTime(s.perPlayer) else "—", stringResource(R.string.cs_time_avg))
        }
        Spacer(Modifier.height(10.dp))
        Caption(stringResource(R.string.cs_time_hint), maxLines = 4)
    }
}

@Composable
private fun MiniStat(value: String, label: String) {
    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.widthIn(max = 170.dp)) {
        Text(value, color = Ink, fontSize = 16.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
        Text(label, color = Muted, fontSize = 12.sp, textAlign = TextAlign.Center)
    }
}

@Composable
private fun TileRow(a: Pair<String, Int>, b: Pair<String, Int>, accent: Color) {
    Row(Modifier.padding(horizontal = 16.dp, vertical = 5.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        StatTile(a.first, stringResource(a.second), Modifier.weight(1f), accent = accent)
        StatTile(b.first, stringResource(b.second), Modifier.weight(1f), accent = accent)
    }
}

@Composable
private fun BarList(rows: List<Pair<String, Long>>, color: Color, value: @Composable (Long) -> String) {
    val max = rows.maxOfOrNull { it.second }?.coerceAtLeast(1) ?: 1
    Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        rows.forEach { (name, n) ->
            Column {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Body(name, Modifier.weight(1f), size = 14.sp, maxLines = 1)
                    Text(value(n), color = Muted, fontSize = 13.sp)
                }
                Spacer(Modifier.height(3.dp))
                ProgressLine(n.toFloat() / max, color)
            }
        }
    }
}

@Composable
private fun GameLine(rank: Int?, g: StatGame, sub: String, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (rank != null) {
            Box(Modifier.width(34.dp), contentAlignment = Alignment.Center) {
                val medal = when (rank) { 1 -> "🥇"; 2 -> "🥈"; 3 -> "🥉"; else -> null }
                if (medal != null) Text(medal, fontSize = 22.sp) else Text("#$rank", color = Muted, fontSize = 14.sp, fontWeight = FontWeight.Bold)
            }
            Spacer(Modifier.width(6.dp))
        }
        Cover(g.cover, Modifier.width(42.dp).height(56.dp))
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Body(g.name, weight = FontWeight.SemiBold, maxLines = 2)
            Caption(sub, maxLines = 1)
        }
    }
}

@Composable
private fun PersonLine(rank: Int, p: StatPerson, value: String, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.width(34.dp), contentAlignment = Alignment.Center) {
            val medal = when (rank) { 1 -> "🥇"; 2 -> "🥈"; 3 -> "🥉"; else -> null }
            if (medal != null) Text(medal, fontSize = 22.sp) else Text("#$rank", color = Muted, fontSize = 14.sp, fontWeight = FontWeight.Bold)
        }
        Spacer(Modifier.width(6.dp))
        Avatar(p.id, p.avatarVersion, p.name, 40.dp, ring = rank <= 3)
        Spacer(Modifier.width(12.dp))
        Body(p.name, Modifier.weight(1f), weight = FontWeight.SemiBold, maxLines = 1)
        Text(value, color = if (rank <= 3) Amber else Ink, fontSize = 15.sp, fontWeight = FontWeight.Bold)
    }
}

@Composable
private fun YearsTable(years: List<StatYear>) {
    SvCard(Modifier.fillMaxWidth().padding(horizontal = 16.dp), padding = 12.dp) {
        Row {
            Text(stringResource(R.string.cs_year), color = Muted, fontSize = 12.sp, modifier = Modifier.weight(0.8f))
            Text(stringResource(R.string.cs_added), color = Muted, fontSize = 12.sp, modifier = Modifier.weight(1f), textAlign = TextAlign.End)
            Text(stringResource(R.string.cs_completed), color = Muted, fontSize = 12.sp, modifier = Modifier.weight(1f), textAlign = TextAlign.End)
            Text(stringResource(R.string.cs_new_players), color = Muted, fontSize = 12.sp, modifier = Modifier.weight(1f), textAlign = TextAlign.End)
        }
        years.reversed().forEach { y ->
            Spacer(Modifier.height(8.dp))
            Row {
                Text(y.year.toString(), color = Ink, fontSize = 15.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(0.8f))
                Text(full(y.added), color = Ink, fontSize = 15.sp, modifier = Modifier.weight(1f), textAlign = TextAlign.End)
                Text(full(y.completed), color = Green, fontSize = 15.sp, modifier = Modifier.weight(1f), textAlign = TextAlign.End)
                Text(full(y.users), color = Cyan, fontSize = 15.sp, modifier = Modifier.weight(1f), textAlign = TextAlign.End)
            }
        }
    }
}

/** Twelve bars, one per month, with the month number under each. */
@Composable
private fun MonthBars(rows: List<Pair<String, Long>>, color: Color, title: String) {
    val max = rows.maxOfOrNull { it.second }?.coerceAtLeast(1) ?: 1
    SvCard(Modifier.fillMaxWidth().padding(horizontal = 16.dp), padding = 12.dp) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Body(title, Modifier.weight(1f), size = 14.sp, weight = FontWeight.SemiBold)
            Text(full(rows.lastOrNull()?.second ?: 0), color = color, fontSize = 14.sp, fontWeight = FontWeight.Bold)
        }
        Spacer(Modifier.height(10.dp))
        Row(Modifier.fillMaxWidth().height(90.dp), verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            rows.forEach { (_, n) ->
                Box(
                    Modifier.weight(1f).fillMaxHeight((n.toFloat() / max).coerceIn(0.03f, 1f))
                        .clip(RoundedCornerShape(topStart = 4.dp, topEnd = 4.dp)).background(if (n > 0) color else Panel2),
                )
            }
        }
        Spacer(Modifier.height(4.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            rows.forEach { (m, _) ->
                Text(m.takeLast(2).trimStart('0'), color = Faint, fontSize = 10.sp, modifier = Modifier.weight(1f), textAlign = TextAlign.Center)
            }
        }
    }
}
