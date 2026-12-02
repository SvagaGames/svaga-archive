package com.svaga.archive

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

/**
 * One queue for the creator: reported messages and comments, Russian translations added by players
 * (to check the link), and how many player-added games wait in their own queue.
 */
@Composable
fun ModerationScreen(vm: AppViewModel, nav: Nav) {
    var queue by remember { mutableStateOf<ModQueue?>(null) }
    var error by remember { mutableStateOf<Int?>(null) }
    var banFor by remember { mutableStateOf<ModItem?>(null) }
    val ctx = LocalContext.current
    fun load() {
        vm.viewModelScope.launch {
            try {
                error = null
                queue = vm.api.modQueue()
                vm.modCount = queue!!.items.size + queue!!.pendingGames
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                vm.handle(e)
                error = vm.errorRes(e)
            }
        }
    }
    fun act(it: ModItem, remove: Boolean) {
        queue = queue?.let { q -> q.copy(items = q.items.filter { x -> !(x.kind == it.kind && x.id == it.id) }) }
        vm.modCount = (vm.modCount - 1).coerceAtLeast(0)
        vm.viewModelScope.launch {
            try {
                vm.api.modAction(it.kind, it.id, remove)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                vm.handle(e)
                load()
            }
        }
    }
    LaunchedEffect(Unit) { load() }
    Column(Modifier.fillMaxSize().background(Bg)) {
        TopBar(stringResource(R.string.mod_title), nav::back, subtitle = stringResource(R.string.mod_subtitle))
        val q = queue
        when {
            q == null && error != null -> ErrorState(stringResource(error!!), { load() })
            q == null -> LoadingBox()
            else -> LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (q.pendingGames > 0 && vm.role == "creator") item {
                    SvCard(Modifier.fillMaxWidth().clickable { nav.go(Routes.USER_GAMES) }, border = Amber.copy(alpha = 0.6f)) {
                        Body(stringResource(R.string.mod_games, q.pendingGames), weight = FontWeight.SemiBold)
                        Caption(stringResource(R.string.mod_games_hint), maxLines = 2)
                    }
                }
                if (q.items.isEmpty() && q.pendingGames == 0) item {
                    EmptyState(stringResource(R.string.mod_empty), hint = stringResource(R.string.mod_empty_hint))
                }
                item { HiddenGamesBlock(vm, nav) }
                items(q.items, key = { it.kind + it.id }) { m ->
                    SvCard(Modifier.fillMaxWidth()) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                when (m.kind) {
                                    "message" -> "💬 " + stringResource(R.string.mod_kind_message)
                                    "comment" -> "🗨️ " + stringResource(R.string.mod_kind_comment)
                                    "news_comment" -> "📰 " + stringResource(R.string.mod_kind_news)
                                    else -> "🇷🇺 " + stringResource(R.string.mod_kind_translation)
                                },
                                color = if (m.kind == "translation") Cyan else Red, fontSize = 13.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f),
                            )
                            if (m.reports > 0) Caption(stringResource(R.string.mod_reports, m.reports))
                        }
                        Spacer(Modifier.height(6.dp))
                        Text(
                            m.authorName, color = Cyan, fontSize = 14.sp, fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.clickable { nav.user(m.authorId) },
                        )
                        if (m.kind == "translation") {
                            Body(m.gameName ?: "#${m.gameId}", weight = FontWeight.SemiBold, modifier = Modifier.clickable { m.gameId?.let { nav.game(it) } })
                        }
                        if (m.body.isNotBlank()) Body(m.body, size = 15.sp)
                        m.url?.let { u ->
                            Text(u, color = Cyan, fontSize = 13.sp, maxLines = 1, modifier = Modifier.clickable {
                                runCatching { ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(u))) }
                            })
                        }
                        if (m.kind != "translation" && m.gameId != null) {
                            Text(stringResource(R.string.mod_open_game), color = Muted, fontSize = 13.sp, modifier = Modifier.clickable { nav.game(m.gameId) })
                        }
                        if (m.reasons.isNotEmpty()) Caption(stringResource(R.string.mod_reasons) + " " + m.reasons.joinToString("; "), maxLines = 3)
                        Caption(relativeTime(m.createdAt))
                        Spacer(Modifier.height(10.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            SvButton(stringResource(if (m.kind == "translation") R.string.mod_ok else R.string.mod_keep), { act(m, false) }, Modifier.weight(1f), kind = BtnKind.Secondary)
                            SvButton(stringResource(if (m.kind == "message") R.string.mod_hide else R.string.mod_delete), { act(m, true) }, Modifier.weight(1f), kind = BtnKind.Danger)
                        }
                        if (m.kind != "translation" && vm.role == "creator") {
                            Text(
                                stringResource(R.string.mod_ban), color = Red, fontSize = 13.sp, fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.padding(top = 8.dp).clickable { banFor = m },
                            )
                        }
                    }
                }
            }
        }
    }
    banFor?.let { m ->
        AlertDialog(
            onDismissRequest = { banFor = null },
            title = { Text(stringResource(R.string.mod_ban)) },
            text = { Text(stringResource(R.string.mod_ban_text, m.authorName)) },
            confirmButton = {
                TextButton({
                    banFor = null
                    act(m, true)
                    vm.viewModelScope.launch {
                        runCatching { vm.api.adminBan(m.authorId, m.body.take(200)) }
                        load()
                    }
                }) { Text(stringResource(R.string.mod_ban), color = Red) }
            },
            dismissButton = { TextButton({ banFor = null }) { Text(stringResource(R.string.cancel)) } },
        )
    }
}


