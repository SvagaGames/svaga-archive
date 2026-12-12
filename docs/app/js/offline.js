/**
 * Account-scoped offline repository.
 * IndexedDB stores the full library/game-card snapshot and retry queue. localStorage is a
 * fallback for embedded WebViews where IndexedDB is unavailable or blocked.
 */
const DB_NAME = 'svaga-archive-offline';
const DB_VERSION = 1;
const STORE = 'accounts';

function emptyAccount() {
  return { library: [], games: [], playtime: [], libraryCached: false, pendingLibrary: [], pendingHours: {} };
}

function normalize(value) {
  const base = emptyAccount();
  if (!value || typeof value !== 'object') return base;
  return {
    ...base,
    ...value,
    library: Array.isArray(value.library) ? value.library : [],
    games: Array.isArray(value.games) ? value.games : [],
    playtime: Array.isArray(value.playtime) ? value.playtime : [],
    pendingLibrary: Array.isArray(value.pendingLibrary) ? value.pendingLibrary : [],
    pendingHours: value.pendingHours && typeof value.pendingHours === 'object' ? value.pendingHours : {},
  };
}

function openDatabase() {
  if (!globalThis.indexedDB) return Promise.reject(new Error('IndexedDB unavailable'));
  return new Promise((resolve, reject) => {
    const request = indexedDB.open(DB_NAME, DB_VERSION);
    request.onupgradeneeded = () => {
      if (!request.result.objectStoreNames.contains(STORE)) request.result.createObjectStore(STORE);
    };
    request.onsuccess = () => resolve(request.result);
    request.onerror = () => reject(request.error || new Error('IndexedDB open failed'));
    request.onblocked = () => reject(new Error('IndexedDB upgrade blocked'));
  });
}

function fallbackKey(userId) { return `svaga.offline.v1.${userId}`; }

async function readBrowser(userId) {
  const db = await openDatabase();
  return new Promise((resolve, reject) => {
    const tx = db.transaction(STORE, 'readonly');
    const request = tx.objectStore(STORE).get(userId);
    request.onsuccess = () => resolve(normalize(request.result));
    request.onerror = () => reject(request.error || new Error('IndexedDB read failed'));
    tx.oncomplete = () => db.close();
    tx.onerror = () => { db.close(); reject(tx.error || new Error('IndexedDB read transaction failed')); };
  });
}

async function writeBrowser(userId, value) {
  const db = await openDatabase();
  return new Promise((resolve, reject) => {
    const tx = db.transaction(STORE, 'readwrite');
    tx.objectStore(STORE).put(normalize(value), userId);
    tx.oncomplete = () => { db.close(); resolve(); };
    tx.onerror = () => { db.close(); reject(tx.error || new Error('IndexedDB write failed')); };
    tx.onabort = () => { db.close(); reject(tx.error || new Error('IndexedDB write aborted')); };
  });
}

async function readFallback(userId) {
  try { return normalize(JSON.parse(localStorage.getItem(fallbackKey(userId)) || 'null')); }
  catch { return emptyAccount(); }
}

async function writeFallback(userId, value) {
  localStorage.setItem(fallbackKey(userId), JSON.stringify(normalize(value)));
}

/** Adapter-backed implementation allows the exact queue rules to be unit-tested without a browser. */
export function createOfflineRepository(adapter) {
  let mutation = Promise.resolve();

  const mutate = (userId, fn) => {
    const run = mutation.then(async () => {
      const data = normalize(await adapter.read(userId));
      const result = fn(data);
      await adapter.write(userId, data);
      return result;
    });
    mutation = run.catch(() => {});
    return run;
  };

  return {
    async load(userId) {
      return normalize(await adapter.read(userId));
    },
    async saveSnapshot(userId, snapshot) {
      return mutate(userId, (data) => {
        data.library = Array.isArray(snapshot.library) ? snapshot.library : [];
        data.games = Array.isArray(snapshot.games) ? snapshot.games.slice(-5000) : [];
        data.playtime = Array.isArray(snapshot.playtime) ? snapshot.playtime : [];
        data.libraryCached = true;
      });
    },
    async enqueueLibraryEdit(userId, gameId, fields, updatedAt = Date.now()) {
      return mutate(userId, (data) => {
        const id = Number(gameId);
        const previous = data.pendingLibrary.find((x) => Number(x.gameId) === id && !x.deleted);
        const nextFields = { ...(previous?.fields || {}), ...(fields || {}) };
        data.pendingLibrary = data.pendingLibrary.filter((x) => Number(x.gameId) !== id);
        data.pendingLibrary.push({ gameId: id, fields: nextFields, deleted: false, updatedAt: Number(updatedAt) });
      });
    },
    async enqueueLibraryRemove(userId, gameId, updatedAt = Date.now()) {
      return mutate(userId, (data) => {
        const id = Number(gameId);
        data.pendingLibrary = data.pendingLibrary.filter((x) => Number(x.gameId) !== id);
        data.pendingLibrary.push({ gameId: id, fields: {}, deleted: true, updatedAt: Number(updatedAt) });
      });
    },
    async pendingLibrary(userId) {
      const data = await adapter.read(userId);
      return [...normalize(data).pendingLibrary].sort((a, b) => Number(a.updatedAt) - Number(b.updatedAt));
    },
    async acknowledgeLibrary(userId, gameId, expectedUpdatedAt) {
      return mutate(userId, (data) => {
        data.pendingLibrary = data.pendingLibrary.filter((x) =>
          Number(x.gameId) !== Number(gameId) || Number(x.updatedAt) !== Number(expectedUpdatedAt));
      });
    },
    async enqueueHours(userId, gameId, hours) {
      const value = Number(hours);
      if (!Number.isFinite(value) || value < 0) throw new Error('Hours must be a finite non-negative number');
      return mutate(userId, (data) => { data.pendingHours[String(gameId)] = value; });
    },
    async pendingHours(userId) {
      return { ...normalize(await adapter.read(userId)).pendingHours };
    },
    async acknowledgeHours(userId, gameId, expectedHours) {
      return mutate(userId, (data) => {
        const key = String(gameId);
        if (Object.prototype.hasOwnProperty.call(data.pendingHours, key) &&
            Math.abs(Number(data.pendingHours[key]) - Number(expectedHours)) < 0.000001) {
          delete data.pendingHours[key];
        }
      });
    },
  };
}

let fallbackMode = false;
const browserAdapter = {
  async read(userId) {
    if (!fallbackMode) {
      try { return await readBrowser(userId); }
      catch { fallbackMode = true; }
    }
    return readFallback(userId);
  },
  async write(userId, value) {
    if (!fallbackMode) {
      try { await writeBrowser(userId, value); return; }
      catch { fallbackMode = true; }
    }
    await writeFallback(userId, value);
  },
};

export const offline = createOfflineRepository(browserAdapter);
