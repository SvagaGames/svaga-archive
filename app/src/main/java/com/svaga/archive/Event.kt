package com.svaga.archive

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
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.time.Duration
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

private val Orange = Color(0xFFFF8A3D)
private val GoldFrame = Color(0xFFFFC94D)
private val LockedGray = Color(0xFF6B7385)

private fun instantOf(s: String): Instant? = runCatching { Instant.parse(s) }.getOrNull()

/** "через 9 дн." / "через 5 ч" / null when the moment has passed. */
@Composable
private fun untilText(iso: String, now: Instant): String? {
    val t = instantOf(iso) ?: return null
    val d = Duration.between(now, t)
    if (d.isNegative || d.isZero) return null
    return when {
        d.toDays() >= 1 -> stringResource(R.string.ev_in_days, d.toDays().toInt())
        d.toHours() >= 1 -> stringResource(R.string.ev_in_hours, d.toHours().toInt())
        else -> stringResource(R.string.ev_in_minutes, d.toMinutes().toInt().coerceAtLeast(1))
    }
}

private fun mskTime(iso: String): String {
    val t = instantOf(iso) ?: return ""
    return DateTimeFormatter.ofPattern("d.MM, HH:mm").withZone(ZoneId.of("Europe/Moscow")).format(t) + " МСК"
}

@Composable
private fun rememberNow(): Instant {
    var now by remember { mutableStateOf(Instant.now()) }
    LaunchedEffect(Unit) { while (true) { delay(30_000); now = Instant.now() } }
    return now
}

private fun catName(c: EventCategory) = if (isRussian()) c.name else c.nameEn

// =====================================================================
// Home banner
// =====================================================================

@Composable
fun EventBanner(vm: AppViewModel, nav: Nav, modifier: Modifier = Modifier) {
    var info by remember { mutableStateOf<EventBannerInfo?>(null) }
    LaunchedEffect(Unit) { info = runCatching { vm.api.activeEvent() }.getOrNull() }
    val e = info ?: return
    val now = rememberNow()
    val shape = RoundedCornerShape(22.dp)
    Column(
        modifier.fillMaxWidth().clip(shape)
            .background(Brush.linearGradient(listOf(if (e.series == "show") Color(0xFF3A0F2A) else Color(0xFF3A2A0A), Color(0xFF1A1E2B), Panel)))
            .border(1.dp, GoldFrame.copy(alpha = 0.6f), shape)
            .clickable { nav.go(Routes.event(e.id)) }
            .padding(16.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(if (e.series == "show") "🎬" else "🏆", fontSize = 36.sp)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Body(e.title, weight = FontWeight.Bold, maxLines = 1)
                Caption(e.subtitle, maxLines = 2)
            }
        }
        Spacer(Modifier.height(10.dp))
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (!e.locked) {
                Pill(stringResource(if (e.series == "show") R.string.evs_open_badge else R.string.ev_until_badge), Orange, filled = true)
                untilText(e.lockAt, now)?.let { Pill(it, Cyan) }
            } else if (e.decided < e.total) {
                Pill(stringResource(R.string.ev_locked_badge), LockedGray, filled = true, icon = Icons.Filled.Lock)
            } else {
                Pill(stringResource(R.string.ev_results_badge), GoldFrame, filled = true)
            }
            Spacer(Modifier.weight(1f))
            Caption(stringResource(R.string.ev_banner_progress, e.predicted, e.total), color = if (e.predicted == e.total) Green else Muted, maxLines = 1)
        }
    }
}

// =====================================================================
// The event screen: overview, nominations, my predictions, leaderboard, results, achievements
// =====================================================================

/** Event data for the screen, with optimistic picks. */
class EventState(private val vm: AppViewModel, val id: String) {
    var info by mutableStateOf<EventInfo?>(null)
    var error by mutableStateOf(false)
    var board by mutableStateOf<EventBoard?>(null)

    suspend fun load() {
        try {
            val e = vm.api.event(id)
            info = e
            error = false
            val missing = e.categories.flatMap { c -> c.nominees.mapNotNull { it.gameId } }.distinct().filter { !vm.gamesCache.containsKey(it) }
            missing.chunked(50).forEach { ch -> runCatching { vm.api.gamesByIds(ch) }.getOrNull()?.forEach { vm.gamesCache[it.id] = it } }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (info == null) error = true
        }
    }

