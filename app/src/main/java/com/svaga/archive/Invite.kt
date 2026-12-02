package com.svaga.archive

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject

// =====================================================================
// Invite a friend
// =====================================================================

@Composable
fun InviteScreen(vm: AppViewModel, nav: Nav) {
    val ctx = LocalContext.current
    var info by remember { mutableStateOf<InviteInfo?>(null) }
    var error by remember { mutableStateOf<Int?>(null) }
    var code by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    fun load() {
        vm.viewModelScope.launch {
            try { error = null; info = vm.api.invite() } catch (e: CancellationException) { throw e } catch (e: Exception) { vm.handle(e); error = vm.errorRes(e) }
        }
    }
    LaunchedEffect(Unit) { load() }
    Column(Modifier.fillMaxSize().background(Bg)) {
        TopBar(stringResource(R.string.invite_title), nav::back)
        val i = info
        if (i == null) {
            if (error != null) ErrorState(stringResource(error!!), { load() }) else LoadingBox()
            return@Column
        }
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text("🦊🤝🎮", fontSize = 44.sp)
            Spacer(Modifier.height(8.dp))
            Body(stringResource(R.string.invite_lead), size = 15.sp, color = Muted, modifier = Modifier.fillMaxWidth())
            Spacer(Modifier.height(16.dp))
            SvCard(Modifier.fillMaxWidth(), border = Cyan.copy(alpha = 0.5f)) {
                Caption(stringResource(R.string.invite_your_code))
                Text(i.code, color = Cyan, fontSize = 34.sp, fontWeight = FontWeight.Black, letterSpacing = 6.sp,
                    modifier = Modifier.fillMaxWidth(), textAlign = TextAlign.Center)
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    SvButton(stringResource(R.string.web_share), {
                        val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, ctx.getString(R.string.invite_share_text, i.code, i.link))
                        runCatching { ctx.startActivity(Intent.createChooser(send, null)) }
                    }, Modifier.weight(1f))
                    SvButton(stringResource(R.string.web_copy), {
                        (ctx.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager).setPrimaryClip(ClipData.newPlainText("Svaga Archive", i.link))
                        vm.showNotice(R.string.web_copied)
                    }, Modifier.weight(1f), kind = BtnKind.Secondary)
                }
            }
            Spacer(Modifier.height(12.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                StatTile(i.invited.toString(), stringResource(R.string.invite_brought), Modifier.weight(1f), accent = Green)
                StatTile(if (i.invited >= 5) "🎉" else "${i.invited}/5", stringResource(R.string.invite_party), Modifier.weight(1f), accent = Amber)
            }
            Spacer(Modifier.height(8.dp))
            Caption(stringResource(R.string.invite_rewards), maxLines = 4)
            i.invitedBy?.let {
                Spacer(Modifier.height(16.dp))
                Body(stringResource(R.string.invite_by, it), color = Green, size = 15.sp)
            }
            if (i.canRedeem) {
                Spacer(Modifier.height(20.dp))
                SvCard(Modifier.fillMaxWidth()) {
                    Body(stringResource(R.string.invite_have_code), weight = FontWeight.SemiBold)
                    Caption(stringResource(R.string.invite_have_code_hint), maxLines = 3)
                    Spacer(Modifier.height(10.dp))
                    SvField(code, { v -> code = v.uppercase().filter { it.isLetterOrDigit() }.take(6) }, stringResource(R.string.invite_code_field))
                    Spacer(Modifier.height(10.dp))
                    SvButton(stringResource(R.string.invite_redeem), {
                        busy = true
                        vm.viewModelScope.launch {
                            try {
                                val name = vm.api.redeemInvite(code)
                                vm.inviteFriend = name
                                vm.loadFriends()
                                load()
                            } catch (e: CancellationException) {
                                throw e
                            } catch (e: Exception) {
                                vm.handle(e)
                                vm.showNotice(vm.errorRes(e))
                            } finally {
                                busy = false
                            }
                        }
                    }, Modifier.fillMaxWidth(), enabled = code.length == 6, busy = busy)
                }
            }
        }
    }
}

// =====================================================================
// Next in the series: offered right after a game is marked completed
// =====================================================================

