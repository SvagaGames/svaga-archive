package com.svaga.archive

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import java.time.Duration
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

private val QGold = Color(0xFFFFC94D)

private fun qInstant(s: String?): Instant? = s?.let { runCatching { Instant.parse(it) }.getOrNull() }

private fun qDate(s: String?): String =
    qInstant(s)?.let { DateTimeFormatter.ofPattern("d.MM").withZone(ZoneId.of("Europe/Moscow")).format(it) } ?: ""

/** "ещё 3 дн." / "через 5 ч": time left until the moment, or null when it has passed. */
@Composable
private fun qLeft(iso: String?, now: Instant, before: Boolean): String? {
    val t = qInstant(iso) ?: return null
    val d = Duration.between(now, t)
    if (d.isNegative || d.isZero) return null
    val (n, res) = when {
        d.toDays() >= 1 -> d.toDays().toInt() to (if (before) R.string.evq_starts_days else R.string.evq_left_days)
        d.toHours() >= 1 -> d.toHours().toInt() to (if (before) R.string.evq_starts_hours else R.string.evq_left_hours)
        else -> d.toMinutes().toInt().coerceAtLeast(1) to (if (before) R.string.evq_starts_minutes else R.string.evq_left_minutes)
    }
    return stringResource(res, n)
}

@Composable
private fun qNow(): Instant {
    var now by remember { mutableStateOf(Instant.now()) }
    LaunchedEffect(Unit) { while (true) { delay(60_000); now = Instant.now() } }
    return now
}

private fun openEvent(nav: Nav, q: QuestSummary) {
    if (q.kind == "predict") nav.go(Routes.event(q.id)) else nav.go(Routes.quest(q.id))
}

// =====================================================================
// Home: a row of running seasonal events
// =====================================================================

@Composable
fun QuestBanners(vm: AppViewModel, nav: Nav) {
    var list by remember { mutableStateOf<List<QuestSummary>>(emptyList()) }
    LaunchedEffect(Unit) { list = runCatching { vm.api.quests() }.getOrDefault(emptyList()) }
    // prediction events have their own big banner; here only quests and the community goal that are on now
    val active = list.filter { it.phase == "active" && it.kind != "predict" }
    if (active.isEmpty()) return
    val now = qNow()
    LazyRow(contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        items(active, key = { it.id }) { q ->
            val a = Color(q.colors[0])
            val b = Color(q.colors.getOrElse(1) { q.colors[0] })
            val shape = RoundedCornerShape(18.dp)
            Row(
                Modifier.width(if (active.size == 1) 340.dp else 280.dp).clip(shape)
                    .background(Brush.linearGradient(listOf(a.copy(alpha = 0.40f), b.copy(alpha = 0.22f), Panel)))
                    .border(1.dp, a.copy(alpha = 0.6f), shape).clickable { openEvent(nav, q) }.padding(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(q.emoji, fontSize = 30.sp)
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Body(q.name, weight = FontWeight.Bold, maxLines = 1)
                    Caption(
                        listOfNotNull(
                            if (q.kind == "goal") null else stringResource(R.string.evq_tasks_n, q.tasksDone, q.tasksTotal),
                            qLeft(q.endsAt, now, false),
                        ).joinToString(" · "),
                        maxLines = 1,
                    )
                }
            }
        }
    }
}

// =====================================================================
// All events: now, soon, finished
// =====================================================================

@Composable
fun EventsHubScreen(vm: AppViewModel, nav: Nav) {
    var list by remember { mutableStateOf<List<QuestSummary>?>(null) }
    var error by remember { mutableStateOf<Int?>(null) }
    var reload by remember { mutableIntStateOf(0) }
    LaunchedEffect(reload) {
        error = null
        try {
            list = vm.api.quests()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            vm.handle(e)
            error = vm.errorRes(e)
        }
    }
    val now = qNow()
    Column(Modifier.fillMaxSize().background(Bg)) {
        TopBar(stringResource(R.string.evq_hub_title), nav::back, subtitle = stringResource(R.string.evq_hub_sub)) {
            SvChip(stringResource(R.string.evq_my_rewards), false, { nav.go(Routes.EVENT_ACH) }, accent = QGold)
        }
        val l = list
        when {
            l == null && error != null -> ErrorState(stringResource(error!!), { reload++ })
            l == null -> LoadingBox()
            l.isEmpty() -> EmptyState(stringResource(R.string.evq_none))
            else -> LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 32.dp)) {
                listOf("active" to R.string.evq_now, "upcoming" to R.string.evq_soon, "ended" to R.string.evq_past).forEach { (phase, title) ->
                    val part = l.filter { it.phase == phase }
                    if (part.isNotEmpty()) {
                        item(key = "h_$phase") { SectionHeader(stringResource(title), Modifier.padding(top = 10.dp)) }
                        items(part, key = { it.id }) { q -> QuestCard(q, now, Modifier.padding(horizontal = 16.dp, vertical = 5.dp)) { openEvent(nav, q) } }
                    }
                }
            }
        }
    }
}

