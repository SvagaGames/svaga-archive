package com.svaga.archive.desktop

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale

data class DiscoveryRecommendations(val items: List<Game>, val personal: Boolean)
data class DiscoveryAnniversary(val game: Game, val yearsAgo: Int)
data class DiscoveryConsole(val name: String,val region: String,val year: Int,val yearsAgo: Int)
data class DiscoveryAnniversaries(val games: List<DiscoveryAnniversary>,val platforms: List<DiscoveryConsole>)
internal fun releaseDay(game: Game): LocalDate? = game.releaseDate?.let { date ->
    if (!Regex("\\d{4}-\\d{2}-\\d{2}(?:T.*)?").matches(date)) null
    else runCatching { LocalDate.parse(date.take(10)) }.getOrNull()
}
internal fun orderedReleases(games: List<Game>, min: LocalDate) = games.distinctBy { it.id }
    .filter { releaseDay(it)?.let { day -> !day.isBefore(min) } == true }
    .sortedWith(compareBy<Game> { releaseDay(it) }.thenBy { it.id })
private fun discoveryText(ru: String,en: String) = if (L.ru) ru else en

@Composable
internal fun ReleaseFollowButton(app: AppState,id: Int) {
    val identity=app.api.sessionIdentity()
    val scope=rememberCoroutineScope()
    var ids by remember(identity,id) { mutableStateOf<Set<Int>?>(null) }
    var busy by remember(identity,id) { mutableStateOf(false) }
    var error by remember(identity,id) { mutableStateOf<String?>(null) }
    var reload by remember(identity,id) { mutableIntStateOf(0) }
    fun active()=identity!=null&&identity==app.api.sessionIdentity()
    LaunchedEffect(identity,id,reload) {
        try { val result=app.api.releaseFollows(); if(active()){ids=result;error=null} }
        catch(e:CancellationException){throw e}
        catch(e:Exception){if(active())error=errorText(e)}
    }
    if(identity==null)return
    val on=ids?.contains(id)==true
    SvButton(if(on)discoveryText("Не напоминать о релизе","Unfollow release") else discoveryText("Напомнить о релизе","Follow release"),{
        if(!busy&&ids!=null&&active()){
            busy=true;error=null
            scope.launch{
                try{app.api.setReleaseFollow(id,!on);if(active())ids=if(on)ids.orEmpty()-id else ids.orEmpty()+id}
                catch(e:CancellationException){throw e}
                catch(e:Exception){if(active())error=errorText(e)}
                finally{if(active())busy=false}
            }
        }
    },kind=BtnKind.Secondary,busy=busy,enabled=ids!=null)
    error?.let { ErrorBox(it,{reload++}) }
}

