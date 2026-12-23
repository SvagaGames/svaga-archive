import { html, render, useState, useEffect, useRef } from './preact.js';
import { AccountSecurityCard } from './account-security.js';
import { completedPlatforms, plannedPlatforms } from './offline.js';
import { DiscoveryPanel, ReleaseFollow } from './discovery.js';
import { api, session, VERSION, sectionOpened } from './api.js';
import {
  a, t, ru, store, update, useStore, toast, setLang, remember, sync, refreshAll, setEntry, removeEntry, setHoursOffline, resolveLibraryConflict, useRoute, go, back,
  STATUSES, statusName, STATUS_COLOR, levelName, achTitle, achDesc, achLook, errorText,
} from './core.js';
import { Spinner, ErrorBox, Empty, Chip, Cover, Avatar, GameTile, Progress } from './ui.js';
import { Season, Bingo, Events, Quest, Predict, Friends, User } from './wave2.js';
import { Quiz, Wheel, Year, Collection, Lists, ListPage, AllComments, GameComments, GameExtras, Notifications, pollUnread } from './wave3.js';
import { Messages, News, Flair, Integrations, Creator, DeleteGame, CatalogCardEdit, Diary, Holiday, Festive, festiveSeason } from './wave4.js';
import { isStaff, isCreator, errLog } from './core.js';
import { SeriesBlock, SeriesPage, PlatformMap } from './series.js';
import { inTg, initData, tgUser, pending, setupTelegram, syncBackButton, haptic as tgHaptic, askWriteAccess, confirmTg } from './tg.js';
import { inMax, initData as maxInitData, maxUser, loginCode as maxLoginCode, setupMax, syncBackButton as syncMaxBackButton, haptic as maxHaptic } from './max.js';

setupTelegram();
setupMax();
const haptic = (...args) => (inMax ? maxHaptic(...args) : tgHaptic(...args));
const MAX_MANUAL_LOGOUT = 'svaga.max.manualLogout';
const TG_MANUAL_LOGOUT = 'svaga.telegram.manualLogout';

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
  return inTg ? html`<${TgLogin} />` : inMax ? html`<${MaxLogin} />` : html`<${WebLogin} />`;
}

