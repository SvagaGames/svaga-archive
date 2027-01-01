package com.svaga.archive

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

// =====================================================================
// The Creator's reports (server, retro bingo balance, catalog cards, story orders).
// The server sends one simple format; this screen draws any report and runs its buttons.
// =====================================================================

private fun toneColor(t: String?): Color = when (t) {
    "red" -> Red
    "amber" -> Amber
    "green" -> Green
    else -> Ink
}

@Composable
fun ReportsScreen(vm: AppViewModel, nav: Nav) {
    var items by remember { mutableStateOf<List<ReportItem>?>(null) }
    var err by remember { mutableStateOf<Int?>(null) }
    LaunchedEffect(Unit) {
        try { items = vm.api.reports() } catch (e: CancellationException) { throw e } catch (e: Exception) { err = vm.errorRes(e) }
    }
    Column(Modifier.fillMaxSize().background(Bg)) {
        TopBar(stringResource(R.string.reports_title), nav::back, subtitle = stringResource(R.string.reports_subtitle))
        val list = items
        when {
            list == null && err != null -> ErrorState(stringResource(err!!), {})
            list == null -> LoadingBox()
            else -> LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                items(list, key = { it.id }) { r ->
                    SvCard(Modifier.fillMaxWidth().clickable { nav.go(Routes.report(r.id)) }) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(r.icon, fontSize = 24.sp)
                            Spacer(Modifier.width(12.dp))
                            Body(r.title, size = 16.sp, weight = FontWeight.SemiBold)
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun ReportScreen(vm: AppViewModel, nav: Nav, id: String) {
    var report by remember { mutableStateOf<Report?>(null) }
    var err by remember { mutableStateOf<Int?>(null) }
    var busy by remember { mutableStateOf(false) }
    var pending by remember { mutableStateOf<ReportAction?>(null) }
    var query by remember(id) { mutableStateOf("") }
    var submitted by remember(id) { mutableStateOf("") }
    var offset by remember(id) { mutableIntStateOf(0) }
    var loadJob by remember(id) { mutableStateOf<kotlinx.coroutines.Job?>(null) }
    val scope = rememberCoroutineScope()
    val load: () -> Unit = {
        loadJob?.cancel()
        report = null; err = null
        loadJob = scope.launch {
            try { report = vm.api.report(id, submitted, offset) } catch (e: CancellationException) { throw e } catch (e: Exception) { err = vm.errorRes(e) }
        }
    }
    LaunchedEffect(id, submitted, offset) { load() }
    val run: (ReportAction, Map<String, String>) -> Unit = { a, values ->
        busy = true
        vm.viewModelScope.launch {
            try {
                vm.api.runReportAction(a, values)
                pending = null
                load()
            } catch (e: CancellationException) { throw e } catch (e: Exception) { vm.handle(e); vm.showNotice(vm.errorRes(e)) } finally { busy = false }
        }
    }
    val start: (ReportAction) -> Unit = { a ->
        if (a.fields.isEmpty() && a.options.isEmpty() && a.confirm == null) run(a, emptyMap()) else pending = a
    }
    Column(Modifier.fillMaxSize().background(Bg)) {
        TopBar(report?.title ?: stringResource(R.string.reports_title), nav::back) {
            TextButton(load, enabled = !busy) { Text(stringResource(R.string.reports_refresh), color = Cyan, fontSize = 14.sp) }
        }
        if (id == "catalog-search") {
            Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
                SvField(query, { query = it.take(120) }, stringResource(R.string.catalog_editor_search_hint))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    TextButton({ if (submitted == query.trim() && offset == 0) load() else { submitted = query.trim(); offset = 0 } }, enabled = !busy) { Text(stringResource(R.string.catalog_editor_search)) }
                    TextButton({ offset = (offset - 40).coerceAtLeast(0) }, enabled = !busy && offset > 0 && report != null) { Text("←") }
                    Text("${offset / 40 + 1}", color = Ink)
                    TextButton({ offset += 40 }, enabled = !busy && report?.sections?.firstOrNull()?.rows?.size == 40) { Text("→") }
                }
            }
        }
        val r = report
        if (r == null) {
            if (err != null) ErrorState(stringResource(err!!), load) else LoadingBox()
            return@Column
        }
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(bottom = 32.dp)) {
            if (r.summary.isNotEmpty()) {
                SvCard(Modifier.fillMaxWidth().padding(16.dp)) {
                    r.summary.forEach { l ->
                        Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                            Body(l.label, Modifier.weight(1f), color = Muted, size = 14.sp)
                            Text(l.value, color = toneColor(l.tone), fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
            }
            if (r.actions.isNotEmpty()) {
                ChipRow { r.actions.forEach { a -> SvChip(a.label, false, { if (!busy) start(a) }, accent = Amber) } }
            }
            r.sections.forEach { sct ->
                SectionHeader(sct.title, Modifier.padding(top = 10.dp), count = sct.rows.size.takeIf { it > 0 })
                sct.note?.let { Caption(it, Modifier.padding(horizontal = 20.dp, vertical = 2.dp), maxLines = 8) }
                if (sct.actions.isNotEmpty()) ChipRow { sct.actions.forEach { a -> SvChip(a.label, false, { if (!busy) start(a) }, accent = Amber) } }
                Column(Modifier.padding(horizontal = 16.dp, vertical = 6.dp).clip(CardShape).background(Panel)) {
                    if (sct.columns.size > 1) {
                        Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp)) {
                            sct.columns.forEachIndexed { i, c ->
                                Text(c, color = Muted, fontSize = 12.sp, fontWeight = FontWeight.Bold, maxLines = 1,
                                    modifier = Modifier.weight(if (i == 0) 2f else 1f))
                            }
                        }
                    }
                    sct.rows.forEachIndexed { idx, row ->
                        if (idx > 0) Divider1()
                        Column(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                row.cells.forEachIndexed { i, c ->
                                    Text(c, color = if (i == row.cells.lastIndex && row.tone != null) toneColor(row.tone) else if (i == 0) Ink else Muted,
                                        fontSize = 14.sp, fontWeight = if (i == 0) FontWeight.SemiBold else FontWeight.Normal,
                                        modifier = Modifier.weight(if (i == 0) 2f else 1f))
                                }
                            }
                            if (row.actions.isNotEmpty()) {
                                Row(Modifier.horizontalScroll(rememberScrollState()).padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    row.actions.forEach { a -> SvChip(a.label, false, { if (!busy) start(a) }, accent = Cyan) }
                                }
                            }
                        }
                    }
                    if (sct.rows.isEmpty()) Caption(stringResource(R.string.reports_empty), Modifier.padding(12.dp))
                }
            }
        }
    }
    pending?.let { a -> ReportActionDialog(vm, a, { values -> run(a, values) }, { pending = null }, busy) }
}

/** Asks what a button needs: a confirmation, text fields or one option from a list. */
@Composable
internal fun ReportActionDialog(vm: AppViewModel, a: ReportAction, onDone: (Map<String, String>) -> Unit, onDismiss: () -> Unit, busy: Boolean = false) {
    val values = remember(a) { mutableStateMapOf<String, String>().apply { a.fields.forEach { put(it.name, it.value) } } }
    if (a.options.isNotEmpty()) {
        AlertDialog(
            onDismissRequest = { if (!busy) onDismiss() }, containerColor = Panel,
            title = { Text(a.label, color = Ink) },
            text = {
                Column(Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState())) {
                    a.options.forEach { o ->
                        Text(o.label, color = Ink, fontSize = 15.sp,
                            modifier = Modifier.fillMaxWidth().clickable(enabled = !busy) { onDone(mapOf((a.optionsName ?: "value") to o.value)) }.padding(vertical = 10.dp))
                    }
                }
            },
            confirmButton = {},
            dismissButton = { TextButton(onDismiss, enabled = !busy) { Text(stringResource(R.string.cancel), color = Muted) } },
        )
        return
    }
    AlertDialog(
        onDismissRequest = { if (!busy) onDismiss() }, containerColor = Panel,
        title = { Text(a.label, color = Ink) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                a.confirm?.let { Body(it, color = Muted, size = 14.sp) }
                a.fields.forEach { f ->
                    Spacer(Modifier.height(8.dp))
                    if (a.path == "/v1/admin/story-orders" && f.name == "games") {
                        StoryOrderPicker(values[f.name].orEmpty(), { values[f.name] = it }, { vm.api.search(it) }, { vm.api.gamesByIds(it) })
                    }
                    if (f.name == "platformIds" && a.path.endsWith("/edit")) {
                        CatalogPlatformPicker(values[f.name].orEmpty(), { values[f.name] = it }, { vm.api.platforms().items }, busy)
                    } else {
                        SvField(values[f.name].orEmpty(), { if (!busy) values[f.name] = it }, f.label, singleLine = !f.multiline, minLines = if (f.multiline) 6 else 1)
                    }
                }
            }
        },
        confirmButton = { TextButton({ onDone(values.toMap()) }, enabled = !busy) { Text(stringResource(R.string.reports_go), color = Cyan) } },
        dismissButton = { TextButton(onDismiss, enabled = !busy) { Text(stringResource(R.string.cancel), color = Muted) } },
    )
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
        try { all = load() } catch (e: CancellationException) { throw e } catch (e: Exception) { failed = true } finally { loading = false }
    }
    Caption("Платформы выхода · ${ids.size}/12")
    ids.forEach { id ->
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Body(all.find { it.id == id }?.name ?: "#$id", Modifier.weight(1f), size = 14.sp)
            TextButton({ change(ids.filter { it != id }.joinToString("\n")) }, enabled = !busy && ids.size > 1) { Text("×", color = Red) }
        }
    }
    SvField(query, { query = it }, "Поиск платформы")
    if (loading) Body("Загрузка…", color = Muted)
    if (failed) TextButton({ attempt++ }, enabled = !busy) { Text("Повторить загрузку", color = Cyan) }
    all.filter { it.id !in ids && (it.name.contains(query, true) || it.short.contains(query, true) || it.id.toString() == query) }.take(12).forEach { p ->
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Body(p.name, Modifier.weight(1f), size = 14.sp)
            TextButton({ change((ids + p.id).joinToString("\n")) }, enabled = !busy && ids.size < 12) { Text("+", color = Cyan) }
        }
    }
}

