// The public export script: privacy scan and destination guard, tested on throwaway repos with invented identities.
// Run: node --test tools/release/export.test.mjs   (EXPORT_SCRIPT=<path> tests another copy of the script)
import test from 'node:test';
import assert from 'node:assert/strict';
import fs from 'node:fs';
import os from 'node:os';
import path from 'node:path';
import { spawnSync } from 'node:child_process';
import { fileURLToPath } from 'node:url';

const here = path.dirname(fileURLToPath(import.meta.url));
const realScript = path.resolve(here, 'export-public.sh');
const script = process.env.EXPORT_SCRIPT ? path.resolve(process.env.EXPORT_SCRIPT) : realScript;
const FAKE_EMAIL = 'maple.fakeowner@example.test';
const FAKE_NAME = 'Maple Fakeowner';
const FAKE_HOST = 'quietfox.example-net.test';
const ALLOWED = '4242+publicperson@users.noreply.example.test';

const git = (cwd, args, env = {}) => {
    const r = spawnSync('git', args, { cwd, encoding: 'utf8', env: { ...process.env, ...env } });
    assert.equal(r.status, 0, r.stderr);
    return r.stdout.trim();
};
const tmp = () => fs.mkdtempSync(path.join(os.tmpdir(), 'export-test-'));
const commit = (repo, msg, email = FAKE_EMAIL, name = FAKE_NAME) => {
    git(repo, ['add', '-A']);
    git(repo, ['commit', '-q', '-m', msg], {
        GIT_AUTHOR_NAME: name, GIT_AUTHOR_EMAIL: email, GIT_COMMITTER_NAME: name, GIT_COMMITTER_EMAIL: email,
    });
};

// A source repo holding a copy of the script under test, with history written by an invented owner.
function source({ email = FAKE_EMAIL, name = FAKE_NAME, shareUrl = false } = {}) {
    const repo = tmp();
    git(repo, ['init', '-q', '-b', 'main']);
    fs.mkdirSync(path.join(repo, 'tools/release'), { recursive: true });
    fs.copyFileSync(script, path.join(repo, 'tools/release/export-public.sh'));
    fs.writeFileSync(path.join(repo, 'README.md'), 'hello\n');
    commit(repo, 'first', email, name);
    if (shareUrl) {
        fs.mkdirSync(path.join(repo, 'old/dir'), { recursive: true });
        fs.writeFileSync(path.join(repo, 'old/dir/charge_share_url.txt'), `https://${FAKE_HOST}/share\n`);
        commit(repo, 'add share url', email, name);
        git(repo, ['rm', '-q', '-r', 'old']);
        commit(repo, 'remove share url', email, name);
    }
    return repo;
}
const plant = (repo, file, content) => {
    fs.mkdirSync(path.dirname(path.join(repo, file)), { recursive: true });
    fs.writeFileSync(path.join(repo, file), content);
    commit(repo, `add ${file}`);
};
const run = (repo, dest, args = ['--name', 'Test', '--email', ALLOWED]) =>
    spawnSync('bash', [path.join(repo, 'tools/release/export-public.sh'), dest, ...args], { encoding: 'utf8' });
const fresh = () => path.join(tmp(), 'out');

test('a: owner email in history planted in a docs file is refused, marker text not printed', () => {
    const repo = source();
    plant(repo, 'docs/a.md', `contact ${FAKE_EMAIL}\n`);
    const dest = fresh();
    const r = run(repo, dest);
    assert.notEqual(r.status, 0);
    assert.match(r.stderr, /email marker found in docs\/a\.md/);
    assert.ok(!(r.stdout + r.stderr).includes(FAKE_EMAIL));
    assert.ok(!fs.existsSync(path.join(dest, 'README.md')));
});

test('a2: the local part of a history email is refused too', () => {
    const repo = source();
    plant(repo, 'docs/a.md', 'by maple.fakeowner\n');
    assert.notEqual(run(repo, fresh()).status, 0);
});

test('b: the allowed --email may appear, even when it is the committer address', () => {
    const repo = source({ email: ALLOWED, name: 'Public Person' });
    plant(repo, 'docs/b.md', `reach ${ALLOWED}\n`);
    const r = run(repo, fresh());
    assert.equal(r.status, 0, r.stderr);
});

test('b2: the handle of a GitHub noreply --email may appear, the full history email may not', () => {
    const args = ['--name', 'Test', '--email', '4242+maple.fakeowner@users.noreply.github.com'];
    const repo = source();
    plant(repo, 'docs/b.md', 'github: maple.fakeowner\n');
    const ok = run(repo, fresh(), args);
    assert.equal(ok.status, 0, ok.stderr);
    plant(repo, 'docs/b.md', `github: maple.fakeowner, ${FAKE_EMAIL}\n`);
    const r = run(repo, fresh(), args);
    assert.notEqual(r.status, 0);
    assert.match(r.stderr, /email marker found in docs\/b\.md/);
});

test('c: a two-word author name is refused', () => {
    const repo = source();
    plant(repo, 'docs/c.md', `written by ${FAKE_NAME.toLowerCase()}\n`);
    const r = run(repo, fresh());
    assert.notEqual(r.status, 0);
    assert.match(r.stderr, /name marker found in docs\/c\.md/);
});

test('d: a share-url host from an old path in history is refused', () => {
    const repo = source({ shareUrl: true });
    plant(repo, 'docs/d.md', `see https://${FAKE_HOST}/x\n`);
    const r = run(repo, fresh());
    assert.notEqual(r.status, 0);
    assert.match(r.stderr, /host marker found in docs\/d\.md/);
});

