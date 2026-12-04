package com.svaga.archive.desktop

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Casino
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private val ZOOM = listOf(5f, 3.4f, 2.4f, 1.7f, 1.25f)

@Composable
fun QuizScreen(app: AppState) {
    var state by remember { mutableStateOf<QuizState?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var attempt by remember { mutableIntStateOf(0) }
    LaunchedEffect(attempt) {
        error = null
        try { state = app.api.quizToday() } catch (e: Exception) { error = errorText(e) }
    }
    val scope = rememberCoroutineScope()
    var q by remember { mutableStateOf("") }
    var found by remember { mutableStateOf<List<Game>>(emptyList()) }
    var busy by remember { mutableStateOf(false) }
    LaunchedEffect(q) {
        if (q.trim().length < 2) { found = emptyList(); return@LaunchedEffect }
        delay(350)
        found = runCatching { app.api.search(q.trim(), null, 0).items.take(8) }.getOrDefault(emptyList())
    }
    Row(Modifier.fillMaxSize()) {
        Column(Modifier.weight(1.4f).fillMaxHeight().verticalScroll(rememberScrollState()).padding(24.dp)) {
            Title(L.a("quiz_title"))
            Caption(L.a("quiz_subtitle"))
            Spacer(Modifier.height(14.dp))
            val s = state
            when {
                s == null && error != null -> ErrorBox(error!!, { attempt++ }, Modifier.height(300.dp))
                s == null -> Loading(Modifier.height(300.dp))
                else -> {
                    val zoom by animateFloatAsState(if (s.finished) 1f else ZOOM.getOrElse(s.attempts) { 1.2f }, tween(700))
                    Box(Modifier.fillMaxWidth().aspectRatio(16f / 9f).clip(RoundedCornerShape(18.dp)).background(Panel2)) {
                        NetImage(
                            s.image,
                            Modifier.fillMaxSize().graphicsLayer {
                                scaleX = zoom; scaleY = zoom
                                transformOrigin = TransformOrigin(s.fx, s.fy)
                            },
                            ContentScale.Crop,
                        )
                    }
                    Spacer(Modifier.height(12.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Pill(L.a("quiz_attempts", s.maxAttempts - s.attempts), if (s.finished) Muted else Cyan, filled = true)
                        Spacer(Modifier.width(8.dp))
                        if (s.streak > 0) Pill("🔥 ${s.streak} " + L.a("quiz_streak"), Amber)
                        Spacer(Modifier.width(8.dp))
                        Caption("${s.solvedToday}/${s.playedToday} " + L.a("quiz_today_stat"))
                    }
                    Spacer(Modifier.height(12.dp))
                    if (s.finished) {
                        Card(Modifier.fillMaxWidth(), border = if (s.solved) Green else Red) {
                            Title(L.a(if (s.solved) "quiz_win" else "quiz_lose"), size = 22.sp)
                            if (s.solved) Body(L.a("quiz_points", s.points), color = Green, weight = FontWeight.Bold)
                            s.answer?.let { g ->
                                Spacer(Modifier.height(10.dp))
                                Row(Modifier.clip(RoundedCornerShape(10.dp)).clickable { app.remember(listOf(g)); app.open(Screen.GamePage(g.id)) }
                                    .pointerHoverIcon(PointerIcon.Hand).padding(4.dp), verticalAlignment = Alignment.CenterVertically) {
                                    Cover(g.cover, g.name, Modifier.size(54.dp, 72.dp), corner = 8.dp)
                                    Spacer(Modifier.width(12.dp))
                                    Column {
                                        Body(g.name, weight = FontWeight.Bold)
                                        Caption(listOfNotNull(g.year?.toString(), g.platforms.firstOrNull()).joinToString(" · "))
                                    }
                                }
                            }
                            Spacer(Modifier.height(8.dp))
                            Caption(L.a("quiz_come_back"))
                        }
                    } else {
                        Field(q, { q = it }, L.a("quiz_search"), leading = Icons.Filled.Search)
                        found.forEach { g ->
                            Row(
                                Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).clickable(enabled = !busy) {
                                    busy = true
                                    scope.launch {
                                        try { state = app.api.quizGuess(g.id); q = "" } catch (e: Exception) { app.toast = errorText(e) } finally { busy = false }
                                    }
                                }.pointerHoverIcon(PointerIcon.Hand).padding(8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Cover(g.cover, g.name, Modifier.size(30.dp, 40.dp), corner = 6.dp)
                                Spacer(Modifier.width(10.dp))
                                Body(g.name, Modifier.weight(1f), maxLines = 1)
                                Caption(g.year?.toString() ?: "")
                            }
                        }
                    }
                    if (s.guesses.isNotEmpty()) {
                        Spacer(Modifier.height(10.dp))
                        s.guesses.forEach { (_, name) -> Caption("✗ $name", color = Red) }
                    }
                    val hints = listOfNotNull(
                        s.year?.let { L.a("quiz_hint_year") to it.toString() }, s.platform?.let { L.a("quiz_hint_platform") to it },
                        s.genre?.let { L.a("quiz_hint_genre") to it }, s.developer?.let { L.a("quiz_hint_dev") to it },
                    )
                    if (hints.isNotEmpty()) {
                        SectionTitle(L.a("quiz_hints"))
                        hints.forEach { (k, v) -> Body("$k: $v", size = 14.sp) }
                    }
                    Spacer(Modifier.height(12.dp))
                    Caption(L.a("quiz_rules"))
                }
            }
        }
        Column(Modifier.weight(1f).fillMaxHeight().background(Panel.copy(alpha = 0.5f)).padding(20.dp)) { QuizBoard(app) }
    }
}

@Composable
private fun QuizBoard(app: AppState) {
    var week by remember { mutableStateOf(true) }
    val (rows, error, retry) = rememberLoad(week) { app.api.quizBoard(week) }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Title(L.a("quiz_board"), size = 20.sp)
        Spacer(Modifier.weight(1f))
        Chip(L.a("quiz_week"), week, { week = true })
        Spacer(Modifier.width(6.dp))
        Chip(L.a("quiz_all_time"), !week, { week = false })
    }
    Spacer(Modifier.height(10.dp))
    when {
        rows == null && error != null -> ErrorBox(error, retry)
        rows == null -> Loading()
        rows.isEmpty() -> Empty(L.a("quiz_board_empty"))
        else -> Column(Modifier.verticalScroll(rememberScrollState())) {
            rows.forEach { r ->
                Row(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(if (r.me) Cyan.copy(alpha = 0.10f) else Color.Transparent)
                        .clickable { app.open(Screen.User(r.userId)) }.pointerHoverIcon(PointerIcon.Hand).padding(horizontal = 8.dp, vertical = 7.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(when (r.rank) { 1 -> "🥇"; 2 -> "🥈"; 3 -> "🥉"; else -> "${r.rank}" }, color = Muted, fontSize = 15.sp, modifier = Modifier.width(34.dp))
                    Avatar(r.userId, r.avatarVersion, r.name, 32.dp)
                    Spacer(Modifier.width(10.dp))
                    Body(r.name, Modifier.weight(1f), color = if (r.me) Cyan else Ink, weight = FontWeight.SemiBold, maxLines = 1)
                    Body("${r.value}", color = Amber, weight = FontWeight.Bold)
                }
            }
        }
    }
}

/** "What to play?": a random game from the library by source, platform and genre. */
@Composable
fun WheelScreen(app: AppState) {
    var source by remember { mutableStateOf("backlog") }
    var platform by remember { mutableStateOf<String?>(null) }
    var genre by remember { mutableStateOf<String?>(null) }
    val all = app.library.values.filter { if (source == "fav") it.favorite else it.status == source }.mapNotNull { app.games[it.gameId] }
    val pool = all.filter { g -> (platform == null || platform in g.platforms) && (genre == null || genre in g.genres) }
    var shown by remember { mutableStateOf<Game?>(null) }
    var spin by remember { mutableIntStateOf(0) }
    var spinning by remember { mutableStateOf(false) }
    LaunchedEffect(spin) {
        if (spin == 0 || pool.isEmpty()) return@LaunchedEffect
        spinning = true
        var d = 45L
        repeat(18) {
            shown = pool.random()
            delay(d)
            d = (d * 1.17).toLong()
        }
        shown = pool.random()
        spinning = false
    }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(24.dp)) {
        Title(L.a("wheel_title"))
        Caption(L.a("wheel_subtitle"))
        Spacer(Modifier.height(14.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf("backlog", "playing", "dropped", "fav").forEach { s ->
                Chip(if (s == "fav") L.a("wheel_favorites") else statusName(s), source == s, { source = s; shown = null }, accent = if (s == "fav") Pink else statusColor(s))
            }
        }
        Spacer(Modifier.height(10.dp))
        val platforms = all.flatMap { it.platforms }.groupingBy { it }.eachCount().entries.sortedByDescending { it.value }.map { it.key }.take(14)
        val genres = all.flatMap { it.genres }.groupingBy { it }.eachCount().entries.sortedByDescending { it.value }.map { it.key }.take(14)
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Chip(L.a("wheel_any_platform"), platform == null, { platform = null }, accent = Purple)
            platforms.forEach { p -> Chip(p, platform == p, { platform = p }, accent = Purple) }
        }
        Spacer(Modifier.height(6.dp))
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Chip(L.a("wheel_any_genre"), genre == null, { genre = null }, accent = Amber)
            genres.forEach { g -> Chip(g, genre == g, { genre = g }, accent = Amber) }
        }
        Spacer(Modifier.height(18.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            val g = shown
            Box(
                Modifier.size(220.dp, 293.dp).clip(RoundedCornerShape(20.dp)).border(2.dp, if (spinning) Purple else Cyan, RoundedCornerShape(20.dp)),
                contentAlignment = Alignment.Center,
            ) {
                if (g != null) Cover(g.cover, g.name, Modifier.fillMaxSize(), corner = 20.dp) else Text("🎲", fontSize = 64.sp)
            }
            Spacer(Modifier.width(24.dp))
            Column {
                if (g != null) {
                    Title(g.name)
                    Caption(listOfNotNull(g.year?.toString(), g.platforms.take(3).joinToString(", ").ifBlank { null }).joinToString(" · "))
                    Spacer(Modifier.height(12.dp))
                }
                Caption(L.a("wheel_pool", pool.size))
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    SvButton(L.a(if (g == null) "wheel_spin" else "wheel_again"), { spin++ }, icon = Icons.Filled.Casino, enabled = pool.isNotEmpty() && !spinning, accent = Purple)
                    if (g != null && !spinning) SvButton(L.a("wheel_open"), { app.open(Screen.GamePage(g.id)) }, kind = BtnKind.Secondary)
                }
                if (pool.isEmpty()) {
                    Spacer(Modifier.height(10.dp))
                    Caption(L.a("wheel_empty_hint"))
                }
            }
        }
    }
}
