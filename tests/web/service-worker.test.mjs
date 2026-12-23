import test from 'node:test';
import assert from 'node:assert/strict';
import { readFile } from 'node:fs/promises';
import { runInNewContext } from 'node:vm';

const source = await readFile(new URL('../../docs/app/sw.js', import.meta.url), 'utf8');
const origin = 'https://example.test';
const base = origin + '/archive/app/';
function fixture(network = async () => { throw new Error('offline'); }, faults = {}) {
  const listeners = new Map();
  const deleted = [];
  let added = [];
  const stored = [];
  const files = new Map([
    [base, 'PWA'],
    [base + 'index.html', 'PWA'],
    [base + 'tg.html', 'Telegram'],
    [base + 'max.html', 'MAX'],
    [base + 'js/app.js', 'JS'],
  ]);
  const cache = {
    async addAll(paths) { added = paths; },
    async match(request, opts = {}) {
      if (faults.match) throw new Error('Cache read failed');
      const url = new URL(typeof request === 'string' ? request : request.url, base);
      if (opts.ignoreSearch) url.search = '';
      return files.has(url.href) ? new Response(files.get(url.href)) : undefined;
    },
    async put(key) {
      if (faults.put) throw new Error('Quota exceeded');
      stored.push(key);
    },
  };
  runInNewContext(source, {
    URL, Response, fetch: network,
    self: {
      location: { origin },
      registration: { scope: base },
      clients: { async claim() {} },
      async skipWaiting() {},
      addEventListener(name, listener) { listeners.set(name, listener); },
    },
    caches: {
      async open() {
        if (faults.open) throw new Error('Cache Storage unavailable');
        return cache;
      },
      async keys() { return ['svaga-shell-v30', 'svaga-archive-shell-v29', 'svaga-archive-shell-v31', 'svaga-archive-shell-v32', 'svaga-archive-shell-v33', 'svaga-archive-shell-v34', 'svaga-archive-shell-v35', 'svaga-archive-shell-v36', 'svaga-archive-shell-v37', 'svaga-archive-shell-v38', 'svaga-archive-shell-v39', 'svaga-archive-shell-v40', 'svaga-archive-shell-v41', 'svaga-archive-shell-v42', 'svaga-archive-shell-v43', 'svaga-archive-shell-v44', 'svaga-images-v1', 'svaga-life-shell']; },
      async delete(key) { deleted.push(key); },
    },
  });
  function event(name) {
    return new Promise((resolve) => listeners.get(name)({ waitUntil: resolve }));
  }
  async function fetch(url, mode) {
    const req = { url: new URL(url, base).href, method: 'GET', mode };
    let intercepted;
    listeners.get('fetch')({ request: req, respondWith: result => { intercepted = result; } });
    if (intercepted) return intercepted;
    try { return await network(req); } catch { return Response.error(); }
  }
  return { event, fetch, deleted, stored, added: () => added };
}

test('shell upgrade keeps MAX, Telegram and other apps\' caches separate', async () => {
  const worker = fixture();
  await worker.event('install');
  assert.ok(worker.added().includes('max.html'));
  assert.ok(worker.added().includes('tg.html'));
  assert.ok(worker.added().includes('js/account-security.js'));
  assert.ok(worker.added().includes('js/moderation.js'));
  assert.ok(worker.added().includes('js/discovery.js'));
  assert.ok(worker.added().includes('js/list-editor.js'));
  assert.ok(worker.added().includes('js/profile-extras.js'));
  await worker.event('activate');
  assert.deepEqual(worker.deleted.sort(), ['svaga-archive-shell-v29', 'svaga-archive-shell-v31', 'svaga-archive-shell-v32', 'svaga-archive-shell-v33', 'svaga-archive-shell-v34', 'svaga-archive-shell-v35', 'svaga-archive-shell-v36', 'svaga-archive-shell-v37', 'svaga-archive-shell-v38', 'svaga-archive-shell-v39', 'svaga-archive-shell-v40', 'svaga-archive-shell-v41', 'svaga-archive-shell-v42', 'svaga-archive-shell-v43', 'svaga-shell-v30']);
});

test('offline Mini App navigation with query parameters keeps the correct shell', async () => {
  const worker = fixture();
  assert.equal(await (await worker.fetch('tg.html?r=/game/12', 'navigate')).text(), 'Telegram');
  assert.equal(await (await worker.fetch('max.html?r=/game/12', 'navigate')).text(), 'MAX');
  assert.equal(await (await worker.fetch('js/app.js', 'cors')).text(), 'JS');
  assert.equal((await worker.fetch('js/uncached.js', 'cors')).type, 'error');
});

test('a temporary server failure still permits cached navigation', async () => {
  const worker = fixture(async () => new Response('Unavailable', { status: 503 }));
  assert.equal(await (await worker.fetch('max.html', 'navigate')).text(), 'MAX');
  const unavailable = await worker.fetch('js/uncached.js', 'cors');
  assert.equal(unavailable.status, 503);
});

test('does not cache another app or launch parameters', async () => {
  const worker = fixture(async () => new Response('network'));
  await worker.fetch('/other/index.html', 'navigate');
  await worker.fetch('tg.html?tgWebAppData=example', 'navigate');
  assert.deepEqual(worker.stored, []);
  await worker.fetch('js/app.js', 'cors');
  assert.deepEqual(worker.stored, [base + 'js/app.js']);
});

test('IGDB images still load if Cache Storage open, read or write fails', async () => {
  for (const failure of ['open', 'match', 'put']) {
    let requests = 0;
    const worker = fixture(async () => {
      requests++;
      return new Response('cover');
    }, { [failure]: true });
    const response = await worker.fetch('https://images.igdb.com/igdb/image/upload/t_cover_big/example.jpg', 'no-cors');
    assert.equal(await response.text(), 'cover', failure);
    assert.equal(requests, 1, failure);
  }
});

test('static shell cache write failure preserves a successful network response', async () => {
  const worker = fixture(async () => new Response('fresh script'), { put: true });
  assert.equal(await (await worker.fetch('js/app.js', 'cors')).text(), 'fresh script');
});

test('static shell read failure preserves a server error or a network error', async () => {
  const unavailable = fixture(async () => new Response('Unavailable', { status: 503 }), { match: true });
  assert.equal((await unavailable.fetch('./', 'navigate')).status, 503);
  const offline = fixture(undefined, { match: true });
  assert.equal((await offline.fetch('max.html', 'navigate')).type, 'error');
});
