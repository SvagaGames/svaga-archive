import test, { beforeEach, afterEach, after } from 'node:test';
import assert from 'node:assert/strict';

// Real shared client modules with a minimal browser storage/event environment.
// No production API, accounts or IndexedDB data are accessed.
const storage = new Map();
Object.defineProperty(globalThis, 'localStorage', {
  configurable: true,
  value: {
    getItem: (key) => storage.get(key) ?? null,
    setItem: (key, value) => storage.set(key, String(value)),
    removeItem: (key) => storage.delete(key),
  },
});
const eventHandlers = new Map();
globalThis.addEventListener = (name, fn) => { const list = eventHandlers.get(name) || []; list.push(fn); eventHandlers.set(name, list); };
const originalInterval = globalThis.setInterval;
const fixtureIntervals = new Set();
globalThis.setInterval = (...args) => {
  const timer = originalInterval(...args);
  fixtureIntervals.add(timer);
  return timer.unref();
};
const { api, session } = await import('../../docs/app/js/api.js');
const { offlineRepository, withAccountSync, offlineChangeKey } = await import('../../docs/app/js/offline.js');
const { store, update, sync, refreshAll, remember, setEntry, removeEntry, setHoursOffline, resolveLibraryConflict, toast } = await import('../../docs/app/js/core.js');
// Keep tracking intervals for dynamically imported sibling tabs as well.

const unexpectedFetch = async () => { throw new Error('unmocked test request'); };
globalThis.fetch = unexpectedFetch;
// The transport only consumes status, ok and text(). Avoid native Response
// streams in a mocked HTTP fixture; the integration file exercises real fetch.
const mockResponse = (body, { status = 200 } = {}) => ({
  status, ok: status >= 200 && status < 300,
  async text() { return body == null ? '' : String(body); },
});
const json = (body, status = 200) => mockResponse(JSON.stringify(body), { status });
const deferred = () => {
  let resolve, reject;
  const promise = new Promise((yes, no) => { resolve = yes; reject = no; });
  return { promise, resolve, reject };
};
const pathOf = (url) => new URL(url).pathname;
function login(userId = 'user-a') {
  session.set({ userId, access: 'access-' + userId, refresh: 'refresh-' + userId });
  update({ signedIn: true });
}
function abortable(signal) {
  return new Promise((resolve, reject) => {
    signal.addEventListener('abort', () => reject(signal.reason), { once: true });
  });
}
async function seed(userId = 'user-a') {
  await offlineRepository.saveSnapshot(userId, {
    library: [{ gameId: 1, status: 'playing', rating: null, note: null, favorite: false }],
    games: [{ id: 1, name: 'Cached game' }],
    playtime: [[1, 3600]],
  });
}

beforeEach(() => {
  storage.clear();
  update({ signedIn: false });
  login();
});
afterEach(() => {
  globalThis.fetch = unexpectedFetch;
  clearTimeout(toast.timer);
});

test('routine request timeout aborts a stalled fetch without clearing the session', async (t) => {
  t.mock.timers.enable({ apis: ['setTimeout'] });
  let signal;
  globalThis.fetch = (_, opts) => {
    signal = opts.signal;
    return abortable(signal);
  };
  const request = assert.rejects(api.me(), { code: 'network', http: 0 });
  assert.equal(signal.aborted, false);
  t.mock.timers.tick(30000);
  await request;
  assert.equal(signal.aborted, true);
  assert.equal(session.get().userId, 'user-a');
});

test('timeout also covers a stalled response body', async (t) => {
  t.mock.timers.enable({ apis: ['setTimeout'] });
  const reading = deferred();
  globalThis.fetch = async (_, opts) => ({
    ok: true, status: 200,
    text() { reading.resolve(); return abortable(opts.signal); },
  });
  const request = assert.rejects(api.me(), { code: 'network', http: 0 });
  await reading.promise;
  t.mock.timers.tick(30000);
  await request;
});

test('HTTP 200 HTML and missing library/playtime items are not accepted as successful data', async () => {
  globalThis.fetch = async () => mockResponse('<html>Maintenance</html>', { status: 200 });
  await assert.rejects(api.updateLibrary(1, { status: 'completed' }), { code: 'invalid_response', http: 0 });
  globalThis.fetch = async () => json({ ok: true });
  await assert.rejects(api.library(), { code: 'invalid_response' });
  await assert.rejects(api.playtime(), { code: 'invalid_response' });
  globalThis.fetch = async () => mockResponse(null, { status: 204 });
  await api.removeFromLibrary(1);
});

