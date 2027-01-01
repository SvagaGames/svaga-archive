package com.svaga.archive.desktop

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Share
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

// ======================= private messages =======================

@Composable
fun MessagesScreen(app: AppState, openWith: String? = null) {
    var selected by remember { mutableStateOf(openWith) }
    var reload by remember { mutableIntStateOf(0) }
    val (all, error, retry) = rememberLoad(reload) { app.api.conversations() }
    var find by remember { mutableStateOf("") }
    val scope = rememberCoroutineScope()
    val convs = all?.let { l -> if (find.isBlank()) l else l.filter { it.name.contains(find.trim(), ignoreCase = true) } }
    LaunchedEffect(convs) { if (selected == null) selected = convs?.firstOrNull()?.userId }
    Row(Modifier.fillMaxSize()) {
        Column(Modifier.width(320.dp).fillMaxHeight().background(Panel.copy(alpha = 0.5f)).padding(16.dp)) {
            if (openWith != null) {
                SvButton(L.t("back"), { app.back() }, kind = BtnKind.Secondary, icon = Icons.AutoMirrored.Filled.ArrowBack)
                Spacer(Modifier.height(10.dp))
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Title(L.a("chat_title"), Modifier.weight(1f), size = 22.sp)
                if (all?.any { it.unread > 0 } == true) SvButton(L.t("read_all"), {
                    scope.launch { runCatching { app.api.readAllMessages() }; reload++ }
                }, kind = BtnKind.Secondary)
            }
            Caption(L.a("chat_subtitle"))
            Spacer(Modifier.height(10.dp))
            if ((all?.size ?: 0) > 6) {
                Field(find, { find = it.take(40) }, L.t("find_chat"))
                Spacer(Modifier.height(8.dp))
            }
            when {
                convs == null && error != null -> ErrorBox(error, retry)
                convs == null -> Loading()
                convs.isEmpty() -> Caption(L.a("chat_empty_hint"))
                else -> LazyColumn(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    items(convs, key = { it.userId }) { c ->
                        Row(
                            Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(if (selected == c.userId) Cyan.copy(alpha = 0.12f) else Panel)
                                .clickable { selected = c.userId }.pointerHoverIcon(PointerIcon.Hand).padding(10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Avatar(c.userId, c.avatarVersion, c.name, 38.dp)
                            Spacer(Modifier.width(10.dp))
                            Column(Modifier.weight(1f)) {
                                Body(c.name, weight = FontWeight.Bold, size = 14.sp, maxLines = 1)
                                Caption((if (c.last.mine) L.a("chat_you") + " " else "") + c.last.body.ifBlank { "🎮 " + L.a("chat_game") }, maxLines = 1)
                            }
                            if (c.unread > 0) Pill("${c.unread}", Cyan, filled = true)
                        }
                    }
                }
            }
        }
        Box(Modifier.weight(1f).fillMaxHeight()) {
            val uid = selected
            if (uid == null) Empty(L.a("chat_empty_hint")) else key(uid) { Thread(app, uid) { reload++ } }
        }
    }
}

@Composable
private fun Thread(app: AppState, userId: String, onSent: () -> Unit) {
    var reload by remember { mutableIntStateOf(0) }
    var t by remember { mutableStateOf<ChatThread?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(reload) {
        try { t = app.api.thread(userId); error = null; app.api.readThread(userId) } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (e: Exception) { error = errorText(e) }
    }
    // new messages arrive while the thread is open
    LaunchedEffect(Unit) { while (true) { delay(15_000); reload++ } }
    LaunchedEffect(t) {
        val missing = t?.items?.mapNotNull { it.gameId }?.filter { it !in app.games }?.distinct() ?: emptyList()
        if (missing.isNotEmpty()) runCatching { app.remember(app.api.gamesByIds(missing)) }
    }
    val scope = rememberCoroutineScope()
    var text by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    val list = rememberLazyListState()
    val th = t
    Column(Modifier.fillMaxSize().padding(16.dp)) {
        when {
            th == null && error != null -> ErrorBox(error!!, { reload++ })
            th == null -> Loading()
            else -> {
                Row(Modifier.clickable { app.open(Screen.User(th.userId)) }.pointerHoverIcon(PointerIcon.Hand), verticalAlignment = Alignment.CenterVertically) {
                    Avatar(th.userId, th.avatarVersion, th.name, 40.dp)
                    Spacer(Modifier.width(10.dp))
                    Title(th.name, size = 20.sp)
                }
                th.blockedByMe?.let { blocked ->
                    key(blocked) {
                        ModerationAction(app,
                            if (blocked) moderationText("Разблокировать", "Unblock") else moderationText("Заблокировать", "Block"),
                            if (blocked) moderationText("Разрешить общение при наличии дружбы?", "Allow messages if you are friends?")
                            else moderationText("Запретить личные сообщения в обе стороны?", "Block private messages in both directions?"),
                            action = { app.api.setBlocked(userId, !blocked) },
                            changed = { t = th.copy(blockedByMe = !blocked, canWrite = false); reload++; onSent() })
                    }
                }
                error?.let { Caption(it, color = Red) }
                Spacer(Modifier.height(10.dp))
                // the server sends the newest first
                val msgs = th.items.sortedBy { it.id }
                LaunchedEffect(msgs.size) { if (msgs.isNotEmpty()) list.scrollToItem(msgs.size - 1) }
                LazyColumn(Modifier.weight(1f).fillMaxWidth(), state = list, verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    if (msgs.isEmpty()) item { Caption(L.a("chat_first")) }
                    items(msgs, key = { it.id }) { m ->
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = if (m.mine) Arrangement.End else Arrangement.Start) {
                            Column(
                                Modifier.widthIn(max = 520.dp).clip(RoundedCornerShape(14.dp)).background(if (m.mine) Cyan.copy(alpha = 0.18f) else Panel2).padding(10.dp),
                            ) {
                                m.gameId?.let { gid ->
                                    val g = app.games[gid]
                                    Row(Modifier.clickable { app.open(Screen.GamePage(gid)) }.pointerHoverIcon(PointerIcon.Hand), verticalAlignment = Alignment.CenterVertically) {
                                        Cover(g?.cover, g?.name ?: "?", Modifier.size(36.dp, 48.dp), corner = 6.dp)
                                        Spacer(Modifier.width(8.dp))
                                        Body(g?.name ?: "#$gid", weight = FontWeight.Bold, size = 14.sp, maxLines = 2)
                                    }
                                    if (m.body.isNotBlank()) Spacer(Modifier.height(6.dp))
                                }
                                if (m.body.isNotBlank()) Body(m.body, size = 14.sp)
                                Caption(ago(m.createdAt) + if (m.mine && m.read) " · " + L.a("chat_read") else "", maxLines = 1)
                                if (m.mine) ModerationAction(app, moderationText("Скрыть у обоих", "Hide for both"),
                                    moderationText("Скрыть своё сообщение у обоих участников? Отменить в интерфейсе нельзя.",
                                        "Hide your message for both participants? This cannot be undone in the app."),
                                    action = { app.api.hideMessage(m.id) }, changed = { reload++; onSent() })
                                else ReportAction(app) { app.api.reportMessage(m.id) }
                            }
                        }
                    }
                }
                Spacer(Modifier.height(10.dp))
                if (!th.canWrite || th.blockedByMe == true) Caption(L.a("chat_cant_write"))
                else Row(verticalAlignment = Alignment.CenterVertically) {
                    val send = {
                        if (text.isNotBlank() && !busy) {
                            busy = true
                            scope.launch {
                                try { app.api.sendMessage(userId, text.trim()); text = ""; reload++; onSent() } catch (e: Exception) { app.toast = errorText(e) } finally { busy = false }
                            }
                        }
                        Unit
                    }
                    Field(text, { text = it.take(2000) }, L.a("chat_hint"), Modifier.weight(1f), onDone = send)
                    Spacer(Modifier.width(8.dp))
                    SvButton(L.a("chat_send"), send, icon = Icons.AutoMirrored.Filled.Send, busy = busy, enabled = text.isNotBlank())
                }
            }
        }
    }
}

// ======================= news =======================

@Composable
fun NewsScreen(app: AppState) {
    var reload by remember { mutableIntStateOf(0) }
    var q by remember { mutableStateOf("") }
    var qq by remember { mutableStateOf("") }
    var cat by remember { mutableStateOf<String?>(null) }
    var parts by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(q) { kotlinx.coroutines.delay(350); qq = q.trim() }
    val (news, error, retry) = rememberLoad(reload, qq, cat, parts) { app.api.news(qq, cat, parts) }
    var writing by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxSize().padding(horizontal = 24.dp)) {
        Row(Modifier.padding(top = 20.dp, bottom = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Title(L.a("feed_news"))
            Spacer(Modifier.weight(1f))
            if (app.isCreator) SvButton(L.a("news_new"), { writing = !writing }, icon = Icons.Filled.Add)
        }
        if (writing) NewsEditor(app) { writing = false; reload++ }
        Field(q, { q = it.take(80) }, L.a("journal_search"), Modifier.fillMaxWidth(), leading = Icons.Filled.Search)
        Spacer(Modifier.height(8.dp))
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Chip(L.a("journal_all"), cat == null && parts == null, { cat = null; parts = null })
            JOURNAL_CATS.forEach { c -> Chip(L.a("jcat_$c"), cat == c, { parts = null; cat = if (cat == c) null else c }) }
        }
        parts?.let { p ->
            Row(Modifier.padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                Caption(L.a("journal_all_parts") + ": " + p, color = Cyan)
                Spacer(Modifier.width(8.dp))
                SvButton("✕", { parts = null }, kind = BtnKind.Secondary)
            }
        }
        Spacer(Modifier.height(10.dp))
        when {
            news == null && error != null -> ErrorBox(error, retry)
            news == null -> Loading()
            news.isEmpty() -> Empty(L.a(if (qq.isNotBlank() || cat != null) "journal_nothing" else "news_empty_hint"))
            else -> LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                items(news, key = { it.id }) { n -> NewsCard(app, n, { p -> q = ""; cat = null; parts = p }) { reload++ } }
            }
        }
    }
}

