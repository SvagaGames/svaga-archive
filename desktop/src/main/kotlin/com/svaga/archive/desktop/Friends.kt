package com.svaga.archive.desktop

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Mail
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Icon
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.time.Duration
import java.time.Instant

private object FriendsMemory {
    var tab by mutableStateOf("feed")
}

fun ago(iso: String): String {
    val t = runCatching { Instant.parse(iso) }.getOrNull() ?: return ""
    val d = Duration.between(t, Instant.now())
    return when {
        d.toMinutes() < 1 -> if (L.ru) "только что" else "just now"
        d.toHours() < 1 -> if (L.ru) "${d.toMinutes()} мин назад" else "${d.toMinutes()} min ago"
        d.toDays() < 1 -> if (L.ru) "${d.toHours()} ч назад" else "${d.toHours()} h ago"
        d.toDays() < 30 -> if (L.ru) "${d.toDays()} дн. назад" else "${d.toDays()} d ago"
        else -> mskDate(iso)
    }
}

@Composable
fun FriendsScreen(app: AppState) {
    var reload by remember { mutableIntStateOf(0) }
    val (fr, error, retry) = rememberLoad(reload) { app.api.friends() }
    Column(Modifier.fillMaxSize().padding(horizontal = 24.dp)) {
        Row(Modifier.fillMaxWidth().padding(top = 20.dp, bottom = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Title(L.t("nav_friends"))
            Spacer(Modifier.width(20.dp))
            Chip(L.t("feed"), FriendsMemory.tab == "feed", { FriendsMemory.tab = "feed" })
            Spacer(Modifier.width(8.dp))
            Chip(L.t("friends") + (fr?.let { "  ${it.friends.size}" } ?: ""), FriendsMemory.tab == "friends", { FriendsMemory.tab = "friends" })
            Spacer(Modifier.width(8.dp))
            Chip(L.t("requests") + (fr?.incoming?.size?.takeIf { it > 0 }?.let { "  $it" } ?: ""), FriendsMemory.tab == "requests", { FriendsMemory.tab = "requests" }, accent = Pink)
            Spacer(Modifier.width(8.dp))
            Chip(L.t("all_players"), FriendsMemory.tab == "search", { FriendsMemory.tab = "search" }, accent = Purple)
        }
        val changed: () -> Unit = { reload++ }
        when (FriendsMemory.tab) {
            "feed" -> Feed(app)
            "search" -> PlayerSearch(app, changed)
            else -> when {
                fr == null && error != null -> ErrorBox(error, retry)
                fr == null -> Loading()
                FriendsMemory.tab == "friends" ->
                    if (fr.friends.isEmpty()) Empty(L.a("friends_feed_no_friends")) else PeopleList(app, fr.friends, changed)
                else -> LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 24.dp)) {
                    item { SectionTitle(L.t("incoming")) }
                    if (fr.incoming.isEmpty()) item { Caption(L.t("no_requests")) }
                    items(fr.incoming, key = { "i" + it.id }) { PersonRow(app, it, changed) }
                    item { SectionTitle(L.t("outgoing")) }
                    if (fr.outgoing.isEmpty()) item { Caption(L.t("no_requests")) }
                    items(fr.outgoing, key = { "o" + it.id }) { PersonRow(app, it, changed) }
                }
            }
        }
    }
}

@Composable
private fun PeopleList(app: AppState, people: List<Person>, changed: () -> Unit) {
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 24.dp)) {
        items(people, key = { it.id }) { PersonRow(app, it, changed) }
    }
}

