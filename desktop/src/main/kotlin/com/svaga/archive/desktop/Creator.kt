package com.svaga.archive.desktop

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items as gridItems
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.TextButton
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.awt.FileDialog
import java.awt.Frame
import java.awt.image.BufferedImage
import java.io.ByteArrayOutputStream
import java.io.File
import javax.imageio.ImageIO

// ======================= profile look: frames, backgrounds, badges =======================

private val BADGE_EMOJI = mapOf(
    "og" to "🕹️", "fox" to "🦊", "collector" to "📦", "finisher" to "🏁", "brain" to "🧠", "flame" to "🔥", "curator" to "📝", "star" to "⭐",
    "bingo" to "🎱", "spark" to "⚡", "comet" to "☄️", "crown" to "👑", "trophy" to "🏆", "creator" to "🛠️", "friendly" to "🤝", "party" to "🎉",
)

private fun cosName(tab: Int, c: CosItem): String {
    c.name?.let { return it }
    val key = when (tab) { 0 -> "frame_${c.code}"; 1 -> "bg_${c.code}"; else -> "badge_${c.code}" }
    return if (L.has(key)) L.a(key) else c.code
}

private fun unlockHint(c: CosItem): String {
    val map = mapOf(
        "level" to "unlock_level", "library" to "unlock_library", "completed" to "unlock_completed", "achievements" to "unlock_achievements",
        "streak" to "unlock_streak", "bingoFull" to "unlock_bingo_full", "bingoLines" to "unlock_bingo_line", "quiz" to "unlock_quiz",
        "shelf" to "unlock_shelf", "creator" to "unlock_creator", "seasonLevel" to "unlock_season", "lists" to "unlock_lists", "early" to "unlock_early",
        "inviteLinks" to "unlock_invite_links", "activeDays" to "unlock_active_days", "monthDays" to "unlock_month_days", "invites" to "unlock_invites",
    )
    val key = map[c.kind] ?: return c.hint ?: ""
    return if (L.a(key).contains("%")) L.a(key, c.goal) else L.a(key)
}

