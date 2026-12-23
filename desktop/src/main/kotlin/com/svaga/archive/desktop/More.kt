package com.svaga.archive.desktop

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items as gridItems
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.Month
import java.time.format.TextStyle
import java.util.Locale

private fun monthName(m: Int, short: Boolean = false): String =
    Month.of(m.coerceIn(1, 12)).getDisplayName(if (short) TextStyle.SHORT_STANDALONE else TextStyle.FULL_STANDALONE, Locale.forLanguageTag(L.lang))

// ======================= my year =======================

@Composable
fun YearScreen(app: AppState) {
    val now = maxOf(2026, LocalDate.now().year)
    var year by remember { mutableIntStateOf(now) }
    val (y, error, retry) = rememberLoad(year) { app.api.year(year) }
    LaunchedEffect(y) {
        val ids = (y?.top?.map { it.id } ?: emptyList()) + listOfNotNull(y?.first?.id, y?.last?.id, y?.longest?.id)
        val missing = ids.filter { it > 0 && it !in app.games }.distinct()
        if (missing.isNotEmpty()) runCatching { app.remember(app.api.gamesByIds(missing)) }
    }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(24.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Title(L.a("year_title"))
            Spacer(Modifier.weight(1f))
            // summaries start with 2026; the coming year is always there as an empty slot
            (2026..maxOf(2026, now) + 1).forEach { yy -> Chip("$yy", year == yy, { year = yy }); Spacer(Modifier.width(6.dp)) }
        }
        Spacer(Modifier.height(14.dp))
        when {
            y == null && error != null -> ErrorBox(error, retry, Modifier.height(300.dp))
            y == null -> Loading(Modifier.height(300.dp))
            y.completed == 0 && y.added == 0 && y.rated == 0 -> Body(L.a("year_empty", year), color = Muted)
            else -> {
                Column(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(22.dp))
                        .background(Brush.linearGradient(listOf(Pink.copy(alpha = 0.40f), Purple.copy(alpha = 0.30f), Panel))).padding(24.dp),
                ) {
                    Caption(L.a("year_hero", y.year), color = Color.White.copy(alpha = 0.85f))
                    Row(verticalAlignment = Alignment.Bottom) {
                        Text("${y.completed}", color = Color.White, fontSize = 64.sp, fontWeight = FontWeight.Black)
                        Spacer(Modifier.width(10.dp))
                        Body(L.a("year_completed_label"), Modifier.padding(bottom = 14.dp), color = Color.White, weight = FontWeight.Bold)
                    }
                    y.bestMonth?.let { Caption(L.a("year_best_month", monthName(it)), color = Color.White.copy(alpha = 0.85f)) }
                }
                Spacer(Modifier.height(12.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    YStat("${y.added}", L.a("year_added"), Cyan, Modifier.weight(1f))
                    YStat("${y.rated}", L.a("year_rated"), Amber, Modifier.weight(1f))
                    YStat("${y.activeDays}", L.a("year_days"), Green, Modifier.weight(1f))
                    YStat("${y.achievements}", L.a("year_achievements"), Purple, Modifier.weight(1f))
                    YStat("${y.seconds / 3600}", L.a("year_hours"), Blue, Modifier.weight(1f))
                    YStat("${y.dropped}", L.a("year_dropped"), Red, Modifier.weight(1f))
                }
                if (y.months.any { it > 0 }) {
                    SectionTitle(L.a("year_by_month"))
                    val max = (y.months.maxOrNull() ?: 1).coerceAtLeast(1)
                    Row(Modifier.fillMaxWidth().height(160.dp), verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        y.months.forEachIndexed { i, n ->
                            Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                                if (n > 0) Caption("$n")
                                Box(Modifier.fillMaxWidth().height((110f * n / max).dp.coerceAtLeast(3.dp)).clip(RoundedCornerShape(6.dp))
                                    .background(if (i + 1 == y.bestMonth) Pink else Cyan.copy(alpha = 0.7f)))
                                Caption(monthName(i + 1, short = true), maxLines = 1)
                            }
                        }
                    }
                }
                Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(20.dp)) {
                    if (y.platforms.isNotEmpty()) Column(Modifier.weight(1f)) {
                        SectionTitle(L.a("year_platforms"))
                        val top = y.platforms.maxOf { it.second }.coerceAtLeast(1)
                        y.platforms.take(8).forEach { (p, n) ->
                            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(vertical = 3.dp)) {
                                Body(p, Modifier.width(200.dp), size = 14.sp, maxLines = 1)
                                ProgressLine(n / top.toFloat(), Purple, Modifier.weight(1f))
                                Caption("  $n")
                            }
                        }
                    }
                    Column(Modifier.weight(1f)) {
                        SectionTitle(L.a("year_title"))
                        y.genre?.let { Body("${L.a("year_genre")}: $it", size = 14.sp) }
                        y.decade?.let { Body(L.a("year_decade", it), size = 14.sp) }
                        y.first?.let { Body(L.a("year_first", it.name ?: app.games[it.id]?.name ?: "—"), size = 14.sp) }
                        y.last?.let { Body(L.a("year_last", it.name ?: app.games[it.id]?.name ?: "—"), size = 14.sp) }
                        y.longest?.let { Body(L.a("year_longest") + ": " + (it.name ?: app.games[it.id]?.name ?: "—") + " · " + L.a("year_longest_hours", (y.longestSeconds / 3600).toInt()), size = 14.sp) }
                    }
                }
                if (y.top.isNotEmpty()) {
                    SectionTitle(L.a("year_top"))
                    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        y.top.forEach { t ->
                            val g = app.games[t.id] ?: Game(t.id, t.name ?: "#${t.id}", null, null, null, null, emptyList(), emptyList(), emptyList(), emptyList(), emptyList())
                            GameTile(g, app.library[t.id], { app.open(Screen.GamePage(t.id)) }, Modifier.width(150.dp))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun YStat(v: String, label: String, c: Color, m: Modifier) = Card(m, padding = 12.dp) {
    Text(v, color = c, fontSize = 24.sp, fontWeight = FontWeight.Black)
    Caption(label, maxLines = 1)
}

// ======================= collection =======================

@Composable
fun CollectionScreen(app: AppState) {
    var reload by remember { mutableIntStateOf(0) }
    val (c, error, retry) = rememberLoad(reload) { app.api.collection() }
    LaunchedEffect(c) {
        val missing = c?.items?.map { it.gameId }?.filter { it !in app.games }?.distinct() ?: emptyList()
        if (missing.isNotEmpty()) runCatching { app.remember(app.api.gamesByIds(missing)) }
    }
    var edit by remember { mutableStateOf<Copy?>(null) }
    Column(Modifier.fillMaxSize().padding(horizontal = 24.dp)) {
        Row(Modifier.padding(top = 20.dp, bottom = 12.dp), verticalAlignment = Alignment.CenterVertically) { Title(L.a("collection_mine")) }
        when {
            c == null && error != null -> ErrorBox(error, retry)
            c == null -> Loading()
            c.items.isEmpty() -> Empty(L.a("collection_empty_hint"))
            else -> {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    YStat("${c.games}", L.a("collection_games"), Cyan, Modifier.weight(1f))
                    YStat("${c.copies}", L.a("collection_copies"), Purple, Modifier.weight(1f))
                    YStat("${c.complete}", L.a("collection_complete"), Gold, Modifier.weight(1f))
                    YStat(c.totals.joinToString("  ") { (cur, sum, _) -> String.format(Locale.US, "%.0f %s", sum, cur) }.ifBlank { "—" },
                        L.a("collection_value"), Green, Modifier.weight(1.4f))
                }
                Spacer(Modifier.height(10.dp))
                LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(c.items, key = { it.id }) { cp -> CopyRow(app, cp, { app.open(Screen.GamePage(cp.gameId)) }) { edit = cp } }
                }
            }
        }
    }
    edit?.let { cp -> CopyDialog(app, cp, app.games[cp.gameId]?.platforms ?: emptyList(), { edit = null }) { edit = null; reload++ } }
}