/** A player with the button that fits the relation: add, accept/decline, cancel, remove. */
@Composable
fun PersonRow(app: AppState, p: Person, changed: () -> Unit) {
    val scope = rememberCoroutineScope()
    var relation by remember(p.id, p.relation) { mutableStateOf(p.relation) }
    var busy by remember { mutableStateOf(false) }
    fun act(a: String, next: String) {
        busy = true
        scope.launch {
            try {
                app.api.friendAction(p.id, a)
                relation = next
                changed()
            } catch (e: Exception) {
                app.toast = errorText(e)
            } finally {
                busy = false
            }
        }
    }
    Row(
        Modifier.fillMaxWidth().padding(vertical = 3.dp).clip(RoundedCornerShape(14.dp)).background(Panel)
            .clickable { app.open(Screen.User(p.id)) }.pointerHoverIcon(PointerIcon.Hand).padding(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Avatar(p.id, p.avatarVersion, p.name, 44.dp)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Body(p.name, weight = FontWeight.Bold, maxLines = 1)
                if (p.creator) { Spacer(Modifier.width(8.dp)); Pill(L.a("creator_badge"), Gold) }
            }
            Caption(L.t("level", p.level) + " · " + L.t("games_n", p.library, p.completed), maxLines = 1)
            val extra = listOfNotNull(
                p.mutual.takeIf { it > 0 }?.let { L.t("mutual_n", it) },
                p.requestedAt?.takeIf { relation == "incoming" || relation == "outgoing" }?.let { ago(it) },
            )
            if (extra.isNotEmpty()) Caption(extra.joinToString(" · "), color = Cyan, maxLines = 1)
        }
        when (relation) {
            "friends" -> SvButton(L.t("remove_friend"), { act("remove", "none") }, kind = BtnKind.Secondary, busy = busy)
            "incoming" -> Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                SvButton(L.t("accept"), { act("accept", "friends") }, busy = busy)
                SvButton(L.t("decline"), { act("remove", "none") }, kind = BtnKind.Secondary)
            }
            "outgoing" -> SvButton(L.t("cancel_request"), { act("remove", "none") }, kind = BtnKind.Secondary, busy = busy)
            "self" -> {}
            else -> SvButton(L.t("add_friend"), { act("add", "outgoing") }, busy = busy)
        }
    }
}

/** All players: newest, shuffled (the same order while paging) or by name; search by any part of a name. */
private object PlayersMemory {
    var sort by mutableStateOf("new")
    var seed = java.lang.Long.toString(System.currentTimeMillis(), 36)
}

@Composable
private fun PlayerSearch(app: AppState, changed: () -> Unit) {
    var q by remember { mutableStateOf("") }
    val list = remember { mutableStateListOf<Person>() }
    var total by remember { mutableIntStateOf(0) }
    var next by remember { mutableIntStateOf(0) }
    var more by remember { mutableStateOf(false) }
    var loading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    suspend fun load(from: Int) {
        loading = true
        error = null
        try {
            val page = app.api.people(q.trim(), from, PlayersMemory.sort, PlayersMemory.seed)
            if (from == 0) list.clear()
            val have = list.map { it.id }.toSet()
            list.addAll(page.items.filter { it.id !in have })
            total = page.total; next = page.nextOffset; more = page.hasMore
        } catch (e: Exception) {
            error = errorText(e)
        } finally {
            loading = false
        }
    }
    LaunchedEffect(q, PlayersMemory.sort, PlayersMemory.seed) {
        if (q.isNotEmpty()) delay(350)
        load(0)
    }
    Column {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Field(q, { q = it.take(40) }, L.t("players_search"), Modifier.width(360.dp), leading = Icons.Filled.Search)
            Spacer(Modifier.width(14.dp))
            listOf("new" to "sort_new", "random" to "sort_random", "name" to "sort_name").forEach { (k, l) ->
                Chip(L.t(l), PlayersMemory.sort == k, {
                    if (k == "random") PlayersMemory.seed = java.lang.Long.toString(System.nanoTime(), 36)
                    PlayersMemory.sort = k
                }); Spacer(Modifier.width(6.dp))
            }
            Spacer(Modifier.width(8.dp))
            Caption(L.t("players_n", total))
        }
        Spacer(Modifier.height(10.dp))
        when {
            error != null && list.isEmpty() -> Body(error!!, color = Red)
            loading && list.isEmpty() -> Loading(Modifier.height(120.dp))
            list.isEmpty() -> Empty(L.t("nothing"))
            else -> LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 24.dp)) {
                items(list, key = { it.id }) { PersonRow(app, it, changed) }
                if (more) item {
                    SvButton(L.t("show_more"), { scope.launch { load(next) } }, Modifier.padding(vertical = 10.dp), kind = BtnKind.Secondary, busy = loading)
                }
            }
        }
    }
}

