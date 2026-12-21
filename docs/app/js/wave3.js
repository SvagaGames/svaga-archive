import { html, useState, useEffect } from './preact.js';
import { api, BASE, session } from './api.js';
import { ListEditor, ListOrderEditor } from './list-editor.js';
import {
  a, t, ru, store, update, useStore, toast, remember, errorText, go, back, statusName, STATUS_COLOR, levelName, achTitle,
  ago, plural,
} from './core.js';
import { Spinner, ErrorBox, Empty, Chip, Cover, Avatar, GameTile, Progress } from './ui.js';
import { useLoad } from './wave2.js';
import { ReportAction } from './moderation.js';

const blank = (id, name) => ({ id, name: name || `#${id}`, platforms: [], genres: [] });
async function fillGames(ids) {
  const missing = [...new Set(ids.filter((id) => id && !store.games.has(id)))];
  if (missing.length) remember(await api.gamesByIds(missing).catch(() => []));
}
const monthName = (m, short) => {
  const full = new Date(2026, m - 1, 1).toLocaleString(ru() ? 'ru-RU' : 'en-GB', { month: short ? 'short' : 'long' });
  return short ? full.replace('.', '').slice(0, 3) : full;
};
const medal = (r) => (r === 1 ? '🥇' : r === 2 ? '🥈' : r === 3 ? '🥉' : String(r));

// =============================== daily quiz ===============================

const ZOOM = [5, 3.4, 2.4, 1.7, 1.25];

