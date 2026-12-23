import { html, useState, useEffect } from './preact.js';
import { api, session } from './api.js';
import { ProfileExtras } from './profile-extras.js';
import {
  a, t, ru, store, useStore, toast, remember, errorText, go, back, STATUSES, statusName, STATUS_COLOR, levelName,
  mskDate, daysLeft, ago, seasonLabel, rewardName, isCreator,
} from './core.js';
import { Spinner, ErrorBox, Empty, Chip, Cover, Avatar, GameTile, Progress } from './ui.js';

const blank = (id) => ({ id, name: `#${id}`, platforms: [], genres: [] });

export function useLoad(fn, deps) {
  const [st, setSt] = useState({ v: null, e: null });
  const [n, setN] = useState(0);
  useEffect(() => {
    let live = true;
    setSt((s) => ({ v: s.v, e: null }));
    fn().then((v) => live && setSt({ v, e: null })).catch((e) => live && setSt((s) => ({ v: s.v, e: errorText(e) })));
    return () => { live = false; };
  }, [...deps, n]);
  return [st.v, st.e, () => setN((x) => x + 1), (v) => setSt({ v, e: null })];
}

async function fillGames(ids) {
  const missing = [...new Set(ids.filter((id) => id && !store.games.has(id)))];
  if (missing.length) remember(await api.gamesByIds(missing).catch(() => []));
}

const medal = (r) => (r === 1 ? '🥇' : r === 2 ? '🥈' : r === 3 ? '🥉' : String(r));

function TopList({ rows, value }) {
  return html`<div class="list">${rows.map((r) => html`<a class=${`lrow${r.me ? ' me' : ''}`} href=${`#/user/${r.userId}`}>
    <span class="rank">${medal(r.rank)}</span><${Avatar} id=${r.userId} v=${r.avatarVersion} name=${r.name} size=${32} />
    <b class="grow ell">${r.name}</b>${r.level && html`<span class="muted small">${t('level', r.level)}</span>`}<b class="amber">${value(r)}</b></a>`)}</div>`;
}

// =============================== season ===============================

const SOURCES = { completed: '🏁', quests: '🎯', quiz: '🧩', achievements: '🏅', bingo: '🎱', days: '📅', rated: '⭐', comments: '💬' };

