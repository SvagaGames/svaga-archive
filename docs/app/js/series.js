// The series of a game: a block on the game page and its own page with the timeline (#/series/<gameId>).
import { html, useState, useEffect } from './preact.js';
import { api } from './api.js';
import { a, t, useStore, back, remember, statusName, STATUS_COLOR } from './core.js';
import { Spinner, Chip, Cover, GameTile } from './ui.js';

const KINDS = [['main', 'series_main', '#3EE0FF'], ['spinoff', 'series_spinoffs', '#B98BFF'], ['remake', 'series_remakes', '#FFB547'], ['related', 'series_related', '#FF6FB5']];
const color = (k) => (KINDS.find((x) => x[0] === k) || KINDS[3])[2];
const label = (k) => a((KINDS.find((x) => x[0] === k) || KINDS[3])[1]);
const cache = new Map();

function useSeries(id) {
  const [s, setS] = useState(cache.get(id) || null);
  useEffect(() => {
    let live = true;
    if (cache.has(id)) { setS(cache.get(id)); return; }
    setS(null);
    api.series(id).then((x) => {
      const all = [...x.main, ...x.spinoffs, ...x.remakes, ...x.related];
      remember(all);
      const v = { ...x, all, byId: new Map(all.map((g) => [g.id, g])) };
      cache.set(id, v);
      if (live) setS(v);
    }).catch(() => live && setS({ name: null, all: [], main: [], spinoffs: [], remakes: [], related: [], timeline: [], byId: new Map() }));
    return () => { live = false; };
  }, [id]);
  return s;
}

/** On the game page: the series in tabs and a link to the timeline. */
export function SeriesBlock({ id }) {
  const s = useSeries(id);
  const st = useStore();
  const tabs = s ? [['main', s.main], ['spinoff', s.spinoffs], ['remake', s.remakes], ['related', s.related]].filter((x) => x[1].length) : [];
  const [tab, setTab] = useState(null);
  if (!s || !tabs.length || s.all.length < 2) return null;
  const cur = tabs.find((x) => x[0] === tab) || tabs[0];
  const done = s.all.filter((g) => st.library.get(g.id)?.status === 'completed').length;
  return html`<div class="row" style="justify-content:space-between;align-items:baseline">
      <h3>${a('series_title', s.name || '')} · ${s.all.length}</h3>
      ${s.timeline.length >= 2 && html`<a class="btn sec small" href=${`#/series/${id}`}>${a('series_timeline')} →</a>`}</div>
    <p class=${`small ${done === s.all.length ? 'green' : 'muted'}`}>${a('series_progress', done, s.all.length)}</p>
    <div class="chips">${tabs.map(([k, list]) => html`<${Chip} label=${`${label(k)} · ${list.length}`} on=${cur[0] === k} color=${color(k)} onClick=${() => setTab(k)} />`)}</div>
    <div class="hscroll">${cur[1].map((g) => html`<div class=${`hs-tile${g.id === Number(id) ? ' this' : ''}`}><${GameTile} g=${g} lib=${st.library.get(g.id)} />
      ${g.id === Number(id) && html`<span class="pill cyan small this-pill">${a('series_this')}</span>`}</div>`)}</div>`;
}