@Composable
private fun QuestCard(q: QuestSummary, now: Instant, modifier: Modifier, onClick: () -> Unit) {
    val a = Color(q.colors[0])
    val b = Color(q.colors.getOrElse(1) { q.colors[0] })
    val shape = RoundedCornerShape(20.dp)
    val ended = q.phase == "ended"
    Row(
        modifier.fillMaxWidth().clip(shape)
            .background(Brush.linearGradient(listOf(a.copy(alpha = if (ended) 0.14f else 0.32f), b.copy(alpha = if (ended) 0.08f else 0.18f), Panel)))
            .border(1.dp, if (ended) Stroke else a.copy(alpha = 0.55f), shape).clickable(onClick = onClick).padding(14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(52.dp).clip(CircleShape).background(Panel2), contentAlignment = Alignment.Center) { Text(q.emoji, fontSize = 28.sp) }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Body(q.name, weight = FontWeight.Bold, maxLines = 2)
            Caption(q.sub, maxLines = 2)
            Spacer(Modifier.height(6.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                when (q.phase) {
                    "active" -> qLeft(q.endsAt, now, false)?.let { Pill(it, a, filled = true) }
                    "upcoming" -> if (!q.dateConfirmed || q.startsAt == null) Pill(stringResource(R.string.evs_date_tba), Muted)
                        else Pill(qLeft(q.startsAt, now, true) ?: qDate(q.startsAt), a)
                    else -> Pill(stringResource(R.string.evq_ended_on, qDate(q.endsAt)), Muted)
                }
                if (q.kind == "quest" && q.phase != "upcoming") {
                    Caption(stringResource(R.string.evq_tasks_n, q.tasksDone, q.tasksTotal), color = if (q.tasksDone == q.tasksTotal) Green else Muted, maxLines = 1)
                }
                if (q.achievementsGot > 0) Caption("🏅 ${q.achievementsGot}", color = QGold, maxLines = 1)
            }
        }
    }
}

// =====================================================================
// One quest event: tasks, community goal, achievements
// =====================================================================

@Composable
fun QuestScreen(vm: AppViewModel, nav: Nav, id: String) {
    var d by remember(id) { mutableStateOf<QuestDetail?>(null) }
    var error by remember { mutableStateOf<Int?>(null) }
    var reload by remember { mutableIntStateOf(0) }
    LaunchedEffect(id, reload) {
        error = null
        try {
            d = vm.api.quest(id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            vm.handle(e)
            error = vm.errorRes(e)
        }
    }
    val now = qNow()
    Column(Modifier.fillMaxSize().background(Bg)) {
        TopBar(d?.summary?.name ?: "", nav::back, subtitle = stringResource(R.string.evq_hub_title))
        val x = d
        when {
            x == null && error != null -> { ErrorState(stringResource(error!!), { reload++ }); return@Column }
            x == null -> { LoadingBox(); return@Column }
        }
        x!!
        val q = x.summary
        val a = Color(q.colors[0])
        val b = Color(q.colors.getOrElse(1) { q.colors[0] })
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 32.dp)) {
            item {
                Column(
                    Modifier.fillMaxWidth().padding(16.dp).clip(RoundedCornerShape(24.dp))
                        .background(Brush.verticalGradient(listOf(a.copy(alpha = 0.55f), b.copy(alpha = 0.30f), Panel)))
                        .border(1.dp, a.copy(alpha = 0.7f), RoundedCornerShape(24.dp)).padding(20.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text(q.emoji, fontSize = 56.sp)
                    Text(q.name, color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.Black)
                    Text(q.sub, color = Color.White.copy(alpha = 0.85f), fontSize = 15.sp)
                    Spacer(Modifier.height(10.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        when (q.phase) {
                            "active" -> { Pill(stringResource(R.string.evq_on), a, filled = true); qLeft(q.endsAt, now, false)?.let { Pill(it, Cyan, filled = true) } }
                            "upcoming" -> Pill(qLeft(q.startsAt, now, true) ?: qDate(q.startsAt), a, filled = true)
                            else -> Pill(stringResource(R.string.evq_ended_on, qDate(q.endsAt)), Muted, filled = true)
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    Caption(stringResource(R.string.evq_dates, qDate(q.startsAt), qDate(q.endsAt?.let { e -> qInstant(e)?.minusSeconds(1)?.toString() })),
                        color = Color.White.copy(alpha = 0.8f), maxLines = 2)
                    if (x.players > 0) Caption(stringResource(R.string.evq_players, x.players), color = Color.White.copy(alpha = 0.8f), maxLines = 1)
                }
            }
            x.goal?.let { g -> item { GoalBlock(g, nav) } }
            if (q.kind == "quest" || q.kind == "goal" && x.goal == null) {
                item { SectionHeader(stringResource(R.string.evq_tasks)) }
                items(x.tasks, key = { "t_" + it.id }) { t -> TaskRow(t, a, Modifier.padding(horizontal = 16.dp, vertical = 4.dp)) }
                if (q.phase == "upcoming") item { Caption(stringResource(R.string.evq_upcoming_hint), Modifier.padding(horizontal = 20.dp, vertical = 6.dp), maxLines = 3) }
                else if (q.phase == "active") item { Caption(stringResource(R.string.evq_active_hint), Modifier.padding(horizontal = 20.dp, vertical = 6.dp), maxLines = 3) }
            }
            x.platformId?.let { pid ->
                item {
                    SvButton(stringResource(R.string.evq_platform_games), {
                        vm.applyFilter(GameFilter(platform = pid))
                        nav.go(Routes.CATALOG)
                    }, Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp), kind = BtnKind.Secondary)
                }
            }
            item { SectionHeader(stringResource(R.string.ev_tab_ach), Modifier.padding(top = 8.dp)) }
            items(x.achievements, key = { "a_" + it.code }) { ach -> Box(Modifier.padding(horizontal = 16.dp, vertical = 5.dp)) { EventAchRow(ach) } }
        }
    }
}

@Composable
private fun TaskRow(t: QuestTask, accent: Color, modifier: Modifier) {
    val done = t.done || t.have >= t.need
    SvCard(modifier.fillMaxWidth(), padding = 12.dp, border = if (done) Green else null) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (done) Icon(Icons.Filled.CheckCircle, null, tint = Green, modifier = Modifier.size(22.dp))
            else Box(Modifier.size(22.dp).clip(CircleShape).border(2.dp, Faint, CircleShape))
            Spacer(Modifier.width(10.dp))
            Body(if (isRussian()) t.title else t.titleEn, Modifier.weight(1f), weight = FontWeight.SemiBold, maxLines = 2)
            Caption("${t.have.coerceAtMost(t.need)}/${t.need}", color = if (done) Green else Muted, maxLines = 1)
        }
        if (t.need > 1) {
            Spacer(Modifier.height(8.dp))
            ProgressLine(t.have.coerceAtMost(t.need) / t.need.toFloat(), if (done) Green else accent)
        }
    }
}

