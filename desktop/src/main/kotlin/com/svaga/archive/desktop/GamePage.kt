package com.svaga.archive.desktop

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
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
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.json.JSONObject
import java.util.Locale

@Composable
fun GameScreen(app: AppState, id: Int) {
    var game by remember(id) { mutableStateOf(app.games[id]) }
    var error by remember(id) { mutableStateOf<String?>(null) }
    var reload by remember(id) { mutableIntStateOf(0) }
    var summaryRu by remember(id) { mutableStateOf<String?>(null) }
    var similar by remember(id) { mutableStateOf<List<Game>>(emptyList()) }
    LaunchedEffect(id, reload) {
        error = null
        try {
            val g = app.api.game(id)
            app.games[id] = g
            game = g
        } catch (e: Exception) {
            if (game == null) error = errorText(e)
        }
    }
    LaunchedEffect(id, L.lang) {
        summaryRu = if (L.ru) app.api.translation(id, "ru") else null
        similar = app.api.similar(id).also { app.remember(it) }
    }
    val scroll = rememberScrollState()
    var editor by remember(id) { mutableStateOf<ReportAction?>(null) }
    var editorBusy by remember(id) { mutableStateOf(false) }
    val editorScope = rememberCoroutineScope()
    Box(Modifier.fillMaxSize()) {
    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            SvButton(L.t("back"), { app.back() }, kind = BtnKind.Secondary, icon = Icons.AutoMirrored.Filled.ArrowBack)
        }
        val g = game
        when {
            g == null && error != null -> { ErrorBox(error!!, { reload++ }); return@Column }
            g == null -> { Loading(); return@Column }
        }
        g!!
        Column(Modifier.fillMaxSize().verticalScroll(scroll).padding(horizontal = 24.dp).padding(bottom = 32.dp)) {
            Row {
                Cover(g.cover, g.name, Modifier.width(240.dp).aspectRatio(3f / 4f), corner = 18.dp)
                Spacer(Modifier.width(24.dp))
                Column(Modifier.weight(1f)) {
                    SelectionContainer { Title(g.name, size = 30.sp) }
                    Spacer(Modifier.height(6.dp))
                    Caption(listOfNotNull(g.year?.toString(), g.developers.take(2).joinToString(", ").ifBlank { null }).joinToString(" · "))
                    Spacer(Modifier.height(10.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        g.rating?.let { Pill("IGDB ${it}", Amber, filled = true) }
                        app.playtime[id]?.takeIf { it > 0 }?.let { Pill(formatHours(it) + " ч", Cyan) }
                    }
                    Spacer(Modifier.height(16.dp))
                    LibraryControls(app, id)
                    Spacer(Modifier.height(8.dp))
                    ReleaseFollowButton(app,id)
                }
            }
            val text = summaryRu ?: g.summary
            if (!text.isNullOrBlank()) {
                SectionTitle(L.t("about_game"))
                SelectionContainer { Body(text, size = 15.sp) }
            }
            Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(28.dp)) {
                if (g.platforms.isNotEmpty()) InfoBlock(L.t("platforms"), g.platforms.joinToString(", "), Modifier.weight(1f))
                if (g.genres.isNotEmpty()) InfoBlock(L.t("genres"), g.genres.joinToString(", "), Modifier.weight(1f))
                g.releaseDate?.let { InfoBlock(L.t("released"), it.take(10), Modifier.weight(0.6f)) }
            }
            if (g.screenshots.isNotEmpty()) {
                SectionTitle(L.t("screens"))
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    g.screenshots.take(12).forEach { u ->
                        Box(Modifier.width(360.dp).aspectRatio(16f / 9f).clip(RoundedCornerShape(12.dp)).background(Panel2)) {
                            NetImage(u, Modifier.fillMaxSize(), ContentScale.Crop)
                        }
                    }
                }
            }
            SeriesBlock(app, id)
            GameExtras(app, g)
            if (similar.isNotEmpty()) {
                SectionTitle(L.t("similar"))
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    similar.take(16).forEach { s -> GameTile(s, app.library[s.id], { app.open(Screen.GamePage(s.id)) }, Modifier.width(150.dp)) }
                }
            }
            GameComments(app, id)
            if (app.isCreator && g.id >= 900000000) {
                SvButton(if (L.ru) "Редактировать карточку" else "Edit catalog card", {
                    editorBusy = true
                    editorScope.launch {
                        try { editor = app.api.cardEditor(id) }
                        catch (e: CancellationException) { throw e }
                        catch (e: Exception) { app.toast = errorText(e) }
                        finally { editorBusy = false }
                    }
                }, kind = BtnKind.Secondary, enabled = !editorBusy)
            }
            DeleteGameButton(app, id)
        }
    }
    editor?.let { action -> ReportDialog(app, action, editorBusy, { values ->
        editorBusy = true
        editorScope.launch {
            try { app.api.runReportAction(action, values); editor = null; summaryRu = null; reload++ }
            catch (e: CancellationException) { throw e }
            catch (e: Exception) { app.toast = errorText(e) }
            finally { editorBusy = false }
        }
    }, { editor = null }) }
    }
}