@Composable
private fun Feed(app: AppState) {
    val items = remember { mutableStateListOf<FeedEvent>() }
    var offset by remember { mutableIntStateOf(0) }
    var more by remember { mutableStateOf(true) }
    var loading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var page by remember { mutableIntStateOf(0) }
    LaunchedEffect(page) {
        loading = true
        error = null
        try {
            val got = app.api.feed(offset)
            val missing = got.map { it.gameId }.filter { it !in app.games }.distinct()
            if (missing.isNotEmpty()) runCatching { app.remember(app.api.gamesByIds(missing)) }
            items.addAll(got)
            offset += got.size
            more = got.size >= 30
        } catch (e: Exception) {
            error = errorText(e)
        } finally {
            loading = false
        }
    }
    when {
        items.isEmpty() && loading -> Loading()
        items.isEmpty() && error != null -> ErrorBox(error!!, { page++ })
        items.isEmpty() -> Empty(L.a("friends_feed_hint"))
        else -> LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            items(items) { e -> FeedRow(app, e) }
            if (more) item {
                Box(Modifier.fillMaxWidth().padding(12.dp), contentAlignment = Alignment.Center) {
                    SvButton(L.t("more"), { page++ }, kind = BtnKind.Secondary, busy = loading)
                }
            }
        }
    }
}

@Composable
private fun FeedRow(app: AppState, e: FeedEvent) {
    val g = app.games[e.gameId]
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(Panel).padding(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.clickable { app.open(Screen.User(e.userId)) }.pointerHoverIcon(PointerIcon.Hand)) { Avatar(e.userId, e.avatarVersion, e.name, 40.dp) }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            val what = when {
                e.status != null -> L.a("ev_status", statusName(e.status))
                e.rating != null -> L.a("ev_rated") + " ★ ${e.rating}"
                e.favorite -> L.a("ev_favorite")
                else -> ""
            }
            Body("${e.name} $what", weight = FontWeight.SemiBold, maxLines = 2, size = 14.sp)
            Caption(ago(e.at), maxLines = 1)
        }
        Row(
            Modifier.width(280.dp).clip(RoundedCornerShape(10.dp)).clickable { app.open(Screen.GamePage(e.gameId)) }.pointerHoverIcon(PointerIcon.Hand).padding(4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Cover(g?.cover, g?.name ?: "?", Modifier.size(42.dp, 56.dp), corner = 8.dp)
            Spacer(Modifier.width(10.dp))
            Body(g?.name ?: "#${e.gameId}", Modifier.weight(1f), size = 14.sp, maxLines = 2)
            if (e.favorite && e.status == null && e.rating == null) Icon(Icons.Filled.Favorite, null, tint = Pink, modifier = Modifier.size(16.dp))
        }
    }
}

@Composable
fun UserScreen(app: AppState, id: String) {
    key(id,app.api.sessionIdentity()){UserContent(app,id)}
}

