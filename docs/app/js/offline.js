const DB_NAME = 'svaga-archive-offline';
const DB_VERSION = 1;
const STORE = 'users';
const copy = (value) => value == null ? value : JSON.parse(JSON.stringify(value));
const emptyRecord = (userId) => ({ userId, snapshot: null, pending: [] });
function openDatabase() {
  if (!globalThis.indexedDB) return Promise.reject(new Error('indexeddb_unavailable'));
  return new Promise((resolve, reject) => {
    const request = indexedDB.open(DB_NAME, DB_VERSION);
    request.onupgradeneeded = () => {
      const db = request.result;
      if (!db.objectStoreNames.contains(STORE)) db.createObjectStore(STORE, { keyPath: 'userId' });
    };
    request.onsuccess = () => resolve(request.result);
    request.onerror = () => reject(request.error || new Error('indexeddb_open_failed'));
    request.onblocked = () => reject(new Error('indexeddb_blocked'));
  });
}
function localKey(userId) { return 'svaga.offline.v1.' + encodeURIComponent(userId); }
function localRead(userId) {
  // A failed read is not an empty account: never overwrite a potentially
  // recoverable queue with a new record after a storage/JSON error.
  if (!globalThis.localStorage) throw new Error('offline_storage_unavailable');
  const raw = globalThis.localStorage.getItem(localKey(userId));
  if (raw === null) return emptyRecord(userId);
  const record = JSON.parse(raw);
  if (!record || record.userId !== userId || !Array.isArray(record.pending))
    throw new Error('offline_record_invalid');
  return record;
}
function localMutate(userId, change) {
  const next = change(localRead(userId));
  if (!globalThis.localStorage) throw new Error('offline_storage_unavailable');
  globalThis.localStorage.setItem(localKey(userId), JSON.stringify(next));
  return next;
}
async function idbRead(userId) {
  const db = await openDatabase();
  try {
    return await new Promise((resolve, reject) => {
      const tx = db.transaction(STORE, 'readonly'), req = tx.objectStore(STORE).get(userId);
      req.onsuccess = () => resolve(req.result || emptyRecord(userId));
      req.onerror = () => reject(req.error || new Error('indexeddb_read_failed'));
      tx.onerror = () => reject(tx.error || new Error('indexeddb_transaction_failed'));
    });
  } finally { db.close(); }
}
async function idbMutate(userId, change) {
  const db = await openDatabase();
  try {
    return await new Promise((resolve, reject) => {
      const tx = db.transaction(STORE, 'readwrite'), bucket = tx.objectStore(STORE), req = bucket.get(userId);
      let result = emptyRecord(userId);
      req.onsuccess = () => { result = change(copy(req.result || emptyRecord(userId))); bucket.put(result); };
      req.onerror = () => reject(req.error || new Error('indexeddb_read_failed'));
      tx.oncomplete = () => resolve(result);
      tx.onerror = () => reject(tx.error || new Error('indexeddb_transaction_failed'));
      tx.onabort = () => reject(tx.error || new Error('indexeddb_transaction_aborted'));
    });
  } finally { db.close(); }
}
function browserAdapter() {
  let fallback = false;
  return {
    async clear(userId) {
      // Clear both storage locations for this account only.
      try { if (globalThis.indexedDB) await idbMutate(userId, () => emptyRecord(userId)); }
      finally { globalThis.localStorage?.removeItem(localKey(userId)); }
    },
    async read(userId) {
      if (globalThis.indexedDB && !fallback) return copy(await idbRead(userId));
      return copy(localRead(userId));
    },
    async mutate(userId, change) {
      if (globalThis.indexedDB && !fallback) return copy(await idbMutate(userId, (r) => change(copy(r))));
      return copy(localMutate(userId, (r) => change(copy(r))));
    },
  };
}
const makeId = () => globalThis.crypto?.randomUUID?.() || (Date.now().toString(36) + '-' + Math.random().toString(36).slice(2));
export function applyLibraryMutations(library, mutations) {
  const next = new Map(library);
  for (const m of [...mutations].sort((a, b) => a.at - b.at)) {
    if (m.kind === 'remove') { next.delete(m.gameId); continue; }
    if (m.kind !== 'library') continue;
    const current = next.get(m.gameId) || { gameId: m.gameId, status: null, rating: null, note: null, favorite: false, updatedAt: '' };
    const fields = m.fields || {};
    const item = { ...current, ...fields, gameId: m.gameId, updatedAt: new Date(m.at).toISOString() };
    if (fields.status !== undefined && fields.status !== 'completed') item.completedOn = [];
    if (fields.completedOn !== undefined) item.completedOn = fields.completedOn;
    if (!item.status && item.rating == null && !item.note && !item.favorite) next.delete(m.gameId);
    else next.set(m.gameId, item);
  }
  return next;
}
export function createOfflineRepository(adapter) {
  async function load(userId) { return userId ? copy(await adapter.read(userId)) : emptyRecord(''); }
  async function saveSnapshot(userId, snapshot) {
    if (userId) await adapter.mutate(userId, (r) => ({ ...r, userId, snapshot: copy(snapshot) }));
  }
  async function enqueue(userId, input) {
    if (!userId) throw new Error('offline_user_required');
    const m = { ...copy(input), id: makeId(), at: input.at || Date.now() };
    await adapter.mutate(userId, (r) => {
      const pending = [...(r.pending || [])];
      if (m.kind === 'library') {
        let last = -1;
        for (let i = 0; i < pending.length; i++) if (pending[i].gameId === m.gameId) last = i;
        if (last >= 0 && pending[last].kind === 'library') pending[last] = { ...pending[last], fields: { ...pending[last].fields, ...m.fields }, at: m.at, id: m.id };
        else pending.push(m);
      } else if (m.kind === 'remove') {
        return { ...r, userId, pending: [...pending.filter((x) => x.gameId !== m.gameId || x.kind === 'hours'), m] };
      } else if (m.kind === 'hours') {
        return { ...r, userId, pending: [...pending.filter((x) => !(x.gameId === m.gameId && x.kind === 'hours')), m] };
      } else pending.push(m);
      return { ...r, userId, pending };
    });
    return m;
  }
  async function pending(userId) { return userId ? ((await load(userId)).pending || []) : []; }
  async function acknowledge(userId, id) {
    if (!userId) return;
    // Checkpoint the acknowledged value and remove its queue entry in ONE
    // transaction. A crash before the next GET must not resurrect old data.
    await adapter.mutate(userId, (r) => {
      const pending = r.pending || [];
      const mutation = pending.find((x) => x.id === id);
      // A newer edit may have replaced this id, or the account was cleared.
      // Never acknowledge the replacement or recreate a cleared record.
      if (!mutation) return r;
      const snapshot = r.snapshot || { library: [], games: [], playtime: [] };
      const library = new Map((snapshot.library || []).map((item) => [item.gameId, item]));
      const playtime = new Map(snapshot.playtime || []);
      if (mutation.kind === 'hours') {
        if (mutation.hours > 0) playtime.set(mutation.gameId, Math.round(mutation.hours * 3600));
        else playtime.delete(mutation.gameId);
      }
      return {
        ...r, userId,
        snapshot: {
          ...snapshot,
          library: [...applyLibraryMutations(library, [mutation]).values()],
          playtime: [...playtime.entries()],
        },
        pending: pending.filter((x) => x.id !== id),
      };
    });
  }
  async function flush(userId, api) {
    const items = await pending(userId);
    let firstError = null;
    for (const m of items) {
      try {
        if (m.kind === 'library') await api.updateLibrary(m.gameId, m.fields);
        else if (m.kind === 'remove') await api.removeFromLibrary(m.gameId);
        else if (m.kind === 'hours') await api.setHours(m.gameId, m.hours);
        await acknowledge(userId, m.id);
      } catch (e) {
        if (!firstError) firstError = e;
        // Preserve ordering: never replay a later mutation past a rejected earlier one.
        break;
      }
    }
    return { pending: await pending(userId), error: firstError };
  }
  async function clear(userId) {
    if (!userId) return;
    if (adapter.clear) await adapter.clear(userId);
    else await adapter.mutate(userId, () => emptyRecord(userId));
  }
  return { load, saveSnapshot, enqueue, pending, acknowledge, flush, clear };
}
export const offlineRepository = createOfflineRepository(browserAdapter());