test('simultaneous 401 responses share a single token refresh', async () => {
  const refreshing = deferred();
  const started = deferred();
  let attempts = 0;
  globalThis.fetch = async (url, opts) => {
    if (pathOf(url) === '/v1/auth/refresh') {
      attempts++;
      started.resolve();
      return refreshing.promise;
    }
    if (opts.headers.Authorization === 'Bearer fresh-access') return json({ items: [] });
    return json({ error: 'expired' }, 401);
  };
  const one = api.library();
  const two = api.playtime();
  await started.promise;
  refreshing.resolve(json({ accessToken: 'fresh-access', refreshToken: 'fresh-refresh' }));
  assert.deepEqual(await Promise.all([one, two]), [[], []]);
  assert.equal(attempts, 1);
  assert.equal(session.get().refresh, 'fresh-refresh');
});

test('a late token refresh cannot overwrite or retry a request as a different account', async () => {
  const refreshing = deferred();
  const started = deferred();
  const headers = [];
  globalThis.fetch = async (url, opts) => {
    if (pathOf(url) === '/v1/auth/refresh') {
      started.resolve();
      return refreshing.promise;
    }
    headers.push(opts.headers.Authorization);
    return json({ error: 'expired' }, 401);
  };
  const request = assert.rejects(api.updateLibrary(1, { status: 'completed' }), { code: 'session_changed' });
  await started.promise;
  update({ signedIn: false });
  login('user-b');
  refreshing.resolve(json({ accessToken: 'late-access', refreshToken: 'late-refresh' }));
  await request;
  assert.deepEqual(headers, ['Bearer access-user-a']);
  assert.equal(session.get().access, 'access-user-b');
});

test('offline cold start restores the library before /me completes', async () => {
  await seed();
  await offlineRepository.enqueue('user-a', { kind: 'library', gameId: 1, fields: { status: 'completed' } });
  await offlineRepository.enqueue('user-a', { kind: 'hours', gameId: 1, hours: 2.5 });
  const profile = deferred();
  globalThis.fetch = async (url) => {
    if (pathOf(url) === '/v1/me') return profile.promise;
    throw new Error('offline');
  };
  const startup = refreshAll();
  // Wait for the independent library job, not the still pending /me request.
  await sync();
  assert.equal(store.profile, null);
  assert.equal(store.libraryLoaded, true);
  assert.equal(store.library.get(1).status, 'completed');
  assert.equal(store.games.get(1).name, 'Cached game');
  assert.equal(store.playtime.get(1), 9000);
  assert.equal(store.pendingSync, 2);
  assert.ok(store.syncError);
  profile.reject(new Error('offline'));
  await startup;
  assert.equal((await offlineRepository.pending('user-a')).length, 2);
});

test('rejected queued hours are not overwritten by the server total and retry succeeds', async () => {
  await seed();
  await offlineRepository.enqueue('user-a', { kind: 'hours', gameId: 1, hours: 2.5 });
  let fail = true;
  let serverSeconds = 3600;
  globalThis.fetch = async (url, opts) => {
    switch (pathOf(url)) {
      case '/v1/me/playtime/1/total':
        if (fail) return json({ error: 'unavailable' }, 503);
        serverSeconds = Math.round(JSON.parse(opts.body).hours * 3600);
        return json({ seconds: serverSeconds });
      case '/v1/library': return json({ items: [{ gameId: 1, status: 'playing' }] });
      case '/v1/me/playtime': return json({ items: [{ gameId: 1, seconds: serverSeconds }] });
      default: throw new Error('unexpected request: ' + url);
    }
  };
  await sync();
  assert.equal(store.playtime.get(1), 9000);
  assert.equal(store.pendingSync, 1);
  assert.ok(store.syncError);
  assert.equal(store.syncedAt, null);
  assert.equal((await offlineRepository.load('user-a')).snapshot.playtime[0][1], 9000);
  fail = false;
  await sync();
  assert.equal(store.playtime.get(1), 9000);
  assert.equal(store.pendingSync, 0);
  assert.equal(store.syncError, null);
  assert.ok(store.syncedAt);

  // Zero hours is a legitimate local deletion, not a missing pending value.
  await offlineRepository.enqueue('user-a', { kind: 'hours', gameId: 1, hours: 0 });
  fail = true;
  await sync();
  assert.equal(store.playtime.has(1), false);
  assert.equal(store.pendingSync, 1);
});

test('invalid library response preserves the last successful cached snapshot', async () => {
  await seed();
  globalThis.fetch = async () => json({ ok: true });
  await sync();
  assert.equal(store.library.get(1).status, 'playing');
  assert.ok(store.syncError);
  assert.equal((await offlineRepository.load('user-a')).snapshot.library.length, 1);
});

test('early game card requests cannot replace the saved library with an empty snapshot', async () => {
  await seed();
  remember([{ id: 9, name: 'Other game' }]);
  assert.equal((await offlineRepository.load('user-a')).snapshot.library[0].gameId, 1);
});