@Composable
fun FlairScreen(app: AppState) {
    var reload by remember { mutableIntStateOf(0) }
    val (cos, error, retry) = rememberLoad(reload, L.lang) { app.api.cosmetics() }
    var tab by remember { mutableIntStateOf(0) }
    val scope = rememberCoroutineScope()
    Column(Modifier.fillMaxSize().padding(horizontal = 24.dp)) {
        Row(Modifier.padding(top = 20.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            Title(L.a("flair_title"))
            Spacer(Modifier.width(16.dp))
            listOf("flair_frames", "flair_backgrounds", "flair_badges").forEachIndexed { i, k -> Chip(L.a(k), tab == i, { tab = i }); Spacer(Modifier.width(6.dp)) }
        }
        Caption(L.a("flair_subtitle"), Modifier.padding(bottom = 12.dp))
        AvatarTools(app)
        Spacer(Modifier.height(14.dp))
        when {
            cos == null && error != null -> ErrorBox(error, retry)
            cos == null -> Loading()
            else -> {
                val items = when (tab) { 0 -> cos.frames; 1 -> cos.backgrounds; else -> cos.badges }
                val current = when (tab) { 0 -> cos.frame; 1 -> cos.background; else -> cos.badge }
                LazyVerticalGrid(GridCells.Adaptive(190.dp), Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 24.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    gridItems(items, key = { "$tab-" + it.code }) { c ->
                        val sel = c.code == current
                        Column(
                            Modifier.clip(RoundedCornerShape(16.dp)).background(if (sel) Cyan.copy(alpha = 0.12f) else Panel)
                                .border(if (sel) 2.dp else 1.dp, if (sel) Cyan else Stroke, RoundedCornerShape(16.dp))
                                .alpha(if (c.unlocked) 1f else 0.55f)
                                .clickable(enabled = c.unlocked && !sel) {
                                    scope.launch {
                                        try {
                                            when (tab) { 0 -> app.api.setCosmetics(frame = c.code); 1 -> app.api.setCosmetics(background = c.code); else -> app.api.setCosmetics(badge = c.code) }
                                            app.toast = L.a("flair_saved")
                                            reload++
                                        } catch (e: Exception) { app.toast = errorText(e) }
                                    }
                                }.pointerHoverIcon(if (c.unlocked) PointerIcon.Hand else PointerIcon.Default).padding(14.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            Box(
                                Modifier.size(64.dp).clip(CircleShape)
                                    .background(Brush.linearGradient(if (tab == 1) listOf(Purple, Cyan) else listOf(Panel2, Panel2)))
                                    .border(if (tab == 0 && c.code != "none") 4.dp else 0.dp, Brush.sweepGradient(listOf(Cyan, Purple, Pink, Cyan)), CircleShape),
                                contentAlignment = Alignment.Center,
                            ) {
                                when {
                                    !c.unlocked -> Icon(Icons.Filled.Lock, null, tint = Faint)
                                    tab == 2 -> Text(c.emoji ?: BADGE_EMOJI[c.code] ?: "🏅", fontSize = 28.sp)
                                    else -> app.profile?.let { p -> Avatar(p.id, p.avatarVersion, p.displayName.ifBlank { p.email }, 50.dp) }
                                }
                            }
                            Spacer(Modifier.height(8.dp))
                            Body(cosName(tab, c), weight = FontWeight.SemiBold, size = 14.sp, maxLines = 1)
                            if (!c.unlocked) {
                                Caption(unlockHint(c), maxLines = 2)
                                if (c.goal > 0) { Spacer(Modifier.height(4.dp)); ProgressLine(c.progress / c.goal.toFloat(), Cyan) }
                            }
                        }
                    }
                }
            }
        }
    }
}

/** Avatar: pick a picture on the PC (cropped to a square, 512 px JPEG) or remove it; and the nickname. */
@Composable
private fun AvatarTools(app: AppState) {
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    var nick by remember(app.profile?.displayName) { mutableStateOf(app.profile?.displayName ?: "") }
    Card(Modifier.fillMaxWidth(), padding = 14.dp) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            app.profile?.let { Avatar(it.id, it.avatarVersion, it.displayName.ifBlank { it.email }, 64.dp) }
            Spacer(Modifier.width(14.dp))
            SvButton(L.a("avatar_change").lowercase().replaceFirstChar { it.uppercase() }, {
                val file = pickImage() ?: return@SvButton
                busy = true
                scope.launch {
                    try {
                        val jpeg = withContext(Dispatchers.IO) { squareJpeg(file) }
                        app.api.uploadAvatar(jpeg)
                        app.refreshAll()
                    } catch (e: Exception) { app.toast = errorText(e) } finally { busy = false }
                }
            }, busy = busy)
            Spacer(Modifier.width(8.dp))
            if ((app.profile?.avatarVersion ?: 0) > 0) SvButton(L.a("avatar_remove").lowercase().replaceFirstChar { it.uppercase() }, {
                scope.launch { try { app.api.deleteAvatar(); app.refreshAll() } catch (e: Exception) { app.toast = errorText(e) } }
            }, kind = BtnKind.Danger)
            Spacer(Modifier.width(20.dp))
            Field(nick, { nick = it.take(40) }, L.a("profile_nick"), Modifier.width(260.dp))
            Spacer(Modifier.width(8.dp))
            SvButton(if (L.ru) "Сохранить" else "Save", {
                scope.launch { try { app.api.rename(nick.trim()); app.refreshAll(); app.toast = L.t("saved") } catch (e: Exception) { app.toast = errorText(e) } }
            }, kind = BtnKind.Secondary, enabled = nick.isNotBlank() && nick.trim() != app.profile?.displayName)
        }
    }
}

