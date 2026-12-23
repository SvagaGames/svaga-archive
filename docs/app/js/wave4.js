import { html, useState, useEffect, useRef } from './preact.js';
import { api, BASE, session } from './api.js';
import { ModerationAction, ReportAction } from './moderation.js';
import { a, t, ru, store, update, useStore, toast, remember, errorText, go, back, sync, ago, mskDate, isCreator, isStaff } from './core.js';
import { Spinner, ErrorBox, Empty, Chip, Cover, Avatar, Progress } from './ui.js';
import { useLoad } from './wave2.js';

async function fillGames(ids) {
  const missing = [...new Set(ids.filter((id) => id && !store.games.has(id)))];
  if (missing.length) remember(await api.gamesByIds(missing).catch(() => []));
}

// =============================== messages ===============================

export function Messages({ uid }) {
  const [k, setK] = useState(0);
  const [find, setFind] = useState('');
  const [all, err, retry] = useLoad(() => api.conversations(), [uid, k]);
  const list = all && (find.trim() ? all.filter((c) => c.name.toLowerCase().includes(find.trim().toLowerCase())) : all);
  const readAll = () => api.readAllMessages().then(() => { update({ unreadMessages: 0 }); setK(k + 1); }).catch((e) => toast(errorText(e)));
  useEffect(() => { if (!uid && list?.length && matchMedia('(min-width: 900px)').matches) go(`#/messages/${list[0].userId}`); }, [list, uid]);
  // on phones: the list or the chat; on wide screens: both side by side
  return html`<div class="page chat-page">
    <div class=${`chat-list${uid ? ' hide-narrow' : ''}`}>
      <div class="row gap"><h1 class="grow">${a('chat_title')}</h1>${all?.some((c) => c.unread > 0) && html`<button class="btn sec small" onClick=${readAll}>${t('read_all')}</button>`}</div>
      <p class="muted small">${a('chat_subtitle')}</p>
      ${all?.length > 6 && html`<input type="search" class="wide" placeholder=${t('find_chat')} value=${find} onInput=${(e) => setFind(e.target.value)} />`}
      ${!list ? (err ? html`<${ErrorBox} text=${err} retry=${retry} />` : html`<${Spinner} />`) : !list.length ? html`<p class="muted small">${a('chat_empty_hint')}</p>`
        : html`<div class="list">${list.map((c) => html`<a class=${`lrow${uid === c.userId ? ' me' : ''}`} href=${`#/messages/${c.userId}`}>
          <${Avatar} id=${c.userId} v=${c.avatarVersion} name=${c.name} size=${40} />
          <span class="grow"><b>${c.name}</b><br /><span class="muted small ell">${c.last?.mine ? `${a('chat_you')} ` : ''}${c.last?.body || `🎮 ${a('chat_game')}`}</span></span>
          ${c.unread > 0 && html`<b class="count">${c.unread}</b>`}</a>`)}</div>`}
    </div>
    ${uid ? html`<${Thread} key=${uid} uid=${uid} />` : html`<div class="chat-thread hide-narrow"><${Empty} text=${a('chat_empty_hint')} /></div>`}
  </div>`;
}

function Thread({ uid }) {
  useStore();
  const [th, setTh] = useState(null);
  const [err, setErr] = useState(null);
  const [text, setText] = useState('');
  const [busy, setBusy] = useState(false);
  const end = useRef(null);
  const requestNo = useRef(0);
  const identity = session.revision();
  const load = async () => {
    const request = ++requestNo.current;
    const active = () => request === requestNo.current && identity !== null && identity === session.revision();
    try {
      const o = await api.thread(uid);
      if (!active()) return;
      await fillGames((o.items || []).map((m) => m.gameId));
      if (!active()) return;
      setTh(o); setErr(null);
      api.readThread(uid);
    } catch (e) { if (active()) setErr(errorText(e)); }
  };
  useEffect(() => { setTh(null); load(); const iv = setInterval(load, 15000); return () => { clearInterval(iv); requestNo.current++; }; }, [uid, identity]);
  const n = th?.items?.length || 0;
  useEffect(() => { end.current?.scrollIntoView({ block: 'end' }); }, [n]);
  const send = async (e) => {
    e.preventDefault();
    if (!text.trim() || busy) return;
    setBusy(true);
    try { await api.sendMessage(uid, text.trim()); setText(''); await load(); } catch (x) { toast(errorText(x)); } finally { setBusy(false); }
  };
  if (!th) return html`<div class="chat-thread">${err ? html`<${ErrorBox} text=${err} retry=${load} />` : html`<${Spinner} />`}</div>`;
  const u = th.user || {};
  const msgs = [...(th.items || [])].sort((x, y) => x.id - y.id);
  return html`<div class="chat-thread">
    <div class="row gap chat-head"><button class="btn sec small show-narrow pgback" onClick=${() => go('#/messages')}>←</button>
      <a class="row gap" href=${`#/user/${u.id}`}><${Avatar} id=${u.id} v=${u.avatarVersion} name=${u.name} size=${36} /><b>${u.name}</b></a></div>
    ${err && html`<p role="alert" class="small">${err} <button class="link" onClick=${load}>${ru() ? 'Обновить' : 'Refresh'}</button></p>`}
    ${typeof th.blockedByMe === 'boolean' && html`<${ModerationAction} key=${'block:' + th.blockedByMe}
      label=${th.blockedByMe ? (ru() ? 'Разблокировать' : 'Unblock') : (ru() ? 'Заблокировать' : 'Block')}
      question=${th.blockedByMe ? (ru() ? 'Разрешить общение при наличии дружбы?' : 'Allow messages if you are friends?') : (ru() ? 'Запретить личные сообщения в обе стороны?' : 'Block private messages in both directions?')}
      action=${async () => { const on = !th.blockedByMe; await api.setBlocked(uid, on); if (identity !== session.revision()) return; requestNo.current++; setTh(old => old && ({ ...old, blockedByMe: on, canWrite: false })); }}
      changed=${load} />`}
    <div class="msgs">
      ${!msgs.length && html`<p class="muted small">${a('chat_first')}</p>`}
      ${msgs.map((m) => {
        const g = m.gameId && store.games.get(m.gameId);
        return html`<div key=${m.id} class=${`msg${m.mine ? ' mine' : ''}`}>
          ${m.gameId && html`<a class="row gap" href=${`#/game/${m.gameId}`}><${Cover} src=${g?.cover} name=${g?.name || '?'} cls="mini" /><b>${g?.name || `#${m.gameId}`}</b></a>`}
          ${m.body && html`<p class="pre">${m.body}</p>`}
          <span class="muted small">${ago(m.createdAt)}${m.mine && m.read ? ` · ${a('chat_read')}` : ''}</span>
          ${m.mine ? html`<${ModerationAction} label=${ru() ? 'Скрыть у обоих' : 'Hide for both'}
            question=${ru() ? 'Скрыть своё сообщение у обоих участников? Отменить это в интерфейсе нельзя.' : 'Hide your message for both participants? This cannot be undone in the app.'}
            action=${() => api.hideMessage(m.id)} changed=${load} />` : html`<${ReportAction} action=${() => api.reportMessage(m.id)} />`}</div>`;
      })}
      <div ref=${end}></div>
    </div>
    ${th.canWrite !== true || th.blockedByMe === true ? html`<p class="muted small">${a('chat_cant_write')}</p>` : html`<form class="row gap send" onSubmit=${send}>
      <input class="grow" placeholder=${a('chat_hint')} maxlength="1000" value=${text} onInput=${(e) => setText(e.target.value)} />
      <button class="btn" disabled=${busy || !text.trim()}>${a('chat_send')}</button></form>`}
  </div>`;
}

// =============================== news ===============================

/** A publication goes out as a link to its web page, readable without the app. */
async function shareNews(n) {
  const url = `${BASE}/j/${n.id}`;
  const text = a('journal_share_text', `${n.issue != null ? `${issueNo(n.issue)} — ` : ''}${n.title}`);
  const tgApp = globalThis.Telegram?.WebApp;
  if (tgApp?.initData) { tgApp.openTelegramLink(`https://t.me/share/url?url=${encodeURIComponent(url)}&text=${encodeURIComponent(text)}`); return; }
  if (navigator.share) { try { await navigator.share({ title: n.title, text, url }); return; } catch (e) { if (e?.name === 'AbortError') return; } }
  try { await navigator.clipboard.writeText(`${text}: ${url}`); toast(a('journal_link_copied')); } catch { prompt('', url); }
}

/** The cover over the whole screen; a tap, Esc or the cross closes it. */
function Lightbox({ src, close }) {
  useEffect(() => {
    const k = (e) => { if (e.key === 'Escape') close(); };
    addEventListener('keydown', k);
    return () => removeEventListener('keydown', k);
  }, []);
  return html`<div class="lightbox" onClick=${close}><img src=${src} alt="" /><button class="lb-close" aria-label="✕">✕</button></div>`;
}

const JCATS = ['news', 'history', 'review', 'research', 'analytics', 'series', 'platforms', 'studio'];
const issueNo = (n) => (n == null ? '' : a('journal_issue', String(n).padStart(3, '0')));

/** «Журнал»: numbered publications, sections, parts of long pieces, search through all issues. */
export function News() {
  const [n, setN] = useState(0);
  const [q, setQ] = useState('');
  const [qq, setQq] = useState('');
  const [cat, setCat] = useState(null);
  const [parts, setParts] = useState(null);
  useEffect(() => { const h = setTimeout(() => setQq(q.trim()), 350); return () => clearTimeout(h); }, [q]);
  const [list, err, retry] = useLoad(() => api.news({ q: qq, category: cat, parts }), [n, qq, cat, parts]);
  const [writing, setWriting] = useState(false);
  return html`<div class="page narrow">
    <div class="head"><h1>${t('news')}</h1>${isCreator() && html`<button class="btn small" onClick=${() => setWriting(!writing)}>+ ${a('news_new')}</button>`}</div>
    ${writing && html`<${NewsEditor} done=${() => { setWriting(false); setN(n + 1); }} />`}
    <input class="search" style="width:100%" placeholder=${a('journal_search')} value=${q} onInput=${(e) => setQ(e.target.value)} />
    <div class="chips"><${Chip} label=${a('journal_all')} on=${!cat && !parts} onClick=${() => { setCat(null); setParts(null); }} />
      ${JCATS.map((c) => html`<${Chip} label=${a(`jcat_${c}`)} on=${cat === c} onClick=${() => { setParts(null); setCat(cat === c ? null : c); }} />`)}</div>
    ${parts && html`<div class="row gap"><span class="pill">${a('journal_all_parts')}: ${parts}</span><button class="link small" onClick=${() => setParts(null)}>✕</button></div>`}
    ${!list ? (err ? html`<${ErrorBox} text=${err} retry=${retry} />` : html`<${Spinner} />`)
      : !list.length ? html`<${Empty} text=${qq || cat ? a('journal_nothing') : a('news_empty_hint')} />`
      : list.map((x) => html`<${NewsCard} key=${x.id} n=${x} changed=${() => setN(n + 1)} openParts=${(p) => { setCat(null); setQ(''); setParts(p); }} />`)}
  </div>`;
}

function NewsEditor({ done, item }) {
  const [title, setTitle] = useState(item?.title || '');
  const [body, setBody] = useState(item?.body || '');
  const [img, setImg] = useState(item?.imageUrl || '');
  const [cat, setCat] = useState(item?.category || 'news');
  const [partsTitle, setPartsTitle] = useState(item?.partsTitle || '');
  const [part, setPart] = useState(item?.part ? String(item.part) : '');
  const [busy, setBusy] = useState(false);
  const save = async () => {
    setBusy(true);
    const f = { title: title.trim(), body: body.trim(), imageUrl: img.trim() || null, category: cat, partsTitle: partsTitle.trim() || null, part: part ? Number(part) : null };
    try { if (item) await api.editNews(item.id, f); else await api.postNews(f); done(); } catch (e) { toast(errorText(e)); } finally { setBusy(false); }
  };
  return html`<div class="card col">
    <input placeholder=${a('news_field_title')} maxlength="200" value=${title} onInput=${(e) => setTitle(e.target.value)} />
    <div class="row gap wrap small"><span class="muted">${a('journal_category')}:</span>${JCATS.map((c) => html`<${Chip} label=${a(`jcat_${c}`)} on=${cat === c} onClick=${() => setCat(c)} />`)}</div>
    <textarea rows="10" placeholder=${a('news_field_body')} maxlength="60000" value=${body} onInput=${(e) => setBody(e.target.value)}></textarea>
    <div class="row gap"><input class="grow" placeholder=${a('journal_parts_title')} maxlength="200" value=${partsTitle} onInput=${(e) => setPartsTitle(e.target.value)} />
      <input style="width:110px" inputmode="numeric" placeholder=${a('journal_part_no')} value=${part} onInput=${(e) => setPart(e.target.value.replace(/\D/g, '').slice(0, 2))} /></div>
    <input placeholder=${a('news_field_image')} value=${img} onInput=${(e) => setImg(e.target.value)} />
    <div class="row gap">${item && html`<button class="btn sec" onClick=${() => done(true)}>${t('cancel')}</button>`}
      <button class="btn grow" disabled=${busy || !title.trim() || !body.trim()} onClick=${save}>${a(item ? 'journal_save' : 'news_publish')}</button></div></div>`;
}

function NewsCard({ n, changed, openParts }) {
  const s = useStore();
  const [liked, setLiked] = useState(n.liked);
  const [likes, setLikes] = useState(n.likes);
  const [open, setOpen] = useState(false);
  const [full, setFull] = useState(false);
  const [editing, setEditing] = useState(false);
  const [zoom, setZoom] = useState(false);
  if (editing) return html`<${NewsEditor} item=${n} done=${(cancel) => { setEditing(false); if (!cancel) changed(); }} />`;
  const long = n.body.length > 900;
  return html`<div class="card">
    ${n.imageUrl && html`<img class="news-img zoomable" src=${n.imageUrl} alt="" loading="lazy" onClick=${() => setZoom(true)} />`}
    ${zoom && html`<${Lightbox} src=${n.imageUrl} close=${() => setZoom(false)} />`}
    <div class="row gap wrap small">${n.issue != null && html`<b class="cyan">${issueNo(n.issue)}</b>`}<span class="pill">${a(`jcat_${n.category || 'news'}`)}</span>
      ${n.partsTitle && html`<button class="link small" onClick=${() => openParts(n.partsTitle)}>${n.partsTitle}${n.part ? ` · ${a('journal_part', n.part)}` : ''}</button>`}</div>
    <h2>${n.title}</h2><p class="muted small">${[n.author, mskDate(n.createdAt), n.updatedAt && a('journal_updated', mskDate(n.updatedAt))].filter(Boolean).join(' · ')}</p>
    <p class="pre">${long && !full ? `${n.body.slice(0, 900).trimEnd()}…` : n.body}</p>
    ${long && !full && html`<button class="link" onClick=${() => setFull(true)}>${a('journal_read_more')}</button>`}
    <div class="row gap wrap">
      <button class="btn sec small" onClick=${async () => {
        const next = !liked; setLiked(next); setLikes(likes + (next ? 1 : -1));
        try { const o = await api.setNewsLike(n.id, next); if (o.likes != null) setLikes(o.likes); } catch (e) { setLiked(!next); setLikes(likes); toast(errorText(e)); }
      }}>${liked ? '♥' : '♡'} ${likes}</button>
      <button class="btn sec small" onClick=${() => setOpen(!open)}>${a('news_comment_action')} · ${n.comments}</button>
      <button class="btn sec small" onClick=${() => shareNews(n)}>↗ ${a('journal_share')}</button>
      <span class="grow"></span>
      ${isCreator() && html`<button class="btn sec small" onClick=${() => setEditing(true)}>${a('journal_edit')}</button>`}
      ${isCreator() && html`<button class="btn danger small" onClick=${async () => { if (!confirm(a('news_delete'))) return; try { await api.deleteNews(n.id); changed(); } catch (e) { toast(errorText(e)); } }}>${t('delete')}</button>`}
    </div>
    ${open && html`<${NewsComments} id=${n.id} me=${s.profile?.id} />`}
  </div>`;
}

function NewsComments({ id, me }) {
  const [n, setN] = useState(0);
  const [list,err,retry,setList] = useLoad(() => api.newsComments(id), [id, n]);
  const [busyLike,setBusyLike]=useState(null);
  const toggleLike=async(c)=>{
    if(busyLike!==null)return;
    setBusyLike(c.id);
    try{const result=await api.likeNewsComment(c.id,!c.liked);setList(list.map(x=>x.id===c.id?{...x,...result}:x));}
    catch(e){toast(errorText(e));}finally{setBusyLike(null);}
  };
  const [text, setText] = useState('');
  return html`<div class="col">
    ${list && (list.length ? list.map((c) => html`<div key=${c.id} class="row gap top"><${Avatar} id=${c.userId} v=${c.avatarVersion} name=${c.name} size=${30} />
      <div class="grow"><b>${c.name}</b> <span class="muted small">${ago(c.createdAt)}</span><p class="pre">${c.body}</p><button class="link small" disabled=${!me||busyLike!==null} aria-pressed=${!!c.liked} onClick=${()=>toggleLike(c)}>${c.liked?'♥':'♡'} ${c.likes??0}</button></div>
      ${me && c.userId !== me && html`<${ReportAction} key=${c.id} action=${() => api.reportComment(c.id, true)} />`}
      ${(c.userId === me || isStaff()) && html`<button class="link red small" onClick=${async () => { try { await api.deleteNewsComment(c.id); setN(n + 1); } catch (e) { toast(errorText(e)); } }}>${t('delete')}</button>`}</div>`)
      : html`<p class="muted small">${a('news_no_comments_hint')}</p>`)}
    <div class="row gap"><input class="grow" placeholder=${a('news_comment_hint')} maxlength="2000" value=${text} onInput=${(e) => setText(e.target.value)} />
      <button class="btn small" disabled=${!text.trim()} onClick=${async () => { try { await api.postNewsComment(id, text.trim()); setText(''); setN(n + 1); } catch (e) { toast(errorText(e)); } }}>${a('chat_send')}</button></div>
  </div>`;
}

// =============================== profile look ===============================

const BADGES = { og: '🕹️', fox: '🦊', collector: '📦', finisher: '🏁', brain: '🧠', flame: '🔥', curator: '📝', star: '⭐', bingo: '🎱', spark: '⚡', comet: '☄️', crown: '👑', trophy: '🏆', creator: '🛠️', friendly: '🤝', party: '🎉' };
const UNLOCK = { level: 'unlock_level', library: 'unlock_library', completed: 'unlock_completed', achievements: 'unlock_achievements', streak: 'unlock_streak',
  bingoFull: 'unlock_bingo_full', bingoLines: 'unlock_bingo_line', quiz: 'unlock_quiz', shelf: 'unlock_shelf', creator: 'unlock_creator', seasonLevel: 'unlock_season',
  lists: 'unlock_lists', early: 'unlock_early', inviteLinks: 'unlock_invite_links', activeDays: 'unlock_active_days', monthDays: 'unlock_month_days', invites: 'unlock_invites' };

export function Flair() {
  const s = useStore();
  const [n, setN] = useState(0);
  const [cos, err, retry] = useLoad(() => api.cosmetics(), [n]);
  const [tab, setTab] = useState(0);
  const p = s.profile;
  if (!cos) return html`<div class="page">${err ? html`<${ErrorBox} text=${err} retry=${retry} />` : html`<${Spinner} />`}</div>`;
  const items = [cos.frames, cos.backgrounds, cos.badges][tab] || [];
  const current = [cos.frame, cos.background, cos.badge || 'none'][tab];
  const name = (c) => (c.meta?.[ru() ? 'ru' : 'en'] || c.meta?.ru) || a([`frame_${c.code}`, `bg_${c.code}`, `badge_${c.code}`][tab]);
  const pick = async (c) => {
    if (!c.unlocked || c.code === current) return;
    try { await api.setCosmetics({ [['frame', 'background', 'badge'][tab]]: c.code }); toast(a('flair_saved')); setN(n + 1); } catch (e) { toast(errorText(e)); }
  };
  return html`<div class="page">
    <h1>${a('flair_title')}</h1><p class="muted small">${a('flair_subtitle')}</p>
    <div class="chips">${['flair_frames', 'flair_backgrounds', 'flair_badges'].map((k, i) => html`<${Chip} label=${a(k)} on=${tab === i} onClick=${() => setTab(i)} />`)}</div>
    <div class="flair">${items.map((c) => html`<button class=${`fl${c.code === current ? ' on' : ''}${c.unlocked ? '' : ' locked'}`} onClick=${() => pick(c)}>
      <div class=${`fl-pic t${tab}${c.code !== 'none' ? ' ring' : ''}${c.meta?.style ? ` st-${c.meta.style}` : ''}`} style=${c.meta?.colors && tab < 2 ? `--c1:${c.meta.colors[0]};--c2:${c.meta.colors[1] || c.meta.colors[0]};--c3:${c.meta.colors[2] || c.meta.colors[0]}` : ''}>${!c.unlocked ? '🔒' : tab === 2 ? (c.meta?.emoji || BADGES[c.code] || '🏅') : p && html`<${Avatar} id=${p.id} v=${p.avatarVersion} name=${p.displayName || p.email} size=${50} />`}</div>
      <b class="small">${name(c)}</b>
      ${!c.unlocked && html`<span class="muted small">${UNLOCK[c.kind] ? a(UNLOCK[c.kind], c.goal) : (c.meta?.[ru() ? 'hintRu' : 'hintEn'] || '')}</span>${c.goal > 0 && html`<${Progress} value=${c.progress / c.goal} />`}`}
    </button>`)}</div>
  </div>`;
}

// =============================== Steam and RetroAchievements ===============================

export function Integrations() {
  const [st] = useLoad(() => api.steamStatus(), []);
  const [profile, setProfile] = useState('');
  const [hours, setHours] = useState(true);
  const [busy, setBusy] = useState(false);
  const [res, setRes] = useState(null);
  const [n, setN] = useState(0);
  const [ra, raErr, raRetry] = useLoad(() => api.ra(), [n]);
  const [raGame, setRaGame] = useState(null);
  const [user, setUser] = useState('');
  const s = ra?.summary;
  return html`<div class="page two">
    <div><h1>${a('steam_title')}</h1><p class="muted small">${a('steam_subtitle')}</p>
      ${st && st.configured === false && html`<div class="card warn"><p class="amber small">${a('err_steam_off')}</p></div>`}
      <div class="card col"><p class="small">${a('steam_hint')}</p>
        <input placeholder=${a('steam_profile')} value=${profile} onInput=${(e) => setProfile(e.target.value)} />
        <label class="check small"><input type="checkbox" checked=${hours} onChange=${(e) => setHours(e.target.checked)} /> ${a('steam_playtime')}</label>
        <p class="muted small">${a('steam_private_hint')}</p>
        <button class="btn" disabled=${busy || !profile.trim() || st?.configured === false} onClick=${async () => {
          setBusy(true);
          try { setRes(await api.importSteam(profile.trim(), hours)); sync(); } catch (e) { toast(errorText(e)); } finally { setBusy(false); }
        }}>${a('steam_import')}</button>
        <a class="btn sec" href="https://steamcommunity.com/my/edit/settings" target="_blank" rel="noopener">${a('steam_open_privacy')}</a>
        ${st?.importedAt && html`<p class="muted small">${a('steam_last', mskDate(st.importedAt))}</p>`}
        ${res && html`<p class="green"><b>${a('steam_done')}</b></p><p class="small">${a('steam_result', res.owned, res.matched, res.added, res.already)}</p>
          ${res.hours > 0 && html`<p class="small">${a('steam_hours', res.hours)}</p>`}
          ${(res.unmatched || []).length > 0 && html`<p class="muted small">${a('steam_unmatched')} ${res.unmatched.slice(0, 30).join(', ')}</p>`}`}
      </div></div>
    <div><h1>RetroAchievements</h1><p class="muted small">${a('ra_subtitle')}</p>
      ${!ra ? (raErr ? html`<${ErrorBox} text=${raErr} retry=${raRetry} />` : html`<${Spinner} />`)
        : !ra.linked || !s ? html`<div class="card col"><p class="small">${a('ra_hint')}</p>
          <input placeholder=${a('ra_username')} value=${user} onInput=${(e) => setUser(e.target.value)} />
          <button class="btn" disabled=${!user.trim()} onClick=${async () => { try { await api.linkRa(user.trim()); setN(n + 1); } catch (e) { toast(errorText(e)); } }}>${a('ra_link')}</button>
          <a class="btn sec" href="https://retroachievements.org/createaccount.php" target="_blank" rel="noopener">${a('ra_register')}</a></div>`
        : html`<div class="card col">
            <div class="row gap">${s.avatar && html`<img class="ra-ava" src=${s.avatar} alt="" />`}<div><h2>${s.user}</h2><p class="muted small">${a('ra_card_line', String(s.points), s.beaten, s.mastered)}</p></div></div>
            <button class="btn" onClick=${async () => { try { const o = await api.importRa(); toast(a('ra_import_result', o.added, o.updated)); sync(); } catch (e) { toast(errorText(e)); } }}>${a('ra_import')}</button>
            <p class="muted small">${a('ra_import_hint')}</p>
            <button class="btn danger" onClick=${async () => { try { await api.unlinkRa(); setN(n + 1); } catch (e) { toast(errorText(e)); } }}>${a('ra_unlink')}</button></div>
          <h3>${a('ra_recent')}</h3>${!(s.recent || []).length ? html`<p class="muted small">${a('ra_recent_empty')}</p>` : html`<div class="list">${s.recent.slice(0, 15).map((x) => html`<div class="lrow">
            ${x.badge && html`<img class="ra-ico" src=${x.badge} alt="" />`}<span class="grow"><b class="small">${x.title}</b><br /><span class="muted small">${x.game} · ${x.description}</span></span>
            <span class=${`pill ${x.hardcore ? 'gold' : 'cyan'}`}>${x.points}</span></div>`)}</div>`}
          ${(s.byConsole || []).length > 0 && html`<h3>${a('ra_by_console')}</h3><div class="card col">${s.byConsole.slice(0, 8).map((c) => html`<div>
            <div class="row"><span class="grow small">${c.console}</span><span class="muted small">${a('ra_console_line', c.games, c.beaten, c.mastered)}</span></div>
            <${Progress} value=${c.earned / Math.max(1, c.total)} color=${c.mastered ? 'var(--gold)' : 'var(--cyan)'} /></div>`)}</div>`}
          <h3>${a('ra_games')}</h3><div class="list">${(s.games || []).slice(0, 40).map((g) => html`<div class="lrow click" onClick=${() => setRaGame(g.raId)}>
            ${g.icon && html`<img class="ra-ico" src=${g.icon} alt="" />`}<span class="grow"><span class="small">${g.title}</span><${Progress} value=${g.earned / Math.max(1, g.total)} color=${g.award === 'mastered' ? 'var(--gold)' : 'var(--cyan)'} /></span>
            <span class="muted small">${g.earned}/${g.total}</span></div>`)}</div>`}
    </div>
    ${raGame && html`<${RaGameModal} id=${raGame} close=${() => setRaGame(null)} />`}
  </div>`;
}

// One RetroAchievements game in detail: every achievement, earned or not, points and rarity.
function RaGameModal({ id, close }) {
  const [g, err] = useLoad(() => api.raGame(id), [id]);
  return html`<div class="modal" onClick=${(e) => e.target === e.currentTarget && close()}><div class="sheet col">
    ${!g ? (err ? html`<p class="red">${err}</p>` : html`<${Spinner} />`) : html`
      <h2>${g.title}</h2>
      <p class="muted small">${[g.console, g.released && String(g.released).slice(0, 4), g.developer, g.genre].filter(Boolean).join(' · ')}</p>
      <p class="small">${a('ra_points_of', g.earned, g.total, g.pointsEarned, g.points)}</p>
      ${g.players > 0 && html`<p class="muted small">${a('ra_players', g.players)}</p>`}
      <${Progress} value=${g.earned / Math.max(1, g.total)} color=${g.total && g.earned === g.total ? 'var(--gold)' : 'var(--cyan)'} />
      <div class="list scroll">${g.achievements.map((x) => html`<div class="lrow" style=${x.earned ? '' : 'opacity:.55'}>
        ${x.badge && html`<img class="ra-ico" src=${x.badge} alt="" />`}
        <span class="grow"><b class="small">${x.title}</b><br /><span class="muted small">${x.description}</span><br />
          <span class="muted small">${[x.rarity != null ? a('ra_rarity', x.rarity.toFixed(1)) : null, x.earned ? String(x.at || '').slice(0, 10) : a('ra_locked')].filter(Boolean).join(' · ')}</span></span>
        <span class=${`pill ${x.hardcore ? 'gold' : x.earned ? 'cyan' : ''}`}>${x.points}</span></div>`)}</div>`}
    <button class="btn sec" onClick=${close}>${ru() ? 'Закрыть' : 'Close'}</button>
  </div></div>`;
}

// =============================== the completion diary ===============================
const DIARY_MONTHS_RU = ['Январь', 'Февраль', 'Март', 'Апрель', 'Май', 'Июнь', 'Июль', 'Август', 'Сентябрь', 'Октябрь', 'Ноябрь', 'Декабрь'];
const DIARY_MONTHS_EN = ['January', 'February', 'March', 'April', 'May', 'June', 'July', 'August', 'September', 'October', 'November', 'December'];

function DiaryStats({ title, rows, color, link }) {
  if (!rows?.length) return null;
  const max = Math.max(1, ...rows.map((r) => r.count));
  return html`<h3>${title}</h3><div class="card col">${rows.map((r) => html`<div>
    <div class="row">${link && r.gameId ? html`<a class="grow small" href=${`#/series/${r.gameId}`}>${r.name}</a>` : html`<span class="grow small">${r.name}</span>`}
      ${r.avgRating != null && html`<span class="amber small">★ ${r.avgRating.toFixed(1)}</span>`}<b class="small" style=${`margin-left:10px;color:${color}`}>${r.count}</b></div>
    <${Progress} value=${r.count / max} color=${color} /></div>`)}</div>`;
}

export function Diary() {
  const now = new Date().getFullYear();
  const years = []; for (let y = 2026; y <= Math.max(2026, now) + 1; y++) years.push(y);
  const [year, setYear] = useState(0);
  const [tab, setTab] = useState('list');
  const [d, err, retry] = useLoad(() => api.diary(year), [year]);
  const months = ru() ? DIARY_MONTHS_RU : DIARY_MONTHS_EN;
  const groups = new Map();
  for (const e of d?.entries || []) {
    const z = e.completedAt ? new Date(new Date(e.completedAt).getTime() + 3 * 3600000) : null;
    const key = z ? z.getUTCFullYear() * 100 + z.getUTCMonth() + 1 : 0;
    if (!groups.has(key)) groups.set(key, []);
    groups.get(key).push({ ...e, day: z ? `${String(z.getUTCDate()).padStart(2, '0')}.${String(z.getUTCMonth() + 1).padStart(2, '0')}` : null });
  }
  return html`<div class="page narrow">
    <div class="head"><h1>${a('diary_title')}</h1></div>
    <div class="chips"><${Chip} label=${a('diary_all')} on=${year === 0} onClick=${() => setYear(0)} />${years.map((y) => html`<${Chip} label=${String(y)} on=${year === y} onClick=${() => setYear(y)} />`)}</div>
    ${!d ? (err ? html`<${ErrorBox} text=${err} retry=${retry} />` : html`<${Spinner} />`)
      : !d.total ? html`<${Empty} text=${a('diary_empty')} /><p class="muted small center">${a('diary_hint')}</p>`
      : html`<div class="stats3">
          <div class="card"><b class="big green">${d.total}</b><span class="muted small">${a('diary_total')}</span></div>
          <div class="card"><b class="big amber">${d.avgRating != null ? d.avgRating.toFixed(1) : '—'}</b><span class="muted small">${a('diary_avg')}</span></div>
          <div class="card"><b class="big cyan">${Math.floor(d.seconds / 3600)}</b><span class="muted small">${a('diary_hours')}</span></div></div>
        <div class="chips"><${Chip} label=${a('diary_tab_list')} on=${tab === 'list'} onClick=${() => setTab('list')} /><${Chip} label=${a('diary_tab_stats')} on=${tab === 'stats'} onClick=${() => setTab('stats')} /></div>
        ${tab === 'list' ? [...groups.entries()].map(([k, list]) => html`<h3>${k ? `${months[(k % 100) - 1]} ${Math.floor(k / 100)}` : '—'} <span class="muted small">${list.length}</span></h3>
          <div class="list">${list.map((e) => html`<a class="lrow" href=${`#/game/${e.id}`}>
            ${e.cover ? html`<img class="ra-ico" src=${e.cover} alt="" />` : ''}
            <span class="grow"><b class="small">${e.name || `#${e.id}`}</b><br />
              <span class="muted small">${[e.day, e.platform, e.releaseYear, e.seconds >= 3600 ? `${Math.floor(e.seconds / 3600)} ${ru() ? 'ч' : 'h'}` : null].filter(Boolean).join(' · ')}</span>
              ${e.genres?.length ? html`<br /><span class="muted small">${e.genres.join(', ')}</span>` : ''}
              ${e.note ? html`<br /><span class="small">“${e.note}”</span>` : ''}</span>
            ${e.rating != null && html`<span class="pill gold">★ ${e.rating}</span>`}</a>`)}</div>`)
        : html`<${DiaryStats} title=${a('diary_genres')} rows=${d.byGenre} color="var(--purple, #B98BFF)" />
          <${DiaryStats} title=${a('diary_series')} rows=${d.bySeries} color="var(--pink, #FF6EA9)" link=${true} />
          <${DiaryStats} title=${a('diary_platforms')} rows=${d.byPlatform} color="var(--cyan)" />`}`}
  </div>`;
}

// =============================== Creator and moderators ===============================

export function Creator() {
  const [tab, setTab] = useState('mod');
  if (!isStaff()) return html`<div class="page"><${Empty} text="—" /></div>`;
  const tabs = [['mod', a('mod_title')], ['dups', t('cr_dups')], ['hidden', t('cr_hidden')], ...(isCreator() ? [['feedback', t('fb_tab')], ['pulse', t('pulse')], ['reports', t('reports')], ['users', t('cr_users')]] : [])];
  return html`<div class="page">
    <h1>${isCreator() ? t('creator') : t('moderation')}</h1>
    <div class="chips">${tabs.map(([k, l]) => html`<${Chip} label=${l} on=${tab === k} color="var(--gold)" onClick=${() => setTab(k)} />`)}</div>
    ${tab === 'mod' ? html`<${ModTab} />` : tab === 'dups' ? html`<${DupsTab} />` : tab === 'hidden' ? html`<${HiddenTab} />` : tab === 'pulse' ? html`<${PulseTab} />` : tab === 'feedback' ? html`<${FeedbackTab} />` : tab === 'reports' ? html`<${ReportsTab} />` : html`<${UsersTab} />`}
  </div>`;
}

// ---------- the Creator's reports: the server sends one format, drawn here and in the apps the same way ----------
const TONE = { red: 'red', amber: 'amber', green: 'green' };
function CatalogPlatformPicker({value,onChange,busy}) {
  const [all,setAll]=useState([]);
  const [query,setQuery]=useState('');
  const [attempt,setAttempt]=useState(0);
  const [loading,setLoading]=useState(true);
  const [error,setError]=useState('');
  const ids=[...new Set(String(value||'').split('\n').map(s=>Number(s.trim())).filter(n=>Number.isInteger(n)&&n>0))];
  useEffect(()=>{
    let live=true;setLoading(true);setError('');
    api.platforms().then(items=>{if(live)setAll(items);}).catch(e=>{if(live)setError(errorText(e));}).finally(()=>{if(live)setLoading(false);});
    return ()=>{live=false;};
  },[attempt]);
  const change=next=>onChange(next.join('\n'));
  const q=query.trim().toLowerCase();
  return html`<div class="col gap">
    <p class="muted small">${ru()?'Платформы выхода':'Release platforms'} · ${ids.length}/12</p>
    ${ids.map(id=>html`<div class="row gap" key=${id}><span class="grow">${all.find(p=>p.id===id)?.name||'#'+id}</span><button class="btn sec small" disabled=${busy||ids.length<=1} onClick=${()=>change(ids.filter(x=>x!==id))}>×</button></div>`)}
    <input class="wide" placeholder=${ru()?'Поиск платформы':'Find platform'} value=${query} disabled=${busy} onInput=${e=>setQuery(e.target.value)} />
    ${loading&&html`<${Spinner}/>`}${error&&html`<p class="red small">${error}</p><button class="btn sec small" disabled=${busy} onClick=${()=>setAttempt(v=>v+1)}>${t('refresh')}</button>`}
    ${all.filter(p=>!ids.includes(p.id)&&(String(p.name||'').toLowerCase().includes(q)||String(p.short||'').toLowerCase().includes(q)||String(p.id)===q)).slice(0,12).map(p=>html`<div class="row gap" key=${p.id}><span class="grow">${p.name}</span><button class="btn sec small" disabled=${busy||ids.length>=12} onClick=${()=>change([...ids,p.id])}>+</button></div>`)}
  </div>`;
}

function StoryPicker({ value, onChange, busy }) {
  const [q, setQ] = useState('');
  const [results, setResults] = useState([]);
  const [cards, setCards] = useState({});
  const [error, setError] = useState('');
  const [loading, setLoading] = useState(false);
  const serial = useRef(0);
  const lines = String(value || '').split('\n').map(x => x.trim()).filter(Boolean);
  const ids = lines.filter(x => /^#[1-9]\d*$/.test(x)).map(x => Number(x.slice(1)));
  const legacy = lines.some(x => !/^#[1-9]\d*$/.test(x));
  useEffect(() => {
    let live = true;
    if (ids.length) Promise.all(Array.from({length: Math.ceil(ids.length / 50)}, (_, i) => api.gamesByIds(ids.slice(i*50,i*50+50))))
      .then(groups => { if (live) setCards(old => ({...old, ...Object.fromEntries(groups.flat().map(g => [g.id,g]))})); })
      .catch(() => {});
    return () => { live = false; };
  }, [value]);
  useEffect(() => () => { serial.current++; }, []);
  const search = async () => {
    if (q.trim().length < 2) return;
    const n = ++serial.current;
    setLoading(true); setError(''); setResults([]);
    try {
      const data = await api.search(q.trim(), null, 0);
      if (serial.current === n) setResults(data.items || []);
    } catch (e) { if (serial.current === n) setError(errorText(e)); }
    finally { if (serial.current === n) setLoading(false); }
  };
  const change = xs => onChange(xs.join('\n'));
  const move = (i,d) => { const xs = [...lines]; [xs[i],xs[i+d]] = [xs[i+d],xs[i]]; change(xs); };
  return html`<div class="col gap">
    <p class="muted small">Добавляйте карточки из каталога и задавайте порядок. Минимум две игры, максимум 80. Старые текстовые порядки сохранены.</p>
    ${legacy ? html`<p class="amber small">Старый формат: для перехода на ID замените текст вручную или очистите список. Смешивать форматы нельзя.</p>` : html`
      <div class="row gap"><input class="grow" placeholder="Название игры" value=${q} disabled=${busy} onInput=${e=>{serial.current++;setQ(e.target.value);setResults([]);setLoading(false);}} />
      <button class="btn sec" disabled=${busy || loading || q.trim().length<2} onClick=${search}>Поиск</button></div>
      ${loading && html`<${Spinner} />`}${error && html`<p class="red small">${error}</p>`}
      ${results.map(g=>html`<div class="row gap" key=${g.id}><${Cover} src=${g.cover} name=${g.name} cls="mini"/><span class="grow">${g.name} · ${g.year || ''} #${g.id}</span>
        <button class="btn sec small" disabled=${busy || ids.includes(g.id) || lines.length>=80} onClick=${()=>{setCards(old=>({...old,[g.id]:g}));change([...lines,'#'+g.id]);}}>Добавить</button></div>`)}
      ${lines.map((line,i)=>html`<div class="row gap" key=${line}><span class="grow">${i+1}. ${cards[Number(line.slice(1))]?.name || line}</span>
        <button class="btn sec small" disabled=${busy || i===0} onClick=${()=>move(i,-1)}>↑</button>
        <button class="btn sec small" disabled=${busy || i===lines.length-1} onClick=${()=>move(i,1)}>↓</button>
        <button class="btn sec small" disabled=${busy} onClick=${()=>change(lines.filter((_,j)=>j!==i))}>×</button></div>`)}
    `}
    <textarea rows="5" class="wide" disabled=${busy} value=${value} onInput=${e=>onChange(e.target.value)}></textarea>
  </div>`;
}
function ReportsTab() {
  const [id, setId] = useState('server');
  const [n, setN] = useState(0);
  const [list] = useLoad(() => api.reports(), []);
  const [query, setQuery] = useState('');
  const [submitted, setSubmitted] = useState('');
  const [offset, setOffset] = useState(0);
  const [r, err, retry] = useLoad(() => api.report(id, submitted, offset), [id, n, submitted, offset]);
  const [ask, setAsk] = useState(null);
  const [busy, setBusy] = useState(false);
  const run = async (act, values = {}) => {
    setBusy(true);
    try { await api.reportAction(act, values); setAsk(null); setN(n + 1); } catch (e) { toast(errorText(e)); } finally { setBusy(false); }
  };
  const start = (act) => {
    if (!(act.fields || []).length && !act.options && !act.confirm) run(act);
    else setAsk({ act, values: Object.fromEntries((act.fields || []).map((f) => [f.name, f.value || ''])) });
  };
  const btns = (acts, cls = 'sec') => (acts || []).map((x) => html`<button class=${`btn ${cls} small`} disabled=${busy} onClick=${() => start(x)}>${x.label}</button>`);
  return html`<div class="chips">${(list || []).map((x) => html`<${Chip} label=${`${x.icon} ${x.title}`} on=${id === x.id} onClick=${() => setId(x.id)} />`)}
      <button class="btn sec small" onClick=${() => setN(n + 1)}>${t('refresh')}</button></div>
    ${id === 'catalog-search' && html`<div class="card col gap"><div class="row gap"><input class="grow" maxlength="120" placeholder=${ru()?'Название или #ID':'Title or #ID'} value=${query} onInput=${e=>setQuery(e.target.value)} />
      <button class="btn sec" disabled=${busy} onClick=${()=>{setSubmitted(query.trim());setOffset(0);setN(v=>v+1);}}>${ru()?'Поиск':'Search'}</button></div>
      <div class="row gap"><button class="btn sec small" disabled=${busy||!r||offset===0} onClick=${()=>setOffset(v=>Math.max(0,v-40))}>←</button><span>${offset/40+1}</span><button class="btn sec small" disabled=${busy||r?.sections?.[0]?.rows?.length!==40} onClick=${()=>setOffset(v=>v+40)}>→</button></div></div>`}
    ${!r ? (err ? html`<${ErrorBox} text=${err} retry=${retry} />` : html`<${Spinner} />`) : html`
      <div class="card col">${(r.summary || []).map((l) => html`<div class="row gap"><span class="grow muted">${l.label}</span><b class=${TONE[l.tone] || ''}>${l.value}</b></div>`)}</div>
      ${(r.actions || []).length > 0 && html`<div class="row gap wrap">${btns(r.actions, '')}</div>`}
      ${(r.sections || []).map((sec) => html`<h3>${sec.title}</h3>${sec.note && html`<p class="muted small">${sec.note}</p>`}
        ${(sec.actions || []).length > 0 && html`<div class="row gap wrap">${btns(sec.actions, '')}</div>`}
        ${!sec.rows.length ? html`<p class="muted small">—</p>` : html`<div class="card" style="overflow-x:auto"><table class="rep">
          ${sec.columns.length > 1 && html`<tr>${sec.columns.map((c) => html`<th>${c}</th>`)}<th></th></tr>`}
          ${sec.rows.map((row) => html`<tr>${row.cells.map((c, i) => html`<td class=${i === row.cells.length - 1 && row.tone ? TONE[row.tone] : i === 0 ? '' : 'muted'}>${c}</td>`)}
            <td class="row gap">${btns(row.actions)}</td></tr>`)}</table></div>`}`)}`}
    ${ask && html`<div class="lightbox" onClick=${(e) => e.target === e.currentTarget && setAsk(null)}>
      <div class="card col" style="max-width:560px;width:92vw;max-height:86vh;overflow:auto">
        <h3>${ask.act.label}</h3>${ask.act.confirm && html`<p>${ask.act.confirm}</p>`}
        ${(ask.act.fields || []).map((f) => html`<label class="small muted">${f.label}</label>${f.multiline
          ? (f.name === 'platformIds' && ask.act.path.endsWith('/edit') ? html`<${CatalogPlatformPicker} value=${ask.values[f.name]} busy=${busy} onChange=${v=>setAsk(old=>({...old,values:{...old.values,[f.name]:v}}))} />` : ask.act.path === '/v1/admin/story-orders' && f.name === 'games' ? html`<${StoryPicker} value=${ask.values[f.name]} busy=${busy} onChange=${v=>setAsk(old=>({...old,values:{...old.values,[f.name]:v}}))} />` : html`<textarea rows="10" class="wide" value=${ask.values[f.name]} onInput=${(e) => setAsk({ ...ask, values: { ...ask.values, [f.name]: e.target.value } })}></textarea>`)
          : html`<input class="wide" value=${ask.values[f.name]} onInput=${(e) => setAsk({ ...ask, values: { ...ask.values, [f.name]: e.target.value } })} />`}`)}
        ${ask.act.options ? html`<div class="col gap">${ask.act.options.items.map((o) => html`<button class="btn sec" style="justify-content:flex-start;text-align:left" disabled=${busy} onClick=${() => run(ask.act, { [ask.act.options.name]: o.value })}>${o.label}</button>`)}
            <button class="btn sec small" onClick=${() => setAsk(null)}>${t('cancel')}</button></div>`
          : html`<div class="row gap"><button class="btn" disabled=${busy} onClick=${() => run(ask.act, ask.values)}>${t('done_btn')}</button>
            <button class="btn sec" onClick=${() => setAsk(null)}>${t('cancel')}</button></div>`}
      </div></div>`}`;
}

const FB_APP = { android: 'Android', windows: 'Windows', web: 'Web', telegram: 'Telegram', life: 'Svaga Life', other: '—' };
function FeedbackTab() {
  const [st, setSt] = useState('');
  const [n, setN] = useState(0);
  const [logs, setLogs] = useState({});
  const [d, err, retry] = useLoad(() => api.feedbackList(st), [st, n]);
  const set = async (f, status) => { try { await api.feedbackSet(f.id, status); setN(n + 1); } catch (e) { toast(errorText(e)); } };
  const showLog = async (f) => { try { const l = await api.feedbackLog(f.id); setLogs({ ...logs, [f.id]: l || '—' }); } catch (e) { toast(errorText(e)); } };
  const c = d?.counts || {};
  return html`<div class="chips">${[['', `${t('fb_new')} · ${t('fb_planned')}`, (c.new || 0) + (c.planned || 0)], ['done', t('fb_done'), c.done || 0], ['rejected', t('fb_rejected'), c.rejected || 0]]
      .map(([k, l, k2]) => html`<${Chip} label=${`${l} (${k2})`} on=${st === k} onClick=${() => setSt(k)} />`)}</div>
    ${!d ? (err ? html`<${ErrorBox} text=${err} retry=${retry} />` : html`<${Spinner} />`)
      : !d.items.length ? html`<${Empty} text=${t('fb_empty')} />`
      : d.items.map((f) => html`<div class="card col">
        <div class="row gap wrap small"><span class=${`pill ${f.kind === 'bug' ? 'red' : f.kind === 'idea' ? 'amber' : ''}`}>${t(`fb_${f.kind}`)}</span>
          ${f.status !== 'new' && html`<span class="pill">${t(`fb_${f.status}`)}</span>`}
          <span class="muted">${FB_APP[f.app] || f.app}${f.version ? ` ${f.version}` : ''}${f.device ? ` · ${f.device}` : ''} · ${ago(f.createdAt)}</span>
          ${f.user ? html`<a class="muted" href=${`#/user/${f.user.id}`}>${f.user.name}</a>` : html`<span class="muted">${t('fb_guest')}</span>`}</div>
        <p class="pre">${f.text}</p>
        ${logs[f.id] && html`<pre class="small fb-log">${logs[f.id]}</pre>`}
        <div class="row gap wrap">
          ${f.hasLog && !logs[f.id] && html`<button class="btn sec small" onClick=${() => showLog(f)}>${t('fb_show_log')}</button>`}
          ${f.status !== 'planned' && html`<button class="btn sec small" onClick=${() => set(f, 'planned')}>${t('fb_planned')}</button>`}
          ${f.status !== 'done' && html`<button class="btn small" onClick=${() => set(f, 'done')}>${t('fb_done')}</button>`}
          ${f.status !== 'rejected' && html`<button class="btn danger small" onClick=${() => set(f, 'rejected')}>${t('fb_rejected')}</button>`}
        </div></div>`)}`;
}

function PulseTab() {
  const [p, err, retry] = useLoad(() => api.pulse(), []);
  if (!p) return err ? html`<${ErrorBox} text=${err} retry=${retry} />` : html`<${Spinner} />`;
  if (!p.countingSince) return html`<${Empty} text=${t('pulse_empty')} />`;
  const max = Math.max(1, ...p.daily.map((d) => d.players));
  const apps = Object.entries(p.byApp).filter(([, n]) => n > 0).sort((x, y) => y[1] - x[1]);
  const pct = (n, size) => (n == null ? html`<span class="muted">${t('pulse_wait')}</span>` : `${n} · ${size ? Math.round((n * 100) / size) : 0}%`);
  return html`<div class="row gap wrap">
      ${[['pulse_today', p.active.today], ['pulse_week', p.active.week], ['pulse_month', p.active.month]].map(([k, n]) => html`<div class="card col grow"><b class="big">${n}</b><span class="muted small">${t(k)}</span></div>`)}
      <div class="card col grow"><b class="big">${p.users.total}</b><span class="muted small">${t('pulse_players')} · +${p.users.week} ${t('pulse_new')}</span></div></div>
    <h3>${t('pulse_daily')}</h3>
    <div class="card"><div class="pulse-bars">${p.daily.map((d) => html`<div class="pb" title=${`${d.day}: ${d.players}`} style=${`height:${Math.max(2, Math.round((d.players * 100) / max))}%`}></div>`)}</div>
      <div class="row muted small" style="justify-content:space-between"><span>${p.daily[0]?.day.slice(5)}</span><span>${p.daily[p.daily.length - 1]?.day.slice(5)}</span></div></div>
    <h3>${t('pulse_apps')}</h3>
    <div class="list">${apps.map(([k, n]) => html`<div class="lrow"><span class="grow">${t(`app_${k}`)}</span><b>${n}</b></div>`)}</div>
    <h3>${t('pulse_cohorts')}</h3>
    <div class="list">${p.cohorts.map((c) => html`<div class="lrow col" style="align-items:stretch">
      <div class="row"><b class="grow">${t('pulse_cohort_week')}: ${c.week.slice(8)}.${c.week.slice(5, 7)}</b><span class="muted">${c.size}</span></div>
      <div class="row gap wrap small"><span>${t('pulse_w1')}: ${pct(c.firstWeek, c.size)}</span><span>${t('pulse_d7')}: ${pct(c.day7, c.size)}</span><span>${t('pulse_d30')}: ${pct(c.day30, c.size)}</span></div></div>`)}</div>
    <${SectionsPulse} />
    ${p.life?.heroes > 0 && html`<${LifePulse} l=${p.life} />`}
    <p class="muted small">${t('pulse_since').replace('%s', p.countingSince.split('-').reverse().join('.'))}</p>`;
}

function SectionsPulse() {
  const [list] = useLoad(() => api.pulseSections(), []);
  if (!list) return null;
  const max = Math.max(1, ...list.map((x) => x.total));
  const ru0 = ru();
  const SEC = { game: ['Страница игры', 'Game page'], game_page: ['Страница игры', 'Game page'], home: ['Главная', 'Home'], feed: ['Лента', 'Feed'],
    calendar: ['Календарь', 'Calendar'], user: ['Профиль игрока', 'Player profile'], list: ['Подборка', 'List'], list_page: ['Подборка', 'List'],
    series: ['Хронология серии', 'Series timeline'], series_page: ['Хронология серии', 'Series timeline'], chat: ['Переписка', 'Chat'], quest: ['Квест', 'Quest'], predict: ['Прогнозы', 'Predictions'] };
  const name = (k) => { if (SEC[k]) return SEC[k][ru0 ? 0 : 1]; const v = t(k); return v === k ? k : v; };
  return html`<h3>${t('ps_title')}</h3><p class="muted small">${t('ps_hint')}</p>
    ${!list.length ? html`<p class="muted">${t('ps_empty')}</p>` : html`<div class="list">${list.slice(0, 40).map((x) => html`<div class="lrow">
      <span style="width:160px" class="ell">${name(x.section)}</span>
      <div class="grow" style="height:10px;background:var(--panel);border-radius:5px;overflow:hidden"><div style=${`height:100%;width:${Math.round((x.total * 100) / max)}%;background:var(--cyan)`}></div></div>
      <b style="width:44px;text-align:right" title=${Object.entries(x.apps).map(([a, n]) => `${t(`app_${a === 'tg' ? 'telegram' : a}`)}: ${n}`).join(', ')}>${x.total}</b></div>`)}</div>`}`;
}

function LifePulse({ l }) {
  const maxL = Math.max(1, ...l.levels.map((x) => x.heroes));
  const tile = (v, k) => html`<div class="card col grow"><b class="big">${v}</b><span class="muted small">${t(k)}</span></div>`;
  return html`<h3>${t('pl_title')}</h3>
    <div class="row gap wrap">
      <div class="card col grow"><b class="big">${l.heroes}</b><span class="muted small">${t('pl_heroes')} · ${l.week} ${t('pl_week')}</span></div>
      <div class="card col grow"><b class="big">${l.median_level}</b><span class="muted small">${t('pl_median')} · ${t('pl_max')} ${l.max_level}</span></div>
      ${tile(String(l.avg_streak).replace('.', ','), 'pl_streak')}${tile(l.streak7, 'pl_streak7')}</div>
    <div class="row gap wrap">${tile(l.avg_deeds, 'pl_deeds')}${tile(String(l.avg_bosses).replace('.', ','), 'pl_bosses')}${tile(String(l.avg_chapters).replace('.', ','), 'pl_chapters')}</div>
    <h3>${t('pl_levels')}</h3>
    <div class="list">${l.levels.map((x) => html`<div class="lrow"><span style="width:70px">${x.range}</span>
      <div class="grow" style="height:10px;background:var(--panel);border-radius:5px;overflow:hidden"><div style=${`height:100%;width:${Math.round((x.heroes * 100) / maxL)}%;background:var(--green)`}></div></div><b style="width:40px;text-align:right">${x.heroes}</b></div>`)}</div>
    <h3>${t('pl_classes')}</h3>
    <div class="list">${l.classes.map((c) => html`<div class="lrow"><span class="grow">${c.heroClass === '—' ? t('pl_nocl') : t(`cl_${c.heroClass}`)}</span><b>${c.heroes}</b></div>`)}</div>`;
}

function ModTab() {
  const [n, setN] = useState(0);
  const [q, err, retry] = useLoad(() => api.modQueue(), [n]);
  if (!q) return err ? html`<${ErrorBox} text=${err} retry=${retry} />` : html`<${Spinner} />`;
  const act = async (m, remove) => { try { await api.modAction(m.kind, m.id, remove); setN(n + 1); } catch (e) { toast(errorText(e)); } };
  return html`${q.pendingGames > 0 && html`<p class="amber small">${a('mod_games', q.pendingGames)}</p>`}
    ${!(q.items || []).length ? html`<${Empty} text=${a('mod_empty_hint')} />` : q.items.map((m) => html`<div class="card col">
      <div class="row gap wrap"><span class="pill amber">${a(`mod_kind_${m.kind}`)}</span>${m.reports > 0 && html`<span class="pill" style="color:var(--red)">${a('mod_reports', m.reports)}</span>`}
        <a class="muted small" href=${`#/user/${m.author?.id}`}>${m.author?.name} · ${ago(m.createdAt)}</a></div>
      <p class="pre">${m.body}</p>${(m.reasons || []).length > 0 && html`<p class="muted small">${a('mod_reasons')} ${m.reasons.join(', ')}</p>`}
      <div class="row gap wrap"><button class="btn sec small" onClick=${() => act(m, false)}>${a(m.kind === 'translation' ? 'mod_ok' : 'mod_keep')}</button>
        <button class="btn danger small" onClick=${() => act(m, true)}>${a(m.kind === 'message' ? 'mod_hide' : 'mod_delete')}</button>
        ${m.gameId && html`<a class="btn sec small" href=${`#/game/${m.gameId}`}>${a('mod_open_game')}</a>`}</div></div>`)}`;
}

function DupsTab() {
  const [n, setN] = useState(0);
  const [preview,setPreview]=useState(null);
  const [busy,setBusy]=useState(false);
  const check=async(from,into)=>{
    setBusy(true);
    try { const info=await api.previewUserGameMerge(from,into);setPreview({from,into,...info}); }
    catch(e){toast(errorText(e));} finally{setBusy(false);}
  };
  const merge=async()=>{
    setBusy(true);
    try{await api.mergeUserGame(preview.from,preview.into);setPreview(null);setN(v=>v+1);}
    catch(e){toast(errorText(e));}finally{setBusy(false);}
  };
  const [list, err, retry] = useLoad(() => api.userGamesQueue(), [n]);
  const act = async (f) => { try { await f(); setN(n + 1); } catch (e) { toast(errorText(e)); } };
  if (!list) return err ? html`<${ErrorBox} text=${err} retry=${retry} />` : html`<${Spinner} />`;
  if (!list.length) return html`<${Empty} text=${t('cr_dups_empty')} />`;
  return html`<div class="col gap">${list.map((x) => html`<div class="card col" style=${x.suspect ? 'border-color:var(--amber)' : ''}>
    <div class="row gap"><${Cover} src=${x.game.cover} name=${x.game.name} cls="mini" />
      <span class="grow"><b>${x.game.name}</b><br /><span class="muted small">${[x.game.releaseDate?.slice(0, 4), (x.game.platforms || []).join(', '), x.addedBy && `+ ${x.addedBy}`].filter(Boolean).join(' · ')}</span>
        <br /><span class="muted small">${t('cr_in_libs', x.inLibraries)}</span></span></div>
    <div class="row gap"><button class="btn sec small" onClick=${() => act(() => api.keepUserGame(x.game.id))}>${t('cr_keep')}</button>
      <button class="btn danger small" onClick=${() => act(() => api.deleteGame(x.game.id))}>${t('delete')}</button></div>
    ${(x.duplicates || []).map((d) => html`<div class="lrow"><span class="grow small"><b>${d.name}${d.year ? ` (${d.year})` : ''}</b><br /><span class="muted">${[...(d.platforms || []), ...(d.why || [])].join(' · ')}</span></span>
      <button class="btn small" style="background:var(--amber)" disabled=${busy} onClick=${() => check(x.game.id,d.id)}>${t('cr_merge')}</button></div>`)}
  </div>`)}
  ${preview&&html`<div class="lightbox"><div class="card col" style="max-width:560px;width:92vw;max-height:86vh;overflow:auto">
    <h3>${t('cr_merge')}</h3><p class="pre">${preview.message}</p>
    <div class="row gap"><button class="btn" disabled=${busy||!preview.allowed} onClick=${merge}>${t('cr_merge')}</button><button class="btn sec" disabled=${busy} onClick=${()=>setPreview(null)}>${t('cancel')}</button></div>
  </div></div>`}
  </div>`;
}

function HiddenTab() {
  const [n, setN] = useState(0);
  const [list, err, retry] = useLoad(() => api.hiddenGames(), [n]);
  if (!list) return err ? html`<${ErrorBox} text=${err} retry=${retry} />` : html`<${Spinner} />`;
  if (!list.length) return html`<${Empty} text=${t('cr_hidden_empty')} />`;
  return html`<div class="list">${list.map((h) => html`<div class="lrow"><span class="grow"><b>${h.name || `#${h.id}`}</b><br /><span class="muted small">${[h.reason, h.by, mskDate(h.at)].filter(Boolean).join(' · ')}</span></span>
    <button class="btn sec small" onClick=${async () => { try { await api.restoreGame(h.id); setN(n + 1); } catch (e) { toast(errorText(e)); } }}>${t('cr_restore')}</button></div>`)}</div>`;
}

function UsersTab() {
  const [q, setQ] = useState('');
  const [n, setN] = useState(0);
  const [list, setList] = useState(null);
  useEffect(() => {
    const h = setTimeout(() => api.adminUsers(q.trim()).then(setList).catch((e) => { toast(errorText(e)); setList([]); }), 300);
    return () => clearTimeout(h);
  }, [q, n]);
  const act = async (f) => { try { await f(); setN(n + 1); } catch (e) { toast(errorText(e)); } };
  return html`<input type="search" class="wide" placeholder=${a('admin_search')} value=${q} onInput=${(e) => setQ(e.target.value)} />
    ${!list ? html`<${Spinner} />` : html`<div class="list">${list.map((u) => html`<div class="lrow wrap">
      <${Avatar} id=${u.id} v=${u.avatarVersion} name=${u.name} size=${36} />
      <a class="grow" href=${`#/user/${u.id}`}><b>${u.name}</b><br /><span class=${`small ${u.banned ? 'red' : 'muted'}`}>${u.email}${u.banned ? ` · ${a('admin_banned')}` : ''}</span></a>
      ${u.role !== 'creator' && html`<button class="btn sec small" onClick=${() => act(() => api.setModerator(u.id, u.role !== 'moderator'))}>${a(u.role === 'moderator' ? 'admin_unmod' : 'admin_mod')}</button>
        ${u.banned ? html`<button class="btn sec small" onClick=${() => act(() => api.unban(u.id))}>${a('admin_unban')}</button>`
          : html`<button class="btn danger small" onClick=${() => act(() => api.ban(u.id))}>${a('admin_ban')}</button>`}`}
    </div>`)}</div>`}`;
}

/** Creator-only editor loaded from the server; form stays open on errors. */
export function CatalogCardEdit({ game, changed }) {
  useStore();
  const [act,setAct] = useState(null);
  const [values,setValues] = useState({});
  const [busy,setBusy] = useState(false);
  const [error,setError] = useState('');
  const open = async () => {
    setBusy(true); setError('');
    try {
      const action = await api.cardEditor(game.id);
      setValues(Object.fromEntries((action.fields || []).map(f=>[f.name,f.value || ''])));
      setAct(action);
    } catch(e) { setError(errorText(e)); } finally { setBusy(false); }
  };
  const save = async () => {
    setBusy(true);setError('');
    try { await api.reportAction(act,values); setAct(null); changed(); toast(t('saved')); }
    catch(e) { setError(errorText(e)); } finally { setBusy(false); }
  };
  if (!isCreator() || !game.custom) return null;
  const change = (name,value)=>setValues(old=>({...old,[name]:value}));
  return html`<div class="card col">
    <button class="btn sec" disabled=${busy} onClick=${open}>${ru()?'Редактировать карточку':'Edit catalog card'}</button>
    ${!act && error && html`<p class="red small">${error}</p>`}
    ${act && html`<div class="lightbox" onClick=${e=>{if(!busy&&e.target===e.currentTarget)setAct(null);}}>
      <div class="card col" style="max-width:560px;width:92vw;max-height:86vh;overflow:auto">
        <h3>${act.label}</h3>${act.confirm && html`<p>${act.confirm}</p>`}
        ${act.fields.map(f=>html`<label class="small muted">${f.label}</label>${f.name==='platformIds' ? html`<${CatalogPlatformPicker} value=${values[f.name]} busy=${busy} onChange=${v=>change(f.name,v)} />` : f.multiline
          ? html`<textarea rows="4" class="wide" disabled=${busy} value=${values[f.name]} onInput=${e=>change(f.name,e.target.value)}></textarea>`
          : html`<input class="wide" disabled=${busy} value=${values[f.name]} onInput=${e=>change(f.name,e.target.value)} />`}`)}
        ${error && html`<p class="red small">${error}</p>`}
        <div class="row gap"><button class="btn" disabled=${busy} onClick=${save}>${t('save')}</button>
          <button class="btn sec" disabled=${busy} onClick=${()=>{setAct(null);setError('');}}>${t('cancel')}</button></div>
      </div></div>`}
  </div>`;
}

/** Game page: the Creator or a moderator removes the game (it can be restored from "Hidden games"). */
export function DeleteGame({ id }) {
  useStore();
  const [ask, setAsk] = useState(false);
  if (!isStaff()) return null;
  return html`<div class="card col">
    ${!ask ? html`<button class="btn danger" onClick=${() => setAsk(true)}>${t('cr_delete_game')}</button>`
      : html`<p class="red small">${t('cr_delete_q')}</p><div class="row gap"><button class="btn danger" onClick=${async () => {
        try { await api.deleteGame(id); toast(t('cr_deleted')); back(); } catch (e) { toast(errorText(e)); }
      }}>${t('cr_delete_game')}</button><button class="btn sec" onClick=${() => setAsk(false)}>${t('cancel')}</button></div>`}
  </div>`;
}

// =============================== New Year 2027 ===============================
const ny = (d) => new Date(Date.now() + 3 * 3600000).toISOString().slice(0, 10);
export const festiveSeason = () => { const d = ny(); return d >= '2026-12-15' && d <= '2027-01-14'; };
const pref = (k) => { try { return localStorage.getItem(k) !== '0'; } catch { return true; } };
const setPref = (k, v) => { try { localStorage.setItem(k, v ? '1' : '0'); } catch { /* private mode */ } };

/** The garland along the top and the snow, from 15 December to 14 January (both can be turned off). */
export function Festive() {
  const [, setN] = useState(0);
  useEffect(() => { const f = () => setN((x) => x + 1); window.addEventListener('svaga-festive', f); return () => window.removeEventListener('svaga-festive', f); }, []);
  if (!festiveSeason() || !pref('svaga.ny_decor')) return null;
  const flakes = Array.from({ length: 36 }, (_, i) => i);
  return html`<div class="festive" aria-hidden="true">
    <div class="garland">${Array.from({ length: 40 }, (_, i) => html`<i class=${`b${i % 5}`}></i>`)}</div>
    ${pref('svaga.ny_snow') && html`<div class="snow">${flakes.map((i) => html`<i style=${`left:${(i * 37) % 100}%;animation-duration:${9 + (i % 7) * 2}s;animation-delay:-${(i * 1.7) % 14}s;width:${3 + (i % 4)}px;height:${3 + (i % 4)}px;opacity:${0.35 + (i % 5) * 0.12}`}></i>`)}</div>`}
  </div>`;
}

function FestiveSwitches() {
  const [, setN] = useState(0);
  if (!festiveSeason()) return null;
  const flip = (k) => { setPref(k, !pref(k)); setN((x) => x + 1); window.dispatchEvent(new Event('svaga-festive')); };
  return html`<div class="card col">
    <label class="check"><input type="checkbox" checked=${pref('svaga.ny_decor')} onChange=${() => flip('svaga.ny_decor')} /> 🎄 ${t('ny_decor')}</label>
    ${pref('svaga.ny_decor') && html`<label class="check"><input type="checkbox" checked=${pref('svaga.ny_snow')} onChange=${() => flip('svaga.ny_snow')} /> ❄️ ${t('ny_snow')}</label>`}
  </div>`;
}

export function Holiday() {
  const [n, setN] = useState(0);
  const [h, err, retry] = useLoad(() => api.holiday(), [n]);
  const open = async (d) => {
    try { const g = await api.openDoor(d.day); toast(`${g.emoji} ${ru() ? g.ru : g.en} · ${t('ny_gift', g.sp)}`); setN(n + 1); } catch (e) { toast(errorText(e)); }
  };
  const iconOf = (x) => x.emoji || ({ garland: '💡', snowcap: '❄️', snow: '🌨️', fireworks: '🎆' })[x.style] || '🎁';
  return html`<div class="page narrow">
    <div class="head"><h1>🎄 ${t('holiday')}</h1></div>
    <p class="muted small">${t('ny_sub')}</p>
    ${!h ? (err ? html`<${ErrorBox} text=${err} retry=${retry} />` : html`<${Spinner} />`) : html`
      <p class="small">${t('ny_opened', h.advent.opened)}</p>
      <div class="doors">${h.advent.doors.map((d) => html`<button class=${`door ${d.state}`} disabled=${!(d.state === 'today' || d.state === 'late')} onClick=${() => open(d)}>
        <span class="e">${d.state === 'opened' ? (d.emoji || '🎁') : d.state === 'locked' || d.state === 'missed' ? (d.emoji || '🔒') : '🎁'}</span>
        <b>${d.day}</b><span class="muted small">${d.date.slice(8)}.${d.date.slice(5, 7)}</span>${d.sp ? html`<span class="green small">+${d.sp} SP</span>` : ''}</button>`)}</div>
      <h3>${t('ny_coll')}</h3><p class="muted small">${t('ny_coll_hint')}</p>
      <div class="list">${[...h.items.frames, ...h.items.backgrounds, ...h.items.badges].map((x) => {
        const have = Math.min(h.stats?.[x.kind] || 0, x.goal);
        return html`<a class="lrow" href="#/flair"><span style="font-size:26px">${iconOf(x)}</span>
          <span class="grow"><b class="small">${ru() ? x.ru : x.en}</b><br /><span class="muted small">${ru() ? x.hintRu : x.hintEn}</span>
          <${Progress} value=${have / x.goal} color=${have >= x.goal ? 'var(--green)' : 'var(--cyan)'} /></span>
          <span class="muted small">${have >= x.goal ? '✅' : `${have}/${x.goal}`}</span></a>`;
      })}</div>
      <${FestiveSwitches} />`}
  </div>`;
}