test('switching accounts during queue replay retains the old account queue and clears private state', async () => {
  await seed();
  await offlineRepository.enqueue('user-a', { kind: 'library', gameId: 1, fields: { status: 'completed' } });
  await offlineRepository.enqueue('user-a', { kind: 'library', gameId: 2, fields: { status: 'playing' } });
  const started = deferred();
  const response = deferred();
  const calls = [];
  globalThis.fetch = async (url) => {
    calls.push(pathOf(url));
    started.resolve();
    return response.promise;
  };
  const job = sync();
  await started.promise;
  assert.equal(store.library.get(1).status, 'completed');
  update({ signedIn: false });
  login('user-b');
  response.resolve(json({ status: 'completed' }));
  await job;
  assert.deepEqual(calls, ['/v1/library/1']);
  assert.equal((await offlineRepository.pending('user-a')).length, 2);
  assert.equal((await offlineRepository.pending('user-b')).length, 0);
  assert.equal(store.library.size, 0);
  assert.equal(store.games.size, 0);
  assert.equal(store.playtime.size, 0);
  assert.equal(store.pendingSync, 0);
});

test('invalid response to a direct library edit leaves its durable mutation queued', async () => {
  await seed();
  globalThis.fetch = async () => { throw new Error('offline'); };
  await sync();
  globalThis.fetch = async () => mockResponse('<html>Maintenance</html>', { status: 200 });
  assert.equal(await setEntry(1, { status: 'completed' }), true);
  assert.equal(store.library.get(1).status, 'completed');
  assert.equal((await offlineRepository.pending('user-a')).length, 1);
});

test('a late direct library edit cannot alter the next account state', async () => {
  const started = deferred();
  const response = deferred();
  globalThis.fetch = async () => { started.resolve(); return response.promise; };
  const edit = setEntry(1, { status: 'completed' });
  await started.promise;
  update({ signedIn: false });
  login('user-b');
  response.resolve(json({ status: 'completed' }));
  assert.equal(await edit, false);
  assert.equal(store.library.size, 0);
  assert.equal(store.pendingSync, 0);
  assert.equal((await offlineRepository.pending('user-a')).length, 1);
  assert.equal((await offlineRepository.pending('user-b')).length, 0);
});

test('account-security calls send authenticated methods and exact bodies', async () => {
  const requests = [];
  globalThis.fetch = async (url, opts) => {
    requests.push([opts.method, pathOf(url), opts.body ? JSON.parse(opts.body) : undefined, opts.headers.Authorization]);
    return json({ ok: true, reauthenticate: true });
  };
  await api.accountSecurity();
  await api.emailLinkSend(' mail@example.test ', 'old-password');
  await api.emailLinkConfirm('mail@example.test', '123456');
  await api.passwordSet('new-password');
  await api.passwordChange('old-password', 'new-password');
  await api.deleteAccount('new-password');
  assert.deepEqual(requests, [
    ['GET', '/v1/me/account/security', undefined, 'Bearer access-user-a'],
    ['POST', '/v1/me/email/link/send-code', { email: 'mail@example.test', currentPassword: 'old-password' }, 'Bearer access-user-a'],
    ['POST', '/v1/me/email/link/confirm', { email: 'mail@example.test', code: '123456' }, 'Bearer access-user-a'],
    ['POST', '/v1/me/password/set', { password: 'new-password' }, 'Bearer access-user-a'],
    ['POST', '/v1/me/password/change', { currentPassword: 'old-password', password: 'new-password' }, 'Bearer access-user-a'],
    ['DELETE', '/v1/me', { confirm: 'DELETE', currentPassword: 'new-password' }, 'Bearer access-user-a'],
  ]);
});

test('failed destructive request does not clear session or offline records', async () => {
  await seed();
  globalThis.fetch = async () => json({ error: 'invalid_credentials' }, 400);
  await assert.rejects(api.deleteAccount('wrong-password'));
  assert.equal(session.get().userId, 'user-a');
  assert.ok((await offlineRepository.load('user-a')).snapshot);
});

test('clearing one deleted account preserves a different account and its pending queue', async () => {
  await seed('user-a'); await seed('user-b');
  await offlineRepository.enqueue('user-b', { kind: 'library', gameId: 2, fields: { status: 'completed' } });
  await offlineRepository.clear('user-a');
  assert.equal((await offlineRepository.load('user-a')).snapshot, null);
  assert.ok((await offlineRepository.load('user-b')).snapshot);
  assert.equal((await offlineRepository.pending('user-b')).length, 1);
});


test('a new online edit sends the complete compacted offline mutation', async () => {
  await seed();
  await offlineRepository.enqueue('user-a', { kind: 'library', gameId: 1, fields: { status: 'completed' } });
  let serverItem = { gameId: 1, status: 'playing' };
  const writes = [];
  globalThis.fetch = async (url, opts) => {
    switch (pathOf(url)) {
      case '/v1/library/1':
        writes.push(JSON.parse(opts.body));
        serverItem = { ...serverItem, ...writes.at(-1) };
        return json(serverItem);
      case '/v1/library': return json({ items: [serverItem] });
      case '/v1/me/playtime': return json({ items: [] });
      default: throw new Error('unexpected request: ' + url);
    }
  };
  assert.equal(await setEntry(1, { rating: 9 }), true);
  assert.deepEqual(writes, [{ status: 'completed', rating: 9 }]);
  assert.equal(store.library.get(1).status, 'completed');
  assert.equal(store.library.get(1).rating, 9);
  assert.equal((await offlineRepository.pending('user-a')).length, 0);
});

