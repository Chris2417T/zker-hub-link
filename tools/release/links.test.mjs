// Every relative Markdown link in the public tree must resolve to a file or folder that is in the public tree.
// Run from anywhere: node --test tools/release/links.test.mjs
import test from 'node:test';
import assert from 'node:assert/strict';
import fs from 'node:fs';
import path from 'node:path';
import { fileURLToPath } from 'node:url';

const root = path.resolve(path.dirname(fileURLToPath(import.meta.url)), '../..');

/** export-ignore rules of .gitattributes: [pattern without leading slash, ignored?] in file order (last match wins). */
function ignoreRules() {
  const file = path.join(root, '.gitattributes');
  if (!fs.existsSync(file)) return [];
  const rules = [];
  for (const raw of fs.readFileSync(file, 'utf8').split('\n')) {
    const m = /^(\S+)\s+(.*)$/.exec(raw.trim());
    if (!m || raw.trim().startsWith('#')) continue;
    const attrs = m[2].split(/\s+/);
    if (attrs.includes('export-ignore')) rules.push([m[1].replace(/^\//, ''), true]);
    else if (attrs.includes('-export-ignore')) rules.push([m[1].replace(/^\//, ''), false]);
  }
  return rules;
}

function matches(pattern, rel) {
  const p = pattern.replace(/\/$/, '');
  if (p.endsWith('/*')) return rel.startsWith(p.slice(0, -1));
  return rel === p || rel.startsWith(p + '/');
}

const rules = ignoreRules();
/** True when the exporter leaves rel (a path relative to the repo root, forward slashes) out. */
export function isIgnored(rel) {
  let ignored = false;
  for (const [pattern, flag] of rules) if (matches(pattern, rel)) ignored = flag;
  return ignored;
}

function markdownFiles(dir, out = []) {
  for (const e of fs.readdirSync(dir, { withFileTypes: true })) {
    if (e.name === '.git' || e.name === 'node_modules' || e.name === 'build') continue;
    const full = path.join(dir, e.name);
    const rel = path.relative(root, full).split(path.sep).join('/');
    if (isIgnored(rel)) continue;
    if (e.isDirectory()) markdownFiles(full, out);
    else if (e.name.endsWith('.md')) out.push(full);
  }
  return out;
}

/** Relative link targets of a Markdown text: [x](target) and ![x](target), without code spans and fences. */
export function links(text) {
  const clean = text.replace(/```[\s\S]*?```/g, '').replace(/`[^`\n]*`/g, '');
  const found = [];
  for (const m of clean.matchAll(/!?\[[^\]]*\]\(\s*<?([^)\s>]+)>?(?:\s+"[^"]*")?\s*\)/g)) {
    const t = m[1];
    if (/^[a-z][a-z0-9+.-]*:/i.test(t) || t.startsWith('#') || t.startsWith('//')) continue;
    found.push(decodeURIComponent(t.split('#')[0].split('?')[0]));
  }
  return found.filter(Boolean);
}

test('every relative Markdown link resolves inside the public tree', () => {
  const bad = [];
  for (const file of markdownFiles(root)) {
    for (const target of links(fs.readFileSync(file, 'utf8'))) {
      const abs = path.resolve(path.dirname(file), target);
      const rel = path.relative(root, abs).split(path.sep).join('/');
      const from = path.relative(root, file);
      if (rel.startsWith('..')) bad.push(`${from}: ${target} leaves the repository`);
      else if (!fs.existsSync(abs)) bad.push(`${from}: ${target} is missing`);
      else if (isIgnored(rel)) bad.push(`${from}: ${target} is export-ignored (private)`);
    }
  }
  assert.deepEqual(bad, []);
});

test('link finder ignores URLs, anchors and code', () => {
  assert.deepEqual(links('[a](https://x.y) [b](#c) `[d](e.md)` [f](g.md#h)'), ['g.md']);
});