@Composable
internal fun DiscoveryScreen(app:AppState,mode:String) {
    val identity=app.api.sessionIdentity()
    var filter by remember(mode,identity){mutableStateOf("all")}
    var reload by remember(mode,identity){mutableIntStateOf(0)}
    var page by remember(mode,identity,filter,reload){mutableIntStateOf(0)}
    var next by remember(mode,identity,filter,reload){mutableIntStateOf(0)}
    var more by remember(mode,identity,filter,reload){mutableStateOf(false)}
    var rows by remember(mode,identity,filter,reload){mutableStateOf<List<Game>>(emptyList())}
    var anniversaries by remember(mode,identity,filter,reload){mutableStateOf<DiscoveryAnniversaries?>(null)}
    var personal by remember(mode,identity,filter,reload){mutableStateOf(false)}
    var loading by remember(mode,identity,filter,reload){mutableStateOf(true)}
    var error by remember(mode,identity,filter,reload){mutableStateOf<String?>(null)}
    fun active()=identity!=null&&identity==app.api.sessionIdentity()
    LaunchedEffect(mode,identity,filter,reload,page){
        if(!active())return@LaunchedEffect
        loading=true;error=null
        try{
            when(mode){
                "calendar"->{
                    if(filter=="all"){
                        val result=app.api.browse("upcoming",null,next)
                        if(!active())return@LaunchedEffect
                        rows=(rows+result.items).distinctBy{it.id}
                        more=result.hasMore&&result.nextOffset>next
                        next=result.nextOffset
                    }else{
                        val ids=if(filter=="followed")app.api.releaseFollows().toList() else app.library.values.filter{it.status!=null||it.favorite}.map{it.gameId}
                        if(!active())return@LaunchedEffect
                        val unique=ids.distinct()
                        val batch=unique.drop(next).take(50)
                        val result=if(batch.isEmpty())emptyList()else app.api.gamesByIds(batch)
                        if(!active())return@LaunchedEffect
                        rows=(rows+result).distinctBy{it.id}
                        next+=batch.size;more=next<unique.size
                    }
                }
                "anniversary"->{val result=app.api.onThisDay();if(active()){anniversaries=result;rows=result.games.map{it.game}}}
                else->{val result=app.api.recommendations();if(active()){rows=result.items;personal=result.personal}}
            }
        }catch(e:CancellationException){throw e}
        catch(e:Exception){if(active())error=errorText(e)}
        finally{if(active())loading=false}
    }
    val visible=if(mode=="calendar")orderedReleases(rows,LocalDate.now(ZoneId.of("Europe/Moscow")))else rows
    val formatter=DateTimeFormatter.ofLocalizedDate(FormatStyle.LONG).withLocale(if(L.ru)Locale.forLanguageTag("ru-RU")else Locale.UK)
    Column(Modifier.fillMaxSize().padding(horizontal=24.dp)){
        Row(horizontalArrangement=Arrangement.spacedBy(8.dp)){
            if(mode=="calendar")listOf("all" to discoveryText("Все релизы","All releases"),"library" to discoveryText("Моя библиотека","My library"),"followed" to discoveryText("Подписки","Following")).forEach{(key,label)->Chip(label,filter==key,{filter=key})}
            SvButton(discoveryText("Обновить","Refresh"),{reload++},kind=BtnKind.Secondary,enabled=!loading)
        }
        if(mode=="calendar")Caption(discoveryText("Будущие даты (Москва), только загруженные страницы с точной датой.","Upcoming dates (Moscow), loaded pages with a specific date only."))
        if(mode=="recommendations"&&!loading&&error==null)Caption(if(personal)discoveryText("На основе библиотеки","Based on your library")else discoveryText("Подборка классики или пока нет персональных данных","Classic picks or no personalized data yet"))
        LazyColumn(Modifier.fillMaxSize(),verticalArrangement=Arrangement.spacedBy(8.dp),contentPadding=PaddingValues(bottom=24.dp)){
            error?.let{message->item{ErrorBox(message,{page++})}}
            if(!loading&&error==null&&visible.isEmpty()&&anniversaries?.platforms.isNullOrEmpty())item{Caption(discoveryText("На загруженных страницах ничего не найдено.","No results in the loaded pages."))}
            anniversaries?.platforms?.forEachIndexed{index,p->item(key="console-$index"){
                Card(Modifier.fillMaxWidth()){Body(p.name);Caption("${p.year} · ${p.region} · ${p.yearsAgo} "+discoveryText("лет назад","years ago"))}
            }}
            items(visible.distinctBy{it.id},key={it.id}){g->
                Row(horizontalArrangement=Arrangement.spacedBy(12.dp)){
                    GameTile(g,app.library[g.id],{app.open(Screen.GamePage(g.id))},Modifier.width(130.dp))
                    Column(Modifier.weight(1f)){
                        Body(g.name)
                        if(mode=="calendar"){releaseDay(g)?.let{Caption(it.format(formatter))};ReleaseFollowButton(app,g.id)}
                        if(mode=="anniversary")anniversaries?.games?.firstOrNull{it.game.id==g.id}?.let{Caption("${it.yearsAgo} "+discoveryText("лет назад","years ago"))}
                    }
                }
            }
            if(loading)item{Loading()}
            if(more)item{SvButton(discoveryText("Загрузить ещё","Load more"),{page++},kind=BtnKind.Secondary,enabled=!loading)}
        }
    }
}
