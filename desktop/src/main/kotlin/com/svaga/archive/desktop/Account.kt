package com.svaga.archive.desktop

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.OffsetDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale

fun providerTitle(p: String) = when (p) {
    "google" -> "Google"
    "vk" -> "VK ID"
    "yandex" -> if (L.ru) "Яндекс ID" else "Yandex ID"
    "telegram" -> "Telegram"
    "max" -> "MAX"
    else -> p
}

/** Google, VK and Telegram on the sign-in screen: they confirm the code this PC shows. Plus the Yandex note. */
@Composable
fun QuickSignIn(app: AppState, code: String) {
    var prov by remember { mutableStateOf<Pair<List<String>, List<String>>?>(null) }
    var bot by remember { mutableStateOf<String?>(null) }
    var maxBot by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(Unit) {
        prov = runCatching { app.api.providers() }.getOrNull() ?: (emptyList<String>() to emptyList())
        bot = runCatching { app.api.telegramBot() }.getOrNull()
        maxBot = runCatching { app.api.maxBot() }.getOrNull()
    }
    val p = prov ?: return
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        p.first.filter { it == "google" || it == "vk" }.forEach { pr ->
            SvButton(L.t("sign_with", providerTitle(pr)), { browse(app.api.oauthUrl(pr, code)) }, Modifier.fillMaxWidth().padding(bottom = 8.dp),
                accent = if (pr == "vk") Color(0xFF0077FF) else Color.White)
        }
        bot?.let { b ->
            SvButton("✈ " + L.t("sign_with", "Telegram"), { browse("https://t.me/$b?start=login_${code.replace("-", "")}") },
                Modifier.fillMaxWidth().padding(bottom = 8.dp), accent = Color(0xFF2AABEE))
        }
        maxBot?.let { b ->
            SvButton(L.t("sign_with", "MAX"), { browse("https://max.ru/$b?startapp=login_${code.replace("-", "")}") },
                Modifier.fillMaxWidth().padding(bottom = 8.dp), accent = Color(0xFF7A5CFA))
        }
        p.second.forEach { Caption(L.a("provider_off", providerTitle(it)), Modifier.padding(bottom = 6.dp), color = Amber) }
        Caption(L.t("quick_hint"))
    }
}

/** Settings: which sign-in methods the account has; link Google / VK / Telegram in the browser, unlink. */
@Composable
fun SvagaIdCard(app: AppState) {
    val scope = rememberCoroutineScope()
    var ids by remember { mutableStateOf<Identities?>(null) }
    var prov by remember { mutableStateOf<Pair<List<String>, List<String>>?>(null) }
    var bot by remember { mutableStateOf<String?>(null) }
    var watching by remember { mutableStateOf(false) }
    suspend fun load() { runCatching { app.api.identities() }.getOrNull()?.let { ids = it } }
    LaunchedEffect(Unit) {
        load()
        prov = runCatching { app.api.providers() }.getOrNull() ?: (emptyList<String>() to emptyList())
        bot = runCatching { app.api.telegramBot() }.getOrNull()
    }
    // after a link opened in the browser: check every few seconds for two minutes
    LaunchedEffect(watching) {
        if (!watching) return@LaunchedEffect
        repeat(30) { delay(4000); load() }
        watching = false
    }
    val i = ids ?: return
    val p = prov ?: return
    val linked = i.items.associateBy { it.provider }
    val rows = listOf("google", "vk", "telegram").filter { it in linked || (if (it == "telegram") bot != null else it in p.first) }
    SectionTitle(L.t("svaga_id"))
    Card(Modifier.fillMaxWidth()) {
        Caption(L.t("svaga_id_hint"))
        Spacer(Modifier.height(10.dp))
        Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Body(L.t("email_pass"), weight = FontWeight.SemiBold)
                Caption(L.t(if (i.hasPassword) "has_pass" else "no_pass"))
            }
        }
        rows.forEach { pr ->
            val li = linked[pr]
            Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Body(providerTitle(pr), weight = FontWeight.SemiBold)
                    Caption(li?.let { x -> x.name ?: x.email ?: L.t("linked_ok") } ?: L.t("not_linked"), color = if (li != null) Green else Muted)
                }
                if (li != null) {
                    SvButton(L.t("unlink"), {
                        scope.launch {
                            try { app.api.unlinkIdentity(pr); load() } catch (e: Exception) {
                                app.toast = if ((e as? ApiException)?.code == "last_method") L.a("err_last_method") else errorText(e)
                            }
                        }
                    }, kind = BtnKind.Danger)
                } else {
                    SvButton(L.t("link"), {
                        scope.launch {
                            try {
                                browse(if (pr == "telegram") app.api.telegramLinkUrl() else app.api.identityLinkUrl(pr))
                                watching = true
                            } catch (e: Exception) { app.toast = errorText(e) }
                        }
                    })
                }
            }
        }
        p.second.forEach { Caption(L.a("provider_off", providerTitle(it)), Modifier.padding(top = 6.dp), color = Amber) }
        if (watching) Caption(L.t("link_wait"), Modifier.padding(top = 6.dp))
    }
}

