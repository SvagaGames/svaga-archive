package com.svaga.archive.desktop

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay

private val SECTIONS = listOf("popular", "svaga", "top", "new", "upcoming", "retro")

/** Kept between visits so coming back from a game keeps the list and scroll. */
object CatalogMemory {
    var pendingPlatform: Int? = null
    var section by mutableStateOf("popular")
    var query by mutableStateOf("")
    var platform by mutableStateOf<Platform?>(null)
    var hideAdded by mutableStateOf(Store.hideAdded)
}

@Composable
fun CatalogScreen(app: AppState) {
    var platforms by remember { mutableStateOf<List<Platform>>(emptyList()) }
    LaunchedEffect(Unit) {
        platforms = runCatching { app.api.platforms() }.getOrDefault(emptyList()).sortedByDescending { it.games ?: 0 }
        CatalogMemory.pendingPlatform?.let { pid ->
            CatalogMemory.pendingPlatform = null
            platforms.firstOrNull { it.id == pid }?.let { CatalogMemory.platform = it }
        }
    }
    var typed by remember(CatalogMemory.query.isEmpty()) { mutableStateOf(CatalogMemory.query) }
    // search starts after a short pause in typing
    LaunchedEffect(typed) {
        delay(400)
        CatalogMemory.query = typed.trim()
    }
    val key = Triple(CatalogMemory.section, CatalogMemory.query, CatalogMemory.platform?.id)
    val items = remember(key) { mutableStateListOf<Game>() }
    var next by remember(key) { mutableIntStateOf(0) }
    var more by remember(key) { mutableStateOf(true) }
    var loading by remember(key) { mutableStateOf(false) }
    var error by remember(key) { mutableStateOf<String?>(null) }
    var page by remember(key) { mutableIntStateOf(0) }
    LaunchedEffect(key, page) {
        if (!more) return@LaunchedEffect
        loading = true
        error = null
        try {
            val p = if (CatalogMemory.query.isNotEmpty()) app.api.search(CatalogMemory.query, CatalogMemory.platform?.id, next)
            else app.api.browse(CatalogMemory.section, CatalogMemory.platform?.id, next)
            app.remember(p.items)
            val seen = items.map { it.id }.toSet()
            items.addAll(p.items.filter { it.id !in seen })
            more = p.hasMore && p.nextOffset > next
            next = p.nextOffset
        } catch (e: Exception) {
            error = errorText(e)
        } finally {
            loading = false
        }
    }
    val visibleItems = if (CatalogMemory.hideAdded) items.filter { app.library[it.id]?.status == null } else items.toList()
    LaunchedEffect(key, visibleItems.size, more, loading) {
        if (CatalogMemory.hideAdded && visibleItems.isEmpty() && more && !loading && items.isNotEmpty()) page++
    }
    val grid = rememberLazyGridState()
    // infinite scroll: ask for the next page when the end comes into view
    LaunchedEffect(grid, key, visibleItems.size) {
        snapshotFlow { grid.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0 }.collect { last ->
            if (last >= visibleItems.size - 8 && more && !loading && error == null && visibleItems.isNotEmpty()) page++
        }
    }
    Column(Modifier.fillMaxSize().padding(horizontal = 24.dp)) {
        Row(Modifier.fillMaxWidth().padding(top = 20.dp), verticalAlignment = Alignment.CenterVertically) {
            Field(typed, { typed = it }, L.t("search"), Modifier.weight(1f), leading = Icons.Filled.Search)
            Spacer(Modifier.width(12.dp))
            PlatformPicker(platforms, CatalogMemory.platform) { CatalogMemory.platform = it }
        }
        Row(Modifier.padding(vertical = 12.dp).horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (CatalogMemory.query.isEmpty()) {
                SECTIONS.forEach { s -> Chip(sectionName(s), CatalogMemory.section == s, { CatalogMemory.section = s }) }
            }
            Chip(L.t("hide_added"), CatalogMemory.hideAdded, {
                CatalogMemory.hideAdded = !CatalogMemory.hideAdded
                Store.hideAdded = CatalogMemory.hideAdded
            }, accent = Green)
        }
        when {
            visibleItems.isEmpty() && loading -> Loading()
            visibleItems.isEmpty() && error != null -> ErrorBox(error!!, { page++ })
            visibleItems.isEmpty() && !more -> Empty(L.t("nothing"))
            else -> LazyVerticalGrid(
                GridCells.Adaptive(150.dp), Modifier.fillMaxSize(), state = grid,
                contentPadding = PaddingValues(bottom = 24.dp), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                items(visibleItems, key = { it.id }) { g -> GameTile(g, app.library[g.id], { app.open(Screen.GamePage(g.id)) }) }
                if (loading || error != null) {
                    item(span = { GridItemSpan(maxLineSpan) }) {
                        Box(Modifier.fillMaxWidth().padding(16.dp), contentAlignment = Alignment.Center) {
                            if (error != null) SvButton(L.t("retry"), { page++ }, kind = BtnKind.Secondary) else Caption(L.t("loading_more"))
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun PlatformPicker(platforms: List<Platform>, selected: Platform?, onPick: (Platform?) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        SvButton(selected?.name ?: L.t("all_platforms"), { open = true }, kind = BtnKind.Secondary, icon = Icons.Filled.ArrowDropDown)
        DropdownMenu(open, { open = false }, Modifier.heightIn(max = 480.dp)) {
            DropdownMenuItem({ Text(L.t("all_platforms")) }, { onPick(null); open = false })
            platforms.forEach { p ->
                DropdownMenuItem({ Text(p.name + (p.games?.let { "  ·  $it" } ?: "")) }, { onPick(p); open = false })
            }
        }
    }
}
