package com.svaga.archive.desktop

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ExitToApp
import androidx.compose.material.icons.filled.Download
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.awt.Desktop
import java.net.URI
import java.util.Locale

/** Emoji and two colours of each achievement, taken from the Android app at build time. */
object AchLooks {
    data class Look(val emoji: String, val a: Color, val b: Color)

    val map: Map<String, Look> by lazy {
        val text = AchLooks::class.java.getResourceAsStream("/achlooks.txt")?.bufferedReader()?.readText() ?: ""
        text.lines().mapNotNull { line ->
            val p = line.split('\t')
            if (p.size < 4) null else p[0] to Look(p[1], Color(p[2].removePrefix("0x").toLong(16)), Color(p[3].removePrefix("0x").toLong(16)))
        }.toMap()
    }

    fun of(a: AchItem): Look = map[a.code] ?: map[a.category] ?: Look(a.emoji ?: "🏆", Cyan, Purple)
}

@Composable
fun ProfileScreen(app: AppState) {
    var ach by remember { mutableStateOf<Achievements?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var reload by remember { mutableIntStateOf(0) }
    LaunchedEffect(reload) {
        error = null
        try {
            ach = app.api.achievements()
        } catch (e: Exception) {
            error = errorText(e)
        }
    }
    val p = app.profile
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(24.dp)) {
        Card(Modifier.fillMaxWidth(), padding = 24.dp) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (p != null) Avatar(p.id, p.avatarVersion, p.displayName.ifBlank { p.email }, 96.dp)
                Spacer(Modifier.width(20.dp))
                Column(Modifier.weight(1f)) {
                    Title(p?.displayName?.ifBlank { p.email } ?: "…", size = 28.sp)
                    val level = ach?.level ?: p?.level ?: 1
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Pill(L.t("level", level), Cyan, filled = true)
                        Spacer(Modifier.width(8.dp))
                        Body(levelName(level), color = Purple, weight = FontWeight.SemiBold)
                    }
                    ach?.let { a ->
                        Spacer(Modifier.height(12.dp))
                        val span = (a.levelTo - a.levelFrom).coerceAtLeast(1)
                        ProgressLine((a.sp - a.levelFrom) / span.toFloat(), Cyan, height = 8.dp)
                        Spacer(Modifier.height(6.dp))
                        Caption("${a.sp} SP · " + L.t("sp_to_next", (a.levelTo - a.sp).coerceAtLeast(0)))
                    }
                }
            }
        }
        Spacer(Modifier.height(16.dp))
        val lib = app.library.values
        val hours = app.playtime.values.sum() / 3600
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Stat(lib.count { it.status != null }.toString(), L.t("games_total"), Cyan, Modifier.weight(1f))
            Stat(lib.count { it.status == "completed" }.toString(), L.t("games_done"), Green, Modifier.weight(1f))
            Stat(hours.toString(), L.t("hours_total"), Amber, Modifier.weight(1f))
            Stat(ach?.items?.count { it.unlockedAt != null }?.toString() ?: "…", L.t("ach_got"), Purple, Modifier.weight(1f))
        }
        SectionTitle(L.t("nav_library"))
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            STATUSES.forEach { s -> Stat(lib.count { it.status == s }.toString(), statusName(s), statusColor(s), Modifier.weight(1f)) }
        }
        if (error != null) {
            Spacer(Modifier.height(16.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Body(error!!, color = Red)
                Spacer(Modifier.width(10.dp))
                SvButton(L.t("retry"), { reload++ }, kind = BtnKind.Secondary)
            }
        }
        Spacer(Modifier.height(16.dp))
        SvButton(L.t("nav_achievements") + " →", { app.go(Screen.Achievements) }, kind = BtnKind.Secondary)
        DayStats(app)
        PlatformMapCard(app)
        MyEvents(app)
    }
}

@Composable
private fun Stat(value: String, label: String, color: Color, modifier: Modifier) {
    Card(modifier, padding = 14.dp) {
        Text(value, color = color, fontSize = 26.sp, fontWeight = FontWeight.Black)
        Caption(label, maxLines = 1)
    }
}

