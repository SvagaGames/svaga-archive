package com.svaga.archive.desktop

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

private fun mskTime(iso: String?): String = iso?.let {
    runCatching { DateTimeFormatter.ofPattern("d.MM.yyyy HH:mm").withZone(ZoneId.of("Europe/Moscow")).format(Instant.parse(it)) }.getOrNull()
} ?: ""

private fun openEvent(app: AppState, q: QuestSummary) =
    app.open(if (q.kind == "predict") Screen.Predict(q.id) else Screen.Quest(q.id))

@Composable
fun EventsScreen(app: AppState) {
    val (list, error, retry) = rememberLoad(L.lang) { app.api.quests() }
    Column(Modifier.fillMaxSize().padding(horizontal = 24.dp)) {
        Row(Modifier.fillMaxWidth().padding(top = 20.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            Title(L.t("nav_events"))
        }
        when {
            list == null && error != null -> ErrorBox(error, retry)
            list == null -> Loading()
            list.isEmpty() -> Empty(L.t("ev_none"))
            else -> LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 24.dp)) {
                listOf("active" to "ev_now", "upcoming" to "ev_soon", "ended" to "ev_past").forEach { (phase, title) ->
                    val part = list.filter { it.phase == phase }
                    if (part.isNotEmpty()) {
                        item(key = "h$phase") { SectionTitle(L.t(title)) }
                        items(part, key = { it.id }) { q -> EventCard(q) { openEvent(app, q) } }
                    }
                }
            }
        }
    }
}

@Composable
private fun EventCard(q: QuestSummary, onClick: () -> Unit) {
    val a = Color(q.colors[0])
    val b = Color(q.colors.getOrElse(1) { q.colors[0] })
    val ended = q.phase == "ended"
    val shape = RoundedCornerShape(18.dp)
    Row(
        Modifier.fillMaxWidth().padding(vertical = 4.dp).clip(shape)
            .background(Brush.linearGradient(listOf(a.copy(alpha = if (ended) 0.12f else 0.30f), b.copy(alpha = if (ended) 0.06f else 0.16f), Panel)))
            .border(1.dp, if (ended) Stroke else a.copy(alpha = 0.55f), shape).clickable(onClick = onClick).pointerHoverIcon(PointerIcon.Hand).padding(14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(54.dp).clip(CircleShape).background(Panel2), contentAlignment = Alignment.Center) { Text(q.emoji, fontSize = 28.sp) }
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Body(q.title, weight = FontWeight.Bold, maxLines = 1)
            Caption(q.subtitle, maxLines = 2)
        }
        Spacer(Modifier.width(12.dp))
        Column(horizontalAlignment = Alignment.End) {
            when (q.phase) {
                "active" -> daysLeft(q.endsAt)?.let { Pill(L.t("ev_left", it.coerceAtLeast(0)), a, filled = true) }
                "upcoming" -> Pill(if (!q.dateConfirmed || q.startsAt == null) L.t("ev_tba") else L.t("ev_starts", mskDate(q.startsAt)), a)
                else -> Pill(L.t("ev_ended", mskDate(q.endsAt)), Muted)
            }
            Spacer(Modifier.height(6.dp))
            if (q.kind == "quest" && q.phase != "upcoming") Caption(L.t("ev_tasks_n", q.tasksDone, q.tasksTotal), color = if (q.tasksDone == q.tasksTotal) Green else Muted)
            if (q.achievementsGot > 0) Caption("🏅 ${q.achievementsGot}", color = Gold)
        }
    }
}

@Composable
private fun BackBar(app: AppState) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp)) {
        SvButton(L.t("back"), { app.back() }, kind = BtnKind.Secondary, icon = Icons.AutoMirrored.Filled.ArrowBack)
    }
}