private fun pickImage(): File? {
    val d = FileDialog(null as Frame?, "Svaga Archive", FileDialog.LOAD)
    d.setFilenameFilter { _, name -> name.lowercase().let { it.endsWith(".jpg") || it.endsWith(".jpeg") || it.endsWith(".png") || it.endsWith(".bmp") || it.endsWith(".gif") } }
    d.file = "*.jpg;*.jpeg;*.png;*.bmp;*.gif"
    d.isVisible = true
    return d.files.firstOrNull()
}

private fun squareJpeg(f: File): ByteArray {
    val src = ImageIO.read(f) ?: throw ApiException("bad_image", 0)
    val side = minOf(src.width, src.height)
    val crop = src.getSubimage((src.width - side) / 2, (src.height - side) / 2, side, side)
    val size = minOf(512, side)
    val out = BufferedImage(size, size, BufferedImage.TYPE_INT_RGB)
    val g = out.createGraphics()
    g.setRenderingHint(java.awt.RenderingHints.KEY_INTERPOLATION, java.awt.RenderingHints.VALUE_INTERPOLATION_BICUBIC)
    g.drawImage(crop, 0, 0, size, size, java.awt.Color.WHITE, null)
    g.dispose()
    return ByteArrayOutputStream().use { ImageIO.write(out, "jpg", it); it.toByteArray() }
}

// ======================= Creator and moderators =======================

@Composable
fun CreatorScreen(app: AppState) {
    var tab by remember { mutableStateOf("mod") }
    val tabs = buildList {
        add("mod" to L.a("mod_title"))
        add("dups" to L.t("cr_dups"))
        add("hidden" to L.t("cr_hidden"))
        if (app.isCreator) add("reports" to L.t("reports"))
        if (app.isCreator) add("users" to L.t("cr_users"))
    }
    Column(Modifier.fillMaxSize().padding(horizontal = 24.dp)) {
        Row(Modifier.padding(top = 20.dp, bottom = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Title(if (app.isCreator) L.a("admin_title").lowercase().replaceFirstChar { it.uppercase() } else L.a("mod_title"))
            Spacer(Modifier.width(16.dp))
            tabs.forEach { (k, n) -> Chip(n, tab == k, { tab = k }, accent = Gold); Spacer(Modifier.width(6.dp)) }
        }
        when (tab) {
            "mod" -> ModQueueTab(app)
            "dups" -> DupsTab(app)
            "hidden" -> HiddenTab(app)
            "reports" -> ReportsTab(app)
            else -> UsersTab(app)
        }
    }
}

@Composable
private fun ModQueueTab(app: AppState) {
    var reload by remember { mutableIntStateOf(0) }
    val (q, error, retry) = rememberLoad(reload) { app.api.modQueue() }
    val scope = rememberCoroutineScope()
    when {
        q == null && error != null -> ErrorBox(error, retry)
        q == null -> Loading()
        else -> LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (q.second > 0) item { Caption(L.a("mod_games", q.second), color = Amber) }
            if (q.first.isEmpty()) item { Empty(L.a("mod_empty_hint")) }
            items(q.first, key = { it.kind + it.id }) { m ->
                Card(Modifier.fillMaxWidth(), padding = 14.dp) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Pill(if (L.has("mod_kind_${m.kind}")) L.a("mod_kind_${m.kind}") else m.kind, Amber)
                        Spacer(Modifier.width(8.dp))
                        if (m.reports > 0) Pill(L.a("mod_reports", m.reports), Red)
                        Spacer(Modifier.width(8.dp))
                        Caption(m.authorName + " · " + ago(m.createdAt), Modifier.clickable { app.open(Screen.User(m.authorId)) }.pointerHoverIcon(PointerIcon.Hand))
                    }
                    Spacer(Modifier.height(6.dp))
                    Body(m.body, size = 14.sp)
                    if (m.reasons.isNotEmpty()) Caption(L.a("mod_reasons") + " " + m.reasons.joinToString(", "))
                    Spacer(Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        SvButton(L.a(if (m.kind == "translation") "mod_ok" else "mod_keep"), {
                            scope.launch { try { app.api.modAction(m.kind, m.id, false); reload++ } catch (e: Exception) { app.toast = errorText(e) } }
                        }, kind = BtnKind.Secondary)
                        SvButton(L.a(if (m.kind == "message") "mod_hide" else "mod_delete"), {
                            scope.launch { try { app.api.modAction(m.kind, m.id, true); reload++ } catch (e: Exception) { app.toast = errorText(e) } }
                        }, kind = BtnKind.Danger)
                        m.gameId?.let { gid -> SvButton(L.a("mod_open_game"), { app.open(Screen.GamePage(gid)) }, kind = BtnKind.Secondary) }
                    }
                }
            }
        }
    }
}

