// Svaga Archive web: the same server and account as the Android and Windows apps.
const DEFAULT_BASE = 'https://103-114-43-66.sslip.io:8443';
const STORED_BASE = localStorage.getItem('svaga.api') || '';
// Remove the pre-migration endpoint saved by older web/PWA/Mini App builds.
if (/45\.151\.106\.142/.test(STORED_BASE)) localStorage.removeItem('svaga.api');
export const BASE = (/45\.151\.106\.142/.test(STORED_BASE) ? DEFAULT_BASE : (STORED_BASE || DEFAULT_BASE)).replace(/\/$/, '');
export const VERSION = '1.0.6';

export class ApiError extends Error {
  constructor(code, http) { super(code); this.code = code; this.http = http; }
}

export const SESSION_KEY = 'svaga.session';
const writeSession = (s) => localStorage.setItem(SESSION_KEY, JSON.stringify(s));
const newSessionId = () => globalThis.crypto?.randomUUID?.() || (Date.now().toString(36) + '-' + Math.random().toString(36).slice(2));
export const session = {
  get() { try { return JSON.parse(localStorage.getItem(SESSION_KEY)) || {}; } catch { return {}; } },
  set(s) { writeSession({ ...s, sessionId: newSessionId() }); },
  clear() { localStorage.removeItem(SESSION_KEY); },
  // A sign-in changes identity even for the same account. Refresh only rotates tokens.
  // Legacy sessions stay readable until the next sign-in.
  revision() {
    const s = session.get();
    return s.access ? (s.sessionId || 'legacy:' + (s.userId || 'unknown')) : null;
  },
};

function withAuthLock(work) {
  const locks = globalThis.navigator?.locks;
  return locks?.request
    ? locks.request('svaga.archive.auth.refresh', { mode: 'exclusive' }, work)
    : Promise.resolve().then(work);
}

let onSignedOut = () => {};
export function setSignedOutHandler(f) { onSignedOut = f; }

async function execute(method, path, body, auth) {
  const client = globalThis.WebApp?.initData ? 'max' : globalThis.Telegram?.WebApp?.initData ? 'tg' : 'web';
  const headers = { Accept: 'application/json', 'X-Client': `svaga-archive-${client}/${VERSION}` };
  const s = session.get();
  if (auth && s.access) headers.Authorization = `Bearer ${s.access}`;
  let payload;
  if (body instanceof Blob) { headers['Content-Type'] = 'image/jpeg'; payload = body; }
  else if (body !== undefined) { headers['Content-Type'] = 'application/json'; payload = JSON.stringify(body); }
  // Cover both the HTTP headers and the response body. Imports and avatar uploads
  // can legitimately take longer than routine requests.
  const timeoutMs = path.startsWith('/v1/import/') || path === '/v1/me/ra/import' || body instanceof Blob
    ? 120000 : 30000;
  const controller = new AbortController();
  const timer = setTimeout(() => controller.abort(), timeoutMs);
  let r, text;
  try {
    r = await fetch(BASE + path, { method, headers, body: payload, signal: controller.signal });
    text = await r.text();
  } catch {
    throw new ApiError('network', 0);
  } finally {
    clearTimeout(timer);
  }
  let o = {};
  try {
    if (text) o = JSON.parse(text);
    else if (r.ok && r.status !== 204 && r.status !== 205) throw new Error('empty response');
  } catch {
    // A proxy or maintenance page with HTTP 200 is not a successful API write.
    if (r.ok) throw new ApiError('invalid_response', 0);
  }
  if (!r.ok) throw new ApiError(o?.error || `http_${r.status}`, r.status);
  if (o == null || typeof o !== 'object') throw new ApiError('invalid_response', 0);
  return o;
}