@Composable
fun QuestScreen(app: AppState, id: String) {
    val (d, error, retry) = rememberLoad(id, L.lang) { app.api.quest(id) }
    Column(Modifier.fillMaxSize()) {
        BackBar(app)
        when {
            d == null && error != null -> ErrorBox(error, retry)
            d == null -> Loading()
            else -> Row(Modifier.fillMaxSize().padding(horizontal = 24.dp)) {
                val q = d.summary
                val a = Color(q.colors[0])
                val b = Color(q.colors.getOrElse(1) { q.colors[0] })
                Column(Modifier.weight(1.2f).fillMaxHeight().verticalScroll(rememberScrollState()).padding(bottom = 24.dp)) {
                    Column(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(22.dp))
                            .background(Brush.linearGradient(listOf(a.copy(alpha = 0.55f), b.copy(alpha = 0.30f), Panel)))
                            .border(1.dp, a.copy(alpha = 0.7f), RoundedCornerShape(22.dp)).padding(22.dp),
                    ) {
                        Text(q.emoji, fontSize = 48.sp)
                        Text(q.title, color = Color.White, fontSize = 26.sp, fontWeight = FontWeight.Black)
                        Body(q.subtitle, color = Color.White.copy(alpha = 0.85f))
                        Spacer(Modifier.height(10.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            when (q.phase) {
                                "active" -> daysLeft(q.endsAt)?.let { Pill(L.t("ev_left", it.coerceAtLeast(0)), Color.White, filled = true) }
                                "upcoming" -> Pill(L.t("ev_starts", mskDate(q.startsAt)), Color.White, filled = true)
                                else -> Pill(L.t("ev_ended", mskDate(q.endsAt)), Color.White)
                            }
                            if (d.players > 0) Pill(L.t("ev_players", d.players), Color.White)
                        }
                    }
                    d.goal?.let { g ->
                        Spacer(Modifier.height(14.dp))
                        Card(Modifier.fillMaxWidth(), border = if (g.reached) Gold else null) {
                            Row(verticalAlignment = Alignment.Bottom) {
                                Text("${g.done}", color = if (g.reached) Gold else Cyan, fontSize = 40.sp, fontWeight = FontWeight.Black)
                                Text(" / ${g.target}", color = Muted, fontSize = 20.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(bottom = 6.dp))
                            }
                            Caption((if (L.ru) g.what else g.whatEn ?: g.what)?.let { "${g.done} / ${g.target} · $it" } ?: L.t("goal_of", g.done, g.target))
                            Spacer(Modifier.height(8.dp))
                            ProgressLine(g.done / g.target.coerceAtLeast(1).toFloat(), if (g.reached) Gold else Cyan, height = 10.dp)
                            Spacer(Modifier.height(8.dp))
                            if (g.reached) Body(L.t("goal_reached"), color = Gold, weight = FontWeight.Bold)
                            Caption(L.t("goal_people", g.people, g.mine))
                        }
                    }
                    if (d.tasks.isNotEmpty() && (q.kind == "quest" || d.goal == null)) {
                        SectionTitle(L.t("ev_tasks"))
                        d.tasks.forEach { t ->
                            val done = t.done || t.have >= t.need
                            Card(Modifier.fillMaxWidth().padding(vertical = 4.dp), padding = 12.dp, border = if (done) Green else null) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    if (done) Icon(Icons.Filled.CheckCircle, null, tint = Green, modifier = Modifier.size(22.dp))
                                    else Box(Modifier.size(22.dp).clip(CircleShape).border(2.dp, Faint, CircleShape))
                                    Spacer(Modifier.width(10.dp))
                                    Body(t.title, Modifier.weight(1f), weight = FontWeight.SemiBold, maxLines = 2)
                                    Caption("${t.have.coerceAtMost(t.need)}/${t.need}", color = if (done) Green else Muted)
                                }
                                if (t.need > 1) {
                                    Spacer(Modifier.height(8.dp))
                                    ProgressLine(t.have.coerceAtMost(t.need) / t.need.toFloat(), if (done) Green else a)
                                }
                            }
                        }
                        Caption(L.t("ev_hint"), Modifier.padding(top = 6.dp))
                    }
                    d.platformId?.let { pid ->
                        Spacer(Modifier.height(12.dp))
                        SvButton(L.t("platform_games"), { app.catalogPlatform(pid) }, kind = BtnKind.Secondary)
                    }
                }
                Spacer(Modifier.width(20.dp))
                Column(Modifier.weight(1f).fillMaxHeight().verticalScroll(rememberScrollState()).padding(bottom = 24.dp)) {
                    SectionTitle(L.t("ev_rewards"))
                    d.achievements.forEach { EventAchRow(it) }
                }
            }
        }
    }
}

@Composable
fun EventAchRow(a: EventAch) {
    val got = a.unlockedAt != null
    val frame = if (a.gold) Gold else Cyan
    val shape = RoundedCornerShape(16.dp)
    Row(
        Modifier.fillMaxWidth().padding(vertical = 4.dp).alpha(if (got) 1f else 0.6f).clip(shape)
            .background(if (got && a.gold) Gold.copy(alpha = 0.10f) else Panel).border(1.dp, if (got) frame else Stroke, shape).padding(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(46.dp).clip(CircleShape).background(Panel2).border(2.dp, if (got) frame else Faint, CircleShape), contentAlignment = Alignment.Center) {
            if (got) Text(a.emoji, fontSize = 22.sp) else Icon(Icons.Filled.Lock, null, tint = Faint, modifier = Modifier.size(18.dp))
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Body(a.title, weight = FontWeight.SemiBold, maxLines = 1)
            Caption(a.description, maxLines = 2)
        }
        if (a.gold) Pill(L.a("ev_ach_rare"), Gold, filled = got)
    }
}

