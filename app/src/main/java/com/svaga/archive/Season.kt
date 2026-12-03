package com.svaga.archive

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.time.Instant
import java.time.temporal.ChronoUnit

private val SeasonBrush get() = Brush.linearGradient(listOf(Color(0xFF3EE0FF), Color(0xFF4F7CFF), Color(0xFFB98BFF)))

/** Waits until the season is over and loads again: the next season starts at that very moment. */
@Composable
internal fun ReloadWhenSeasonEnds(endsAt: String?, reload: () -> Unit) {
    LaunchedEffect(endsAt) {
        val end = endsAt?.let { runCatching { Instant.parse(it).toEpochMilli() }.getOrNull() } ?: return@LaunchedEffect
        val wait = end - System.currentTimeMillis()
        if (wait > 6L * 3600 * 1000) return@LaunchedEffect
        kotlinx.coroutines.delay(wait.coerceAtLeast(0) + 5000)
        reload()
    }
}

/** "Next: season 2 · Spring 2027 starts right after this one, on 1 March." */
@Composable
internal fun NextSeasonLine(next: NextSeason?, modifier: Modifier = Modifier, bingo: Boolean = false) {
    next ?: return
    Caption(
        stringResource(if (bingo) R.string.bingo_next else R.string.pass_next, next.number, seasonLabel(next.season), dayMonth(next.startsAt)),
        modifier, maxLines = 3,
    )
}

internal fun daysUntil(iso: String): Long? =
    runCatching { ChronoUnit.HOURS.between(Instant.now(), Instant.parse(iso)).coerceAtLeast(0) }.getOrNull()?.let { (it + 23) / 24 }

/** "2026-winter" -> "Зима 2026/27", "2027-spring" -> "Весна 2027" */
@Composable
internal fun seasonLabel(key: String): String {
    val y = key.take(4).toIntOrNull() ?: return key
    return when (key.substringAfter('-')) {
        "winter" -> stringResource(R.string.pass_winter, y, (y + 1) % 100)
        "spring" -> stringResource(R.string.pass_spring, y)
        "summer" -> stringResource(R.string.pass_summer, y)
        "autumn" -> stringResource(R.string.pass_autumn, y)
        else -> key
    }
}

private fun seasonEmoji(key: String) = when (key.substringAfter('-')) { "winter" -> "❄️"; "spring" -> "🌱"; "summer" -> "☀️"; else -> "🍂" }

/** "1 декабря" */
internal fun dayMonth(iso: String): String = runCatching {
    java.time.format.DateTimeFormatter.ofPattern("d MMMM", java.util.Locale.getDefault())
        .format(Instant.parse(iso).atZone(java.time.ZoneId.of("Europe/Moscow")))
}.getOrDefault("")

@Composable
fun SeasonTile(vm: AppViewModel, nav: Nav, modifier: Modifier = Modifier) {
    val s = vm.flair.season
    LaunchedEffect(Unit) {
        val cur = vm.flair.season
        val over = cur != null && runCatching { Instant.parse(cur.endsAt).isBefore(Instant.now()) }.getOrDefault(false)
        if (cur == null || over) vm.flair.loadSeason(fresh = over)
    }
    ReloadWhenSeasonEnds(s?.endsAt) { vm.flair.loadSeason(fresh = true) }
    val shape = RoundedCornerShape(20.dp)
    Row(
        modifier.clip(shape).background(Brush.linearGradient(listOf(Color(0xFF4F7CFF).copy(alpha = 0.32f), Color(0xFFB98BFF).copy(alpha = 0.14f), Panel)))
            .border(1.dp, Color(0xFF4F7CFF).copy(alpha = 0.6f), shape).clickable { nav.go(Routes.SEASON) }.padding(14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(46.dp).clip(CircleShape).background(SeasonBrush), contentAlignment = Alignment.Center) {
            Text(if (s == null) "🎟️" else if (!s.started) seasonEmoji(s.season) else "${s.level}", color = Color(0xFF071018), fontSize = if (s == null || !s.started) 22.sp else 20.sp, fontWeight = FontWeight.Black)
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Body(stringResource(R.string.pass_title), weight = FontWeight.Bold, maxLines = 1)
            if (s == null) {
                Caption(stringResource(R.string.season_tile_new), maxLines = 2)
            } else if (!s.started) {
                Caption(stringResource(R.string.pass_number, s.number, seasonLabel(s.season)) + " · " + stringResource(R.string.pass_starts, dayMonth(s.startsAt)) + (daysUntil(s.startsAt)?.let { " · " + stringResource(R.string.pass_in_days, it) } ?: ""), maxLines = 2)
            } else {
                val left = s.quests.count { !it.done }
                Caption(
                    if (left > 0) stringResource(R.string.season_tile_quests, left) else stringResource(R.string.season_tile_done),
                    maxLines = 1,
                )
                Spacer(Modifier.height(5.dp))
                ProgressLine(if (s.level >= s.maxLevel) 1f else (s.xp % s.levelXp).toFloat() / s.levelXp, Color(0xFF7FA2FF))
            }
        }
    }
}