    suspend fun loadBoard() {
        board = runCatching { vm.api.eventBoard(id) }.getOrNull() ?: board
    }

    suspend fun pick(category: String, nominee: String?) {
        val before = info ?: return
        info = before.copy(categories = before.categories.map { if (it.id == category) it.copy(myPick = nominee) else it }).let {
            it.copy(me = it.me.copy(predicted = it.categories.count { c -> c.myPick != null }))
        }
        try {
            vm.api.predict(id, category, nominee)
            load()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            info = before
            vm.handle(e)
        }
    }

    suspend fun setWinner(category: String, nominee: String?) {
        try {
            vm.api.setEventResult(id, category, nominee)
            load()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            vm.handle(e)
        }
    }
}

@Composable
fun EventScreen(vm: AppViewModel, nav: Nav, id: String) {
    val st = remember(id) { EventState(vm, id) }
    val scope = rememberCoroutineScope()
    var tab by rememberSaveable { mutableIntStateOf(0) }
    var open by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(id) {
        st.load()
        runCatching { vm.api.eventVisit(id) }
        st.load()
    }
    LaunchedEffect(tab) { if (tab == 3) st.loadBoard() }
    val e = st.info
    Column(Modifier.fillMaxSize().background(Bg)) {
        val show = e?.isShow == true || id.startsWith("sgf")
        TopBar(e?.title ?: "", nav::back, subtitle = stringResource(if (show) R.string.evs_topbar_sub else R.string.ev_topbar_sub))
        UnderlineTabs(
            listOf(
                stringResource(R.string.ev_tab_event), stringResource(if (show) R.string.evs_tab_questions else R.string.ev_tab_nominations), stringResource(R.string.ev_tab_mine),
                stringResource(R.string.ev_tab_board), stringResource(R.string.ev_tab_results), stringResource(R.string.ev_tab_ach),
            ),
            tab, { tab = it },
        )
        Box(Modifier.fillMaxWidth().height(1.dp).background(Stroke))
        when {
            e == null && st.error -> ErrorState(stringResource(R.string.err_network), { scope.launch { st.load() } })
            e == null -> LoadingBox()
            else -> when (tab) {
                0 -> EventOverview(vm, e, { scope.launch { st.load() } }) { first ->
                    tab = 1
                    open = first
                }
                1 -> NominationsTab(vm, e) { open = it }
                2 -> MyPicksTab(vm, e) { open = it }
                3 -> BoardTab(vm, nav, st)
                4 -> ResultsTab(vm, st, e)
                else -> EventAchievementsList(e.achievements, Modifier.fillMaxSize())
            }
        }
    }
    val cur = e?.categories?.firstOrNull { it.id == open }
    if (e != null && cur != null) {
        CategorySheet(vm, e, cur, onPick = { n -> scope.launch { st.pick(cur.id, n) } }, onMove = { open = it }, onDismiss = { open = null })
    }
}

