package com.svaga.archive.desktop

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CancellationException

data class ProfileCompatibility(val hidden:Boolean,val percent:Int=0,val shared:Int=0,
    val lovedBoth:List<Int> = emptyList(),val theyHave:List<Int> = emptyList(),val iHave:List<Int> = emptyList())
private fun pt(ru:String,en:String)=if(L.ru)ru else en

@Composable
internal fun ProfileExtras(app:AppState,id:String,mode:String){
    val identity=app.api.sessionIdentity()
    var lists by remember(id,mode,identity){mutableStateOf<List<GameList>?>(null)}
    var comments by remember(id,mode,identity){mutableStateOf<List<Comment>?>(null)}
    var compatibility by remember(id,mode,identity){mutableStateOf<ProfileCompatibility?>(null)}
    var names by remember(id,mode,identity){mutableStateOf<Map<Int,String>>(emptyMap())}
    var offset by remember(id,mode,identity){mutableIntStateOf(0)}
    var retry by remember(id,mode,identity){mutableIntStateOf(0)}
    var busy by remember(id,mode,identity){mutableStateOf(true)}
    var error by remember(id,mode,identity){mutableStateOf<String?>(null)}
    var more by remember(id,mode,identity){mutableStateOf(false)}
    fun active()=identity!=null&&app.api.sessionIdentity()==identity
    LaunchedEffect(id,mode,identity,offset,retry){
        if(!active())return@LaunchedEffect
        busy=true;error=null
        try{
            when(mode){
                "lists"->{val rows=app.api.userLists(id);if(active())lists=rows}
                "comments"->{val rows=app.api.userComments(id,offset);if(active()){
                    comments=if(offset==0)rows else (comments.orEmpty()+rows).distinctBy{it.id}
                    more=rows.size==30&&offset+30<=2000
                }}
                else->{
                    val result=app.api.compatibility(id)
                    if(!active())return@LaunchedEffect
                    compatibility=result
                    if(!result.hidden){
                        val ids=(result.lovedBoth+result.theyHave+result.iHave).distinct()
                        val cards=if(ids.isEmpty())emptyList() else try{app.api.gamesByIds(ids)}catch(e:CancellationException){throw e}catch(_:Exception){emptyList()}
                        if(active())names=cards.associate{it.id to it.name}
                    }
                }
            }
        }catch(e:CancellationException){throw e}
        catch(e:Exception){if(active())error=errorText(e)}
        finally{if(active())busy=false}
    }
    if(!active())return
    LazyColumn(Modifier.fillMaxSize(),verticalArrangement=Arrangement.spacedBy(8.dp),contentPadding=PaddingValues(bottom=24.dp)){
        error?.let{msg->item{ErrorBox(msg,{retry++})}}
        if(busy)item{Loading()}
        when(mode){
            "lists"->{
                if(lists?.isEmpty()==true)item{Caption(pt("Нет доступных списков.","No available lists."))}
                items(lists.orEmpty(),key={it.id}){l->
                    Card(Modifier.fillMaxWidth()){
                        Body(l.title);l.description?.let{Caption(it)}
                        Caption("${l.count} "+pt("игр","games")+" · ♥ ${l.likes}"+if(l.public)"" else " · 🔒")
                        SvButton(pt("Открыть список","Open list"),{app.open(Screen.ListPage(l.id))},kind=BtnKind.Secondary)
                    }
                }
            }
            "comments"->{
                if(comments?.isEmpty()==true)item{Caption(pt("Нет комментариев.","No comments."))}
                items(comments.orEmpty(),key={it.id}){c->
                    Card(Modifier.fillMaxWidth()){
                        Body(c.body);Caption(c.createdAt+" · ♥ ${c.likes}")
                        if(c.gameId>0)SvButton(c.gameName?:"#${c.gameId}",{app.open(Screen.GamePage(c.gameId))},kind=BtnKind.Secondary)
                    }
                }
                if(more)item{SvButton(pt("Загрузить ещё","Load more"),{offset+=30},kind=BtnKind.Secondary,enabled=!busy&&error==null)}
            }
            else->compatibility?.let{c->
                if(c.hidden)item{Caption(pt("Библиотека закрыта.","Library is private."))}
                else{
                    item{Card(Modifier.fillMaxWidth()){
                        Title("${c.percent}%");Body(pt("Общих игр: ","Shared games: ")+c.shared)
                        Caption(pt("Оценка сходства игровых предпочтений по библиотекам.","Estimate of gaming preferences from libraries."))
                    }}
                    listOf(pt("Нравятся обоим","Loved by both") to c.lovedBoth,
                        pt("Есть у игрока, нет у меня","They have, I do not") to c.theyHave,
                        pt("Есть у меня, нет у игрока","I have, they do not") to c.iHave).forEachIndexed{index,(label,ids)->
                        item(key="group-$index"){SectionTitle(label);if(ids.isEmpty())Caption("—")}
                        items(ids.distinct(),key={"$index:$it"}){gid->
                            SvButton(names[gid]?:"#$gid",{app.open(Screen.GamePage(gid))},kind=BtnKind.Secondary)
                        }
                    }
                }
            }
        }
    }
}
