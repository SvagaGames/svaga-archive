import { html, render, useState, useEffect, useRef } from './preact.js';
import { api, VERSION } from './api.js';
import {
  a, t, ru, store, update, useStore, toast, setLang, remember, sync, refreshAll, setEntry, useRoute, go, back,
  STATUSES, statusName, STATUS_COLOR, levelName, achTitle, achDesc, achLook, errorText,
} from './core.js';
import { Spinner, ErrorBox, Empty, Chip, Cover, Avatar, GameTile, Progress } from './ui.js';
import { Season, Bingo, Events, Quest, Predict, Friends, User } from './wave2.js';
import { Quiz, Wheel, Year, Collection, Lists, ListPage, AllComments, GameComments, GameExtras, Notifications, pollUnread } from './wave3.js';
import { Messages, News, Flair, Integrations, Creator, DeleteGame } from './wave4.js';
import { isStaff, isCreator } from './core.js';
import { inTg, initData, tgUser, pending, setupTelegram, syncBackButton, haptic, askWriteAccess, confirmTg } from './tg.js';

setupTelegram();

const blank = (id) => ({ id, name: `#${id}`, platforms: [], genres: [], screenshots: [], developers: [] });

/** Loads data for a screen; returns [value, error, retry]. */
function useLoad(fn, deps) {
  const [st, setSt] = useState({ v: null, e: null });
  const [n, setN] = useState(0);
  useEffect(() => {
    let live = true;
    setSt((s) => ({ v: s.v, e: null }));
    fn().then((v) => live && setSt({ v, e: null })).catch((e) => live && setSt((s) => ({ v: s.v, e: errorText(e) })));
    return () => { live = false; };
  }, [...deps, n]);
  return [st.v, st.e, () => setN((x) => x + 1)];
}

// =============================== sign-in ===============================

function Login() {
  return inTg ? html`<${TgLogin} />` : html`<${WebLogin} />`;
}

/** Inside Telegram: a linked account signs in by itself; otherwise create one or sign in once. */
function TgLogin() {
  const [st, setSt] = useState({ phase: 'check' });
  const [tab, setTab] = useState(0);
  const [busy, setBusy] = useState(false);
  useStore();
  const check = async () => {
    setSt({ phase: 'check' });
    try {
      const r = await api.tgSignIn(initData());
      if (r === 'ok') { update({ signedIn: true }); return; }
      setSt({ phase: 'unlinked', name: r.name });
    } catch (e) { setSt({ phase: 'error', err: errorText(e) }); }
  };
  useEffect(() => { check(); }, []);
  const create = async () => {
    if (busy) return;
    setBusy(true);
    try { if ((await api.tgSignIn(initData(), true)) === 'ok') { haptic('success'); update({ signedIn: true }); go('#/library'); } } catch (e) { toast(errorText(e)); } finally { setBusy(false); }
  };
  if (st.phase === 'check') return html`<div class="login"><div class="login-box"><${Logo} /><${Spinner} /></div></div>`;
  if (st.phase === 'error') return html`<div class="login"><div class="login-box"><${Logo} /><${ErrorBox} text=${st.err} retry=${check} /></div></div>`;
  const name = st.name || tgUser()?.first_name || '';
  return html`<div class="login">
    <div class="login-box">
      <${Logo} />
      <h1>${t('tg_hello', name)}</h1>
      <p class="muted">${t('tg_unlinked')}</p>
      <div class="card col center">
        <button class="btn" disabled=${busy} onClick=${create}>${busy ? '…' : t('tg_new')}</button>
        <p class="muted small">${t('tg_new_hint')}</p>
      </div>
      <h3>${t('tg_have')}</h3>
      <p class="muted small">${t('tg_have_hint')}</p>
      <div class="row gap center wrap">
        <${Chip} label=${t('with_phone')} on=${tab === 0} onClick=${() => setTab(0)} />
        <${Chip} label=${t('with_email')} on=${tab === 1} onClick=${() => setTab(1)} />
      </div>
      <div class="card">${tab === 0 ? html`<${PhoneLogin} />` : html`<${EmailLogin} register=${false} />`}</div>
      <div class="row gap center">
        <${Chip} label="Русский" on=${ru()} onClick=${() => setLang('ru')} />
        <${Chip} label="English" on=${!ru()} onClick=${() => setLang('en')} />
      </div>
    </div>
  </div>`;
}

let tgInfoCache = null;
const loadTgInfo = () => (tgInfoCache ??= api.tgInfo().catch(() => ({ enabled: false })));