export function Season() {
  const [s, err, retry] = useLoad(() => api.season(), []);
  const [friends, setFriends] = useState(false);
  const [top, , ] = useLoad(() => api.seasonTop(friends), [friends]);
  if (!s) return html`<div class="page">${err ? html`<${ErrorBox} text=${err} retry=${retry} />` : html`<${Spinner} />`}</div>`;
  const max = s.level >= s.maxLevel;
  const into = max ? s.levelXp : s.xp % Math.max(1, s.levelXp);
  const pd = s.perDay;
  return html`<div class="page two">
    <div>
      <div class="hero" style="--h1:#B98BFF;--h2:#3EE0FF">
        <p class="small">${a('season_subtitle', seasonLabel(s.season))}</p>
        <div class="row gap"><b class="huge">${s.level}</b><div class="grow"><b>${a('season_level_of', s.maxLevel)}</b><p class="small">${a('season_xp', s.xp)}</p></div>
          ${daysLeft(s.endsAt) != null && html`<span class="pill amber">${a('season_days_left', daysLeft(s.endsAt))}</span>`}</div>
        <${Progress} value=${into / Math.max(1, s.levelXp)} />
        ${max ? html`<p><b class="gold">${a('season_max')}</b></p>${s.bonus?.toNext != null && html`<p class="small">${t('bonus_next', s.bonus.sp, s.bonus.toNext)}${s.bonus.got ? ` · ${t('bonus_got', s.bonus.got)}` : ''}</p>`}`
          : html`<p class="small">${a('season_next', Math.max(0, s.levelXp - into), s.level + 1)}</p>`}
      </div>
      ${pd && html`<p class="muted small">${t('per_day', pd.completed ?? 0, pd.rated ?? 0, pd.achievements ?? 0, pd.comments ?? 0)}</p>`}
      <h3>${a('season_quests')}</h3>
      ${daysLeft(s.weekEndsAt) != null && html`<p class="muted small">${a('season_quests_reset', Math.max(1, daysLeft(s.weekEndsAt)))}</p>`}
      ${(s.quests || []).map((q) => html`<div class=${`card row gap${q.done ? ' ok' : ''}`}>
        <span class="emoji">${q.emoji}</span>
        <div class="grow"><b>${ru() ? q.ru : q.en}</b>${!q.done && q.goal > 1 && html`<${Progress} value=${q.progress / q.goal} />`}</div>
        ${q.done ? html`<b class="green">✓</b>` : html`<span class="muted small">${Math.min(q.progress, q.goal)}/${q.goal}</span>`}
        <span class="pill purple">+${q.xp}</span></div>`)}
      <h3>${a('season_track')}</h3>
      <div class="list">${(s.rewards || []).map((r) => html`<div class=${`lrow${r.unlocked ? '' : ' dim'}`}><span class=${`lvl${r.unlocked ? ' on' : ''}`}>${r.level}</span>
        <span class="grow">${rewardName(r)}</span>${!r.unlocked && '🔒'}</div>`)}</div>
      ${s.sources?.length > 0 && html`<h3>${a('season_sources')}</h3><div class="list">${s.sources.map((x) => html`<div class="lrow">
        <span>${SOURCES[x.kind] || '•'}</span><span class="grow">${a(`season_src_${x.kind}`)}</span><span class="muted small">× ${x.count}</span><b class="amber">+${x.xp}</b></div>`)}</div>`}
    </div>
    <div>
      <h2>${a('season_top')}</h2>
      <div class="chips"><${Chip} label=${a('season_top_all')} on=${!friends} onClick=${() => setFriends(false)} /><${Chip} label=${a('season_top_friends')} on=${friends} onClick=${() => setFriends(true)} /></div>
      ${!top ? html`<${Spinner} />` : !top.length ? html`<${Empty} text=${a('season_top_empty')} />` : html`<${TopList} rows=${top} value=${(r) => r.xp} />`}
    </div>
  </div>`;
}

// =============================== bingo ===============================

export function Bingo() {
  const [b, err, retry] = useLoad(() => api.bingo(), []);
  const [pick, setPick] = useState(null);
  if (!b) return html`<div class="page">${err ? html`<${ErrorBox} text=${err} retry=${retry} />` : html`<${Spinner} />`}</div>`;
  const cells = b.cells || [];
  const size = Math.max(1, Math.round(Math.sqrt(cells.length)));
  const c = pick && cells.find((x) => x.id === pick);
  return html`<div class="page">
    <div class="head"><h1>${a('bingo_title')}</h1>${daysLeft(b.endsAt) != null && html`<span class="pill amber">${daysLeft(b.endsAt)} ${a('bingo_days_left')}</span>`}</div>
    <p class="muted small">${a('bingo_share_season', seasonLabel(b.season))}</p>
    ${b.started === false ? html`<p class="muted">${a('bingo_soon_hint')}</p>` : html`
      <div class="stats"><div class="stat"><b class="gold">${(b.lines || []).length}/${b.linesTotal || 12}</b><span>${a('bingo_lines')}</span></div>
        <div class="stat"><b class="cyan">${cells.filter((x) => x.done).length}/${cells.length}</b><span>${a('bingo_cells')}</span></div></div>
      <div class="bingo" style=${`grid-template-columns:repeat(${size},1fr)`}>
        ${cells.map((x) => html`<button class=${`cell${x.done ? ' done' : ''}${pick === x.id ? ' sel' : ''}`} onClick=${() => setPick(x.id)}>
          <span class="emoji">${x.emoji}</span><span class="cell-t">${ru() ? x.ru : x.en}</span>
          ${!x.done && x.goal > 1 && html`<span class="faint small">${Math.min(x.progress, x.goal)}/${x.goal}</span>`}</button>`)}
      </div>
      ${c && html`<div class=${`card${c.done ? ' ok' : ''}`}><span class="emoji">${c.emoji}</span><b> ${ru() ? c.ru : c.en}</b>
        ${c.done ? html`<p class="green"><b>${a('bingo_done')}</b></p>` : html`<${Progress} value=${c.progress / Math.max(1, c.goal)} /><p class="muted small">${a('bingo_progress', Math.min(c.progress, c.goal), c.goal)}</p>`}</div>`}
      <p class="muted small">${a('bingo_rules')}</p>
      ${b.next && html`<p class="muted small">${a('bingo_next', b.next.number, seasonLabel(b.next.season), mskDate(b.next.startsAt))}</p>`}`}
  </div>`;
}