// one refresh at a time: the refresh token is single-use
let refreshing = null;
function assertSameSession(used, revision) {
  const current = session.get();
  if (session.revision() !== revision || current.userId !== used.userId || Boolean(current.access) !== Boolean(used.access))
    throw new ApiError('session_changed', 0);
}
async function refresh(used, revision) {
  assertSameSession(used, revision);
  const s = session.get();
  if (s.access && s.access !== used.access) return true;
  if (refreshing?.revision === revision) return refreshing.promise;
  const task = { revision, promise: null };
  task.promise = withAuthLock(async () => {
    assertSameSession(used, revision);
    const current = session.get();
    // A sibling tab may have rotated the token while we waited for its lock.
    if (current.access && current.access !== used.access) return true;
    if (!current.refresh) {
      session.clear();
      onSignedOut();
      return false;
    }
    try {
      const o = await execute('POST', '/v1/auth/refresh', { refreshToken: current.refresh }, false);
      assertSameSession(used, revision);
      const latest = session.get();
      if (latest.access && latest.access !== current.access) return true;
      if (latest.refresh !== current.refresh) throw new ApiError('session_changed', 0);
      if (typeof o.accessToken !== 'string' || !o.accessToken || typeof o.refreshToken !== 'string' || !o.refreshToken)
        throw new ApiError('invalid_response', 0);
      writeSession({ ...latest, access: o.accessToken, refresh: o.refreshToken });
      return true;
    } catch (e) {
      assertSameSession(used, revision);
      const latest = session.get();
      if (latest.access && latest.access !== current.access) return true;
      if (latest.refresh !== current.refresh) throw new ApiError('session_changed', 0);
      if (e.http === 401 || e.http === 403) {
        // Only a definitive rejection of the still-current refresh token logs out.
        session.clear();
        onSignedOut();
        return false;
      }
      throw e; // Network / maintenance / invalid responses retain the session.
    }
  }).finally(() => { if (refreshing === task) refreshing = null; });
  refreshing = task;
  return task.promise;
}

export async function call(method, path, body) {
  const used = session.get();
  const revision = session.revision();
  try {
    const result = await execute(method, path, body, true);
    assertSameSession(used, revision);
    return result;
  } catch (e) {
    assertSameSession(used, revision);
    if (e.http === 401) {
      const refreshed = await refresh(used, revision);
      if (refreshed) {
        assertSameSession(used, revision);
        const result = await execute(method, path, body, true);
        assertSameSession(used, revision);
        return result;
      }
    } else if (e.http === 403 && e.code === 'banned') {
      session.clear();
      onSignedOut();
    }
    throw e;
  }
}

function requiredItems(o) {
  if (!Array.isArray(o?.items)) throw new ApiError('invalid_response', 0);
  return o.items;
}

function saveSession(o) {
  if (!o.accessToken || !o.refreshToken) throw new ApiError('invalid_response', 0);
  session.set({ access: o.accessToken, refresh: o.refreshToken, userId: o.user?.id });
}

const q = encodeURIComponent;

const sessionIdPattern = /^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i;
export function parseActiveSessions(response) {
  if (!Array.isArray(response?.items)) throw new ApiError('invalid_response', 0);
  const seen = new Set();
  let currents = 0;
  return response.items.map(row => {
    if (!row || typeof row.id !== 'string' || !sessionIdPattern.test(row.id) || seen.has(row.id.toLowerCase()) ||
        typeof row.current !== 'boolean' || typeof row.legacy !== 'boolean' ||
        (row.current && (row.legacy || ++currents > 1)) ||
        !['startedAt','refreshedAt','expiresAt'].every(k => typeof row[k] === 'string' && Number.isFinite(Date.parse(row[k]))))
      throw new ApiError('invalid_response', 0);
    seen.add(row.id.toLowerCase());
    return { id: row.id, current: row.current, legacy: row.legacy, startedAt: row.startedAt,
      refreshedAt: row.refreshedAt, expiresAt: row.expiresAt };
  });
}

function moderationId(id) {
  if (!Number.isSafeInteger(id) || id <= 0) throw new ApiError('invalid_id', 0);
  return id;
}
function moderationAck(o) {
  if (o?.ok !== true) throw new ApiError('invalid_response', 0);
  return o;
}

function discoveryGames(items) {
  if (!Array.isArray(items) || items.some(g => !g || !Number.isSafeInteger(g.id) || g.id <= 0 || typeof g.name !== 'string'))
    throw new ApiError('invalid_response', 0);
  return items;
}

function validateProfileId(id) {
  if(typeof id!=='string'||!sessionIdPattern.test(id))throw new ApiError('invalid_id',0);
}