@Composable
fun CopyRow(app: AppState, cp: Copy, open: (() -> Unit)?, onEdit: () -> Unit) {
    val g = app.games[cp.gameId]
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(Panel).clickable(onClick = onEdit).pointerHoverIcon(PointerIcon.Hand).padding(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (open != null) {
            Box(Modifier.clickable(onClick = open)) { Cover(g?.cover, g?.name ?: "?", Modifier.size(42.dp, 56.dp), corner = 8.dp) }
            Spacer(Modifier.width(12.dp))
        }
        Column(Modifier.weight(1f)) {
            if (open != null) Body(g?.name ?: "#${cp.gameId}", weight = FontWeight.Bold, maxLines = 1)
            Caption(listOfNotNull(cp.platform, cp.region, cp.condition).joinToString(" · ").ifBlank { L.a("collection_copy") }, maxLines = 1)
            cp.note?.let { Caption(it, color = Faint, maxLines = 1) }
        }
        val kit = listOfNotNull("🎮".takeIf { cp.hasCart }, "📦".takeIf { cp.hasBox }, "📖".takeIf { cp.hasManual }, "🔒".takeIf { cp.sealed })
        Text(kit.joinToString(" "), fontSize = 16.sp)
        cp.price?.let { Caption("  " + String.format(Locale.US, "%.0f %s", it, cp.currency ?: ""), color = Green) }
    }
}