@Composable
fun SeasonScreen(vm: AppViewModel, nav: Nav) {
    val f = vm.flair
    var friends by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        f.loadSeason(fresh = true)
        if (f.cos == null) f.loadCosmetics()
    }
    ReloadWhenSeasonEnds(f.season?.endsAt) { f.loadSeason(fresh = true) }
    LaunchedEffect(friends, f.season?.started) { if (f.season?.started == true) f.loadSeasonTop(friends) }
    val s = f.season
    Column(Modifier.fillMaxSize().background(Bg)) {
        TopBar(
            stringResource(R.string.pass_title), nav::back,
            subtitle = s?.let {
                val d = daysUntil(it.endsAt)
                if (!it.started) stringResource(R.string.pass_number, it.number, seasonLabel(it.season))
                else stringResource(R.string.pass_number, it.number, seasonLabel(it.season)) + (d?.let { n -> " · " + stringResource(R.string.pass_days_left, n) } ?: "")
            },
        )
        when {
            s == null && f.seasonError != null -> { ErrorState(stringResource(f.seasonError!!), { f.loadSeason(true) }); return@Column }
            s == null -> { LoadingBox(); return@Column }
        }
        s!!
        if (!s.started) {
            Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
                SeasonSoon(s)
                SectionHeader(stringResource(R.string.season_track), Modifier.padding(top = 8.dp))
                RewardTrack(vm, s)
                SectionHeader(stringResource(R.string.pass_how), Modifier.padding(top = 12.dp))
                SvCard(Modifier.fillMaxWidth().padding(horizontal = 16.dp), padding = 14.dp) {
                    Body(stringResource(R.string.pass_how_text), color = Muted, size = 14.sp)
                }
                Spacer(Modifier.height(BottomBarSpace))
            }
            return@Column
        }
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
            SeasonHero(s)
            NextSeasonLine(s.next, Modifier.padding(horizontal = 20.dp, vertical = 4.dp))
            SeasonRulesCard(s)
            // ----- weekly quests -----
            val wd = daysUntil(s.weekEndsAt)
            SectionHeader(stringResource(R.string.season_quests), Modifier.padding(top = 8.dp))
            if (wd != null) Caption(stringResource(R.string.season_quests_reset, wd), Modifier.padding(horizontal = 20.dp))
            Spacer(Modifier.height(8.dp))
            s.quests.forEach { QuestRow(it) }
            // ----- reward track -----
            SectionHeader(stringResource(R.string.season_track), Modifier.padding(top = 12.dp))
            RewardTrack(vm, s)
            // ----- where XP comes from -----
            SectionHeader(stringResource(R.string.season_sources), Modifier.padding(top = 12.dp))
            SvCard(Modifier.fillMaxWidth().padding(horizontal = 16.dp), padding = 14.dp) {
                s.sources.filter { it.kind in SOURCE_NAMES }.forEach { src ->
                    Row(Modifier.fillMaxWidth().padding(vertical = 5.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(SOURCE_NAMES[src.kind]!!.first, fontSize = 18.sp, modifier = Modifier.width(32.dp))
                        Body(stringResource(SOURCE_NAMES[src.kind]!!.second), Modifier.weight(1f), maxLines = 1)
                        Caption("×${src.count}", maxLines = 1)
                        Spacer(Modifier.width(10.dp))
                        Text("+${src.xp}", color = if (src.xp > 0) Cyan else Muted, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }
            // ----- top -----
            SectionHeader(stringResource(R.string.season_top), Modifier.padding(top = 12.dp))
            Segmented(
                listOf(stringResource(R.string.season_top_all), stringResource(R.string.season_top_friends)),
                if (friends) 1 else 0, { friends = it == 1 }, Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
            )
            val top = f.seasonTop
            when {
                top == null && f.seasonTopError != null -> ErrorState(stringResource(f.seasonTopError!!), { f.loadSeasonTop(friends) })
                top == null -> LoadingBox()
                top.isEmpty() -> Caption(stringResource(R.string.season_top_empty), Modifier.padding(20.dp))
                else -> top.forEach { r -> TopRow(r) { nav.user(r.userId) } }
            }
            Spacer(Modifier.height(BottomBarSpace))
        }
    }
}

private val SOURCE_NAMES = mapOf(
    "completed" to ("🏁" to R.string.season_src_completed),
    "quests" to ("🎯" to R.string.season_src_quests),
    "quiz" to ("🧩" to R.string.season_src_quiz),
    "achievements" to ("🏅" to R.string.season_src_achievements),
    "bingo" to ("🎱" to R.string.season_src_bingo),
    "days" to ("📅" to R.string.season_src_days),
    "rated" to ("⭐" to R.string.season_src_rated),
    "comments" to ("💬" to R.string.season_src_comments),
)

@Composable
private fun SeasonSoon(s: SeasonPass) {
    Column(
        Modifier.fillMaxWidth().padding(16.dp).clip(RoundedCornerShape(24.dp))
            .background(Brush.linearGradient(listOf(Color(0xFF13234A), Color(0xFF221548), Panel)))
            .border(1.dp, Color(0xFF4F7CFF).copy(alpha = 0.5f), RoundedCornerShape(24.dp)).padding(22.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(seasonEmoji(s.season), fontSize = 52.sp)
        Spacer(Modifier.height(8.dp))
        Text(stringResource(R.string.pass_number, s.number, seasonLabel(s.season)), color = Cyan, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.height(4.dp))
        Text(stringResource(R.string.pass_starts, dayMonth(s.startsAt)), color = Ink, fontSize = 22.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
        daysUntil(s.startsAt)?.let {
            Spacer(Modifier.height(4.dp))
            Text(stringResource(R.string.pass_in_days, it), color = Cyan, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
        }
        Spacer(Modifier.height(8.dp))
        Caption(stringResource(R.string.pass_soon_hint), maxLines = 3)
    }
}

@Composable
private fun SeasonHero(s: SeasonPass) {
    val max = s.level >= s.maxLevel
    val into = s.xp % s.levelXp
    Column(
        Modifier.fillMaxWidth().padding(16.dp).clip(RoundedCornerShape(24.dp))
            .background(Brush.linearGradient(listOf(Color(0xFF13234A), Color(0xFF221548), Panel)))
            .border(1.dp, Color(0xFF4F7CFF).copy(alpha = 0.5f), RoundedCornerShape(24.dp)).padding(18.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(76.dp).clip(CircleShape).background(SeasonBrush), contentAlignment = Alignment.Center) {
                Text("${s.level}", color = Color(0xFF071018), fontSize = 32.sp, fontWeight = FontWeight.Black)
            }
            Spacer(Modifier.width(16.dp))
            Column(Modifier.weight(1f)) {
                Caption(stringResource(R.string.season_level_of, s.maxLevel), maxLines = 1)
                Text(stringResource(R.string.season_xp, s.xp), color = Ink, fontSize = 22.sp, fontWeight = FontWeight.Bold)
                Caption(
                    if (max) stringResource(R.string.season_max) else stringResource(R.string.season_next, s.levelXp - into, s.level + 1),
                    maxLines = 2,
                )
            }
        }
        Spacer(Modifier.height(14.dp))
        ProgressLine(if (max) 1f else into.toFloat() / s.levelXp, Color(0xFF7FA2FF))
        val next = s.rewards.firstOrNull { !it.unlocked }
        if (next != null) {
            Spacer(Modifier.height(10.dp))
            Caption(stringResource(R.string.season_next_reward, next.level, rewardName(next)), maxLines = 2)
        }
    }
}

@Composable
private fun QuestRow(q: SeasonQuest) {
    SvCard(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp), padding = 12.dp, border = if (q.done) Green.copy(alpha = 0.6f) else null) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(q.emoji, fontSize = 24.sp)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Body(q.title, weight = FontWeight.SemiBold, maxLines = 2)
                Spacer(Modifier.height(5.dp))
                ProgressLine(q.progress.toFloat() / q.goal.coerceAtLeast(1), if (q.done) Green else Cyan)
                Spacer(Modifier.height(3.dp))
                Caption("${q.progress}/${q.goal}", maxLines = 1)
            }
            Spacer(Modifier.width(12.dp))
            if (q.done) Icon(Icons.Filled.Check, null, tint = Green, modifier = Modifier.size(26.dp))
            else Text("+${q.xp}", color = Cyan, fontSize = 15.sp, fontWeight = FontWeight.Bold)
        }
    }
}

