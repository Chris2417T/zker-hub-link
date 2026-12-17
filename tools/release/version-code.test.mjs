// The build number (Android versionCode) comes from versionName alone: app/version-code.sh.
// Run from anywhere: node --test tools/release/version-code.test.mjs
import test from 'node:test';
import assert from 'node:assert/strict';
import path from 'node:path';
import { spawnSync } from 'node:child_process';
import { fileURLToPath } from 'node:url';

const script = path.resolve(path.dirname(fileURLToPath(import.meta.url)), '../../app/version-code.sh');
const code = name => spawnSync('bash', ['-c', 'source "$1"; version_code "$2"', 'x', script, name], { encoding: 'utf8' });

for (const [name, want] of [['0.20.78', '207800'], ['1.2.3', '1020300'], ['0.9.99', '99900'], ['0.0.12', '1200'], ['2.99.99', '2999900']]) {
  test(`${name} -> ${want}`, () => {
    const r = code(name);
    assert.equal(r.status, 0, r.stderr);
    assert.equal(r.stdout.trim(), want);
  });
}

for (const name of ['0.0.11', '0.0.0', '0.100.0', '1.2.100', '1.2', 'a.b.c', '1.2.3-x', '']) {
  test(`${JSON.stringify(name)} is refused`, () => {
    const r = code(name);
    assert.notEqual(r.status, 0);
    assert.equal(r.stdout.trim(), '');
    assert.match(r.stderr, /versionName/);
  });
}