@Composable
private fun CheckItem(label: String, v: Boolean, set: (Boolean) -> Unit) {
    Checkbox(v, set, colors = CheckboxDefaults.colors(checkedColor = Cyan))
    Body(label, size = 14.sp)
    Spacer(Modifier.width(10.dp))
}

/** Add or edit a physical copy. */
@Composable
fun CopyDialog(app: AppState, start: Copy, platforms: List<String>, onClose: () -> Unit, onSaved: () -> Unit) {
    val scope = rememberCoroutineScope()
    var c by remember { mutableStateOf(start) }
    var price by remember { mutableStateOf(start.price?.let { java.math.BigDecimal.valueOf(it).stripTrailingZeros().toPlainString() } ?: "") }
    var busy by remember { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = onClose,
        containerColor = Panel,
        title = { Text(L.a(if (start.id > 0) "collection_edit" else "collection_add"), color = Ink, fontWeight = FontWeight.Bold) },
        text = {
            Column(Modifier.width(460.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if ((platforms + listOfNotNull(c.platform)).isNotEmpty()) {
                    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        (platforms+listOfNotNull(c.platform)).distinct().forEach { p -> Chip(p, c.platform == p, { c = c.copy(platform = if (c.platform == p) null else p) }, accent = Purple) }
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf("PAL", "NTSC-U", "NTSC-J", "RU").forEach { r -> Chip(r, c.region == r, { c = c.copy(region = if (c.region == r) null else r) }, accent = Amber) }
                }
                Caption(L.a("collection_kit"))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    CheckItem("🎮", c.hasCart) { c = c.copy(hasCart = it) }
                    CheckItem("📦", c.hasBox) { c = c.copy(hasBox = it) }
                    CheckItem("📖", c.hasManual) { c = c.copy(hasManual = it) }
                    CheckItem("🔒", c.sealed) { c = c.copy(sealed = it) }
                }
                Caption(L.a("collection_condition"))
                Row(horizontalArrangement=Arrangement.spacedBy(6.dp)) {
                    listOf("mint" to (if(L.ru)"Отличное" else "Mint"),"good" to (if(L.ru)"Хорошее" else "Good"),"fair" to (if(L.ru)"Среднее" else "Fair"),"poor" to (if(L.ru)"Плохое" else "Poor")).forEach{(v,label)->Chip(label,c.condition==v,{c=c.copy(condition=if(c.condition==v)null else v)})}
                }
                Field(c.acquiredOn.orEmpty(),{c=c.copy(acquiredOn=it.take(10).ifBlank{null})},if(L.ru)"Дата покупки (ГГГГ-ММ-ДД)" else "Acquired (YYYY-MM-DD)")
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Field(price, { v -> price = v.filter { it.isDigit() || it == '.' }.take(9) }, L.a("collection_price"), Modifier.weight(1f))
                    Field(c.currency ?: "", { c = c.copy(currency = it.uppercase().take(3).ifBlank { null }) }, "RUB / USD", Modifier.width(120.dp))
                }
                Field(c.platform.orEmpty(),{c=c.copy(platform=it.take(60).ifBlank{null})},if(L.ru)"Платформа издания" else "Edition platform")
                Field(c.region.orEmpty(),{c=c.copy(region=it.take(20).ifBlank{null})},if(L.ru)"Регион издания" else "Edition region")
                Field(c.note ?: "", { c = c.copy(note = it.take(500).ifBlank { null }) }, L.a("collection_note"), singleLine = false)
            }
        },
        confirmButton = {
            SvButton(if (L.ru) "Сохранить" else "Save", {
                busy = true
                scope.launch {
                    try {
                        val amount=price.toDoubleOrNull()
                        if(price.isNotBlank() && (amount==null||!amount.isFinite()||amount<0||amount>1e9))throw ApiException("invalid_price",0)
                        app.api.saveCopy(c.copy(price = amount, currency = if (price.isBlank()) null else c.currency ?: "RUB"))
                        onSaved()
                    } catch (e: Exception) { app.toast = errorText(e) } finally { busy = false }
                }
            }, busy = busy)
        },
        dismissButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (start.id > 0) SvButton(L.a("collection_delete"), {
                    scope.launch { try { app.api.deleteCopy(start.id); onSaved() } catch (e: Exception) { app.toast = errorText(e) } }
                }, kind = BtnKind.Danger, icon = Icons.Filled.Delete)
                SvButton(if (L.ru) "Отмена" else "Cancel", onClose, kind = BtnKind.Secondary)
            }
        },
    )
}