test('a rejected earlier edit blocks new playtime and removal writes without dropping them', async () => {
  await seed();
  await offlineRepository.enqueue('user-a', { kind: 'library', gameId: 1, fields: { status: 'completed' } });
  const writes = [];
  globalThis.fetch = async (url, opts) => {
    const path = pathOf(url);
    if (opts.method === 'PUT' || opts.method === 'DELETE') {
      writes.push(path);
      return json({ error: 'validation_failed' }, 422);
    }
    if (path === '/v1/library') return json({ items: [{ gameId: 1, status: 'playing' }] });
    if (path === '/v1/me/playtime') return json({ items: [] });
    throw new Error('unexpected request: ' + url);
  };
  assert.equal(await setHoursOffline(2, 3), true);
  assert.equal(await removeEntry(2), true);
  assert.deepEqual(writes, ['/v1/library/1', '/v1/library/1']);
  assert.deepEqual((await offlineRepository.pending('user-a')).map(m => m.kind), ['library', 'hours', 'remove']);
  assert.equal(store.playtime.get(2), 10800);
  assert.ok(store.syncError);
});

test('an edit during replay waits for the older write and then sends the newer value', async () => {
  await seed();
  const started = deferred(), first = deferred();
  let serverItem = { gameId: 1, status: 'playing' };
  const writes = [];
  globalThis.fetch = async (url, opts) => {
    switch (pathOf(url)) {
      case '/v1/library/1': {
        const fields = JSON.parse(opts.body);
        writes.push(fields);
        if (writes.length === 1) { started.resolve(); await first.promise; }
        serverItem = { ...serverItem, ...fields };
        return json(serverItem);
      }
      case '/v1/library': return json({ items: [serverItem] });
      case '/v1/me/playtime': return json({ items: [] });
      default: throw new Error('unexpected request: ' + url);
    }
  };
  const oldEdit = setEntry(1, { rating: 3 });
  await started.promise;
  const newEdit = setEntry(1, { rating: 9 });
  // Wait until the second edit is durable while the first request is stalled.
  for (let i = 0; i < 50; i++) {
    if ((await offlineRepository.pending('user-a')).some(m => m.fields?.rating === 9)) break;
    await new Promise(resolve => setImmediate(resolve));
  }
  try {
    assert.equal((await offlineRepository.pending('user-a'))[0].fields.rating, 9);
    assert.deepEqual(writes, [{ rating: 3 }]);
  } finally { first.resolve(); }
  assert.deepEqual(await Promise.all([oldEdit, newEdit]), [true, true]);
  assert.deepEqual(writes, [{ rating: 3 }, { rating: 9 }]);
  assert.equal(store.library.get(1).rating, 9);
  assert.equal((await offlineRepository.pending('user-a')).length, 0);
});


const revisionA = 'a'.repeat(32), revisionB = 'b'.repeat(32), revisionC = 'c'.repeat(32);
function conditionalServer() {
  let item = { gameId: 1, status: 'playing', rating: 3, revision: revisionA };
  let supported = true;
  const writes = [];
  globalThis.fetch = async (url, opts) => {
    const u = new URL(url);
    if (u.pathname === '/v1/library') return json({ items: item ? [item] : [], conditionalWrites: supported });
    if (u.pathname === '/v1/me/playtime') return json({ items: [] });
    if (u.pathname === '/v1/games/batch') return json({ items: [] });
    if (u.pathname === '/v1/library/1') {
      const expected = u.searchParams.get('ifRevision');
      writes.push({ method: opts.method, expected });
      if (supported && expected !== null && expected !== (item?.revision || 'missing')) return json({ error: 'library_conflict' }, 409);
      if (opts.method === 'DELETE') { item = null; return json({ ok: true }); }
      item = { ...item, gameId: 1, ...JSON.parse(opts.body), revision: revisionC };
      return json(item);
    }
    throw new Error('unexpected request: ' + url);
  };
  return { writes, change: value => { item = value; }, read: () => item, support: value => { supported = value; } };
}

test('conflicting edit retains its original revision and lets the user keep the server version', async () => {
  await seed();
  const server = conditionalServer();
  await sync();
  server.change({ gameId: 1, status: 'playing', rating: 8, revision: revisionB });
  assert.equal(await setEntry(1, { rating: 9 }), true);
  const conflict = store.libraryConflict;
  assert.equal(conflict.server.rating, 8);
  assert.equal(conflict.mutation.fields.rating, 9);
  assert.equal(conflict.mutation.baseRevision, revisionA);
  assert.equal((await offlineRepository.pending('user-a')).length, 1);
  assert.equal(await resolveLibraryConflict('server', conflict.mutation.id), true);
  assert.equal(store.library.get(1).rating, 8);
  assert.equal(store.libraryConflict, null);
  assert.equal((await offlineRepository.pending('user-a')).length, 0);
  assert.equal(server.writes.length, 1);
});