@Composable
private fun DupsTab(app: AppState) {
    var merge by remember { mutableStateOf<Pair<Int, Int>?>(null) }
    var reload by remember { mutableIntStateOf(0) }
    val (q, error, retry) = rememberLoad(reload) { app.api.userGamesQueue() }
    val scope = rememberCoroutineScope()
    fun act(block: suspend () -> Unit) = scope.launch { try { block(); reload++ } catch (e: Exception) { app.toast = errorText(e) } }
    when {
        q == null && error != null -> ErrorBox(error, retry)
        q == null -> Loading()
        q.isEmpty() -> Empty(L.t("cr_dups_empty"))
        else -> LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(q, key = { it.game.id }) { e ->
                Card(Modifier.fillMaxWidth(), padding = 14.dp, border = if (e.suspect) Amber else null) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Cover(e.game.cover, e.game.name, Modifier.size(48.dp, 64.dp), corner = 8.dp)
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Body(e.game.name, weight = FontWeight.Bold, maxLines = 1)
                            Caption(listOfNotNull(e.game.year?.toString(), e.game.platforms.joinToString(", ").ifBlank { null }, e.addedBy?.let { "+ $it" }).joinToString(" · "), maxLines = 1)
                            Caption(L.t("cr_in_libraries", e.inLibraries))
                        }
                        SvButton(L.t("cr_keep"), { act { app.api.keepUserGame(e.game.id) } }, kind = BtnKind.Secondary)
                        Spacer(Modifier.width(8.dp))
                        SvButton(L.t("cr_reject"), { act { app.api.deleteGame(e.game.id) } }, kind = BtnKind.Danger)
                    }
                    e.duplicates.forEach { d ->
                        Row(Modifier.fillMaxWidth().padding(top = 6.dp).clip(RoundedCornerShape(10.dp)).background(Panel2).padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Body(d.name + (d.year?.let { " ($it)" } ?: ""), size = 14.sp, maxLines = 1)
                                Caption((d.platforms + d.why).joinToString(" · "), maxLines = 1)
                            }
                            SvButton(L.t("cr_merge"), { merge = e.game.id to d.id }, accent = Amber)
                        }
                    }
                }
            }
        }
    }
    merge?.let { (from, into) ->
        var preview by remember(from, into) { mutableStateOf<Pair<Boolean, String>?>(null) }
        var failed by remember(from, into) { mutableStateOf<String?>(null) }
        LaunchedEffect(from, into) {
            try { preview = app.api.previewUserGameMerge(from, into) }
            catch (e: kotlinx.coroutines.CancellationException) { throw e }
            catch (e: Exception) { failed = errorText(e) }
        }
        AlertDialog(onDismissRequest = { merge = null },
            title = { Text(L.t("cr_merge")) },
            text = { Text(preview?.second ?: failed ?: if (L.ru) "Проверка…" else "Checking…") },
            confirmButton = { TextButton({ act { app.api.mergeUserGame(from, into) }; merge = null }, enabled = preview?.first == true) { Text(L.t("cr_merge")) } },
            dismissButton = { TextButton({ merge = null }) { Text(L.t("rep_cancel")) } })
    }
}