@Composable
private fun GoalBlock(g: QuestGoal, nav: Nav) = Column {
    SvCard(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp), padding = 16.dp, border = if (g.reached) QGold else null) {
        Row(verticalAlignment = Alignment.Bottom) {
            Text("${g.done}", color = if (g.reached) QGold else Cyan, fontSize = 34.sp, fontWeight = FontWeight.Black)
            Text(" / ${g.target}", color = Muted, fontSize = 18.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(bottom = 5.dp))
        }
        Caption((if (isRussian()) g.what else g.whatEn ?: g.what) ?: stringResource(R.string.evq_goal_what), maxLines = 2)
        Spacer(Modifier.height(10.dp))
        ProgressLine((g.done / g.target.coerceAtLeast(1).toFloat()).coerceAtMost(1f), if (g.reached) QGold else Cyan)
        Spacer(Modifier.height(10.dp))
        Body(
            if (g.reached) stringResource(R.string.evq_goal_reached) else stringResource(R.string.evq_goal_left2, (g.target - g.done).coerceAtLeast(0)),
            weight = FontWeight.SemiBold, color = if (g.reached) QGold else Ink, maxLines = 2,
        )
        Caption(stringResource(R.string.evq_goal_people, g.people), maxLines = 1)
        Caption(
            if (g.mine > 0) stringResource(R.string.evq_goal_mine, g.mine)
            else (if (isRussian()) g.hint else g.hintEn ?: g.hint) ?: stringResource(R.string.evq_goal_mine_none),
            color = if (g.mine > 0) Green else Muted, maxLines = 2,
        )
    }
    if (g.top.isNotEmpty()) {
        SectionHeader(stringResource(R.string.evq_goal_top), Modifier.padding(top = 8.dp))
        g.top.forEach { r ->
            Row(
                Modifier.fillMaxWidth().background(if (r.me) Cyan.copy(alpha = 0.08f) else Color.Transparent)
                    .clickable { nav.user(r.userId) }.padding(horizontal = 16.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(when (r.rank) { 1 -> "🥇"; 2 -> "🥈"; 3 -> "🥉"; else -> "${r.rank}" }, color = Muted, fontSize = 16.sp, modifier = Modifier.width(36.dp))
                Avatar(r.userId, r.avatarVersion, r.name, 34.dp)
                Spacer(Modifier.width(10.dp))
                Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
                    Body(r.name, Modifier.weight(1f, fill = false), weight = FontWeight.SemiBold, maxLines = 1, color = if (r.me) Cyan else Ink)
                    NickBadge(r.badge)
                }
                Body("${r.count}", color = Amber, weight = FontWeight.Bold)
            }
        }
    }
}