test('choosing the local edit retries with the reviewed revision, not a newer unreviewed revision', async () => {
  await seed();
  const server = conditionalServer();
  await sync();
  server.change({ gameId: 1, status: 'playing', rating: 8, revision: revisionB });
  await setEntry(1, { rating: 9 });
  const first = store.libraryConflict;
  server.change({ gameId: 1, status: 'playing', rating: 6, revision: revisionC });
  await resolveLibraryConflict('local', first.mutation.id);
  assert.equal(server.read().rating, 6);
  assert.equal(store.libraryConflict.server.rating, 6);
  assert.deepEqual(server.writes.map(x => x.expected), [revisionA, revisionB]);
  await resolveLibraryConflict('local', store.libraryConflict.mutation.id);
  assert.equal(server.read().rating, 9);
  assert.equal(store.libraryConflict, null);
  assert.equal((await offlineRepository.pending('user-a')).length, 0);
});

test('protected removal is never sent unconditionally after a server rollback', async () => {
  await seed();
  const server = conditionalServer();
  await sync();
  server.support(false);
  await removeEntry(1);
  assert.equal(server.writes.length, 0);
  assert.equal((await offlineRepository.pending('user-a'))[0].baseRevision, revisionA);
  assert.ok(store.syncError);
  server.support(true);
  await sync();
  assert.deepEqual(server.writes, [{ method: 'DELETE', expected: revisionA }]);
  assert.equal(server.read(), null);
  assert.equal((await offlineRepository.pending('user-a')).length, 0);
});


// Model origin-wide Web Locks with a FIFO exclusive lock per name.
function mockWebLocks(t) {
  const original = Object.getOwnPropertyDescriptor(globalThis.navigator, 'locks');
  const tails = new Map();
  Object.defineProperty(globalThis.navigator, 'locks', { configurable: true, value: {
    request(name, options, work) {
      assert.equal(options.mode, 'exclusive');
      const run = (tails.get(name) || Promise.resolve()).catch(() => {}).then(work);
      tails.set(name, run);
      return run;
    },
  } });
  t.after(() => {
    if (original) Object.defineProperty(globalThis.navigator, 'locks', original);
    else delete globalThis.navigator.locks;
  });
}

test('two tab replays are exclusive per account and reread the durable queue after waiting', async t => {
  mockWebLocks(t);
  await seed();
  await offlineRepository.enqueue('user-a', { kind: 'library', gameId: 1, fields: { rating: 8 } });
  const started = deferred(), release = deferred();
  const writes = [];
  const one = withAccountSync('user-a', () => offlineRepository.flush('user-a', {
    async updateLibrary(id, fields) { writes.push(fields.rating); started.resolve(); await release.promise; },
  }));
  await started.promise;
  let secondStarted = false;
  const two = withAccountSync('user-a', async () => {
    secondStarted = true;
    return offlineRepository.flush('user-a', { async updateLibrary(id, fields) { writes.push(fields.rating); } });
  });
  await withAccountSync('user-b', async () => { assert.equal(secondStarted, false); });
  assert.equal(secondStarted, false);
  release.resolve();
  await Promise.all([one, two]);
  assert.deepEqual(writes, [8]);
  assert.equal((await offlineRepository.pending('user-a')).length, 0);
});

test('a rejected tab job releases the lock for the next tab', async t => {
  mockWebLocks(t);
  await assert.rejects(withAccountSync('user-a', async () => { throw Error('crashed'); }), /crashed/);
  assert.equal(await withAccountSync('user-a', async () => 42), 42);
});

test('catalog cache writes cannot overwrite a newer library or playtime checkpoint', async () => {
  await seed();
  globalThis.fetch = async () => { throw Error('offline'); };
  await sync();
  await offlineRepository.saveSnapshot('user-a', { library: [{ gameId: 1, status: 'completed', rating: 9 }], games: [], playtime: [[1, 7200]] });
  remember([{ id: 2, name: 'New card' }]);
  await new Promise(resolve => setImmediate(resolve));
  const saved = (await offlineRepository.load('user-a')).snapshot;
  assert.equal(saved.library[0].rating, 9);
  assert.deepEqual(saved.playtime, [[1, 7200]]);
  assert.ok(saved.games.some(g => g.id === 2));
});

