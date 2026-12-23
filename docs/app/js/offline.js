const DB_NAME = 'svaga-archive-offline';
const DB_VERSION = 1;
const STORE = 'users';
const copy = (value) => value == null ? value : JSON.parse(JSON.stringify(value));
const emptyRecord = (userId) => ({ userId, snapshot: null, pending: [] });

// Web Locks are scoped to the origin and automatically released when a tab dies.
// Separate sync and storage locks allow edits to be queued during a network call.
export function withAccountSync(userId, work) {
  const locks = globalThis.navigator?.locks;
  return locks?.request
    ? locks.request('svaga.archive.sync:' + encodeURIComponent(userId), { mode: 'exclusive' }, work)
    : Promise.resolve().then(work);
}
function withLocalWrite(userId, work) {
  const locks = globalThis.navigator?.locks;
  return locks?.request
    ? locks.request('svaga.archive.storage:' + encodeURIComponent(userId), { mode: 'exclusive' }, work)
    : Promise.resolve().then(work);
}
export const offlineChangeKey = userId => 'svaga.offline.changed.' + encodeURIComponent(userId);
export function announceOfflineChange(userId) {
  try { globalThis.localStorage?.setItem(offlineChangeKey(userId), makeId()); }
  catch { /* Visibility/reconnect still refresh the durable state. */ }
}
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
      req.onsuccess = () => {
        try { result = change(copy(req.result || emptyRecord(userId))); bucket.put(result); }
        catch (error) { try { tx.abort(); } catch {} reject(error); }
      };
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
      finally { await withLocalWrite(userId, () => globalThis.localStorage?.removeItem(localKey(userId))); }
    },
    async read(userId) {
      if (globalThis.indexedDB && !fallback) return copy(await idbRead(userId));
      return copy(localRead(userId));
    },
    async mutate(userId, change) {
      if (globalThis.indexedDB && !fallback) return copy(await idbMutate(userId, (r) => change(copy(r))));
      return copy(await withLocalWrite(userId, () => localMutate(userId, (r) => change(copy(r)))));
    },
  };
}
const makeId = () => globalThis.crypto?.randomUUID?.() || (Date.now().toString(36) + '-' + Math.random().toString(36).slice(2));
export function completedPlatforms(item) {
  const value = item?.completedOnList ?? item?.completedOn;
  const raw = Array.isArray(value) ? value : typeof value === 'string' ? value.split('\n') : [];
  return [...new Set(raw.filter(x=>typeof x==='string').map(x=>x.trim().replace(/\n/g,' ')).filter(Boolean))];
}
export function plannedPlatforms(item) {
  return Array.isArray(item?.plannedOn) ? [...new Set(item.plannedOn.filter(x=>typeof x==='string'&&x.trim()).map(x=>x.trim()))] : [];
}
export function applyLibraryMutations(library, mutations) {
  const next = new Map(library);
  for (const m of [...mutations].sort((a, b) => a.at - b.at)) {
    if (m.kind === 'remove') { next.delete(m.gameId); continue; }
    if (m.kind !== 'library') continue;
    const current = next.get(m.gameId) || { gameId: m.gameId, status: null, rating: null, note: null, favorite: false, updatedAt: '' };
    const fields = m.fields || {};
    const item = { ...current, ...fields, gameId: m.gameId, updatedAt: new Date(m.at).toISOString() };
    if (fields.status !== undefined || fields.completedOn !== undefined) {
      const platforms = item.status !== 'completed' ? [] :
        fields.completedOn !== undefined ? completedPlatforms({completedOn:fields.completedOn}) : completedPlatforms(current);
      item.completedOnList = platforms;
      item.completedOn = platforms.join(', ') || null;
    }
    if (Object.hasOwn(current,'plannedOn') || Object.hasOwn(fields,'plannedOn')) {
      if (item.status !== 'completed' || !completedPlatforms(item).length) item.plannedOn = [];
      else item.plannedOn = fields.plannedOn !== undefined ? plannedPlatforms(fields) : plannedPlatforms(current);
    }
    if (!item.status && item.rating == null && !item.note && !item.favorite) next.delete(m.gameId);
    else next.set(m.gameId, item);
  }
  return next;
}
export function createOfflineRepository(adapter) {
  async function load(userId) { return userId ? copy(await adapter.read(userId)) : emptyRecord(''); }
  async function saveSnapshot(userId, snapshot, revisions) {
    if (userId) await adapter.mutate(userId, (r) => {
      const games = new Map((r.snapshot?.games || []).map(g => [g.id, g]));
      for (const g of snapshot.games || []) games.set(g.id, g);
      return { ...r, userId, ...(Array.isArray(revisions) ? { revisions: copy(revisions) } : {}),
        snapshot: { ...copy(snapshot), games: [...games.values()] } };
    });
  }
  async function rememberGames(userId, games) {
    if (!userId || !games.length) return;
    await adapter.mutate(userId, r => {
      if (!r.snapshot) return r;
      const merged = new Map((r.snapshot.games || []).map(g => [g.id, g]));
      for (const g of games) merged.set(g.id, copy(g));
      return { ...r, snapshot: { ...r.snapshot, games: [...merged.values()] } };
    });
  }
  async function rememberServerRevisions(userId, items) {
    await adapter.mutate(userId, r => ({ ...r, revisions: items.map(i => [i.gameId, i.revision]) }));
  }
  async function enqueue(userId, input, viewRevision) {
    if (!userId) throw new Error('offline_user_required');
    const m = { ...copy(input), id: makeId(), at: input.at || Date.now() };
    await adapter.mutate(userId, (r) => {
      const pending = [...(r.pending || [])];
      if (m.kind === 'library' || m.kind === 'remove') {
        const prior = pending.find(x => x.gameId === m.gameId && x.kind !== 'hours');
        // The revision must belong to the state the user actually saw, not
        // a newer checkpoint written by a sibling tab or a pending GET.
        if (!prior && viewRevision === null && Array.isArray(r.revisions))
          throw Object.assign(new Error('offline_revision_refresh_required'), { code: 'offline_revision_refresh_required' });
        const base = prior ? prior.baseRevision : viewRevision !== undefined
          ? (viewRevision === null ? undefined : viewRevision)
          : Array.isArray(r.revisions) ? (new Map(r.revisions).get(m.gameId) || 'missing') : undefined;
        if (base !== undefined) m.baseRevision = base;
      }
      if (m.kind === 'library') {
        let last = -1;
        for (let i = 0; i < pending.length; i++) if (pending[i].gameId === m.gameId) last = i;
        if (last >= 0 && pending[last].kind === 'library') {
          const fields = {...pending[last].fields,...m.fields};
          if (Object.hasOwn(m.fields,'status') && m.fields.status !== 'completed') { fields.completedOn = []; if (Object.hasOwn(fields,'plannedOn')) fields.plannedOn = []; }
          if (Object.hasOwn(fields,'plannedOn') && Object.hasOwn(m.fields,'completedOn') && !completedPlatforms(m.fields).length) fields.plannedOn = [];
          pending[last] = {...pending[last],fields,at:m.at,id:m.id};
        }
        else pending.push(m);
      } else if (m.kind === 'remove') {
        return { ...r, userId, pending: [...pending.filter((x) => x.gameId !== m.gameId || x.kind === 'hours'), m] };
      } else if (m.kind === 'hours') {
        return { ...r, userId, pending: [...pending.filter((x) => !(x.gameId === m.gameId && x.kind === 'hours')), m] };
      } else pending.push(m);
      return { ...r, userId, pending };
    });
    announceOfflineChange(userId);
    return m;
  }
  async function pending(userId) { return userId ? ((await load(userId)).pending || []) : []; }
  async function acknowledge(userId, id, response) {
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
      const revisions = new Map(r.revisions || []);
      if (mutation.baseRevision !== undefined) {
        if (mutation.kind === 'remove') revisions.delete(mutation.gameId);
        else if (mutation.kind === 'library') revisions.set(mutation.gameId, response.revision);
      }
      const confirmed = applyLibraryMutations(library, [mutation]);
      if (mutation.kind === 'library' && response?.gameId === mutation.gameId) {
        // A successful partial PUT returns the server's full editable fields.
        // Keep these and the returned revision together in the checkpoint.
        const row = { ...(confirmed.get(mutation.gameId) || {}), gameId: mutation.gameId };
        for (const key of ['status','rating','note','favorite','completedOn','completedOnList','plannedOn','revision','updatedAt'])
          if (Object.hasOwn(response, key)) row[key] = copy(response[key]);
        if (row.status || row.rating != null || row.note || row.favorite) confirmed.set(mutation.gameId, row);
        else confirmed.delete(mutation.gameId);
      }
      return {
        ...r, userId,
        ...(Array.isArray(r.revisions) ? { revisions: [...revisions] } : {}),
        snapshot: {
          ...snapshot,
          library: [...confirmed.values()],
          playtime: [...playtime.entries()],
        },
        pending: pending.filter((x) => x.id !== id),
      };
    });
  }
  async function flush(userId, api, conditionalWrites = false) {
    const items = await pending(userId);
    let firstError = null, failedMutation = null;
    for (const m of items) {
      try {
        if (m.baseRevision !== undefined && !conditionalWrites)
          throw Object.assign(new Error('conditional_writes_unavailable'), { code: 'conditional_writes_unavailable' });
        let response;
        if (m.kind === 'library') {
          response = await api.updateLibrary(m.gameId, m.fields, m.baseRevision);
          if (m.baseRevision !== undefined && !/^[a-f0-9]{32}$/.test(response?.revision || ''))
            throw Object.assign(new Error('invalid_response'), { code: 'invalid_response', http: 0 });
        } else if (m.kind === 'remove') await api.removeFromLibrary(m.gameId, m.baseRevision);
        else if (m.kind === 'hours') await api.setHours(m.gameId, m.hours);
        await acknowledge(userId, m.id, response);
      } catch (e) {
        firstError = e;
        failedMutation = m;
        // Preserve ordering: never replay a later mutation past a rejected earlier one.
        break;
      }
    }
    return { pending: await pending(userId), error: firstError, failedMutation };
  }
  async function resolveConflict(userId, id, serverItem, choice) {
    let resolved = false;
    await adapter.mutate(userId, r => {
      const pending = r.pending || [];
      const m = pending[0];
      if (!m || m.id !== id || m.baseRevision === undefined || !['local', 'server'].includes(choice)) return r;
      if (serverItem && (serverItem.gameId !== m.gameId || !/^[a-f0-9]{32}$/.test(serverItem.revision || ''))) return r;
      const snapshot = r.snapshot || { library: [], games: [], playtime: [] };
      const library = new Map((snapshot.library || []).map(i => [i.gameId, i]));
      if (serverItem) library.set(m.gameId, copy(serverItem));
      else library.delete(m.gameId);
      const revisions = new Map(r.revisions || []);
      if (serverItem) revisions.set(m.gameId, serverItem.revision);
      else revisions.delete(m.gameId);
      resolved = true;
      return { ...r, revisions: [...revisions],
        snapshot: { ...snapshot, library: [...library.values()] },
        pending: choice === 'server' ? pending.slice(1)
          : [{ ...m, id: makeId(), baseRevision: serverItem?.revision || 'missing' }, ...pending.slice(1)] };
    });
    return resolved;
  }
  async function clear(userId) {
    if (!userId) return;
    if (adapter.clear) await adapter.clear(userId);
    else await adapter.mutate(userId, () => emptyRecord(userId));
  }
  return { load, saveSnapshot, rememberGames, rememberServerRevisions, enqueue, pending, acknowledge, flush, resolveConflict, clear };
}
export const offlineRepository = createOfflineRepository(browserAdapter());