/** Inside Telegram: a linked account signs in by itself; otherwise create one or sign in once. */
function TgLogin() {
  const [st, setSt] = useState(() => ({
    phase: localStorage.getItem(TG_MANUAL_LOGOUT) === '1' ? 'logged_out' : 'check',
  }));
  const [tab, setTab] = useState(0);
  const [busy, setBusy] = useState(false);
  useStore();
  const check = async () => {
    setSt({ phase: 'check' });
    try {
      const r = await api.tgSignIn(initData());
      if (r === 'ok') { localStorage.removeItem(TG_MANUAL_LOGOUT); update({ signedIn: true }); return; }
      setSt({ phase: 'unlinked', name: r.name });
    } catch (e) { setSt({ phase: 'error', err: errorText(e) }); }
  };
  useEffect(() => { if (st.phase === 'check') check(); }, []);
  const create = async () => {
    if (busy) return;
    setBusy(true);
    try { if ((await api.tgSignIn(initData(), true)) === 'ok') { localStorage.removeItem(TG_MANUAL_LOGOUT); haptic('success'); update({ signedIn: true }); go('#/library'); } } catch (e) { toast(errorText(e)); } finally { setBusy(false); }
  };
  const signIn = () => { localStorage.removeItem(TG_MANUAL_LOGOUT); check(); };
  if (st.phase === 'check') return html`<div class="login"><div class="login-box"><${Logo} /><${Spinner} /></div></div>`;
  if (st.phase === 'error') return html`<div class="login"><div class="login-box"><${Logo} /><${ErrorBox} text=${st.err} retry=${check} /></div></div>`;
  if (st.phase === 'logged_out') return html`<div class="login"><div class="login-box">
    <${Logo} />
    <h1>${t('tg_logged_out')}</h1>
    <button class="btn" onClick=${signIn}>${t('tg_sign_in')}</button>
    <h3>${t('tg_have')}</h3>
    <${TgHave} />
  </div></div>`;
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
      <${TgHave} />
      <div class="row gap center">
        <${Chip} label="Русский" on=${ru()} onClick=${() => setLang('ru')} />
        <${Chip} label="English" on=${!ru()} onClick=${() => setLang('en')} />
      </div>
    </div>
  </div>`;
}

/** Inside MAX: the server validates MAX WebAppData and links or creates a Svaga ID account. */
function MaxLogin() {
  const [st, setSt] = useState(() => ({
    phase: localStorage.getItem(MAX_MANUAL_LOGOUT) === '1' ? 'logged_out' : 'check',
  }));
  const [busy, setBusy] = useState(false);
  const dev = useDeviceCode();
  useStore();
  const check = async () => {
    setSt({ phase: 'check' });
    try {
      const r = await api.maxSignIn(maxInitData());
      if (r === 'ok') {
        const code = maxLoginCode();
        if (code) await api.deviceApprove(code);
        localStorage.removeItem(MAX_MANUAL_LOGOUT);
        update({ signedIn: true });
        return;
      }
      setSt({ phase: 'unlinked', name: r.name, username: r.username });
    } catch (e) { setSt({ phase: 'error', err: errorText(e) }); }
  };
  useEffect(() => { if (st.phase === 'check') check(); }, []);
  const signIn = () => {
    localStorage.removeItem(MAX_MANUAL_LOGOUT);
    check();
  };
  const create = async () => {
    if (busy) return;
    setBusy(true);
    try {
      if ((await api.maxSignIn(maxInitData(), true)) === 'ok') {
        const code = maxLoginCode();
        if (code) await api.deviceApprove(code);
        localStorage.removeItem(MAX_MANUAL_LOGOUT);
        haptic('success');
        update({ signedIn: true });
        go('#/library');
      }
    } catch (e) { toast(errorText(e)); } finally { setBusy(false); }
  };
  if (st.phase === 'check') return html`<div class="login"><div class="login-box"><${Logo} /><${Spinner} /></div></div>`;
  if (st.phase === 'error') return html`<div class="login"><div class="login-box"><${Logo} /><${ErrorBox} text=${st.err} retry=${check} /></div></div>`;
  if (st.phase === 'logged_out') return html`<div class="login"><div class="login-box">
    <${Logo} />
    <h1>${t('max_logged_out')}</h1>
    <button class="btn" onClick=${signIn}>${t('max_sign_in')}</button>
    <h3>${t('max_have')}</h3>
    <${MaxHave} dev=${dev} />
  </div></div>`;
  const name = st.name || maxUser()?.first_name || maxUser()?.username || '';
  return html`<div class="login">
    <div class="login-box">
      <${Logo} />
      <h1>${t('tg_hello', name)}</h1>
      <p class="muted">${t('max_unlinked')}</p>
      <div class="card col center">
        <button class="btn" disabled=${busy} onClick=${create}>${busy ? '…' : t('max_register')}</button>
        <p class="muted small">${t('max_register_hint')}</p>
      </div>
      <h3>${t('max_have')}</h3>
      <${MaxHave} dev=${dev} />
      <div class="row gap center">
        <${Chip} label="Русский" on=${ru()} onClick=${() => setLang('ru')} />
        <${Chip} label="English" on=${!ru()} onClick=${() => setLang('en')} />
      </div>
    </div>
  </div>`;
}

function MaxHave({ dev }) {
  const [tab, setTab] = useState(0);
  return html`<${QuickLogin} dev=${dev} />
    <div class="row gap center wrap">
      <${Chip} label=${t('with_email')} on=${tab === 0} onClick=${() => setTab(0)} />
      <${Chip} label=${t('with_phone')} on=${tab === 1} onClick=${() => setTab(1)} />
      <${Chip} label=${t('sign_up')} on=${tab === 2} onClick=${() => setTab(2)} />
    </div>
    <div class="card">${tab === 1 ? html`<${PhoneLogin} dev=${dev} />` : html`<${EmailLogin} register=${tab === 2} />`}</div>`;
}

/** Inside Telegram, for an account that already exists: Google / VK in the browser, the phone code, or e-mail. */
function TgHave() {
  const [tab, setTab] = useState(0);
  const dev = useDeviceCode();
  return html`<${QuickLogin} dev=${dev} noTg=${true} />
    <div class="row gap center wrap">
      <${Chip} label=${t('with_email')} on=${tab === 0} onClick=${() => setTab(0)} />
      <${Chip} label=${t('with_phone')} on=${tab === 1} onClick=${() => setTab(1)} />
      <${Chip} label=${t('sign_up')} on=${tab === 2} onClick=${() => setTab(2)} />
    </div>
    <div class="card">${tab === 1 ? html`<${PhoneLogin} dev=${dev} />` : html`<${EmailLogin} register=${tab === 2} />`}</div>`;
}

let tgInfoCache = null;
const loadTgInfo = () => (tgInfoCache ??= api.tgInfo().catch(() => ({ enabled: false })));
let maxInfoCache = null;
const loadMaxInfo = () => (maxInfoCache ??= api.maxInfo().catch(() => ({ enabled: false })));
let provCache = null;
const loadProviders = () => (provCache ??= api.providers().catch(() => ({ providers: [], paused: [] })));
export const providerTitle = (p) => ({ google: 'Google', vk: 'VK ID', yandex: ru() ? 'Яндекс ID' : 'Yandex ID', telegram: 'Telegram', max: 'MAX' }[p] || p);

/** One sign-in code for the whole screen: the phone, Telegram, Google and VK all confirm it; we poll until then. */
function useDeviceCode() {
  const [st, setSt] = useState({ code: null, err: null, expired: false });
  const [attempt, setAttempt] = useState(0);
  useEffect(() => {
    let live = true;
    setSt({ code: null, err: null, expired: false });
    (async () => {
      let c;
      try { c = await api.deviceStart(); } catch (e) { if (live) setSt({ code: null, err: errorText(e), expired: false }); return; }
      if (!live) return;
      setSt({ code: c.code, err: null, expired: false });
      const until = Date.now() + c.expiresIn * 1000;
      while (live && Date.now() < until) {
        await new Promise((r) => setTimeout(r, (c.interval || 3) * 1000));
        if (!live) return;
        let r = 'pending';
        try { r = await api.devicePoll(c.pollToken); } catch (e) { if (e.code === 'banned') { setSt({ code: null, err: errorText(e), expired: false }); return; } }
        if (r === 'ok') { haptic('success'); update({ signedIn: true }); go('#/library'); return; }
        if (r === 'expired') break;
      }
      if (live) setSt({ code: null, err: null, expired: true });
    })();
    return () => { live = false; };
  }, [attempt]);
  return { ...st, again: () => setAttempt((x) => x + 1) };
}

/** Google, VK and Telegram buttons; the Yandex note while it is not connected on the server. */
function QuickLogin({ dev, noTg }) {
  const [prov, setProv] = useState(null);
  const [tgi, setTgi] = useState(null);
  const [maxi, setMaxi] = useState(null);
  const [pressed, setPressed] = useState(false);
  useEffect(() => { loadProviders().then(setProv); loadTgInfo().then(setTgi); loadMaxInfo().then(setMaxi); }, []);
  if (!prov || !tgi || !maxi) return html`<div class="card"><${Spinner} /></div>`;
  const list = (prov.providers || []).filter((p) => p === 'google' || p === 'vk');
  const bot = !noTg && tgi.enabled && tgi.bot ? tgi.bot : null;
  const code = dev.code;
  const maxBot = maxi.enabled && maxi.botUsername ? maxi.botUsername : null;
  const maxLink = maxBot && code
    ? `https://max.ru/${encodeURIComponent(maxBot)}?startapp=${encodeURIComponent(`login_${code.replace(/-/g, '')}`)}`
    : null;
  const press = () => setPressed(true);
  return html`<div class="card col center">
    <b>${t('quick_title')}</b>
    ${dev.err ? html`<p class="red">${dev.err}</p><button class="btn sec" onClick=${dev.again}>${t('retry')}</button>`
      : dev.expired ? html`<p class="amber">${t('phone_expired')}</p><button class="btn" onClick=${dev.again}>${t('new_code')}</button>`
      : !code ? html`<${Spinner} />`
      : html`<div class="quick">
          ${list.map((p) => html`<a class=${`btn qbtn q-${p}`} href=${api.oauthUrl(p, code)} target="_blank" rel="noopener" onClick=${press}>${t('sign_with', providerTitle(p))}</a>`)}
          ${bot && html`<a class="btn qbtn tgbtn" href=${`https://t.me/${bot}?start=login_${code.replace('-', '')}`} target="_blank" rel="noopener" onClick=${press}>✈️ ${t('sign_with', 'Telegram')}</a>`}
          ${maxLink && html`<a class="btn qbtn maxbtn" href=${maxLink} target="_blank" rel="noopener" onClick=${press}>${t('sign_with', 'MAX')}</a>`}
        </div>`}
    ${(prov.paused || []).map((p) => html`<p class="amber small">${a('provider_off', providerTitle(p))}</p>`)}
    <p class="muted small">${pressed && code ? t('quick_wait', code) : t('quick_hint')}</p>
  </div>`;
}

function WebLogin() {
  const [tab, setTab] = useState(0);
  const dev = useDeviceCode();
  useStore();
  return html`<div class="login">
    <div class="login-box">
      <${Logo} />
      <h1>${t('login_title')}</h1>
      <p class="muted">${t('login_sub')}</p>
      <${QuickLogin} dev=${dev} />
      <h3>${t('or_other')}</h3>
      <div class="row gap center wrap">
        <${Chip} label=${t('with_email')} on=${tab === 0} onClick=${() => setTab(0)} />
        <${Chip} label=${t('with_phone')} on=${tab === 1} onClick=${() => setTab(1)} />
        <${Chip} label=${t('sign_up')} on=${tab === 2} onClick=${() => setTab(2)} />
      </div>
      <div class="card">${tab === 1 ? html`<${PhoneLogin} dev=${dev} />` : html`<${EmailLogin} register=${tab === 2} />`}</div>
      <div class="row gap center">
        <${Chip} label="Русский" on=${ru()} onClick=${() => setLang('ru')} />
        <${Chip} label="English" on=${!ru()} onClick=${() => setLang('en')} />
      </div>
    </div>
  </div>`;
}

const Logo = () => html`<div class="logo"><img src="icon-192.png" alt="" /><div><b>SVAGA</b><span>ARCHIVE</span></div></div>`;

/** The code to type in Svaga Archive on Android (Settings → "Sign in on a computer"). */
function PhoneLogin({ dev }) {
  return html`<div class="col center">
    <p class="pre">${t('phone_steps')}</p>
    ${dev.err ? html`<p class="red">${dev.err}</p><button class="btn sec" onClick=${dev.again}>${t('retry')}</button>`
      : dev.expired ? html`<p class="amber">${t('phone_expired')}</p><button class="btn" onClick=${dev.again}>${t('new_code')}</button>`
      : !dev.code ? html`<${Spinner} />`
      : html`<div class="code">${dev.code}</div><p class="muted small">${t('phone_waiting')}</p>`}
    <p class="muted small">${t('phone_hint')}</p>
  </div>`;
}

function EmailLogin({ register }) {
  const [email, setEmail] = useState('');
  const [password, setPassword] = useState('');
  const [nick, setNick] = useState('');
  const [busy, setBusy] = useState(false);
  const [err, setErr] = useState(null);
  const [forgot, setForgot] = useState(false);
  if (forgot) return html`<${Forgot} start=${email} back=${() => setForgot(false)} />`;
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
    ${register ? html`<p class="muted small">${t('err_password')}</p>` : html`<button type="button" class="link small" onClick=${() => setForgot(true)}>${t('forgot')}</button>`}
  </form>`;
}

/** Forgot password: a code to the e-mail, then a new password. */
function Forgot({ start, back: onBack }) {
  const [email, setEmail] = useState(start || '');
  const [sent, setSent] = useState(false);
  const [code, setCode] = useState('');
  const [password, setPassword] = useState('');
  const [busy, setBusy] = useState(false);
  const [err, setErr] = useState(null);
  const run = async (fn) => { setBusy(true); setErr(null); try { await fn(); } catch (x) { setErr(errorText(x)); } finally { setBusy(false); } };
  return html`<div class="col">
    <b>${t('forgot')}</b>
    <input type="email" autocomplete="username" placeholder=${t('email')} value=${email} onInput=${(e) => setEmail(e.target.value.trim())} />
    ${!sent ? html`<p class="muted small">${t('forgot_hint')}</p>
        <button class="btn" disabled=${busy || !email.includes('@')} onClick=${() => run(async () => { await api.forgot(email); setSent(true); })}>${t('forgot_send')}</button>`
      : html`<p class="muted small">${t('forgot_sent')}</p>
        <input inputmode="numeric" maxlength="6" placeholder=${t('ec_code')} value=${code} onInput=${(e) => setCode(e.target.value.replace(/\D/g, ''))} />
        <input type="password" autocomplete="new-password" placeholder=${t('forgot_new')} value=${password} onInput=${(e) => setPassword(e.target.value)} />
        <button class="btn" disabled=${busy || code.length !== 6 || password.length < 8} onClick=${() => run(async () => {
          await api.reset(email, code, password); await api.login(email, password); update({ signedIn: true }); go('#/library'); })}>${t('forgot_save')}</button>`}
    ${err && html`<p class="red">${err}</p>`}
    <button class="link small" onClick=${onBack}>← ${t('back')}</button></div>`;
}

// =============================== library ===============================

const TABS = ['all', ...STATUSES, 'fav'];
const libState = { tab: 'all', sort: 'recent', q: '' };

function LibraryConflict({ conflict, busy, game }) {
  const { mutation, server } = conflict;
  const labels = { status: ru() ? 'Статус' : 'Status', rating: ru() ? 'Оценка' : 'Rating',
    note: ru() ? 'Заметка' : 'Note', favorite: ru() ? 'Избранное' : 'Favorite',
    completedOn: ru() ? 'Платформы прохождения' : 'Completed on', plannedOn: ru() ? 'Буду играть на' : 'Plan to play on' };
  const show = value => Array.isArray(value) ? value.join(', ') || '—'
    : value == null || value === '' ? '—' : typeof value === 'boolean' ? (value ? '✓' : '✗') : String(value);
  const fields = mutation.kind === 'remove' ? Object.keys(labels) : Object.keys(labels).filter(k => Object.hasOwn(mutation.fields || {}, k));
  return html`<div class="card">
    <h3>${ru() ? 'Конфликт синхронизации' : 'Sync conflict'} · ${game?.name || '#' + mutation.gameId}</h3>
    <p class="small muted">${ru() ? 'Запись изменилась на другом устройстве. Проверь варианты.' : 'The record changed on another device. Review both versions.'}</p>
    ${mutation.kind === 'remove' && html`<p>${ru() ? 'Локальное действие: удалить запись' : 'Local action: remove entry'}</p>`}
    ${!server && html`<p>${ru() ? 'На сервере записи нет' : 'No server entry'}</p>`}
    ${fields.map(k => html`<p key=${k} class="small"><strong>${labels[k]}</strong> · ${ru() ? 'Сервер' : 'Server'}: ${show(k === 'completedOn' ? completedPlatforms(server) : server?.[k])}
      ${mutation.kind !== 'remove' && html`<br/>${ru() ? 'Локально' : 'Local'}: ${show(mutation.fields[k])}`}</p>`)}
    <div class="row gap wrap">
      <button class="btn sec" disabled=${busy} onClick=${() => resolveLibraryConflict('server', mutation.id)}>${ru() ? 'Оставить серверную' : 'Keep server version'}</button>
      <button class="btn" disabled=${busy} onClick=${() => resolveLibraryConflict('local', mutation.id)}>${ru() ? 'Применить моё изменение' : 'Apply my change'}</button>
    </div>
  </div>`;
}

function Library() {
  const s = useStore();
  const [, force] = useState(0);
  const setL = (p) => { Object.assign(libState, p); force((x) => x + 1); };
  const all = [...s.library.values()];
  const inTab = (i, tb) => (tb === 'all' ? i.status || i.favorite : tb === 'fav' ? i.favorite : i.status === tb || (tb === 'backlog' && plannedPlatforms(i).length > 0));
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
    ${s.pendingSync > 0 && html`<p class="small muted">${a('offline_pending', s.pendingSync)}</p>`}
    ${s.libraryConflict && html`<${LibraryConflict} conflict=${s.libraryConflict} busy=${s.syncing} game=${s.games.get(s.libraryConflict.mutation.gameId)} />`}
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
      : html`<div class="grid">${shown.map((i) => html`<${GameTile} key=${i.gameId} g=${s.games.get(i.gameId) || blank(i.gameId)} lib=${libState.tab==='backlog' && plannedPlatforms(i).length ? {...i,status:'backlog'} : i} />`)}</div>`}
  </div>`;
}

// =============================== catalog ===============================

const SECTIONS = ['popular', 'svaga', 'top', 'new', 'upcoming', 'retro'];
const catState = { section: 'popular', q: '', platform: null, items: [], next: 0, more: true, key: '', scroll: 0 };

function Catalog() {
  const s = useStore();
  const [mode,setMode] = useState('catalog');
  return html`<div>
    <div class="page chips">${[['catalog',ru()?'Каталог':'Catalog'],['calendar',ru()?'Релизы':'Releases'],['anniversary',ru()?'В этот день':'On this day'],['recommendations',ru()?'Рекомендации':'Recommendations']].map(([id,label])=>html`<${Chip} label=${label} on=${mode===id} onClick=${()=>setMode(id)} />`)}</div>
    ${mode==='catalog'?html`<${CatalogGrid} />`:html`<div class="page"><${DiscoveryPanel} key=${mode+':'+session.revision()} mode=${mode} /></div>`}
  </div>`;
}

function CatalogGrid() {
  const s = useStore();
  const [, force] = useState(0);
  const [typed, setTyped] = useState(catState.q);
  const [hideAdded, setHideAdded] = useState(() => localStorage.getItem('svaga.hideAdded') === '1');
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
  const visibleItems = catState.items.filter((g) => !hideAdded || !s.library.get(g.id)?.status);
  const toggleHideAdded = () => {
    const next = !hideAdded;
    setHideAdded(next);
    localStorage.setItem('svaga.hideAdded', next ? '1' : '0');
  };
  return html`<div class="page">
    <div class="row gap wrap">
      <input class="grow" type="search" placeholder=${t('search')} value=${typed} onInput=${(e) => setTyped(e.target.value)} />
      <select value=${catState.platform || ''} onChange=${(e) => set({ platform: e.target.value ? Number(e.target.value) : null })}>
        <option value="">${t('all_platforms')}</option>
        ${platforms.map((p) => html`<option value=${p.id}>${p.name}</option>`)}
      </select>
    </div>
    <div class="chips">
      ${!catState.q && SECTIONS.map((k) => html`<${Chip} label=${a(`sec_${k}`)} on=${catState.section === k} onClick=${() => set({ section: k })} />`)}
      <${Chip} label=${a('hide_added')} on=${hideAdded} onClick=${toggleHideAdded} />
    </div>
    ${!catState.items.length && loading ? html`<${Spinner} />`
      : !catState.items.length && err ? html`<${ErrorBox} text=${err} retry=${load} />`
      : !catState.items.length && !catState.more ? html`<${Empty} text=${t('nothing')} />`
      : visibleItems.length ? html`<div class="grid">${visibleItems.map((g) => html`<${GameTile} key=${g.id} g=${g} lib=${s.library.get(g.id)} />`)}</div>`
      : catState.items.length ? html`<${Empty} text=${t('nothing')} />` : ''}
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
        <${Controls} id=${id} lib=${lib} sec=${sec} platforms=${g.platforms||[]} />
        <${ReleaseFollow} key=${id+':'+session.revision()} id=${id} />
      </div>
    </div>
    ${text && html`<h3>${t('about')}</h3><p class="pre">${text}</p>`}
    <div class="info">
      ${g.platforms?.length > 0 && html`<div><h3>${t('platforms')}</h3><p>${g.platforms.join(', ')}</p></div>`}
      ${g.genres?.length > 0 && html`<div><h3>${t('genres')}</h3><p>${g.genres.join(', ')}</p></div>`}
      ${g.releaseDate && html`<div><h3>${t('released')}</h3><p>${g.releaseDate.slice(0, 10)}</p></div>`}
    </div>
    ${g.screenshots?.length > 0 && html`<h3>${t('screens')}</h3><div class="hscroll">${g.screenshots.slice(0, 12).map((u) => html`<img class="shot" src=${u} loading="lazy" alt="" />`)}</div>`}
    <${SeriesBlock} key=${`s${id}`} id=${id} />
    <${GameExtras} g=${g} />
    ${similar.length > 0 && html`<h3>${t('similar')}</h3><div class="hscroll">${similar.slice(0, 16).map((x) => html`<div class="hs-tile"><${GameTile} g=${x} lib=${s.library.get(x.id)} /></div>`)}</div>`}
    <${GameComments} id=${id} />
    <${CatalogCardEdit} key=${id} game=${g} changed=${()=>setN(v=>v+1)} />
    <${DeleteGame} id=${id} />
  </div>`;
}

function Controls({ id, lib, sec, platforms = [] }) {
  const [busy, setBusy] = useState(false);
  const [hours, setHours] = useState(sec > 0 ? fmtHours(sec) : '');
  const [note, setNote] = useState(lib?.note || '');
  const [showPlans,setShowPlans] = useState(false);
  useEffect(()=>setShowPlans(false),[id]);
  useEffect(() => setHours(sec > 0 ? fmtHours(sec) : ''), [sec, id]);
  useEffect(() => setNote(lib?.note || ''), [lib?.note, id]);
  const send = async (f) => { setBusy(true); await setEntry(id, f); setBusy(false); };
  return html`<div class="controls">
    <div class="chips">
      ${STATUSES.map((st) => html`<${Chip} label=${statusName(st)} on=${lib?.status === st} color=${STATUS_COLOR[st]}
        onClick=${() => !busy && send({ status: lib?.status === st ? null : st })} />`)}
    </div>
    ${lib?.status === 'completed' && html`<p class="muted small">${ru()?'Платформы прохождения':'Completed on'}</p>
      <div class="chips">${[...new Set([...platforms,...completedPlatforms(lib)])].filter(p=>typeof p==='string'&&p.trim()&&p.length<=80).map(p=>{
        const selected=completedPlatforms(lib),on=selected.includes(p);
        return html`<${Chip} key=${p} label=${p} on=${on} onClick=${()=>{const next=on?selected.filter(x=>x!==p):[...selected,p];if(!busy&&next.length<=12)send({completedOn:next});}} />`;
      })}
      ${completedPlatforms(lib).length>0&&html`<button class="btn sec small" disabled=${busy} onClick=${()=>send({completedOn:[]})}>${ru()?'Очистить':'Clear'}</button>`}</div>`}
    ${lib?.status === 'completed' && completedPlatforms(lib).length > 0 && html`<div>
      <p class="muted small">${ru()?'Будете проходить игру снова или на других платформах?':'Play again or on another platform?'}</p>
      <div class="chips">
        <${Chip} label=${ru()?'Да':'Yes'} on=${showPlans||plannedPlatforms(lib).length>0} onClick=${()=>setShowPlans(true)} />
        <${Chip} label=${ru()?'Нет':'No'} on=${!showPlans&&!plannedPlatforms(lib).length} onClick=${()=>{if(!busy){setShowPlans(false);if(plannedPlatforms(lib).length)send({plannedOn:[]});}}} />
      </div>
      ${(showPlans||plannedPlatforms(lib).length>0)&&html`<p class="muted small">${ru()?'Буду играть':'Plan to play'}</p>
        <div class="chips">${[...new Set([...platforms,...plannedPlatforms(lib),...completedPlatforms(lib)])].filter(p=>typeof p==='string'&&p.trim()&&p.length<=80).map(p=>{
          const plans=plannedPlatforms(lib),on=plans.includes(p);
          return html`<${Chip} key=${p} label=${p+(completedPlatforms(lib).includes(p)?(ru()?' · повторно':' · replay'):'')} on=${on} onClick=${()=>{const next=on?plans.filter(x=>x!==p):[...plans,p];if(!busy&&next.length<=12)send({plannedOn:next});}} />`;
        })}</div>
        ${plannedPlatforms(lib).map(p=>html`<div class="row gap" key=${p}><span class="grow small">${p}</span><button class="btn sec small" disabled=${busy||(!completedPlatforms(lib).includes(p)&&completedPlatforms(lib).length>=12)} onClick=${()=>send({completedOn:[...new Set([...completedPlatforms(lib),p])],plannedOn:plannedPlatforms(lib).filter(x=>x!==p)})}>${ru()?'Пройдено':'Completed'}</button></div>`)}
      `}
    </div>`}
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
        if (await setHoursOffline(id, h)) toast(t('saved'));
      }}>${t('save')}</button>
    </div>
    <textarea placeholder=${t('note')} maxlength="2000" value=${note} onInput=${(e) => setNote(e.target.value)}></textarea>
    <div class="row gap">
      <button class="btn sec" disabled=${note === (lib?.note || '')} onClick=${async () => { if (await setEntry(id, { note: note.trim() || null })) toast(t('saved')); }}>${t('save')}</button>
      <span class="grow"></span>
      ${lib && html`<button class="btn danger" onClick=${async () => {
        if (await removeEntry(id)) toast(t('saved'));
      }}>${t('remove')}</button>`}
    </div>
  </div>`;
}

// =============================== profile and achievements ===============================

function InviteCard(){
  const [open,setOpen]=useState(false);
  return html`<div class="card"><button class="btn sec" onClick=${()=>setOpen(!open)}>${ru()?'Пригласить друга':'Invite a friend'}</button>${open&&html`<${InviteDetails} />`}</div>`;
}
function InviteDetails(){
  const [d,err,retry]=useLoad(()=>api.invite(),[]);
  const [code,setCode]=useState(''),[busy,setBusy]=useState(false);
  const redeem=async()=>{if(busy)return;setBusy(true);try{await api.redeemInvite(code);setCode('');retry();toast(ru()?'Приглашение принято':'Invite accepted');}catch(e){toast(errorText(e));}finally{setBusy(false);}};
  if(err)return html`<${ErrorBox} text=${err} retry=${retry}/>`;
  if(!d)return html`<${Spinner}/>`;
  return html`<div class="col"><h3>${d.code}</h3><input readonly value=${d.link} onClick=${e=>e.target.select()}/>
  <button class="btn sec" onClick=${async()=>{try{await navigator.clipboard.writeText(d.link);toast(ru()?'Скопировано':'Copied');}catch(e){toast(errorText(e));}}}>${ru()?'Копировать ссылку':'Copy link'}</button>
  <p>${ru()?'Приглашено: ':'Invited: '}${d.invited}</p>
  ${d.invitedBy&&html`<p>${ru()?'Пригласил: ':'Invited by: '}${d.invitedBy}</p>`}
  ${d.canRedeem&&html`<input maxlength="6" value=${code} onInput=${e=>setCode(e.target.value.toUpperCase())}/><button class="btn" disabled=${busy||!/^[A-Z0-9]{6}$/.test(code)} onClick=${redeem}>${ru()?'Принять приглашение':'Redeem invite'}</button>`}</div>`;
}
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
    <${InviteCard} />
    <${DayStats} />
    <${PlatformMap} />
    <${MyEvents} />
  </div>`;
}

const dayName = (iso) => new Date(`${iso}T12:00:00`).toLocaleDateString(ru() ? 'ru-RU' : 'en-GB', { day: 'numeric', month: 'long' });
const isoDay = (d) => `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, '0')}-${String(d.getDate()).padStart(2, '0')}`;

/** " · в игре 1 ч 30 мин" for a day with time logged. */
const played = (sec) => {
  const n = Number(sec) || 0;
  if (n < 60) return '';
  const h = Math.floor(n / 3600); const m = Math.floor((n % 3600) / 60);
  return ' · ' + (h && m ? a('act_time_hm', h, m) : h ? a('act_time_h', h) : a('act_time_m', m));
};

/** Daily statistics: a square per day; a tap tells what it was — games, friends, comments, likes. */
function DayStats() {
  const [days] = useLoad(() => api.activity(182), []);
  const [picked, setPicked] = useState(null);
  if (!days) return null;
  const by = new Map(days.map((d) => [d.day, d]));
  const max = Math.max(1, ...days.map((d) => d.count));
  const today = new Date();
  const monday = new Date(today); monday.setDate(today.getDate() - ((today.getDay() + 6) % 7) - 25 * 7);
  const weeks = [];
  for (let w = 0; w < 26; w++) {
    const col = [];
    for (let d = 0; d < 7; d++) {
      const x = new Date(monday); x.setDate(monday.getDate() + w * 7 + d);
      col.push(x);
    }
    weeks.push(col);
  }
  const p = picked && by.get(picked);
  return html`<h3>${t('day_stats')}</h3>
    <div class="card col">
      <div class="heat">${weeks.map((col) => html`<div class="heat-col">${col.map((x) => {
        const k = isoDay(x);
        const n = by.get(k)?.count || 0;
        if (x > today) return html`<span class="hc future"></span>`;
        return html`<button class=${`hc${k === picked ? ' on' : ''}`} title=${k}
          style=${n ? `background:rgba(61,220,132,${0.3 + 0.7 * Math.min(1, n / max)})` : ''} onClick=${() => setPicked(k === picked ? null : k)}></button>`;
      })}</div>`)}</div>
      <p class="small">${!picked ? html`<span class="muted">${a('act_tap_hint')}</span>`
        : !p || !p.count ? a('act_day_empty', dayName(picked))
        : a('act_day', dayName(picked), p.library || 0, p.friends || 0, p.comments || 0, p.likes || 0) + played(p.seconds)}</p>
    </div>`;
}

/** My events: library changes together with new friends, comments and likes, newest first. */
function MyEvents() {
  const s = useStore();
  const [social] = useLoad(async () => {
    const ev = await api.myEvents(20);
    const missing = [...new Set(ev.map((e) => e.gameId).filter((id) => id && !store.games.has(id)))];
    if (missing.length) remember(await api.gamesByIds(missing).catch(() => []));
    return ev;
  }, []);
  const lib = [...s.library.values()].filter((i) => i.status || i.favorite).sort((x, y) => (y.updatedAt || '').localeCompare(x.updatedAt || '')).slice(0, 8);
  const all = [...lib.map((i) => ({ at: i.updatedAt, lib: i })), ...(social || []).map((e) => ({ at: e.at, ev: e }))]
    .sort((x, y) => new Date(y.at || 0) - new Date(x.at || 0)).slice(0, 10);
  const when = (at) => (at ? new Date(at).toLocaleDateString(ru() ? 'ru-RU' : 'en-GB', { day: 'numeric', month: 'short' }) : '');
  const gname = (id) => s.games.get(id)?.name || `#${id}`;
  return html`<h3>${t('my_events')}</h3>
    ${!all.length ? html`<p class="muted small">${t('ev_empty')}</p>` : html`<div class="list">${all.map((x) => {
      if (x.lib) {
        const g = s.games.get(x.lib.gameId);
        return html`<a class="lrow" href=${`#/game/${x.lib.gameId}`}><span class="muted small ev-d">${when(x.at)}</span>
          <${Cover} src=${g?.cover} name=${g?.name} cls="ev-c" />
          <span class="grow"><b>${g?.name || `#${x.lib.gameId}`}</b><br /><span class="small" style=${`color:${STATUS_COLOR[x.lib.status] || 'var(--pink)'}`}>${x.lib.status ? statusName(x.lib.status) : '♥'}</span>${x.lib.rating ? html` <span class="small cyan">★ ${x.lib.rating}</span>` : ''}</span></a>`;
      }
      const e = x.ev;
      const [icon, title, href] = {
        friend: ['👥', a('myev_friend', e.name || ''), e.userId ? `#/user/${e.userId}` : '#/friends'],
        comment: ['💬', a('myev_comment', gname(e.gameId)), `#/game/${e.gameId}`],
        news_comment: ['💬', a('myev_news_comment', e.name || ''), '#/news'],
        like_comment: ['❤️', a('myev_like_comment', e.name || '', gname(e.gameId)), `#/game/${e.gameId}`],
        like_list: ['❤️', a('myev_like_list', e.name || ''), e.ref ? `#/list/${e.ref}` : '#/lists'],
        like_news: ['❤️', a('myev_like_news', e.name || ''), '#/news'],
      }[e.kind] || ['•', e.kind, null];
      const g = (e.kind === 'comment' || e.kind === 'like_comment') ? s.games.get(e.gameId) : null;
      return html`<a class="lrow" href=${href}><span class="muted small ev-d">${when(x.at)}</span>
        ${g ? html`<${Cover} src=${g.cover} name=${g.name} cls="ev-c" />` : html`<span class="ev-c ev-i">${icon}</span>`}
        <span class="grow"><b>${title}</b>${e.text ? html`<br /><span class="small muted">«${e.text}»</span>` : ''}</span></a>`;
    })}</div>`}`;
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
    ${ios && !standalone && !inTg && !inMax && html`<div class="card install"><b>📲 ${t('install')}</b><p class="small">${t('install_hint')}</p></div>`}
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
      <button class="btn danger" onClick=${async () => {
        if (inMax) localStorage.setItem(MAX_MANUAL_LOGOUT, '1');
        if (inTg) localStorage.setItem(TG_MANUAL_LOGOUT, '1');
        await api.logout();
        if (!session.get().access) update({ signedIn: false, profile: null, library: new Map(), libraryLoaded: false });
      }}>${t('logout')}</button>
    </div>
    <${SvagaIdSection} />
    <${AccountSecurityCard} />
    <${TelegramSection} />
    <${ApproveSection} />
    <${FeedbackForm} />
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

