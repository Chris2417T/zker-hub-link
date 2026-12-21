'use strict';
// Password-protected download page for the Zker Hub Link APK, meant to sit behind a Cloudflare tunnel
// (README.md). The password gate (site-access.cjs, site-login.css) is reused unchanged from the
// sibling project (F266, commit 55b38a1).
//
// - Refuses to start without a site password, and listens on 127.0.0.1 only (the tunnel connects locally).
// - Serves the newest build, the clean older builds listed on the page, and that one page. Everything else is the gate's sign-in page, 401, or 404.
// - The download link on the signed-in page carries a one-time token (30 minutes, 5 uses), because some
//   in-car browsers hand downloads to a download manager that does not send the sign-in cookie.
// - Writes one JSON line per request to .logs/visits.jsonl (who, when, what happened; never passwords, tokens,
//   cookies or query strings), kept 30 days and at most 5 MB.
// - Stops by itself after APK_SHARE_MINUTES (default 60), so a forgotten tunnel does not stay open.
const http = require('node:http');
const fs = require('node:fs');
const path = require('node:path');
const crypto = require('node:crypto');
const {createSiteAccess} = require('./site-access.cjs');

const HOST = '127.0.0.1';
const PORT = Number(process.env.PORT || 8787);
const AUTH_DIR = process.env.APK_SHARE_AUTH_DIR || path.join(__dirname, '.auth');
const BUILD_DIR = process.env.APK_SHARE_BUILD_DIR || path.join(__dirname, '..', '..', 'app', 'build'); // the override is for tests
const MINUTES = Number(process.env.APK_SHARE_MINUTES || 60);
const LOG_DIR = process.env.APK_SHARE_LOG_DIR || path.join(__dirname, '.logs'); // the override is for tests
const LOG_FILE = path.join(LOG_DIR, 'visits.jsonl');
const LOG_DAYS = 30;
const LOG_MAX_BYTES = 5 * 1024 * 1024;

// Visit log. A failed write or prune warns once and never touches a response.
let logWarned = false;
function logWarn(error) {
  if (logWarned) return;
  logWarned = true;
  console.warn(`Visit log not written (${error.message}); the page keeps working.`);
}
function readLogLines() {
  try { return fs.readFileSync(LOG_FILE, 'utf8').split('\n').filter(Boolean); } catch (error) { if (error.code === 'ENOENT') return []; throw error; }
}
// Written beside the log and renamed over it, so a reader never sees a half-written file.
function replaceLog(text) {
  const temp = LOG_FILE + '.tmp';
  fs.writeFileSync(temp, text);
  fs.renameSync(temp, LOG_FILE);
}
function pruneLog() {
  try {
    const cutoff = Date.now() - LOG_DAYS * 24 * 60 * 60 * 1000;
    const lines = readLogLines();
    const kept = lines.filter(line => { try { return Date.parse(JSON.parse(line).at) >= cutoff; } catch { return false; } });
    if (kept.length !== lines.length) replaceLog(kept.length ? kept.join('\n') + '\n' : '');
  } catch (error) { logWarn(error); }
}
function trimLog() {
  if (fs.statSync(LOG_FILE).size <= LOG_MAX_BYTES) return;
  const lines = readLogLines();
  let bytes = lines.reduce((sum, line) => sum + Buffer.byteLength(line) + 1, 0), drop = 0;
  while (bytes > LOG_MAX_BYTES && drop < lines.length - 1) bytes -= Buffer.byteLength(lines[drop++]) + 1;
  replaceLog(lines.slice(drop).join('\n') + '\n');
}
// What happened, from the route, method and status. Sign-in has no hook in site-access.cjs, so its result is
// read from the status: POST /__site/login answers 303 (signed in) or 401, 403, 429 (refused).
function visitEvent(method, route, status, file) {
  const read = method === 'GET' || method === 'HEAD';
  if (/^\/d\/[^/]*(\/|$)/.test(route) && read) return status === 200 ? 'download' : status === 401 ? 'link-expired' : status === 404 ? 'not-found' : 'other';
  if (route === '/__site/login' && method === 'POST') return status === 303 ? 'signin-ok' : [401, 403, 429].includes(status) ? 'signin-fail' : 'other';
  if (route === '/__site/logout' && method === 'POST' && status === 303) return 'signed-out';
  if (file) return 'download';
  if (route === '/' && read && status === 200) return 'page';
  if (status === 404) return 'not-found';
  if (route === '/__site/login' && read && status === 200) return 'gate';
  if (!route.startsWith('/__site/') && (status === 401 || (status === 303 && read))) return 'gate';
  return 'other';
}
// The path as the router sees it (normalized). It only works out the event and is never written to the log.
function visitRoute(request) {
  try { return new URL(request.url, 'http://localhost').pathname; } catch { return ''; }
}
const headerText = (value, max) => typeof value === 'string' && value ? value.slice(0, max) : null;
function recordVisit(request, response) {
  try {
    const route = visitRoute(request);
    const file = response.visitFile || undefined;
    fs.mkdirSync(LOG_DIR, {recursive: true});
    fs.appendFileSync(LOG_FILE, JSON.stringify({
      at: new Date().toISOString(),
      ip: headerText(request.headers['cf-connecting-ip'], 64) || request.socket.remoteAddress || null,
      country: headerText(request.headers['cf-ipcountry'], 8),
      ua: headerText(request.headers['user-agent'], 300),
      method: request.method, status: response.statusCode,
      event: visitEvent(request.method, route, response.statusCode, file), file,
      done: response.writableFinished ? undefined : false,
    }) + '\n');
    trimLog();
  } catch (error) { logWarn(error); }
}