@Composable
private fun NewsEditor(app: AppState, done: () -> Unit) {
    val scope = rememberCoroutineScope()
    var title by remember { mutableStateOf("") }
    var body by remember { mutableStateOf("") }
    var image by remember { mutableStateOf("") }
    var category by remember { mutableStateOf("news") }
    var partsTitle by remember { mutableStateOf("") }
    var part by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    Card(Modifier.fillMaxWidth().padding(bottom = 12.dp)) {
        Field(title, { title = it.take(200) }, L.a("news_field_title"))
        Spacer(Modifier.height(8.dp))
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            JOURNAL_CATS.forEach { c -> Chip(L.a("jcat_$c"), category == c, { category = c }) }
        }
        Spacer(Modifier.height(8.dp))
        Field(body, { body = it.take(60000) }, L.a("news_field_body"), singleLine = false, minLines = 6)
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Field(partsTitle, { partsTitle = it.take(200) }, L.a("journal_parts_title"), Modifier.weight(1f))
            Field(part, { v -> part = v.filter { it.isDigit() }.take(2) }, L.a("journal_part_no"), Modifier.width(120.dp))
        }
        Spacer(Modifier.height(8.dp))
        Field(image, { image = it.take(500) }, L.a("news_field_image"))
        Spacer(Modifier.height(10.dp))
        SvButton(L.a("news_publish"), {
            busy = true
            scope.launch { try { app.api.postNews(title.trim(), body.trim(), image.trim(), category, partsTitle.trim().ifBlank { null }, part.toIntOrNull()); done() } catch (e: Exception) { app.toast = errorText(e) } finally { busy = false } }
        }, enabled = title.isNotBlank() && body.isNotBlank(), busy = busy)
    }
}