@Composable
private fun UserContent(app: AppState,id:String) {
    var section by remember { mutableStateOf("library") }
    var reload by remember { mutableIntStateOf(0) }
    val (p, error, retry) = rememberLoad(id, reload) { app.api.publicProfile(id) }
    LaunchedEffect(p) {
        val missing = p?.library?.map { it.gameId }?.filter { it !in app.games } ?: emptyList()
        if (missing.isNotEmpty()) runCatching { app.remember(app.api.gamesByIds(missing)) }
    }
    var tab by remember(id) { mutableStateOf("all") }
    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp)) {
            SvButton(L.t("back"), { app.back() }, kind = BtnKind.Secondary, icon = Icons.AutoMirrored.Filled.ArrowBack)
        }
        when {
            p == null && error != null -> ErrorBox(error, retry)
            p == null -> Loading()
            else -> Column(Modifier.fillMaxSize().padding(horizontal = 24.dp)) {
                Card(Modifier.fillMaxWidth(), padding = 20.dp) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Avatar(p.person.id, p.person.avatarVersion, p.person.name, 84.dp)
                        Spacer(Modifier.width(18.dp))
                        Column(Modifier.weight(1f)) {
                            Title(p.person.name)
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Pill(L.t("level", p.level), Cyan, filled = true)
                                Spacer(Modifier.width(8.dp))
                                Body(levelName(p.level), color = Purple, weight = FontWeight.SemiBold)
                            }
                            Spacer(Modifier.height(6.dp))
                            Caption("${p.sp} SP · " + L.t("achievements_n", p.achievements) + " · " + L.t("games_n", p.person.library, p.person.completed))
                            UserSocial(app, p)
                        }
                        if (p.person.id != app.profile?.id) {
                            if (p.person.relation == "friends") {
                                SvButton(L.a("chat_write"), { app.open(Screen.Chat(p.person.id)) }, icon = Icons.Filled.Mail)
                                Spacer(Modifier.width(8.dp))
                            }
                            PersonActions(app, p.person) { reload++ }
                        }
                    }
                }
                Spacer(Modifier.height(12.dp))
                Row(horizontalArrangement=Arrangement.spacedBy(6.dp)) {
                    val sections=mutableListOf("library" to (if(L.ru)"Библиотека" else "Library"),"lists" to (if(L.ru)"Списки" else "Lists"),"comments" to (if(L.ru)"Комментарии" else "Comments"))
                    if(p.person.id!=app.profile?.id)sections.add("compat" to (if(L.ru)"Совместимость" else "Compatibility"))
                    sections.forEach{(value,label)->Chip(label,section==value,{section=value})}
                }
                Spacer(Modifier.height(10.dp))
                val lib = p.library
                if(section!="library") {
                    key(section,id,app.api.sessionIdentity()){ProfileExtras(app,id,section)}
                } else if (lib == null) {
                    Empty(L.t("library_closed"))
                } else {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        (listOf("all") + STATUSES).forEach { s ->
                            val n = if (s == "all") lib.count { it.status != null } else lib.count { it.status == s }
                            Chip((if (s == "all") L.t("lib_all") else statusName(s)) + "  $n", tab == s, { tab = s }, accent = if (s == "all") Cyan else statusColor(s))
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                    val shown = lib.filter { if (tab == "all") it.status != null else it.status == tab }.sortedByDescending { it.updatedAt }
                    LazyVerticalGrid(
                        GridCells.Adaptive(140.dp), Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 24.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        if (shown.isEmpty()) item(span = { GridItemSpan(maxLineSpan) }) { Empty(L.t("nothing")) }
                        items(shown, key = { it.gameId }) { item ->
                            val g = app.games[item.gameId] ?: Game(item.gameId, "#${item.gameId}", null, null, null, null, emptyList(), emptyList(), emptyList(), emptyList(), emptyList())
                            GameTile(g, item, { app.open(Screen.GamePage(item.gameId)) })
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PersonActions(app: AppState, p: Person, changed: () -> Unit) {
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    fun act(a: String) {
        busy = true
        scope.launch {
            try { app.api.friendAction(p.id, a); changed() } catch (e: Exception) { app.toast = errorText(e) } finally { busy = false }
        }
    }
    when (p.relation) {
        "friends" -> SvButton(L.t("remove_friend"), { act("remove") }, kind = BtnKind.Secondary, busy = busy)
        "incoming" -> SvButton(L.t("accept"), { act("accept") }, busy = busy)
        "outgoing" -> SvButton(L.t("cancel_request"), { act("remove") }, kind = BtnKind.Secondary, busy = busy)
        "self" -> {}
        else -> SvButton(L.t("add_friend"), { act("add") }, busy = busy)
    }
}


/** Friends of the player (the count opens them), friends in common and when they were last here. */
@Composable
private fun UserSocial(app: AppState, p: PublicProfile) {
    var open by remember(p.person.id) { mutableStateOf(false) }
    var list by remember(p.person.id) { mutableStateOf<List<Person>?>(null) }
    val scope = rememberCoroutineScope()
    val me = p.person.id == app.profile?.id
    Spacer(Modifier.height(4.dp))
    Row(verticalAlignment = Alignment.CenterVertically) {
        Body(L.t("friends_n", p.friendsCount), color = Cyan, size = 14.sp, weight = FontWeight.SemiBold,
            modifier = Modifier.clickable(enabled = p.friendsCount > 0) {
                open = !open
                if (list == null) scope.launch { list = runCatching { app.api.userFriends(p.person.id) }.getOrDefault(emptyList()) }
            }.pointerHoverIcon(PointerIcon.Hand))
        if (!me && p.lastSeen != null) Caption("  ·  " + L.t("seen_" + p.lastSeen))
    }
    if (p.mutualFriends.isNotEmpty()) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 4.dp)) {
            p.mutualFriends.take(6).forEach { f ->
                Box(Modifier.padding(end = 4.dp).clickable { app.open(Screen.User(f.id)) }.pointerHoverIcon(PointerIcon.Hand)) { Avatar(f.id, f.avatarVersion, f.name, 26.dp) }
            }
            Caption("  " + L.t("mutual_n", maxOf(p.person.mutual, p.mutualFriends.size)), maxLines = 1)
        }
    }
    if (open) {
        val l = list
        Column(Modifier.padding(top = 6.dp).heightIn(max = 320.dp)) {
            if (l == null) Loading(Modifier.height(60.dp)) else LazyColumn { items(l, key = { it.id }) { PersonRow(app, it) {} } }
        }
    }
}