@Composable
private fun EventOverview(vm: AppViewModel, e: EventInfo, onChanged: () -> Unit, onStart: (String?) -> Unit) {
    val now = rememberNow()
    val show = e.isShow
    var dateDialog by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(bottom = 32.dp)) {
        Column(
            Modifier.fillMaxWidth().padding(16.dp).clip(RoundedCornerShape(24.dp))
                .background(Brush.verticalGradient(listOf(if (show) Color(0xFF4A1030) else Color(0xFF4A3510), Color(0xFF1A1E2B))))
                .border(1.dp, GoldFrame.copy(alpha = 0.7f), RoundedCornerShape(24.dp))
                .padding(20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(if (show) "🎬" else "🏆", fontSize = 56.sp)
            Text(e.title, color = Color.White, fontSize = 24.sp, fontWeight = FontWeight.Black)
            Text(e.subtitle, color = Color.White.copy(alpha = 0.85f), fontSize = 15.sp)
            Spacer(Modifier.height(12.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (!e.dateConfirmed) {
                    Pill(stringResource(R.string.evs_date_tba), Orange, filled = true)
                } else if (!e.locked) {
                    Pill(stringResource(if (show) R.string.evs_open_badge else R.string.ev_until_badge), Orange, filled = true)
                    untilText(e.lockAt, now)?.let { Pill(it, Cyan, filled = true) }
                } else {
                    Pill(stringResource(R.string.ev_locked_badge), LockedGray, filled = true, icon = Icons.Filled.Lock)
                }
            }
            Spacer(Modifier.height(12.dp))
            if (e.dateConfirmed) {
                Caption(stringResource(if (show) R.string.evs_show_at else R.string.ev_ceremony, mskTime(e.ceremonyAt), e.place), color = Color.White.copy(alpha = 0.8f), maxLines = 3)
                Caption(stringResource(R.string.ev_lock_at, mskTime(e.lockAt)), color = Color.White.copy(alpha = 0.8f), maxLines = 2)
            } else {
                Caption(stringResource(R.string.evs_date_tba_hint), color = Color.White.copy(alpha = 0.8f), maxLines = 3)
            }
        }
        if (vm.role == "creator" && show) {
            SvButton(stringResource(R.string.evs_set_date), { dateDialog = true }, Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp), kind = BtnKind.Secondary)
        }
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            StatTile("${e.me.predicted}/${e.me.total}", stringResource(R.string.ev_stat_mine), Modifier.weight(1f), accent = Cyan)
            StatTile(e.participants.toString(), stringResource(R.string.ev_stat_people), Modifier.weight(1f), accent = Amber)
            StatTile(e.me.points.toString(), stringResource(R.string.ev_stat_points), Modifier.weight(1f), accent = GoldFrame)
        }
        Spacer(Modifier.height(14.dp))
        if (!e.locked) {
            val firstEmpty = e.categories.firstOrNull { it.myPick == null }?.id
            SvButton(
                stringResource(if (e.me.predicted == 0) R.string.ev_start else if (firstEmpty != null) R.string.ev_continue else R.string.ev_review),
                { onStart(firstEmpty ?: e.categories.first().id) },
                Modifier.fillMaxWidth().padding(horizontal = 16.dp),
            )
        }
        SectionHeader(stringResource(R.string.ev_rules_title), Modifier.padding(top = 14.dp))
        Column(Modifier.padding(horizontal = 20.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            (if (show) listOf(R.string.evs_rule_1, R.string.evs_rule_2, R.string.evs_rule_3, R.string.ev_rule_5, R.string.evs_rule_5)
            else listOf(R.string.ev_rule_1, R.string.ev_rule_2, R.string.ev_rule_3, R.string.ev_rule_4, R.string.ev_rule_5, R.string.ev_rule_6)).forEach {
                Body("• " + stringResource(it), size = 14.sp, maxLines = 4)
            }
        }
        SectionHeader(stringResource(R.string.ev_points_title), Modifier.padding(top = 14.dp))
        Column(Modifier.padding(horizontal = 20.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            if (show) {
                Body(stringResource(R.string.evs_points), size = 14.sp, maxLines = 4)
            } else {
                Body(stringResource(R.string.ev_points_goty), size = 14.sp, maxLines = 3)
                Body(stringResource(R.string.ev_points_voice), size = 14.sp, maxLines = 3)
                Body(stringResource(R.string.ev_points_craft), size = 14.sp, maxLines = 3)
                Body(stringResource(R.string.ev_points_other), size = 14.sp, maxLines = 3)
            }
            Caption(stringResource(R.string.ev_points_max, e.categories.sumOf { it.points }), maxLines = 3)
        }
    }
    if (dateDialog) ShowDateDialog(vm, e, onDone = { dateDialog = false; onChanged() }, onDismiss = { dateDialog = false })
}

/** The Creator enters the show's start (Moscow time) once it is announced. */
@Composable
private fun ShowDateDialog(vm: AppViewModel, e: EventInfo, onDone: () -> Unit, onDismiss: () -> Unit) {
    val scope = rememberCoroutineScope()
    val fmt = DateTimeFormatter.ofPattern("dd.MM.yyyy HH:mm")
    val msk = ZoneId.of("Europe/Moscow")
    var text by remember { mutableStateOf(instantOf(e.lockAt)?.let { fmt.withZone(msk).format(it) } ?: "") }
    var bad by remember { mutableStateOf(false) }
    androidx.compose.material3.AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Panel,
        title = { Body(stringResource(R.string.evs_set_date), weight = FontWeight.Bold) },
        text = {
            Column {
                Caption(stringResource(R.string.evs_set_date_hint), maxLines = 4)
                Spacer(Modifier.height(8.dp))
                SvField(text, { text = it; bad = false }, "ДД.ММ.ГГГГ ЧЧ:ММ")
                if (bad) Caption(stringResource(R.string.evs_set_date_bad), color = Red)
            }
        },
        confirmButton = {
            SvButton(stringResource(R.string.save), {
                val t = runCatching { java.time.LocalDateTime.parse(text.trim(), fmt).atZone(msk).toInstant() }.getOrNull()
                if (t == null) bad = true else scope.launch {
                    try {
                        vm.api.setEventSchedule(e.id, t.toString())
                        onDone()
                    } catch (ex: CancellationException) {
                        throw ex
                    } catch (ex: Exception) {
                        vm.handle(ex)
                    }
                }
            })
        },
        dismissButton = { SvButton(stringResource(R.string.cancel), onDismiss, kind = BtnKind.Secondary) },
    )
}

