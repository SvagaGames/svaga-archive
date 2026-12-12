import test from 'node:test';
import assert from 'node:assert/strict';
import { createOfflineRepository } from '../../docs/app/js/offline.js';

function makeMemoryAdapter() {
  const data = new Map();
  const clone = (value) => value == null ? null : JSON.parse(JSON.stringify(value));
  return {
    data,
    async read(key) { return clone(data.get(key)); },
    async write(key, value) { data.set(key, clone(value)); },
  };
}

test('offline repository stores snapshots separately by account', async () => {
  const adapter = makeMemoryAdapter();
  const repo = createOfflineRepository(adapter);
  await repo.saveSnapshot('user-a', {
    library: [{ gameId: 1, status: 'completed' }],
    games: [{ id: 1, name: 'Game A' }],
    playtime: [[1, 3600]],
  });
  await repo.saveSnapshot('user-b', {
    library: [{ gameId: 2, status: 'playing' }],
    games: [{ id: 2, name: 'Game B' }],
    playtime: [[2, 1200]],
  });

  assert.equal((await repo.load('user-a')).library[0].gameId, 1);
  assert.equal((await repo.load('user-b')).library[0].gameId, 2);
  assert.equal((await repo.load('user-a')).playtime[0][1], 3600);
});

test('queued partial edits merge and survive a snapshot refresh', async () => {
  const repo = createOfflineRepository(makeMemoryAdapter());
  await repo.enqueueLibraryEdit('user-a', 42, { note: 'Offline note' }, 100);
  await repo.enqueueLibraryEdit('user-a', 42, { rating: 9 }, 200);
  await repo.saveSnapshot('user-a', {
    library: [{ gameId: 42, status: 'completed', rating: 10 }],
    games: [{ id: 42, name: 'Game' }],
    playtime: [],
  });

  const pending = await repo.pendingLibrary('user-a');
  assert.equal(pending.length, 1);
  assert.deepEqual(pending[0].fields, { note: 'Offline note', rating: 9 });
  assert.equal(pending[0].updatedAt, 200);

  await repo.acknowledgeLibrary('user-a', 42, 100);
  assert.equal((await repo.pendingLibrary('user-a')).length, 1);
  await repo.acknowledgeLibrary('user-a', 42, 200);
  assert.equal((await repo.pendingLibrary('user-a')).length, 0);
});

test('delete supersedes pending edits and a later edit supersedes delete', async () => {
  const repo = createOfflineRepository(makeMemoryAdapter());
  await repo.enqueueLibraryEdit('user-a', 9, { status: 'playing' }, 10);
  await repo.enqueueLibraryRemove('user-a', 9, 20);
  let pending = await repo.pendingLibrary('user-a');
  assert.equal(pending.length, 1);
  assert.equal(pending[0].deleted, true);

  await repo.enqueueLibraryEdit('user-a', 9, { status: 'backlog' }, 30);
  pending = await repo.pendingLibrary('user-a');
  assert.equal(pending.length, 1);
  assert.equal(pending[0].deleted, false);
  assert.deepEqual(pending[0].fields, { status: 'backlog' });
});

test('playtime queue keeps the last value and only acknowledges the matching value', async () => {
  const repo = createOfflineRepository(makeMemoryAdapter());
  await repo.enqueueHours('user-a', 4, 2.5);
  await repo.enqueueHours('user-a', 4, 3.25);
  assert.equal((await repo.pendingHours('user-a'))['4'], 3.25);

  await repo.acknowledgeHours('user-a', 4, 2.5);
  assert.equal((await repo.pendingHours('user-a'))['4'], 3.25);

  await repo.acknowledgeHours('user-a', 4, 3.25);
  assert.equal(Object.keys(await repo.pendingHours('user-a')).length, 0);
});

test('invalid playtime values are rejected before persistence', async () => {
  const repo = createOfflineRepository(makeMemoryAdapter());
  await assert.rejects(repo.enqueueHours('user-a', 1, -1));
  await assert.rejects(repo.enqueueHours('user-a', 1, Number.NaN));
});