// =============================== events ===============================

const hex = (c) => (c && c.startsWith('#') ? c : '#4F7CFF');
const evHref = (q) => (q.kind === 'predict' ? `#/predict/${q.id}` : `#/quest/${q.id}`);
const qt = (o, k) => (ru() ? o[k] : o[`${k}En`] || o[k]);

export function Events() {
  const [list, err, retry] = useLoad(() => api.quests(), []);
  if (!list) return html`<div class="page">${err ? html`<${ErrorBox} text=${err} retry=${retry} />` : html`<${Spinner} />`}</div>`;
  return html`<div class="page"><h1>${t('events')}</h1>
    ${!list.length && html`<${Empty} text=${t('ev_none')} />`}
    ${[['active', 'ev_now'], ['upcoming', 'ev_soon'], ['ended', 'ev_past']].map(([ph, title]) => {
      const part = list.filter((q) => q.phase === ph);
      return part.length > 0 && html`<h3>${t(title)}</h3>${part.map((q) => html`<a class=${`evcard${ph === 'ended' ? ' dim' : ''}`} href=${evHref(q)}
        style=${`--h1:${hex(q.colors?.[0])};--h2:${hex(q.colors?.[1] || q.colors?.[0])}`}>
        <span class="ev-emoji">${q.emoji}</span>
        <div class="grow"><b>${qt(q, 'title')}</b><p class="muted small">${qt(q, 'subtitle')}</p></div>
        <div class="col end">
          <span class="pill">${ph === 'active' ? t('ev_left', Math.max(0, daysLeft(q.endsAt) ?? 0)) : ph === 'upcoming' ? (q.dateConfirmed === false || !q.startsAt ? t('ev_tba') : t('ev_from', mskDate(q.startsAt))) : t('ev_ended', mskDate(q.endsAt))}</span>
          ${q.kind === 'quest' && ph !== 'upcoming' && html`<span class=${`small ${q.tasksDone === q.tasksTotal ? 'green' : 'muted'}`}>${t('ev_tasks_n', q.tasksDone, q.tasksTotal)}</span>`}
          ${q.achievementsGot > 0 && html`<span class="small gold">🏅 ${q.achievementsGot}</span>`}
        </div></a>`)}`;
    })}
  </div>`;
}

function EventAch({ x }) {
  const got = Boolean(x.unlockedAt);
  return html`<div class=${`evach${got ? ' got' : ''}${x.gold ? ' gold' : ''}`}>
    <span class="ev-emoji">${got ? x.emoji : '🔒'}</span>
    <div class="grow"><b>${qt(x, 'title')}</b><p class="muted small">${qt(x, 'description')}</p></div>
    ${x.gold && html`<span class="pill gold">${t('rare')}</span>`}</div>`;
}

