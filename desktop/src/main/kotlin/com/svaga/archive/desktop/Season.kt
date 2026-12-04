package com.svaga.archive.desktop

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.time.Duration
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

private val SOURCES = mapOf(
    "completed" to "🏁", "quests" to "🎯", "quiz" to "🧩", "achievements" to "🏅",
    "bingo" to "🎱", "days" to "📅", "rated" to "⭐", "comments" to "💬",
)

fun daysLeft(iso: String?): Int? = iso?.let { runCatching { Duration.between(Instant.now(), Instant.parse(it)).toDays().toInt() }.getOrNull() }

fun mskDate(iso: String?): String = iso?.let {
    runCatching { DateTimeFormatter.ofPattern("d.MM.yyyy").withZone(ZoneId.of("Europe/Moscow")).format(Instant.parse(it)) }.getOrNull()
} ?: ""

fun seasonLabel(key: String): String {
    val y = key.take(4).toIntOrNull() ?: return key
    return when (key.substringAfter('-')) {
        "winter" -> L.a("pass_winter", y, (y + 1) % 100)
        "spring" -> L.a("pass_spring", y)
        "summer" -> L.a("pass_summer", y)
        "autumn" -> L.a("pass_autumn", y)
        else -> key
    }
}

fun rewardName(r: SeasonReward): String = when (r.kind) {
    "frame" -> L.a("season_reward_frame", L.a("frame_${r.code}").let { if (it == "frame_${r.code}") r.code else it })
    "background", "bg" -> L.a("season_reward_bg", L.a("bg_${r.code}").let { if (it == "bg_${r.code}") r.code else it })
    "badge" -> L.a("season_reward_badge", L.a("badge_${r.code}").let { if (it == "badge_${r.code}") r.code else it })
    else -> r.code
}

/** Loads something once per screen, with an error state and a retry. */
@Composable
fun <T> rememberLoad(vararg keys: Any?, load: suspend () -> T): Triple<T?, String?, () -> Unit> {
    var value by remember(*keys) { mutableStateOf<T?>(null) }
    var error by remember(*keys) { mutableStateOf<String?>(null) }
    var attempt by remember(*keys) { mutableIntStateOf(0) }
    LaunchedEffect(*keys, attempt) {
        error = null
        try {
            value = load()
        } catch (e: Exception) {
            error = errorText(e)
        }
    }
    return Triple(value, error) { attempt++ }
}

@Composable
fun SeasonScreen(app: AppState) {
    val (s, error, retry) = rememberLoad(L.lang) { app.api.season() }
    Column(Modifier.fillMaxSize()) {
        when {
            s == null && error != null -> ErrorBox(error, retry)
            s == null -> Loading()
            else -> Row(Modifier.fillMaxSize()) {
                Column(Modifier.weight(1.4f).fillMaxHeight().verticalScroll(rememberScrollState()).padding(24.dp)) { SeasonMain(s) }
                Column(Modifier.weight(1f).fillMaxHeight().background(Panel.copy(alpha = 0.5f)).padding(20.dp)) { SeasonTop(app) }
            }
        }
    }
}