/** Shown until the e-mail of the account is confirmed with the code from the letter. */
function EmailConfirm() {
  const p = useStore().profile;
  const [code, setCode] = useState('');
  const [busy, setBusy] = useState(false);
  if (!p || p.emailVerified !== false || !p.mailOn) return null;
  const ok = async () => {
    setBusy(true);
    try { await api.emailConfirm(code.trim()); toast(t('ec_done')); haptic('success'); update({ profile: { ...p, emailVerified: true } }); refreshAll(); }
    catch (e) { toast(errorText(e)); } finally { setBusy(false); }
  };
  const again = async () => { try { await api.emailSendCode(); toast(t('ec_sent')); } catch (e) { toast(errorText(e)); } };
  return html`<div class="card warn col" style="margin-bottom:16px">
    <b>${t('ec_title')}</b><p class="small">${t('ec_text').replace('%s', p.email)}</p>
    <div class="row gap wrap"><input class="grow" inputmode="numeric" maxlength="6" placeholder=${t('ec_code')} value=${code} onInput=${(e) => setCode(e.target.value.replace(/\D/g, ''))} />
      <button class="btn" disabled=${busy || code.length !== 6} onClick=${ok}>${t('ec_ok')}</button></div>
    <div class="row gap wrap small"><button class="link" onClick=${again}>${t('ec_again')}</button><span class="muted">${t('ec_spam')}</span></div></div>`;
}