function WebLogin() {
  const [tab, setTab] = useState(0);
  const [tgi, setTgi] = useState(null);
  useEffect(() => { loadTgInfo().then(setTgi); }, []);
  useStore();
  const tgOn = Boolean(tgi?.enabled && tgi.bot);
  return html`<div class="login">
    <div class="login-box">
      <${Logo} />
      <h1>${t('login_title')}</h1>
      <p class="muted">${t('login_sub')}</p>
      <div class="row gap center wrap">
        <${Chip} label=${t('with_phone')} on=${tab === 0} onClick=${() => setTab(0)} />
        <${Chip} label=${t('with_email')} on=${tab === 1} onClick=${() => setTab(1)} />
        ${tgOn && html`<${Chip} label=${t('tg_tab')} on=${tab === 3} onClick=${() => setTab(3)} />`}
        <${Chip} label=${t('sign_up')} on=${tab === 2} onClick=${() => setTab(2)} />
      </div>
      <div class="card">${tab === 0 ? html`<${PhoneLogin} key="phone" />` : tab === 3 ? html`<${PhoneLogin} key="tg" bot=${tgi.bot} />` : html`<${EmailLogin} register=${tab === 2} />`}</div>
      <div class="row gap center">
        <${Chip} label="Русский" on=${ru()} onClick=${() => setLang('ru')} />
        <${Chip} label="English" on=${!ru()} onClick=${() => setLang('en')} />
      </div>
    </div>
  </div>`;
}

const Logo = () => html`<div class="logo"><img src="icon-192.png" alt="" /><div><b>SVAGA</b><span>ARCHIVE</span></div></div>`;

function PhoneLogin({ bot }) {
  const [code, setCode] = useState(null);
  const [err, setErr] = useState(null);
  const [expired, setExpired] = useState(false);
  const [attempt, setAttempt] = useState(0);
  useEffect(() => {
    let live = true;
    setCode(null); setErr(null); setExpired(false);
    (async () => {
      let c;
      try { c = await api.deviceStart(); } catch (e) { if (live) setErr(errorText(e)); return; }
      if (!live) return;
      setCode(c.code);
      const until = Date.now() + c.expiresIn * 1000;
      while (live && Date.now() < until) {
        await new Promise((r) => setTimeout(r, (c.interval || 3) * 1000));
        if (!live) return;
        let st = 'pending';
        try { st = await api.devicePoll(c.pollToken); } catch (e) { if (e.code === 'banned') { setErr(errorText(e)); return; } }
        if (st === 'ok') { update({ signedIn: true }); go('#/library'); return; }
        if (st === 'expired') break;
      }
      if (live) setExpired(true);
    })();
    return () => { live = false; };
  }, [attempt]);
  const link = bot && code ? `https://t.me/${bot}?start=login_${code.replace('-', '')}` : null;
  return html`<div class="col center">
    <p class="pre">${t(bot ? 'tg_steps' : 'phone_steps')}</p>
    ${err ? html`<p class="red">${err}</p><button class="btn sec" onClick=${() => setAttempt(attempt + 1)}>${t('retry')}</button>`
      : expired ? html`<p class="amber">${t('phone_expired')}</p><button class="btn" onClick=${() => setAttempt(attempt + 1)}>${t('new_code')}</button>`
      : !code ? html`<${Spinner} />`
      : bot ? html`<a class="btn tgbtn" href=${link} target="_blank" rel="noopener">✈️ ${t('tg_open')}</a><p class="muted small">${t('phone_waiting')} · ${code}</p>`
      : html`<div class="code">${code}</div><p class="muted small">${t('phone_waiting')}</p>`}
    ${!bot && html`<p class="muted small">${t('phone_hint')}</p>`}
  </div>`;
}

function EmailLogin({ register }) {
  const [email, setEmail] = useState('');
  const [password, setPassword] = useState('');
  const [nick, setNick] = useState('');
  const [busy, setBusy] = useState(false);
  const [err, setErr] = useState(null);
  const submit = async (e) => {
    e.preventDefault();
    if (busy) return;
    setBusy(true); setErr(null);
    try {
      if (register) await api.register(email, password, nick); else await api.login(email, password);
      update({ signedIn: true });
      go('#/library');
    } catch (x) { setErr(errorText(x)); } finally { setBusy(false); }
  };
  return html`<form class="col" onSubmit=${submit}>
    <input type="email" autocomplete="username" placeholder=${t('email')} value=${email} onInput=${(e) => setEmail(e.target.value)} />
    <input type="password" autocomplete=${register ? 'new-password' : 'current-password'} placeholder=${t('password')} value=${password} onInput=${(e) => setPassword(e.target.value)} />
    ${register && html`<input placeholder=${t('nick')} maxlength="40" value=${nick} onInput=${(e) => setNick(e.target.value)} />`}
    ${err && html`<p class="red">${err}</p>`}
    <button class="btn" disabled=${busy || !email || !password}>${busy ? '…' : t(register ? 'create' : 'sign_in')}</button>
    ${register && html`<p class="muted small">${t('err_password')}</p>`}
  </form>`;
}

// =============================== library ===============================

const TABS = ['all', ...STATUSES, 'fav'];
const libState = { tab: 'all', sort: 'recent', q: '' };