// ======================= lists =======================

@Composable
fun ListsScreen(app: AppState) {
    var mine by remember { mutableStateOf(true) }
    var reload by remember { mutableIntStateOf(0) }
    val (lists, error, retry) = rememberLoad(mine, reload) { if (mine) app.api.myLists() else app.api.popularLists() }
    var creating by remember { mutableStateOf(false) }
    LaunchedEffect(lists) {
        val missing = lists?.flatMap { it.preview }?.filter { it !in app.games }?.distinct() ?: emptyList()
        if (missing.isNotEmpty()) runCatching { app.remember(app.api.gamesByIds(missing)) }
    }
    Column(Modifier.fillMaxSize().padding(horizontal = 24.dp)) {
        Row(Modifier.padding(top = 20.dp, bottom = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Title(L.a("lists_title"))
            Spacer(Modifier.width(16.dp))
            Chip(L.a("lists_mine"), mine, { mine = true })
            Spacer(Modifier.width(6.dp))
            Chip(L.a("lists_popular"), !mine, { mine = false })
            Spacer(Modifier.weight(1f))
            SvButton(L.a("list_new"), { creating = true }, icon = Icons.Filled.Add)
        }
        when {
            lists == null && error != null -> ErrorBox(error, retry)
            lists == null -> Loading()
            lists.isEmpty() -> Empty(if (mine) L.a("lists_mine_hint") else L.a("lists_empty"))
            else -> LazyVerticalGrid(GridCells.Adaptive(360.dp), Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 24.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                gridItems(lists, key = { it.id }) { l -> ListCard(app, l) { app.open(Screen.ListPage(l.id)) } }
            }
        }
    }
    if (creating) NewListDialog(app, null, { creating = false }) { id -> creating = false; reload++; app.open(Screen.ListPage(id)) }
}

@Composable
private fun ListCard(app: AppState, l: GameList, onClick: () -> Unit) {
    Card(Modifier.fillMaxWidth().clickable(onClick = onClick).pointerHoverIcon(PointerIcon.Hand), padding = 14.dp) {
        Row {
            l.preview.take(4).forEach { id ->
                val g = app.games[id]
                Cover(g?.cover, g?.name ?: "?", Modifier.padding(end = 6.dp).size(54.dp, 72.dp), corner = 8.dp)
            }
            if (l.preview.isEmpty()) Box(Modifier.size(54.dp, 72.dp).clip(RoundedCornerShape(8.dp)).background(Panel2))
        }
        Spacer(Modifier.height(10.dp))
        Body(l.title, weight = FontWeight.Bold, maxLines = 1)
        Caption(L.a("list_meta", l.ownerName, l.count) + "  ·  ♥ ${l.likes}" + if (!l.public) "  ·  🔒" else "", maxLines = 1)
    }
}

@Composable
fun NewListDialog(app: AppState, gameId: Int?, onClose: () -> Unit, onCreated: (Long) -> Unit) {
    val scope = rememberCoroutineScope()
    var title by remember { mutableStateOf("") }
    var desc by remember { mutableStateOf("") }
    var public by remember { mutableStateOf(true) }
    var busy by remember { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = onClose, containerColor = Panel,
        title = { Text(L.a("list_new"), color = Ink, fontWeight = FontWeight.Bold) },
        text = {
            Column(Modifier.width(420.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Field(title, { title = it.take(80) }, L.a("list_name"))
                Field(desc, { desc = it.take(500) }, L.a("list_description"), singleLine = false)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(public, { public = it }, colors = CheckboxDefaults.colors(checkedColor = Cyan))
                    Body(L.a("list_public"), size = 14.sp)
                }
            }
        },
        confirmButton = {
            SvButton(if (L.ru) "Создать" else "Create", {
                busy = true
                scope.launch {
                    try { onCreated(app.api.createList(title.trim(), desc.trim().ifBlank { null }, public, gameId)) } catch (e: Exception) { app.toast = errorText(e) } finally { busy = false }
                }
            }, enabled = title.isNotBlank(), busy = busy)
        },
        dismissButton = { SvButton(if (L.ru) "Отмена" else "Cancel", onClose, kind = BtnKind.Secondary) },
    )
}

@Composable
fun ListPage(app: AppState, id: Long) {
    var reload by remember { mutableIntStateOf(0) }
    val identity = app.api.sessionIdentity()
    var editing by remember(id,identity) { mutableStateOf<String?>(null) }
    val (d, error, retry) = rememberLoad(id, reload, identity) { app.api.gameList(id) }
    val scope = rememberCoroutineScope()
    LaunchedEffect(d) {
        val missing = d?.items?.map { it.first }?.filter { it !in app.games } ?: emptyList()
        if (missing.isNotEmpty()) runCatching { app.remember(app.api.gamesByIds(missing)) }
    }
    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp)) {
            SvButton(L.t("back"), { app.back() }, kind = BtnKind.Secondary, icon = Icons.AutoMirrored.Filled.ArrowBack)
        }
        when {
            d == null && error != null -> ErrorBox(error, retry)
            d == null -> Loading()
            else -> Column(Modifier.fillMaxSize().padding(horizontal = 24.dp)) {
                val l = d.list
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Title(l.title)
                        Caption(L.a("list_meta", l.ownerName, l.count))
                        l.description?.let { Body(it, size = 14.sp) }
                    }
                    if (!l.mine) SvButton(L.a(if (l.liked) "list_liked" else "list_like", l.likes), {
                        scope.launch { try { app.api.likeList(l.id); reload++ } catch (e: Exception) { app.toast = errorText(e) } }
                    }, kind = BtnKind.Secondary, icon = if (l.liked) Icons.Filled.Favorite else Icons.Filled.FavoriteBorder)
                    else SvButton(L.a("list_delete_btn"), {
                        scope.launch { try { app.api.deleteList(l.id); app.back() } catch (e: Exception) { app.toast = errorText(e) } }
                    }, kind = BtnKind.Danger, icon = Icons.Filled.Delete)
                    if (l.public) {
                        Spacer(Modifier.width(8.dp))
                        SvButton(L.t("share_link"), {
                            val text = L.t("list_share_text", l.title, "$BASE_URL/l/${l.id}")
                            java.awt.Toolkit.getDefaultToolkit().systemClipboard.setContents(java.awt.datatransfer.StringSelection(text), null)
                            app.toast = L.t("link_copied")
                        }, kind = BtnKind.Secondary, icon = Icons.Filled.Share)
                    }
                }
                if (l.mine) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        SvButton(if(L.ru)"Настройки" else "Settings",{editing="meta"},kind=BtnKind.Secondary,enabled=editing==null)
                        SvButton(if(L.ru)"Изменить порядок" else "Reorder",{editing="order"},kind=BtnKind.Secondary,enabled=editing==null&&d.items.size>1)
                    }
                    if(editing=="meta") EditListDialog(app,l,{editing=null},{editing=null;reload++})
                    if(editing=="order") ReorderListDialog(app,d,{editing=null;reload++},{editing=null;reload++})
                }
                Spacer(Modifier.height(12.dp))
                if (d.items.isEmpty()) Empty(L.a("list_no_games"))
                else LazyVerticalGrid(GridCells.Adaptive(150.dp), Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 24.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    gridItems(d.items, key = { it.first }) { (gid, note) ->
                        val g = app.games[gid] ?: Game(gid, "#$gid", null, null, null, null, emptyList(), emptyList(), emptyList(), emptyList(), emptyList())
                        Column {
                            GameTile(g, app.library[gid], { app.open(Screen.GamePage(gid)) })
                            note?.let { Caption(it, Modifier.padding(horizontal = 6.dp), maxLines = 2) }
                            if (l.mine) Caption(if (L.ru) "Убрать" else "Remove", Modifier.padding(6.dp).clickable {
                                scope.launch { try { app.api.removeFromList(l.id, gid); reload++ } catch (e: Exception) { app.toast = errorText(e) } }
                            }.pointerHoverIcon(PointerIcon.Hand), color = Red)
                        }
                    }
                }
            }
        }
    }
}

