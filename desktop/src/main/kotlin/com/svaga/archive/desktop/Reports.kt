package com.svaga.archive.desktop

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch

// The Creator's reports: server, retro bingo balance, catalog cards, story orders.
// The server sends one simple format; this tab draws any report and runs its buttons.

private fun tone(t: String?): Color = when (t) {
    "red" -> Red
    "amber" -> Gold
    "green" -> Green
    else -> Ink
}

@Composable
fun ReportsTab(app: AppState) {
    var id by remember { mutableStateOf("server") }
    var reload by remember { mutableIntStateOf(0) }
    val (list, _, _) = rememberLoad(Unit) { app.api.reports() }
    var query by remember { mutableStateOf("") }
    var submitted by remember { mutableStateOf("") }
    var offset by remember { mutableIntStateOf(0) }
    val (r, error, retry) = rememberLoad(id, reload, submitted, offset) { app.api.report(id, submitted, offset) }
    var ask by remember { mutableStateOf<ReportAction?>(null) }
    var busy by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    fun run(a: ReportAction, values: Map<String, String>) {
        busy = true
        scope.launch {
            try {
                app.api.runReportAction(a, values)
                ask = null
                reload++
            } catch (e: Exception) {
                app.toast = errorText(e)
            } finally {
                busy = false
            }
        }
    }
    fun start(a: ReportAction) = if (a.fields.isEmpty() && a.options.isEmpty() && a.confirm == null) run(a, emptyMap()) else ask = a

    Box(Modifier.fillMaxSize()) {
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(bottom = 32.dp)) {
        Row(Modifier.horizontalScroll(rememberScrollState()), verticalAlignment = Alignment.CenterVertically) {
            list?.forEach { (k, title, icon) -> Chip("$icon $title", id == k, { id = k }); Spacer(Modifier.width(6.dp)) }
            SvButton(L.t("refresh"), { reload++ }, kind = BtnKind.Secondary)
        }
        if (id == "catalog-search") {
            Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Field(query, { query = it.take(120) }, if (L.ru) "Название или #ID" else "Title or #ID", Modifier.weight(1f))
                SvButton(if (L.ru) "Поиск" else "Search", { submitted = query.trim(); offset = 0; reload++ }, enabled = !busy)
                SvButton("←", { offset = (offset - 40).coerceAtLeast(0) }, enabled = !busy && offset > 0 && r != null)
                Caption("${offset / 40 + 1}")
                SvButton("→", { offset += 40 }, enabled = !busy && r?.sections?.firstOrNull()?.rows?.size == 40)
            }
        }
        Spacer(Modifier.height(10.dp))
        when {
            r == null && error != null -> ErrorBox(error, retry)
            r == null -> Loading(Modifier.height(160.dp))
            else -> {
                Card(Modifier.widthIn(max = 760.dp).fillMaxWidth()) {
                    r.summary.forEach { (label, value, t) ->
                        Row(Modifier.fillMaxWidth().padding(vertical = 3.dp)) {
                            Body(label, Modifier.weight(1f), color = Muted, size = 14.sp)
                            Body(value, color = tone(t), size = 14.sp, weight = FontWeight.SemiBold)
                        }
                    }
                }
                if (r.actions.isNotEmpty()) Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    r.actions.forEach { a -> SvButton(a.label, { start(a) }, enabled = !busy) }
                }
                r.sections.forEach { sc ->
                    SectionTitle(sc.title)
                    sc.note?.let { Caption(it, Modifier.widthIn(max = 900.dp).padding(bottom = 6.dp)) }
                    if (sc.actions.isNotEmpty()) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { sc.actions.forEach { a -> SvButton(a.label, { start(a) }, enabled = !busy) } }
                    Column(Modifier.widthIn(max = 1000.dp).fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(Panel)) {
                        if (sc.columns.size > 1) Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp)) {
                            sc.columns.forEachIndexed { i, c -> Caption(c, Modifier.weight(if (i == 0) 2f else 1f), maxLines = 1) }
                            Spacer(Modifier.width(220.dp))
                        }
                        if (sc.rows.isEmpty()) Caption("—", Modifier.padding(12.dp))
                        sc.rows.forEach { row ->
                            Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 7.dp), verticalAlignment = Alignment.CenterVertically) {
                                row.cells.forEachIndexed { i, c ->
                                    Body(c, Modifier.weight(if (i == 0) 2f else 1f), size = 14.sp,
                                        color = if (i == row.cells.lastIndex && row.tone != null) tone(row.tone) else if (i == 0) Ink else Muted,
                                        weight = if (i == 0) FontWeight.SemiBold else FontWeight.Normal)
                                }
                                Row(Modifier.width(220.dp), horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.End)) {
                                    row.actions.forEach { a -> SvButton(a.label, { start(a) }, kind = BtnKind.Secondary, enabled = !busy) }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
    ask?.let { a -> ReportDialog(app, a, busy, { v -> run(a, v) }, { ask = null }) }
    }
}