export const api = {
  // ---- sign-in ----
  forgot: (email) => execute('POST', '/v1/auth/forgot', { email: email.trim() }, false),
  reset: (email, code, password) => execute('POST', '/v1/auth/reset', { email: email.trim(), code, password }, false),
  async login(email, password) { saveSession(await execute('POST', '/v1/auth/login', { email: email.trim(), password }, false)); },
  async register(email, password, name) {
    const b = { email: email.trim(), password };
    if (name.trim()) b.displayName = name.trim();
    saveSession(await execute('POST', '/v1/auth/register', b, false));
  },
  async deviceStart() {
    const ua = navigator.userAgent;
    const dev = /iPhone/.test(ua) ? 'iPhone' : /iPad/.test(ua) ? 'iPad' : /Android/.test(ua) ? 'Android' : /Mac/.test(ua) ? 'Mac' : /Windows/.test(ua) ? 'Windows' : 'Браузер';
    return execute('POST', '/v1/auth/device/start', { name: `${dev} · веб-версия` }, false);
  },
  async devicePoll(token) {
    const o = await execute('POST', '/v1/auth/device/poll', { pollToken: token }, false);
    if (o.status === 'ok') saveSession(o);
    return o.status;
  },
  /** Telegram Mini App: a linked Telegram account signs in at once. Returns 'ok' or { name } when not linked yet. */
  async tgSignIn(initData, create = false) {
    const o = await execute('POST', '/v1/auth/telegram', { initData, create }, false);
    if (o.status === 'ok') { saveSession(o); return 'ok'; }
    return o;
  },
  /** MAX Mini App: the server validates WebAppData and returns the shared Svaga ID session. */
  async maxSignIn(initData, create = false) {
    const o = await execute('POST', '/v1/auth/max', { initData, create }, false);
    if (o.status === 'ok') { saveSession(o); return 'ok'; }
    return o;
  },
  maxInfo: () => execute('GET', '/v1/max/info', undefined, false),
  maxLink: (initData) => call('POST', '/v1/max/link', { initData }),
  maxMe: () => call('GET', '/v1/max/me'),
  maxUnlink: () => call('DELETE', '/v1/max/link'),
  tgInfo: () => execute('GET', '/v1/telegram/info', undefined, false),
  tgLink: (initData) => call('POST', '/v1/telegram/link', { initData }),
  tgMe: () => call('GET', '/v1/telegram/me'),
  tgNotify: (on) => call('PUT', '/v1/telegram/notify', { on }),
  deviceApprove: (code) => call('POST', '/v1/auth/device/approve', { code }),
  /** Google / VK in the browser: the waiting device code is confirmed when the sign-in there finishes. */
  oauthUrl: (provider, code) => `${BASE}/v1/auth/oauth/${provider}/start?device=${q(code.replace('-', ''))}`,
  providers: () => execute('GET', '/v1/auth/providers', undefined, false),
  identities: () => call('GET', '/v1/me/identities'),
  identityLinkUrl: (provider) => call('POST', `/v1/me/identities/${provider}/start`, { ret: 'page' }).then((o) => o.url),
  unlinkIdentity: (provider) => call('DELETE', `/v1/me/identities/${provider}`),
  tgLinkUrl: () => call('POST', '/v1/telegram/link-start', {}).then((o) => o.url),
  activity: (days = 182) => call('GET', `/v1/me/activity?days=${days}`).then((o) => o.days || []),
  myEvents: (limit = 20) => call('GET', `/v1/me/events?limit=${limit}`).then((o) => o.items || []),
  async logout() {
    const revision = session.revision();
    await withAuthLock(async () => {
      if (session.revision() !== revision) return;
      const s = session.get();
      try { if (s.refresh) await execute('POST', '/v1/auth/logout', { refreshToken: s.refresh }, false); } catch { /* local logout anyway */ }
      if (session.revision() === revision) session.clear();
    });
  },

  // ---- profile ----
  me: () => call('GET', '/v1/me'),
  accountSecurity: () => call('GET', '/v1/me/account/security'),
  activeSessions: () => call('GET', '/v1/me/sessions').then(parseActiveSessions),
  revokeSession: async id => {
    if (typeof id !== 'string' || !sessionIdPattern.test(id)) throw new ApiError('invalid_session_id', 0);
    const result = await call('DELETE', '/v1/me/sessions/' + encodeURIComponent(id));
    if (result?.ok !== true) throw new ApiError('invalid_response', 0);
    return result;
  },
  emailLinkSend: (email, currentPassword) => call('POST', '/v1/me/email/link/send-code', { email: email.trim(), currentPassword }),
  emailLinkConfirm: (email, code) => call('POST', '/v1/me/email/link/confirm', { email: email.trim(), code }),
  passwordSet: (password) => call('POST', '/v1/me/password/set', { password }),
  passwordChange: (currentPassword, password) => call('POST', '/v1/me/password/change', { currentPassword, password }),
  deleteAccount: (currentPassword) => call('DELETE', '/v1/me', { confirm: 'DELETE', currentPassword }),
  emailSendCode: () => call('POST', '/v1/me/email/send-code', {}),
  emailConfirm: (code) => call('POST', '/v1/me/email/confirm', { code }),
  achievements: () => call('GET', '/v1/me/achievements'),
  rename: (name) => call('PATCH', '/v1/me', { displayName: name }),
  uploadAvatar: (blob) => call('PUT', '/v1/me/avatar', blob),
  deleteAvatar: () => call('DELETE', '/v1/me/avatar'),

  // ---- catalog ----
  async releaseFollows() {
    const o = await call('GET', '/v1/me/release-follows');
    if (!Array.isArray(o.ids) || o.ids.some(id => !Number.isSafeInteger(id) || id <= 0))
      throw new ApiError('invalid_response', 0);
    return [...new Set(o.ids)];
  },
  async setReleaseFollow(id, on) {
    if (!Number.isSafeInteger(id) || id <= 0 || typeof on !== 'boolean') throw new ApiError('invalid_id', 0);
    const o = await call(on ? 'PUT' : 'DELETE', `/v1/me/release-follows/${id}`);
    if (o.following !== on) throw new ApiError('invalid_response', 0);
    return o;
  },
  async recommendations() {
    const o = await call('GET', '/v1/me/recommendations');
    return { items: discoveryGames(o.items), personal: o.personal === true };
  },
  async onThisDay() {
    const o = await call('GET', '/v1/onthisday');
    const items = discoveryGames(o.items);
    if (!Array.isArray(o.platforms) || o.platforms.some(p => !p || typeof p.name !== 'string' ||
        !Number.isInteger(p.yearsAgo) || p.yearsAgo < 0 || !Number.isInteger(p.year)) ||
        items.some(g => !Number.isInteger(g.yearsAgo) || g.yearsAgo < 0))
      throw new ApiError('invalid_response', 0);
    return { items, platforms: o.platforms };
  },
  browse: (section, platform, offset) => call('GET', `/v1/catalog/browse?section=${section}&offset=${offset}${platform ? `&platform=${platform}` : ''}`),
  search: (text, platform, offset) => call('GET', `/v1/catalog/search?q=${q(text)}&offset=${offset}${platform ? `&platform=${platform}` : ''}`),
  game: (id) => call('GET', `/v1/catalog/games/${id}`),
  translation: (id, lang) => call('GET', `/v1/catalog/games/${id}/translation?lang=${lang}`).then((o) => o.summary || null).catch(() => null),
  similar: (id) => call('GET', `/v1/catalog/games/${id}/similar`).then((o) => o.similar || []).catch(() => []),
  async gamesByIds(ids) {
    const out = [];
    for (let i = 0; i < ids.length; i += 50) {
      const o = await call('GET', `/v1/catalog/games?ids=${ids.slice(i, i + 50).join(',')}`);
      out.push(...(o.items || []));
    }
    return out;
  },
  platforms: () => call('GET', '/v1/catalog/platforms').then((o) => o.items || []),

  // ---- library ----
  library: () => call('GET', '/v1/library').then(requiredItems),
  libraryState: () => call('GET', '/v1/library').then(o => {
    const items = requiredItems(o);
    if (o.conditionalWrites === true && items.some(i => !i || !Number.isInteger(i.gameId) || !/^[a-f0-9]{32}$/.test(i.revision || '')))
      throw new ApiError('invalid_response', 0);
    return { items, conditionalWrites: o.conditionalWrites === true };
  }),
  updateLibrary: (id, fields, revision) => call('PUT', (Object.hasOwn(fields,'plannedOn') ? `/v1/library/${id}/platform-plan` : `/v1/library/${id}`) + (revision === undefined ? '' : '?ifRevision=' + encodeURIComponent(revision)), fields).then(o => {
    if (Object.hasOwn(fields,'plannedOn') && !Array.isArray(o?.plannedOn)) throw Object.assign(new Error('invalid_response'),{code:'invalid_response',http:0});
    return o;
  }),
  removeFromLibrary: (id, revision) => call('DELETE', `/v1/library/${id}` + (revision === undefined ? '' : '?ifRevision=' + encodeURIComponent(revision))),
  playtime: () => call('GET', '/v1/me/playtime').then(requiredItems),
  setHours: (id, hours) => call('PUT', `/v1/me/playtime/${id}/total`, { hours }),

  // ---- season, bingo ----
  season: () => call('GET', '/v1/season'),
  seasonTop: (friends) => call('GET', `/v1/season/top?scope=${friends ? 'friends' : 'all'}`).then((o) => o.items || []),
  bingo: () => call('GET', '/v1/bingo'),

  // ---- friends ----
  friends: () => call('GET', '/v1/friends'),
  users: (text) => call('GET', `/v1/users?q=${q(text)}&offset=0`).then((o) => o.items || []),
  people: (text, offset, sort, seed) => call('GET', `/v1/users?q=${q(text)}&offset=${offset}&sort=${sort}&seed=${q(seed)}`),
  userFriends: (id) => call('GET', `/v1/users/${id}/friends`).then((o) => o.items || []),
  readAllMessages: () => call('POST', '/v1/messages/read-all', {}),
  clearReadNotifications: () => call('DELETE', '/v1/notifications'),
  reports: () => call('GET', '/v1/admin/reports').then((o) => o.items || []),
  cardEditor: (id) => call('GET', `/v1/admin/catalog/cards/${id}/editor`).then(o=>o.action),
  report: (id, query = '', offset = 0) => call('GET', `/v1/admin/reports/${id}` + (id === 'catalog-search' ? `?q=${q(query)}&offset=${offset}` : '')),
  reportAction: (a, values) => call(a.method || 'POST', a.path, { ...(a.body || {}), ...values }),
  friendAction(id, action) {
    if (action === 'add') return call('POST', `/v1/friends/${id}`);
    if (action === 'accept') return call('POST', `/v1/friends/${id}/accept`);
    return call('DELETE', `/v1/friends/${id}`);
  },
  feed: (offset) => call('GET', `/v1/feed/friends?offset=${offset}`).then((o) => o.items || []),
  publicProfile: (id) => call('GET', `/v1/users/${id}/profile`),
  async userLists(id) {
    validateProfileId(id);
    const o = await call('GET', `/v1/users/${id}/lists`);
    if (!Array.isArray(o.items)||o.items.some(x=>!x||!Number.isSafeInteger(x.id)||x.id<=0||typeof x.title!=='string'||typeof x.public!=='boolean'))
      throw new ApiError('invalid_response',0);
    return o.items.filter(x=>x.public||id.toLowerCase()===session.get().userId?.toLowerCase());
  },
  async userComments(id,offset=0) {
    validateProfileId(id);
    if(!Number.isInteger(offset)||offset<0||offset>2000)throw new ApiError('invalid_offset',0);
    const o=await call('GET',`/v1/users/${id}/comments?offset=${offset}`);
    if(!Array.isArray(o.items)||o.items.some(x=>!x||!Number.isSafeInteger(x.id)||x.id<=0||typeof x.body!=='string'||x.userId!==id))
      throw new ApiError('invalid_response',0);
    return o.items;
  },
  async compatibility(id) {
    validateProfileId(id);
    const o=await call('GET',`/v1/users/${id}/compat`);
    if(o?.hidden===true)return {hidden:true};
    if(o?.hidden!==false||!Number.isInteger(o.percent)||o.percent<0||o.percent>100||!Number.isInteger(o.shared)||o.shared<0||
       !['lovedBoth','theyHave','iHave'].every(k=>Array.isArray(o[k])&&o[k].length<=12&&o[k].every(n=>Number.isSafeInteger(n)&&n>0)))
      throw new ApiError('invalid_response',0);
    return {hidden:false,percent:o.percent,shared:o.shared,lovedBoth:o.lovedBoth,theyHave:o.theyHave,iHave:o.iHave};
  },

  // ---- events ----
  quests: () => call('GET', '/v1/quests').then((o) => o.items || []),
  quest: (id) => call('GET', `/v1/quests/${id}`),
  event: (id) => call('GET', `/v1/events/${id}`),
  eventVisit: (id) => call('POST', `/v1/events/${id}/visit`).catch(() => {}),
  /** The Creator marks a category's winner during the ceremony (null clears it). */
  eventResult: (id, cat, nominee) => call('PUT', `/v1/events/${id}/results/${cat}`, { nomineeId: nominee }),
  predict: (id, cat, nominee) => (nominee ? call('PUT', `/v1/events/${id}/predictions/${cat}`, { nomineeId: nominee }) : call('DELETE', `/v1/events/${id}/predictions/${cat}`)),

  // ---- wave 3 ----
  quizToday: () => call('GET', '/v1/quiz/today'),
  quizGuess: (gameId) => call('POST', '/v1/quiz/today/guess', { gameId }),
  quizBoard: (week) => call('GET', `/v1/quiz/leaderboard?period=${week ? 'week' : 'all'}`).then((o) => o.items || []),
  year: (y) => call('GET', `/v1/me/year?year=${y}`),
  diary: (y) => call('GET', `/v1/me/diary?year=${y || 'all'}`),
  holiday: () => call('GET', '/v1/holiday'),
  openDoor: (d) => call('POST', `/v1/holiday/doors/${d}`),
  raGame: (id) => call('GET', `/v1/me/ra/games/${id}`),
  collection: () => call('GET', '/v1/me/collection'),
  gameCopies: (id) => call('GET', `/v1/games/${id}/collection`).then((o) => o.items || []),
  async saveCopy(c) {
    if (!Number.isSafeInteger(c.gameId)||c.gameId<=0||
        (c.price!=null&&(!Number.isFinite(c.price)||c.price<0||c.price>1e9))||
        (c.condition!=null&&!['mint','good','fair','poor'].includes(c.condition))) throw new ApiError('invalid_copy',0);
    if(c.acquiredOn!=null){
      const day=c.acquiredOn,ms=Date.parse(day+'T00:00:00Z');
      if(!/^\d{4}-\d{2}-\d{2}$/.test(day)||!Number.isFinite(ms)||new Date(ms).toISOString().slice(0,10)!==day)throw new ApiError('invalid_date',0);
    }
    const result=await(c.id>0?call('PUT',`/v1/me/collection/${c.id}`,c):call('POST','/v1/me/collection',c));
    if(!Number.isSafeInteger(result.id)||result.id<=0||result.gameId!==c.gameId||(c.id>0&&result.id!==c.id))throw new ApiError('invalid_response',0);
    return result;
  },
  deleteCopy: (id) => call('DELETE', `/v1/me/collection/${id}`),
  popularLists: () => call('GET', '/v1/lists/popular?offset=0').then((o) => o.items || []),
  myLists: (gameId) => call('GET', `/v1/me/lists${gameId ? `?gameId=${gameId}` : ''}`).then((o) => o.items || []),
  gameList: (id) => call('GET', `/v1/lists/${id}`),
  createList: (title, description, isPublic, gameId) => call('POST', '/v1/lists', { title, public: isPublic, ...(description ? { description } : {}), ...(gameId ? { gameId } : {}) }),
  deleteList: (id) => call('DELETE', `/v1/lists/${id}`),
  async updateList(id, title, description, isPublic) {
    moderationId(id);
    if (typeof title !== 'string' || !title.trim() || title.trim().length > 80 ||
        typeof description !== 'string' || description.trim().length > 500 || typeof isPublic !== 'boolean')
      throw new ApiError('invalid_list', 0);
    return moderationAck(await call('PUT', `/v1/lists/${id}`, { title: title.trim(), description: description.trim() || null, public: isPublic }));
  },
  async reorderList(id, before, after) {
    const identity = session.revision();
    const active = () => {
      if (identity === null || session.revision() !== identity) throw new ApiError('session_changed', 0);
    };
    moderationId(id);
    const valid = a => Array.isArray(a) && a.length <= 200 && a.every(n => Number.isSafeInteger(n) && n > 0) && new Set(a).size === a.length;
    if (!valid(before) || !valid(after) || before.length !== after.length || after.some(n => !before.includes(n)))
      throw new ApiError('invalid_list_order', 0);
    active();
    const current = await api.gameList(id);
    active();
    if (current.mine !== true || !Array.isArray(current.items) ||
        JSON.stringify(current.items.map(x => x.gameId)) !== JSON.stringify(before))
      throw new ApiError('list_changed', 409);
    await moderationAck(await call('PUT', `/v1/lists/${id}/order`, { gameIds: after }));
    active();
    const confirmed = await api.gameList(id);
    active();
    if (confirmed.mine !== true || !Array.isArray(confirmed.items) ||
        JSON.stringify(confirmed.items.map(x => x.gameId)) !== JSON.stringify(after))
      throw new ApiError('list_changed', 409);
    return confirmed;
  },
  addToList: (id, gameId) => call('PUT', `/v1/lists/${id}/items/${gameId}`, {}),
  removeFromList: (id, gameId) => call('DELETE', `/v1/lists/${id}/items/${gameId}`),
  likeList: (id) => call('POST', `/v1/lists/${id}/like`),
  notifications: () => call('GET', '/v1/notifications?offset=0'),
  notifCount: () => call('GET', '/v1/notifications/count'),
  readAll: () => call('POST', '/v1/notifications/read', {}),
  comments: (gameId) => call('GET', `/v1/games/${gameId}/comments`).then((o) => o.items || []),
  allComments: () => call('GET', '/v1/comments?offset=0').then((o) => o.items || []),
  postComment: (gameId, body) => call('POST', `/v1/games/${gameId}/comments`, { body }),
  setLike: (id, like) => call(like ? 'POST' : 'DELETE', `/v1/comments/${id}/like`),
  deleteComment: (id) => call('DELETE', `/v1/comments/${id}`),

  // ---- wave 4 ----
  conversations: () => call('GET', '/v1/messages').then((o) => o.items || []),
  thread: (uid) => call('GET', `/v1/messages/${uid}`),
  async setBlocked(uid, on) {
    if (typeof uid !== 'string' || !sessionIdPattern.test(uid) || typeof on !== 'boolean' ||
        uid.toLowerCase() === session.get().userId?.toLowerCase()) throw new ApiError('invalid_id', 0);
    const o = await call(on ? 'PUT' : 'DELETE', `/v1/blocks/${uid}`);
    if (o.blocked !== on) throw new ApiError('invalid_response', 0);
    return o;
  },
  async hideMessage(id) {
    moderationId(id);
    return moderationAck(await call('DELETE', `/v1/messages/item/${id}`));
  },
  async reportMessage(id) {
    moderationId(id);
    return moderationAck(await call('POST', `/v1/messages/item/${id}/report`, {}));
  },
  async reportComment(id, news = false) {
    if (typeof news !== 'boolean') throw new ApiError('invalid_id', 0);
    moderationId(id);
    return moderationAck(await (news ? call('POST', `/v1/news-comments/${id}/report`, {}) : call('POST', `/v1/comments/${id}/report`, {})));
  },
  sendMessage: (uid, body) => call('POST', `/v1/messages/${uid}`, { body }),
  readThread: (uid) => call('POST', `/v1/messages/${uid}/read`, {}).catch(() => {}),
  news: (f = {}) => call('GET', `/v1/news?offset=${f.offset || 0}${f.q ? `&q=${encodeURIComponent(f.q)}` : ''}${f.category ? `&category=${f.category}` : ''}${f.parts ? `&parts=${encodeURIComponent(f.parts)}` : ''}`).then((o) => o.items || []),
  editNews: (id, fields) => call('PATCH', `/v1/news/${id}`, fields),
  setNewsLike: (id, like) => call(like ? 'POST' : 'DELETE', `/v1/news/${id}/like`),
  async likeNewsComment(id,on) {
    if(!Number.isSafeInteger(id)||id<=0||typeof on!=='boolean')throw new ApiError('invalid_comment',0);
    const o=await call(on?'POST':'DELETE',`/v1/news-comments/${id}/like`);
    if(o.liked!==on||!Number.isSafeInteger(o.likes)||o.likes<0)throw new ApiError('invalid_response',0);
    return o;
  },
  async invite() {
    const o=await call('GET','/v1/me/invite');
    if(!/^[A-Z0-9]{6}$/.test(o.code)||!Number.isSafeInteger(o.invited)||o.invited<0||typeof o.canRedeem!=='boolean')throw new ApiError('invalid_response',0);
    let link;try{link=new URL(o.link)}catch{throw new ApiError('invalid_response',0)}
    if(link.protocol!=='https:'||link.pathname!=='/i/'+o.code||link.username||link.password)throw new ApiError('invalid_response',0);
    return o;
  },
  async redeemInvite(code) {
    code=String(code).trim().toUpperCase();
    if(!/^[A-Z0-9]{6}$/.test(code))throw new ApiError('invalid_invite',0);
    const o=await call('POST','/v1/me/invite/redeem',{code});
    if(o.ok!==true)throw new ApiError('invalid_response',0);
    return o;
  },
  newsComments: (id) => call('GET', `/v1/news/${id}/comments?offset=0`).then((o) => o.items || []),
  postNewsComment: (id, body) => call('POST', `/v1/news/${id}/comments`, { body }),
  deleteNewsComment: (id) => call('DELETE', `/v1/news-comments/${id}`),
  postNews: (fields) => call('POST', '/v1/news', fields),
  deleteNews: (id) => call('DELETE', `/v1/news/${id}`),
  steamStatus: () => call('GET', '/v1/import/steam'),
  importSteam: (profile, playtime) => call('POST', '/v1/import/steam', { profile, playtime }),
  ra: () => call('GET', '/v1/me/ra'),
  linkRa: (username) => call('PUT', '/v1/me/ra', { username }),
  unlinkRa: () => call('DELETE', '/v1/me/ra'),
  importRa: () => call('POST', '/v1/me/ra/import'),
  cosmetics: () => call('GET', '/v1/me/cosmetics'),
  setCosmetics: (patch) => call('PUT', '/v1/me/cosmetics', patch),
  modQueue: () => call('GET', '/v1/admin/mod-queue'),
  modAction: (kind, id, remove) => call('POST', `/v1/admin/mod/${kind}/${id}`, { action: remove ? 'remove' : 'keep' }),
  feedback: (kind, text, log) => call('POST', '/v1/feedback', { kind, text, log, version: VERSION, device: navigator.platform || '' }),
  feedbackList: (status) => call('GET', `/v1/admin/feedback${status ? `?status=${status}` : ''}`),
  feedbackLog: (id) => call('GET', `/v1/admin/feedback/${id}/log`).then((o) => o.log),
  feedbackSet: (id, status) => call('POST', `/v1/admin/feedback/${id}`, { status }),
  platformMap: () => call('GET', '/v1/me/platform-map'),
  series: (id) => call('GET', `/v1/catalog/games/${id}/series`),
  pulseSections: () => call('GET', '/v1/admin/pulse/sections').then((o) => o.items || []),
  pulse: () => call('GET', '/v1/admin/pulse'),
  userGamesQueue: () => call('GET', '/v1/admin/user-games').then((o) => o.items || []),
  keepUserGame: (id) => call('POST', `/v1/admin/user-games/${id}/keep`),
  previewUserGameMerge: (id, into) => call('POST', `/v1/admin/user-games/${id}/merge-preview`, { intoId: into }),
  mergeUserGame: (id, into) => call('POST', `/v1/admin/user-games/${id}/merge`, { intoId: into }),
  deleteGame: (id) => call('DELETE', `/v1/admin/games/${id}`),
  hiddenGames: () => call('GET', '/v1/admin/hidden-games').then((o) => o.items || []),
  restoreGame: (id) => call('DELETE', `/v1/admin/hidden-games/${id}`),
  adminUsers: (text) => call('GET', `/v1/admin/users?q=${q(text)}`).then((o) => o.items || []),
  ban: (id) => call('POST', `/v1/admin/users/${id}/ban`, { reason: '' }),
  unban: (id) => call('POST', `/v1/admin/users/${id}/unban`, {}),
  setModerator: (id, on) => call('PUT', `/v1/admin/users/${id}/role`, { role: on ? 'moderator' : 'user' }),
};

export const avatarUrl = (id, v) => `${BASE}/v1/users/${id}/avatar?v=${v}`;

// ---------- which sections were opened (once per section per visit, no account attached) ----------
const seenSections = new Set();
let sectionQueue = [];
export function sectionOpened(name) {
  if (!/^[a-z][a-z0-9_]{1,30}$/.test(name) || seenSections.has(name)) return;
  seenSections.add(name);
  sectionQueue.push(name);
}
function flushSections() {
  if (!sectionQueue.length) return;
  const sections = sectionQueue; sectionQueue = [];
  const client = globalThis.WebApp?.initData ? 'max' : globalThis.Telegram?.WebApp?.initData ? 'tg' : 'web';
  fetch(`${BASE}/v1/pulse/views`, { method: 'POST', keepalive: true, headers: { 'Content-Type': 'application/json', 'X-Client': `svaga-archive-${client}/${VERSION}` },
    body: JSON.stringify({ sections }) }).catch(() => {});
}
setInterval(flushSections, 30000);
addEventListener('visibilitychange', () => { if (document.visibilityState === 'hidden') flushSections(); });
