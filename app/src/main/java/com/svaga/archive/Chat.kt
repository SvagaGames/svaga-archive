package com.svaga.archive

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

// =====================================================================
// Private messages between friends
// =====================================================================

class Chat(private val vm: AppViewModel) {
    var conversations by mutableStateOf<List<Conversation>?>(null)
        private set
    var thread by mutableStateOf<ChatThread?>(null)
        private set
    var sending by mutableStateOf(false)
        private set
    var error by mutableStateOf<Int?>(null)

    private fun run(onError: (Int) -> Unit = { error = it }, block: suspend () -> Unit) {
        vm.viewModelScope.launch {
            try {
                block()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                vm.handle(e)
                onError(vm.errorRes(e))
            }
        }
    }

    fun loadConversations() = run { conversations = vm.api.conversations() }

    /** Opens a conversation, marks it read; [quiet] reloads without clearing (polling while the chat is open). */
    fun open(userId: String, quiet: Boolean = false) = run({ if (!quiet) error = it }) {
        if (!quiet) thread = null
        val t = vm.api.thread(userId)
        t.items.mapNotNull { it.gameId }.filter { !vm.gamesCache.containsKey(it) }.distinct().take(20).forEach { vm.ensureGame(it) }
        val unseen = t.items.any { !it.mine && !it.read }
        thread = t
        if (unseen) {
            vm.api.readThread(userId)
            vm.refreshUnread()
        }
    }

    fun older() = run {
        val t = thread ?: return@run
        val first = t.items.firstOrNull()?.id ?: return@run
        val more = vm.api.thread(t.userId, first)
        thread = t.copy(items = more.items + t.items, more = more.more)
    }

    fun send(userId: String, text: String, gameId: Int? = null, done: () -> Unit = {}) = run({ sending = false; error = it }) {
        sending = true
        val m = vm.api.sendMessage(userId, text, gameId)
        thread?.let { t -> if (t.userId == userId) thread = t.copy(items = t.items + m) }
        sending = false
        done()
    }

    fun hide(id: Long) = run {
        vm.api.hideMessage(id)
        thread?.let { t -> thread = t.copy(items = t.items.filter { it.id != id }) }
    }

    fun report(id: Long) = run {
        vm.api.reportMessage(id)
        vm.showNotice(R.string.chat_reported)
    }

    fun setBlocked(userId: String, on: Boolean) = run {
        vm.api.setBlocked(userId, on)
        open(userId, quiet = true)
    }
}

