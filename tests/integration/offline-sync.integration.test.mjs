import test from 'node:test';
import assert from 'node:assert/strict';
import { createServer } from 'node:http';
import { createOfflineRepository } from '../../docs/app/js/offline.js';

test('queued library and playtime changes reach the REST API and clear after success', async (t) => {
  const library = new Map();
  const hours = new Map();
  const server = createServer(async (req, res) => {
    const chunks = [];
    for await (const chunk of req) chunks.push(chunk);
    const body = chunks.length ? JSON.parse(Buffer.concat(chunks).toString('utf8')) : {};
    const path = req.url || '';
    const match = path.match(/^\/v1\/library\/(\d+)$/);
    if (req.method === 'PUT' && match) {
      const id = Number(match[1]);
      library.set(id, { gameId: id, ...body });
      res.writeHead(200, { 'content-type': 'application/json' });
      res.end(JSON.stringify(library.get(id)));
      return;
    }
    if (req.method === 'DELETE' && match) {
      library.delete(Number(match[1]));
      res.writeHead(204); res.end(); return;
    }
    const hourMatch = path.match(/^\/v1\/me\/playtime\/(\d+)\/total$/);
    if (req.method === 'PUT' && hourMatch) {
      const id = Number(hourMatch[1]);
      hours.set(id, Number(body.hours));
      res.writeHead(200, { 'content-type': 'application/json' });
      res.end(JSON.stringify({ seconds: Math.round(Number(body.hours) * 3600) }));
      return;
    }
    res.writeHead(404); res.end('{}');
  });
  await new Promise((resolve) => server.listen(0, '127.0.0.1', resolve));
  t.after(() => server.close());
  const base = 'http://127.0.0.1:' + server.address().port;

  const rows = new Map();
  const repo = createOfflineRepository({
    async read(userId) { return structuredClone(rows.get(userId) || { userId, snapshot: null, pending: [] }); },
    async mutate(userId, change) {
      const next = change(structuredClone(rows.get(userId) || { userId, snapshot: null, pending: [] }));
      rows.set(userId, structuredClone(next));
      return next;
    },
  });

  await repo.enqueue('account', { kind: 'library', gameId: 100, fields: { status: 'completed', rating: 10 }, at: 1 });
  await repo.enqueue('account', { kind: 'hours', gameId: 100, hours: 2.25, at: 2 });
  await repo.enqueue('account', { kind: 'library', gameId: 200, fields: { status: 'playing' }, at: 3 });
  const api = {
    async updateLibrary(id, fields) {
      const response = await fetch(base + '/v1/library/' + id, {
        method: 'PUT', headers: { 'content-type': 'application/json' }, body: JSON.stringify(fields),
      });
      if (!response.ok) throw new Error('PUT library failed');
      return response.json();
    },
    async removeFromLibrary(id) {
      const response = await fetch(base + '/v1/library/' + id, { method: 'DELETE' });
      if (!response.ok) throw new Error('DELETE library failed');
    },
    async setHours(id, value) {
      const response = await fetch(base + '/v1/me/playtime/' + id + '/total', {
        method: 'PUT', headers: { 'content-type': 'application/json' }, body: JSON.stringify({ hours: value }),
      });
      if (!response.ok) throw new Error('PUT playtime failed');
      return response.json();
    },
  };
  const result = await repo.flush('account', api);
  assert.equal(result.pending.length, 0);
  assert.equal(library.get(100).status, 'completed');
  assert.equal(library.get(100).rating, 10);
  assert.equal(library.get(200).status, 'playing');
  assert.equal(hours.get(100), 2.25);
});