test('sibling storage notification reloads only the current account and does not send requests', async () => {
  await seed();
  let requests = 0;
  globalThis.fetch = async () => { requests++; throw Error('offline'); };
  await sync();
  const before = requests;
  await offlineRepository.saveSnapshot('user-a', { library: [{ gameId: 1, status: 'completed', rating: 9 }], games: [], playtime: [[1, 7200]] });
  await offlineRepository.saveSnapshot('user-b', { library: [{ gameId: 2, status: 'playing' }], games: [], playtime: [] });
  for (const fn of eventHandlers.get('storage') || []) fn({ key: offlineChangeKey('user-b') });
  await new Promise(resolve => setImmediate(resolve));
  assert.equal(store.library.get(1).status, 'playing');
  for (const fn of eventHandlers.get('storage') || []) fn({ key: offlineChangeKey('user-a') });
  await new Promise(resolve => setImmediate(resolve));
  assert.equal(store.library.get(1).rating, 9);
  assert.equal(store.library.has(2), false);
  assert.equal(store.playtime.get(1), 7200);
  assert.equal(requests, before);
});


test('independent tab modules serialize rotation of a single-use refresh token', async t => {
  mockWebLocks(t);
  const sibling = await import('../../docs/app/js/api.js?tab=refresh');
  const started = deferred(), release = deferred();
  let refreshes = 0;
  const originalRevision = session.revision();
  globalThis.fetch = async (url, opts) => {
    if (pathOf(url) === '/v1/auth/refresh') {
      refreshes++;
      started.resolve();
      await release.promise;
      return json({ accessToken: 'new-access', refreshToken: 'new-refresh' });
    }
    if (opts.headers.Authorization === 'Bearer new-access') return json({ items: [] });
    return json({ error: 'expired' }, 401);
  };
  const a = api.library(), b = sibling.api.playtime();
  await started.promise;
  await new Promise(resolve => setImmediate(resolve));
  try { assert.equal(refreshes, 1); }
  finally { release.resolve(); }
  assert.deepEqual(await Promise.all([a, b]), [[], []]);
  assert.equal(refreshes, 1);
  assert.equal(session.get().refresh, 'new-refresh');
  assert.equal(session.revision(), originalRevision);
});

test('same-account sign-in in another tab invalidates a stale response', async () => {
  const sibling = await import('../../docs/app/js/api.js?tab=relogin');
  const response = deferred(), started = deferred();
  globalThis.fetch = async () => { started.resolve(); return response.promise; };
  const pending = assert.rejects(api.me(), { code: 'session_changed' });
  await started.promise;
  sibling.session.set({ userId: 'user-a', access: 'second-access', refresh: 'second-refresh' });
  response.resolve(json({ id: 'user-a' }));
  await pending;
  assert.equal(session.get().access, 'second-access');
});

test('refresh maintenance error retains session and offline changes', async () => {
  await seed();
  await offlineRepository.enqueue('user-a', { kind: 'library', gameId: 1, fields: { rating: 8 } });
  globalThis.fetch = async url => pathOf(url) === '/v1/auth/refresh'
    ? json({ error: 'maintenance' }, 503) : json({ error: 'expired' }, 401);
  await assert.rejects(api.me(), { http: 503 });
  assert.equal(session.get().userId, 'user-a');
  assert.equal(store.signedIn, true);
  assert.equal((await offlineRepository.pending('user-a')).length, 1);
});

test('sibling logout clears private view but retains account checkpoint and queue', async () => {
  await seed();
  await offlineRepository.enqueue('user-a', { kind: 'library', gameId: 1, fields: { rating: 8 } });
  globalThis.fetch = async () => { throw Error('offline'); };
  await sync();
  assert.equal(store.library.get(1).rating, 8);
  const sibling = await import('../../docs/app/js/api.js?tab=logout');
  sibling.session.clear();
  for (const fn of eventHandlers.get('storage') || []) fn({ key: 'svaga.session' });
  assert.equal(store.signedIn, false);
  assert.equal(store.library.size, 0);
  assert.equal(store.playtime.size, 0);
  assert.equal(store.games.size, 0);
  assert.equal((await offlineRepository.pending('user-a')).length, 1);
});

test('logout waits for an in-flight refresh and revokes the latest token', async t => {
  mockWebLocks(t);
  const sibling = await import('../../docs/app/js/api.js?tab=logout-refresh');
  const started = deferred(), release = deferred();
  let revoked;
  globalThis.fetch = async (url, opts) => {
    const path = pathOf(url);
    if (path === '/v1/auth/refresh') {
      started.resolve();
      await release.promise;
      return json({ accessToken: 'rotated-access', refreshToken: 'rotated-refresh' });
    }
    if (path === '/v1/auth/logout') {
      revoked = JSON.parse(opts.body).refreshToken;
      return json({ ok: true });
    }
    if (opts.headers.Authorization === 'Bearer rotated-access') return json({ items: [] });
    return json({ error: 'expired' }, 401);
  };
  const call = api.library().catch(e => e);
  await started.promise;
  const logout = sibling.api.logout();
  release.resolve();
  await Promise.all([call, logout]);
  assert.equal(revoked, 'rotated-refresh');
  assert.equal(session.get().access, undefined);
});


