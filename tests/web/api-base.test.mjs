import test from 'node:test';
import assert from 'node:assert/strict';

// api.js also registers a visibility listener when imported in the browser.
globalThis.addEventListener ??= () => {};
const { resolveApiBase } = await import('../../docs/app/js/api.js');

function storageWith(value, options = {}) {
  const removed = [];
  return {
    removed,
    getItem(key) {
      if (options.readThrows) throw new Error('Storage is unavailable');
      return key === 'svaga.api' ? value : null;
    },
    removeItem(key) {
      if (options.removeThrows) throw new Error('Storage is unavailable');
      removed.push(key);
    },
  };
}

const DEFAULT = 'https://103-114-43-66.sslip.io:8443';

test('uses the production API when no browser override exists', () => {
  assert.equal(resolveApiBase(storageWith(null)), DEFAULT);
});

test('migrates the retired API IP and removes only the endpoint override', () => {
  const storage = storageWith('https://45.151.106.142:8443');
  assert.equal(resolveApiBase(storage), DEFAULT);
  assert.deepEqual(storage.removed, ['svaga.api']);
});

test('keeps a valid custom development endpoint', () => {
  assert.equal(resolveApiBase(storageWith('http://127.0.0.1:3300/')), 'http://127.0.0.1:3300');
});

test('falls back safely when browser storage is unavailable', () => {
  assert.equal(resolveApiBase(storageWith(null, { readThrows: true })), DEFAULT);
});

test('removes a malformed endpoint override without touching other keys', () => {
  const storage = storageWith('not a URL');
  assert.equal(resolveApiBase(storage), DEFAULT);
  assert.deepEqual(storage.removed, ['svaga.api']);
});