/** Predictions (The Game Awards, Summer Game Fest): pick one nominee per category until the lock. */
@Composable
fun PredictScreen(app: AppState, id: String) {
    val (e, error, retry) = rememberLoad(id, L.lang) { app.api.event(id) }
    LaunchedEffect(id) { app.api.eventVisit(id) }
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf<String?>(null) }
    // picks change here at once, the server answer confirms them
    val local = remember(id) { mutableStateMapOf<String, String?>() }
    Column(Modifier.fillMaxSize()) {
        BackBar(app)
        when {
            e == null && error != null -> ErrorBox(error, retry)
            e == null -> Loading()
            else -> Row(Modifier.fillMaxSize().padding(horizontal = 24.dp)) {
                Column(Modifier.weight(1.5f).fillMaxHeight().verticalScroll(rememberScrollState()).padding(bottom = 24.dp)) {
                    Column(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(22.dp))
                            .background(Brush.linearGradient(listOf(if (e.series == "show") Color(0xFF4A1030) else Color(0xFF4A3510), Panel)))
                            .border(1.dp, Gold.copy(alpha = 0.6f), RoundedCornerShape(22.dp)).padding(22.dp),
                    ) {
                        Text(if (e.series == "show") "🎬" else "🏆", fontSize = 44.sp)
                        Text(e.title, color = Color.White, fontSize = 26.sp, fontWeight = FontWeight.Black)
                        Body(e.subtitle, color = Color.White.copy(alpha = 0.85f))
                        Spacer(Modifier.height(8.dp))
                        Caption(
                            when {
                                !e.dateConfirmed -> L.t("ev_tba")
                                e.locked -> L.t("pred_locked")
                                else -> L.t("pred_lock", mskTime(e.lockAt))
                            },
                            color = Color.White.copy(alpha = 0.85f),
                        )
                        val predicted = e.categories.count { c -> (if (local.containsKey(c.id)) local[c.id] else c.myPick) != null }
                        Caption(L.t("pred_stats", predicted, e.categories.size, e.points, e.guessed) + " · " + L.t("pred_people", e.participants),
                            color = Color.White.copy(alpha = 0.85f))
                    }
                    e.categories.forEach { c ->
                        val pick = if (local.containsKey(c.id)) local[c.id] else c.myPick
                        SectionTitle(c.name + "  ·  " + L.t("pred_points", c.points))
                        FlowRowCompat {
                            c.nominees.forEach { n ->
                                val mine = pick == n.id
                                val won = c.winner == n.id
                                val color = when {
                                    won -> Gold
                                    mine && c.winner != null -> Red
                                    mine -> Cyan
                                    else -> Stroke
                                }
                                val g = n.gameId?.let { app.games[it] }
                                Row(
                                    Modifier.padding(end = 8.dp, bottom = 8.dp).width(250.dp).clip(RoundedCornerShape(12.dp))
                                        .background(if (mine || won) color.copy(alpha = 0.14f) else Panel).border(1.dp, color, RoundedCornerShape(12.dp))
                                        .clickable(enabled = !e.locked && busy == null) {
                                            val next = if (mine) null else n.id
                                            local[c.id] = next
                                            busy = c.id
                                            scope.launch {
                                                try {
                                                    app.api.predict(e.id, c.id, next)
                                                } catch (ex: Exception) {
                                                    local.remove(c.id)
                                                    app.toast = errorText(ex)
                                                } finally {
                                                    busy = null
                                                }
                                            }
                                        }.pointerHoverIcon(if (e.locked) PointerIcon.Default else PointerIcon.Hand).padding(8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    if (n.gameId != null) {
                                        Cover(g?.cover, n.name, Modifier.size(36.dp, 48.dp), corner = 6.dp)
                                        Spacer(Modifier.width(8.dp))
                                    }
                                    Column(Modifier.weight(1f)) {
                                        Body(n.name, size = 13.sp, weight = if (mine || won) FontWeight.Bold else FontWeight.Normal, maxLines = 2)
                                        n.studio?.let { Caption(it, maxLines = 1) }
                                    }
                                    if (won) Text("🏆", fontSize = 16.sp)
                                    n.picks?.let { Caption("$it", Modifier.padding(start = 4.dp)) }
                                }
                            }
                        }
                    }
                }
                Spacer(Modifier.width(20.dp))
                Column(Modifier.weight(1f).fillMaxHeight().verticalScroll(rememberScrollState()).padding(bottom = 24.dp)) {
                    SectionTitle(L.t("ev_rewards"))
                    e.achievements.forEach { EventAchRow(it) }
                }
            }
        }
    }
    // covers of nominees that are catalog games
    LaunchedEffect(e) {
        val ids = e?.categories?.flatMap { c -> c.nominees.mapNotNull { it.gameId } }?.filter { it !in app.games }?.distinct() ?: emptyList()
        if (ids.isNotEmpty()) runCatching { app.remember(app.api.gamesByIds(ids)) }
    }
}

/** Wrapping row of children (left to right, then the next line). */
@Composable
fun FlowRowCompat(content: @Composable () -> Unit) {
    androidx.compose.ui.layout.Layout(content) { measurables, constraints ->
        val ps = measurables.map { it.measure(constraints.copy(minWidth = 0, minHeight = 0)) }
        var x = 0
        var y = 0
        var rowH = 0
        val pos = ps.map { p ->
            if (x > 0 && x + p.width > constraints.maxWidth) { x = 0; y += rowH; rowH = 0 }
            val r = x to y
            x += p.width
            rowH = maxOf(rowH, p.height)
            r
        }
        layout(constraints.maxWidth, y + rowH) { ps.forEachIndexed { i, p -> p.place(pos[i].first, pos[i].second) } }
    }
}