// ======================= notifications =======================

private val ROMAN = listOf("", "I", "II", "III", "IV", "V", "VI", "VII", "VIII", "IX", "X")

fun noticeText(n: Notice): String {
    val p = n.payload
    val name = p.optString("name")
    fun loc(k: String) = p.optString(if (L.ru) k else k + "En").ifBlank { p.optString(k) }
    return when (n.kind) {
        "achievement" -> L.a("n_achievement",
            (p.optString("title").ifBlank { null } ?: achTitle(AchItem(p.optString("code"), "", false, false, 0, emptyList(), 0, 1, false, null, 0.0, null, null, null))) +
                " " + ROMAN.getOrElse(p.optInt("tier", 1)) { "" }, p.optInt("sp"))
        "level_up" -> L.a("n_level_up", levelName(p.optInt("level", 1)))
        "friend_request", "friend_accepted", "friend_declined", "invite_joined", "comment_like", "release", "release_soon" -> L.a("n_${n.kind}", name)
        "season_bonus" -> L.a("n_season_bonus", p.optInt("sp"))
        "monthly_drop" -> L.a("n_monthly_drop", loc("name"), p.optInt("from"), p.optInt("to"))
        "holiday" -> loc("text")
        "event_achievement", "quest_start" -> L.a("n_${n.kind}", p.optString("emoji"), loc("title"))
        "message" -> if (p.optInt("count", 1) > 1) L.t("msg_many", name, p.optInt("count"), p.optString("text")) else L.a("n_message", name, p.optString("text"))
        "news" -> L.a("n_news", p.optString("title"))
        "anniversary" -> L.a("n_anniversary", name, L.plural("years_count", p.optInt("years")))
        "list_like" -> L.a("n_list_like", name, p.optString("title"))
        "comeback" -> L.a("n_comeback", name, p.optInt("days"))
        "bingo_line" -> L.a("n_bingo_line", p.optInt("lines"), p.optInt("total", 12))
        "bingo_full", "season_start" -> L.a("n_${n.kind}")
        "season_level" -> L.a("n_season_level", p.optInt("level"))
        else -> p.optString("title").ifBlank { n.kind }
    }
}

