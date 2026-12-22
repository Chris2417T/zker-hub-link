// publish.sh: every check refuses, a wrong typed version stops before any push, dry-run never pushes or releases, the real
// path pushes then releases. Throwaway repos; fake `git push` and `gh` on PATH log to calls.log. Never touches GitHub.
// Run: node --test tools/release/publish.test.mjs
import test from 'node:test';
import assert from 'node:assert/strict';
import fs from 'node:fs';
import os from 'node:os';
import path from 'node:path';
import crypto from 'node:crypto';
import { spawnSync } from 'node:child_process';
import { fileURLToPath } from 'node:url';

const here = path.dirname(fileURLToPath(import.meta.url));
const script = path.resolve(here, 'publish.sh');
const V = '1.2.3';
const APK = `zker-${V}.apk`;
const tmp = () => fs.mkdtempSync(path.join(os.tmpdir(), 'publish-test-'));
const run = (cmd, args, opts = {}) => spawnSync(cmd, args, { encoding: 'utf8', ...opts });
const git = (cwd, args) => { const r = run('git', args, { cwd }); assert.equal(r.status, 0, r.stderr); return r.stdout.trim(); };

// A source repo with the script, a fake export-public.sh, a build, a changelog; fake git/gh on PATH.
function setup({ mutate = () => {}, ghAuth = true, releaseExists = false } = {}) {
    const repo = tmp();
    const bin = tmp();
    git(repo, ['init', '-q', '-b', 'main']);
    fs.mkdirSync(path.join(repo, 'tools/release'), { recursive: true });
    fs.mkdirSync(path.join(repo, 'app/res/raw'), { recursive: true });
    fs.mkdirSync(path.join(repo, 'app/build'), { recursive: true });
    fs.copyFileSync(script, path.join(repo, 'tools/release/publish.sh'));
    fs.writeFileSync(path.join(repo, 'tools/release/export-public.sh'),
        '#!/usr/bin/env bash\necho "export $*" >> "$CALLS"\nmkdir -p "$1"\n');
    fs.writeFileSync(path.join(repo, 'app/version.properties'), `versionName=${V}\n`);
    fs.writeFileSync(path.join(repo, 'app/res/raw/changelog.txt'),
        `## ${V}\nFixed\n- a thing\n\n## 1.2.2\nOld\n- older\n`);
    fs.writeFileSync(path.join(repo, 'app/build', APK), 'apk-bytes');
    fs.writeFileSync(path.join(repo, '.gitignore'), 'app/build/\n');
    git(repo, ['add', '-A']);
    git(repo, ['-c', 'user.name=t', '-c', 'user.email=t@example.test', 'commit', '-q', '-m', 'first']);
    const head = git(repo, ['rev-parse', 'HEAD']);
    const info = {
        versionName: V, commit: head.slice(0, 7), dirty: false, debuggable: false, apk: APK, bytes: 9,
        sha256: crypto.createHash('sha256').update('apk-bytes').digest('hex'),
    };
    const writeInfo = (o) => fs.writeFileSync(path.join(repo, 'app/build/build-info.json'), JSON.stringify(o, null, 4));
    writeInfo(info);
    // fake gh: logs, and answers auth / release view from env
    fs.writeFileSync(path.join(bin, 'gh'),
        '#!/usr/bin/env bash\necho "gh $*" >> "$CALLS"\n' +
        '[ "$1 $2" = "auth status" ] && exit "${FAKE_AUTH:-0}"\n' +
        '[ "$1 $2" = "release view" ] && exit "${FAKE_VIEW:-1}"\nexit 0\n', { mode: 0o755 });
    // fake git: swallows push, passes everything else to the real git
    const realGit = run('which', ['git']).stdout.trim();
    fs.writeFileSync(path.join(bin, 'git'),
        `#!/usr/bin/env bash\nfor a in "$@"; do if [ "$a" = push ]; then echo "git $*" >> "$CALLS"; exit 0; fi; done\nexec ${realGit} "$@"\n`,
        { mode: 0o755 });
    mutate({ repo, info, writeInfo, head });
    const calls = path.join(bin, 'calls.log');
    fs.writeFileSync(calls, '');
    const env = { ...process.env, PATH: `${bin}:${process.env.PATH}`, CALLS: calls,
        FAKE_AUTH: ghAuth ? '0' : '1', FAKE_VIEW: releaseExists ? '0' : '1' };
    const publish = (args = [], input = '') =>
        run('bash', [path.join(repo, 'tools/release/publish.sh'), ...args], { env, input });
    const log = () => fs.readFileSync(calls, 'utf8').split('\n').filter(Boolean);
    return { repo, publish, log };
}