@Composable
private fun NewsCard(app: AppState, n: NewsItem, openParts: (String) -> Unit, changed: () -> Unit) {
    val scope = rememberCoroutineScope()
    var liked by remember(n.id) { mutableStateOf(n.liked) }
    var likes by remember(n.id) { mutableIntStateOf(n.likes) }
    var open by remember { mutableStateOf(false) }
    Card(Modifier.fillMaxWidth()) {
        n.imageUrl?.let {
            Box(Modifier.fillMaxWidth().heightIn(max = 260.dp).aspectRatio(2f).clip(RoundedCornerShape(12.dp)).background(Panel2)
                .clickable { app.zoomImage = it }) { NetImage(it, Modifier.fillMaxSize(), ContentScale.Crop) }
            Spacer(Modifier.height(10.dp))
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            n.issue?.let { Body(L.a("journal_issue", it.toString().padStart(3, '0')), color = Cyan, weight = FontWeight.Bold, size = 13.sp); Spacer(Modifier.width(10.dp)) }
            Body(L.a("jcat_${n.category}"), color = Amber, size = 13.sp, weight = FontWeight.SemiBold)
            n.partsTitle?.let { pt ->
                Spacer(Modifier.width(10.dp))
                Text(pt + (n.part?.let { " · " + L.a("journal_part", it) } ?: ""), color = Muted, fontSize = 13.sp, maxLines = 1,
                    modifier = Modifier.clickable { openParts(pt) })
            }
        }
        Title(n.title, size = 20.sp)
        Caption(listOfNotNull(n.author, mskDate(n.createdAt)).joinToString(" · "))
        Spacer(Modifier.height(8.dp))
        Body(n.body, size = 15.sp)
        Spacer(Modifier.height(10.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            SvButton("$likes", {
                val next = !liked
                liked = next; likes += if (next) 1 else -1
                scope.launch { runCatching { likes = app.api.setNewsLike(n.id, next) }.onFailure { liked = !next; app.toast = errorText(it) } }
            }, kind = BtnKind.Secondary, icon = if (liked) Icons.Filled.Favorite else Icons.Filled.FavoriteBorder)
            Spacer(Modifier.width(8.dp))
            SvButton(L.a("news_comment_action") + " · ${n.comments}", { open = !open }, kind = BtnKind.Secondary)
            Spacer(Modifier.width(8.dp))
            SvButton(L.a("journal_share"), {
                val title = (n.issue?.let { L.a("journal_issue", it.toString().padStart(3, '0')) + " — " } ?: "") + n.title
                val text = L.a("journal_share_text", title) + ": $BASE_URL/j/${n.id}"
                java.awt.Toolkit.getDefaultToolkit().systemClipboard.setContents(java.awt.datatransfer.StringSelection(text), null)
                app.toast = L.a("journal_link_copied")
            }, kind = BtnKind.Secondary, icon = Icons.Filled.Share)
            Spacer(Modifier.weight(1f))
            if (app.isCreator) SvButton(L.a("chat_delete"), {
                scope.launch { try { app.api.deleteNews(n.id); changed() } catch (e: Exception) { app.toast = errorText(e) } }
            }, kind = BtnKind.Danger, icon = Icons.Filled.Delete)
        }
        if (open) NewsComments(app, n.id)
    }
}

@Composable
private fun NewsComments(app: AppState, id: Long) {
    var reload by remember { mutableIntStateOf(0) }
    val (list, _, _) = rememberLoad(id, reload) { app.api.newsComments(id) }
    val scope = rememberCoroutineScope()
    var text by remember { mutableStateOf("") }
    Spacer(Modifier.height(10.dp))
    list?.let { l ->
        if (l.isEmpty()) Caption(L.a("news_no_comments_hint"))
        l.forEach { c ->
            Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.Top) {
                Avatar(c.userId, c.avatarVersion, c.name, 30.dp)
                Spacer(Modifier.width(8.dp))
                Column(Modifier.weight(1f)) {
                    Row { Body(c.name, weight = FontWeight.Bold, size = 13.sp); Spacer(Modifier.width(6.dp)); Caption(ago(c.createdAt)) }
                    Body(c.body, size = 14.sp)
                }
                if (app.profile?.id != null && c.userId != app.profile?.id) {
                    key(c.id) { ReportAction(app) { app.api.reportComment(c.id, true) } }
                }
                if (c.userId == app.profile?.id || app.isStaff) Caption(L.a("chat_delete"), Modifier.clickable {
                    scope.launch { try { app.api.deleteNewsComment(c.id); reload++ } catch (e: Exception) { app.toast = errorText(e) } }
                }.pointerHoverIcon(PointerIcon.Hand), color = Red)
            }
        }
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Field(text, { text = it.take(2000) }, L.a("news_comment_hint"), Modifier.weight(1f))
        Spacer(Modifier.width(8.dp))
        SvButton(L.a("chat_send"), {
            scope.launch { try { app.api.postNewsComment(id, text.trim()); text = ""; reload++ } catch (e: Exception) { app.toast = errorText(e) } }
        }, enabled = text.isNotBlank())
    }
}