/** What a report button needs: a confirmation, text fields or one option from a list. */
@Composable
internal fun ReportDialog(app: AppState, a: ReportAction, busy: Boolean, onDone: (Map<String, String>) -> Unit, onClose: () -> Unit) {
    val values = remember(a) { mutableStateMapOf<String, String>().apply { a.fields.forEach { put(it.name, it.value) } } }
    Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.6f)).clickable(enabled = !busy, onClick = onClose), contentAlignment = Alignment.Center) {
        Column(
            Modifier.widthIn(max = 620.dp).fillMaxWidth(0.9f).heightIn(max = 640.dp).clip(RoundedCornerShape(18.dp)).background(Panel)
                .clickable(enabled = false) {}.verticalScroll(rememberScrollState()).padding(20.dp),
        ) {
            Title(a.label, size = 20.sp)
            a.confirm?.let { Spacer(Modifier.height(8.dp)); Body(it, color = Muted) }
            a.fields.forEach { f ->
                Spacer(Modifier.height(10.dp))
                if (a.path == "/v1/admin/story-orders" && f.name == "games") {
                    StoryOrderPicker(values[f.name].orEmpty(), { values[f.name] = it }, { app.api.search(it, null, 0).items }, { app.api.gamesByIds(it) }, busy)
                }
                if (f.name == "platformIds" && a.path.endsWith("/edit")) {
                    CatalogPlatformPicker(values[f.name].orEmpty(), { values[f.name] = it }, { app.api.platforms() }, busy)
                } else {
                    Field(values[f.name].orEmpty(), { if (!busy) values[f.name] = it }, f.label, singleLine = !f.multiline, minLines = if (f.multiline) 8 else 1)
                }
            }
            Spacer(Modifier.height(12.dp))
            if (a.options.isNotEmpty()) {
                a.options.forEach { (label, value) ->
                    Body(label, Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).clickable(enabled = !busy) { onDone(mapOf((a.optionsName ?: "value") to value)) }
                        .pointerHoverIcon(PointerIcon.Hand).padding(10.dp))
                }
                SvButton(L.t("rep_cancel"), onClose, kind = BtnKind.Secondary, enabled = !busy)
            } else {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    SvButton(L.t("done_btn"), { onDone(values.toMap()) }, busy = busy)
                    SvButton(L.t("rep_cancel"), onClose, kind = BtnKind.Secondary, enabled = !busy)
                }
            }
        }
    }
}