/** A bug report or an idea straight to the creator. */
function FeedbackForm() {
  const [kind, setKind] = useState('bug');
  const [text, setText] = useState('');
  const [withLog, setWithLog] = useState(true);
  const [busy, setBusy] = useState(false);
  const send = async () => {
    setBusy(true);
    try {
      await api.feedback(kind, text.trim(), withLog && kind === 'bug' ? errLog.join('\n') : undefined);
      setText(''); toast(t('fb_sent')); haptic('success');
    } catch (e) { toast(errorText(e)); } finally { setBusy(false); }
  };
  return html`<h3>${t('fb_title')}</h3>
    <div class="card col">
      <p class="muted small">${t('fb_hint')}</p>
      <div class="chips">${['bug', 'idea', 'other'].map((k) => html`<${Chip} label=${t(`fb_${k}`)} on=${kind === k} onClick=${() => setKind(k)} />`)}</div>
      <textarea rows="4" maxlength="3000" placeholder=${t('fb_text')} value=${text} onInput=${(e) => setText(e.target.value)}></textarea>
      ${kind === 'bug' && html`<label class="row gap small"><input type="checkbox" checked=${withLog} onChange=${(e) => setWithLog(e.target.checked)} />${t('fb_log')}</label>`}
      <button class="btn" disabled=${busy || text.trim().length < 5} onClick=${send}>${t('fb_send')}</button>
    </div>`;
}

