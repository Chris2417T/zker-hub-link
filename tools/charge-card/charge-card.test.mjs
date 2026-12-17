// Checks the embedded car images and the landmark credits in docs/charge-card/index.html.
import { test } from 'node:test';
import assert from 'node:assert/strict';
import fs from 'node:fs';
import vm from 'node:vm';

const html = fs.readFileSync(new URL('../../docs/charge-card/index.html', import.meta.url), 'utf8');

function grab(name) {
  const m = html.match(new RegExp(`const ${name} = ([\\[{][\\s\\S]*?\\n[\\]}]);`));
  assert.ok(m, `${name} not found`);
  return JSON.parse(JSON.stringify(vm.runInNewContext(`(${m[1]})`)));
}

test('ZEEKR_COLORS has the 7 colours, each with an alpha WebP', () => {
  const cols = grab('ZEEKR_COLORS');
  assert.deepEqual(cols.map(c => c.id).sort(), ['black', 'blue', 'brown', 'green', 'grey', 'orange', 'white']);
  for (const c of cols) {
    const m = c.img.match(/^data:image\/webp;base64,(.+)$/);
    assert.ok(m, `${c.id} image is not a WebP data URL`);
    const b = Buffer.from(m[1], 'base64');
    assert.equal(b.toString('ascii', 0, 4), 'RIFF');
    assert.equal(b.toString('ascii', 8, 12), 'WEBP');
    const alpha = b.toString('ascii', 12, 16) === 'VP8X' ? (b[20] & 0x10) !== 0 : false;
    assert.ok(alpha, `${c.id} has no alpha`);
  }
});

test('every LANDMARKS entry has author, licence and page', () => {
  const lm = grab('LANDMARKS');
  let n = 0;
  for (const list of Object.values(lm)) for (const it of list) {
    n++;
    assert.ok(it.author && it.author.length <= 60 && !/</.test(it.author), it.name);
    assert.ok(it.licence, it.name);
    assert.match(it.page, /^https:\/\/commons\.wikimedia\.org\/wiki\/File:/, it.name);
  }
  assert.equal(n, 30);
});