@Composable
private fun SeasonMain(s: SeasonPass) {
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(22.dp))
            .background(Brush.linearGradient(listOf(Purple.copy(alpha = 0.45f), Cyan.copy(alpha = 0.25f), Panel)))
            .border(1.dp, Purple.copy(alpha = 0.6f), RoundedCornerShape(22.dp)).padding(22.dp),
    ) {
        Caption(L.a("season_subtitle", seasonLabel(s.season)), color = Color.White.copy(alpha = 0.8f))
        Row(verticalAlignment = Alignment.Bottom) {
            Text("${s.level}", color = Color.White, fontSize = 54.sp, fontWeight = FontWeight.Black)
            Spacer(Modifier.width(10.dp))
            Column(Modifier.padding(bottom = 10.dp)) {
                Body(L.a("season_level_of", s.maxLevel), color = Color.White, weight = FontWeight.SemiBold)
                Caption(L.a("season_xp", s.xp), color = Color.White.copy(alpha = 0.8f))
            }
            Spacer(Modifier.weight(1f))
            daysLeft(s.endsAt)?.let { Pill(L.a("season_days_left", it), Amber, filled = true) }
        }
        Spacer(Modifier.height(10.dp))
        val into = if (s.level >= s.maxLevel) s.levelXp else s.xp % s.levelXp.coerceAtLeast(1)
        ProgressLine(into / s.levelXp.coerceAtLeast(1).toFloat(), Cyan, height = 10.dp)
        Spacer(Modifier.height(8.dp))
        if (s.level >= s.maxLevel) {
            Body(L.a("season_max"), color = Gold, weight = FontWeight.Bold)
            s.bonusToNext?.let { Caption(L.t("bonus_next", s.bonusSp, it) + if (s.bonusGot > 0) " · " + L.t("bonus_got", s.bonusGot) else "", color = Color.White.copy(alpha = 0.85f)) }
        } else {
            Caption(L.a("season_next", (s.levelXp - into).coerceAtLeast(0), s.level + 1), color = Color.White.copy(alpha = 0.85f))
        }
    }
    s.perDay?.let { pd ->
        Spacer(Modifier.height(10.dp))
        Caption(L.t("per_day", pd["completed"] ?: 0, pd["rated"] ?: 0, pd["achievements"] ?: 0, pd["comments"] ?: 0), maxLines = 3)
    }
    SectionTitle(L.a("season_quests"))
    daysLeft(s.weekEndsAt)?.let { Caption(L.a("season_quests_reset", it.coerceAtLeast(1)), Modifier.padding(bottom = 8.dp)) }
    s.quests.forEach { q ->
        Card(Modifier.fillMaxWidth().padding(vertical = 4.dp), padding = 12.dp, border = if (q.done) Green else null) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(q.emoji, fontSize = 22.sp)
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Body(q.title, weight = FontWeight.SemiBold, maxLines = 2)
                    if (!q.done && q.goal > 1) {
                        Spacer(Modifier.height(6.dp))
                        ProgressLine(q.progress / q.goal.toFloat(), Cyan)
                    }
                }
                Spacer(Modifier.width(10.dp))
                if (q.done) Icon(Icons.Filled.CheckCircle, null, tint = Green) else Caption("${q.progress.coerceAtMost(q.goal)}/${q.goal}")
                Spacer(Modifier.width(10.dp))
                Pill("+${q.xp}", Purple)
            }
        }
    }
    SectionTitle(L.a("season_track"))
    s.rewards.forEach { r ->
        Row(Modifier.fillMaxWidth().padding(vertical = 3.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier.size(34.dp).clip(CircleShape).background(if (r.unlocked) Gold.copy(alpha = 0.25f) else Panel2)
                    .border(1.dp, if (r.unlocked) Gold else Stroke, CircleShape),
                contentAlignment = Alignment.Center,
            ) { Text("${r.level}", color = if (r.unlocked) Gold else Muted, fontWeight = FontWeight.Bold, fontSize = 13.sp) }
            Spacer(Modifier.width(12.dp))
            Body(rewardName(r), Modifier.weight(1f), color = if (r.unlocked) Ink else Muted, maxLines = 1)
            if (!r.unlocked) Icon(Icons.Filled.Lock, null, tint = Faint, modifier = Modifier.size(16.dp))
        }
    }
    if (s.sources.isNotEmpty()) {
        SectionTitle(L.a("season_sources"))
        s.sources.forEach { src ->
            Row(Modifier.fillMaxWidth().padding(vertical = 3.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(SOURCES[src.kind] ?: "•", fontSize = 18.sp, modifier = Modifier.width(32.dp))
                Body(if (L.has("season_src_${src.kind}")) L.a("season_src_${src.kind}") else src.kind, Modifier.weight(1f), maxLines = 1)
                Caption("× ${src.count}", Modifier.width(70.dp))
                Body("+${src.xp}", color = Amber, weight = FontWeight.Bold)
            }
        }
    }
}

@Composable
private fun SeasonTop(app: AppState) {
    var friends by remember { mutableStateOf(false) }
    val (top, error, retry) = rememberLoad(friends) { app.api.seasonTop(friends) }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Title(L.a("season_top"), size = 20.sp)
        Spacer(Modifier.weight(1f))
        Chip(L.a("season_top_all"), !friends, { friends = false })
        Spacer(Modifier.width(6.dp))
        Chip(L.a("season_top_friends"), friends, { friends = true })
    }
    Spacer(Modifier.height(10.dp))
    when {
        top == null && error != null -> ErrorBox(error, retry)
        top == null -> Loading()
        top.isEmpty() -> Empty(L.a("season_top_empty"))
        else -> Column(Modifier.verticalScroll(rememberScrollState())) {
            top.forEach { r ->
                Row(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(if (r.me) Cyan.copy(alpha = 0.10f) else Color.Transparent)
                        .clickable { app.open(Screen.User(r.userId)) }.pointerHoverIcon(PointerIcon.Hand).padding(horizontal = 8.dp, vertical = 7.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(when (r.rank) { 1 -> "🥇"; 2 -> "🥈"; 3 -> "🥉"; else -> "${r.rank}" }, color = Muted, fontSize = 15.sp, modifier = Modifier.width(34.dp))
                    Avatar(r.userId, r.avatarVersion, r.name, 32.dp)
                    Spacer(Modifier.width(10.dp))
                    Body(r.name, Modifier.weight(1f), color = if (r.me) Cyan else Ink, weight = FontWeight.SemiBold, maxLines = 1)
                    Caption(L.t("level", r.level), Modifier.padding(end = 10.dp), maxLines = 1)
                    Body("${r.xp}", color = Amber, weight = FontWeight.Bold)
                }
            }
        }
    }
}