export function Quest({ id }) {
  const [d, err, retry] = useLoad(() => api.quest(id), [id]);
  if (!d) return html`<div class="page"><button class="btn sec small pgback" onClick=${back}>← ${t('back')}</button>${err ? html`<${ErrorBox} text=${err} retry=${retry} />` : html`<${Spinner} />`}</div>`;
  const g = d.goal;
  return html`<div class="page two">
    <div>
      <button class="btn sec small pgback" onClick=${back}>← ${t('back')}</button>
      <div class="hero" style=${`--h1:${hex(d.colors?.[0])};--h2:${hex(d.colors?.[1] || d.colors?.[0])}`}>
        <span class="big-emoji">${d.emoji}</span><h1>${qt(d, 'title')}</h1><p>${qt(d, 'subtitle')}</p>
        <div class="row gap wrap"><span class="pill">${d.phase === 'active' ? t('ev_left', Math.max(0, daysLeft(d.endsAt) ?? 0)) : d.phase === 'upcoming' ? t('ev_from', mskDate(d.startsAt)) : t('ev_ended', mskDate(d.endsAt))}</span>
          ${d.players > 0 && html`<span class="pill">${t('ev_players', d.players)}</span>`}</div>
      </div>
      ${g && html`<div class=${`card${g.reached ? ' goldb' : ''}`}><b class=${`huge ${g.reached ? 'gold' : 'cyan'}`}>${g.done}</b><span class="muted"> / ${g.target}</span>
        <p class="muted small">${g.what ? qt(g, 'what') : t('goal_of', g.done, g.target)}</p><${Progress} value=${g.done / Math.max(1, g.target)} color=${g.reached ? 'var(--gold)' : 'var(--cyan)'} />
        ${g.reached && html`<p class="gold"><b>${t('goal_reached')}</b></p>`}<p class="muted small">${t('goal_people', g.people, g.mine)}</p></div>`}
      ${d.tasks?.length > 0 && (d.kind === 'quest' || !g) && html`<h3>${t('ev_tasks')}</h3>
        ${d.tasks.map((x) => { const done = x.done || x.have >= x.need; return html`<div class=${`card${done ? ' ok' : ''}`}>
          <div class="row gap"><span>${done ? '✅' : '⬜'}</span><b class="grow">${qt(x, 'title')}</b><span class="muted small">${Math.min(x.have, x.need)}/${x.need}</span></div>
          ${x.need > 1 && html`<${Progress} value=${Math.min(x.have, x.need) / x.need} color=${done ? 'var(--green)' : hex(d.colors?.[0])} />`}</div>`; })}
        <p class="muted small">${t('ev_hint')}</p>`}
      ${d.platformId && html`<button class="btn sec" onClick=${() => { sessionStorage.setItem('svaga.platform', d.platformId); go('#/catalog'); }}>${t('platform_games')}</button>`}
    </div>
    <div><h3>${t('ev_rewards')}</h3>${(d.achievements || []).map((x) => html`<${EventAch} x=${x} />`)}</div>
  </div>`;
}

