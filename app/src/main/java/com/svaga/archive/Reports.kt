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
    val load: () -> Unit = {
        vm.viewModelScope.launch {
            try { report = vm.api.report(id); err = null } catch (e: CancellationException) { throw e } catch (e: Exception) { err = vm.errorRes(e) }
        }
    }
    LaunchedEffect(id) { load() }
    val run: (ReportAction, Map<String, String>) -> Unit = { a, values ->
        busy = true
        vm.viewModelScope.launch {
            try {
                vm.api.runReportAction(a, values)
                report = vm.api.report(id)
            } catch (e: CancellationException) { throw e } catch (e: Exception) { vm.handle(e); vm.showNotice(vm.errorRes(e)) } finally { busy = false }
        }
    }
    val start: (ReportAction) -> Unit = { a ->
        if (a.fields.isEmpty() && a.options.isEmpty() && a.confirm == null) run(a, emptyMap()) else pending = a
    }
    Column(Modifier.fillMaxSize().background(Bg)) {
        TopBar(report?.title ?: stringResource(R.string.reports_title), nav::back) {
            TextButton(load) { Text(stringResource(R.string.reports_refresh), color = Cyan, fontSize = 14.sp) }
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
    pending?.let { a -> ReportActionDialog(a, { values -> pending = null; run(a, values) }, { pending = null }) }
}

/** Asks what a button needs: a confirmation, text fields or one option from a list. */
@Composable
private fun ReportActionDialog(a: ReportAction, onDone: (Map<String, String>) -> Unit, onDismiss: () -> Unit) {
    val values = remember(a) { mutableStateMapOf<String, String>().apply { a.fields.forEach { put(it.name, it.value) } } }
    if (a.options.isNotEmpty()) {
        AlertDialog(
            onDismissRequest = onDismiss, containerColor = Panel,
            title = { Text(a.label, color = Ink) },
            text = {
                Column(Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState())) {
                    a.options.forEach { o ->
                        Text(o.label, color = Ink, fontSize = 15.sp,
                            modifier = Modifier.fillMaxWidth().clickable { onDone(mapOf((a.optionsName ?: "value") to o.value)) }.padding(vertical = 10.dp))
                    }
                }
            },
            confirmButton = {},
            dismissButton = { TextButton(onDismiss) { Text(stringResource(R.string.cancel), color = Muted) } },
        )
        return
    }
    AlertDialog(
        onDismissRequest = onDismiss, containerColor = Panel,
        title = { Text(a.label, color = Ink) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                a.confirm?.let { Body(it, color = Muted, size = 14.sp) }
                a.fields.forEach { f ->
                    Spacer(Modifier.height(8.dp))
                    SvField(values[f.name].orEmpty(), { values[f.name] = it }, f.label, singleLine = !f.multiline, minLines = if (f.multiline) 6 else 1)
                }
            }
        },
        confirmButton = { TextButton({ onDone(values.toMap()) }) { Text(stringResource(R.string.reports_go), color = Cyan) } },
        dismissButton = { TextButton(onDismiss) { Text(stringResource(R.string.cancel), color = Muted) } },
    )
}
