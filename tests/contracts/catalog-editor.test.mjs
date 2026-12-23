import test from 'node:test';
import assert from 'node:assert/strict';
import { readFile } from 'node:fs/promises';
const read = p => readFile(p,'utf8');
const a='app/src/main/java/com/svaga/archive/', d='desktop/src/main/kotlin/com/svaga/archive/desktop/', w='docs/app/js/';
test('all three clients have direct Creator-only local card entry points', async()=>{
  const [android,desktop,web,app] = await Promise.all([read(a+'GameScreen.kt'),read(d+'GamePage.kt'),read(w+'wave4.js'),read(w+'app.js')]);
  assert.match(android,/vm.role == "creator" && game.custom/);
  assert.match(desktop,/app.isCreator && g.id >= 900000000/);
  assert.match(web,/!isCreator\(\) \|\| !game.custom/);
  assert.match(app,/<\$\{CatalogCardEdit\}/);
  for(const src of [android,desktop,web]) assert.match(src,/api.cardEditor\(/);
});
test('all clients transport the versioned editor and search report',async()=>{
  for(const p of [a+'Api.kt',d+'Api.kt',w+'api.js']){
    const s=await read(p);
    assert.ok(s.includes('/v1/admin/catalog/cards/'));
    assert.ok(s.includes('/editor'));
    assert.ok(s.includes('catalog-search'));
    assert.ok(s.includes('offset='));
  }
  for(const p of [a+'Reports.kt',d+'Reports.kt',w+'wave4.js']){
    const s=await read(p);
    assert.ok(s.includes('catalog-search'));
    assert.ok(s.includes('40'));
  }
});