/** Where a notification leads (null: nowhere); the same rules as the Android app. */
fun noticeTarget(n: Notice): Screen? {
    val p = n.payload
    return when (n.kind) {
        "friend_request", "friend_accepted", "friend_declined", "invite_joined" ->
            p.optString("userId").takeIf { it.isNotBlank() }?.let { Screen.User(it) }
        "message" -> p.optString("userId").takeIf { it.isNotBlank() }?.let { Screen.Chat(it) }
        "news" -> Screen.News
        "list_like" -> p.optLong("listId", 0L).takeIf { it > 0 }?.let { Screen.ListPage(it) }
        "comment_like", "release", "release_soon", "anniversary", "comeback" -> p.optInt("gameId", 0).takeIf { it > 0 }?.let { Screen.GamePage(it) }
        "holiday" -> Screen.Holiday
        "achievement", "level_up", "season_bonus", "monthly_drop" -> Screen.Achievements
        "season_level", "season_start" -> Screen.Season
        "bingo_line", "bingo_full" -> Screen.Bingo
        "event_achievement", "quest_start" -> p.optString("event").takeIf { it.isNotBlank() }?.let {
            if (it.startsWith("tga") || it.startsWith("sgf")) Screen.Predict(it) else Screen.Quest(it)
        } ?: Screen.Events
        else -> null
    }
}