function Library() {
  const s = useStore();
  const [, force] = useState(0);
  const setL = (p) => { Object.assign(libState, p); force((x) => x + 1); };
  const all = [...s.library.values()];
  const inTab = (i, tb) => (tb === 'all' ? i.status || i.favorite : tb === 'fav' ? i.favorite : i.status === tb);
  const q = libState.q.trim().toLowerCase();
  let shown = all.filter((i) => inTab(i, libState.tab)).filter((i) => !q || (s.games.get(i.gameId)?.name || '').toLowerCase().includes(q));
  const name = (i) => (s.games.get(i.gameId)?.name || '~').toLowerCase();
  shown = shown.sort((x, y) => {
    switch (libState.sort) {
      case 'name': return name(x).localeCompare(name(y));
      case 'rating': return (y.rating ?? -1) - (x.rating ?? -1) || name(x).localeCompare(name(y));
      case 'year': return (s.games.get(y.gameId)?.releaseDate || '').localeCompare(s.games.get(x.gameId)?.releaseDate || '');
      default: return (y.updatedAt || '').localeCompare(x.updatedAt || '');
    }
  });
  return html`<div class="page">
    <div class="head">
      <h1>${t('library')}</h1>
      <button class="btn sec small" onClick=${() => sync()}>${s.syncing ? '…' : '⟳'}</button>
    </div>
    <p class=${`small ${s.syncError ? 'red' : 'muted'}`}>${s.syncError || (s.syncedAt ? t('synced', s.syncedAt) : '')}</p>
    <div class="chips">
      ${TABS.map((tb) => html`<${Chip} label=${`${tb === 'all' ? t('all') : tb === 'fav' ? t('fav') : statusName(tb)} ${all.filter((i) => inTab(i, tb)).length}`}
        on=${libState.tab === tb} color=${STATUS_COLOR[tb]} onClick=${() => setL({ tab: tb })} />`)}
    </div>
    <div class="row gap wrap">
      <input class="grow" type="search" placeholder=${t('lib_search')} value=${libState.q} onInput=${(e) => setL({ q: e.target.value })} />
      <div class="chips">${['recent', 'name', 'rating', 'year'].map((k) => html`<${Chip} label=${t(`sort_${k}`)} on=${libState.sort === k} color="var(--purple)" onClick=${() => setL({ sort: k })} />`)}</div>
    </div>
    ${!s.libraryLoaded && s.syncError ? html`<${ErrorBox} text=${s.syncError} retry=${sync} />`
      : !s.libraryLoaded ? html`<${Spinner} />`
      : !shown.length ? html`<${Empty} text=${q ? t('nothing') : t('lib_empty')} />`
      : html`<div class="grid">${shown.map((i) => html`<${GameTile} key=${i.gameId} g=${s.games.get(i.gameId) || blank(i.gameId)} lib=${i} />`)}</div>`}
  </div>`;
}

// =============================== catalog ===============================

const SECTIONS = ['popular', 'svaga', 'top', 'new', 'upcoming', 'retro'];
const catState = { section: 'popular', q: '', platform: null, items: [], next: 0, more: true, key: '', scroll: 0 };

function Catalog() {
  const s = useStore();
  const [, force] = useState(0);
  const [typed, setTyped] = useState(catState.q);
  const [platforms, setPlatforms] = useState([]);
  const [loading, setLoading] = useState(false);
  const [err, setErr] = useState(null);
  const sentinel = useRef(null);
  useEffect(() => { api.platforms().then((p) => setPlatforms(p.sort((x, y) => (y.games || 0) - (x.games || 0)))).catch(() => {}); }, []);
  const pending = sessionStorage.getItem('svaga.platform');
  if (pending) { sessionStorage.removeItem('svaga.platform'); catState.platform = Number(pending); catState.q = ''; }
  useEffect(() => {
    const h = setTimeout(() => { if (catState.q !== typed.trim()) { catState.q = typed.trim(); force((x) => x + 1); } }, 400);
    return () => clearTimeout(h);
  }, [typed]);
  const key = `${catState.section}|${catState.q}|${catState.platform || ''}`;
  if (catState.key !== key) Object.assign(catState, { key, items: [], next: 0, more: true });
  const load = async () => {
    if (loading || !catState.more) return;
    setLoading(true); setErr(null);
    const k = catState.key;
    try {
      const o = catState.q ? await api.search(catState.q, catState.platform, catState.next) : await api.browse(catState.section, catState.platform, catState.next);
      if (k !== catState.key) return;
      const items = o.items || [];
      remember(items);
      const seen = new Set(catState.items.map((g) => g.id));
      catState.items = [...catState.items, ...items.filter((g) => !seen.has(g.id))];
      const next = o.nextOffset ?? -1;
      catState.more = (o.hasMore ?? items.length > 0) && next > catState.next;
      catState.next = next;
    } catch (e) { setErr(errorText(e)); } finally { setLoading(false); }
  };
  useEffect(() => { if (!catState.items.length) load(); }, [key]);
  useEffect(() => {
    const el = sentinel.current;
    if (!el) return undefined;
    const io = new IntersectionObserver((es) => { if (es[0].isIntersecting) load(); }, { rootMargin: '600px' });
    io.observe(el);
    return () => io.disconnect();
  });
  const set = (p) => { Object.assign(catState, p); force((x) => x + 1); };
  return html`<div class="page">
    <div class="row gap wrap">
      <input class="grow" type="search" placeholder=${t('search')} value=${typed} onInput=${(e) => setTyped(e.target.value)} />
      <select value=${catState.platform || ''} onChange=${(e) => set({ platform: e.target.value ? Number(e.target.value) : null })}>
        <option value="">${t('all_platforms')}</option>
        ${platforms.map((p) => html`<option value=${p.id}>${p.name}</option>`)}
      </select>
    </div>
    ${!catState.q && html`<div class="chips">${SECTIONS.map((k) => html`<${Chip} label=${a(`sec_${k}`)} on=${catState.section === k} onClick=${() => set({ section: k })} />`)}</div>`}
    ${!catState.items.length && loading ? html`<${Spinner} />`
      : !catState.items.length && err ? html`<${ErrorBox} text=${err} retry=${load} />`
      : !catState.items.length && !catState.more ? html`<${Empty} text=${t('nothing')} />`
      : html`<div class="grid">${catState.items.map((g) => html`<${GameTile} key=${g.id} g=${g} lib=${s.library.get(g.id)} />`)}</div>`}
    ${catState.items.length > 0 && catState.more && html`<div ref=${sentinel} class="more muted small">${err ? html`<button class="btn sec" onClick=${load}>${t('retry')}</button>` : t('loading_more')}</div>`}
  </div>`;
}

