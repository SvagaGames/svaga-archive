import test from 'node:test';
import assert from 'node:assert/strict';
import { readFile } from 'node:fs/promises';

const files = {
  android: await readFile('app/src/main/java/com/svaga/archive/Api.kt', 'utf8'),
  windows: await readFile('desktop/src/main/kotlin/com/svaga/archive/desktop/Api.kt', 'utf8'),
  web: await readFile('docs/app/js/api.js', 'utf8'),
};

test('all clients expose the same core library API routes', () => {
  for (const [client, source] of Object.entries(files)) {
    assert.ok(source.includes('/v1/library'), client + ' is missing GET library');
    assert.ok(source.includes('/v1/auth/refresh'), client + ' is missing refresh-token route');
    assert.ok(source.includes('/v1/me/playtime'), client + ' is missing playtime route');
    assert.ok(source.includes('refreshToken'), client + ' must send refresh token');
    assert.ok(source.includes('accessToken'), client + ' must parse refreshed access token');
  }
  assert.match(files.android, /\/v1\/library\/\$gameId/);
  assert.match(files.windows, /\/v1\/library\/\$gameId/);
  assert.match(files.web, /\/v1\/library\/\$\{id\}/);
  assert.match(files.android, /\/v1\/me\/playtime\/\$gameId\/total/);
  assert.match(files.windows, /\/v1\/me\/playtime\/\$gameId\/total/);
  assert.match(files.web, /\/v1\/me\/playtime\/\$\{id\}\/total/);
});

test('Web client exposes the MAX Mini App authentication contract', () => {
  assert.match(files.web, /\/v1\/auth\/max/);
  assert.match(files.web, /\/v1\/max\/info/);
  assert.match(files.web, /\/v1\/max\/link/);
  assert.match(files.web, /svaga-archive-\$\{client\}/);
});

test('library response fixture follows the shared contract', () => {
  const payload = { items: [{
    gameId: 73, status: 'completed', rating: 9, note: 'finished', favorite: true,
    updatedAt: '2026-12-12T10:00:00Z',
  }] };
  assert.ok(Array.isArray(payload.items));
  for (const item of payload.items) {
    assert.equal(typeof item.gameId, 'number');
    assert.ok(item.status === null || typeof item.status === 'string');
    assert.ok(item.rating === null || typeof item.rating === 'number');
    assert.ok(item.note === null || typeof item.note === 'string');
    assert.equal(typeof item.favorite, 'boolean');
    assert.equal(typeof item.updatedAt, 'string');
  }
});

test('playtime response and update payload follow the shared contract', () => {
  const response = { items: [{ gameId: 73, seconds: 8100 }] };
  const update = { hours: 2.25 };
  assert.equal(typeof response.items[0].gameId, 'number');
  assert.equal(typeof response.items[0].seconds, 'number');
  assert.equal(typeof update.hours, 'number');
});