// ======================= Steam and RetroAchievements =======================

@Composable
fun IntegrationsScreen(app: AppState) {
    Row(Modifier.fillMaxSize().padding(24.dp), horizontalArrangement = Arrangement.spacedBy(20.dp)) {
        Column(Modifier.weight(1f).fillMaxHeight().verticalScroll(rememberScrollState())) { SteamBlock(app) }
        Column(Modifier.weight(1f).fillMaxHeight().verticalScroll(rememberScrollState())) { RaBlock(app) }
    }
}

@Composable
private fun SteamBlock(app: AppState) {
    val (st, _, _) = rememberLoad(Unit) { app.api.steamStatus() }
    val scope = rememberCoroutineScope()
    var profile by remember { mutableStateOf("") }
    var hours by remember { mutableStateOf(true) }
    var busy by remember { mutableStateOf(false) }
    var result by remember { mutableStateOf<SteamResult?>(null) }
    Title(L.a("steam_title"), size = 22.sp)
    Caption(L.a("steam_subtitle"))
    Spacer(Modifier.height(12.dp))
    if (st?.configured == false) {
        Card(Modifier.fillMaxWidth(), border = Amber.copy(alpha = 0.6f)) { Body(L.a("err_steam_off"), color = Amber, size = 14.sp) }
        Spacer(Modifier.height(10.dp))
    }
    Card(Modifier.fillMaxWidth()) {
        Body(L.a("steam_hint"), size = 14.sp)
        Spacer(Modifier.height(10.dp))
        Field(profile, { profile = it.take(200) }, L.a("steam_profile"))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Checkbox(hours, { hours = it }, colors = CheckboxDefaults.colors(checkedColor = Cyan))
            Body(L.a("steam_playtime"), size = 14.sp)
        }
        Caption(L.a("steam_private_hint"))
        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            SvButton(L.a("steam_import"), {
                busy = true
                scope.launch {
                    try { result = app.api.importSteam(profile.trim(), hours); app.sync() } catch (e: Exception) { app.toast = errorText(e) } finally { busy = false }
                }
            }, enabled = profile.isNotBlank() && st?.configured != false, busy = busy)
            SvButton(L.a("steam_open_privacy"), { browse("https://steamcommunity.com/my/edit/settings") }, kind = BtnKind.Secondary)
        }
        st?.importedAt?.let { Caption(L.a("steam_last", mskDate(it)), Modifier.padding(top = 8.dp)) }
        result?.let { r ->
            Spacer(Modifier.height(10.dp))
            Body(L.a("steam_done"), color = Green, weight = FontWeight.Bold)
            Body(L.a("steam_result", r.owned, r.matched, r.added, r.already), size = 14.sp)
            if (r.hours > 0) Body(L.a("steam_hours", r.hours), size = 14.sp)
            if (r.unmatched.isNotEmpty()) Caption(L.a("steam_unmatched") + " " + r.unmatched.take(30).joinToString(", "))
        }
    }
}

