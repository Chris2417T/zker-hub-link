'use strict';
// Site-wide password gate (F266). When a site password is configured, every
// request except the sign-in page itself is refused until the browser holds a
// valid session cookie, so pages, scripts, artwork and APIs reveal nothing.
const fs = require('node:fs');
const path = require('node:path');
const crypto = require('node:crypto');

const COOKIE_SECURE = '__Host-site_session';
const COOKIE_PLAIN = 'site_session';
const GATE_PREFIX = '/__site/';
const MIN_PASSWORD = 10;
const MAX_PASSWORD = 256;
const SCRYPT = {N: 32768, r: 8, p: 1, maxmem: 64 * 1024 * 1024};
const SHORT_SESSION = 12 * 60 * 60 * 1000;
const LONG_SESSION = 30 * 24 * 60 * 60 * 1000;
const MAX_SESSIONS = 200;
const digest = value => crypto.createHash('sha256').update(value).digest('hex');
const loopback = address => address === '127.0.0.1' || address === '::1' || address === '::ffff:127.0.0.1';
const files = authDirectory => ({config: path.join(authDirectory, 'site-password.json'), sessions: path.join(authDirectory, 'site-sessions.json')});

function writePrivate(file, data) {
  fs.mkdirSync(path.dirname(file), {recursive: true});
  const temporary = file + '.' + crypto.randomUUID() + '.tmp';
  try { fs.writeFileSync(temporary, JSON.stringify(data), {mode: 0o600}); fs.renameSync(temporary, file); }
  finally { try { fs.unlinkSync(temporary); } catch {} }
}
function readJson(file) {
  try { return JSON.parse(fs.readFileSync(file, 'utf8')); }
  catch (error) { if (error.code === 'ENOENT') return null; throw error; }
}
function validConfig(config) {
  return !!config && config.version === 1 && /^[a-f0-9]{32}$/.test(config.salt) && /^[a-f0-9]{64}$/.test(config.hash) && Number.isInteger(config.epoch);
}
function hashPassword(password, salt) {
  return crypto.scryptSync(password, Buffer.from(salt, 'hex'), 32, SCRYPT).toString('hex');
}
// Sign-in hashing runs off the main thread so other players are not paused.
function hashPasswordAsync(password, salt) {
  return new Promise((resolve, reject) => crypto.scrypt(password, Buffer.from(salt, 'hex'), 32, SCRYPT, (error, key) => error ? reject(error) : resolve(key.toString('hex'))));
}
function checkPasswordStrength(password) {
  if (typeof password !== 'string' || password.length < MIN_PASSWORD) return `Use at least ${MIN_PASSWORD} characters (a passphrase of several words is best).`;
  if (password.length > MAX_PASSWORD) return `Use at most ${MAX_PASSWORD} characters.`;
  if (/^(.)\1+$/.test(password)) return 'Do not repeat a single character.';
  return null;
}
// Used by the command-line tool. Changing the password signs every device out.
function setSitePassword(authDirectory, password) {
  const problem = checkPasswordStrength(password);
  if (problem) throw new Error(problem);
  const {config: configFile, sessions: sessionFile} = files(authDirectory);
  const previous = readJson(configFile);
  const salt = crypto.randomBytes(16).toString('hex');
  writePrivate(configFile, {version: 1, salt, hash: hashPassword(password, salt), epoch: (validConfig(previous) ? previous.epoch : 0) + 1, updatedAt: new Date().toISOString()});
  writePrivate(sessionFile, {sessions: {}});
}
function signOutEverywhere(authDirectory) {
  const {config: configFile, sessions: sessionFile} = files(authDirectory);
  const config = readJson(configFile);
  if (!validConfig(config)) throw new Error('No site password is configured.');
  writePrivate(configFile, {...config, epoch: config.epoch + 1, updatedAt: new Date().toISOString()});
  writePrivate(sessionFile, {sessions: {}});
}
function removeSitePassword(authDirectory) {
  const {config: configFile, sessions: sessionFile} = files(authDirectory);
  for (const file of [configFile, sessionFile]) { try { fs.unlinkSync(file); } catch (error) { if (error.code !== 'ENOENT') throw error; } }
}