// =============================== game page ===============================

function fmtHours(sec) {
  const h = sec / 3600;
  return h >= 10 || Number.isInteger(h) ? String(Math.round(h)) : h.toFixed(1);
}

function Game({ id }) {
  const s = useStore();
  const [g, setG] = useState(s.games.get(id) || null);
  const [err, setErr] = useState(null);
  const [summaryRu, setSummaryRu] = useState(null);
  const [similar, setSimilar] = useState([]);
  const [n, setN] = useState(0);
  useEffect(() => {
    setG(s.games.get(id) || null); setErr(null); setSummaryRu(null); setSimilar([]);
    api.game(id).then((x) => { s.games.set(id, x); setG(x); }).catch((e) => { if (!s.games.get(id)) setErr(errorText(e)); });
    if (ru()) api.translation(id, 'ru').then(setSummaryRu);
    api.similar(id).then((l) => { remember(l); setSimilar(l); });
  }, [id, n]);
  if (!g && err) return html`<div class="page"><button class="btn sec pgback" onClick=${back}>← ${t('back')}</button><${ErrorBox} text=${err} retry=${() => setN(n + 1)} /></div>`;
  if (!g) return html`<div class="page"><${Spinner} /></div>`;
  const lib = s.library.get(id);
  const sec = s.playtime.get(id) || 0;
  const text = summaryRu || g.summary;
  return html`<div class="page game">
    <button class="btn sec small pgback" onClick=${back}>← ${t('back')}</button>
    <div class="game-top">
      <${Cover} src=${g.cover} name=${g.name} cls="big" />
      <div class="grow">
        <h1>${g.name}</h1>
        <p class="muted">${[g.releaseDate?.slice(0, 4), (g.developers || []).slice(0, 2).join(', ')].filter(Boolean).join(' · ')}</p>
        <div class="row gap">
          ${g.rating != null && html`<span class="pill amber">IGDB ${g.rating}</span>`}
          ${sec > 0 && html`<span class="pill cyan">${fmtHours(sec)} ${ru() ? 'ч' : 'h'}</span>`}
        </div>
        <${Controls} id=${id} lib=${lib} sec=${sec} />
      </div>
    </div>
    ${text && html`<h3>${t('about')}</h3><p class="pre">${text}</p>`}
    <div class="info">
      ${g.platforms?.length > 0 && html`<div><h3>${t('platforms')}</h3><p>${g.platforms.join(', ')}</p></div>`}
      ${g.genres?.length > 0 && html`<div><h3>${t('genres')}</h3><p>${g.genres.join(', ')}</p></div>`}
      ${g.releaseDate && html`<div><h3>${t('released')}</h3><p>${g.releaseDate.slice(0, 10)}</p></div>`}
    </div>
    ${g.screenshots?.length > 0 && html`<h3>${t('screens')}</h3><div class="hscroll">${g.screenshots.slice(0, 12).map((u) => html`<img class="shot" src=${u} loading="lazy" alt="" />`)}</div>`}
    <${GameExtras} g=${g} />
    ${similar.length > 0 && html`<h3>${t('similar')}</h3><div class="hscroll">${similar.slice(0, 16).map((x) => html`<div class="hs-tile"><${GameTile} g=${x} lib=${s.library.get(x.id)} /></div>`)}</div>`}
    <${GameComments} id=${id} />
    <${DeleteGame} id=${id} />
  </div>`;
}