test('d2: another machine on the same private network is refused, a bare public-looking domain is not', () => {
    const repo = source();
    fs.mkdirSync(path.join(repo, 'old'), { recursive: true });
    fs.writeFileSync(path.join(repo, 'old/charge_share_url.txt'), 'https://quietfox.lab-net.example-net.test/share\n');
    commit(repo, 'add share url');
    git(repo, ['rm', '-q', '-r', 'old']);
    commit(repo, 'remove share url');
    plant(repo, 'docs/d.md', 'see https://otherbox.lab-net.example-net.test/x\n');
    const r = run(repo, fresh());
    assert.notEqual(r.status, 0);
    assert.match(r.stderr, /host marker found in docs\/d\.md/);
    // two labels left after the first one (example-net.test) is a registered or public name: not a marker
    const repo2 = source({ shareUrl: true });
    plant(repo2, 'docs/d.md', 'see https://example-net.test/x and https://other.example-net.test/y\n');
    const r2 = run(repo2, fresh());
    assert.equal(r2.status, 0, r2.stderr);
});

test('e: a marker inside a binary file is refused', () => {
    const repo = source();
    plant(repo, 'assets/blob.bin', Buffer.concat([Buffer.from([0, 1, 2, 0, 255]), Buffer.from(FAKE_EMAIL), Buffer.from([0, 9])]));
    const r = run(repo, fresh());
    assert.notEqual(r.status, 0);
    assert.match(r.stderr, /assets\/blob\.bin/);
});

test('f: dest = source, dest inside source, dest containing source, non-empty dest without the marker file: refused, nothing deleted', () => {
    const repo = source();
    fs.writeFileSync(path.join(repo, 'sentinel.txt'), 'keep');
    commit(repo, 'sentinel');
    for (const dest of [repo, path.join(repo, 'sub/out'), path.dirname(repo)]) {
        const r = run(repo, dest);
        assert.notEqual(r.status, 0, dest);
    }
    assert.equal(fs.readFileSync(path.join(repo, 'sentinel.txt'), 'utf8'), 'keep');
    assert.ok(fs.existsSync(path.join(repo, '.git')));

    const other = tmp();
    git(other, ['init', '-q', '-b', 'main']);
    fs.writeFileSync(path.join(other, 'sentinel.txt'), 'keep');
    commit(other, 'x');
    const r = run(repo, other);
    assert.notEqual(r.status, 0);
    assert.equal(fs.readFileSync(path.join(other, 'sentinel.txt'), 'utf8'), 'keep');

    const plain = tmp();
    fs.writeFileSync(path.join(plain, 'sentinel.txt'), 'keep');
    assert.notEqual(run(repo, plain).status, 0);
    assert.equal(fs.readFileSync(path.join(plain, 'sentinel.txt'), 'utf8'), 'keep');
});

test('f3: from a linked worktree, a dest inside the main checkout or inside any worktree is refused; one containing a worktree too', () => {
    const repo = source();
    const wt = path.join(tmp(), 'wt');
    git(repo, ['worktree', 'add', '-q', '-b', 'side', wt]);
    const main = fs.realpathSync(repo);
    for (const dest of [path.join(main, 'newdir/out'), main, path.join(fs.realpathSync(wt), 'sub/out'), path.dirname(fs.realpathSync(wt))]) {
        const r = spawnSync('bash', [path.join(wt, 'tools/release/export-public.sh'), dest, '--name', 'Test', '--email', ALLOWED], { encoding: 'utf8' });
        assert.notEqual(r.status, 0, dest);
        assert.ok(!fs.existsSync(path.join(main, 'newdir')), 'nothing created in the main checkout');
    }
    const ok = spawnSync('bash', [path.join(wt, 'tools/release/export-public.sh'), fresh(), '--name', 'Test', '--email', ALLOWED], { encoding: 'utf8' });
    assert.equal(ok.status, 0, ok.stderr);
});

test('f2: a previous export with uncommitted changes is refused', () => {
    const repo = source({ email: ALLOWED, name: 'Public Person' });
    const dest = fresh();
    assert.equal(run(repo, dest).status, 0);
    fs.writeFileSync(path.join(dest, 'stray.txt'), 'x');
    const r = run(repo, dest);
    assert.notEqual(r.status, 0);
    assert.ok(fs.existsSync(path.join(dest, 'stray.txt')));
});

test('g: a second run into a previous export succeeds and adds one commit', () => {
    const repo = source({ email: ALLOWED, name: 'Public Person' });
    const dest = fresh();
    assert.equal(run(repo, dest).status, 0);
    assert.equal(git(dest, ['rev-list', '--count', 'HEAD']), '1');
    plant(repo, 'docs/new.md', 'more\n');
    const r = run(repo, dest);
    assert.equal(r.status, 0, r.stderr);
    assert.equal(git(dest, ['rev-list', '--count', 'HEAD']), '2');
    assert.ok(fs.existsSync(path.join(dest, 'docs/new.md')));
});

test('h: the script and this test hold none of the real history markers', () => {
    const top = git(here, ['rev-parse', '--show-toplevel']);
    const ids = git(top, ['log', '--all', '--format=%ae%n%ce%n%an%n%cn']).split('\n')
        .filter(s => s && s !== 'noreply@anthropic.com' && s.length >= 4);
    const text = [realScript, fileURLToPath(import.meta.url)].map(f => fs.readFileSync(f, 'latin1').toLowerCase()).join('\n');
    for (const id of ids) {
        const lower = id.toLowerCase();
        if (lower.includes('@') || lower.includes(' ')) assert.ok(!text.includes(lower), 'a history identity appears in the script or test');
    }
});