const refuses = (name, opts, pattern) => test(`refuses: ${name}`, () => {
    const s = setup(opts);
    const r = s.publish(['--dest', tmp()], `${V}\n`);
    assert.notEqual(r.status, 0);
    assert.match(r.stderr, pattern);
    assert.deepEqual(s.log().filter((l) => /^(export|git)/.test(l) || l.startsWith('gh release create')), []);
});

refuses('a dirty work tree', { mutate: ({ repo }) => fs.writeFileSync(path.join(repo, 'stray'), 'x') }, /dirty/);
refuses('no build-info', { mutate: ({ repo }) => fs.rmSync(path.join(repo, 'app/build/build-info.json')) }, /missing/);
refuses('build of another commit', { mutate: ({ info, writeInfo }) => writeInfo({ ...info, commit: 'abcdef0' }) }, /commit/);
refuses('a dirty build', { mutate: ({ info, writeInfo }) => writeInfo({ ...info, dirty: true }) }, /dirty/);
refuses('a debuggable build', { mutate: ({ info, writeInfo }) => writeInfo({ ...info, debuggable: true }) }, /debuggable/);
refuses('missing debuggable field', { mutate: ({ info, writeInfo }) => { const { debuggable, ...rest } = info; writeInfo(rest); } }, /debuggable/);
refuses('a -debug.apk filename', {
    mutate: ({ repo, info, writeInfo }) => {
        const dbg = `zker-${V}-debug.apk`;
        fs.writeFileSync(path.join(repo, 'app/build', dbg), 'apk-bytes');
        writeInfo({ ...info, apk: dbg });
    },
}, /debug build/);
refuses('AndroidManifest.xml with debuggable=true', {
    mutate: ({ repo, info, writeInfo }) => {
        fs.writeFileSync(path.join(repo, 'app/AndroidManifest.xml'), '<manifest><application android:debuggable="true"/></manifest>\n');
        git(repo, ['add', '-A']);
        git(repo, ['-c', 'user.name=t', '-c', 'user.email=t@example.test', 'commit', '-q', '-m', 'manifest']);
        writeInfo({ ...info, commit: git(repo, ['rev-parse', '--short=7', 'HEAD']) });
    },
}, /debuggable="true"/);
refuses('a missing APK', { mutate: ({ repo }) => fs.rmSync(path.join(repo, 'app/build', APK)) }, /not in app\/build/);
refuses('a wrong sha256', { mutate: ({ info, writeInfo }) => writeInfo({ ...info, sha256: '0'.repeat(64) }) }, /sha256/);
refuses('a build of another version', { mutate: ({ info, writeInfo }) => writeInfo({ ...info, versionName: '9.9.9' }) }, /version/);
refuses('no changelog section', {
    mutate: ({ repo }) => {
        fs.writeFileSync(path.join(repo, 'app/res/raw/changelog.txt'), '## 1.2.2\nOld\n');
        git(repo, ['add', '-A']);
        git(repo, ['-c', 'user.name=t', '-c', 'user.email=t@example.test', 'commit', '-q', '-m', 'c']);
        const info = JSON.parse(fs.readFileSync(path.join(repo, 'app/build/build-info.json'), 'utf8'));
        info.commit = git(repo, ['rev-parse', '--short=7', 'HEAD']);
        fs.writeFileSync(path.join(repo, 'app/build/build-info.json'), JSON.stringify(info));
    },
}, /changelog/);
refuses('gh not logged in', { ghAuth: false }, /not logged in/);
refuses('the release already exists', { releaseExists: true }, /already exists/);

test('a wrong typed version stops before any export or push', () => {
    const s = setup();
    const r = s.publish(['--dest', tmp()], 'nope\n');
    assert.notEqual(r.status, 0);
    assert.deepEqual(s.log().filter((l) => /^(export|git)/.test(l) || l.startsWith('gh release create')), []);
});

test('dry-run exports to a temporary folder, asks nothing, never pushes or releases', () => {
    const s = setup();
    const dest = path.join(tmp(), 'public');
    const r = s.publish(['--dry-run', '--dest', dest]);
    assert.equal(r.status, 0, r.stderr);
    assert.match(r.stdout, /Would run: git -C .* push origin main/);
    assert.match(r.stdout, /Would run: gh release create v1\.2\.3/);
    const log = s.log();
    assert.equal(log.filter((l) => l.startsWith('export')).length, 1);
    assert.ok(!log.find((l) => l.startsWith('export')).includes(dest));
    assert.deepEqual(log.filter((l) => l.startsWith('git ') || l.startsWith('gh release create')), []);
    assert.equal(fs.existsSync(dest), false);
});