/** Daily statistics: one square per day; a click tells what it was — games, friends, comments, likes. */
@Composable
fun DayStats(app: AppState) {
    val (days, _, _) = rememberLoad(Unit) { app.api.activity(182) }
    val d = days ?: return
    var picked by remember { mutableStateOf<LocalDate?>(null) }
    val by = remember(d) { d.associateBy { it.day } }
    val max = (d.maxOfOrNull { it.count } ?: 1).coerceAtLeast(1)
    val today = LocalDate.now()
    val firstMonday = today.minusDays((today.dayOfWeek.value - 1).toLong()).minusWeeks(51)
    SectionTitle(L.a("activity_title"))
    Card(Modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState(Int.MAX_VALUE)), horizontalArrangement = Arrangement.spacedBy(3.dp)) {
            for (w in 0 until 52) {
                Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    for (k in 0 until 7) {
                        val date = firstMonday.plusWeeks(w.toLong()).plusDays(k.toLong())
                        val n = by[date.toString()]?.count ?: 0
                        val color = when {
                            date.isAfter(today) -> Color.Transparent
                            n == 0 -> Panel2
                            else -> Green.copy(alpha = 0.3f + 0.7f * (n.toFloat() / max).coerceIn(0f, 1f))
                        }
                        Box(
                            Modifier.size(13.dp).clip(RoundedCornerShape(3.dp)).background(color)
                                .then(if (date == picked) Modifier.border(1.5.dp, Cyan, RoundedCornerShape(3.dp)) else Modifier)
                                .clickable(enabled = !date.isAfter(today)) { picked = if (picked == date) null else date },
                        )
                    }
                }
            }
        }
        Spacer(Modifier.height(10.dp))
        val p = picked
        val fmt = DateTimeFormatter.ofPattern("d MMMM", Locale(if (L.ru) "ru" else "en"))
        if (p == null) {
            Caption(L.a("act_tap_hint"))
        } else {
            val x = by[p.toString()]
            Body(
                if (x == null || x.count == 0) L.a("act_day_empty", p.format(fmt))
                else L.a("act_day", p.format(fmt), x.library, x.friends, x.comments, x.likes) + played(x.seconds),
                size = 14.sp,
            )
        }
    }
}

/** My events: library changes together with new friends, comments and likes, newest first. */
@Composable
fun MyEvents(app: AppState) {
    val (social, _, _) = rememberLoad(Unit) {
        val ev = app.api.myEvents(20)
        val missing = ev.mapNotNull { it.gameId }.distinct().filter { !app.games.containsKey(it) }
        if (missing.isNotEmpty()) runCatching { app.remember(app.api.gamesByIds(missing)) }
        ev
    }
    fun ms(iso: String?) = runCatching { OffsetDateTime.parse(iso).toInstant().toEpochMilli() }.getOrDefault(0L)
    val lib = app.library.values.filter { it.status != null || it.favorite }.sortedByDescending { it.updatedAt }.take(8)
    val all = (lib.map { ms(it.updatedAt) to (it as Any) } + social.orEmpty().map { ms(it.at) to (it as Any) })
        .sortedByDescending { it.first }.take(10)
    val fmt = DateTimeFormatter.ofPattern("d MMM", Locale(if (L.ru) "ru" else "en"))
    fun day(iso: String?) = runCatching { OffsetDateTime.parse(iso).format(fmt) }.getOrDefault("")
    SectionTitle(L.a("my_events"))
    if (all.isEmpty()) { Caption(L.t("ev_empty")); return }
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        all.forEach { (_, x) ->
            when (x) {
                is LibraryItem -> {
                    val g = app.games[x.gameId]
                    EventRow(day(x.updatedAt), { app.go(Screen.GamePage(x.gameId)) }, cover = g?.cover, coverName = g?.name ?: "#${x.gameId}",
                        title = g?.name ?: "#${x.gameId}", sub = x.status?.let { statusName(it) } ?: "♥", subColor = x.status?.let { statusColor(it) } ?: Pink)
                }
                is MyEvent -> {
                    val g = x.gameId?.let { app.games[it] }
                    val gn = g?.name ?: x.gameId?.let { "#$it" } ?: ""
                    val (icon, title) = when (x.kind) {
                        "friend" -> "👥" to L.a("myev_friend", x.name ?: "")
                        "comment" -> "💬" to L.a("myev_comment", gn)
                        "news_comment" -> "💬" to L.a("myev_news_comment", x.name ?: "")
                        "like_comment" -> "❤" to L.a("myev_like_comment", x.name ?: "", gn)
                        "like_list" -> "❤" to L.a("myev_like_list", x.name ?: "")
                        "like_news" -> "❤" to L.a("myev_like_news", x.name ?: "")
                        else -> "•" to x.kind
                    }
                    val open: () -> Unit = {
                        when (x.kind) {
                            "friend" -> x.userId?.let { app.go(Screen.User(it)) }
                            "comment", "like_comment" -> x.gameId?.let { app.go(Screen.GamePage(it)) }
                            "news_comment", "like_news" -> app.go(Screen.News)
                            "like_list" -> x.ref?.let { app.go(Screen.ListPage(it)) }
                        }
                    }
                    val withCover = g != null && (x.kind == "comment" || x.kind == "like_comment")
                    EventRow(day(x.at), open, cover = if (withCover) g?.cover else null, coverName = if (withCover) g?.name ?: "" else null, icon = icon,
                        title = title, sub = x.text?.let { "«$it»" }, subColor = Muted)
                }
            }
        }
    }
}