@Composable
fun BingoScreen(app: AppState) {
    val (b, error, retry) = rememberLoad(L.lang) { app.api.bingo() }
    var picked by remember { mutableStateOf<BingoCell?>(null) }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(24.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Title(L.a("bingo_title"))
            Spacer(Modifier.width(12.dp))
            b?.let { Caption(L.a("bingo_share_season", seasonLabel(it.season))) }
            Spacer(Modifier.weight(1f))
            b?.let { daysLeft(it.endsAt)?.let { d -> Pill("$d " + L.a("bingo_days_left"), Amber, filled = true) } }
        }
        Spacer(Modifier.height(12.dp))
        when {
            b == null && error != null -> ErrorBox(error, retry)
            b == null -> Loading(Modifier.height(400.dp))
            !b.started -> Body(L.a("bingo_soon_hint"), color = Muted)
            else -> Row {
                val size = kotlin.math.sqrt(b.cells.size.toDouble()).toInt().coerceAtLeast(1)
                Column(Modifier.width(620.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    b.cells.chunked(size).forEach { row ->
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            row.forEach { c -> BingoTile(c, picked?.id == c.id, Modifier.weight(1f)) { picked = c } }
                        }
                    }
                }
                Spacer(Modifier.width(24.dp))
                Column(Modifier.weight(1f)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Card(Modifier.weight(1f), padding = 14.dp) {
                            Text("${b.lines.size}/${b.linesTotal}", color = Gold, fontSize = 28.sp, fontWeight = FontWeight.Black)
                            Caption(L.a("bingo_lines"))
                        }
                        Card(Modifier.weight(1f), padding = 14.dp) {
                            Text("${b.cells.count { it.done }}/${b.cells.size}", color = Cyan, fontSize = 28.sp, fontWeight = FontWeight.Black)
                            Caption(L.a("bingo_cells"))
                        }
                    }
                    Spacer(Modifier.height(14.dp))
                    val c = picked
                    if (c != null) {
                        Card(Modifier.fillMaxWidth(), border = if (c.done) Green else Cyan) {
                            Text(c.emoji, fontSize = 34.sp)
                            Body(c.title, weight = FontWeight.Bold)
                            Spacer(Modifier.height(8.dp))
                            if (c.done) Body(L.a("bingo_done"), color = Green, weight = FontWeight.Bold)
                            else {
                                ProgressLine(c.progress / c.goal.coerceAtLeast(1).toFloat(), Cyan)
                                Spacer(Modifier.height(4.dp))
                                Caption(L.a("bingo_progress", c.progress.coerceAtMost(c.goal), c.goal))
                            }
                        }
                        Spacer(Modifier.height(14.dp))
                    }
                    Caption(L.a("bingo_rules"))
                    b.next?.let { n ->
                        Spacer(Modifier.height(10.dp))
                        Caption(L.a("bingo_next", n.number, seasonLabel(n.season), mskDate(n.startsAt)), maxLines = 4)
                    }
                }
            }
        }
    }
}

@Composable
private fun BingoTile(c: BingoCell, selected: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val shape = RoundedCornerShape(14.dp)
    Column(
        modifier.aspectRatio(1f).clip(shape)
            .background(if (c.done) Brush.linearGradient(listOf(Green.copy(alpha = 0.45f), Cyan.copy(alpha = 0.25f))) else Brush.linearGradient(listOf(Panel2, Panel)))
            .border(if (selected) 2.dp else 1.dp, if (selected) Cyan else if (c.done) Green else Stroke, shape)
            .clickable(onClick = onClick).pointerHoverIcon(PointerIcon.Hand).padding(6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Text(c.emoji, fontSize = 26.sp)
        Text(c.title, color = if (c.done) Ink else Muted, fontSize = 10.sp, maxLines = 3, textAlign = TextAlign.Center, lineHeight = 12.sp)
        if (!c.done && c.goal > 1) Text("${c.progress.coerceAtMost(c.goal)}/${c.goal}", color = Faint, fontSize = 10.sp)
    }
}
