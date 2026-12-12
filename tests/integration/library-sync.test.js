import test from 'node:test';
import assert from 'node:assert/strict';
import { createOfflineRepository } from '../../docs/app/js/offline.js';
import { applyLibraryEdit, applyPendingLibraryChanges } from '../../docs/app/js/library-state.js';

function memoryAdapter() {
  const data = new Map();
  const clone = (v) => v == null ? null : JSON.parse(JSON.stringify(v));
  return {
    async read(key) { return clone(data.get(key)); },
    async write(key, value) { data.set(key, clone(value)); },
  };
}

test('offline edit is retained after network failure and is applied before the next pull', async () => {
  const repo = createOfflineRepository(memoryAdapter());
  const initial = [{
    gameId: 77, status: 'playing', rating: 7, note: null, favorite: false,
    completedOn: [], updatedAt: '2026-12-01T00:00:00Z',
  }];
  await repo.saveSnapshot('user', { library: initial, games: [{ id: 77, name: 'Offline game' }], playtime: [[77, 1800]] });
  await repo.enqueueLibraryEdit('user', 77, { rating: 9, note: 'Saved on the train' }, 1000);
  await repo.enqueueHours('user', 77, 4);

  let networkAvailable = false;
  const serverRequests = [];
  const fakeApi = {
    async updateLibrary(id, fields) {
      if (!networkAvailable) throw new Error('network');
      serverRequests.push({ type: 'update', id, fields });
    },
    async setHours(id, hours) {
      if (!networkAvailable) throw new Error('network');
      serverRequests.push({ type: 'hours', id, hours });
    },
  };

  for (const change of await repo.pendingLibrary('user')) {
    await assert.rejects(fakeApi.updateLibrary(change.gameId, change.fields));
  }
  assert.equal((await repo.pendingLibrary('user')).length, 1);
  assert.equal((await repo.pendingHours('user'))['77'], 4);

  networkAvailable = true;
  for (const change of await repo.pendingLibrary('user')) {
    await fakeApi.updateLibrary(change.gameId, change.fields);
    await repo.acknowledgeLibrary('user', change.gameId, change.updatedAt);
  }
  for (const [id, hours] of Object.entries(await repo.pendingHours('user'))) {
    await fakeApi.setHours(Number(id), hours);
    await repo.acknowledgeHours('user', Number(id), hours);
  }

  const pulledFromServer = applyLibraryEdit(initial[0], 77, { rating: 9, note: 'Saved on the train' });
  const visibleAfterSync = applyPendingLibraryChanges([pulledFromServer], await repo.pendingLibrary('user'));
  assert.equal(visibleAfterSync[0].rating, 9);
  assert.equal(visibleAfterSync[0].note, 'Saved on the train');
  assert.deepEqual(serverRequests.map((x) => x.type), ['update', 'hours']);
  assert.equal((await repo.pendingLibrary('user')).length, 0);
  assert.equal(Object.keys(await repo.pendingHours('user')).length, 0);
});