/** Conversations: one row per friend, newest first. */
@Composable
fun MessagesScreen(vm: AppViewModel, nav: Nav) {
    val c = vm.chat
    LaunchedEffect(Unit) { c.loadConversations(); if (vm.friends.friends.isEmpty()) vm.loadFriends() }
    var pick by remember { mutableStateOf(false) }
    var filter by rememberSaveable { mutableStateOf("") }
    Column(Modifier.fillMaxSize().background(Bg)) {
        TopBar(stringResource(R.string.chat_title), nav::back, subtitle = stringResource(R.string.chat_subtitle)) {
            if (c.conversations.orEmpty().any { it.unread > 0 }) {
                TextButton({ vm.readAllMessages { c.loadConversations(); vm.refreshUnread() } }) {
                    Text(stringResource(R.string.chat_read_all), color = Cyan, fontSize = 14.sp)
                }
            }
            IconBtn(Icons.Filled.Add, { pick = true })
        }
        // with many conversations a name filter helps to find one
        if (c.conversations.orEmpty().size > 6) {
            SearchBar(filter, { filter = it }, stringResource(R.string.chat_find), Modifier.padding(horizontal = 16.dp, vertical = 6.dp))
        }
        val list = c.conversations?.let { all -> if (filter.isBlank()) all else all.filter { it.name.contains(filter.trim(), ignoreCase = true) } }
        when {
            list == null && c.error != null -> ErrorState(stringResource(c.error!!), { c.loadConversations() })
            list == null -> LoadingBox()
            list.isEmpty() -> EmptyState(
                stringResource(R.string.chat_empty), hint = stringResource(R.string.chat_empty_hint),
                action = stringResource(R.string.chat_new), onAction = { pick = true },
            )
            else -> LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 24.dp)) {
                items(list, key = { it.userId }) { cv ->
                    Row(
                        Modifier.fillMaxWidth().clickable { nav.go(Routes.chat(cv.userId)) }.padding(horizontal = 16.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Avatar(cv.userId, cv.avatarVersion, cv.name, 48.dp)
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Body(cv.name, Modifier.weight(1f), weight = FontWeight.SemiBold, maxLines = 1)
                                Caption(relativeTime(cv.last.createdAt), maxLines = 1)
                            }
                            val preview = when {
                                cv.last.body.isNotBlank() -> cv.last.body
                                cv.last.gameId != null -> "🎮 " + (vm.gamesCache[cv.last.gameId]?.name ?: stringResource(R.string.chat_game))
                                else -> ""
                            }
                            Text(
                                (if (cv.last.mine) stringResource(R.string.chat_you) + " " else "") + preview,
                                color = if (cv.unread > 0) Ink else Muted, fontSize = 14.sp, maxLines = 1,
                                fontWeight = if (cv.unread > 0) FontWeight.SemiBold else FontWeight.Normal,
                            )
                        }
                        if (cv.unread > 0) {
                            Spacer(Modifier.width(8.dp))
                            Box(Modifier.clip(RoundedCornerShape(10.dp)).background(Cyan).padding(horizontal = 8.dp, vertical = 2.dp)) {
                                Text(cv.unread.toString(), color = Bg, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
            }
        }
    }
    if (pick) FriendPicker(vm, stringResource(R.string.chat_new), onPick = { pick = false; nav.go(Routes.chat(it)) }) { pick = false }
}

/** One conversation: bubbles, a game card when a game was sent, and the input line. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun ChatScreen(vm: AppViewModel, userId: String, nav: Nav) {
    val c = vm.chat
    LaunchedEffect(userId) {
        c.open(userId)
        // new messages show up while the chat is open
        while (true) {
            delay(6000)
            c.open(userId, quiet = true)
        }
    }
    val t = c.thread?.takeIf { it.userId == userId }
    var text by rememberSaveable(userId) { mutableStateOf("") }
    var menuFor by remember { mutableStateOf<ChatMessage?>(null) }
    var blockAsk by remember { mutableStateOf(false) }
    val listState = rememberLazyListState()
    LaunchedEffect(t?.items?.size) { if ((t?.items?.size ?: 0) > 0) listState.animateScrollToItem(t!!.items.size) }
    Column(Modifier.fillMaxSize().background(Bg)) {
        TopBar(t?.name ?: "…", nav::back) {
            if (t != null) {
                IconBtn(Icons.Filled.Person, { nav.go(Routes.user(userId)) })
                Spacer(Modifier.width(6.dp))
                IconBtn(Icons.Filled.Warning, { blockAsk = true }, tint = if (t.blockedByMe) Red else Muted)
            }
        }
        if (t == null) {
            if (c.error != null) ErrorState(stringResource(c.error!!), { c.open(userId) }) else LoadingBox()
            return@Column
        }
        LazyColumn(Modifier.weight(1f).fillMaxWidth(), state = listState, contentPadding = PaddingValues(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            if (t.more) item {
                Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                    Text(stringResource(R.string.chat_older), color = Cyan, fontSize = 13.sp, modifier = Modifier.clickable { c.older() }.padding(8.dp))
                }
            }
            if (t.items.isEmpty()) item { Caption(stringResource(R.string.chat_first), Modifier.fillMaxWidth().padding(24.dp), maxLines = 3) }
            items(t.items, key = { it.id }) { m ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = if (m.mine) Arrangement.End else Arrangement.Start) {
                    val shape = RoundedCornerShape(topStart = 16.dp, topEnd = 16.dp, bottomStart = if (m.mine) 16.dp else 4.dp, bottomEnd = if (m.mine) 4.dp else 16.dp)
                    Column(
                        Modifier.widthIn(max = 290.dp).clip(shape).background(if (m.mine) Cyan.copy(alpha = 0.22f) else Panel)
                            .combinedClickable(onClick = { m.gameId?.let { nav.game(it) } }, onLongClick = { menuFor = m })
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                    ) {
                        m.gameId?.let { gid ->
                            val g = vm.gamesCache[gid]
                            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(bottom = if (m.body.isNotBlank()) 6.dp else 0.dp)) {
                                Cover(g?.cover, Modifier.width(40.dp).aspectRatio(0.75f), RoundedCornerShape(6.dp))
                                Spacer(Modifier.width(8.dp))
                                Column {
                                    Text(g?.name ?: stringResource(R.string.chat_game), color = Ink, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 2)
                                    g?.year?.let { Text(it.toString(), color = Muted, fontSize = 12.sp) }
                                }
                            }
                        }
                        if (m.body.isNotBlank()) Text(m.body, color = Ink, fontSize = 15.sp)
                        Text(
                            relativeTime(m.createdAt) + if (m.mine && m.read) " · " + stringResource(R.string.chat_read) else "",
                            color = Muted, fontSize = 11.sp, modifier = Modifier.align(Alignment.End),
                        )
                    }
                }
            }
        }
        if (t.canWrite) {
            Row(Modifier.fillMaxWidth().background(Panel).padding(horizontal = 10.dp, vertical = 8.dp).navigationBarsPadding(), verticalAlignment = Alignment.Bottom) {
                SvField(text, { text = it.take(2000) }, stringResource(R.string.chat_hint), Modifier.weight(1f), singleLine = false)
                Spacer(Modifier.width(8.dp))
                IconBtn(Icons.AutoMirrored.Filled.Send, {
                    val body = text.trim()
                    if (body.isNotEmpty() && !c.sending) c.send(userId, body) { text = "" }
                }, tint = if (text.isBlank()) Muted else Cyan)
            }
        } else {
            Caption(
                stringResource(if (t.blockedByMe) R.string.chat_blocked_by_me else R.string.chat_cant_write),
                Modifier.fillMaxWidth().background(Panel).padding(16.dp).navigationBarsPadding(), maxLines = 3,
            )
        }
    }
    menuFor?.let { m ->
        AlertDialog(
            onDismissRequest = { menuFor = null },
            title = { Text(stringResource(R.string.chat_message)) },
            text = { Text(m.body.ifBlank { vm.gamesCache[m.gameId ?: 0]?.name ?: "" }, maxLines = 4) },
            confirmButton = {
                if (m.mine) TextButton({ menuFor = null; c.hide(m.id) }) { Text(stringResource(R.string.chat_delete), color = Red) }
                else TextButton({ menuFor = null; c.report(m.id) }) { Text(stringResource(R.string.chat_report), color = Red) }
            },
            dismissButton = { TextButton({ menuFor = null }) { Text(stringResource(R.string.cancel)) } },
        )
    }
    if (blockAsk && t != null) {
        AlertDialog(
            onDismissRequest = { blockAsk = false },
            title = { Text(stringResource(if (t.blockedByMe) R.string.chat_unblock else R.string.chat_block)) },
            text = { Text(stringResource(if (t.blockedByMe) R.string.chat_unblock_text else R.string.chat_block_text, t.name)) },
            confirmButton = { TextButton({ blockAsk = false; c.setBlocked(userId, !t.blockedByMe) }) { Text(stringResource(if (t.blockedByMe) R.string.chat_unblock else R.string.chat_block), color = Red) } },
            dismissButton = { TextButton({ blockAsk = false }) { Text(stringResource(R.string.cancel)) } },
        )
    }
}

/** Choose a friend (to start a chat or to send a game). */
@Composable
fun FriendPicker(vm: AppViewModel, title: String, onPick: (String) -> Unit, onDismiss: () -> Unit) {
    LaunchedEffect(Unit) { if (vm.friends.friends.isEmpty()) vm.loadFriends() }
    Dialog(onDismissRequest = onDismiss) {
        Column(Modifier.fillMaxWidth().heightIn(max = 520.dp).clip(CardShape).background(Panel).padding(16.dp)) {
            H2(title)
            Spacer(Modifier.height(10.dp))
            val list = vm.friends.friends
            if (list.isEmpty()) {
                Caption(stringResource(R.string.chat_no_friends), maxLines = 4)
            } else {
                LazyColumn {
                    items(list, key = { it.id }) { p ->
                        Row(Modifier.fillMaxWidth().clickable { onPick(p.id) }.padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                            Avatar(p.id, p.avatarVersion, p.name, 40.dp)
                            Spacer(Modifier.width(12.dp))
                            Body(p.name, Modifier.weight(1f), weight = FontWeight.SemiBold, maxLines = 1)
                        }
                    }
                }
            }
        }
    }
}

/** "Send to a friend" on a game page: pick a friend, add a few words. */
@Composable
fun SendGameDialog(vm: AppViewModel, gameId: Int, onDone: () -> Unit) {
    var to by remember { mutableStateOf<Person?>(null) }
    var text by remember { mutableStateOf("") }
    val who = to
    if (who == null) {
        FriendPicker(vm, stringResource(R.string.chat_send_game), onPick = { id -> to = vm.friends.friends.firstOrNull { it.id == id } }, onDismiss = onDone)
        return
    }
    Dialog(onDismissRequest = onDone) {
        Column(Modifier.fillMaxWidth().clip(CardShape).background(Panel).padding(18.dp)) {
            H2(stringResource(R.string.chat_send_to, who.name))
            Spacer(Modifier.height(8.dp))
            val g = vm.gamesCache[gameId]
            Row(verticalAlignment = Alignment.CenterVertically) {
                Cover(g?.cover, Modifier.width(44.dp).aspectRatio(0.75f), RoundedCornerShape(6.dp))
                Spacer(Modifier.width(10.dp))
                Body(g?.name ?: "#$gameId", weight = FontWeight.SemiBold, maxLines = 2)
            }
            Spacer(Modifier.height(12.dp))
            SvField(text, { text = it.take(2000) }, stringResource(R.string.chat_send_hint), singleLine = false)
            vm.chat.error?.let { Spacer(Modifier.height(8.dp)); Body(stringResource(it), color = Red, size = 14.sp) }
            Spacer(Modifier.height(14.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                SvButton(stringResource(R.string.cancel), onDone, Modifier.weight(1f), kind = BtnKind.Ghost)
                SvButton(stringResource(R.string.chat_send), {
                    vm.chat.error = null
                    vm.chat.send(who.id, text.trim(), gameId) {
                        vm.showNotice(R.string.chat_sent)
                        onDone()
                    }
                }, Modifier.weight(1f), busy = vm.chat.sending)
            }
        }
    }
}
