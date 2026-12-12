package com.svaga.archive.desktop

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

private val TABS = listOf("all", "playing", "backlog", "completed", "dropped", "wont_play", "fav")
private val SORTS = listOf("recent", "name", "rating", "year")

private object LibraryMemory {
    var tab by mutableStateOf("all")
    var sort by mutableStateOf("recent")
    var query by mutableStateOf("")
}

@Composable
fun LibraryScreen(app: AppState) {
    val all = app.library.values.toList()
    fun inTab(i: LibraryItem, t: String) = when (t) {
        "all" -> i.status != null || i.favorite
        "fav" -> i.favorite
        else -> i.status == t
    }
    val q = LibraryMemory.query.trim().lowercase()
    val shown = all.filter { inTab(it, LibraryMemory.tab) }
        .filter { q.isEmpty() || (app.games[it.gameId]?.name ?: "").lowercase().contains(q) }
        .let { list ->
            when (LibraryMemory.sort) {
                "name" -> list.sortedBy { app.games[it.gameId]?.name?.lowercase() ?: "~" }
                "rating" -> list.sortedWith(compareByDescending<LibraryItem> { it.rating ?: -1 }.thenBy { app.games[it.gameId]?.name ?: "" })
                "year" -> list.sortedByDescending { app.games[it.gameId]?.releaseDate ?: "" }
                else -> list.sortedByDescending { it.updatedAt }
            }
        }
    Column(Modifier.fillMaxSize().padding(horizontal = 24.dp)) {
        Row(Modifier.fillMaxWidth().padding(top = 20.dp), verticalAlignment = Alignment.CenterVertically) {
            Title(L.t("nav_library"))
            Spacer(Modifier.width(14.dp))
            Caption(
                when {
                    app.syncError != null -> app.syncError!!
                    app.pendingSyncCount > 0 -> L.t("offline_pending", app.pendingSyncCount)
                    app.syncedAt != null -> L.t("synced", app.syncedAt!!)
                    else -> ""
                },
                color = if (app.syncError != null) Red else if (app.pendingSyncCount > 0) Amber else Muted, maxLines = 1,
            )
            Spacer(Modifier.weight(1f))
            SvButton(L.t("sync"), { app.sync() }, kind = BtnKind.Secondary, icon = Icons.Filled.Refresh, busy = app.syncing)
        }
        Row(Modifier.padding(top = 14.dp).horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            TABS.forEach { t ->
                val n = all.count { inTab(it, t) }
                val name = when (t) { "all" -> L.t("lib_all"); "fav" -> L.t("lib_fav"); else -> statusName(t) }
                Chip("$name  $n", LibraryMemory.tab == t, { LibraryMemory.tab = t }, accent = if (t == "all" || t == "fav") Cyan else statusColor(t))
            }
        }
        Row(Modifier.fillMaxWidth().padding(vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Field(LibraryMemory.query, { LibraryMemory.query = it }, L.t("lib_search"), Modifier.width(360.dp), leading = Icons.Filled.Search)
            Spacer(Modifier.width(16.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                SORTS.forEach { s -> Chip(L.t("sort_$s"), LibraryMemory.sort == s, { LibraryMemory.sort = s }, accent = Purple) }
            }
        }
        when {
            !app.libraryLoaded && app.syncError != null -> ErrorBox(app.syncError!!, { app.sync() })
            !app.libraryLoaded -> Loading()
            shown.isEmpty() -> Empty(if (q.isNotEmpty()) L.t("nothing") else L.t("lib_empty"))
            else -> {
                val grid = rememberLazyGridState()
                LazyVerticalGrid(
                    GridCells.Adaptive(150.dp), Modifier.fillMaxSize(), state = grid, contentPadding = PaddingValues(bottom = 24.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    items(shown, key = { it.gameId }) { item ->
                        val g = app.games[item.gameId] ?: Game(item.gameId, "#${item.gameId}", null, null, null, null, emptyList(), emptyList(), emptyList(), emptyList(), emptyList())
                        GameTile(g, item, { app.open(Screen.GamePage(item.gameId)) })
                    }
                }
            }
        }
    }
}