@Composable
fun NotificationsScreen(app: AppState) {
    var reload by remember { mutableIntStateOf(0) }
    val scope = rememberCoroutineScope()
    val (data, error, retry) = rememberLoad(reload) { app.api.notifications() }
    LaunchedEffect(data) { if (data != null && data.first > 0) { runCatching { app.api.readAll() }; app.unread = 0 } }
    Column(Modifier.fillMaxSize().padding(horizontal = 24.dp)) {
        Row(Modifier.padding(top = 20.dp, bottom = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Title(L.a("notifications_title").lowercase().replaceFirstChar { it.uppercase() })
            Spacer(Modifier.width(16.dp))
            if (data?.second?.any { it.read } == true) SvButton(L.t("clear_read"), {
                scope.launch { runCatching { app.api.clearReadNotifications() }; reload++ }
            }, kind = BtnKind.Secondary)
        }
        when {
            data == null && error != null -> ErrorBox(error, retry)
            data == null -> Loading()
            data.second.isEmpty() -> Empty(L.a("notifications_empty"))
            else -> LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                items(data.second, key = { it.id }) { n ->
                    val target = noticeTarget(n)
                    Row(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(if (n.read) Panel else Cyan.copy(alpha = 0.08f))
                            .then(if (target != null) Modifier.clickable { app.navigate(target) }.pointerHoverIcon(PointerIcon.Hand) else Modifier)
                            .padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(Modifier.size(10.dp).clip(CircleShape).background(if (n.read) Color.Transparent else Cyan))
                        Spacer(Modifier.width(12.dp))
                        Body(noticeText(n), Modifier.weight(1f), size = 14.sp, maxLines = 3)
                        Caption(ago(n.createdAt), Modifier.padding(start = 10.dp), maxLines = 1)
                    }
                }
            }
        }
    }
}

// ======================= comments (game page and the "all comments" screen) =======================

@Composable
fun CommentRow(app: AppState, c: Comment, showGame: Boolean, onChanged: () -> Unit) {
    val scope = rememberCoroutineScope()
    var liked by remember(c.id, c.liked) { mutableStateOf(c.liked) }
    var likes by remember(c.id, c.likes) { mutableIntStateOf(c.likes) }
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(Panel).padding(12.dp)) {
        Box(Modifier.clickable { app.open(Screen.User(c.userId)) }.pointerHoverIcon(PointerIcon.Hand)) { Avatar(c.userId, c.avatarVersion, c.name, 38.dp) }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Body(c.name, weight = FontWeight.Bold, size = 14.sp, maxLines = 1)
                c.rating?.let { Spacer(Modifier.width(8.dp)); Pill("★ $it", Amber) }
                Spacer(Modifier.width(8.dp))
                Caption(ago(c.createdAt), maxLines = 1)
            }
            if (showGame && c.gameId > 0) Caption(c.gameName ?: "#${c.gameId}", Modifier.clickable { app.open(Screen.GamePage(c.gameId)) }.pointerHoverIcon(PointerIcon.Hand), color = Cyan, maxLines = 1)
            Spacer(Modifier.height(4.dp))
            Body(c.body, size = 14.sp)
            Spacer(Modifier.height(6.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                val mine = c.userId == app.profile?.id
                Row(Modifier.clip(RoundedCornerShape(8.dp)).clickable(enabled = !mine) {
                    val next = !liked
                    liked = next; likes += if (next) 1 else -1
                    scope.launch { runCatching { app.api.setLike(c.id, next) }.onFailure { liked = !next; likes += if (next) -1 else 1; app.toast = errorText(it) } }
                }.padding(4.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(if (liked) Icons.Filled.Favorite else Icons.Filled.FavoriteBorder, null, tint = if (liked) Pink else Muted, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Caption("$likes")
                }
                if (!mine && app.profile?.id != null) ReportAction(app) { app.api.reportComment(c.id) }
                if (mine) {
                    Spacer(Modifier.width(12.dp))
                    Caption(L.a("comment_delete"), Modifier.clickable {
                        scope.launch { try { app.api.deleteComment(c.id); onChanged() } catch (e: Exception) { app.toast = errorText(e) } }
                    }.pointerHoverIcon(PointerIcon.Hand), color = Red)
                }
            }
        }
    }
}