export function Quiz() {
  const [qz, err, retry, setQz] = useLoad(() => api.quizToday(), []);
  const [q, setQ] = useState('');
  const [found, setFound] = useState([]);
  const [busy, setBusy] = useState(false);
  const [week, setWeek] = useState(true);
  const [board] = useLoad(() => api.quizBoard(week), [week]);
  useEffect(() => {
    if (q.trim().length < 2) { setFound([]); return undefined; }
    const h = setTimeout(() => api.search(q.trim(), null, 0).then((o) => setFound((o.items || []).slice(0, 8))).catch(() => {}), 350);
    return () => clearTimeout(h);
  }, [q]);
  if (!qz) return html`<div class="page">${err ? html`<${ErrorBox} text=${err} retry=${retry} />` : html`<${Spinner} />`}</div>`;
  const zoom = qz.finished ? 1 : ZOOM[qz.attempts] || 1.2;
  const f = qz.focus || { x: 0.5, y: 0.5 };
  const hints = [[qz.hints?.year, 'quiz_hint_year'], [qz.hints?.platform, 'quiz_hint_platform'], [qz.hints?.genre, 'quiz_hint_genre'], [qz.hints?.developer, 'quiz_hint_dev']].filter((x) => x[0] != null);
  const guess = async (g) => {
    if (busy) return;
    setBusy(true);
    try { setQz(await api.quizGuess(g.id)); setQ(''); setFound([]); } catch (e) { toast(errorText(e)); } finally { setBusy(false); }
  };
  return html`<div class="page two">
    <div>
      <h1>${a('quiz_title')}</h1><p class="muted small">${a('quiz_subtitle')}</p>
      <div class="quiz-img"><img src=${qz.image} alt="" style=${`transform:scale(${zoom});transform-origin:${f.x * 100}% ${f.y * 100}%`} /></div>
      <div class="row gap wrap">
        <span class="pill cyan">${a('quiz_attempts', qz.maxAttempts - qz.attempts)}</span>
        ${qz.streak > 0 && html`<span class="pill amber">🔥 ${qz.streak} ${a('quiz_streak')}</span>`}
        <span class="muted small">${qz.solvedToday}/${qz.playedToday} ${a('quiz_today_stat')}</span>
      </div>
      ${qz.finished ? html`<div class=${`card${qz.solved ? ' ok' : ''}`}>
          <h2>${a(qz.solved ? 'quiz_win' : 'quiz_lose')}</h2>${qz.solved && html`<p class="green"><b>${a('quiz_points', qz.points)}</b></p>`}
          ${qz.answer && html`<a class="row gap" href=${`#/game/${qz.answer.id}`} onClick=${() => remember([qz.answer])}>
            <${Cover} src=${qz.answer.cover} name=${qz.answer.name} cls="mini" /><b>${qz.answer.name}</b></a>`}
          <p class="muted small">${a('quiz_come_back')}</p></div>`
        : html`<input type="search" class="wide" placeholder=${a('quiz_search')} value=${q} onInput=${(e) => setQ(e.target.value)} />
          <div class="list">${found.map((g) => html`<button class="lrow pick" disabled=${busy} onClick=${() => guess(g)}>
            <${Cover} src=${g.cover} name=${g.name} cls="mini" /><span class="grow ell">${g.name}</span><span class="muted small">${g.releaseDate?.slice(0, 4) || ''}</span></button>`)}</div>`}
      ${(qz.guesses || []).map((g) => html`<p class="red small">✗ ${g.name}</p>`)}
      ${hints.length > 0 && html`<h3>${a('quiz_hints')}</h3>${hints.map(([v, k]) => html`<p>${a(k)}: <b>${v}</b></p>`)}`}
      <p class="muted small">${a('quiz_rules')}</p>
    </div>
    <div>
      <h2>${a('quiz_board')}</h2>
      <div class="chips"><${Chip} label=${a('quiz_week')} on=${week} onClick=${() => setWeek(true)} /><${Chip} label=${a('quiz_all_time')} on=${!week} onClick=${() => setWeek(false)} /></div>
      ${!board ? html`<${Spinner} />` : !board.length ? html`<${Empty} text=${a('quiz_board_empty')} />`
        : html`<div class="list">${board.map((r) => html`<a class=${`lrow${r.me ? ' me' : ''}`} href=${`#/user/${r.userId}`}><span class="rank">${medal(r.rank)}</span>
          <${Avatar} id=${r.userId} v=${r.avatarVersion} name=${r.name} size=${32} /><b class="grow ell">${r.name}</b><b class="amber">${r.value}</b></a>`)}</div>`}
    </div>
  </div>`;
}

// =============================== wheel ===============================

export function Wheel() {
  const s = useStore();
  const [source, setSource] = useState('backlog');
  const [platform, setPlatform] = useState(null);
  const [genre, setGenre] = useState(null);
  const [shown, setShown] = useState(null);
  const [spinning, setSpinning] = useState(false);
  const all = [...s.library.values()].filter((i) => (source === 'fav' ? i.favorite : i.status === source)).map((i) => s.games.get(i.gameId)).filter(Boolean);
  const pool = all.filter((g) => (!platform || (g.platforms || []).includes(platform)) && (!genre || (g.genres || []).includes(genre)));
  const top = (key) => Object.entries(all.flatMap((g) => g[key] || []).reduce((m, x) => ({ ...m, [x]: (m[x] || 0) + 1 }), {})).sort((x, y) => y[1] - x[1]).slice(0, 14).map((x) => x[0]);
  const spin = async () => {
    if (!pool.length || spinning) return;
    setSpinning(true);
    let d = 45;
    for (let i = 0; i < 18; i++) { setShown(pool[Math.floor(Math.random() * pool.length)]); await new Promise((r) => setTimeout(r, d)); d *= 1.17; }
    setShown(pool[Math.floor(Math.random() * pool.length)]);
    setSpinning(false);
  };
  return html`<div class="page">
    <h1>${a('wheel_title')}</h1><p class="muted small">${a('wheel_subtitle')}</p>
    <div class="chips">${['backlog', 'playing', 'dropped', 'fav'].map((k) => html`<${Chip} label=${k === 'fav' ? a('wheel_favorites') : statusName(k)} on=${source === k}
      color=${k === 'fav' ? 'var(--pink)' : STATUS_COLOR[k]} onClick=${() => { setSource(k); setShown(null); }} />`)}</div>
    <div class="chips"><${Chip} label=${a('wheel_any_platform')} on=${!platform} color="var(--purple)" onClick=${() => setPlatform(null)} />
      ${top('platforms').map((p) => html`<${Chip} label=${p} on=${platform === p} color="var(--purple)" onClick=${() => setPlatform(p)} />`)}</div>
    <div class="chips"><${Chip} label=${a('wheel_any_genre')} on=${!genre} color="var(--amber)" onClick=${() => setGenre(null)} />
      ${top('genres').map((g) => html`<${Chip} label=${g} on=${genre === g} color="var(--amber)" onClick=${() => setGenre(g)} />`)}</div>
    <div class="wheel">
      <div class=${`wheel-card${spinning ? ' spinning' : ''}`}>${shown ? html`<${Cover} src=${shown.cover} name=${shown.name} />` : html`<span class="big-emoji">🎲</span>`}</div>
      <div class="col">
        ${shown && html`<h2>${shown.name}</h2><p class="muted small">${[shown.releaseDate?.slice(0, 4), (shown.platforms || []).slice(0, 3).join(', ')].filter(Boolean).join(' · ')}</p>`}
        <p class="muted small">${a('wheel_pool', pool.length)}</p>
        <div class="row gap"><button class="btn" style="background:var(--purple)" disabled=${!pool.length || spinning} onClick=${spin}>🎲 ${a(shown ? 'wheel_again' : 'wheel_spin')}</button>
          ${shown && !spinning && html`<a class="btn sec" href=${`#/game/${shown.id}`}>${a('wheel_open')}</a>`}</div>
        ${!pool.length && html`<p class="muted small">${a('wheel_empty_hint')}</p>`}
      </div>
    </div>
  </div>`;
}

// =============================== my year ===============================

// summaries start with 2026 (the year Svaga Archive came out); the coming year is always there as an empty slot
const YEARS = () => { const out = []; for (let y = 2026; y <= Math.max(2026, new Date().getFullYear()) + 1; y++) out.push(y); return out; };

export function Year() {
  const now = Math.max(2026, new Date().getFullYear());
  const [year, setYear] = useState(now);
  const [y, err, retry] = useLoad(() => api.year(year), [year]);
  const [, force] = useState(0);
  useEffect(() => { if (y) fillGames([...(y.top || []).map((x) => x.id), y.first?.id, y.last?.id, y.longest?.id]).then(() => force((n) => n + 1)); }, [y]);
  const gname = (g) => g?.name || store.games.get(g?.id)?.name || '—';
  return html`<div class="page">
    <div class="head"><h1>${a('year_title')}</h1></div>
    <div class="chips">${YEARS().map((x) => html`<${Chip} label=${String(x)} on=${year === x} onClick=${() => setYear(x)} />`)}</div>
    ${!y ? (err ? html`<${ErrorBox} text=${err} retry=${retry} />` : html`<${Spinner} />`)
      : !y.completed && !y.added && !y.rated ? html`<p class="muted">${a('year_empty', year)}</p>`
      : html`<div class="hero" style="--h1:#FF6EA9;--h2:#B98BFF">
          <p class="small">${a('year_hero', y.year || year)}</p>
          <div class="row gap"><b class="huge">${y.completed}</b><b>${a('year_completed_label')}</b></div>
          ${y.bestMonth && html`<p class="small">${a('year_best_month', monthName(y.bestMonth))}</p>`}
        </div>
        <div class="stats">
          ${[[y.added, 'year_added', 'cyan'], [y.rated, 'year_rated', 'amber'], [y.activeDays, 'year_days', 'green'], [y.achievements, 'year_achievements', 'purple'],
            [Math.floor((y.seconds || 0) / 3600), 'year_hours', 'cyan'], [y.dropped, 'year_dropped', 'red']].map(([v, k, c]) => html`<div class="stat"><b class=${c}>${v}</b><span>${a(k)}</span></div>`)}
        </div>
        ${(y.months || []).some((m) => m > 0) && html`<h3>${a('year_by_month')}</h3><div class="months">
          ${y.months.map((n, i) => html`<div class="mcol"><span class="small muted">${n || ''}</span>
            <div class="mbar" style=${`height:${Math.max(3, (110 * n) / Math.max(1, ...y.months))}px;background:${i + 1 === y.bestMonth ? 'var(--pink)' : 'var(--cyan)'}`}></div>
            <span class="small muted">${monthName(i + 1, true)}</span></div>`)}</div>`}
        ${(y.platforms || []).length > 0 && html`<h3>${a('year_platforms')}</h3>${y.platforms.slice(0, 8).map((p) => html`<div class="row gap"><span class="plat ell">${p.name}</span>
          <div class="grow"><${Progress} value=${p.count / Math.max(1, ...y.platforms.map((x) => x.count))} color="var(--purple)" /></div><span class="muted small">${p.count}</span></div>`)}`}
        <div class="card col">
          ${y.genre?.name && html`<p>${a('year_genre')}: <b>${y.genre.name}</b></p>`}
          ${y.decade && html`<p>${a('year_decade', y.decade)}</p>`}
          ${y.first && html`<p>${a('year_first', gname(y.first))}</p>`}
          ${y.last && html`<p>${a('year_last', gname(y.last))}</p>`}
          ${y.longest && html`<p>${a('year_longest')}: ${gname(y.longest)} · ${a('year_longest_hours', Math.floor((y.longest.seconds || 0) / 3600))}</p>`}
        </div>
        ${(y.top || []).length > 0 && html`<h3>${a('year_top')}</h3><div class="hscroll">${y.top.map((x) => html`<div class="hs-tile"><${GameTile} g=${store.games.get(x.id) || blank(x.id, x.name)} lib=${store.library.get(x.id)} /></div>`)}</div>`}`}
  </div>`;
}

// =============================== collection ===============================

function CopyDialog({ copy, platforms, close, saved }) {
  const [c, setC] = useState(copy);
  const [price, setPrice] = useState(copy.price != null ? String(copy.price) : '');
  const [busy, setBusy] = useState(false);
  const set = (p) => setC({ ...c, ...p });
  const save = async () => {
    setBusy(true);
    try {
      const p = price ? Number(price.replace(',', '.')) : null;
      if(p!=null&&(!Number.isFinite(p)||p<0||p>1e9))throw Error(ru()?'Некорректная цена':'Invalid price');
      await api.saveCopy({ ...c, price: p, currency: p != null ? (c.currency || 'RUB') : null });
      saved();
    } catch (e) { toast(errorText(e)); } finally { setBusy(false); }
  };
  return html`<div class="modal" onClick=${(e) => e.target === e.currentTarget && close()}><div class="sheet col">
    <h2>${a(copy.id > 0 ? 'collection_edit' : 'collection_add')}</h2>
    ${platforms.length > 0 && html`<div class="chips">${platforms.map((p) => html`<${Chip} label=${p} on=${c.platform === p} color="var(--purple)" onClick=${() => set({ platform: c.platform === p ? null : p })} />`)}</div>`}
    <div class="chips">${['PAL', 'NTSC-U', 'NTSC-J', 'RU'].map((r) => html`<${Chip} label=${r} on=${c.region === r} color="var(--amber)" onClick=${() => set({ region: c.region === r ? null : r })} />`)}</div>
    <p class="muted small">${a('collection_kit')}</p>
    <div class="row gap wrap">${[['hasCart', '🎮'], ['hasBox', '📦'], ['hasManual', '📖'], ['sealed', '🔒']].map(([k, e]) => html`<label class="check"><input type="checkbox" checked=${c[k]} onChange=${(ev) => set({ [k]: ev.target.checked })} /> ${e}</label>`)}</div>
    <label>${a('collection_condition')}<select value=${c.condition||''} onChange=${e=>set({condition:e.target.value||null})}>
      <option value="">—</option>${[['mint',ru()?'Отличное':'Mint'],['good',ru()?'Хорошее':'Good'],['fair',ru()?'Среднее':'Fair'],['poor',ru()?'Плохое':'Poor']].map(([v,l])=>html`<option value=${v}>${l}</option>`)}
    </select></label>
    <label>${ru()?'Дата покупки':'Acquired date'}<input type="date" value=${c.acquiredOn||''} onInput=${e=>set({acquiredOn:e.target.value||null})} /></label>
    <input placeholder=${ru()?'Платформа издания':'Edition platform'} maxlength="60" value=${c.platform||''} onInput=${e=>set({platform:e.target.value||null})} />
    <input placeholder=${ru()?'Регион издания':'Edition region'} maxlength="20" value=${c.region||''} onInput=${e=>set({region:e.target.value||null})} />
    <div class="row gap"><input class="grow" inputmode="decimal" placeholder=${a('collection_price')} value=${price} onInput=${(e) => setPrice(e.target.value.replace(/[^\d.,]/g, ''))} />
      <input style="width:90px" placeholder="RUB" maxlength="3" value=${c.currency || ''} onInput=${(e) => set({ currency: e.target.value.toUpperCase() || null })} /></div>
    <textarea placeholder=${a('collection_note')} maxlength="500" value=${c.note || ''} onInput=${(e) => set({ note: e.target.value || null })}></textarea>
    <div class="row gap wrap"><button class="btn" disabled=${busy} onClick=${save}>${t('save')}</button><button class="btn sec" onClick=${close}>${t('cancel')}</button>
      <span class="grow"></span>
      ${copy.id > 0 && html`<button class="btn danger" onClick=${async () => { try { await api.deleteCopy(copy.id); saved(); } catch (e) { toast(errorText(e)); } }}>${a('collection_delete')}</button>`}</div>
  </div></div>`;
}

function CopyRow({ c, onClick, showGame }) {
  const g = store.games.get(c.gameId);
  const kit = [c.hasCart && '🎮', c.hasBox && '📦', c.hasManual && '📖', c.sealed && '🔒'].filter(Boolean).join(' ');
  return html`<button class="lrow pick" onClick=${onClick}>
    ${showGame && html`<${Cover} src=${g?.cover} name=${g?.name || '?'} cls="mini" />`}
    <span class="grow">${showGame && html`<b class="ell">${g?.name || `#${c.gameId}`}</b><br />`}<span class="muted small">${[c.platform, c.region, c.condition].filter(Boolean).join(' · ') || a('collection_copy')}</span></span>
    <span>${kit}</span>${c.price != null && html`<span class="green small">${Math.round(c.price)} ${c.currency || ''}</span>`}</button>`;
}

export function Collection() {
  const [n, setN] = useState(0);
  const [c, err, retry] = useLoad(() => api.collection(), [n]);
  const [edit, setEdit] = useState(null);
  const [, force] = useState(0);
  useEffect(() => { if (c) fillGames(c.items.map((x) => x.gameId)).then(() => force((x) => x + 1)); }, [c]);
  return html`<div class="page">
    <h1>${a('collection_mine')}</h1>
    ${!c ? (err ? html`<${ErrorBox} text=${err} retry=${retry} />` : html`<${Spinner} />`) : !c.items.length ? html`<${Empty} text=${a('collection_empty_hint')} />` : html`
      <div class="stats"><div class="stat"><b class="cyan">${c.games}</b><span>${a('collection_games')}</span></div>
        <div class="stat"><b class="purple">${c.copies}</b><span>${a('collection_copies')}</span></div>
        <div class="stat"><b class="gold">${c.complete}</b><span>${a('collection_complete')}</span></div>
        <div class="stat"><b class="green">${(c.totals || []).map((x) => `${Math.round(x.sum)} ${x.currency}`).join(' ') || '—'}</b><span>${a('collection_value')}</span></div></div>
      <div class="list">${c.items.map((x) => html`<${CopyRow} key=${x.id} c=${x} showGame onClick=${() => setEdit(x)} />`)}</div>`}
    ${edit && html`<${CopyDialog} copy=${edit} platforms=${store.games.get(edit.gameId)?.platforms || []} close=${() => setEdit(null)} saved=${() => { setEdit(null); setN(n + 1); }} />`}
  </div>`;
}

// =============================== lists ===============================

function NewList({ gameId, close, created }) {
  const [title, setTitle] = useState('');
  const [desc, setDesc] = useState('');
  const [pub, setPub] = useState(true);
  return html`<div class="modal" onClick=${(e) => e.target === e.currentTarget && close()}><div class="sheet col">
    <h2>${a('list_new')}</h2>
    <input placeholder=${a('list_name')} maxlength="80" value=${title} onInput=${(e) => setTitle(e.target.value)} />
    <textarea placeholder=${a('list_description')} maxlength="500" value=${desc} onInput=${(e) => setDesc(e.target.value)}></textarea>
    <label class="check"><input type="checkbox" checked=${pub} onChange=${(e) => setPub(e.target.checked)} /> ${a('list_public')}</label>
    <div class="row gap"><button class="btn" disabled=${!title.trim()} onClick=${async () => {
      try { const o = await api.createList(title.trim(), desc.trim() || null, pub, gameId); created(o.id); } catch (e) { toast(errorText(e)); }
    }}>${t('create_btn')}</button><button class="btn sec" onClick=${close}>${t('cancel')}</button></div>
  </div></div>`;
}

export function Lists() {
  const [mine, setMine] = useState(true);
  const [n, setN] = useState(0);
  const [lists, err, retry] = useLoad(() => (mine ? api.myLists() : api.popularLists()), [mine, n]);
  const [creating, setCreating] = useState(false);
  const [, force] = useState(0);
  useEffect(() => { if (lists) fillGames(lists.flatMap((l) => l.preview || [])).then(() => force((x) => x + 1)); }, [lists]);
  return html`<div class="page">
    <div class="head"><h1>${a('lists_title')}</h1><button class="btn small" onClick=${() => setCreating(true)}>+ ${a('list_new')}</button></div>
    <div class="chips"><${Chip} label=${a('lists_mine')} on=${mine} onClick=${() => setMine(true)} /><${Chip} label=${a('lists_popular')} on=${!mine} onClick=${() => setMine(false)} /></div>
    ${!lists ? (err ? html`<${ErrorBox} text=${err} retry=${retry} />` : html`<${Spinner} />`) : !lists.length ? html`<${Empty} text=${mine ? a('lists_mine_hint') : a('lists_empty')} />`
      : html`<div class="lists">${lists.map((l) => html`<a class="card" href=${`#/list/${l.id}`}>
        <div class="row gap">${(l.preview || []).slice(0, 4).map((id) => html`<${Cover} src=${store.games.get(id)?.cover} name=${store.games.get(id)?.name || '?'} cls="mini" />`)}</div>
        <b>${l.title}</b><p class="muted small">${a('list_meta', l.owner?.name || '', l.count)} · ♥ ${l.likes}${l.public ? '' : ' · 🔒'}</p></a>`)}</div>`}
    ${creating && html`<${NewList} close=${() => setCreating(false)} created=${(id) => { setCreating(false); setN(n + 1); go(`#/list/${id}`); }} />`}
  </div>`;
}

/** A public list goes out as a link to its web page (opens without the app). */
async function shareList(d) {
  const url = `${BASE}/l/${d.id}`;
  const text = t('list_share_text', d.title);
  const tgApp = globalThis.Telegram?.WebApp;
  if (tgApp?.initData) { tgApp.openTelegramLink(`https://t.me/share/url?url=${encodeURIComponent(url)}&text=${encodeURIComponent(text)}`); return; }
  if (navigator.share) { try { await navigator.share({ title: d.title, text, url }); return; } catch (e) { if (e?.name === 'AbortError') return; } }
  try { await navigator.clipboard.writeText(`${text} ${url}`); toast(t('link_copied')); } catch { prompt('', url); }
}

export function ListPage({ id }) {
  const s = useStore();
  const [n, setN] = useState(0);
  const identity = session.revision();
  const [editing, setEditing] = useState(null);
  const [d, err, retry, setDetail] = useLoad(() => api.gameList(id), [id, n, identity]);
  useEffect(() => setEditing(null), [id, identity]);
  const [, force] = useState(0);
  useEffect(() => { if (d) fillGames((d.items || []).map((x) => x.gameId)).then(() => force((x) => x + 1)); }, [d]);
  if (!d) return html`<div class="page"><button class="btn sec small pgback" onClick=${back}>← ${t('back')}</button>${err ? html`<${ErrorBox} text=${err} retry=${retry} />` : html`<${Spinner} />`}</div>`;
  return html`<div class="page">
    <button class="btn sec small pgback" onClick=${back}>← ${t('back')}</button>
    <div class="head"><div><h1>${d.title}</h1><p class="muted small">${a('list_meta', d.owner?.name || '', d.count)}</p>${d.description && html`<p>${d.description}</p>`}</div>
      ${d.mine ? html`<button class="btn danger small" onClick=${async () => { try { await api.deleteList(d.id); back(); } catch (e) { toast(errorText(e)); } }}>${t('delete')}</button>`
        : html`<button class="btn sec small" onClick=${async () => { try { await api.likeList(d.id); setN(n + 1); } catch (e) { toast(errorText(e)); } }}>${d.liked ? '♥' : '♡'} ${d.likes}</button>`}
      ${d.public && html`<button class="btn sec small" onClick=${() => shareList(d)}>↗ ${t('share')}</button>`}</div>
    ${d.mine && html`<div class="row gap"><button class="btn sec" disabled=${!!editing} onClick=${()=>setEditing('meta')}>${ru()?'Настройки':'Settings'}</button>
      <button class="btn sec" disabled=${!!editing||(d.items||[]).length<2} onClick=${()=>setEditing('order')}>${ru()?'Изменить порядок':'Reorder'}</button></div>`}
    ${editing==='meta'&&d.mine&&html`<${ListEditor} key=${id+':'+identity} list=${d} close=${()=>setEditing(null)} saved=${()=>{setEditing(null);setN(x=>x+1);}} />`}
    ${editing==='order'&&d.mine&&html`<${ListOrderEditor} key=${id+':'+identity} list=${d} gameName=${gid=>s.games.get(gid)?.name||'#'+gid} close=${()=>{setEditing(null);setN(x=>x+1);}} saved=${confirmed=>{setDetail(confirmed);setEditing(null);}} />`}
    ${!(d.items || []).length ? html`<${Empty} text=${a('list_no_games')} />` : html`<div class="grid">${d.items.map((x) => html`<div key=${x.gameId}>
      <${GameTile} g=${s.games.get(x.gameId) || blank(x.gameId)} lib=${s.library.get(x.gameId)} />
      ${x.note && html`<p class="muted small">${x.note}</p>`}
      ${d.mine && html`<button class="link red small" disabled=${!!editing} onClick=${async () => { try { await api.removeFromList(d.id, x.gameId); setN(n + 1); } catch (e) { toast(errorText(e)); } }}>${t('remove_short')}</button>`}
    </div>`)}</div>`}
  </div>`;
}

// =============================== comments ===============================

function CommentRow({ c, showGame, changed }) {
  const s = useStore();
  const [liked, setLiked] = useState(c.liked);
  const [likes, setLikes] = useState(c.likes);
  const mine = c.userId === s.profile?.id;
  return html`<div class="card row gap top">
    <a href=${`#/user/${c.userId}`}><${Avatar} id=${c.userId} v=${c.avatarVersion} name=${c.name} size=${38} /></a>
    <div class="grow">
      <p><b>${c.name}</b> ${c.rating != null && html`<span class="pill amber">★ ${c.rating}</span>`} <span class="muted small">${ago(c.createdAt)}</span></p>
      ${showGame && c.gameId > 0 && html`<a class="cyan small" href=${`#/game/${c.gameId}`}>${c.gameName || `#${c.gameId}`}</a>`}
      <p class="pre">${c.body}</p>
      <div class="row gap">
        <button class="link" disabled=${mine} onClick=${async () => {
          const next = !liked; setLiked(next); setLikes(likes + (next ? 1 : -1));
          try { await api.setLike(c.id, next); } catch (e) { setLiked(!next); setLikes(likes); toast(errorText(e)); }
        }}>${liked ? '♥' : '♡'} ${likes}</button>
        ${mine && html`<button class="link red small" onClick=${async () => { try { await api.deleteComment(c.id); changed(); } catch (e) { toast(errorText(e)); } }}>${a('comment_delete')}</button>`}
        ${s.signedIn && s.profile?.id && !mine && html`<${ReportAction} action=${() => api.reportComment(c.id)} />`}
      </div>
    </div>
  </div>`;
}

export function GameComments({ id }) {
  const [n, setN] = useState(0);
  const [list] = useLoad(() => api.comments(id), [id, n]);
  const [text, setText] = useState('');
  const [busy, setBusy] = useState(false);
  return html`<h3>${a('comments_title')}</h3>
    <div class="row gap top"><textarea class="grow" placeholder=${a('comment_hint')} maxlength="2000" value=${text} onInput=${(e) => setText(e.target.value)}></textarea>
      <button class="btn" disabled=${!text.trim() || busy} onClick=${async () => {
        setBusy(true);
        try { await api.postComment(id, text.trim()); setText(''); setN(n + 1); } catch (e) { toast(errorText(e)); } finally { setBusy(false); }
      }}>${a('comment_send')}</button></div>
    ${list && (list.length ? list.map((c) => html`<${CommentRow} key=${c.id} c=${c} changed=${() => setN(n + 1)} />`) : html`<p class="muted small">${a('comment_empty')}</p>`)}`;
}

export function AllComments() {
  const [n, setN] = useState(0);
  const [list, err, retry] = useLoad(() => api.allComments(), [n]);
  return html`<div class="page"><h1>${t('comments')}</h1>
    ${!list ? (err ? html`<${ErrorBox} text=${err} retry=${retry} />` : html`<${Spinner} />`) : !list.length ? html`<${Empty} text=${a('feed_empty')} />`
      : list.map((c) => html`<${CommentRow} key=${c.id} c=${c} showGame changed=${() => setN(n + 1)} />`)}</div>`;
}

/** Game page: my copies and "add to a list". */
export function GameExtras({ g }) {
  const [nc, setNc] = useState(0);
  const [copies] = useLoad(() => api.gameCopies(g.id), [g.id, nc]);
  const [nl, setNl] = useState(0);
  const [lists] = useLoad(() => api.myLists(g.id), [g.id, nl]);
  const [edit, setEdit] = useState(null);
  const [creating, setCreating] = useState(false);
  return html`<div class="info">
    <div><h3>${a('collection_title')}</h3>
      <div class="list">${(copies || []).map((c) => html`<${CopyRow} key=${c.id} c=${c} onClick=${() => setEdit(c)} />`)}</div>
      <button class="btn sec small" onClick=${() => setEdit({ id: 0, gameId: g.id, platform: g.platforms?.[0] || null, region: null, hasCart: true, hasBox: false, hasManual: false, sealed: false, condition: null, price: null, currency: null, acquiredOn: null, note: null })}>+ ${a('collection_add')}</button></div>
    <div><h3>${a('list_add_to')}</h3><div class="chips wrapchips">
      ${(lists || []).map((l) => html`<${Chip} label=${`${l.hasGame ? '✓ ' : ''}${l.title}`} on=${l.hasGame} color="var(--purple)" onClick=${async () => {
        try { if (l.hasGame) await api.removeFromList(l.id, g.id); else await api.addToList(l.id, g.id); toast(a(l.hasGame ? 'list_removed' : 'list_added')); setNl(nl + 1); } catch (e) { toast(errorText(e)); }
      }} />`)}
      <${Chip} label=${`+ ${a('list_new')}`} color="var(--purple)" onClick=${() => setCreating(true)} /></div></div>
    ${edit && html`<${CopyDialog} copy=${edit} platforms=${g.platforms || []} close=${() => setEdit(null)} saved=${() => { setEdit(null); setNc(nc + 1); }} />`}
    ${creating && html`<${NewList} gameId=${g.id} close=${() => setCreating(false)} created=${() => { setCreating(false); setNl(nl + 1); toast(a('list_added')); }} />`}
  </div>`;
}

// =============================== notifications ===============================

const ROMAN = ['', 'I', 'II', 'III', 'IV', 'V', 'VI', 'VII', 'VIII', 'IX', 'X'];

function noticeText(n) {
  const p = n.payload || {};
  const name = p.name || '';
  const loc = (k) => (ru() ? p[k] : p[`${k}En`] || p[k]) || '';
  switch (n.kind) {
    case 'achievement': return a('n_achievement', `${p.title || achTitle({ code: p.code })} ${ROMAN[p.tier || 1] || ''}`, p.sp || 0);
    case 'level_up': return a('n_level_up', levelName(p.level || 1));
    case 'friend_request': case 'friend_accepted': case 'friend_declined': case 'invite_joined': case 'comment_like': case 'release': case 'release_soon':
      return a(`n_${n.kind}`, name);
    case 'season_bonus': return a('n_season_bonus', p.sp || 0);
    case 'monthly_drop': return a('n_monthly_drop', loc('name'), p.from, p.to);
    case 'holiday': return loc('text');
    case 'event_achievement': case 'quest_start': return a(`n_${n.kind}`, p.emoji || '', loc('title'));
    case 'message': return (p.count || 1) > 1 ? t('msg_many', name, p.count, p.text || '') : a('n_message', name, p.text || '');
    case 'news': return a('n_news', p.title || '');
    case 'anniversary': return a('n_anniversary', name, plural('years_count', p.years || 0));
    case 'list_like': return a('n_list_like', name, p.title || '');
    case 'comeback': return a('n_comeback', name, p.days || 0);
    case 'bingo_line': return a('n_bingo_line', p.lines || 0, p.total || 12);
    case 'bingo_full': case 'season_start': return a(`n_${n.kind}`);
    case 'season_level': return a('n_season_level', p.level || 0);
    default: return p.title || n.kind;
  }
}

function noticeHref(n) {
  const p = n.payload || {};
  switch (n.kind) {
    case 'friend_request': case 'friend_accepted': case 'friend_declined': case 'invite_joined': return p.userId ? `#/user/${p.userId}` : null;
    case 'message': return p.userId ? `#/messages/${p.userId}` : '#/messages';
    case 'news': return '#/news';
    case 'list_like': return p.listId ? `#/list/${p.listId}` : null;
    case 'comment_like': case 'release': case 'release_soon': case 'anniversary': case 'comeback': return p.gameId ? `#/game/${p.gameId}` : null;
    case 'holiday': return '#/holiday';
    case 'achievement': case 'level_up': case 'season_bonus': case 'monthly_drop': return '#/achievements';
    case 'season_level': case 'season_start': return '#/season';
    case 'bingo_line': case 'bingo_full': return '#/bingo';
    case 'event_achievement': case 'quest_start':
      return p.event ? (/^(tga|sgf)/.test(p.event) ? `#/predict/${p.event}` : `#/quest/${p.event}`) : '#/events';
    default: return null;
  }
}

export function Notifications() {
  const [n, setN] = useState(0);
  const [d, err, retry] = useLoad(() => api.notifications(), [n]);
  useEffect(() => { if (d?.unread > 0) api.readAll().then(() => update({ unread: 0 })).catch(() => {}); }, [d]);
  const clear = () => api.clearReadNotifications().then(() => setN(n + 1)).catch((e) => toast(errorText(e)));
  return html`<div class="page narrow"><div class="row gap"><h1 class="grow">${t('notifications')}</h1>
      ${(d?.items || []).some((x) => x.read) && html`<button class="btn sec small" onClick=${clear}>${t('clear_read')}</button>`}</div>
    ${!d ? (err ? html`<${ErrorBox} text=${err} retry=${retry} />` : html`<${Spinner} />`) : !(d.items || []).length ? html`<${Empty} text=${a('notifications_empty')} />`
      : html`<div class="list">${d.items.map((n) => {
        const href = noticeHref(n);
        const body = html`<span class=${`dot${n.read ? '' : ' on'}`}></span><span class="grow">${noticeText(n)}</span><span class="muted small">${ago(n.createdAt)}</span>`;
        return href ? html`<a class=${`lrow${n.read ? '' : ' me'}`} href=${href}>${body}</a>` : html`<div class=${`lrow${n.read ? '' : ' me'}`}>${body}</div>`;
      })}</div>`}
  </div>`;
}

export function pollUnread() {
  const tick = () => { if (store.signedIn) api.notifCount().then((o) => update({ unread: o.unread || 0, unreadMessages: o.messages || 0 })).catch(() => {}); };
  tick();
  return setInterval(tick, 60000);
}