export function Predict({ id }) {
  const s = useStore();
  const [e, err, retry] = useLoad(() => api.event(id), [id]);
  const [local, setLocal] = useState({});
  const [busy, setBusy] = useState(false);
  useEffect(() => { api.eventVisit(id); }, [id]);
  useEffect(() => { if (e) fillGames(e.categories.flatMap((c) => c.nominees.map((n) => n.gameId))).then(() => setLocal((l) => ({ ...l }))); }, [e]);
  // during the ceremony winners appear by themselves: refresh every 30 seconds until all are in
  const live = Boolean(e && e.locked && e.categories.some((c) => !c.winner));
  useEffect(() => {
    if (!live) return undefined;
    const tm = setInterval(retry, 30000);
    return () => clearInterval(tm);
  }, [live]);
  if (!e) return html`<div class="page"><button class="btn sec small pgback" onClick=${back}>← ${t('back')}</button>${err ? html`<${ErrorBox} text=${err} retry=${retry} />` : html`<${Spinner} />`}</div>`;
  const pickOf = (c) => (c.id in local ? local[c.id] : c.myPick);
  const choose = async (c, n) => {
    if (e.locked || busy) return;
    const next = pickOf(c) === n.id ? null : n.id;
    setLocal({ ...local, [c.id]: next });
    setBusy(true);
    try { await api.predict(e.id, c.id, next); } catch (x) { const l = { ...local }; delete l[c.id]; setLocal(l); toast(errorText(x)); } finally { setBusy(false); }
  };
  const host = e.locked && isCreator();
  const setWinner = async (c, n) => {
    if (busy) return;
    const clear = c.winner === n.id;
    if (!confirm(clear ? t('win_clear_ask', qt(n, 'name')) : t('win_set_ask', qt(n, 'name'), qt(c, 'name')))) return;
    setBusy(true);
    try { await api.eventResult(e.id, c.id, clear ? null : n.id); retry(); } catch (x) { toast(errorText(x)); } finally { setBusy(false); }
  };
  const predicted = e.categories.filter((c) => pickOf(c)).length;
  const me = e.me || {};
  return html`<div class="page two">
    <div>
      <button class="btn sec small pgback" onClick=${back}>← ${t('back')}</button>
      <div class="hero" style=${`--h1:${e.series === 'show' ? '#FF5A6A' : '#FFC94D'};--h2:#3A2A0A`}>
        <span class="big-emoji">${e.series === 'show' ? '🎬' : '🏆'}</span><h1>${e.title}</h1><p>${qt(e, 'subtitle')}</p>
        <p class="small">${e.dateConfirmed === false || !mskDate(e.lockAt) ? t('ev_tba') : e.locked ? t('pred_locked') : t('pred_lock', mskDate(e.lockAt, true))}</p>
        <p class="small">${t('pred_stats', predicted, e.categories.length, me.points || 0, me.guessed || 0)}</p>
      </div>
      ${host && html`<div class="card warn"><p class="small">${t('win_host_hint')}</p></div>`}
      ${e.categories.map((c) => html`<h3>${qt(c, 'name')} · ${t('pts', c.points)}</h3><div class="noms">
        ${c.nominees.map((n) => {
          const mine = pickOf(c) === n.id;
          const won = c.winner === n.id;
          const g = n.gameId && s.games.get(n.gameId);
          return html`<button class=${`nom${mine ? ' mine' : ''}${won ? ' won' : ''}${mine && c.winner && !won ? ' miss' : ''}`} disabled=${e.locked && !host} onClick=${() => (host ? setWinner(c, n) : choose(c, n))}>
            ${n.gameId && html`<${Cover} src=${g?.cover} name=${n.name} cls="mini" />`}
            <span class="grow"><b>${qt(n, 'name')}</b>${n.studio && html`<span class="muted small"> ${n.studio}</span>`}</span>
            ${won && '🏆'}${n.picks != null && html`<span class="muted small">${n.picks}</span>`}</button>`;
        })}</div>`)}
    </div>
    <div><h3>${t('ev_rewards')}</h3>${(e.achievements || []).map((x) => html`<${EventAch} x=${x} />`)}</div>
  </div>`;
}

// =============================== friends ===============================

const fState = { tab: 'feed' };

export function Friends() {
  const [, force] = useState(0);
  const [n, setN] = useState(0);
  const [fr, err, retry] = useLoad(() => api.friends(), [n]);
  const changed = () => setN(n + 1);
  const set = (tb) => { fState.tab = tb; force((x) => x + 1); };
  return html`<div class="page">
    <h1>${t('friends')}</h1>
    <div class="chips">
      <${Chip} label=${t('feed')} on=${fState.tab === 'feed'} onClick=${() => set('feed')} />
      <${Chip} label=${`${t('friends')} ${fr ? fr.friends.length : ''}`} on=${fState.tab === 'friends'} onClick=${() => set('friends')} />
      <${Chip} label=${`${t('requests')} ${fr?.incoming?.length || ''}`} on=${fState.tab === 'requests'} color="var(--pink)" onClick=${() => set('requests')} />
      <${Chip} label=${t('all_players')} on=${fState.tab === 'search'} color="var(--purple)" onClick=${() => set('search')} />
    </div>
    ${fState.tab === 'feed' ? html`<${Feed} />`
      : fState.tab === 'search' ? html`<${Search} changed=${changed} />`
      : !fr ? (err ? html`<${ErrorBox} text=${err} retry=${retry} />` : html`<${Spinner} />`)
      : fState.tab === 'friends' ? (fr.friends.length ? fr.friends.map((p) => html`<${Person} key=${p.id} p=${p} changed=${changed} />`) : html`<${Empty} text=${a('friends_feed_no_friends')} />`)
      : html`<h3>${t('incoming')}</h3>${fr.incoming.length ? fr.incoming.map((p) => html`<${Person} key=${p.id} p=${p} changed=${changed} />`) : html`<p class="muted small">${t('no_requests')}</p>`}
        <h3>${t('outgoing')}</h3>${fr.outgoing.length ? fr.outgoing.map((p) => html`<${Person} key=${p.id} p=${p} changed=${changed} />`) : html`<p class="muted small">${t('no_requests')}</p>`}`}
  </div>`;
}

function RelationButtons({ p, changed }) {
  const [rel, setRel] = useState(p.relation);
  const [busy, setBusy] = useState(false);
  useEffect(() => setRel(p.relation), [p.relation]);
  const act = async (ev, action, next) => {
    ev.preventDefault(); ev.stopPropagation();
    setBusy(true);
    try { await api.friendAction(p.id, action); setRel(next); changed && changed(); } catch (x) { toast(errorText(x)); } finally { setBusy(false); }
  };
  if (rel === 'self') return null;
  if (rel === 'friends') return html`<button class="btn sec small" disabled=${busy} onClick=${(ev) => act(ev, 'remove', 'none')}>${t('unfriend')}</button>`;
  if (rel === 'incoming') return html`<div class="row gap"><button class="btn small" disabled=${busy} onClick=${(ev) => act(ev, 'accept', 'friends')}>${t('accept')}</button>
    <button class="btn sec small" disabled=${busy} onClick=${(ev) => act(ev, 'remove', 'none')}>${t('decline')}</button></div>`;
  if (rel === 'outgoing') return html`<button class="btn sec small" disabled=${busy} onClick=${(ev) => act(ev, 'remove', 'none')}>${t('cancel_req')}</button>`;
  return html`<button class="btn small" disabled=${busy} onClick=${(ev) => act(ev, 'add', 'outgoing')}>${t('add')}</button>`;
}

function Person({ p, changed }) {
  return html`<a class="card row gap" href=${`#/user/${p.id}`}>
    <${Avatar} id=${p.id} v=${p.avatarVersion} name=${p.name} size=${44} />
    <div class="grow"><b>${p.name}</b>${p.creator && html` <span class="pill gold">${a('creator_badge')}</span>`}
      <p class="muted small">${t('level', p.level || 1)} · ${t('games_n', p.library || 0, p.completed || 0)}</p>
      ${(p.mutual > 0 || ((p.relation === 'incoming' || p.relation === 'outgoing') && p.requestedAt)) && html`<p class="small cyan">${[
        p.mutual > 0 ? t('mutual_n', p.mutual) : null, (p.relation === 'incoming' || p.relation === 'outgoing') && p.requestedAt ? ago(p.requestedAt) : null,
      ].filter(Boolean).join(' · ')}</p>`}</div>
    <${RelationButtons} p=${p} changed=${changed} />
  </a>`;
}

// all players: newest, shuffled (the same order while paging) or by name; search by any part of a name
const pState = { sort: 'new', seed: Date.now().toString(36) };
function Search({ changed }) {
  const [q, setQ] = useState('');
  const [, force] = useState(0);
  const [list, setList] = useState(null);
  const [page, setPage] = useState({ total: 0, next: 0, more: false });
  const [busy, setBusy] = useState(false);
  const [err, setErr] = useState(null);
  const load = async (from, prev) => {
    setBusy(true); setErr(null);
    try {
      const o = await api.people(q.trim(), from, pState.sort, pState.seed);
      const have = new Set((prev || []).map((x) => x.id));
      setList([...(prev || []), ...(o.items || []).filter((x) => !have.has(x.id))]);
      setPage({ total: o.total || 0, next: o.nextOffset || 0, more: Boolean(o.hasMore) });
    } catch (e) { setErr(errorText(e)); } finally { setBusy(false); }
  };
  useEffect(() => {
    const h = setTimeout(() => load(0, null), q ? 350 : 0);
    return () => clearTimeout(h);
  }, [q, pState.sort, pState.seed]);
  const sortBy = (k) => { pState.sort = k; if (k === 'random') pState.seed = Date.now().toString(36); force((x) => x + 1); };
  return html`<input type="search" class="wide" placeholder=${t('nick_search')} value=${q} onInput=${(e) => setQ(e.target.value)} />
    <div class="chips">${[['new', 'sort_new'], ['random', 'sort_random'], ['name', 'sort_name']].map(([k, l]) => html`<${Chip} label=${t(l)} on=${pState.sort === k} onClick=${() => sortBy(k)} />`)}
      <span class="muted small">${t('players_n', page.total)}</span></div>
    ${err ? html`<p class="red">${err}</p>` : !list ? html`<${Spinner} />` : !list.length ? html`<${Empty} text=${t('nothing')} />`
      : html`${list.map((p) => html`<${Person} key=${p.id} p=${p} changed=${changed} />`)}
        ${page.more && html`<div class="more"><button class="btn sec" disabled=${busy} onClick=${() => load(page.next, list)}>${t('show_more')}</button></div>`}`}`;
}

function Feed() {
  useStore();
  const [items, setItems] = useState([]);
  const [more, setMore] = useState(true);
  const [loading, setLoading] = useState(false);
  const [err, setErr] = useState(null);
  const load = async () => {
    setLoading(true); setErr(null);
    try {
      const got = await api.feed(items.length);
      await fillGames(got.map((x) => x.gameId));
      setItems([...items, ...got]);
      setMore(got.length >= 30);
    } catch (e) { setErr(errorText(e)); } finally { setLoading(false); }
  };
  useEffect(() => { load(); }, []);
  if (!items.length) return loading ? html`<${Spinner} />` : err ? html`<${ErrorBox} text=${err} retry=${load} />` : html`<${Empty} text=${a('friends_feed_hint')} />`;
  return html`${items.map((e) => {
    const g = store.games.get(e.gameId);
    const what = e.status ? a('ev_status', statusName(e.status)) : e.rating != null ? `${a('ev_rated')} ★ ${e.rating}` : e.favorite ? a('ev_favorite') : '';
    return html`<div class="card row gap feed">
      <a href=${`#/user/${e.userId}`}><${Avatar} id=${e.userId} v=${e.avatarVersion} name=${e.name} size=${40} /></a>
      <div class="grow"><b>${e.name}</b> ${what}<p class="muted small">${ago(e.at)}</p></div>
      <a class="row gap feed-game" href=${`#/game/${e.gameId}`}><${Cover} src=${g?.cover} name=${g?.name || '?'} cls="mini" /><span class="ell">${g?.name || `#${e.gameId}`}</span></a>
    </div>`;
  })}${more && html`<div class="more"><button class="btn sec" disabled=${loading} onClick=${load}>${t('show_more')}</button></div>`}`;
}

export function User({ id }) {
  return html`<${UserContent} key=${id+':'+session.revision()} id=${id} />`;
}
function UserContent({ id }) {
  const s = useStore();
  const [section,setSection]=useState('library');
  const [n, setN] = useState(0);
  const [p, err, retry] = useLoad(() => api.publicProfile(id), [id, n]);
  const [tab, setTab] = useState('all');
  useEffect(() => { if (p?.library) fillGames(p.library.map((x) => x.gameId)).then(() => setN((x) => x)); }, [p]);
  if (!p) return html`<div class="page"><button class="btn sec small pgback" onClick=${back}>← ${t('back')}</button>${err ? html`<${ErrorBox} text=${err} retry=${retry} />` : html`<${Spinner} />`}</div>`;
  const lib = p.library;
  const shown = lib && lib.filter((x) => (tab === 'all' ? x.status : x.status === tab)).sort((x, y) => (y.updatedAt || '').localeCompare(x.updatedAt || ''));
  return html`<div class="page">
    <button class="btn sec small pgback" onClick=${back}>← ${t('back')}</button>
    <div class="card row gap wrap">
      <${Avatar} id=${p.person.id} v=${p.person.avatarVersion} name=${p.person.name} size=${80} />
      <div class="grow"><h1>${p.person.name}</h1>
        <div class="row gap"><span class="pill cyan">${t('level', p.level)}</span><b class="purple">${levelName(p.level)}</b></div>
        <p class="muted small">${p.sp} SP · ${t('ach_n', p.achievements)} · ${t('games_n', p.person.library, p.person.completed)}</p>
        <${Social} p=${p} me=${p.person.id === s.profile?.id} /></div>
      ${p.person.id !== s.profile?.id && html`<div class="row gap wrap">${p.person.relation === 'friends' && html`<a class="btn small" href=${`#/messages/${p.person.id}`}>✉ ${t('write')}</a>`}
        <${RelationButtons} p=${p.person} changed=${() => setN(n + 1)} /></div>`}
    </div>
    <div class="chips">${[['library',ru()?'Библиотека':'Library'],['lists',ru()?'Списки':'Lists'],['comments',ru()?'Комментарии':'Comments'],...(p.person.id!==s.profile?.id?[['compat',ru()?'Совместимость':'Compatibility']]:[])].map(([key,label])=>html`<${Chip} label=${label} on=${section===key} onClick=${()=>setSection(key)} />`)}</div>
    ${section!=='library'?html`<${ProfileExtras} key=${id+':'+section+':'+session.revision()} id=${id} mode=${section} />`:!lib ? html`<${Empty} text=${t('lib_closed')} />` : html`
      <div class="chips">${['all', ...STATUSES].map((st) => html`<${Chip} label=${`${st === 'all' ? t('all') : statusName(st)} ${st === 'all' ? lib.filter((x) => x.status).length : lib.filter((x) => x.status === st).length}`}
        on=${tab === st} color=${STATUS_COLOR[st]} onClick=${() => setTab(st)} />`)}</div>
      ${shown.length ? html`<div class="grid">${shown.map((x) => html`<${GameTile} key=${x.gameId} g=${s.games.get(x.gameId) || blank(x.gameId)} lib=${x} />`)}</div>` : html`<${Empty} text=${t('nothing')} />`}`}
  </div>`;
}

// friends of the player, friends in common and when they were last here; the count opens their friends
function Social({ p, me }) {
  const [list, setList] = useState(null);
  const [open, setOpen] = useState(false);
  const seen = !me && p.lastSeen ? t(`seen_${p.lastSeen}`) : null;
  const show = async () => {
    setOpen(!open);
    if (!list) setList(await api.userFriends(p.person.id).catch(() => []));
  };
  return html`<p class="small">
      ${p.friendsCount > 0 ? html`<a href="javascript:void 0" class="cyan" onClick=${show}>${t('friends_n', p.friendsCount)}</a>` : html`<span class="muted">${t('friends_n', 0)}</span>`}
      ${seen && html`<span class="muted"> · ${seen}</span>`}</p>
    ${p.mutualFriends?.length > 0 && html`<div class="row gap small">${p.mutualFriends.slice(0, 6).map((f) => html`<a href=${`#/user/${f.id}`} title=${f.name}><${Avatar} id=${f.id} v=${f.avatarVersion} name=${f.name} size=${26} /></a>`)}
      <span class="muted">${t('mutual_n', Math.max(p.person.mutual || 0, p.mutualFriends.length))}</span></div>`}
    ${open && html`<div class="card">${!list ? html`<${Spinner} />` : list.map((f) => html`<${Person} key=${f.id} p=${f} />`)}</div>`}`;
}