@Composable
fun GameComments(app: AppState, gameId: Int) {
    var reload by remember { mutableIntStateOf(0) }
    val (list, _, _) = rememberLoad(gameId, reload) { app.api.comments(gameId) }
    val scope = rememberCoroutineScope()
    var text by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    SectionTitle(L.a("comments_title"))
    Row(verticalAlignment = Alignment.CenterVertically) {
        Field(text, { text = it.take(2000) }, L.a("comment_hint"), Modifier.weight(1f), singleLine = false)
        Spacer(Modifier.width(10.dp))
        SvButton(L.a("comment_send"), {
            busy = true
            scope.launch { try { app.api.postComment(gameId, text.trim()); text = ""; reload++ } catch (e: Exception) { app.toast = errorText(e) } finally { busy = false } }
        }, enabled = text.isNotBlank(), busy = busy)
    }
    Spacer(Modifier.height(10.dp))
    when {
        list == null -> {}
        list.isEmpty() -> Caption(L.a("comment_empty"))
        else -> Column(verticalArrangement = Arrangement.spacedBy(6.dp)) { list.forEach { CommentRow(app, it, false) { reload++ } } }
    }
}

@Composable
fun AllCommentsScreen(app: AppState) {
    var reload by remember { mutableIntStateOf(0) }
    val (list, error, retry) = rememberLoad(reload) { app.api.allComments() }
    Column(Modifier.fillMaxSize().padding(horizontal = 24.dp)) {
        Row(Modifier.padding(top = 20.dp, bottom = 12.dp)) { Title(L.a("feed_title").lowercase().replaceFirstChar { it.uppercase() }) }
        when {
            list == null && error != null -> ErrorBox(error, retry)
            list == null -> Loading()
            list.isEmpty() -> Empty(L.a("feed_empty"))
            else -> LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                items(list, key = { it.id }) { CommentRow(app, it, true) { reload++ } }
            }
        }
    }
}

/** Game page: my physical copies and "add to a list". */
@Composable
fun GameExtras(app: AppState, g: Game) {
    val scope = rememberCoroutineScope()
    var reloadCopies by remember { mutableIntStateOf(0) }
    val (copies, _, _) = rememberLoad(g.id, reloadCopies) { app.api.gameCopies(g.id) }
    var edit by remember { mutableStateOf<Copy?>(null) }
    var reloadLists by remember { mutableIntStateOf(0) }
    val (lists, _, _) = rememberLoad(g.id, reloadLists) { app.api.myLists(g.id) }
    var creating by remember { mutableStateOf(false) }
    Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(24.dp)) {
        Column(Modifier.weight(1f)) {
            SectionTitle(L.a("collection_title"))
            copies?.forEach { cp -> CopyRow(app, cp, null) { edit = cp }; Spacer(Modifier.height(6.dp)) }
            SvButton(L.a("collection_add"), {
                edit = Copy(0, g.id, g.platforms.firstOrNull(), null, true, false, false, false, null, null, null, null, null)
            }, kind = BtnKind.Secondary, icon = Icons.Filled.Add)
        }
        Column(Modifier.weight(1f)) {
            SectionTitle(L.a("list_add_to"))
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                lists?.forEach { l ->
                    Chip((if (l.hasGame) "✓ " else "") + l.title, l.hasGame, {
                        scope.launch {
                            try {
                                if (l.hasGame) app.api.removeFromList(l.id, g.id) else app.api.addToList(l.id, g.id)
                                app.toast = L.a(if (l.hasGame) "list_removed" else "list_added")
                                reloadLists++
                            } catch (e: Exception) { app.toast = errorText(e) }
                        }
                    }, accent = Purple)
                }
                Chip("+ " + L.a("list_new"), false, { creating = true }, accent = Purple)
            }
        }
    }
    edit?.let { cp -> CopyDialog(app, cp, g.platforms, { edit = null }) { edit = null; reloadCopies++ } }
    if (creating) NewListDialog(app, g.id, { creating = false }) { creating = false; reloadLists++; app.toast = L.a("list_added") }
}