@Composable
private fun CatalogPlatformPicker(value: String, change: (String) -> Unit, load: suspend () -> List<Platform>, busy: Boolean) {
    var query by remember { mutableStateOf("") }
    var all by remember { mutableStateOf<List<Platform>>(emptyList()) }
    var attempt by remember { mutableIntStateOf(0) }
    var loading by remember { mutableStateOf(true) }
    var failed by remember { mutableStateOf(false) }
    val ids = value.lines().mapNotNull { it.trim().toIntOrNull() }.distinct()
    LaunchedEffect(attempt) {
        loading = true; failed = false
        try { all = load() } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (e: Exception) { failed = true } finally { loading = false }
    }
    Caption((if (L.ru) "Платформы выхода" else "Release platforms") + " · ${ids.size}/12")
    ids.forEach { id ->
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Body(all.find { it.id == id }?.name ?: "#$id", Modifier.weight(1f), size = 14.sp)
            SvButton("×", { change(ids.filter { it != id }.joinToString("\n")) }, kind = BtnKind.Secondary, enabled = !busy && ids.size > 1)
        }
    }
    Field(query, { query = it }, if (L.ru) "Поиск платформы" else "Find platform")
    if (loading) Caption(if (L.ru) "Загрузка…" else "Loading…")
    if (failed) SvButton(if (L.ru) "Повторить" else "Retry", { attempt++ }, enabled = !busy)
    all.filter { it.id !in ids && (it.name.contains(query, true) || it.short.contains(query, true) || it.id.toString() == query) }.take(12).forEach { p ->
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Body(p.name, Modifier.weight(1f), size = 14.sp)
            SvButton("+", { change((ids + p.id).joinToString("\n")) }, kind = BtnKind.Secondary, enabled = !busy && ids.size < 12)
        }
    }
}

@Composable
private fun StoryOrderPicker(value: String, change: (String) -> Unit, search: suspend (String) -> List<Game>,
    resolve: suspend (List<Int>) -> List<Game>, busy: Boolean) {
    var query by remember { mutableStateOf("") }
    var submitted by remember { mutableStateOf("") }
    var results by remember { mutableStateOf<List<Game>>(emptyList()) }
    var names by remember { mutableStateOf<Map<Int, String>>(emptyMap()) }
    var loading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf(false) }
    val lines = value.lines().map { it.trim() }.filter { it.isNotEmpty() }
    val ids = lines.mapNotNull { if (it.startsWith("#")) it.drop(1).toIntOrNull()?.takeIf { n -> n > 0 } else null }
    val legacy = ids.size != lines.size
    
    LaunchedEffect(submitted) {
        results = emptyList(); error = false
        if (submitted.length >= 2) {
            loading = true
            try { results = search(submitted) }
            catch (e: kotlinx.coroutines.CancellationException) { throw e }
            catch (e: Exception) { error = true }
            finally { loading = false }
        }
    }
    LaunchedEffect(ids) {
        try { names = names + ids.distinct().chunked(50).flatMap { resolve(it) }.associate { it.id to it.name } }
        catch (e: kotlinx.coroutines.CancellationException) { throw e }
        catch (_: Exception) { }
    }
    fun move(i: Int, delta: Int) {
        val next = lines.toMutableList()
        val j = i + delta
        if (j in next.indices) { val x = next[i]; next[i] = next[j]; next[j] = x; change(next.joinToString("\n")) }
    }
    Body("Добавьте минимум две карточки (до 80).", color = Muted)
    if (legacy) {
        Body("Старый формат: измените текст вручную или очистите список.", color = Gold)
        return
    }
    Field(query, { query = it }, "Название игры")
    SvButton("Поиск", { submitted = query.trim() }, enabled = !busy && !loading && query.trim().length >= 2)
    if (loading) Caption("Поиск…")
    if (error) Caption("Не удалось загрузить результаты")
    results.take(50).forEach { g ->
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Body("${g.name} · #${g.id}", Modifier.weight(1f), size = 14.sp)
            SvButton("Добавить", { names = names + (g.id to g.name); change((lines + "#${g.id}").joinToString("\n")) }, enabled = !busy && g.id !in ids && lines.size < 80, kind = BtnKind.Secondary)
        }
    }
    lines.forEachIndexed { i, line ->
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Body("${i + 1}. ${names[ids[i]] ?: line}", Modifier.weight(1f), size = 14.sp)
            SvButton("↑", { move(i, -1) }, enabled = !busy && i > 0, kind = BtnKind.Secondary)
            SvButton("↓", { move(i, 1) }, enabled = !busy && i < lines.lastIndex, kind = BtnKind.Secondary)
            SvButton("×", { change(lines.filterIndexed { j, _ -> i != j }.joinToString("\n")) }, enabled = !busy, kind = BtnKind.Secondary)
        }
    }
}