test('active sessions accept only validated public fields and reject malformed responses', async () => {
  const id = '12345678-1234-1234-1234-123456789abc';
  const row = { id, current: true, legacy: false, startedAt: '2026-12-20T00:00:00Z',
    refreshedAt: '2026-12-21T00:00:00Z', expiresAt: '2027-06-20T00:00:00Z' };
  globalThis.fetch = async () => json({ items: [{ ...row, refreshToken: 'never expose' }] });
  assert.deepEqual(await api.activeSessions(), [row]);
  for (const body of [{}, { items: [row, row] }, { items: [{ ...row, current: 'false' }] },
    { items: [{ ...row, expiresAt: 'bad' }] }, { items: [{ ...row, legacy: true }] }]) {
    globalThis.fetch = async () => json(body);
    await assert.rejects(api.activeSessions(), { code: 'invalid_response' });
  }
});

test('session revocation validates ID and server acknowledgement without clearing local account', async () => {
  const id = '12345678-1234-1234-1234-123456789abc';
  let requests = 0;
  globalThis.fetch = async (url, options) => {
    requests++;
    assert.equal(pathOf(url), '/v1/me/sessions/' + id);
    assert.equal(options.method, 'DELETE');
    return json({ ok: true });
  };
  await assert.rejects(api.revokeSession('../me'), { code: 'invalid_session_id' });
  assert.equal(requests, 0);
  assert.deepEqual(await api.revokeSession(id), { ok: true });
  assert.equal(session.get().userId, 'user-a');
  globalThis.fetch = async () => json({ ok: false });
  await assert.rejects(api.revokeSession(id), { code: 'invalid_response' });
  globalThis.fetch = async () => json({ error: 'not_found' }, 404);
  await assert.rejects(api.activeSessions(), { http: 404 });
  assert.equal(session.get().userId, 'user-a');
});


test('a sibling checkpoint must not silently rebase a displayed edit', async () => {
  await seed();
  const server = conditionalServer();
  await sync();
  assert.equal(store.library.get(1).rating, 3);
  server.change({ gameId: 1, status: 'playing', rating: 8, revision: revisionB });
  await offlineRepository.saveSnapshot('user-a', {
    library: [{ gameId: 1, status: 'playing', rating: 8, revision: revisionB }],
    games: [], playtime: [],
  }, [[1, revisionB]]);
  // This tab has not received its storage event yet.
  assert.equal(store.library.get(1).rating, 3);
  await setEntry(1, { rating: 9 });
  assert.deepEqual(server.writes.map(x => x.expected), [revisionA]);
  assert.equal(server.read().rating, 8);
  assert.equal(store.libraryConflict.mutation.baseRevision, revisionA);
  const checkpoint = await offlineRepository.load('user-a');
  assert.equal(checkpoint.snapshot.library[0].rating, 8);
  assert.equal(checkpoint.pending[0].fields.rating, 9);
});

// Diagnostic only: never force process.exit or hide unfinished asynchronous work.
after(() => {
  clearTimeout(toast.timer);
  globalThis.fetch = unexpectedFetch;
  for (const timer of fixtureIntervals) clearInterval(timer);
  fixtureIntervals.clear();
  globalThis.setInterval = originalInterval;
});


test('moderation calls match server semantics and require explicit acknowledgement', async () => {
  const peer = '12345678-1234-1234-1234-123456789abc';
  const calls = [];
  globalThis.fetch = async (url, opts) => {
    calls.push([opts.method, pathOf(url)]);
    if (pathOf(url).startsWith('/v1/blocks/')) return json({ blocked: opts.method === 'PUT' });
    return json({ ok: true });
  };
  await api.setBlocked(peer, true);
  await api.setBlocked(peer, false);
  await api.hideMessage(12);
  await api.reportMessage(13);
  await api.reportComment(14);
  await api.reportComment(15, true);
  assert.deepEqual(calls, [
    ['PUT', '/v1/blocks/' + peer], ['DELETE', '/v1/blocks/' + peer],
    ['DELETE', '/v1/messages/item/12'], ['POST', '/v1/messages/item/13/report'],
    ['POST', '/v1/comments/14/report'], ['POST', '/v1/news-comments/15/report'],
  ]);
  await assert.rejects(api.hideMessage(-1), { code: 'invalid_id' });
  await assert.rejects(api.reportComment('1/2'), { code: 'invalid_id' });
  await assert.rejects(api.setBlocked('../me', true), { code: 'invalid_id' });
  assert.equal(calls.length, 6);
  globalThis.fetch = async () => json({ ok: false });
  await assert.rejects(api.reportMessage(13), { code: 'invalid_response' });
  globalThis.fetch = async () => json({ error: 'not_found' }, 404);
  await assert.rejects(api.reportMessage(13), { http: 404 });
  assert.equal(session.get().userId, 'user-a');
});


