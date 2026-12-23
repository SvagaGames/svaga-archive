package com.svaga.archive

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.Send
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.TextButton
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import androidx.compose.ui.graphics.Color
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Share
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures

/** Heart and comment counters under a news card. */
@Composable
fun NewsCounters(n: NewsItem, onLike: () -> Unit, onComments: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Row(
            Modifier.clip(RoundedCornerShape(12.dp)).clickable(onClick = onLike).padding(horizontal = 8.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(if (n.liked) Icons.Filled.Favorite else Icons.Filled.FavoriteBorder, null, tint = if (n.liked) Pink else Muted, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(6.dp))
            Text(n.likes.toString(), color = if (n.liked) Pink else Muted, fontSize = 14.sp)
        }
        Spacer(Modifier.width(6.dp))
        Row(
            Modifier.clip(RoundedCornerShape(12.dp)).clickable(onClick = onComments).padding(horizontal = 8.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text("💬", fontSize = 15.sp)
            Spacer(Modifier.width(6.dp))
            Text(
                if (n.comments > 0) n.comments.toString() else stringResource(R.string.news_comment_action),
                color = Muted, fontSize = 14.sp,
            )
        }
        Spacer(Modifier.width(6.dp))
        val ctx = androidx.compose.ui.platform.LocalContext.current
        val text = stringResource(R.string.journal_share_text,
            (n.issue?.let { stringResource(R.string.journal_issue, it.toString().padStart(3, '0')) + " — " } ?: "") + n.title)
        Row(
            Modifier.clip(RoundedCornerShape(12.dp)).clickable { shareNews(ctx, text, n.id) }.padding(horizontal = 8.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(Icons.Filled.Share, null, tint = Muted, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(6.dp))
            Text(stringResource(R.string.journal_share), color = Muted, fontSize = 14.sp)
        }
    }
}

/** A publication goes out as a link to its web page: readable without the app. */
fun shareNews(ctx: android.content.Context, text: String, id: Long) {
    val send = android.content.Intent(android.content.Intent.ACTION_SEND).setType("text/plain")
        .putExtra(android.content.Intent.EXTRA_TEXT, "$text: $BASE_URL/j/$id")
    ctx.startActivity(android.content.Intent.createChooser(send, null))
}

/** A cover over the whole screen: pinch to zoom, tap to close. */
@Composable
fun FullImage(url: String, onClose: () -> Unit) {
    androidx.compose.ui.window.Dialog(onClose, androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false)) {
        var scale by remember { mutableStateOf(1f) }
        var offset by remember { mutableStateOf(androidx.compose.ui.geometry.Offset.Zero) }
        Box(
            Modifier.fillMaxSize().background(Color.Black)
                .pointerInput(Unit) {
                    detectTransformGestures { _, pan, zoom, _ ->
                        scale = (scale * zoom).coerceIn(1f, 5f)
                        offset = if (scale > 1f) offset + pan else androidx.compose.ui.geometry.Offset.Zero
                    }
                }
                .pointerInput(Unit) { detectTapGestures(onTap = { onClose() }, onDoubleTap = { scale = if (scale > 1f) 1f else 2.5f; offset = androidx.compose.ui.geometry.Offset.Zero }) },
            contentAlignment = Alignment.Center,
        ) {
            AsyncImage(url, null, contentScale = ContentScale.Fit,
                modifier = Modifier.fillMaxSize().graphicsLayer(scaleX = scale, scaleY = scale, translationX = offset.x, translationY = offset.y))
            IconBtn(Icons.Filled.Close, onClose, Modifier.align(Alignment.TopEnd).padding(16.dp), tint = Color.White)
        }
    }
}

/** A news item with its comments (the same cards as game comments). */
@Composable
fun NewsDetailScreen(vm: AppViewModel, nav: Nav, id: Long) {
    val scope = rememberCoroutineScope()
    var item by remember { mutableStateOf(vm.news.firstOrNull { it.id == id }) }
    var comments by remember { mutableStateOf<List<Comment>?>(null) }
    var text by rememberSaveable { mutableStateOf("") }
    var sending by remember { mutableStateOf(false) }
    LaunchedEffect(id) {
        runCatching { vm.api.newsItem(id) }.getOrNull()?.let { item = it; vm.replaceNews(it) }
        comments = runCatching { vm.api.newsComments(id) }.getOrDefault(emptyList())
    }
    fun refreshCount(delta: Int) {
        item = item?.let { it.copy(comments = (it.comments + delta).coerceAtLeast(0)) }
        item?.let { vm.replaceNews(it) }
    }
    Column(Modifier.fillMaxSize().background(Bg)) {
        TopBar(stringResource(R.string.feed_news), nav::back)
        LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(bottom = 16.dp)) {
            item {
                val n = item
                if (n == null) LoadingBox() else Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
                    JournalLine(n)
                    H2(n.title)
                    Spacer(Modifier.height(4.dp))
                    Caption(relativeTime(n.createdAt) + (n.author?.let { " · $it" } ?: ""), maxLines = 1)
                    if (!n.imageUrl.isNullOrBlank()) {
                        var zoom by remember { mutableStateOf(false) }
                        Spacer(Modifier.height(10.dp))
                        AsyncImage(n.imageUrl, null, contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxWidth().aspectRatio(16f / 10f).clip(CardShape).background(Panel2).clickable { zoom = true })
                        if (zoom) FullImage(n.imageUrl) { zoom = false }
                    }
                    if (n.body.isNotBlank()) {
                        Spacer(Modifier.height(10.dp))
                        Body(n.body, size = 15.sp)
                    }
                    n.gameId?.let { gid ->
                        Spacer(Modifier.height(8.dp))
                        SvButton(stringResource(R.string.open_game), { nav.game(gid) }, kind = BtnKind.Secondary)
                    }
                    Spacer(Modifier.height(6.dp))
                    NewsCounters(n, { vm.toggleNewsLike(n) { item = it } }, {})
                }
                Divider1()
                SectionHeader(stringResource(R.string.comments_title), Modifier.padding(top = 4.dp), count = item?.comments)
            }
            val list = comments
            if (list == null) item { LoadingBox() }
            else if (list.isEmpty()) item { EmptyState(stringResource(R.string.news_no_comments), hint = stringResource(R.string.news_no_comments_hint)) }
            else items(list, key = { it.id }) { c ->
                CommentCard(
                    c,
                    canDelete = c.userId == vm.userId || vm.role == "creator",
                    onLike = {
                        val want = !c.liked
                        comments = comments?.map { if (it.id == c.id) it.copy(liked = want, likes = (it.likes + if (want) 1 else -1).coerceAtLeast(0)) else it }
                        scope.launch { runCatching { vm.api.setNewsCommentLike(c.id, want) } }
                    },
                    onDelete = {
                        scope.launch {
                            try {
                                vm.api.deleteNewsComment(c.id)
                                comments = comments?.filter { it.id != c.id }
                                refreshCount(-1)
                            } catch (e: CancellationException) {
                                throw e
                            } catch (e: Exception) {
                                vm.handle(e)
                            }
                        }
                    },
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 5.dp),
                    onOpenUser = { nav.user(c.userId) },
                    onReport = { vm.reportComment(c.id, news = true) },
                )
            }
        }
        Divider1()
        Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            SvField(text, { text = it.take(1000) }, stringResource(R.string.news_comment_hint), Modifier.weight(1f))
            Spacer(Modifier.width(8.dp))
            IconBtn(Icons.Filled.Send, {
                val t = text.trim()
                if (t.isEmpty() || sending) return@IconBtn
                sending = true
                scope.launch {
                    try {
                        val c = vm.api.postNewsComment(id, t)
                        comments = comments.orEmpty() + c
                        text = ""
                        refreshCount(1)
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        vm.handle(e)
                    } finally {
                        sending = false
                    }
                }
            })
        }
    }
}