@Composable
private fun NomineeCover(vm: AppViewModel, n: EventNominee, kind: String, size: Dp = 52.dp) {
    val g = n.gameId?.let { vm.gamesCache[it] }
    if (g?.cover != null) {
        Cover(g.cover, Modifier.width(size).aspectRatio(0.75f), RoundedCornerShape(8.dp))
    } else {
        Box(Modifier.width(size).aspectRatio(0.75f).clip(RoundedCornerShape(8.dp)).background(Panel2), contentAlignment = Alignment.Center) {
            Text(
                when (kind) { "person" -> "🎤"; "team" -> "🎮"; "adaptation" -> "🎬"; "ugc" -> "🛠️"; "option" -> "❔"; else -> "🕹️" },
                fontSize = 22.sp,
            )
        }
    }
}

@Composable
private fun NominationsTab(vm: AppViewModel, e: EventInfo, onOpen: (String) -> Unit) {
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item {
            Caption(stringResource(R.string.ev_nominations_hint, e.categories.size), maxLines = 3)
            Spacer(Modifier.height(4.dp))
            ProgressLine(e.me.predicted / e.me.total.coerceAtLeast(1).toFloat(), Cyan)
        }
        items(e.categories, key = { it.id }) { c ->
            val pick = c.nominees.firstOrNull { it.id == c.myPick }
            val border = when {
                e.locked -> LockedGray
                pick != null -> Cyan.copy(alpha = 0.6f)
                else -> null
            }
            SvCard(Modifier.fillMaxWidth(), onClick = { onOpen(c.id) }, padding = 12.dp, border = border) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (pick != null) NomineeCover(vm, pick, c.kind, 44.dp)
                    else Box(Modifier.width(44.dp).aspectRatio(0.75f).clip(RoundedCornerShape(8.dp)).background(Panel2), contentAlignment = Alignment.Center) {
                        Text("?", color = Muted, fontSize = 20.sp)
                    }
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Body(catName(c), weight = FontWeight.SemiBold, maxLines = 2)
                        Caption(pick?.label ?: stringResource(R.string.ev_not_picked), color = if (pick != null) Cyan else Muted, maxLines = 1)
                    }
                    Pill("${c.points}", GoldFrame)
                    if (e.locked) {
                        Spacer(Modifier.width(6.dp))
                        Icon(Icons.Filled.Lock, null, tint = LockedGray, modifier = Modifier.size(18.dp))
                    }
                }
            }
        }
    }
}