function createSiteAccess(authDirectory, options = {}) {
  const now = options.now || Date.now;
  const trustedHttpsProxy = options.trustedHttpsProxy === true;
  const {config: configFile, sessions: sessionFile} = files(authDirectory);
  let config = readJson(configFile);
  if (config !== null && !validConfig(config)) throw new Error('The site password file is damaged. Run "node site-password.cjs set" to replace it.');
  const enabled = config !== null;
  const stored = enabled ? readJson(sessionFile) : null;
  const sessions = new Map(Object.entries(stored?.sessions || {}).filter(([key, value]) => /^[a-f0-9]{64}$/.test(key) && value && Number.isFinite(value.expires) && value.epoch === config.epoch && value.expires > now()));
  const attempts = new Map();
  // Ten wrong passwords per address per 15 minutes; a higher global ceiling
  // limits distributed guessing without letting one address lock out the owner.
  const throttles = [['network', 10, 15 * 60 * 1000], ['global', 200, 15 * 60 * 1000]];

  // The configuration file is the source of truth; re-reading it lets
  // "sign-out-all" or a password change take effect without a restart.
  function currentConfig() {
    try {
      const latest = readJson(configFile);
      if (validConfig(latest) && latest.epoch !== config.epoch) { config = latest; sessions.clear(); persist(); }
    } catch {}
    return config;
  }
  function persist() {
    for (const [key, value] of sessions) if (value.expires <= now()) sessions.delete(key);
    writePrivate(sessionFile, {sessions: Object.fromEntries(sessions)});
  }
  function secureTransport(request) {
    if (request.socket.encrypted) return true;
    return trustedHttpsProxy && loopback(request.socket.remoteAddress) && request.headers['x-forwarded-proto'] === 'https';
  }
  function clientKey(request) {
    const forwarded = trustedHttpsProxy && loopback(request.socket.remoteAddress) ? request.headers['cf-connecting-ip'] : null;
    return digest(typeof forwarded === 'string' && forwarded.length < 64 ? forwarded : (request.socket.remoteAddress || 'unknown'));
  }
  function cookies(request) {
    const result = {};
    for (const part of String(request.headers.cookie || '').split(';')) {
      const index = part.indexOf('=');
      if (index > 0) result[part.slice(0, index).trim()] = part.slice(index + 1).trim();
    }
    return result;
  }
  function sessionKey(request) {
    const jar = cookies(request), token = jar[COOKIE_SECURE] || jar[COOKIE_PLAIN];
    return typeof token === 'string' && /^[A-Za-z0-9_-]{43}$/.test(token) ? digest(token) : null;
  }
  function signedIn(request) {
    const key = sessionKey(request);
    if (!key) return false;
    const entry = sessions.get(key), active = currentConfig();
    if (!entry || entry.expires <= now() || entry.epoch !== active.epoch) { if (entry) { sessions.delete(key); persist(); } return false; }
    return true;
  }
  function cookieHeader(request, token, maxAgeSeconds) {
    const secure = secureTransport(request);
    const attributes = [`${secure ? COOKIE_SECURE : COOKIE_PLAIN}=${token}`, 'Path=/', 'HttpOnly', 'SameSite=Strict'];
    if (secure) attributes.push('Secure');
    if (maxAgeSeconds !== null) attributes.push(`Max-Age=${maxAgeSeconds}`);
    return attributes.join('; ');
  }
  function clearCookies() {
    return [`${COOKIE_SECURE}=; Path=/; HttpOnly; SameSite=Strict; Secure; Max-Age=0`, `${COOKIE_PLAIN}=; Path=/; HttpOnly; SameSite=Strict; Max-Age=0`];
  }
  function retryAfter(request) {
    const time = now(), keys = {network: clientKey(request), global: 'global'};
    let wait = 0;
    for (const [kind, max, window] of throttles) {
      const id = kind + ':' + keys[kind], bucket = attempts.get(id);
      if (bucket && time - bucket.start < window && bucket.count >= max) wait = Math.max(wait, window - (time - bucket.start));
    }
    return Math.ceil(wait / 1000);
  }
  function recordFailure(request) {
    const time = now(), keys = {network: clientKey(request), global: 'global'};
    for (const [kind, , window] of throttles) {
      const id = kind + ':' + keys[kind], bucket = attempts.get(id);
      if (!bucket || time - bucket.start >= window) attempts.set(id, {start: time, count: 1}); else bucket.count++;
    }
    if (attempts.size > 5000) attempts.clear();
  }
  function safeNext(value) {
    return typeof value === 'string' && /^\/(?!\/)[^\\\s]*$/.test(value) && !value.startsWith(GATE_PREFIX) && value.length < 512 ? value : '/';
  }
  function gateHeaders(response, status, extra = {}) {
    response.writeHead(status, {
      'Content-Type': 'text/html; charset=utf-8', 'Cache-Control': 'no-store', 'Pragma': 'no-cache',
      // same-origin (not no-referrer) so the browser still sends a real Origin with the sign-in form.
      'X-Content-Type-Options': 'nosniff', 'X-Frame-Options': 'DENY', 'Referrer-Policy': 'same-origin', 'X-Robots-Tag': 'noindex, nofollow',
      'Content-Security-Policy': "default-src 'none'; style-src 'self'; form-action 'self'; frame-ancestors 'none'; base-uri 'none'",
      ...extra
    });
  }
  const escapeHtml = value => String(value).replace(/[&<>"']/g, ch => ({'&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;', "'": '&#39;'}[ch]));
  function page(response, status, {message = '', next = '/', extra = {}, signOut = false} = {}) {
    gateHeaders(response, status, extra);
    const form = signOut
      ? `<form method="post" action="${GATE_PREFIX}logout"><button type="submit">Sign out of this device</button></form>`
      : `<form method="post" action="${GATE_PREFIX}login" autocomplete="on">
      <input type="hidden" name="next" value="${escapeHtml(next)}">
      <input type="text" name="username" value="site" autocomplete="username" hidden>
      <label for="password">Password</label>
      <input id="password" name="password" type="password" autocomplete="current-password" required minlength="1" maxlength="${MAX_PASSWORD}" autofocus aria-describedby="status">
      <label class="remember"><input type="checkbox" name="remember" value="1"> Keep me signed in on this device for 30 days</label>
      <button type="submit">Enter</button>
    </form>`;
    response.end(`<!doctype html><html lang="en"><head><meta charset="utf-8"><meta name="viewport" content="width=device-width, initial-scale=1"><meta name="robots" content="noindex, nofollow"><title>Private</title><link rel="stylesheet" href="${GATE_PREFIX}login.css"></head>
<body><main class="gate"><h1>Private site</h1><p class="lead">Enter the password to continue.</p>
<p id="status" class="status" role="alert">${escapeHtml(message)}</p>${form}</main></body></html>`);
  }
  function stylesheet(response) {
    response.writeHead(200, {'Content-Type': 'text/css; charset=utf-8', 'Cache-Control': 'no-store', 'X-Content-Type-Options': 'nosniff'});
    response.end(fs.readFileSync(path.join(__dirname, 'site-login.css')));
  }
  async function formBody(request) {
    if (!/^application\/x-www-form-urlencoded(?:\s*;|$)/i.test(request.headers['content-type'] || '')) return null;
    let size = 0; const parts = [];
    for await (const part of request) { size += part.length; if (size > 2048) return null; parts.push(part); }
    return new URLSearchParams(Buffer.concat(parts).toString('utf8'));
  }
  function sameOrigin(request) {
    // Modern browsers state where a request came from; trust that first.
    const site = request.headers['sec-fetch-site'];
    if (typeof site === 'string') return site === 'same-origin' || site === 'none';
    const origin = request.headers.origin;
    if (!origin || origin === 'null') return origin !== 'null';
    try { return new URL(origin).host === request.headers.host; } catch { return false; }
  }
  async function login(request, response) {
    const wait = retryAfter(request);
    if (wait > 0) return page(response, 429, {message: `Too many attempts. Try again in ${Math.ceil(wait / 60)} minute(s).`, extra: {'Retry-After': String(wait)}});
    if (!sameOrigin(request)) return page(response, 403, {message: 'Sign in from this site’s own page.'});
    const form = await formBody(request);
    const password = form?.get('password'), next = safeNext(form?.get('next'));
    const active = currentConfig();
    const candidate = await hashPasswordAsync(typeof password === 'string' && password.length <= MAX_PASSWORD ? password : '', active.salt);
    const valid = typeof password === 'string' && password.length > 0 && password.length <= MAX_PASSWORD && crypto.timingSafeEqual(Buffer.from(candidate, 'hex'), Buffer.from(active.hash, 'hex'));
    if (!valid) { recordFailure(request); return page(response, 401, {message: 'Incorrect password.', next}); }
    const remember = form.get('remember') === '1', lifetime = remember ? LONG_SESSION : SHORT_SESSION;
    const token = crypto.randomBytes(32).toString('base64url');
    sessions.set(digest(token), {expires: now() + lifetime, epoch: active.epoch});
    while (sessions.size > MAX_SESSIONS) sessions.delete(sessions.keys().next().value);
    persist();
    response.writeHead(303, {'Location': next, 'Set-Cookie': cookieHeader(request, token, remember ? Math.floor(LONG_SESSION / 1000) : null), 'Cache-Control': 'no-store', 'Referrer-Policy': 'no-referrer'});
    response.end();
  }
  function logout(request, response) {
    const key = sessionKey(request);
    if (key && sessions.delete(key)) persist();
    response.writeHead(303, {'Location': GATE_PREFIX + 'login', 'Set-Cookie': clearCookies(), 'Cache-Control': 'no-store'});
    response.end();
  }

  // Returns true when the request was answered by the gate.
  async function guard(request, response, url) {
    if (!enabled) return false;
    const route = url.pathname;
    if (route === GATE_PREFIX + 'login.css' && request.method === 'GET') { stylesheet(response); return true; }
    if (route === GATE_PREFIX + 'login') {
      if (request.method === 'POST') await login(request, response);
      else if (request.method === 'GET' || request.method === 'HEAD') {
        if (signedIn(request)) { response.writeHead(303, {'Location': safeNext(url.searchParams.get('next')), 'Cache-Control': 'no-store'}); response.end(); }
        else page(response, 200, {next: safeNext(url.searchParams.get('next'))});
      } else { response.writeHead(405, {'Allow': 'GET, POST'}); response.end(); }
      return true;
    }
    if (route === GATE_PREFIX + 'logout') {
      if (request.method === 'POST' && sameOrigin(request)) logout(request, response);
      else page(response, 200, {signOut: true});
      return true;
    }
    if (signedIn(request)) {
      // Signed-in content must never be stored by a shared cache such as a
      // tunnel or CDN edge, or it could be served to visitors without a cookie.
      response.setHeader('Cache-Control', 'private, no-cache');
      response.setHeader('Vary', 'Cookie');
      response.setHeader('X-Robots-Tag', 'noindex, nofollow');
      return false;
    }
    const wantsPage = (request.method === 'GET' || request.method === 'HEAD') && /text\/html/.test(request.headers.accept || '') && !route.startsWith('/api/');
    if (wantsPage) {
      const next = safeNext(route + url.search);
      response.writeHead(303, {'Location': GATE_PREFIX + 'login' + (next === '/' ? '' : '?next=' + encodeURIComponent(next)), 'Cache-Control': 'no-store', 'X-Robots-Tag': 'noindex, nofollow'});
      response.end();
    } else {
      response.writeHead(401, {'Content-Type': 'application/json; charset=utf-8', 'Cache-Control': 'no-store', 'X-Content-Type-Options': 'nosniff', 'X-Robots-Tag': 'noindex, nofollow'});
      response.end(JSON.stringify({error: 'Sign in required.'}));
    }
    return true;
  }
  return {enabled, guard};
}

module.exports = {createSiteAccess, setSitePassword, signOutEverywhere, removeSitePassword, checkPasswordStrength, MIN_PASSWORD};