test('discovery endpoints validate release subscriptions and anniversary envelopes', async () => {
  const calls=[];
  globalThis.fetch=async(url,opts)=>{
    const path=pathOf(url);calls.push([opts.method,path]);
    if(path==='/v1/me/release-follows')return json({ids:[1,2,1]});
    if(path==='/v1/me/release-follows/1')return json({following:opts.method==='PUT'});
    if(path==='/v1/onthisday')return json({items:[{id:1,name:'Game',yearsAgo:20}],platforms:[{name:'Console',year:2006,yearsAgo:20}]});
    return json({items:[{id:2,name:'Recommendation'}],personal:false});
  };
  assert.deepEqual(await api.releaseFollows(),[1,2]);
  await api.setReleaseFollow(1,true);await api.setReleaseFollow(1,false);
  assert.equal((await api.onThisDay()).items[0].yearsAgo,20);
  assert.equal((await api.recommendations()).personal,false);
  assert.deepEqual(calls,[['GET','/v1/me/release-follows'],['PUT','/v1/me/release-follows/1'],['DELETE','/v1/me/release-follows/1'],['GET','/v1/onthisday'],['GET','/v1/me/recommendations']]);
  await assert.rejects(api.setReleaseFollow(-1,true),{code:'invalid_id'});
  globalThis.fetch=async()=>json({following:false});
  await assert.rejects(api.setReleaseFollow(1,true),{code:'invalid_response'});
  globalThis.fetch=async()=>json({items:[]});
  await assert.rejects(api.onThisDay(),{code:'invalid_response'});
  await assert.rejects(api.releaseFollows(),{code:'invalid_response'});
});


test('list order checks full membership and verifies server order', async () => {
  let order=[1,2,3], writes=0;
  globalThis.fetch=async(url,opts)=>{
    if(opts.method==='PUT'){writes++;order=JSON.parse(opts.body).gameIds;return json({ok:true});}
    return json({mine:true,items:order.map(gameId=>({gameId}))});
  };
  await assert.rejects(api.reorderList(2,[1,2,3],[2,2,1]),{code:'invalid_list_order'});
  await assert.rejects(api.reorderList(2,[2,1,3],[3,2,1]),{code:'list_changed'});
  assert.equal(writes,0);
  assert.deepEqual((await api.reorderList(2,[1,2,3],[3,1,2])).items.map(x=>x.gameId),[3,1,2]);
  assert.equal(writes,1);
  globalThis.fetch=async(url,opts)=>opts.method==='PUT'?json({ok:true}):json({mine:true,items:order.map(gameId=>({gameId}))});
  await assert.rejects(api.reorderList(2,[3,1,2],[1,2,3]),{code:'list_changed'});
});
test('list metadata requires confirmation and sends explicit private and cleared description', async () => {
  globalThis.fetch=async(url,opts)=>{
    assert.equal(pathOf(url),'/v1/lists/2');assert.equal(opts.method,'PUT');
    assert.deepEqual(JSON.parse(opts.body),{title:'New title',description:null,public:false});
    return json({ok:true});
  };
  await api.updateList(2,' New title ',' ',false);
  await assert.rejects(api.updateList(2,' ','',false),{code:'invalid_list'});
  globalThis.fetch=async()=>json({ok:false});
  await assert.rejects(api.updateList(2,'Title','',false),{code:'invalid_response'});
});


test('profile extras preserve private compatibility and reject foreign private lists', async () => {
  const id='12345678-1234-1234-1234-123456789abc';
  globalThis.fetch=async()=>json({hidden:true,percent:99,theyHave:[1]});
  assert.deepEqual(await api.compatibility(id),{hidden:true});
  globalThis.fetch=async()=>json({hidden:false,percent:70,shared:5,lovedBoth:[1],theyHave:[2],iHave:[]});
  assert.equal((await api.compatibility(id)).percent,70);
  globalThis.fetch=async()=>json({hidden:false,percent:101,shared:5,lovedBoth:[],theyHave:[],iHave:[]});
  await assert.rejects(api.compatibility(id),{code:'invalid_response'});
  globalThis.fetch=async()=>json({items:[{id:1,title:'Public',public:true},{id:2,title:'Private',public:false}]});
  assert.deepEqual((await api.userLists(id)).map(x=>x.id),[1]);
  await assert.rejects(api.userLists('../me'),{code:'invalid_id'});
});
test('profile comments check owner and bounded pagination', async () => {
  const id='12345678-1234-1234-1234-123456789abc';
  globalThis.fetch=async(url)=>{
    assert.match(String(url),/offset=30$/);
    return json({items:[{id:1,userId:id,body:'Review',gameId:1}]});
  };
  assert.equal((await api.userComments(id,30))[0].body,'Review');
  await assert.rejects(api.userComments(id,2001),{code:'invalid_offset'});
  globalThis.fetch=async()=>json({items:[{id:1,userId:'other',body:'wrong'}]});
  await assert.rejects(api.userComments(id),{code:'invalid_response'});
});
