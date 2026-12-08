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
    val (r, error, retry) = rememberLoad(id, reload) { app.api.report(id) }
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
    ask?.let { a -> ReportDialog(a, busy, { v -> run(a, v) }, { ask = null }) }
    }
}

/** What a report button needs: a confirmation, text fields or one option from a list. */
@Composable
private fun ReportDialog(a: ReportAction, busy: Boolean, onDone: (Map<String, String>) -> Unit, onClose: () -> Unit) {
    val values = remember(a) { mutableStateMapOf<String, String>().apply { a.fields.forEach { put(it.name, it.value) } } }
    Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.6f)).clickable(onClick = onClose), contentAlignment = Alignment.Center) {
        Column(
            Modifier.widthIn(max = 620.dp).fillMaxWidth(0.9f).heightIn(max = 640.dp).clip(RoundedCornerShape(18.dp)).background(Panel)
                .clickable(enabled = false) {}.verticalScroll(rememberScrollState()).padding(20.dp),
        ) {
            Title(a.label, size = 20.sp)
            a.confirm?.let { Spacer(Modifier.height(8.dp)); Body(it, color = Muted) }
            a.fields.forEach { f ->
                Spacer(Modifier.height(10.dp))
                Field(values[f.name].orEmpty(), { values[f.name] = it }, f.label, singleLine = !f.multiline, minLines = if (f.multiline) 8 else 1)
            }
            Spacer(Modifier.height(12.dp))
            if (a.options.isNotEmpty()) {
                a.options.forEach { (label, value) ->
                    Body(label, Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).clickable(enabled = !busy) { onDone(mapOf((a.optionsName ?: "value") to value)) }
                        .pointerHoverIcon(PointerIcon.Hand).padding(10.dp))
                }
                SvButton(L.t("rep_cancel"), onClose, kind = BtnKind.Secondary)
            } else {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    SvButton(L.t("done_btn"), { onDone(values.toMap()) }, busy = busy)
                    SvButton(L.t("rep_cancel"), onClose, kind = BtnKind.Secondary)
                }
            }
        }
    }
}
