import test from 'node:test';
import assert from 'node:assert/strict';
import { readFile } from 'node:fs/promises';

const inventory = JSON.parse(await readFile('docs/architecture/client-route-inventory.json', 'utf8'));
// Keep this conservative scanner in sync with the documented inventory.
// It counts path literals, not HTTP methods, reachable UI or API availability.
function extract(source) {
  return [...new Set([...source.matchAll(/['"`](\/v1\/[^'"`\r\n]*)/g)]
    .map(m => m[1].replace(/\$\{[^}]*\}/g, ':id').replace(/\$[A-Za-z_]\w*/g, ':id')
      .split('?')[0].replace(/([a-z0-9-]):id$/, '$1').replace(/\/$/, ''))
    .filter(x => /^\/v1\/[a-zA-Z0-9_:/.-]+$/.test(x)))].sort();
}
test('route inventory tracks the current transport source without claiming feature parity', async () => {
  assert.equal(inventory.schemaVersion, 1);
  for (const [client, path] of Object.entries(inventory.sourcePaths)) {
    const actual = extract(await readFile(path, 'utf8'));
    assert.deepEqual(actual, inventory.routeLiterals[client], client + ': update route inventory and review when changing API paths');
  }
});
test('reviewed gaps have evidence and explicit priority', () => {
  const ids = new Set();
  for (const row of inventory.review) {
    assert.ok(!ids.has(row.route), 'duplicate reviewed route: ' + row.route);
    ids.add(row.route);
    assert.ok(['P0','P1','P2','P3','S'].includes(row.priority));
    assert.ok(row.note.length > 0);
    for (const [client, paths] of Object.entries(inventory.routeLiterals))
      assert.equal(row.transport[client], paths.includes(row.route), client + ': ' + row.route);
  }
});