@Composable
fun NextInSeriesDialog(vm: AppViewModel, nav: Nav) {
    val n = vm.nextInSeries ?: return
    val (done, next) = n
    AlertDialog(
        onDismissRequest = { vm.nextInSeries = null },
        title = { Text(stringResource(R.string.next_title)) },
        text = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Cover(next.cover, Modifier.width(56.dp).aspectRatio(0.75f), RoundedCornerShape(8.dp))
                Spacer(Modifier.width(12.dp))
                Column {
                    Text(stringResource(R.string.next_text, done), color = Muted, fontSize = 14.sp)
                    Spacer(Modifier.height(4.dp))
                    Text(next.name + (next.year?.let { " ($it)" } ?: ""), color = Ink, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                }
            }
        },
        confirmButton = {
            TextButton({ vm.nextInSeries = null; vm.setStatus(next.id, "backlog"); vm.showNotice(R.string.next_added) }) { Text(stringResource(R.string.next_add)) }
        },
        dismissButton = {
            Row {
                TextButton({ vm.nextInSeries = null; nav.game(next.id) }) { Text(stringResource(R.string.next_open)) }
                TextButton({ vm.nextInSeries = null }) { Text(stringResource(R.string.next_no)) }
            }
        },
    )
}

// =====================================================================
// Games of your childhood: the hits from when you were 6 to 14
// =====================================================================

data class ChildhoodYear(val year: Int, val age: Int, val items: List<Game>)

@Composable
fun ChildhoodScreen(vm: AppViewModel, nav: Nav) {
    val ctx = LocalContext.current
    val prefs = remember { ctx.getSharedPreferences("svaga_settings", Context.MODE_PRIVATE) }
    var born by remember { mutableIntStateOf(prefs.getInt("born_year", 0)) }
    var input by remember { mutableStateOf(if (born > 0) born.toString() else "") }
    var years by remember { mutableStateOf<List<ChildhoodYear>?>(null) }
    var error by remember { mutableStateOf<Int?>(null) }
    LaunchedEffect(born) {
        if (born <= 0) return@LaunchedEffect
        years = null
        error = null
        try {
            val r = vm.api.childhood(born)
            r.forEach { y -> y.items.forEach { if (!vm.gamesCache.containsKey(it.id)) vm.gamesCache[it.id] = it } }
            years = r
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            vm.handle(e)
            error = vm.errorRes(e)
        }
    }
    Column(Modifier.fillMaxSize().background(Bg)) {
        TopBar(stringResource(R.string.child_title), nav::back, subtitle = stringResource(R.string.child_subtitle))
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.Bottom) {
            SvField(input, { v -> input = v.filter { it.isDigit() }.take(4) }, stringResource(R.string.child_born), Modifier.weight(1f),
                keyboard = androidx.compose.ui.text.input.KeyboardType.Number)
            Spacer(Modifier.width(10.dp))
            SvButton(stringResource(R.string.child_show), {
                val y = input.toIntOrNull() ?: 0
                val now = java.time.LocalDate.now().year
                if (y in 1940..(now - 4)) {
                    born = y
                    prefs.edit().putInt("born_year", y).apply()
                } else vm.showNotice(R.string.child_bad_year)
            })
        }
        Caption(stringResource(R.string.child_privacy), Modifier.padding(horizontal = 20.dp), maxLines = 2)
        val list = years
        when {
            born <= 0 -> EmptyState(stringResource(R.string.child_empty), hint = stringResource(R.string.child_empty_hint))
            error != null -> ErrorState(stringResource(error!!), { val b = born; born = 0; born = b })
            list == null -> LoadingBox()
            list.isEmpty() -> EmptyState(stringResource(R.string.child_none))
            else -> LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 24.dp)) {
                items(list, key = { it.year }) { y ->
                    GameShelf(
                        stringResource(R.string.child_year, y.year, y.age), y.items, vm, nav::game, Modifier.padding(top = 10.dp),
                    )
                }
            }
        }
    }
}

suspend fun ApiClient.childhood(born: Int): List<ChildhoodYear> = childhoodRaw(born).let { o ->
    (o.optJSONArray("years") ?: JSONArray()).let { a ->
        (0 until a.length()).map { i ->
            val y = a.getJSONObject(i)
            val items = y.optJSONArray("items") ?: JSONArray()
            ChildhoodYear(y.optInt("year"), y.optInt("age"), (0 until items.length()).map { parseGame(items.getJSONObject(it)) })
        }
    }
}