test('the real path exports, pushes, then creates the release', () => {
    const s = setup();
    const dest = path.join(tmp(), 'public');
    const r = s.publish(['--dest', dest], `${V}\n`);
    assert.equal(r.status, 0, r.stderr);
    const log = s.log().filter((l) => !l.startsWith('gh auth') && !l.startsWith('gh release view'));
    assert.equal(log.length, 3, log.join('\n'));
    assert.match(log[0], new RegExp(`^export ${dest} --name tcmean --email 5118651\\+tcmean@users\\.noreply\\.github\\.com --message Zker Hub Link ${V}$`));
    assert.equal(log[1], `git -C ${dest} push origin main`);
    assert.match(log[2], new RegExp(`^gh release create v${V} .*/app/build/${APK} --repo tcmean/zker-hub-link --title Zker Hub Link ${V} --notes-file \\S+ --target main$`));
});

test('--no-release pushes but creates no release', () => {
    const s = setup({ releaseExists: true });
    const dest = path.join(tmp(), 'public');
    const r = s.publish(['--dest', dest, '--no-release'], `${V}\n`);
    assert.equal(r.status, 0, r.stderr);
    const log = s.log();
    assert.ok(log.includes(`git -C ${dest} push origin main`));
    assert.equal(log.filter((l) => l.startsWith('gh release create')).length, 0);
});

// ---- F8: build-info.json (release) vs build-info-debug.json (--debug) ----
test('F8: release then debug on same commit -> dry-run passes, names release APK, notes debug APK not published', () => {
    const dbg = `zker-hub-link-${V}-1020300-debug.apk`;
    const s = setup({
        mutate: ({ repo, head }) => {
            fs.writeFileSync(path.join(repo, 'app/build', dbg), 'debug-bytes');
            fs.writeFileSync(path.join(repo, 'app/build/build-info-debug.json'), JSON.stringify({
                versionName: V, commit: head.slice(0, 7), dirty: false, debuggable: true, apk: dbg, bytes: 11,
                sha256: crypto.createHash('sha256').update('debug-bytes').digest('hex'),
            }, null, 4));
        },
    });
    const r = s.publish(['--dry-run', '--dest', path.join(tmp(), 'public')]);
    assert.equal(r.status, 0, r.stderr);
    assert.match(r.stdout, new RegExp(`Note: debug APK\\(s\\) found in app/build \\(${dbg}\\) — not published\\.`));
    assert.match(r.stdout, new RegExp(`Dry run: checks and export passed.*${APK}`));
    assert.ok(!r.stdout.includes(`gh release create v${V} ${dbg}`));
});

test('F8: debug then release on same commit -> dry-run passes and names release APK', () => {
    const dbg = `zker-hub-link-${V}-1020300-debug.apk`;
    const s = setup({
        mutate: ({ repo, info, writeInfo, head }) => {
            fs.writeFileSync(path.join(repo, 'app/build', dbg), 'debug-bytes');
            fs.writeFileSync(path.join(repo, 'app/build/build-info-debug.json'), JSON.stringify({
                versionName: V, commit: head.slice(0, 7), dirty: false, debuggable: true, apk: dbg, bytes: 11,
                sha256: crypto.createHash('sha256').update('debug-bytes').digest('hex'),
            }, null, 4));
            writeInfo(info);
        },
    });
    const r = s.publish(['--dry-run', '--dest', path.join(tmp(), 'public')]);
    assert.equal(r.status, 0, r.stderr);
    assert.match(r.stdout, new RegExp(`Dry run: checks and export passed.*${APK}`));
});

refuses('F8: only a debug build exists -> refuses and says to build without --debug', {
    mutate: ({ repo, head }) => {
        fs.rmSync(path.join(repo, 'app/build/build-info.json'));
        const dbg = `zker-hub-link-${V}-1020300-debug.apk`;
        fs.writeFileSync(path.join(repo, 'app/build', dbg), 'debug-bytes');
        fs.writeFileSync(path.join(repo, 'app/build/build-info-debug.json'), JSON.stringify({
            versionName: V, commit: head.slice(0, 7), dirty: false, debuggable: true, apk: dbg, bytes: 11,
            sha256: crypto.createHash('sha256').update('debug-bytes').digest('hex'),
        }, null, 4));
    },
}, /without --debug/);

refuses('F8: stale release build plus HEAD debug build -> refuses on commit mismatch', {
    mutate: ({ repo, info, writeInfo, head }) => {
        writeInfo({ ...info, commit: 'abcdef0' });
        const dbg = `zker-hub-link-${V}-1020300-debug.apk`;
        fs.writeFileSync(path.join(repo, 'app/build', dbg), 'debug-bytes');
        fs.writeFileSync(path.join(repo, 'app/build/build-info-debug.json'), JSON.stringify({
            versionName: V, commit: head.slice(0, 7), dirty: false, debuggable: true, apk: dbg, bytes: 11,
            sha256: crypto.createHash('sha256').update('debug-bytes').digest('hex'),
        }, null, 4));
    },
}, /commit/);