function fail(message) {
  console.error(message);
  process.exit(1);
}

// The newest release build, as recorded in build-info.json by app/build.sh (without --debug); APK_SHARE_FILE overrides it (tests).
// Read again on every request; null when it can't be read or names something odd.
function buildInfo() {
  if (process.env.APK_SHARE_FILE) return {apk: path.resolve(process.env.APK_SHARE_FILE), label: process.env.APK_SHARE_LABEL || 'unknown version'};
  let info;
  try { info = JSON.parse(fs.readFileSync(path.join(BUILD_DIR, 'build-info.json'), 'utf8')); } catch { info = null; }
  if (!info || typeof info.apk !== 'string' || !/^zker-(?:hub-link|car-probe)-[\w.+-]+\.apk$/.test(info.apk)) return null;
  return {apk: path.join(BUILD_DIR, info.apk), label: String(info.label || info.versionName)};
}
const startInfo = buildInfo();
if (!startInfo) fail('No build found. Build it first: bash app/build.sh');
const startName = path.basename(startInfo.apk);
// Some Android browsers fetch the file and then hand it to the download manager, which fetches it again
const TOKEN_MINUTES = 30;
const TOKEN_MS = TOKEN_MINUTES * 60 * 1000;
const TOKEN_USES = 5;
const MAX_TOKENS = 50;

if (!/^[\w.+-]+\.apk$/.test(startName)) fail(`Unexpected APK file name: ${startName}`);
if (!fs.existsSync(startInfo.apk)) fail(`APK not found: ${startInfo.apk}\nBuild it first: bash app/build.sh`);
if (!Number.isFinite(MINUTES) || MINUTES <= 0 || MINUTES > 24 * 60) fail('APK_SHARE_MINUTES must be between 1 and 1440.');
// Behind cloudflared the request arrives from 127.0.0.1 with X-Forwarded-Proto and CF-Connecting-IP,
// so the cookie becomes __Host-/Secure and the lockout counts per real visitor.
const gate = createSiteAccess(AUTH_DIR, {trustedHttpsProxy: true});
if (!gate.enabled) fail('This download page needs a site password. Run: node tools/apk-share/site-password.cjs set');

