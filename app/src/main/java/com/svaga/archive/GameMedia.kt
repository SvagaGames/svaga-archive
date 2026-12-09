package com.svaga.archive

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage

/** Trailers and gameplay videos: YouTube thumbnails; a tap opens the video in YouTube or the browser. */
/** One row: trailers first (tap opens YouTube), then the screenshots. */
@Composable
fun GameMediaRow(game: Game) {
    if (game.videos.isEmpty() && game.screenshots.isEmpty()) return
    val ctx = LocalContext.current
    SectionHeader(stringResource(R.string.section_media), Modifier.padding(top = 10.dp))
    LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        items(game.videos, key = { "v" + it.id }) { v ->
            Box(Modifier.width(280.dp).aspectRatio(16f / 9f).clip(CardShape).background(Panel2).clickable {
                runCatching { ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://www.youtube.com/watch?v=${v.id}"))) }
            }, contentAlignment = Alignment.Center) {
                AsyncImage(
                    model = "https://i.ytimg.com/vi/${v.id}/hqdefault.jpg", contentDescription = v.name,
                    contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize(),
                )
                Box(Modifier.size(48.dp).clip(CircleShape).background(Color.Black.copy(alpha = 0.6f)), contentAlignment = Alignment.Center) {
                    Icon(Icons.Filled.PlayArrow, null, tint = Color.White, modifier = Modifier.size(30.dp))
                }
            }
        }
        items(game.screenshots) { url ->
            AsyncImage(
                model = url, contentDescription = null, contentScale = ContentScale.Crop,
                modifier = Modifier.width(280.dp).aspectRatio(16f / 9f).clip(CardShape).background(Panel2),
            )
        }
    }
}

/** 1:02:03.450 / 25:04 / 59.9 s */
fun runTime(seconds: Double): String {
    val total = seconds.toLong()
    val ms = ((seconds - total) * 1000).toLong()
    val h = total / 3600
    val m = (total % 3600) / 60
    val s = total % 60
    val base = when {
        h > 0 -> "%d:%02d:%02d".format(h, m, s)
        m > 0 -> "%d:%02d".format(m, s)
        else -> "%d".format(s)
    }
    return if (ms > 0) "$base.%03d".format(ms).trimEnd('0') else base
}

/** World records from speedrun.com, one line per main category. Nothing if the game has no leaderboards. */
@Composable
fun SpeedrunBlock(vm: AppViewModel, gameId: Int) {
    LaunchedEffect(gameId) { vm.loadSpeedruns(gameId) }
    val r = vm.speedruns[gameId] ?: return
    if (r.records.isEmpty()) return
    val ctx = LocalContext.current
    fun open(url: String?) { if (url != null) runCatching { ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) } }
    SectionHeader(stringResource(R.string.section_speedruns), Modifier.padding(top = 10.dp))
    SvCard(Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
        r.records.forEachIndexed { i, rec ->
            if (i > 0) Spacer(Modifier.height(10.dp))
            Row(Modifier.fillMaxWidth().clickable { open(rec.url) }, verticalAlignment = Alignment.CenterVertically) {
                Text("⏱", fontSize = 20.sp)
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Body(rec.category, weight = FontWeight.SemiBold, size = 15.sp, maxLines = 1)
                    Caption(listOfNotNull(rec.runner, rec.date?.let { formatDate(it).ifBlank { it } }).joinToString(" · "), maxLines = 1)
                }
                Text(runTime(rec.seconds), color = Amber, fontSize = 17.sp, fontWeight = FontWeight.Bold)
            }
        }
        Spacer(Modifier.height(10.dp))
        Text(
            stringResource(R.string.speedrun_source), color = Cyan, fontSize = 13.sp,
            modifier = Modifier.clip(RoundedCornerShape(8.dp)).clickable { open(r.gameUrl ?: "https://www.speedrun.com") }.padding(vertical = 4.dp),
        )
    }
}