@Composable
fun AchievementsScreen(app: AppState) {
    var ach by remember { mutableStateOf<Achievements?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var reload by remember { mutableIntStateOf(0) }
    var filter by remember { mutableStateOf("all") }
    LaunchedEffect(reload) {
        error = null
        try {
            ach = app.api.achievements()
        } catch (e: Exception) {
            error = errorText(e)
        }
    }
    val a = ach
    Column(Modifier.fillMaxSize().padding(horizontal = 24.dp)) {
        Row(Modifier.fillMaxWidth().padding(top = 20.dp, bottom = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Title(L.t("nav_achievements"))
            Spacer(Modifier.width(14.dp))
            if (a != null) Caption("${a.items.count { it.unlockedAt != null }} / ${a.items.count { !it.hidden }} · ${a.sp} SP")
            Spacer(Modifier.weight(1f))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("all" to "ach_all", "done" to "ach_done", "progress" to "ach_progress").forEach { (k, t) -> Chip(L.t(t), filter == k, { filter = k }) }
            }
        }
        when {
            a == null && error != null -> ErrorBox(error!!, { reload++ })
            a == null -> Loading()
            else -> {
                val list = a.items.filter { !it.hidden }.filter {
                    when (filter) {
                        "done" -> it.unlockedAt != null
                        "progress" -> it.unlockedAt == null || !it.maxed
                        else -> true
                    }
                }.sortedWith(compareByDescending<AchItem> { it.unlockedAt != null }.thenByDescending { it.progress / it.goal.coerceAtLeast(1).toFloat() })
                LazyVerticalGrid(
                    GridCells.Adaptive(340.dp), Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 24.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    if (list.isEmpty()) item(span = { GridItemSpan(maxLineSpan) }) { Empty(L.t("nothing")) }
                    items(list, key = { it.code }) { AchCard(it) }
                }
            }
        }
    }
}

@Composable
private fun AchCard(a: AchItem) {
    val got = a.unlockedAt != null
    val look = AchLooks.of(a)
    val secretLocked = a.secret && !got
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Panel)
            .border(1.dp, if (got) look.a.copy(alpha = 0.6f) else Stroke, RoundedCornerShape(16.dp)).padding(14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier.size(56.dp).clip(CircleShape).alpha(if (got) 1f else 0.45f)
                .background(Brush.linearGradient(listOf(look.a, look.b))),
            contentAlignment = Alignment.Center,
        ) {
            if (secretLocked) Icon(Icons.Filled.Lock, null, tint = Color.White) else Text(a.emoji ?: look.emoji, fontSize = 26.sp)
        }
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Body(if (secretLocked) "???" else achTitle(a), weight = FontWeight.Bold, maxLines = 1)
            Caption(if (secretLocked) "" else achDescription(a), maxLines = 2)
            if (!a.maxed && !secretLocked) {
                Spacer(Modifier.height(6.dp))
                ProgressLine(a.progress / a.goal.coerceAtLeast(1).toFloat(), look.a)
                Spacer(Modifier.height(3.dp))
                Caption("${a.progress.coerceAtMost(a.goal)} / ${a.goal}" + if (a.tiers.size > 1) "  ·  " + L.t("ach_tier", (a.tier + 1).coerceAtMost(a.tiers.size), a.tiers.size) else "", maxLines = 1)
            }
            if (got && a.rarity > 0) Caption(L.t("ach_rarity", String.format(Locale.US, "%.1f", a.rarity)), color = Faint, maxLines = 1)
        }
    }
}

@Composable
fun SettingsScreen(app: AppState) {
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(24.dp).widthIn(max = 720.dp)) {
        Title(L.t("nav_settings"))
        SectionTitle(L.t("account"))
        Card(Modifier.fillMaxWidth()) {
            val p = app.profile
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (p != null) Avatar(p.id, p.avatarVersion, p.displayName.ifBlank { p.email }, 48.dp)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Body(p?.displayName?.ifBlank { null } ?: p?.email ?: "", weight = FontWeight.Bold)
                    Caption(p?.email?.takeUnless { it.endsWith("@id.svaga.invalid") } ?: "")
                }
                SvButton(L.t("logout"), { app.logout() }, kind = BtnKind.Danger, icon = Icons.AutoMirrored.Filled.ExitToApp)
            }
            Spacer(Modifier.height(10.dp))
            Caption(L.t("sync_hint"))
            Caption(L.t("refresh_auto"))
        }
        SvagaIdCard(app)
        AccountSecurityCard(app)
        FeedbackCard(app)
        SectionTitle(L.t("language"))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Chip("Русский", L.ru, { L.set("ru") })
            Chip("English", !L.ru, { L.set("en") })
        }
        SectionTitle(L.t("about"))
        Card(Modifier.fillMaxWidth()) {
            NetLogo()
            Spacer(Modifier.height(10.dp))
            Body(L.t("version", APP_VERSION))
            Spacer(Modifier.height(12.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                SvButton(L.t("updates"), { browse("https://github.com/SvagaGames/svaga-archive/releases/tag/desktop-latest") }, kind = BtnKind.Secondary, icon = Icons.Filled.Download)
                SvButton(L.t("phone_app"), { browse("https://github.com/SvagaGames/svaga-archive/releases/latest/download/SvagaArchive.apk") }, kind = BtnKind.Secondary)
            }
        }
    }
}

fun browse(url: String) {
    runCatching { if (Desktop.isDesktopSupported()) Desktop.getDesktop().browse(URI(url)) }
}