/** Creator: games that players added, with likely duplicates on top. */
@Composable
fun UserGamesQueueScreen(vm: AppViewModel, nav: Nav) {
    val scope = rememberCoroutineScope()
    var all by rememberSaveable { mutableStateOf(false) }
    var list by remember { mutableStateOf<List<UserGameEntry>?>(null) }
    var merge by remember { mutableStateOf<Pair<UserGameEntry, DupCandidate>?>(null) }
    var reject by remember { mutableStateOf<UserGameEntry?>(null) }
    suspend fun load() { list = runCatching { vm.api.userGamesQueue(all) }.getOrNull() ?: list ?: emptyList() }
    LaunchedEffect(all) { list = null; load() }
    fun act(block: suspend () -> Unit) = scope.launch {
        try { block(); load() } catch (e: CancellationException) { throw e } catch (e: Exception) { vm.handle(e) }
    }
    Column(Modifier.fillMaxSize().background(Bg)) {
        TopBar(stringResource(R.string.ugq_title), nav::back, subtitle = stringResource(R.string.ugq_subtitle))
        ChipRow(Modifier.padding(vertical = 4.dp)) {
            SvChip(stringResource(R.string.ugq_new), !all, { all = false })
            SvChip(stringResource(R.string.ugq_all), all, { all = true })
        }
        val l = list
        when {
            l == null -> LoadingBox()
            l.isEmpty() -> EmptyState(stringResource(R.string.ugq_empty), hint = stringResource(R.string.ugq_empty_hint))
            else -> LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                items(l, key = { it.game.id }) { e ->
                    SvCard(Modifier.fillMaxWidth(), border = if (e.suspect) Amber else null) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Cover(e.game.cover, Modifier.width(48.dp).aspectRatio(0.75f), RoundedCornerShape(8.dp))
                            Spacer(Modifier.width(12.dp))
                            Column(Modifier.weight(1f).clickable { nav.game(e.game.id) }) {
                                Body(e.game.name, weight = androidx.compose.ui.text.font.FontWeight.SemiBold, maxLines = 2)
                                Caption(listOfNotNull(e.game.year?.toString(), e.game.platforms.joinToString(", ").ifBlank { null }).joinToString(" · "), maxLines = 2)
                                Caption(stringResource(R.string.ugq_added_by, e.addedBy ?: "—", e.inLibraries), maxLines = 2)
                            }
                            if (e.suspect) Pill(stringResource(R.string.ugq_suspect), Amber, filled = true)
                        }
                        if (e.duplicates.isNotEmpty()) {
                            Spacer(Modifier.height(8.dp))
                            Caption(stringResource(R.string.ugq_matches), color = Amber)
                            e.duplicates.forEach { d ->
                                Row(Modifier.fillMaxWidth().padding(vertical = 3.dp), verticalAlignment = Alignment.CenterVertically) {
                                    Column(Modifier.weight(1f)) {
                                        Body("${d.name}${d.year?.let { " ($it)" } ?: ""}", size = 14.sp, maxLines = 1)
                                        Caption(
                                            (if (d.source == "igdb") "IGDB" else stringResource(R.string.ugq_source_user)) + " · " +
                                                d.why.joinToString(", ") { w ->
                                                    when (w) { "name" -> "название"; "platform" -> "платформа"; "year" -> "год"; else -> w }
                                                },
                                            maxLines = 1,
                                        )
                                    }
                                    SvChip(stringResource(R.string.ugq_merge), false, { merge = e to d }, accent = Cyan)
                                }
                            }
                        }
                        Spacer(Modifier.height(8.dp))
                        ChipRow(Modifier.padding(horizontal = 0.dp)) {
                            SvChip(stringResource(R.string.ugq_keep), false, { act { vm.api.keepUserGame(e.game.id) } }, accent = Green)
                            SvChip(stringResource(R.string.ugq_reject), false, { reject = e }, accent = Red)
                        }
                    }
                }
            }
        }
    }
    merge?.let { (e, d) ->
        var preview by remember(e.game.id, d.id) { mutableStateOf<Pair<Boolean, String>?>(null) }
        var failed by remember(e.game.id, d.id) { mutableStateOf<Int?>(null) }
        LaunchedEffect(e.game.id, d.id) {
            try { preview = vm.api.previewUserGameMerge(e.game.id, d.id) }
            catch (ex: CancellationException) { throw ex }
            catch (ex: Exception) { failed = vm.errorRes(ex) }
        }
        AlertDialog(onDismissRequest = { merge = null }, containerColor = Panel,
            title = { Text(stringResource(R.string.ugq_merge_title), color = Ink) },
            text = { Text(preview?.second ?: failed?.let { stringResource(it) } ?: "Проверка…", color = Ink) },
            confirmButton = {
                TextButton({ act { vm.api.mergeUserGame(e.game.id, d.id) }; merge = null }, enabled = preview?.first == true) {
                    Text(stringResource(R.string.ugq_merge))
                }
            },
            dismissButton = { TextButton({ merge = null }) { Text(stringResource(R.string.cancel)) } })
    }
    reject?.let { e ->
        ConfirmDialog(stringResource(R.string.ugq_reject_title), stringResource(R.string.ugq_reject_text, e.game.name),
            { act { vm.api.rejectUserGame(e.game.id) }; reject = null }, { reject = null })
    }
}
