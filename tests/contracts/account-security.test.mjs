import test from 'node:test';
import assert from 'node:assert/strict';
import { readFile } from 'node:fs/promises';
const android = 'app/src/main/java/com/svaga/archive/';
const windows = 'desktop/src/main/kotlin/com/svaga/archive/desktop/';
const web = 'docs/app/js/';
const read = (p) => readFile(p, 'utf8');
const routes = [
  '/v1/me/account/security',
  '/v1/me/email/link/send-code',
  '/v1/me/email/link/confirm',
  '/v1/me/password/set',
  '/v1/me/password/change',
];
test('all three transports implement the shared account security contract', async () => {
  for (const path of [android + 'Api.kt', windows + 'Api.kt', web + 'api.js']) {
    const api = await read(path);
    for (const route of routes) assert.ok(api.includes(route), path + ': ' + route);
    assert.match(api, /DELETE["'],\s*["']\/v1\/me["']/);
    assert.match(api, /currentPassword/);
    assert.match(api, /confirm/);
  }
});
test('all settings surfaces expose a shared Svaga ID security card', async () => {
  for (const path of [android + 'MoreScreens.kt', windows + 'Profile.kt', web + 'app.js']) {
    assert.match(await read(path), /AccountSecurityCard/);
  }
  for (const shell of ['tg.html', 'max.html']) {
    assert.match(await read('docs/app/' + shell), /js\/app\.js/);
  }
});
test('clients require deliberate deletion and warn about other Svaga projects', async () => {
  for (const path of [android + 'AccountSecurity.kt', windows + 'AccountSecurity.kt', web + 'account-security.js']) {
    const source = await read(path);
    assert.match(source, /confirmation\s*!?={2,3}\s*["']DELETE["']/);
    assert.match(source, /Svaga Life/);
    assert.match(source, /current/);
    assert.match(source, /canDelete/);
  }
});