@Composable
private fun HiddenTab(app: AppState) {
    var reload by remember { mutableIntStateOf(0) }
    val (list, error, retry) = rememberLoad(reload) { app.api.hiddenGames() }
    val scope = rememberCoroutineScope()
    when {
        list == null && error != null -> ErrorBox(error, retry)
        list == null -> Loading()
        list.isEmpty() -> Empty(L.t("cr_hidden_empty"))
        else -> LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            items(list, key = { it.id }) { h ->
                Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(Panel).padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Body(h.name ?: "#${h.id}", weight = FontWeight.Bold, maxLines = 1)
                        Caption(listOfNotNull(h.reason, h.by, mskDate(h.at)).joinToString(" · "), maxLines = 1)
                    }
                    SvButton(L.t("cr_restore"), {
                        scope.launch { try { app.api.restoreGame(h.id); reload++ } catch (e: Exception) { app.toast = errorText(e) } }
                    }, kind = BtnKind.Secondary)
                }
            }
        }
    }
}

@Composable
private fun UsersTab(app: AppState) {
    var q by remember { mutableStateOf("") }
    var reload by remember { mutableIntStateOf(0) }
    var list by remember { mutableStateOf<List<AdminUser>?>(null) }
    LaunchedEffect(q, reload) {
        delay(300)
        list = runCatching { app.api.adminUsers(q.trim()) }.getOrElse { app.toast = errorText(it); emptyList() }
    }
    val scope = rememberCoroutineScope()
    fun act(block: suspend () -> Unit) = scope.launch { try { block(); reload++ } catch (e: Exception) { app.toast = errorText(e) } }
    Field(q, { q = it.take(60) }, L.a("admin_search"), Modifier.width(420.dp), leading = Icons.Filled.Search)
    Spacer(Modifier.height(10.dp))
    val l = list
    if (l == null) Loading() else LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        items(l, key = { it.id }) { u ->
            Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(Panel).padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                Avatar(u.id, u.avatarVersion, u.name, 38.dp)
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f).clickable { app.open(Screen.User(u.id)) }.pointerHoverIcon(PointerIcon.Hand)) {
                    Body(u.name, weight = FontWeight.Bold, maxLines = 1)
                    Caption(u.email + if (u.banned) " · " + L.a("admin_banned") + (u.banReason?.let { ": $it" } ?: "") else "", color = if (u.banned) Red else Muted, maxLines = 1)
                }
                if (u.role != "creator") {
                    SvButton(L.a(if (u.role == "moderator") "admin_unmod" else "admin_mod"), { act { app.api.setModerator(u.id, u.role != "moderator") } }, kind = BtnKind.Secondary)
                    Spacer(Modifier.width(8.dp))
                    if (u.banned) SvButton(L.a("admin_unban"), { act { app.api.unban(u.id) } }, kind = BtnKind.Secondary)
                    else SvButton(L.a("admin_ban"), { act { app.api.ban(u.id, "") } }, kind = BtnKind.Danger)
                }
            }
        }
    }
}

/** Game page: the Creator or a moderator removes the game from the app (it can be restored from "Hidden games"). */
@Composable
fun DeleteGameButton(app: AppState, gameId: Int) {
    if (!app.isStaff) return
    val scope = rememberCoroutineScope()
    var confirm by remember { mutableStateOf(false) }
    Spacer(Modifier.height(16.dp))
    if (!confirm) SvButton(L.t("cr_delete_game"), { confirm = true }, kind = BtnKind.Danger, icon = Icons.Filled.Delete)
    else Row(verticalAlignment = Alignment.CenterVertically) {
        Body(L.t("cr_delete_game_q"), color = Red, size = 14.sp)
        Spacer(Modifier.width(10.dp))
        SvButton(L.t("cr_delete_game"), {
            scope.launch { try { app.api.deleteGame(gameId); app.toast = L.t("cr_deleted"); app.back() } catch (e: Exception) { app.toast = errorText(e) } }
        }, kind = BtnKind.Danger)
        Spacer(Modifier.width(8.dp))
        SvButton(if (L.ru) "Отмена" else "Cancel", { confirm = false }, kind = BtnKind.Secondary)
    }
}
