// Every landmark photo of the charge card is credited in NOTICE with the same author, licence and Commons page.
// Run: node --test tools/charge-card/notice.test.mjs
import { test } from 'node:test';
import assert from 'node:assert/strict';
import fs from 'node:fs';
import vm from 'node:vm';

const html = fs.readFileSync(new URL('../../docs/charge-card/index.html', import.meta.url), 'utf8');
const notice = fs.readFileSync(new URL('../../NOTICE', import.meta.url), 'utf8');
const m = html.match(/const LANDMARKS = (\{[\s\S]*?\n\});/);
assert.ok(m, 'LANDMARKS not found');
const landmarks = Object.values(vm.runInNewContext(`(${m[1]})`)).flat();
const title = page => decodeURIComponent(page.split('/File:')[1]).replace(/_/g, ' ').replace(/\.[A-Za-z]+$/, '');

test('the card has 30 landmark photos and NOTICE lists each as "- title, author, licence: page"', () => {
  assert.equal(landmarks.length, 30);
  for (const it of landmarks) {
    assert.ok(notice.includes(`- ${title(it.page)}, ${it.author}, ${it.licence}: ${it.page}\n`), `NOTICE lacks ${it.page}`);
  }
});

test('landmark authors are names only', () => {
  for (const it of landmarks) assert.ok(!/\(talk\)|UTC\)|https?:|Feel free|Photograph by|This Photo/.test(it.author), it.author);
});