@Composable
private fun EventRow(
    date: String, onClick: () -> Unit, cover: String? = null, coverName: String? = null, icon: String = "",
    title: String, sub: String?, subColor: Color,
) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(Panel).clickable(onClick = onClick).padding(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Caption(date, Modifier.width(60.dp))
        if (coverName != null) Cover(cover, coverName, Modifier.width(40.dp).height(53.dp), corner = 8.dp)
        else Box(Modifier.width(40.dp).height(53.dp).clip(RoundedCornerShape(8.dp)).background(Panel2), contentAlignment = Alignment.Center) { Text(icon, fontSize = 18.sp) }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Body(title, weight = FontWeight.SemiBold, maxLines = 2)
            sub?.let { Caption(it, color = subColor, maxLines = 2) }
        }
    }
}

/** " · в игре 1 ч 30 мин" for a day with time logged. */
private fun played(seconds: Long): String {
    if (seconds < 60) return ""
    val h = (seconds / 3600).toInt()
    val m = ((seconds % 3600) / 60).toInt()
    return " · " + when {
        h > 0 && m > 0 -> L.a("act_time_hm", h, m)
        h > 0 -> L.a("act_time_h", h)
        else -> L.a("act_time_m", m)
    }
}


/** A bug report or an idea straight to the creator. */
@Composable
fun FeedbackCard(app: AppState) {
    val scope = rememberCoroutineScope()
    var kind by remember { mutableStateOf("bug") }
    var text by remember { mutableStateOf("") }
    var withLog by remember { mutableStateOf(true) }
    var busy by remember { mutableStateOf(false) }
    SectionTitle(L.t("fb_title"))
    Card(Modifier.fillMaxWidth()) {
        Caption(L.t("fb_hint"))
        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf("bug", "idea", "other").forEach { k -> Chip(L.t("fb_$k"), kind == k, { kind = k }) }
        }
        Spacer(Modifier.height(10.dp))
        Field(text, { text = it.take(3000) }, L.t("fb_text"), singleLine = false, minLines = 4)
        if (kind == "bug") {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 6.dp)) {
                androidx.compose.material3.Checkbox(withLog, { withLog = it })
                Caption(L.t("fb_log"))
            }
        }
        Spacer(Modifier.height(10.dp))
        SvButton(L.t("fb_send"), {
            busy = true
            scope.launch {
                try {
                    app.api.feedback(kind, text.trim(), if (withLog && kind == "bug") ErrorLog.read() else null)
                    text = ""
                    app.toast = L.t("fb_sent")
                } catch (e: Exception) {
                    app.toast = errorText(e)
                } finally { busy = false }
            }
        }, enabled = !busy && text.trim().length >= 5)
    }
}


/** Until the account's e-mail is confirmed with the code from the letter. */
@Composable
fun EmailConfirmBar(app: AppState) {
    val p = app.profile ?: return
    if (p.emailVerified || !p.mailOn) return
    val scope = rememberCoroutineScope()
    var code by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    Card(Modifier.fillMaxWidth().padding(start = 24.dp, end = 24.dp, top = 16.dp), border = Amber) {
        Body(L.a("ec_title"), weight = FontWeight.Bold)
        Caption(L.a("ec_text", p.email))
        Spacer(Modifier.height(8.dp))
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Field(code, { v -> code = v.filter { it.isDigit() }.take(6) }, L.a("ec_code"), Modifier.width(220.dp))
            SvButton(L.a("ec_ok"), {
                busy = true
                scope.launch {
                    try {
                        app.api.emailConfirm(code)
                        app.toast = L.a("ec_done")
                        app.profile = app.api.me()
                    } catch (e: Exception) { app.toast = errorText(e) } finally { busy = false }
                }
            }, enabled = !busy && code.length == 6)
            SvButton(L.a("ec_again"), {
                scope.launch { try { app.api.emailSendCode(); app.toast = L.a("ec_sent") } catch (e: Exception) { app.toast = errorText(e) } }
            }, kind = BtnKind.Secondary)
        }
        Caption(L.a("ec_spam"))
    }
}