function Controls({ id, lib, sec }) {
  const [busy, setBusy] = useState(false);
  const [hours, setHours] = useState(sec > 0 ? fmtHours(sec) : '');
  const [note, setNote] = useState(lib?.note || '');
  useEffect(() => setHours(sec > 0 ? fmtHours(sec) : ''), [sec, id]);
  useEffect(() => setNote(lib?.note || ''), [lib?.note, id]);
  const send = async (f) => { setBusy(true); await setEntry(id, f); setBusy(false); };
  return html`<div class="controls">
    <div class="chips">
      ${STATUSES.map((st) => html`<${Chip} label=${statusName(st)} on=${lib?.status === st} color=${STATUS_COLOR[st]}
        onClick=${() => !busy && send({ status: lib?.status === st ? null : st })} />`)}
    </div>
    <p class="muted small">${t('my_rating')}</p>
    <div class="stars">
      ${[1, 2, 3, 4, 5, 6, 7, 8, 9, 10].map((r) => html`<button class=${`star${(lib?.rating || 0) >= r ? ' on' : ''}`}
        onClick=${() => !busy && send({ rating: lib?.rating === r ? null : r })}>${r}</button>`)}
      <button class=${`chip${lib?.favorite ? ' on' : ''}`} style="--accent:var(--pink)" onClick=${() => !busy && send({ favorite: !lib?.favorite })}>${lib?.favorite ? '♥' : '♡'} ${t('favorite')}</button>
    </div>
    <div class="row gap">
      <input class="hours" inputmode="decimal" placeholder=${t('hours')} value=${hours} onInput=${(e) => setHours(e.target.value.replace(/[^\d.,]/g, '').slice(0, 7))} />
      <button class="btn sec" onClick=${async () => {
        const h = Number(hours.replace(',', '.'));
        if (Number.isNaN(h) || h < 0) return;
        try { const r = await api.setHours(id, h); store.playtime.set(id, r.seconds); update({}); toast(t('saved')); } catch (e) { toast(errorText(e)); }
      }}>${t('save')}</button>
    </div>
    <textarea placeholder=${t('note')} maxlength="2000" value=${note} onInput=${(e) => setNote(e.target.value)}></textarea>
    <div class="row gap">
      <button class="btn sec" disabled=${note === (lib?.note || '')} onClick=${async () => { if (await setEntry(id, { note: note.trim() || null })) toast(t('saved')); }}>${t('save')}</button>
      <span class="grow"></span>
      ${lib && html`<button class="btn danger" onClick=${async () => {
        try { await api.removeFromLibrary(id); const m = new Map(store.library); m.delete(id); update({ library: m }); } catch (e) { toast(errorText(e)); }
      }}>${t('remove')}</button>`}
    </div>
  </div>`;
}

// =============================== profile and achievements ===============================

function Profile() {
  const s = useStore();
  const [ach, err, retry] = useLoad(() => api.achievements(), []);
  const p = s.profile;
  const lib = [...s.library.values()];
  const hours = Math.floor([...s.playtime.values()].reduce((x, y) => x + y, 0) / 3600);
  const level = ach?.level ?? p?.level ?? 1;
  return html`<div class="page">
    <div class="card row gap">
      ${p && html`<${Avatar} id=${p.id} v=${p.avatarVersion} name=${p.displayName || p.email} size=${84} />`}
      <div class="grow">
        <h1>${p ? p.displayName || p.email : '…'}</h1>
        <div class="row gap"><span class="pill cyan">${t('level', level)}</span><b class="purple">${levelName(level)}</b></div>
        ${ach && html`<${Progress} value=${(ach.sp - ach.levelFrom) / Math.max(1, ach.levelTo - ach.levelFrom)} />
          <p class="muted small">${ach.sp} SP · ${t('sp_next', Math.max(0, ach.levelTo - ach.sp))}</p>`}
      </div>
    </div>
    <div class="stats">
      <div class="stat"><b class="cyan">${lib.filter((i) => i.status).length}</b><span>${t('games_total')}</span></div>
      <div class="stat"><b class="green">${lib.filter((i) => i.status === 'completed').length}</b><span>${t('games_done')}</span></div>
      <div class="stat"><b class="amber">${hours}</b><span>${t('hours_total')}</span></div>
      <div class="stat"><b class="purple">${ach ? ach.items.filter((x) => x.unlockedAt).length : '…'}</b><span>${t('ach_got')}</span></div>
    </div>
    <div class="stats">
      ${STATUSES.map((st) => html`<div class="stat"><b style=${`color:${STATUS_COLOR[st]}`}>${lib.filter((i) => i.status === st).length}</b><span>${statusName(st)}</span></div>`)}
    </div>
    ${err && html`<${ErrorBox} text=${err} retry=${retry} />`}
    <a class="btn sec" href="#/achievements">${t('achievements')} →</a>
  </div>`;
}

function Achievements() {
  const [ach, err, retry] = useLoad(() => api.achievements(), []);
  const [filter, setFilter] = useState('all');
  if (!ach) return html`<div class="page">${err ? html`<${ErrorBox} text=${err} retry=${retry} />` : html`<${Spinner} />`}</div>`;
  const list = ach.items.filter((x) => !x.hidden)
    .filter((x) => (filter === 'done' ? x.unlockedAt : filter === 'progress' ? !x.unlockedAt || !x.maxed : true))
    .sort((x, y) => (Boolean(y.unlockedAt) - Boolean(x.unlockedAt)) || (y.progress / Math.max(1, y.goal)) - (x.progress / Math.max(1, x.goal)));
  return html`<div class="page">
    <div class="head"><h1>${t('achievements')}</h1><span class="muted small">${ach.items.filter((x) => x.unlockedAt).length} / ${ach.items.filter((x) => !x.hidden).length} · ${ach.sp} SP</span></div>
    <div class="chips">
      <${Chip} label=${t('all')} on=${filter === 'all'} onClick=${() => setFilter('all')} />
      <${Chip} label=${t('ach_done')} on=${filter === 'done'} onClick=${() => setFilter('done')} />
      <${Chip} label=${t('ach_progress')} on=${filter === 'progress'} onClick=${() => setFilter('progress')} />
    </div>
    <div class="ach-grid">${list.map((x) => {
      const [emoji, c1, c2] = achLook(x);
      const got = Boolean(x.unlockedAt);
      const secret = x.secret && !got;
      const tiers = x.tiers?.length || 0;
      return html`<div class=${`ach${got ? ' got' : ''}`} style=${`--c1:${c1};--c2:${c2}`}>
        <div class="ach-icon">${secret ? '🔒' : x.emoji || emoji}</div>
        <div class="grow">
          <b>${secret ? '???' : achTitle(x)}</b>
          <p class="muted small">${secret ? '' : achDesc(x)}</p>
          ${!x.maxed && !secret && html`<${Progress} value=${x.progress / Math.max(1, x.goal)} color=${c1} />
            <p class="muted small">${Math.min(x.progress, x.goal)} / ${x.goal}${tiers > 1 ? ` · ${t('tier', Math.min(x.tier + 1, tiers), tiers)}` : ''}</p>`}
          ${got && x.rarity > 0 && html`<p class="faint small">${t('rarity', x.rarity.toFixed(1))}</p>`}
        </div>
      </div>`;
    })}</div>
  </div>`;
}

