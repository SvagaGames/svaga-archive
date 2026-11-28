package com.svaga.archive

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.time.Duration
import java.time.Instant
import java.time.OffsetDateTime

const val STALE_DAYS = 30

/** Days since the entry last changed, or null if the date can't be read. */
fun daysSince(iso: String): Long? {
    val t = runCatching { Instant.parse(iso) }.getOrNull() ?: runCatching { OffsetDateTime.parse(iso).toInstant() }.getOrNull() ?: return null
    return Duration.between(t, Instant.now()).toDays()
}

/** Games in "Playing" that haven't been touched for a month. */
fun staleGames(vm: AppViewModel): List<Pair<LibraryItem, Long>> =
    vm.library.values.filter { it.status == "playing" }
        .mapNotNull { item -> daysSince(item.updatedAt)?.takeIf { it >= STALE_DAYS }?.let { item to it } }
        .sortedByDescending { it.second }

@Composable
fun StaleBanner(vm: AppViewModel, nav: Nav, modifier: Modifier = Modifier) {
    val stale = staleGames(vm)
    if (stale.isEmpty()) return
    var open by remember { mutableStateOf(false) }
    Row(
        modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Amber.copy(alpha = 0.14f))
            .clickable { open = true }.padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Body("⏳", size = 20.sp)
        Spacer(Modifier.width(10.dp))
        Body(stringResource(R.string.stale_banner, stale.size), Modifier.weight(1f), size = 14.sp, weight = FontWeight.SemiBold)
        Pill(stringResource(R.string.stale_open), Amber, filled = true)
    }
    if (open) StaleSheet(vm, nav, stale) { open = false }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun StaleSheet(vm: AppViewModel, nav: Nav, stale: List<Pair<LibraryItem, Long>>, onDismiss: () -> Unit) {
    val state = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val left = stale.filter { (it, _) -> vm.library[it.gameId]?.status == "playing" && (daysSince(vm.library[it.gameId]?.updatedAt ?: "") ?: 0) >= STALE_DAYS }
    LaunchedEffect(left.isEmpty()) { if (left.isEmpty()) onDismiss() }
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = state, containerColor = Bg) {
        Column(Modifier.fillMaxWidth().heightIn(max = 640.dp).verticalScroll(rememberScrollState()).padding(bottom = 24.dp)) {
            H2(stringResource(R.string.stale_title), Modifier.padding(horizontal = 20.dp, vertical = 8.dp))
            Caption(stringResource(R.string.stale_hint), Modifier.padding(horizontal = 20.dp), maxLines = 4)
            Spacer(Modifier.height(8.dp))
            left.forEach { (item, days) ->
                val g = vm.gamesCache[item.gameId]
                Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp)) {
                    GameRow(g, "#${item.gameId}", { onDismiss(); nav.game(item.gameId) }, subtitle = stringResource(R.string.stale_days, days.toInt()))
                    ChipRow {
                        SvChip(stringResource(R.string.stale_keep), false, { vm.setStatus(item.gameId, "playing") }, accent = statusColor("playing"))
                        listOf("completed", "backlog", "dropped").forEach { st ->
                            SvChip(statusLabel(st), false, {
                                if (st == "completed") vm.setCompleted(item.gameId, emptyList()) else vm.setStatus(item.gameId, st)
                            }, accent = statusColor(st), icon = statusIcon(st))
                        }
                    }
                }
                Divider1()
            }
        }
    }
}