const digest = value => crypto.createHash('sha256').update(value).digest('hex');
const builtText = date => date.toISOString().slice(0, 16).replace('T', ' ');
// SHA-256 per file, kept with the size and mtime it was taken at; a file is hashed again only when either changes.
// APK_SHARE_LOG_HASH (tests) prints a line per hash taken.
const hashes = new Map(); // file path -> {bytes, mtimeMs, sha256}
function sha256Of(file, stat) {
  const known = hashes.get(file);
  if (known && known.bytes === stat.size && known.mtimeMs === stat.mtimeMs) return known.sha256;
  const sha256 = digest(fs.readFileSync(file));
  if (process.env.APK_SHARE_LOG_HASH) console.log(`hashed ${path.basename(file)}`);
  hashes.set(file, {bytes: stat.size, mtimeMs: stat.mtimeMs, sha256});
  return sha256;
}
function describe(file) {
  const stat = fs.statSync(file);
  if (!stat.isFile()) throw new Error('not a file');
  return {name: path.basename(file), file, stat, bytes: stat.size, built: stat.mtime};
}
const withSha256 = entry => ({...entry, sha256: sha256Of(entry.file, entry.stat)});
// Clean older builds. Dirty builds, aligned/unsigned.apk and .idsig files never match.
const MAX_OLDER = 20;
const CLEAN_BUILD = /^zker-(?:hub-link|car-probe)-(\d+\.\d+\.\d+)-(\d+)(?:-debug)?\.apk$/;
const versionParts = version => version.split('.').map(Number);
function compareVersions(a, b) {
  const x = versionParts(a), y = versionParts(b);
  for (let i = 0; i < 3; i++) if (x[i] !== y[i]) return x[i] - y[i];
  return 0;
}
function olderBuilds(newestName) {
  if (process.env.APK_SHARE_FILE) return {shown: [], total: 0};
  let entries;
  try { entries = fs.readdirSync(BUILD_DIR, {withFileTypes: true}); } catch { return {shown: [], total: 0}; }
  const found = [];
  for (const entry of entries) {
    const match = CLEAN_BUILD.exec(entry.name);
    if (!match || !entry.isFile() || entry.name === newestName) continue;
    try {
      found.push({...describe(path.join(BUILD_DIR, entry.name)), version: match[1], build: Number(match[2])});
    } catch { /* deleted or unreadable since listing: skip it */ }
  }
  const isDebug = name => (name.endsWith('-debug.apk') ? 1 : 0);
  found.sort((a, b) => b.build - a.build || compareVersions(b.version, a.version) || isDebug(a.name) - isDebug(b.name) || (a.name < b.name ? 1 : a.name > b.name ? -1 : 0));
  const shown = [];
  for (const build of found.slice(0, MAX_OLDER)) { try { shown.push(withSha256(build)); } catch { /* unreadable: skip it */ } }
  return {shown, total: found.length};
}
const tokens = new Map(); // sha256(token) -> {expires, uses}
const escapeHtml = value => String(value).replace(/[&<>"']/g, ch => ({'&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;', "'": '&#39;'}[ch]));
// What the page shows and what can be downloaded, taken fresh for every request; null when there is no build.
// `files` holds the only servable names, looked up by exact name; no request text ever becomes a path.
function currentBuilds() {
  const info = buildInfo();
  if (!info) return null;
  let newest;
  try { newest = {...withSha256(describe(info.apk)), label: info.label}; } catch { return null; }
  if (!/^[\w.+-]+\.apk$/.test(newest.name)) return null;
  const older = olderBuilds(newest.name);
  const files = new Map([[newest.name, newest]]);
  for (const build of older.shown) files.set(build.name, build);
  const keep = new Set([...files.values()].map(entry => entry.file));
  for (const file of hashes.keys()) if (!keep.has(file)) hashes.delete(file);
  return {newest, older, files};
}

function issueToken() {
  const now = Date.now();
  for (const [key, value] of tokens) if (value.expires <= now || value.uses <= 0) tokens.delete(key);
  while (tokens.size >= MAX_TOKENS) tokens.delete(tokens.keys().next().value);
  const token = crypto.randomBytes(32).toString('base64url');
  tokens.set(digest(token), {expires: now + TOKEN_MS, uses: TOKEN_USES});
  return token;
}

// Is the token good right now? Does not use it up.
function tokenValid(token) {
  const entry = tokens.get(digest(token));
  return Boolean(entry && entry.expires > Date.now() && entry.uses > 0);
}

function useToken(token) {
  const key = digest(token), entry = tokens.get(key);
  if (!entry || entry.expires <= Date.now() || entry.uses <= 0) { tokens.delete(key); return false; }
  entry.uses -= 1;
  return true;
}

const lockedHeaders = {
  'X-Content-Type-Options': 'nosniff', 'X-Frame-Options': 'DENY', 'Referrer-Policy': 'no-referrer',
  'X-Robots-Tag': 'noindex, nofollow, noarchive', 'Cache-Control': 'private, no-store',
};

function notFound(response) {
  response.writeHead(404, {...lockedHeaders, 'Content-Type': 'text/plain; charset=utf-8'});
  response.end('Not found.');
}

function sendApk(request, response, entry) {
  // A file deleted since the listing is a 404, not a crash
  fs.stat(entry.file, (error, stat) => {
    if (error || !stat.isFile()) return notFound(response);
    response.visitFile = entry.name;
    response.writeHead(200, {
      ...lockedHeaders,
      'Content-Type': 'application/vnd.android.package-archive',
      'Content-Length': String(stat.size),
      'Content-Disposition': `attachment; filename="${entry.name}"`,
    });
    if (request.method === 'HEAD') { response.end(); return; }
    const stream = fs.createReadStream(entry.file);
    stream.on('error', () => response.destroy());
    stream.pipe(response);
  });
}

function olderSection(older, token) {
  if (older.shown.length === 0) return '';
  const count = older.total > older.shown.length ? `${older.shown.length} of ${older.total}` : String(older.shown.length);
  const items = older.shown.map(build => {
    const tag = build.name.endsWith('-debug.apk') ? ' (debug)' : '';
    return `<li><p class="build-title">Version ${escapeHtml(build.version)}, build ${build.build}${tag}</p><p class="build-meta">${(build.bytes / 1024).toFixed(0)} KB, built ${builtText(build.built)} UTC</p><p class="build-hash"><code>${build.sha256.match(/.{8}/g).join(' ')}</code></p><a class="build-link" href="/d/${token}/${escapeHtml(build.name)}">Download</a></li>`;
  });
  return `
<details class="older"><summary>Older builds (${count})</summary><ul class="builds">${items.join('')}</ul></details>`;
}

function landing(response, current) {
  const head = '<!doctype html><html lang="en"><head><meta charset="utf-8"><meta name="viewport" content="width=device-width, initial-scale=1"><meta name="robots" content="noindex, nofollow"><title>Download</title><link rel="stylesheet" href="/__site/login.css"></head>';
  const signOut = '<form method="get" action="/__site/logout"><button type="submit">Sign out</button></form></main></body></html>';
  response.writeHead(200, {
    ...lockedHeaders, 'Content-Type': 'text/html; charset=utf-8',
    'Content-Security-Policy': "default-src 'none'; style-src 'self'; form-action 'self'; frame-ancestors 'none'; base-uri 'none'",
  });
  if (!current) {
    response.end(`${head}
<body><main class="gate"><h1>Zker Hub Link</h1><p class="lead">No build available. Build it first, then reload this page.</p>
${signOut}`);
    return;
  }
  const {newest, older} = current, token = issueToken(), size = (newest.bytes / 1024).toFixed(0);
  response.end(`${head}
<body><main class="gate"><h1>Zker Hub Link</h1><p class="lead">Read-only app for the car screen. Version ${escapeHtml(newest.label)}, ${size} KB, built ${builtText(newest.built)} UTC.</p>
<form method="get" action="/d/${token}/${newest.name}"><button type="submit">Download ${newest.name}</button></form>
<p class="lead">The button works for ${TOKEN_MINUTES} minutes. If it stops working, reload this page.</p>
<p class="lead">SHA-256: <code>${newest.sha256.match(/.{8}/g).join(' ')}</code></p>${olderSection(older, token)}
${signOut}`);
}

const CHARGE_CARD_FILE = path.join(__dirname, '..', '..', 'docs', 'charge-card', 'index.html');
// Temporary local test route for Share QR — set APK_SHARE_CHARGE_CARD=0 or remove once GitHub Pages is live
const SERVE_CHARGE_CARD = process.env.APK_SHARE_CHARGE_CARD !== '0';

const server = http.createServer(async (request, response) => {
  response.on('close', () => recordVisit(request, response));
  try {
    const url = new URL(request.url, 'http://localhost');
    if (SERVE_CHARGE_CARD && (url.pathname === '/charge-card' || url.pathname === '/charge-card/') && (request.method === 'GET' || request.method === 'HEAD')) {
      return fs.readFile(CHARGE_CARD_FILE, (error, data) => {
        if (error) return notFound(response);
        response.writeHead(200, {
          ...lockedHeaders,
          'Content-Type': 'text/html; charset=utf-8',
          'Content-Length': String(data.length),
        });
        if (request.method === 'HEAD') return response.end();
        response.end(data);
      });
    }
    // One-time download links work without the cookie (see the header comment)
    const link = /^\/d\/([A-Za-z0-9_-]{43})\/([^/]+)$/.exec(url.pathname);
    if (link && (request.method === 'GET' || request.method === 'HEAD')) {
      const current = currentBuilds();
      if (!current) return notFound(response);
      const entry = current.files.get(link[2]);
      // A valid link for a name that is not listed (any more) is a 404 and does not use the link up
      if (!entry && tokenValid(link[1])) return notFound(response);
      if (entry && useToken(link[1])) {
        console.log(`${new Date().toISOString()} download (${request.method})`);
        return sendApk(request, response, entry);
      }
      response.writeHead(401, {...lockedHeaders, 'Content-Type': 'text/plain; charset=utf-8'});
      return response.end('This download link has expired or been used up. Reload the download page for a new one.');
    }
    if (await gate.guard(request, response, url)) return;
    // Signed in from here on
    if (request.method !== 'GET' && request.method !== 'HEAD') { response.writeHead(405, {Allow: 'GET, HEAD'}); return response.end(); }
    const current = currentBuilds();
    if (url.pathname === '/') return landing(response, current);
    const entry = current && current.files.get(url.pathname.slice(1));
    if (entry) return sendApk(request, response, entry);
    notFound(response);
  } catch (error) {
    if (!response.headersSent) response.writeHead(500, {'Content-Type': 'text/plain; charset=utf-8'});
    response.end('Server error.');
    console.error(error.message);
  }
});

pruneLog();
setInterval(pruneLog, 24 * 60 * 60 * 1000).unref();
server.listen(PORT, HOST, () => {
  console.log(`Zker Hub Link download page on http://${HOST}:${server.address().port}/ (site password gate: ON)`);
  const first = currentBuilds();
  if (first) console.log(`APK ${first.newest.name} (${first.newest.label}), ${first.newest.bytes} bytes, SHA-256 ${first.newest.sha256}`);
  console.log(`Stops by itself in ${MINUTES} minute(s). Tunnel it with: cloudflared tunnel --url http://${HOST}:${server.address().port}`);
});
setTimeout(() => {
  console.log('Time limit reached; stopping. Stop the tunnel too.');
  server.close();
  process.exit(0);
}, MINUTES * 60 * 1000).unref();
