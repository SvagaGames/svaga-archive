import { html, useState, useEffect, useRef } from './preact.js';
import { api, session } from './api.js';
import { useStore, ru, errorText, toast } from './core.js';
import { GameTile, Spinner, ErrorBox } from './ui.js';

const tr = (r,e) => ru() ? r : e;
const validId = id => Number.isSafeInteger(id) && id > 0;
export function releaseDay(game) {
  const value = game?.releaseDate;
  if (typeof value !== 'string' || !/^\d{4}-\d{2}-\d{2}(?:T.*)?$/.test(value)) return null;
  const date = value.slice(0,10), ms = Date.parse(date + 'T00:00:00Z');
  return Number.isFinite(ms) && new Date(ms).toISOString().slice(0,10) === date ? date : null;
}
function moscowToday() {
  const parts = new Intl.DateTimeFormat('en-GB',{timeZone:'Europe/Moscow',year:'numeric',month:'2-digit',day:'2-digit'}).formatToParts(new Date());
  const get = type => parts.find(p=>p.type===type).value;
  return get('year')+'-'+get('month')+'-'+get('day');
}
function dateLabel(day) {
  return new Date(day+'T12:00:00Z').toLocaleDateString(ru()?'ru-RU':'en-GB',{timeZone:'UTC',year:'numeric',month:'long',day:'numeric'});
}
export function orderedReleases(games, minDay) {
  const unique = new Map(games.filter(g=>validId(g?.id)).map(g=>[g.id,g]));
  return [...unique.values()].filter(g=>releaseDay(g) && releaseDay(g)>=minDay)
    .sort((a,b)=>releaseDay(a).localeCompare(releaseDay(b)) || a.id-b.id);
}
export function ReleaseFollow({ id }) {
  const s = useStore(), identity = session.revision();
  const [ids,setIds] = useState(null), [busy,setBusy] = useState(false), [error,setError] = useState('');
  const active = () => identity !== null && identity === session.revision();
  const load = async () => {
    try { const next=await api.releaseFollows(); if(active()){setIds(next);setError('');} }
    catch(e){ if(active())setError(errorText(e)); }
  };
  useEffect(()=>{let live=true;setIds(null);setError('');setBusy(false);
    api.releaseFollows().then(x=>{if(live&&active())setIds(x);}).catch(e=>{if(live&&active())setError(errorText(e));});
    return ()=>{live=false;};},[identity,id]);
  if(!s.signedIn||!identity)return null;
  const on=ids?.includes(id);
  return html`<div class="col">
    <button class="btn sec small" disabled=${busy || ids===null} onClick=${async()=>{
      if(busy||ids===null||!active())return;
      setBusy(true);setError('');
      try {await api.setReleaseFollow(id,!on);if(active())setIds(old=>on?old.filter(x=>x!==id):[...old,id]);}
      catch(e){if(active())setError(errorText(e));}
      finally{if(active())setBusy(false);}
    }}>${on?tr('Не напоминать о релизе','Unfollow release'):tr('Напомнить о релизе','Follow release')}</button>
    ${error&&html`<span role="alert" class="small">${error} <button class="link" onClick=${load}>${tr('Повторить','Retry')}</button></span>`}
  </div>`;
}
export function DiscoveryPanel({ mode }) {
  const s=useStore(), identity=session.revision();
  const [filter,setFilter]=useState('all'), [rows,setRows]=useState([]), [platforms,setPlatforms]=useState([]), [personal,setPersonal]=useState(false);
  const [ids,setIds]=useState([]), [next,setNext]=useState(0), [more,setMore]=useState(false);
  const [busy,setBusy]=useState(true), [error,setError]=useState('');
  const [retry,setRetry]=useState(0);
  const generation=useRef(0), pending=useRef(false);
  const active=(n)=>n===generation.current&&identity!==null&&identity===session.revision();
  const load=async (append=false)=>{
    if(pending.current)return;
    pending.current=true;
    const n=generation.current;
    setBusy(true);setError('');
    try{
      if(mode==='calendar'){
        if(filter==='all'){
          const o=await api.browse('upcoming',null,append?next:0);
          if(!Array.isArray(o.items))throw Error('invalid_response');
          if(!active(n))return;
          setRows(old=>append?[...old,...o.items]:o.items);
          setNext(o.nextOffset);setMore(o.hasMore===true&&Number.isInteger(o.nextOffset)&&o.nextOffset>(append?next:0));
        }else{
          const selected=filter==='followed'?await api.releaseFollows():[...s.library.values()].filter(x=>x.status||x.favorite).map(x=>x.gameId);
          if(!active(n))return;
          const unique=[...new Set(selected.filter(validId))];
          const batch=unique.slice(append?next:0,(append?next:0)+50);
          const games=await api.gamesByIds(batch);
          if(!active(n))return;
          setIds(unique);setRows(old=>append?[...old,...games]:games);
          setNext((append?next:0)+batch.length);setMore((append?next:0)+batch.length<unique.length);
        }
      }else if(mode==='anniversary'){
        const o=await api.onThisDay();if(active(n)){setRows(o.items);setPlatforms(o.platforms);setMore(false);}
      }else{
        const o=await api.recommendations();if(active(n)){setRows(o.items);setPersonal(o.personal);setMore(false);}
      }
    }catch(e){if(active(n))setError(errorText(e));}
    finally{if(active(n)){pending.current=false;setBusy(false);}}
  };
  useEffect(()=>{generation.current++;pending.current=false;setRows([]);setPlatforms([]);setIds([]);setNext(0);setMore(false);load();
    return()=>{generation.current++;pending.current=false;};},[mode,filter,identity,retry]);
  const title=mode==='calendar'?tr('Календарь релизов','Release calendar'):mode==='anniversary'?tr('В этот день','On this day'):tr('Рекомендации','Recommendations');
  const visible=mode==='calendar'?orderedReleases(rows,moscowToday()):rows;
  return html`<div class="col">
    <h2>${title}</h2>
    ${mode==='calendar'&&html`<div class="chips">${[['all',tr('Все релизы','All releases')],['library',tr('Моя библиотека','My library')],['followed',tr('Подписки','Following')]].map(([key,label])=>html`<button class=${'chip'+(filter===key?' on':'')} onClick=${()=>setFilter(key)}>${label}</button>`)}</div>
    <p class="muted small">${tr('Будущие даты в московском часовом поясе. Показаны игры загруженных страниц с точной датой.','Upcoming dates in Moscow time. Loaded pages include games with a specific date.')}</p>`}
    ${mode==='recommendations'&&!busy&&!error&&html`<p class="muted small">${personal?tr('На основе библиотеки','Based on your library'):tr('Подборка классики или пока нет персональных данных','Classic picks or no personalized data yet')}</p>`}
    <button class="btn sec small" disabled=${busy} onClick=${()=>setRetry(x=>x+1)}>${tr('Обновить','Refresh')}</button>
    ${error&&html`<${ErrorBox} text=${error} retry=${()=>load(rows.length>0&&more)} />`}
    ${!visible.length&&!busy&&!error&&html`<p class="muted">${tr('На загруженных страницах ничего не найдено.','No results in the loaded pages.')}</p>`}
    ${platforms.map(p=>html`<div class="card"><b>${p.name}</b> · ${p.year} · ${p.region||''}<p class="small">${p.yearsAgo} ${tr('лет назад','years ago')}</p></div>`)}
    <div class="grid">${visible.map(g=>html`<div key=${g.id} class="col">
      <${GameTile} g=${g} lib=${s.library.get(g.id)} />
      ${mode==='calendar'&&html`<span class="small">${dateLabel(releaseDay(g))}</span><${ReleaseFollow} id=${g.id} />`}
      ${mode==='anniversary'&&html`<span class="small">${g.yearsAgo} ${tr('лет назад','years ago')}</span>`}
    </div>`)}</div>
    ${busy&&html`<${Spinner} />`}
    ${more&&html`<button class="btn sec" disabled=${busy} onClick=${()=>load(true)}>${tr('Загрузить ещё','Load more')}</button>`}
  </div>`;
}
