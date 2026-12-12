import test from 'node:test';
import assert from 'node:assert/strict';
import { createOfflineRepository, applyLibraryMutations } from '../../docs/app/js/offline.js';

function memoryRepository() {
  const rows = new Map();
  const adapter = {
    async read(userId) {
      return structuredClone(rows.get(userId) || { userId, snapshot: null, pending: [] });
    },
    async mutate(userId, change) {
      const next = change(structuredClone(rows.get(userId) || { userId, snapshot: null, pending: [] }));
      rows.set(userId, structuredClone(next));
      return next;
    },
  };
  return createOfflineRepository(adapter);
}

test('snapshot and pending edits survive repository recreation', async () => {
  const repo = memoryRepository();
  await repo.saveSnapshot('user-a', {
    library: [{ gameId: 1, status: 'playing', rating: null, note: null, favorite: false }],
    games: [{ id: 1, name: 'Cached game' }],
    playtime: [[1, 3600]],
  });
  await repo.enqueue('user-a', { kind: 'library', gameId: 1, fields: { rating: 9 }, at: 10 });

  const restored = await repo.load('user-a');
  assert.equal(restored.snapshot.games[0].name, 'Cached game');
  assert.deepEqual(restored.snapshot.playtime, [[1, 3600]]);
  assert.equal(restored.pending.length, 1);
});

test('successive edits to a game are compacted without losing changed fields', async () => {
  const repo = memoryRepository();
  await repo.enqueue('user-a', { kind: 'library', gameId: 5, fields: { status: 'playing' }, at: 10 });
  await repo.enqueue('user-a', { kind: 'library', gameId: 5, fields: { note: 'later' }, at: 20 });
  const pending = await repo.pending('user-a');
  assert.equal(pending.length, 1);
  assert.deepEqual(pending[0].fields, { status: 'playing', note: 'later' });
  assert.equal(pending[0].at, 20);
});

test('remove supersedes pending library edits but preserves playtime changes', async () => {
  const repo = memoryRepository();
  await repo.enqueue('user-a', { kind: 'hours', gameId: 5, hours: 4, at: 5 });
  await repo.enqueue('user-a', { kind: 'library', gameId: 5, fields: { status: 'completed' }, at: 10 });
  await repo.enqueue('user-a', { kind: 'remove', gameId: 5, at: 15 });
  assert.deepEqual((await repo.pending('user-a')).map((x) => x.kind), ['hours', 'remove']);
});

test('pending mutations are replayed in time order over the server snapshot', () => {
  const base = new Map([[1, { gameId: 1, status: 'backlog', rating: null, note: null, favorite: false }]]);
  const result = applyLibraryMutations(base, [
    { kind: 'library', gameId: 1, fields: { status: 'playing' }, at: 20 },
    { kind: 'remove', gameId: 1, at: 30 },
    { kind: 'library', gameId: 1, fields: { status: 'completed' }, at: 40 },
  ]);
  assert.equal(result.get(1).status, 'completed');
});

test('flush retains pending mutations after a network failure and acknowledges after success', async () => {
  const repo = memoryRepository();
  await repo.enqueue('user-a', { kind: 'library', gameId: 3, fields: { status: 'completed' }, at: 10 });
  const networkApi = {
    async updateLibrary() { const e = new Error('offline'); e.code = 'network'; e.http = 0; throw e; },
    async removeFromLibrary() {},
    async setHours() {},
  };
  let result = await repo.flush('user-a', networkApi);
  assert.equal(result.pending.length, 1);

  const calls = [];
  const onlineApi = {
    async updateLibrary(id, fields) { calls.push([id, fields.status]); },
    async removeFromLibrary() {},
    async setHours() {},
  };
  result = await repo.flush('user-a', onlineApi);
  assert.equal(result.pending.length, 0);
  assert.deepEqual(calls, [[3, 'completed']]);
});

test('offline data is isolated by account id', async () => {
  const repo = memoryRepository();
  await repo.saveSnapshot('one', { library: [{ gameId: 11 }], games: [], playtime: [] });
  assert.equal((await repo.load('one')).snapshot.library.length, 1);
  assert.equal((await repo.load('two')).snapshot, null);
});


test('flush stops at the first rejected mutation to preserve per-account ordering', async () => {
  const repo = memoryRepository();
  await repo.enqueue('user-a', { kind: 'library', gameId: 3, fields: { status: 'invalid' }, at: 10 });
  await repo.enqueue('user-a', { kind: 'library', gameId: 4, fields: { status: 'playing' }, at: 20 });
  const calls = [];
  const api = {
    async updateLibrary(id) {
      calls.push(id);
      if (id === 3) { const error = new Error('validation rejected'); error.http = 422; throw error; }
    },
    async removeFromLibrary() {},
    async setHours() {},
  };
  const result = await repo.flush('user-a', api);
  assert.deepEqual(calls, [3]);
  assert.equal(result.pending.length, 2);
});