/**
 * "Delete the game" for the creator and moderators: shows what goes with it (libraries, comments, lists,
 * collection copies), takes an optional reason. A player-added game is removed for good; a catalog game is
 * hidden everywhere and can be brought back from the moderation panel.
 */
@Composable
fun DeleteGameDialog(vm: AppViewModel, gameId: Int, name: String, custom: Boolean, onDone: () -> Unit, onDismiss: () -> Unit) {
    var impact by remember { mutableStateOf<IntArray?>(null) }
    var reason by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    LaunchedEffect(gameId) { impact = runCatching { vm.api.gameImpact(gameId) }.getOrNull() ?: intArrayOf(-1, -1, -1, -1) }
    androidx.compose.ui.window.Dialog(onDismissRequest = onDismiss) {
        Column(Modifier.fillMaxWidth().background(Panel, CardShape).padding(20.dp)) {
            H2(stringResource(R.string.admin_delete_game))
            Spacer(Modifier.height(6.dp))
            Body(name, weight = FontWeight.SemiBold)
            Spacer(Modifier.height(10.dp))
            val i = impact
            if (i == null) Caption(stringResource(R.string.loading))
            else if (i[0] >= 0) Caption(stringResource(R.string.del_impact, i[0], i[1], i[2], i[3]), maxLines = 4)
            Spacer(Modifier.height(6.dp))
            Caption(stringResource(if (custom) R.string.del_custom_hint else R.string.del_catalog_hint), maxLines = 5)
            Spacer(Modifier.height(12.dp))
            SvField(reason, { reason = it.take(200) }, stringResource(R.string.del_reason))
            Spacer(Modifier.height(16.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                SvButton(stringResource(R.string.cancel), onDismiss, Modifier.weight(1f), kind = BtnKind.Ghost)
                SvButton(stringResource(R.string.del_confirm), {
                    busy = true
                    vm.adminDeleteGame(gameId, reason.trim()) { busy = false; onDone() }
                }, Modifier.weight(1f), kind = BtnKind.Danger, busy = busy)
            }
        }
    }
}

/** Catalog games that were deleted: who, when, why; "Bring back" returns them to the catalog. */
@Composable
fun HiddenGamesBlock(vm: AppViewModel, nav: Nav) {
    var list by remember { mutableStateOf<List<HiddenGame>?>(null) }
    LaunchedEffect(Unit) { list = runCatching { vm.api.hiddenGames() }.getOrNull() }
    val l = list ?: return
    if (l.isEmpty()) return
    Column {
        SectionHeader(stringResource(R.string.del_hidden_title), Modifier.padding(top = 10.dp))
        l.forEach { g ->
            SvCard(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                Body(g.name ?: "#${g.id}", weight = FontWeight.SemiBold)
                Caption(listOfNotNull(g.by, relativeTime(g.at), g.reason).joinToString(" · "), maxLines = 3)
                Spacer(Modifier.height(8.dp))
                SvButton(stringResource(R.string.del_restore), {
                    vm.viewModelScope.launch {
                        runCatching { vm.api.restoreGame(g.id) }.onSuccess {
                            list = list?.filter { it.id != g.id }
                            vm.showNotice(R.string.del_restored)
                        }.onFailure { (it as? Exception)?.let(vm::handle) }
                    }
                }, kind = BtnKind.Secondary)
            }
        }
    }
}
