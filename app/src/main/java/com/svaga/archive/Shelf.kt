package com.svaga.archive

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

// =====================================================================
// "Shelf" view: games stand on wooden shelves, one shelf per platform
// =====================================================================

/** One box on a shelf. */
data class ShelfBox(val key: String, val gameId: Int, val badge: String? = null)

/** Games grouped by platform, biggest shelf first; games without a platform go to the last shelf. */
fun <T> shelvesOf(items: List<T>, platformOf: (T) -> String?): List<Pair<String?, List<T>>> =
    items.groupBy { platformOf(it)?.takeIf { p -> p.isNotBlank() } }
        .entries.sortedWith(compareBy<Map.Entry<String?, List<T>>> { it.key == null }.thenByDescending { it.value.size })
        .map { it.key to it.value }

/** The plank under the boxes: a warm wooden strip with a shadow, in light and dark themes. */
@Composable
private fun Plank(modifier: Modifier = Modifier) {
    val wood = if (Palette.dark) listOf(Color(0xFF6B4A2E), Color(0xFF4A321E)) else listOf(Color(0xFFC89A6A), Color(0xFFA77748))
    Column(modifier) {
        Box(Modifier.fillMaxWidth().height(10.dp).background(Brush.verticalGradient(wood)))
        Box(Modifier.fillMaxWidth().height(6.dp).background(Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.35f), Color.Transparent))))
    }
}

@Composable
fun ShelfRow(vm: AppViewModel, title: String, boxes: List<ShelfBox>, onOpen: (Int) -> Unit) {
    Column(Modifier.fillMaxWidth().padding(top = 14.dp)) {
        Row(Modifier.padding(horizontal = 20.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(title, color = Ink, fontSize = 16.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(boxes.size.toString(), color = Muted, fontSize = 14.sp)
        }
        Spacer(Modifier.height(8.dp))
        Box {
            LazyRow(
                contentPadding = PaddingValues(horizontal = 20.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.Bottom,
                modifier = Modifier.padding(bottom = 10.dp),
            ) {
                items(boxes, key = { it.key }) { b ->
                    val g = vm.gamesCache[b.gameId]
                    val shape = RoundedCornerShape(topStart = 4.dp, topEnd = 4.dp, bottomStart = 2.dp, bottomEnd = 2.dp)
                    Box(
                        Modifier.width(78.dp).height(104.dp).shadow(6.dp, shape).clip(shape).background(Panel2)
                            .clickable { onOpen(b.gameId) },
                    ) {
                        if (g?.cover != null) {
                            Cover(g.cover, Modifier.fillMaxSize(), RoundedCornerShape(0.dp))
                        } else {
                            Text(
                                g?.name ?: "#${b.gameId}", color = Ink, fontSize = 11.sp, maxLines = 4, overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.align(Alignment.Center).padding(6.dp),
                            )
                        }
                        // the spine: a darker strip on the left like a real box
                        Box(Modifier.align(Alignment.CenterStart).width(4.dp).fillMaxHeight().background(Color.Black.copy(alpha = 0.25f)))
                        b.badge?.let {
                            Text(
                                it, color = Color.White, fontSize = 10.sp, fontWeight = FontWeight.Bold,
                                modifier = Modifier.align(Alignment.TopEnd).padding(3.dp).clip(RoundedCornerShape(5.dp))
                                    .background(Color.Black.copy(alpha = 0.6f)).padding(horizontal = 4.dp, vertical = 1.dp),
                            )
                        }
                    }
                }
            }
            Plank(Modifier.align(Alignment.BottomCenter).padding(horizontal = 12.dp).fillMaxWidth())
        }
    }
}

/** The library as shelves (one per platform: the one it was completed on, or the game's first platform). */
@Composable
fun LibraryShelves(vm: AppViewModel, entries: List<LibraryItem>, onOpen: (Int) -> Unit, header: @Composable () -> Unit) {
    val noPlatform = stringResource(R.string.shelf_no_platform)
    val shelves = shelvesOf(entries) { it.completedOn.firstOrNull() ?: vm.gamesCache[it.gameId]?.platforms?.firstOrNull() }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(top = 4.dp, bottom = BottomBarSpace)) {
        item { header() }
        items(shelves, key = { it.first ?: "\u0000none" }) { (platform, list) ->
            ShelfRow(
                vm, platform ?: noPlatform,
                list.map { ShelfBox(it.gameId.toString(), it.gameId, it.rating?.let { r -> "★$r" }) },
                onOpen,
            )
        }
    }
}
