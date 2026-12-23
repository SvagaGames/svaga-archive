import test from 'node:test';
import assert from 'node:assert/strict';
import { readFile } from 'node:fs/promises';

const [android, windows, web, core, serviceWorker, telegram, max] = await Promise.all([
  readFile('app/src/main/java/com/svaga/archive/HomeScreen.kt', 'utf8'),
  readFile('desktop/src/main/kotlin/com/svaga/archive/desktop/Catalog.kt', 'utf8'),
  readFile('docs/app/js/app.js', 'utf8'),
  readFile('docs/app/js/core.js', 'utf8'),
  readFile('docs/app/sw.js', 'utf8'),
  readFile('docs/app/tg.html', 'utf8'),
  readFile('docs/app/max.html', 'utf8'),
]);

test('hide-added catalog filter is available and persisted in all clients', () => {
  assert.match(android, /hideAdded/);
  assert.match(android, /hide_added/);
  assert.match(windows, /Store\.hideAdded/);
  assert.match(windows, /L\.a\("hide_added"\)/);
  assert.match(windows, /visibleItems\s*=\s*items\.filter/);
  assert.match(web, /svaga\.hideAdded/);
  assert.match(web, /a\('hide_added'\)/);
  assert.match(web, /visibleItems\s*=\s*catState\.items\.filter/);
});

test('Web and Telegram share the durable offline repository and cached shell', () => {
  const offlineImport = core.match(/import\s*\{([^}]+)\}\s*from '\.\/offline\.js'/);
  assert.ok(offlineImport, 'shared offline repository import missing');
  const names = offlineImport[1].split(',').map(name => name.trim());
  assert.ok(names.includes('offlineRepository'));
  assert.ok(names.includes('applyLibraryMutations'));
  assert.match(web, /navigator\.serviceWorker\.register\('sw\.js'\)/);
  assert.match(serviceWorker, /'tg\.html'/);
  assert.match(serviceWorker, /'js\/offline\.js'/);
  assert.match(telegram, /js\/app\.js/);
});

test('MAX Mini App uses the shared web client and cached shell', () => {
  assert.match(serviceWorker, /'max\.html'/);
  assert.match(serviceWorker, /'js\/max\.js'/);
  assert.match(max, /https:\/\/st\.max\.ru\/js\/max-web-app\.js/);
  assert.match(max, /js\/app\.js/);
});

test('web playtime and removal controls use the durable offline queue', () => {
  assert.match(web, /setHoursOffline/);
  assert.match(web, /removeEntry/);
  assert.match(web, /await setHoursOffline\(id, h\)/);
  assert.match(web, /await removeEntry\(id\)/);
  assert.doesNotMatch(web, /await api\.setHours\(id, h\)/);
  assert.doesNotMatch(web, /await api\.removeFromLibrary\(id\)/);
});

test('offline feature matrix is kept under version control', async () => {
  const matrix = await readFile('docs/architecture/client-feature-parity.md', 'utf8');
  assert.match(matrix, /Android/);
  assert.match(matrix, /Windows/);
  assert.match(matrix, /Web/);
  assert.match(matrix, /Telegram Mini App/);
  assert.match(matrix, /Офлайн-хранение/);
});


test('all client families expose session management in Svaga ID security', async () => {
  for (const path of ['docs/app/js/account-security.js',
    'app/src/main/java/com/svaga/archive/AccountSecurity.kt',
    'desktop/src/main/kotlin/com/svaga/archive/desktop/AccountSecurity.kt']) {
    const source = await readFile(path, 'utf8');
    assert.match(source, /ActiveSessionsCard/);
    assert.match(source, /activeSessions\(/);
    assert.match(source, /revokeSession\(/);
    assert.match(source, /current/);
  }
});