/** Google, VK, Telegram and MAX linked to the account (Svaga ID), plus the Yandex note while it is off on the server. */
function SvagaIdSection() {
  const [ids, setIds] = useState(null);
  const [prov, setProv] = useState(null);
  const [tgi, setTgi] = useState(null);
  const [maxi, setMaxi] = useState(null);
  const [urls, setUrls] = useState({});
  const [wait, setWait] = useState(false);
  const [n, setN] = useState(0);
  const load = () => api.identities().then(setIds).catch(() => {});
  useEffect(() => {
    load(); loadProviders().then(setProv); loadTgInfo().then(setTgi); loadMaxInfo().then(setMaxi);
    // back from the sign-in window: see what got linked
    const f = () => { if (document.visibilityState === 'visible') { load(); setN((x) => x + 1); } };
    document.addEventListener('visibilitychange', f);
    addEventListener('focus', f);
    return () => { document.removeEventListener('visibilitychange', f); removeEventListener('focus', f); };
  }, []);
  // links are made in advance: a new window may only open right in the tap
  useEffect(() => {
    if (!ids || !prov || !tgi || !maxi) return;
    const linked = new Set(ids.items.map((i) => i.provider));
    const jobs = (prov.providers || []).filter((p) => (p === 'google' || p === 'vk') && !linked.has(p))
      .map((p) => api.identityLinkUrl(p).then((u) => [p, u]).catch(() => [p, null]));
    if (tgi.enabled && tgi.bot && !linked.has('telegram') && !inTg) jobs.push(api.tgLinkUrl().then((u) => ['telegram', u]).catch(() => ['telegram', null]));
    Promise.all(jobs).then((r) => setUrls(Object.fromEntries(r)));
  }, [ids, prov, tgi, maxi, n]);
  if (!ids || !prov || !tgi || !maxi) return null;
  const linked = new Map(ids.items.map((i) => [i.provider, i]));
  const rows = ['google', 'vk', 'telegram', 'max'].filter((p) => linked.has(p)
    || (p === 'telegram' ? tgi.enabled : p === 'max' ? maxi.enabled : (prov.providers || []).includes(p)));
  const unlink = async (p) => { try { await api.unlinkIdentity(p); load(); } catch (e) { toast(errorText(e)); } };
  const linkHere = async () => { try { await api.tgLink(initData()); haptic('success'); load(); } catch (e) { toast(errorText(e)); } };
  const linkMaxHere = async () => { try { await api.maxLink(maxInitData()); haptic('success'); load(); } catch (e) { toast(errorText(e)); } };
  return html`<h3>${t('svaga_id')}</h3>
    <div class="card col">
      <p class="muted small">${t('svaga_id_hint')}</p>
      <div class="lrow"><span class="grow"><b>${t('email_pass')}</b><br /><span class="small muted">${ids.hasPassword ? t('has_pass') : t('no_pass')}</span></span></div>
      ${rows.map((p) => {
        const it = linked.get(p);
        return html`<div class="lrow"><span class="grow"><b>${providerTitle(p)}</b><br />
          <span class=${`small ${it ? 'green' : 'muted'}`}>${it ? it.name || it.email || t('linked_ok') : t('not_linked')}</span></span>
          ${it ? html`<button class="btn danger small" onClick=${() => unlink(p)}>${t('unlink')}</button>`
            : p === 'telegram' && inTg ? html`<button class="btn small" onClick=${linkHere}>${t('link')}</button>`
            : p === 'max' && inMax ? html`<button class="btn small" onClick=${linkMaxHere}>${t('link')}</button>`
            : p === 'max' ? html`<span class="small muted">${t('max_only_inside')}</span>`
            : urls[p] ? html`<a class="btn small" href=${urls[p]} target="_blank" rel="noopener" onClick=${() => setWait(true)}>${t('link')}</a>`
            : html`<${Spinner} />`}</div>`;
      })}
      ${(prov.paused || []).map((p) => html`<p class="amber small">${a('provider_off', providerTitle(p))}</p>`)}
      ${wait && html`<p class="muted small">${t('link_wait')}</p>`}
    </div>`;
}

