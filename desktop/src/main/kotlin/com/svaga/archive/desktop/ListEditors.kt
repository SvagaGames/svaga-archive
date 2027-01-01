package com.svaga.archive.desktop

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

private fun lt(ru:String,en:String)=if(L.ru)ru else en
private fun listError(e:Exception)=if(e is ApiException&&e.code=="list_changed")lt("Список изменился. Обновите его перед повторной попыткой.","List changed. Refresh before trying again.")else errorText(e)

@Composable
internal fun EditListDialog(app:AppState,list:GameList,close:()->Unit,saved:()->Unit){
    val identity=app.api.sessionIdentity()
    val scope=rememberCoroutineScope()
    var title by remember(identity,list.id){mutableStateOf(list.title)}
    var desc by remember(identity,list.id){mutableStateOf(list.description.orEmpty())}
    var public by remember(identity,list.id){mutableStateOf(list.public)}
    var busy by remember(identity,list.id){mutableStateOf(false)}
    var error by remember(identity,list.id){mutableStateOf<String?>(null)}
    fun active()=identity!=null&&app.api.sessionIdentity()==identity
    AlertDialog(onDismissRequest={if(!busy)close()},title={Text(lt("Настройки списка","List settings"))},
        text={Column(verticalArrangement=Arrangement.spacedBy(8.dp)){
            Field(title,{title=it.take(80)},L.a("list_name"))
            Field(desc,{desc=it.take(500)},L.a("list_description"),singleLine=false)
            Row{Checkbox(public,{public=it});Text(L.a("list_public"))}
            error?.let{Caption(it,color=Red)}
        }},confirmButton={SvButton(lt("Сохранить","Save"),{
            if(active()&&!busy&&title.isNotBlank()){busy=true;error=null;scope.launch{
                try{app.api.updateList(list.id,title,desc,public);if(active())saved()}
                catch(e:CancellationException){throw e}
                catch(e:Exception){if(active())error=listError(e)}
                finally{if(active())busy=false}
            }}
        },enabled=title.isNotBlank(),busy=busy)},dismissButton={SvButton(lt("Отмена","Cancel"),close,kind=BtnKind.Secondary,enabled=!busy)})
}
@Composable
internal fun ReorderListDialog(app:AppState,detail:ListDetail,close:()->Unit,saved:()->Unit){
    val identity=app.api.sessionIdentity()
    val scope=rememberCoroutineScope()
    val before=remember(identity,detail.list.id){detail.items.map{it.first}}
    var order by remember(identity,detail.list.id){mutableStateOf(before)}
    var busy by remember(identity,detail.list.id){mutableStateOf(false)}
    var error by remember(identity,detail.list.id){mutableStateOf<String?>(null)}
    fun active()=identity!=null&&app.api.sessionIdentity()==identity
    fun move(i:Int,delta:Int){
        val n=i+delta
        if(!busy&&n in order.indices){val copy=order.toMutableList();val old=copy[i];copy[i]=copy[n];copy[n]=old;order=copy}
    }
    AlertDialog(onDismissRequest={if(!busy)close()},title={Text(lt("Порядок игр","Game order"))},
        text={Column(verticalArrangement=Arrangement.spacedBy(6.dp)){
            Caption(lt("Изменения отправляются только после сохранения.","Changes are sent only when saved."))
            LazyColumn(Modifier.heightIn(max=360.dp).width(420.dp)){
                itemsIndexed(order,key={_,id->id}){i,id->
                    Row(horizontalArrangement=Arrangement.spacedBy(6.dp)){
                        Text("${i+1}. "+(app.games[id]?.name?:"#$id"),Modifier.weight(1f))
                        SvButton("↑",{move(i,-1)},kind=BtnKind.Secondary,enabled=!busy&&i>0)
                        SvButton("↓",{move(i,1)},kind=BtnKind.Secondary,enabled=!busy&&i<order.lastIndex)
                    }
                }
            }
            error?.let{Caption(it,color=Red)}
        }},confirmButton={SvButton(lt("Сохранить порядок","Save order"),{
            if(active()&&!busy&&order!=before){busy=true;error=null;scope.launch{
                try{app.api.reorderList(detail.list.id,before,order);if(active())saved()}
                catch(e:CancellationException){throw e}
                catch(e:Exception){if(active())error=listError(e)}
                finally{if(active())busy=false}
            }}
        },enabled=order!=before,busy=busy)},dismissButton={SvButton(lt("Отмена","Cancel"),close,kind=BtnKind.Secondary,enabled=!busy)})
}