// =============================== settings ===============================

function Settings() {
  const s = useStore();
  const p = s.profile;
  const file = useRef(null);
  const [nick, setNick] = useState(p?.displayName || '');
  useEffect(() => setNick(p?.displayName || ''), [p?.displayName]);
  const ios = /iPhone|iPad/.test(navigator.userAgent);
  const standalone = matchMedia('(display-mode: standalone)').matches || navigator.standalone;
  const upload = async (f) => {
    if (!f) return;
    try {
      const bmp = await createImageBitmap(f);
      const side = Math.min(bmp.width, bmp.height);
      const size = Math.min(512, side);
      const c = document.createElement('canvas');
      c.width = size; c.height = size;
      const g = c.getContext('2d');
      g.fillStyle = '#fff'; g.fillRect(0, 0, size, size);
      g.drawImage(bmp, (bmp.width - side) / 2, (bmp.height - side) / 2, side, side, 0, 0, size, size);
      const blob = await new Promise((r) => c.toBlob(r, 'image/jpeg', 0.88));
      await api.uploadAvatar(blob);
      refreshAll();
    } catch (e) { toast(errorText(e)); }
  };
  return html`<div class="page narrow">
    <h1>${t('settings')}</h1>
    ${ios && !standalone && !inTg && html`<div class="card install"><b>📲 ${t('install')}</b><p class="small">${t('install_hint')}</p></div>`}
    <h3>${t('account')}</h3>
    <div class="card col">
      <div class="row gap">
        ${p && html`<${Avatar} id=${p.id} v=${p.avatarVersion} name=${p.displayName || p.email} size=${56} />`}
        <div class="grow"><b>${p?.displayName || p?.email || ''}</b><p class="muted small">${p?.email && !p.email.endsWith('@id.svaga.invalid') ? p.email : ''}</p></div>
      </div>
      <div class="row gap wrap">
        <button class="btn sec" onClick=${() => file.current.click()}>${t('change_photo')}</button>
        ${p?.avatarVersion > 0 && html`<button class="btn danger" onClick=${async () => { try { await api.deleteAvatar(); refreshAll(); } catch (e) { toast(errorText(e)); } }}>${t('remove_photo')}</button>`}
        <input ref=${file} type="file" accept="image/*" hidden onChange=${(e) => upload(e.target.files[0])} />
      </div>
      <div class="row gap">
        <input class="grow" maxlength="40" value=${nick} placeholder=${a('profile_nick')} onInput=${(e) => setNick(e.target.value)} />
        <button class="btn sec" disabled=${!nick.trim() || nick.trim() === p?.displayName} onClick=${async () => {
          try { await api.rename(nick.trim()); refreshAll(); toast(t('saved')); } catch (e) { toast(errorText(e)); }
        }}>${t('save')}</button>
      </div>
      <p class="muted small">${t('sync_hint')}</p>
      <button class="btn danger" onClick=${async () => { await api.logout(); update({ signedIn: false, profile: null, library: new Map(), libraryLoaded: false }); }}>${t('logout')}</button>
    </div>
    <${TelegramSection} />
    <${ApproveSection} />
    <h3>${t('language')}</h3>
    <div class="chips"><${Chip} label="Русский" on=${ru()} onClick=${() => setLang('ru')} /><${Chip} label="English" on=${!ru()} onClick=${() => setLang('en')} /></div>
    <div class="card col">
      <${Logo} />
      <p>${t('version', VERSION)}</p>
      <a class="btn sec" href="https://github.com/SvagaGames/svaga-archive/releases/latest/download/SvagaArchive.apk">${t('android')}</a>
      <a class="btn sec" href="https://github.com/SvagaGames/svaga-archive/releases/download/desktop-latest/SvagaArchive-Setup.exe">${t('windows')}</a>
    </div>
  </div>`;
}