/** Picking one nominee in a category, with "next" to walk through all of them. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun CategorySheet(vm: AppViewModel, e: EventInfo, c: EventCategory, onPick: (String?) -> Unit, onMove: (String?) -> Unit, onDismiss: () -> Unit) {
    val state = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val idx = e.categories.indexOfFirst { it.id == c.id }
    val next = e.categories.getOrNull(idx + 1)?.id
    val prev = e.categories.getOrNull(idx - 1)?.id
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = state, containerColor = Bg) {
        Column(Modifier.fillMaxWidth().heightIn(max = 680.dp).padding(bottom = 16.dp)) {
            Row(Modifier.padding(horizontal = 20.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Caption(stringResource(R.string.ev_cat_counter, idx + 1, e.categories.size), maxLines = 1)
                    H2(catName(c))
                }
                Pill(stringResource(R.string.ev_points_pill, c.points), GoldFrame)
            }
            if (e.locked) {
                Row(Modifier.padding(horizontal = 20.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Filled.Lock, null, tint = LockedGray, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Caption(stringResource(R.string.ev_fixed), color = LockedGray)
                }
            }
            LazyColumn(Modifier.weight(1f, fill = false), contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items(c.nominees, key = { it.id }) { n ->
                    val on = c.myPick == n.id
                    val won = c.winner == n.id
                    val shape = RoundedCornerShape(16.dp)
                    Row(
                        Modifier.fillMaxWidth().clip(shape)
                            .background(if (on) Cyan.copy(alpha = 0.12f) else Panel)
                            .border(if (on || won) 2.dp else 1.dp, when { won -> GoldFrame; e.locked && on -> LockedGray; on -> Cyan; else -> Stroke }, shape)
                            .clickable(enabled = !e.locked) { onPick(if (on) null else n.id) }
                            .padding(10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        NomineeCover(vm, n, c.kind)
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Body(n.label, weight = FontWeight.SemiBold, maxLines = 2)
                            n.studio?.let { Caption(it, maxLines = 2) }
                            if (won) Caption(stringResource(R.string.ev_winner), color = GoldFrame)
                        }
                        Box(
                            Modifier.size(24.dp).clip(CircleShape).border(2.dp, if (on) Cyan else Faint, CircleShape),
                            contentAlignment = Alignment.Center,
                        ) {
                            if (on) Box(Modifier.size(12.dp).clip(CircleShape).background(if (e.locked) LockedGray else Cyan))
                        }
                    }
                }
            }
            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                SvButton(stringResource(R.string.ev_prev), { onMove(prev) }, Modifier.weight(1f), kind = BtnKind.Secondary, enabled = prev != null)
                SvButton(
                    stringResource(if (next != null) R.string.ev_next else R.string.done),
                    { if (next != null) onMove(next) else onDismiss() },
                    Modifier.weight(1f),
                )
            }
        }
    }
}

@Composable
private fun MyPicksTab(vm: AppViewModel, e: EventInfo, onOpen: (String) -> Unit) {
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        item {
            SvCard(Modifier.fillMaxWidth(), border = if (e.locked) LockedGray else null) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        H2(stringResource(R.string.ev_mine_summary, e.me.predicted, e.me.total))
                        if (e.me.decided > 0) {
                            Caption(stringResource(R.string.ev_mine_score, e.me.guessed, e.me.decided, e.me.points, e.me.accuracy ?: 0), color = Cyan, maxLines = 2)
                        } else {
                            Caption(stringResource(if (e.locked) R.string.ev_mine_locked else R.string.ev_mine_editable), maxLines = 3)
                        }
                    }
                    if (e.locked) Pill(stringResource(R.string.ev_fixed), LockedGray, filled = true, icon = Icons.Filled.Lock)
                }
            }
        }
        items(e.categories, key = { it.id }) { c ->
            val pick = c.nominees.firstOrNull { it.id == c.myPick }
            val hit = c.winner != null && c.winner == c.myPick
            val miss = c.winner != null && c.myPick != null && c.winner != c.myPick
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp))
                    .border(1.dp, when { hit -> GoldFrame; e.locked -> LockedGray; else -> Stroke }, RoundedCornerShape(14.dp))
                    .clickable { onOpen(c.id) }.padding(10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Caption(catName(c), maxLines = 1)
                    Body(pick?.label ?: stringResource(R.string.ev_not_picked), size = 15.sp, weight = FontWeight.SemiBold, color = if (pick == null) Muted else Ink, maxLines = 2)
                    if (miss) Caption(stringResource(R.string.ev_won_instead, c.nominees.firstOrNull { it.id == c.winner }?.label ?: ""), color = Red, maxLines = 2)
                }
                when {
                    hit -> Pill("+${c.points}", GoldFrame, filled = true)
                    e.locked -> Icon(Icons.Filled.Lock, null, tint = LockedGray, modifier = Modifier.size(18.dp))
                }
            }
        }
    }
}

@Composable
private fun BoardTab(vm: AppViewModel, nav: Nav, st: EventState) {
    val b = st.board
    var peek by remember { mutableStateOf<EventUserPicks?>(null) }
    val scope = rememberCoroutineScope()
    if (b == null) { LoadingBox(); return }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        item {
            Caption(
                when {
                    !b.locked -> stringResource(R.string.ev_board_before)
                    b.decided < b.total -> stringResource(R.string.ev_board_live, b.decided, b.total)
                    else -> stringResource(R.string.ev_board_final)
                },
                maxLines = 4,
            )
        }
        if (b.items.isEmpty()) item { EmptyState(stringResource(R.string.ev_board_empty)) }
        items(b.items, key = { it.userId }) { r ->
            val shape = RoundedCornerShape(18.dp)
            Row(
                Modifier.fillMaxWidth().clip(shape).background(if (r.me) Cyan.copy(alpha = 0.08f) else Panel)
                    .border(1.dp, if (r.me) Cyan else Stroke, shape)
                    .clickable {
                        if (b.locked || r.me) scope.launch { peek = runCatching { vm.api.eventUserPicks(st.id, r.userId) }.getOrNull() }
                        else nav.user(r.userId)
                    }
                    .padding(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("${r.place}", color = if (r.place <= 3 && b.decided > 0) GoldFrame else Muted, fontSize = 18.sp, fontWeight = FontWeight.Black,
                    modifier = Modifier.width(34.dp))
                Avatar(r.userId, r.avatarVersion, r.name, 44.dp, ring = true)
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Body(r.name, weight = FontWeight.SemiBold, maxLines = 1, modifier = Modifier.weight(1f, fill = false))
                        NickBadge(r.badge)
                    }
                    Caption(
                        if (b.decided > 0) stringResource(R.string.ev_board_row, r.guessed, r.accuracy ?: 0)
                        else stringResource(R.string.ev_board_row_before, r.predicted, b.total),
                        maxLines = 1,
                    )
                }
                Column(horizontalAlignment = Alignment.End) {
                    Text(r.points.toString(), color = Cyan, fontSize = 20.sp, fontWeight = FontWeight.Black)
                    Caption(stringResource(R.string.ev_stat_points), maxLines = 1)
                }
            }
        }
    }
    peek?.let { p ->
        val e = st.info
        ConfirmDialog(
            stringResource(R.string.ev_peek_title, p.name),
            e?.categories?.joinToString("\n") { c ->
                val n = c.nominees.firstOrNull { it.id == p.picks[c.id] }?.label ?: "—"
                val mark = when { c.winner == null -> ""; c.winner == p.picks[c.id] -> " ✓"; else -> " ✗" }
                "${catName(c)}: $n$mark"
            } ?: "",
            { peek = null }, { peek = null }, confirmText = stringResource(R.string.close), danger = false,
        )
    }
}

@Composable
private fun ResultsTab(vm: AppViewModel, st: EventState, e: EventInfo) {
    val creator = vm.role == "creator"
    val scope = rememberCoroutineScope()
    var confirm by remember { mutableStateOf<Pair<EventCategory, EventNominee?>?>(null) }
    val decided = e.categories.count { it.winner != null }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item {
            Caption(
                when {
                    !e.locked -> stringResource(R.string.ev_results_before)
                    decided == 0 -> stringResource(R.string.ev_results_waiting)
                    else -> stringResource(R.string.ev_results_count, decided, e.categories.size)
                },
                maxLines = 4,
            )
            if (creator && e.locked) Caption(stringResource(R.string.ev_results_creator), color = Amber, maxLines = 3)
        }
        items(e.categories, key = { it.id }) { c ->
            val total = c.nominees.sumOf { it.picks ?: 0 }.coerceAtLeast(1)
            SvCard(Modifier.fillMaxWidth(), padding = 12.dp, border = if (c.winner != null) GoldFrame else null) {
                Body(catName(c), weight = FontWeight.Bold, maxLines = 2)
                Spacer(Modifier.height(6.dp))
                val shown = if (c.winner != null || creator && e.locked) c.nominees else c.nominees.filter { it.id == c.myPick }
                if (c.winner == null && !(creator && e.locked)) {
                    Caption(stringResource(if (e.locked) R.string.ev_results_cat_waiting else R.string.ev_results_before_short), maxLines = 2)
                }
                shown.forEach { n ->
                    val won = c.winner == n.id
                    Row(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp))
                            .then(if (creator && e.locked) Modifier.clickable { confirm = c to (if (won) null else n) } else Modifier)
                            .padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(if (won) "🏆" else if (c.myPick == n.id) "•" else " ", fontSize = 16.sp, modifier = Modifier.width(26.dp))
                        Column(Modifier.weight(1f)) {
                            Body(n.label, size = 14.sp, weight = if (won) FontWeight.Bold else FontWeight.Normal, color = if (won) GoldFrame else Ink, maxLines = 1)
                            if (n.picks != null) {
                                ProgressLine((n.picks.toFloat() / total), if (won) GoldFrame else Cyan.copy(alpha = 0.5f), Modifier.padding(top = 2.dp))
                            }
                        }
                        if (n.picks != null) Caption("${n.picks * 100 / total}%", Modifier.padding(start = 8.dp), maxLines = 1)
                        if (c.myPick == n.id) Icon(Icons.Filled.CheckCircle, null, tint = if (won) GoldFrame else Cyan, modifier = Modifier.padding(start = 6.dp).size(16.dp))
                    }
                }
            }
        }
    }
    confirm?.let { (c, n) ->
        ConfirmDialog(
            if (n != null) stringResource(R.string.ev_set_winner, n.label) else stringResource(R.string.ev_clear_winner),
            catName(c),
            { scope.launch { st.setWinner(c.id, n?.id) }; confirm = null },
            { confirm = null },
            danger = false,
        )
    }
}

@Composable
fun EventAchievementsList(items: List<EventAch>, modifier: Modifier = Modifier, header: String? = null) {
    LazyColumn(modifier, contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        header?.let { item { Caption(it, maxLines = 4) } }
        if (items.isEmpty()) item { EmptyState(stringResource(R.string.ev_ach_empty)) }
        items(items, key = { it.event + it.code }) { a -> EventAchRow(a) }
    }
}

@Composable
fun EventAchRow(a: EventAch) {
    val got = a.unlockedAt != null
    val frame = if (a.gold) GoldFrame else Cyan
    val shape = RoundedCornerShape(18.dp)
    Row(
        Modifier.fillMaxWidth().alpha(if (got) 1f else 0.55f).clip(shape)
            .background(if (got && a.gold) GoldFrame.copy(alpha = 0.10f) else Panel)
            .border(if (a.gold) 2.dp else 1.dp, if (got) frame else Stroke, shape).padding(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier.size(48.dp).clip(CircleShape).background(Panel2).border(2.dp, if (got) frame else Faint, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            if (got) Text(a.emoji, fontSize = 22.sp) else Icon(Icons.Filled.Lock, null, tint = Faint, modifier = Modifier.size(20.dp))
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Body(if (isRussian()) a.title else a.titleEn, weight = FontWeight.SemiBold, maxLines = 1)
            Caption(if (isRussian()) a.description else a.descriptionEn, maxLines = 2)
            if (a.eventTitle.isNotBlank()) Caption(if (isRussian()) a.eventTitle else a.eventTitleEn, color = frame, maxLines = 1)
        }
        if (a.gold) Pill(stringResource(R.string.ev_ach_rare), GoldFrame, filled = got)
    }
}

/** Profile: event achievements that stay forever ("Svaga Archive Awards Predictions"). */
@Composable
fun EventAchievementsScreen(vm: AppViewModel, nav: Nav) {
    var list by remember { mutableStateOf<List<EventAch>?>(null) }
    LaunchedEffect(Unit) { list = runCatching { vm.api.eventAchievements() }.getOrDefault(emptyList()) }
    Column(Modifier.fillMaxSize().background(Bg)) {
        TopBar(stringResource(R.string.ev_ach_profile_title), nav::back, subtitle = stringResource(R.string.evq_ach_sub)) {
            SvChip(stringResource(R.string.evq_all_events), false, { nav.go(Routes.QUESTS) }, accent = Amber)
        }
        val l = list
        if (l == null) LoadingBox() else EventAchievementsList(l, Modifier.fillMaxSize(), header = stringResource(R.string.ev_ach_profile_hint))
    }
}
