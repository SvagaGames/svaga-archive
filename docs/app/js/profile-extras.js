import {html,useState,useEffect} from './preact.js';
import {api,session} from './api.js';
import {ru,errorText} from './core.js';
import {Spinner,ErrorBox} from './ui.js';
const tr=(r,e)=>ru()?r:e;
export function ProfileExtras({id,mode}) {
  const identity=session.revision();
  const [value,setValue]=useState(null),[names,setNames]=useState({}),[offset,setOffset]=useState(0);
  const [busy,setBusy]=useState(true),[error,setError]=useState(''),[retry,setRetry]=useState(0),[more,setMore]=useState(false);
  useEffect(()=>{
    let live=true;
    const active=()=>live&&identity!==null&&identity===session.revision();
    setBusy(true);setError('');
    (async()=>{
      try{
        if(mode==='lists'){
          const rows=await api.userLists(id);if(active())setValue(rows);
        }else if(mode==='comments'){
          const rows=await api.userComments(id,offset);
          if(active()){setValue(old=>offset===0?rows:[...new Map([...(old||[]),...rows].map(x=>[x.id,x])).values()]);setMore(rows.length===30&&offset+30<=2000);}
        }else{
          const result=await api.compatibility(id);
          if(!active())return;
          setValue(result);
          if(!result.hidden){
            const ids=[...new Set([...result.lovedBoth,...result.theyHave,...result.iHave])];
            const cards=ids.length?await api.gamesByIds(ids).catch(()=>[]):[];
            if(active())setNames(Object.fromEntries(cards.map(g=>[g.id,g.name])));
          }
        }
      }catch(e){if(active())setError(errorText(e));}
      finally{if(active())setBusy(false);}
    })();
    return()=>{live=false;};
  },[id,mode,identity,offset,retry]);
  if(identity===null)return null;
  const group=(label,ids)=>html`<h3>${label}</h3>${ids.length?html`<div class="list">${ids.map(gid=>html`<a key=${gid} class="lrow" href=${'#/game/'+gid}>${names[gid]||'#'+gid}</a>`)}</div>`:html`<p class="muted">—</p>`}`;
  return html`<div class="col">
    ${error&&html`<${ErrorBox} text=${error} retry=${()=>setRetry(x=>x+1)} />`}
    ${busy&&html`<${Spinner} />`}
    ${mode==='lists'&&Array.isArray(value)&&html`${!value.length&&!busy&&html`<p>${tr('Нет доступных списков.','No available lists.')}</p>`}
      ${value.map(l=>html`<a key=${l.id} class="card" href=${'#/list/'+l.id}><b>${l.title}</b><p>${l.description||''}</p><span class="muted small">${l.count??0} ${tr('игр','games')} · ♥ ${l.likes??0}${!l.public?' · 🔒':''}</span></a>`)}`}
    ${mode==='comments'&&Array.isArray(value)&&html`${!value.length&&!busy&&html`<p>${tr('Нет комментариев.','No comments.')}</p>`}
      ${value.map(c=>html`<div key=${c.id} class="card"><a class="cyan" href=${'#/game/'+c.gameId}>${c.gameName||'#'+c.gameId}</a><p class="pre">${c.body}</p><span class="muted small">${c.createdAt||''} · ♥ ${c.likes??0}</span></div>`)}
      ${more&&html`<button class="btn sec" disabled=${busy||!!error} onClick=${()=>setOffset(x=>x+30)}>${tr('Загрузить ещё','Load more')}</button>`}`}
    ${mode==='compat'&&value&& (value.hidden?html`<p>${tr('Библиотека закрыта.','Library is private.')}</p>`:html`
      <div class="card"><h2>${value.percent}%</h2><p>${tr('Общих игр: ','Shared games: ')}${value.shared}</p><p class="muted small">${tr('Оценка сходства игровых предпочтений по библиотекам, а не характеристика человека.','Estimate of gaming preferences from libraries, not a personal trait.')}</p></div>
      ${group(tr('Нравятся обоим','Loved by both'),value.lovedBoth)}
      ${group(tr('Есть у игрока, нет у меня','They have, I do not'),value.theyHave)}
      ${group(tr('Есть у меня, нет у игрока','I have, they do not'),value.iHave)}`)}
  </div>`;
}
