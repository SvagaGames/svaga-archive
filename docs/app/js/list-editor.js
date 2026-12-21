import { html,useState } from './preact.js';
import { api,session } from './api.js';
import { ru,errorText } from './core.js';

const tr=(r,e)=>ru()?r:e;
const orderError=e=>e.code==='list_changed'?tr('Список изменился. Обновите его перед повторной попыткой.','List changed. Refresh it before trying again.'):errorText(e);
export function ListEditor({ list, saved, close }) {
  const identity=session.revision();
  const [title,setTitle]=useState(list.title),[desc,setDesc]=useState(list.description||''),[pub,setPub]=useState(list.public===true);
  const [busy,setBusy]=useState(false),[error,setError]=useState('');
  const active=()=>identity!==null&&identity===session.revision();
  return html`<div class="card col">
    <h3>${tr('Настройки списка','List settings')}</h3>
    <label>${tr('Название','Title')}<input maxlength="80" value=${title} onInput=${e=>setTitle(e.target.value)} /></label>
    <label>${tr('Описание','Description')}<textarea maxlength="500" value=${desc} onInput=${e=>setDesc(e.target.value)}></textarea></label>
    <label><input type="checkbox" checked=${pub} onChange=${e=>setPub(e.target.checked)} /> ${tr('Публичный список','Public list')}</label>
    ${error&&html`<p role="alert">${error}</p>`}
    <div class="row gap"><button class="btn" disabled=${busy||!title.trim()} onClick=${async()=>{
      if(busy||!active()||!title.trim())return;
      setBusy(true);setError('');
      try{await api.updateList(list.id,title,desc,pub);if(active())await saved();}
      catch(e){if(active())setError(orderError(e));}
      finally{if(active())setBusy(false);}
    }}>${tr('Сохранить','Save')}</button>
    <button class="btn sec" disabled=${busy} onClick=${close}>${tr('Отмена','Cancel')}</button></div>
  </div>`;
}
export function ListOrderEditor({ list,saved,close,gameName }) {
  const identity=session.revision();
  const [before]=useState(()=>list.items.map(x=>x.gameId));
  const [order,setOrder]=useState(before);
  const [busy,setBusy]=useState(false),[error,setError]=useState('');
  const active=()=>identity!==null&&identity===session.revision();
  const move=(i,delta)=>{const n=i+delta;if(busy||n<0||n>=order.length)return;const copy=[...order];[copy[i],copy[n]]=[copy[n],copy[i]];setOrder(copy);};
  return html`<div class="card col">
    <h3>${tr('Порядок игр','Game order')}</h3>
    <p class="muted small">${tr('Изменения отправляются только после сохранения.','Changes are sent only when saved.')}</p>
    ${order.map((id,i)=>html`<div key=${id} class="row gap"><span class="grow">${i+1}. ${gameName(id)}</span>
      <button class="btn sec small" aria-label=${tr('Выше','Move up')} disabled=${busy||i===0} onClick=${()=>move(i,-1)}>↑</button>
      <button class="btn sec small" aria-label=${tr('Ниже','Move down')} disabled=${busy||i===order.length-1} onClick=${()=>move(i,1)}>↓</button></div>`)}
    ${error&&html`<p role="alert">${error}</p>`}
    <div class="row gap"><button class="btn" disabled=${busy||order.every((x,i)=>x===before[i])} onClick=${async()=>{
      if(busy||!active())return;setBusy(true);setError('');
      try{const confirmed=await api.reorderList(list.id,before,order);if(active())await saved(confirmed);}
      catch(e){if(active())setError(orderError(e));}
      finally{if(active())setBusy(false);}
    }}>${tr('Сохранить порядок','Save order')}</button><button class="btn sec" disabled=${busy} onClick=${close}>${tr('Отмена','Cancel')}</button></div>
  </div>`;
}