/** Bot notifications for a linked Telegram account. */
function TelegramSection() {
  const [me, setMe] = useState(null);
  const [busy, setBusy] = useState(false);
  const load = () => api.tgMe().then(setMe).catch(() => setMe(null));
  useEffect(() => {
    load();
    const f = () => { if (document.visibilityState === 'visible') load(); };
    document.addEventListener('visibilitychange', f);
    return () => document.removeEventListener('visibilitychange', f);
  }, []);
  if (!me || !me.enabled || !me.linked) return null;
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
        <div class="grow"><b>Telegram</b><p class="small green">${t('tg_linked', me.name || '')}</p></div></div>
      <label class="row gap toggle"><span class="grow">${t('tg_notify')}</span>
        <input type="checkbox" checked=${me.notify} disabled=${busy} onChange=${toggle} /></label>
      <p class="muted small">${t('tg_notify_hint')}</p>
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
  ['diary', '📔', 'diary'],
  ['holiday', '🎄', 'holiday'],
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
const navVisible = ([k]) => (k !== 'creator' || isStaff()) && (k !== 'holiday' || festiveSeason());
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
  useEffect(() => sectionOpened(route.name), [route.name]);
  useEffect(() => {
    if (!s.signedIn) return undefined;
    refreshAll();
    // changes made on the phone come in every 2 minutes and when the tab comes back
    const retry = () => store.profile ? sync() : refreshAll();
    const iv = setInterval(retry, 120000);
    const pu = pollUnread();
    const vis = () => { if (document.visibilityState === 'visible') retry(); };
    const online = () => refreshAll();
    document.addEventListener('visibilitychange', vis);
    window.addEventListener('online', online);
    return () => {
      clearInterval(iv); clearInterval(pu);
      document.removeEventListener('visibilitychange', vis);
      window.removeEventListener('online', online);
    };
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
  useEffect(() => {
    syncBackButton(!s.signedIn || isMain);
    syncMaxBackButton(!s.signedIn || isMain);
  }, [s.signedIn, isMain]);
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
    case 'diary': page = html`<${Diary} />`; break;
    case 'holiday': page = html`<${Holiday} />`; break;
    case 'collection': page = html`<${Collection} />`; break;
    case 'lists': page = html`<${Lists} />`; break;
    case 'series': page = html`<${SeriesPage} key=${route.arg} id=${route.arg} />`; break;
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
    <main><${EmailConfirm} />${page}</main>
    <nav class="tabs">
      ${TABS_MOBILE.map(([k, icon, label]) => html`<a class=${`tab${tabOn(k) ? ' on' : ''}`} href=${`#/${k}`} onClick=${() => haptic('light')}><span>${icon}${k === 'more' && s.unread + s.unreadMessages > 0 ? html`<b class="count">${s.unread + s.unreadMessages}</b>` : ''}</span><small>${t(label)}</small></a>`)}
    </nav>
    ${s.toast && html`<div class="toast">${s.toast}</div>`}
    <${Festive} />
  </div>`;
}

document.documentElement.lang = ru() ? 'ru' : 'en';
render(html`<${App} />`, document.getElementById('app'));
if ('serviceWorker' in navigator) navigator.serviceWorker.register('sw.js').catch(() => {});