/** The whole series from the first game to the last. */
export function SeriesPage({ id }) {
  const s = useSeries(id);
  const st = useStore();
  const [only, setOnly] = useState(null);
  const [byStory, setByStory] = useState(false);
  if (!s) return html`<div class="page"><button class="btn sec small pgback" onClick=${back}>← ${t('back')}</button><${Spinner} /></div>`;
  // the order of events inside the game world, when it differs from the release order
  const story = byStory && (s.story || []).length > 0;
  const base = story ? s.story.map((id) => s.timeline.find((p) => p.id === id) || { id, kind: 'main', year: null }) : s.timeline;
  const pts = base.filter((p) => !only || p.kind === only);
  const years = pts.map((p) => p.year).filter(Boolean);
  let prev = null;
  return html`<div class="page narrow">
    <button class="btn sec small pgback" onClick=${back}>← ${t('back')}</button>
    <h1>${a('series_timeline')}</h1><p class="muted">${s.name || ''}</p>
    ${(s.story || []).length > 0 && html`<div class="chips"><${Chip} label=${t('by_release')} on=${!story} onClick=${() => setByStory(false)} />
      <${Chip} label=${t('by_story')} on=${story} color="#3DDC84" onClick=${() => setByStory(true)} /></div>`}
    <div class="chips"><${Chip} label=${a('series_all')} on=${!only} onClick=${() => setOnly(null)} />
      ${['main', 'spinoff', 'remake'].filter((k) => s.timeline.some((p) => p.kind === k)).map((k) => html`<${Chip} label=${label(k)} on=${only === k} color=${color(k)} onClick=${() => setOnly(only === k ? null : k)} />`)}</div>
    ${story ? html`<p class="muted small">${t('story_note', s.timeline.length - s.story.length)}</p>` : years.length > 1 && html`<p class="muted small">${a('series_span', years[0], years[years.length - 1], years[years.length - 1] - years[0])}</p>`}
    <div class="tl">${pts.map((p, i) => {
      const g = s.byId.get(p.id);
      if (!g) return null;
      const lib = st.library.get(p.id);
      const showYear = p.year !== prev; prev = p.year;
      const me = p.id === Number(id);
      return html`<div class="tl-row">
        <div class="tl-year">${story ? i + 1 : showYear ? (p.year ?? '—') : ''}</div>
        <div class="tl-rail"><i style=${`border-color:${color(p.kind)};background:${lib?.status === 'completed' ? color(p.kind) : 'var(--bg)'}`}></i></div>
        <a class=${`tl-card${me ? ' me' : ''}`} href=${me ? null : `#/game/${p.id}`}>
          <${Cover} src=${g.cover} name=${g.name} cls="mini" />
          <div class="grow"><b>${g.name}</b>
            <div class="small" style=${`color:${color(p.kind)}`}>${[label(p.kind), story ? p.year : null, (g.platforms || []).slice(0, 3).join(', ')].filter(Boolean).join(' · ')}</div>
            ${lib?.status && html`<div class="small" style=${`color:${STATUS_COLOR[lib.status]}`}>${statusName(lib.status)}</div>`}</div></a></div>`;
    })}</div></div>`;
}

const BAR = ['#3EE0FF', '#B98BFF', '#FFB547', '#3DDC84', '#FF6FB5'];
/** Profile: platforms the player plays on (bars) and the path through console generations. */
export function PlatformMap() {
  const [m, setM] = useState(null);
  const [all, setAll] = useState(false);
  useEffect(() => { api.platformMap().then(setM).catch(() => setM(null)); }, []);
  if (!m) return null;
  const max = Math.max(1, ...m.items.map((x) => x.games));
  const shown = all ? m.items : m.items.slice(0, 10);
  const hrs = (s) => (s >= 3600 ? ` · ${a('pmap_hours', String(Math.round(s / 360) / 10).replace('.', ','))}` : '');
  return html`<h3>${a('pmap_title')} · ${m.items.length}</h3>
    ${!m.items.length ? html`<p class="muted small">${a('pmap_empty')}</p>` : html`
      ${m.path?.length > 0 && html`<p class="small muted">${a('pmap_path_hint')}</p><div class="gpath">${m.path.map((g, i) => html`
        ${i > 0 && html`<span class="gp-arrow">→</span>`}<div class="gp-step"><b>${a('pmap_gen', g.generation)}</b>
          <span class="small">${g.platforms.slice(0, 3).join(', ')}${g.platforms.length > 3 ? '…' : ''}</span>
          <span class="small muted">${a('pmap_gen_row', g.games, g.completed)}</span></div>`)}</div>`}
      <div class="col" style="gap:10px">${shown.map((p, i) => html`<div>
        <div class="row" style="justify-content:space-between"><b class="small">${p.platform}</b><span class="muted small">${a('pmap_row', p.games, p.completed)}${hrs(p.seconds)}</span></div>
        <div class="pm-bar"><i style=${`width:${(p.games * 100) / max}%;background:${BAR[i % 5]};opacity:.35`}></i><i style=${`width:${(p.completed * 100) / max}%;background:${BAR[i % 5]}`}></i></div></div>`)}</div>
      ${m.items.length > 10 && html`<button class="link small" onClick=${() => setAll(!all)}>${all ? a('pmap_less') : a('pmap_more', m.items.length)}</button>`}
      <p class="muted small">${a('pmap_legend')}</p>
      ${m.unassigned > 0 && html`<p class="amber small">${a('pmap_unassigned', m.unassigned)}</p>`}`}`;
}