@Composable
private fun rewardName(r: SeasonReward): String = when (r.kind) {
    "badge" -> stringResource(R.string.season_reward_badge, stringResource(BADGES[r.code]?.second ?: R.string.frame_none))
    "frame" -> stringResource(R.string.season_reward_frame, stringResource(FRAME_NAMES[r.code] ?: R.string.frame_none))
    else -> stringResource(R.string.season_reward_bg, stringResource(BG_NAMES[r.code] ?: R.string.bg_none))
}

@Composable
private fun RewardTrack(vm: AppViewModel, s: SeasonPass) {
    val byLevel = s.rewards.associateBy { it.level }
    val state = rememberLazyListState(initialFirstVisibleItemIndex = (s.level - 2).coerceIn(0, s.maxLevel - 1))
    LazyRow(state = state, contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        items((1..s.maxLevel).toList(), key = { it }) { lvl ->
            val reached = s.level >= lvl
            val r = byLevel[lvl]
            Column(Modifier.width(76.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Box(
                    Modifier.size(76.dp, 92.dp).clip(RoundedCornerShape(16.dp))
                        .background(if (r != null && reached) Color(0xFF4F7CFF).copy(alpha = 0.22f) else Panel)
                        .border(if (r != null) 1.5.dp else 1.dp, if (r != null) Color(0xFF7FA2FF).copy(alpha = if (reached) 1f else 0.4f) else com.svaga.archive.Stroke, RoundedCornerShape(16.dp)),
                    contentAlignment = Alignment.Center,
                ) {
                    when {
                        r == null -> Text(if (reached) "✓" else "·", color = if (reached) Cyan else Faint, fontSize = 20.sp)
                        r.kind == "badge" -> Text(BADGES[r.code]?.first ?: "?", fontSize = 34.sp)
                        r.kind == "frame" -> FramedAvatar(vm.userId, vm.avatarVersion, vm.displayName, 56.dp, r.code)
                        else -> Box(Modifier.size(60.dp, 46.dp).clip(RoundedCornerShape(8.dp)).background(Bg).profileBackground(r.code))
                    }
                    if (r != null && !reached) {
                        Box(Modifier.matchParentSize().background(Color.Black.copy(alpha = 0.45f)), contentAlignment = Alignment.Center) {
                            Icon(Icons.Filled.Lock, null, tint = Ink, modifier = Modifier.size(20.dp))
                        }
                    }
                }
                Spacer(Modifier.height(4.dp))
                Text(
                    stringResource(R.string.level_n, lvl), color = if (reached) Cyan else Muted, fontSize = 12.sp,
                    fontWeight = if (lvl == s.level) FontWeight.Bold else FontWeight.Normal, textAlign = TextAlign.Center, maxLines = 1,
                )
            }
        }
    }
}

@Composable
private fun TopRow(r: SeasonTopRow, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().background(if (r.me) Cyan.copy(alpha = 0.08f) else Color.Transparent).clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(when (r.rank) { 1 -> "🥇"; 2 -> "🥈"; 3 -> "🥉"; else -> "${r.rank}" }, color = Muted, fontSize = 16.sp, modifier = Modifier.width(36.dp))
        Avatar(r.userId, r.avatarVersion, r.name, 36.dp)
        Spacer(Modifier.width(10.dp))
        Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
            Body(r.name, Modifier.weight(1f, fill = false), weight = FontWeight.SemiBold, maxLines = 1, color = if (r.me) Cyan else Ink)
            NickBadge(r.badge)
        }
        Caption(stringResource(R.string.level_n, r.level), maxLines = 1)
        Spacer(Modifier.width(10.dp))
        Body("${r.xp}", color = Amber, weight = FontWeight.Bold)
    }
}


/** What a level costs this season, the daily limits (from season 2) and the SP past level 30. */
@Composable
private fun SeasonRulesCard(s: SeasonPass) {
    SvCard(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp)) {
        Body(stringResource(R.string.pass_rules_level, s.levelXp, s.maxLevel), size = 14.sp)
        s.perDay?.let { pd ->
            Spacer(Modifier.height(4.dp))
            Caption(stringResource(R.string.pass_rules_daily, pd["completed"] ?: 0, pd["rated"] ?: 0, pd["achievements"] ?: 0, pd["comments"] ?: 0), maxLines = 3)
        }
        Spacer(Modifier.height(6.dp))
        Body("💎 " + stringResource(R.string.pass_bonus_rule, s.bonusEvery, s.bonusSp, s.maxLevel), size = 14.sp, color = Amber)
        if (s.level >= s.maxLevel) {
            Caption(
                stringResource(R.string.pass_bonus_state, s.bonusGot, s.bonusGot * s.bonusSp, s.bonusToNext ?: s.bonusEvery),
                maxLines = 2,
            )
        }
        Caption(stringResource(R.string.pass_rules_harder), maxLines = 3)
    }
}