@Composable
private fun StoryOrderPicker(value: String, change: (String) -> Unit, search: suspend (String) -> List<Game>,
    resolve: suspend (List<Int>) -> List<Game>) {
    var query by remember { mutableStateOf("") }
    var submitted by remember { mutableStateOf("") }
    var results by remember { mutableStateOf<List<Game>>(emptyList()) }
    var names by remember { mutableStateOf<Map<Int, String>>(emptyMap()) }
    var loading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf(false) }
    val lines = value.lines().map { it.trim() }.filter { it.isNotEmpty() }
    val ids = lines.mapNotNull { if (it.startsWith("#")) it.drop(1).toIntOrNull()?.takeIf { n -> n > 0 } else null }
    val legacy = ids.size != lines.size
    val busy = false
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
    Body("Добавьте минимум две карточки (до 80).", color = Muted, size = 14.sp)
    if (legacy) {
        Body("Старый формат: измените текст вручную или очистите список.", color = Amber, size = 14.sp)
        return
    }
    SvField(query, { query = it }, "Название игры", singleLine = true)
    TextButton({ submitted = query.trim() }, enabled = !busy && !loading && query.trim().length >= 2) { Text("Поиск", color = Cyan) }
    if (loading) Body("Поиск…", color = Muted)
    if (error) Body("Не удалось загрузить результаты", color = Red)
    results.take(50).forEach { g ->
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Body("${g.name} · #${g.id}", Modifier.weight(1f), size = 14.sp)
            TextButton({ names = names + (g.id to g.name); change((lines + "#${g.id}").joinToString("\n")) }, enabled = !busy && g.id !in ids && lines.size < 80) { Text("Добавить", color = Cyan) }
        }
    }
    lines.forEachIndexed { i, line ->
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Body("${i + 1}. ${names[ids[i]] ?: line}", Modifier.weight(1f), size = 14.sp)
            TextButton({ move(i, -1) }, enabled = !busy && i > 0) { Text("↑", color = Cyan) }
            TextButton({ move(i, 1) }, enabled = !busy && i < lines.lastIndex) { Text("↓", color = Cyan) }
            TextButton({ change(lines.filterIndexed { j, _ -> i != j }.joinToString("\n")) }, enabled = !busy) { Text("×", color = Red) }
        }
    }
}