/** Telegram link and bot notifications. Outside the Mini App it only shows the state. */
function TelegramSection() {
  const [me, setMe] = useState(null);
  const [busy, setBusy] = useState(false);
  const load = () => api.tgMe().then(setMe).catch(() => setMe(null));
  useEffect(() => { load(); }, []);
  if (!me || !me.enabled) return null;
  const link = async () => {
    setBusy(true);
    try { await api.tgLink(initData()); await load(); haptic('success'); } catch (e) { toast(errorText(e)); } finally { setBusy(false); }
  };
  const toggle = async () => {
    if (busy) return;
    setBusy(true);
    try {
      const on = !me.notify;
      try { await api.tgNotify(on); } catch (e) {
        if (!(on && e.code === 'write_denied' && inTg && (await askWriteAccess()))) throw e;
        await api.tgNotify(true);
      }
      setMe({ ...me, notify: on });
      haptic('light');
    } catch (e) { toast(errorText(e)); } finally { setBusy(false); }
  };
  return html`<h3>${t('tg_title')}</h3>
    <div class="card col">
      <div class="row gap"><span style="font-size:22px">✈️</span>
        <div class="grow"><b>Telegram</b><p class=${`small ${me.linked ? 'green' : 'muted'}`}>${me.linked ? t('tg_linked', me.name || '') : t('tg_not_linked')}</p></div></div>
      ${me.linked ? html`<label class="row gap toggle"><span class="grow">${t('tg_notify')}</span>
          <input type="checkbox" checked=${me.notify} disabled=${busy} onChange=${toggle} /></label>
          <p class="muted small">${t('tg_notify_hint')}</p>`
        : inTg ? html`<button class="btn" disabled=${busy} onClick=${link}>${t('tg_link_here')}</button>`
        : html`<p class="muted small">${t('tg_only_inside')}${me.bot ? html` <a href=${`https://t.me/${me.bot}`} target="_blank" rel="noopener">@${me.bot}</a>` : ''}</p>`}
    </div>`;
}

/** Confirms a sign-in started on a computer or in a browser (the same as "Sign in on a computer" on Android). */
function ApproveSection() {
  const [code, setCode] = useState('');
  const [busy, setBusy] = useState(false);
  const clean = code.toUpperCase().replace(/[^A-Z0-9]/g, '');
  const go2 = async () => {
    setBusy(true);
    try { const r = await api.deviceApprove(clean); toast(t('approve_ok', r.name || '')); haptic('success'); setCode(''); } catch (e) { toast(errorText(e)); } finally { setBusy(false); }
  };
  return html`<h3>${t('approve_title')}</h3>
    <div class="card col">
      <p class="muted small">${t('approve_hint')}</p>
      <div class="row gap"><input class="grow code-in" maxlength="9" placeholder="XXXX-XXXX" value=${code} onInput=${(e) => setCode(e.target.value)} />
        <button class="btn" disabled=${busy || clean.length !== 8} onClick=${go2}>${t('approve_btn')}</button></div>
    </div>`;
}

// =============================== shell ===============================

// all sections (sidebar on wide screens, the "More" page on phones)
const NAV = [
  ['library', '📚', 'library'],
  ['catalog', '🔍', 'catalog'],
  ['profile', '👤', 'profile'],
  ['achievements', '🏆', 'achievements'],
  ['season', '⭐', 'season'],
  ['bingo', '🎱', 'bingo'],
  ['events', '🎉', 'events'],
  ['friends', '👥', 'friends'],
  ['quiz', '🧩', 'quiz'],
  ['wheel', '🎲', 'wheel'],
  ['year', '📊', 'year'],
  ['collection', '📦', 'collection'],
  ['lists', '📝', 'lists'],
  ['comments', '💬', 'comments'],
  ['messages', '✉️', 'messages'],
  ['news', '📰', 'news'],
  ['notifications', '🔔', 'notifications'],
  ['flair', '🎨', 'flair'],
  ['integrations', '🕹️', 'integrations'],
  ['creator', '🛡️', 'creator'],
  ['settings', '⚙️', 'settings'],
];
const navVisible = ([k]) => k !== 'creator' || isStaff();
const navLabel = (k, label) => (k === 'creator' && !isCreator() ? t('moderation') : t(label));
// bottom tabs on phones
const TABS_MOBILE = [['library', '📚', 'library'], ['catalog', '🔍', 'catalog'], ['events', '🎉', 'events'], ['profile', '👤', 'profile'], ['more', '☰', 'more']];
const MAIN_TABS = new Set(TABS_MOBILE.map((x) => x[0]));

function More() {
  return html`<div class="page narrow"><h1>${t('more')}</h1>
    <div class="list">${NAV.filter(([k]) => !MAIN_TABS.has(k)).filter(navVisible).map(([k, icon, label]) => html`<a class="lrow big" href=${`#/${k}`}><span>${icon}</span><b class="grow">${navLabel(k, label)}</b>${k === 'notifications' && store.unread > 0 ? html`<b class="count">${store.unread}</b>` : ''}${k === 'messages' && store.unreadMessages > 0 ? html`<b class="count">${store.unreadMessages}</b>` : ''}<span class="muted">›</span></a>`)}</div>
  </div>`;
}

function App() {
  const s = useStore();
  const route = useRoute();
  useEffect(() => {
    if (!s.signedIn) return undefined;
    refreshAll();
    // changes made on the phone come in every 2 minutes and when the tab comes back
    const iv = setInterval(() => sync(), 120000);
    const pu = pollUnread();
    const vis = () => { if (document.visibilityState === 'visible') sync(); };
    document.addEventListener('visibilitychange', vis);
    return () => { clearInterval(iv); clearInterval(pu); document.removeEventListener('visibilitychange', vis); };
  }, [s.signedIn]);
  // in Telegram: tie this Telegram account to the account just signed in, then confirm a pending sign-in elsewhere
  useEffect(() => {
    if (!s.signedIn || !inTg) return;
    (async () => {
      try { await api.tgLink(initData()); } catch (e) { if (e.code === 'taken') toast(t('tg_taken')); }
      const code = pending.login;
      pending.login = null;
      if (code && (await confirmTg(t('approve_ask', `${code.slice(0, 4)}-${code.slice(4)}`)))) {
        try { const r = await api.deviceApprove(code); haptic('success'); toast(t('approve_ok', r.name || '')); } catch (e) { toast(errorText(e)); }
      }
    })();
  }, [s.signedIn]);
  const isMain = !route.name || MAIN_TABS.has(route.name) || route.name === 'library';
  useEffect(() => { syncBackButton(!s.signedIn || isMain); }, [s.signedIn, isMain]);
  if (!s.signedIn) return html`<${Login} />${s.toast && html`<div class="toast">${s.toast}</div>`}`;
  let page;
  switch (route.name) {
    case 'catalog': page = html`<${Catalog} />`; break;
    case 'game': page = html`<${Game} key=${route.arg} id=${Number(route.arg)} />`; break;
    case 'profile': page = html`<${Profile} />`; break;
    case 'achievements': page = html`<${Achievements} />`; break;
    case 'settings': page = html`<${Settings} />`; break;
    case 'season': page = html`<${Season} />`; break;
    case 'bingo': page = html`<${Bingo} />`; break;
    case 'events': page = html`<${Events} />`; break;
    case 'quest': page = html`<${Quest} key=${route.arg} id=${route.arg} />`; break;
    case 'predict': page = html`<${Predict} key=${route.arg} id=${route.arg} />`; break;
    case 'friends': page = html`<${Friends} />`; break;
    case 'user': page = html`<${User} key=${route.arg} id=${route.arg} />`; break;
    case 'more': page = html`<${More} />`; break;
    case 'quiz': page = html`<${Quiz} />`; break;
    case 'wheel': page = html`<${Wheel} />`; break;
    case 'year': page = html`<${Year} />`; break;
    case 'collection': page = html`<${Collection} />`; break;
    case 'lists': page = html`<${Lists} />`; break;
    case 'list': page = html`<${ListPage} key=${route.arg} id=${route.arg} />`; break;
    case 'comments': page = html`<${AllComments} />`; break;
    case 'notifications': page = html`<${Notifications} />`; break;
    case 'messages': page = html`<${Messages} uid=${route.arg} />`; break;
    case 'news': page = html`<${News} />`; break;
    case 'flair': page = html`<${Flair} />`; break;
    case 'integrations': page = html`<${Integrations} />`; break;
    case 'creator': page = html`<${Creator} />`; break;
    default: page = html`<${Library} />`;
  }
  const section = ['game', 'quest', 'predict', 'user', 'list'].includes(route.name) ? null : route.name;
  const tabOn = (k) => section === k || (k === 'more' && section && !MAIN_TABS.has(section));
  return html`<div class="shell">
    <nav class="side">
      <${Logo} />
      ${NAV.filter(navVisible).map(([k, icon, label]) => html`<a class=${`nav${section === k ? ' on' : ''}`} href=${`#/${k}`}><span>${icon}</span>${navLabel(k, label)}${k === 'notifications' && s.unread > 0 ? html`<b class="count">${s.unread}</b>` : ''}${k === 'messages' && s.unreadMessages > 0 ? html`<b class="count">${s.unreadMessages}</b>` : ''}</a>`)}
      <span class="grow"></span>
      ${s.profile && html`<a class="me" href="#/profile"><${Avatar} id=${s.profile.id} v=${s.profile.avatarVersion} name=${s.profile.displayName || s.profile.email} size=${34} />
        <div><b>${s.profile.displayName || s.profile.email}</b><span class="muted small">${t('level', s.profile.level)}</span></div></a>`}
    </nav>
    <main>${page}</main>
    <nav class="tabs">
      ${TABS_MOBILE.map(([k, icon, label]) => html`<a class=${`tab${tabOn(k) ? ' on' : ''}`} href=${`#/${k}`} onClick=${() => haptic('light')}><span>${icon}${k === 'more' && s.unread + s.unreadMessages > 0 ? html`<b class="count">${s.unread + s.unreadMessages}</b>` : ''}</span><small>${t(label)}</small></a>`)}
    </nav>
    ${s.toast && html`<div class="toast">${s.toast}</div>`}
  </div>`;
}

document.documentElement.lang = ru() ? 'ru' : 'en';
render(html`<${App} />`, document.getElementById('app'));
if ('serviceWorker' in navigator && !inTg) navigator.serviceWorker.register('sw.js').catch(() => {});
