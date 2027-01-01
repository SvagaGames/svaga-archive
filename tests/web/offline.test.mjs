import test from 'node:test';
import assert from 'node:assert/strict';
import { createOfflineRepository, applyLibraryMutations, offlineRepository } from '../../docs/app/js/offline.js';

function memoryRepository(rows = new Map(), faults = {}) {
  const adapter = {
    async read(userId) {
      return structuredClone(rows.get(userId) || { userId, snapshot: null, pending: [] });
    },
    async mutate(userId, change) {
      const next = change(structuredClone(rows.get(userId) || { userId, snapshot: null, pending: [] }));
      if (faults.failWrite) throw new Error('interrupted transaction');
      rows.set(userId, structuredClone(next));
      return next;
    },
  };
  return createOfflineRepository(adapter);
}

test('snapshot and pending edits survive repository recreation', async () => {
  const rows = new Map();
  const repo = memoryRepository(rows);
  await repo.saveSnapshot('user-a', {
    library: [{ gameId: 1, status: 'playing', rating: null, note: null, favorite: false }],
    games: [{ id: 1, name: 'Cached game' }],
    playtime: [[1, 3600]],
  });
  await repo.enqueue('user-a', { kind: 'library', gameId: 1, fields: { rating: 9 }, at: 10 });

  const restored = await memoryRepository(rows).load('user-a');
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


test('restart after acknowledged writes and before refresh restores the checkpoint', async () => {
  const rows = new Map();
  const repo = memoryRepository(rows);
  await repo.saveSnapshot('a', {
    library: [{ gameId: 1, status: 'playing' }, { gameId: 2, status: 'playing' }],
    games: [{ id: 1, name: 'Game' }],
    playtime: [[1, 3600], [2, 7200]],
  });
  await repo.enqueue('a', { kind: 'library', gameId: 1, fields: { status: 'completed', rating: 9 } });
  await repo.enqueue('a', { kind: 'hours', gameId: 1, hours: 3 });
  await repo.enqueue('a', { kind: 'hours', gameId: 2, hours: 0 });
  await repo.enqueue('a', { kind: 'remove', gameId: 2 });
  const api = { async updateLibrary() {}, async setHours() {}, async removeFromLibrary() {} };
  assert.equal((await repo.flush('a', api)).pending.length, 0);
  // New instance, no API refresh and no in-memory UI state.
  const restored = await memoryRepository(rows).load('a');
  assert.equal(restored.snapshot.library.length, 1);
  assert.equal(restored.snapshot.library[0].status, 'completed');
  assert.equal(restored.snapshot.library[0].rating, 9);
  assert.deepEqual(restored.snapshot.playtime, [[1, 10800]]);
  assert.equal(restored.snapshot.games[0].name, 'Game');
});

test('failed checkpoint transaction retains the entire pending write for restart', async () => {
  const rows = new Map(), faults = {};
  const repo = memoryRepository(rows, faults);
  await repo.saveSnapshot('a', { library: [{ gameId: 1, status: 'playing' }], games: [], playtime: [] });
  await repo.enqueue('a', { kind: 'library', gameId: 1, fields: { status: 'completed' } });
  let serverStatus = 'playing';
  const api = { async updateLibrary(id, fields) { serverStatus = fields.status; } };
  faults.failWrite = true;
  const failed = await repo.flush('a', api);
  assert.equal(serverStatus, 'completed');
  assert.match(failed.error.message, /interrupted transaction/);
  const restarted = memoryRepository(rows);
  const saved = await restarted.load('a');
  assert.equal(saved.snapshot.library[0].status, 'playing');
  assert.equal(saved.pending.length, 1);
  assert.equal(applyLibraryMutations(new Map([[1, saved.snapshot.library[0]]]), saved.pending).get(1).status, 'completed');
  assert.equal((await restarted.flush('a', api)).pending.length, 0);
  assert.equal((await restarted.load('a')).snapshot.library[0].status, 'completed');
});

test('partial replay persists accepted edits while retaining the rejected tail', async () => {
  const rows = new Map();
  const repo = memoryRepository(rows);
  await repo.enqueue('a', { kind: 'hours', gameId: 1, hours: 4 });
  await repo.enqueue('a', { kind: 'library', gameId: 2, fields: { status: 'playing' } });
  await repo.flush('a', {
    async setHours() {},
    async updateLibrary() { throw new Error('offline'); },
  });
  const restored = await memoryRepository(rows).load('a');
  assert.deepEqual(restored.snapshot.playtime, [[1, 14400]]);
  assert.equal(restored.pending.length, 1);
  assert.equal(restored.pending[0].gameId, 2);
});

test('late acknowledgement never removes a replacement or recreates cleared data', async () => {
  const repo = memoryRepository();
  const first = await repo.enqueue('a', { kind: 'hours', gameId: 1, hours: 1 });
  const second = await repo.enqueue('a', { kind: 'hours', gameId: 1, hours: 2 });
  await repo.acknowledge('a', first.id);
  assert.equal((await repo.pending('a'))[0].id, second.id);
  await repo.clear('a');
  await repo.acknowledge('a', second.id);
  assert.equal((await repo.load('a')).snapshot, null);
  assert.equal((await repo.pending('a')).length, 0);
});

test('corrupted localStorage record is preserved rather than silently overwritten', async () => {
  const original = Object.getOwnPropertyDescriptor(globalThis, 'localStorage');
  const rows = new Map([['svaga.offline.v1.a', '{interrupted']]);
  Object.defineProperty(globalThis, 'localStorage', { configurable: true, value: {
    getItem(key) { return rows.get(key) ?? null; },
    setItem(key, value) { rows.set(key, value); },
    removeItem(key) { rows.delete(key); },
  } });
  try {
    await assert.rejects(offlineRepository.enqueue('a', { kind: 'hours', gameId: 1, hours: 3 }));
    assert.equal(rows.get('svaga.offline.v1.a'), '{interrupted');
    await offlineRepository.enqueue('b', { kind: 'hours', gameId: 2, hours: 4 });
    assert.equal((await offlineRepository.pending('b')).length, 1);
  } finally {
    if (original) Object.defineProperty(globalThis, 'localStorage', original);
    else delete globalThis.localStorage;
  }
});


test('confirmed checkpoint commits matching revisions and refuses stale unprotected view', async () => {
  const repo = memoryRepository();
  const a = 'a'.repeat(32), b = 'b'.repeat(32);
  await repo.saveSnapshot('a', { library: [{ gameId: 1, status: 'playing', rating: 8, revision: b }], games: [], playtime: [] }, [[1,b]]);
  await assert.rejects(repo.enqueue('a', { kind: 'library', gameId: 1, fields: { rating: 9 } }, null), { code: 'offline_revision_refresh_required' });
  await repo.enqueue('a', { kind: 'library', gameId: 1, fields: { rating: 9 } }, a);
  assert.equal((await repo.pending('a'))[0].baseRevision, a);
});

test('confirmed PUT stores server fields with its new revision before the next GET', async () => {
  const rows = new Map(), repo = memoryRepository(rows);
  const a = 'a'.repeat(32), b = 'b'.repeat(32);
  await repo.saveSnapshot('a', { library: [{ gameId: 1, status: 'playing', rating: 3, note: 'old' }], games: [], playtime: [] }, [[1,a]]);
  await repo.enqueue('a', { kind: 'library', gameId: 1, fields: { rating: 9 } }, a);
  const result = await repo.flush('a', { async updateLibrary() {
    return { gameId: 1, status: 'playing', rating: 9, note: 'confirmed remote note', favorite: false, revision: b };
  } }, true);
  assert.equal(result.pending.length, 0);
  const restored = await memoryRepository(rows).load('a');
  assert.equal(restored.snapshot.library[0].note, 'confirmed remote note');
  assert.deepEqual(restored.revisions, [[1,b]]);
});


test('completion platforms retain canonical array and clear when leaving completed status', async () => {
  const row={gameId:1,status:'completed',completedOn:'PC, NES',completedOnList:['PC','NES']};
  const base=new Map([[1,row]]);
  const edit=(fields,at=1)=>({kind:'library',gameId:1,fields,at});
  assert.deepEqual(applyLibraryMutations(base,[edit({completedOn:['SNES']})]).get(1).completedOnList,['SNES']);
  assert.deepEqual(applyLibraryMutations(base,[edit({status:'playing',completedOn:['NES']})]).get(1).completedOnList,[]);
  const repo=memoryRepository();
  await repo.enqueue('a',edit({status:'completed',completedOn:['NES']}));
  await repo.enqueue('a',edit({status:'playing'},2));
  await repo.enqueue('a',edit({status:'completed'},3));
  assert.deepEqual((await repo.pending('a'))[0].fields.completedOn,[]);
});

test('planned replays preserve completed platforms and survive an offline checkpoint', async () => {
  const rows=new Map(), repo=memoryRepository(rows);
  const item={gameId:1,status:'completed',rating:8,completedOnList:['PC'],plannedOn:[]};
  await repo.saveSnapshot('a',{library:[item],games:[],playtime:[]});
  await repo.enqueue('a',{kind:'library',gameId:1,fields:{plannedOn:['PS3','PC']}});
  const optimistic=applyLibraryMutations(new Map([[1,item]]),await repo.pending('a')).get(1);
  assert.equal(optimistic.status,'completed');
  assert.deepEqual(optimistic.completedOnList,['PC']);
  assert.deepEqual(optimistic.plannedOn,['PS3','PC']);
  await repo.flush('a',{async updateLibrary(id,fields){return {...item,plannedOn:fields.plannedOn};}});
  assert.deepEqual((await memoryRepository(rows).load('a')).snapshot.library[0].plannedOn,['PS3','PC']);
  await repo.enqueue('a',{kind:'library',gameId:1,fields:{plannedOn:['PS3']}});
  await repo.enqueue('a',{kind:'library',gameId:1,fields:{status:'playing'}});
  await repo.enqueue('a',{kind:'library',gameId:1,fields:{status:'completed'}});
  const pending=await repo.pending('a');
  assert.deepEqual(pending[0].fields.plannedOn,[]);
  assert.deepEqual(applyLibraryMutations(new Map([[1,optimistic]]),pending).get(1).plannedOn,[]);
});