@Composable
private fun RaBlock(app: AppState) {
    var reload by remember { mutableIntStateOf(0) }
    var openRa by remember { mutableStateOf<Int?>(null) }
    val (ra, error, retry) = rememberLoad(reload) { app.api.ra() }
    val scope = rememberCoroutineScope()
    var user by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    Title("RetroAchievements", size = 22.sp)
    Caption(L.a("ra_subtitle"))
    Spacer(Modifier.height(12.dp))
    when {
        ra == null && error != null -> ErrorBox(error, retry, Modifier.height(200.dp))
        ra == null -> Loading(Modifier.height(200.dp))
        !ra.linked || ra.summary == null -> Card(Modifier.fillMaxWidth()) {
            Body(L.a("ra_hint"), size = 14.sp)
            Spacer(Modifier.height(10.dp))
            Field(user, { user = it.take(40) }, L.a("ra_username"))
            Spacer(Modifier.height(10.dp))
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                SvButton(L.a("ra_link"), {
                    busy = true
                    scope.launch { try { app.api.linkRa(user.trim()); reload++ } catch (e: Exception) { app.toast = errorText(e) } finally { busy = false } }
                }, enabled = user.isNotBlank(), busy = busy)
                SvButton(L.a("ra_register"), { browse("https://retroachievements.org/createaccount.php") }, kind = BtnKind.Secondary)
            }
        }
        else -> {
            val s = ra.summary!!
            Card(Modifier.fillMaxWidth()) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    s.avatar?.let { Box(Modifier.size(56.dp).clip(RoundedCornerShape(12.dp))) { NetImage(it, Modifier.fillMaxSize()) } }
                    Spacer(Modifier.width(12.dp))
                    Column {
                        Title(s.user, size = 20.sp)
                        Caption(L.a("ra_card_line", s.points.toString(), s.beaten, s.mastered))
                    }
                }
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    SvButton(L.a("ra_import"), {
                        busy = true
                        scope.launch {
                            try { val (a, u, _) = app.api.importRa(); app.toast = L.a("ra_import_result", a, u); app.sync() } catch (e: Exception) { app.toast = errorText(e) } finally { busy = false }
                        }
                    }, busy = busy)
                    SvButton(L.a("ra_unlink"), { scope.launch { try { app.api.unlinkRa(); reload++ } catch (e: Exception) { app.toast = errorText(e) } } }, kind = BtnKind.Danger)
                }
                Caption(L.a("ra_import_hint"), Modifier.padding(top = 6.dp))
            }
            SectionTitle(L.a("ra_recent"))
            if (s.recent.isEmpty()) Caption(L.a("ra_recent_empty"))
            s.recent.take(15).forEach { a ->
                Row(Modifier.padding(vertical = 3.dp), verticalAlignment = Alignment.CenterVertically) {
                    a.badge?.let { Box(Modifier.size(36.dp).clip(RoundedCornerShape(6.dp))) { NetImage(it, Modifier.fillMaxSize()) } }
                    Spacer(Modifier.width(8.dp))
                    Column(Modifier.weight(1f)) {
                        Body(a.title, weight = FontWeight.SemiBold, size = 14.sp, maxLines = 1)
                        Caption(a.game + " · " + a.description, maxLines = 1)
                    }
                    Pill("${a.points}", if (a.hardcore) Gold else Cyan)
                }
            }
            RaConsoles(s.byConsole)
            SectionTitle(L.a("ra_games"))
            s.games.take(40).forEach { g ->
                Row(
                    Modifier.clip(RoundedCornerShape(8.dp)).clickable { openRa = if (openRa == g.raId) null else g.raId }.pointerHoverIcon(PointerIcon.Hand).padding(vertical = 3.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    g.icon?.let { Box(Modifier.size(36.dp).clip(RoundedCornerShape(6.dp))) { NetImage(it, Modifier.fillMaxSize()) } }
                    Spacer(Modifier.width(8.dp))
                    Column(Modifier.weight(1f)) {
                        Body(g.title, size = 14.sp, maxLines = 1)
                        ProgressLine(g.earned / g.total.coerceAtLeast(1).toFloat(), if (g.award == "mastered") Gold else Cyan)
                    }
                    Spacer(Modifier.width(8.dp))
                    Caption("${g.earned}/${g.total}")
                }
                if (openRa == g.raId && g.raId > 0) RaGameDetails(app, g.raId)
            }
        }
    }
}
