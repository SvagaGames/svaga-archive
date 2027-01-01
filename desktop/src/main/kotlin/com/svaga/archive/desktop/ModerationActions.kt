package com.svaga.archive.desktop

import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

internal fun moderationText(ru: String, en: String) = if (L.ru) ru else en

@Composable
internal fun ModerationAction(app: AppState, label: String, question: String, success: String? = null,
    action: suspend () -> Unit, changed: () -> Unit = {}) {
    val identity = app.api.sessionIdentity()
    val scope = rememberCoroutineScope()
    var confirming by remember(identity) { mutableStateOf(false) }
    var busy by remember(identity) { mutableStateOf(false) }
    fun active() = identity != null && identity == app.api.sessionIdentity()
    TextButton(enabled = !busy && active(), onClick = { if (active()) confirming = true }) { Text(label) }
    if (confirming) AlertDialog(
        onDismissRequest = { if (!busy) confirming = false },
        title = { Text(label) }, text = { Text(question) },
        confirmButton = {
            TextButton(enabled = !busy && active(), onClick = {
                if (active() && !busy) {
                    busy = true
                    scope.launch {
                        try {
                            action()
                            if (active()) {
                                confirming = false
                                success?.let { app.toast = it }
                                changed()
                            }
                        } catch (e: CancellationException) { throw e }
                        catch (e: Exception) { if (active()) { confirming = false; app.toast = errorText(e) } }
                        finally { busy = false }
                    }
                }
            }) { Text(moderationText("Подтвердить", "Confirm")) }
        },
        dismissButton = { TextButton(enabled = !busy, onClick = { confirming = false }) { Text(moderationText("Отмена", "Cancel")) } }
    )
}

@Composable
internal fun ReportAction(app: AppState, action: suspend () -> Unit) {
    ModerationAction(app, moderationText("Пожаловаться", "Report"),
        moderationText("Отправить жалобу модераторам?", "Send a report to moderators?"),
        moderationText("Жалоба принята.", "Report received."), action)
}