@Composable
private fun InfoBlock(title: String, value: String, modifier: Modifier) {
    Column(modifier) {
        SectionTitle(title)
        Body(value, size = 14.sp)
    }
}

fun formatHours(seconds: Long): String {
    val h = seconds / 3600.0
    return if (h >= 10 || h == Math.floor(h)) String.format(Locale.US, "%.0f", h) else String.format(Locale.US, "%.1f", h)
}

/** Status, rating, favorite, hours and the note: every change goes straight to the server. */
@Composable
private fun LibraryControls(app: AppState, id: Int) {
    val scope = rememberCoroutineScope()
    val item = app.library[id]
    var busy by remember { mutableStateOf(false) }
    var showPlans by remember(id) { mutableStateOf(false) }
    fun send(f: JSONObject) {
        busy = true
        scope.launch { app.update(id, f); busy = false }
    }
    Caption(statusName(item?.status).takeIf { item?.status != null } ?: L.t("add_to_library"), color = if (item?.status != null) statusColor(item.status) else Muted)
    Spacer(Modifier.height(8.dp))
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        STATUSES.forEach { s ->
            Chip(statusName(s), item?.status == s, { if (!busy) send(JSONObject().put("status", if (item?.status == s) JSONObject.NULL else s)) }, accent = statusColor(s))
        }
    }
    Spacer(Modifier.height(16.dp))
    if (item?.status == "completed") {
        Caption(if(L.ru) "Платформы прохождения" else "Completed on")
        val options = (app.games[id]?.platforms.orEmpty() + item.completedOn).distinct().filter { it.isNotBlank() && it.length <= 80 }
        Row(Modifier.horizontalScroll(rememberScrollState()),horizontalArrangement=Arrangement.spacedBy(6.dp)) {
            options.forEach { p ->
                Chip(p,p in item.completedOn,{
                    if(!busy) {
                        val next=if(p in item.completedOn)item.completedOn-p else item.completedOn+p
                        if(next.size<=12)send(JSONObject().put("completedOn",org.json.JSONArray(next)))
                    }
                })
            }
        }
        if(item.completedOn.isNotEmpty()) SvButton(if(L.ru)"Очистить платформы" else "Clear platforms",{
            if(!busy)send(JSONObject().put("completedOn",org.json.JSONArray()))
        },kind=BtnKind.Secondary,enabled=!busy)
        if(item.completedOn.isNotEmpty()) {
            Caption(if(L.ru) "Будете проходить игру снова или на других платформах?" else "Play again or on another platform?")
            Row(horizontalArrangement=Arrangement.spacedBy(6.dp)) {
                Chip(if(L.ru)"Да" else "Yes",showPlans||item.plannedOn.isNotEmpty(),{ showPlans=true })
                Chip(if(L.ru)"Нет" else "No",!showPlans&&item.plannedOn.isEmpty(),{
                    if(!busy){showPlans=false;if(item.plannedOn.isNotEmpty())send(JSONObject().put("plannedOn",org.json.JSONArray()))}
                })
            }
            if(showPlans||item.plannedOn.isNotEmpty()) {
                Caption(if(L.ru) "Буду играть на" else "Plan to play on")
                Row(Modifier.horizontalScroll(rememberScrollState()),horizontalArrangement=Arrangement.spacedBy(6.dp)) {
                    (options+item.plannedOn).distinct().forEach { p ->
                        Chip(p+(if(p in item.completedOn) (if(L.ru)" · повторно" else " · replay") else ""),p in item.plannedOn,{
                            val next=if(p in item.plannedOn)item.plannedOn-p else item.plannedOn+p
                            if(!busy&&next.size<=12)send(JSONObject().put("plannedOn",org.json.JSONArray(next)))
                        })
                    }
                }
                item.plannedOn.forEach { p ->
                    val done=(item.completedOn+p).distinct()
                    Row(verticalAlignment=Alignment.CenterVertically) {
                        Text(p,Modifier.weight(1f))
                        SvButton(if(L.ru)"Пройдено" else "Completed",{
                            if(!busy&&done.size<=12)send(JSONObject().put("completedOn",org.json.JSONArray(done)).put("plannedOn",org.json.JSONArray(item.plannedOn-p)))
                        },kind=BtnKind.Secondary,enabled=!busy&&done.size<=12)
                    }
                }
            }
        }
        Spacer(Modifier.height(8.dp))
    }
    Caption(L.t("my_rating"))
    Spacer(Modifier.height(6.dp))
    Row(verticalAlignment = Alignment.CenterVertically) {
        (1..10).forEach { r ->
            val on = (item?.rating ?: 0) >= r
            Box(
                Modifier.padding(end = 4.dp).size(32.dp).clip(CircleShape)
                    .background(if (on) Amber.copy(alpha = 0.22f) else Panel2)
                    .border(1.dp, if (on) Amber else Stroke, CircleShape)
                    .clickable { if (!busy) send(JSONObject().put("rating", if (item?.rating == r) JSONObject.NULL else r)) }
                    .pointerHoverIcon(PointerIcon.Hand),
                contentAlignment = Alignment.Center,
            ) { Text("$r", color = if (on) Amber else Muted, fontWeight = FontWeight.Bold, fontSize = 13.sp) }
        }
        Spacer(Modifier.width(10.dp))
        val fav = item?.favorite == true
        SvButton(L.t("favorite"), { if (!busy) send(JSONObject().put("favorite", !fav)) }, kind = BtnKind.Secondary,
            icon = if (fav) Icons.Filled.Favorite else Icons.Filled.FavoriteBorder, accent = Pink)
    }
    Spacer(Modifier.height(16.dp))
    // hours and note are saved with their own buttons
    var hours by remember(id, app.playtime[id]) { mutableStateOf(app.playtime[id]?.takeIf { it > 0 }?.let { formatHours(it) } ?: "") }
    var note by remember(id, item?.note) { mutableStateOf(item?.note ?: "") }
    var saved by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(saved) { if (saved != null) { delay(2000); saved = null } }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Field(hours, { v -> hours = v.filter { it.isDigit() || it == '.' || it == ',' }.take(7) }, L.t("hours"), Modifier.width(160.dp))
        Spacer(Modifier.width(8.dp))
        SvButton(L.t("hours_save"), {
            val h = hours.replace(',', '.').toDoubleOrNull()
            if (h != null && h >= 0) scope.launch { if (app.setHours(id, h)) saved = "hours" }
        }, kind = BtnKind.Secondary)
        if (saved == "hours") { Spacer(Modifier.width(8.dp)); Caption(L.t("saved"), color = Green) }
    }
    Spacer(Modifier.height(10.dp))
    Field(note, { note = it.take(2000) }, L.t("note"), singleLine = false, minLines = 2)
    Spacer(Modifier.height(8.dp))
    Row(verticalAlignment = Alignment.CenterVertically) {
        SvButton(L.t("note_save"), {
            scope.launch { if (app.update(id, JSONObject().put("note", note.ifBlank { null } ?: JSONObject.NULL))) saved = "note" }
        }, kind = BtnKind.Secondary, enabled = note != (item?.note ?: ""))
        if (saved == "note") { Spacer(Modifier.width(8.dp)); Caption(L.t("saved"), color = Green) }
        Spacer(Modifier.weight(1f))
        if (item != null) SvButton(L.t("remove"), { scope.launch { app.remove(id) } }, kind = BtnKind.Danger, icon = Icons.Filled.Delete)
    }
}
