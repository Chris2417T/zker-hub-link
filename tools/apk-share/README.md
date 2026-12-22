# Zker Hub Link download page

Lets the car download the probe APK through a temporary Cloudflare tunnel. A password protects the page, which
stops by itself after an hour. The password gate (`site-access.cjs`, `site-login.css`) is reused unchanged from the
sibling project (F266). Its design and limits are in that project's `SITE_PASSWORD_GUIDE.md`.

## Use it

Needs Node.js and `cloudflared` (both already installed on this PC).

1. Build the release APK (commit first, so the build isn't marked "dirty"). The page serves whichever release APK
   `app/build/build-info.json` names as its main download, under its versioned name, and shows its version and build number (`--debug` writes `build-info-debug.json` and never replaces the main download):

   ```bash
   bash app/build.sh
   ```

2. Set a password, once. It's typed hidden. You'll type it on the car screen, so a few short random words work
   well, for example three or four words with a space between them (at least 10 characters).

   ```bash
   node tools/apk-share/site-password.cjs set
   ```

3. Start the page. It listens on this PC only (127.0.0.1:8787) and stops after 60 minutes:

   ```bash
   node tools/apk-share/serve.cjs
   ```

4. In a second terminal, open the tunnel:

   ```bash
   cloudflared tunnel --url http://127.0.0.1:8787
   ```

   It prints a `https://<random words>.trycloudflare.com` address.

5. In the car, open that address in App Lab's browser, enter the password, check the version shown, then tap
   **Download zker-hub-link-…apk**. After the install, tap **Back**, not Open. Once it's open, the probe's own
   screen shows the same version and build number.
6. Stop both (Ctrl+C in each terminal) as soon as the car has the file.

The page also has a collapsed **Older builds (N)** list (no JavaScript) of earlier clean builds (and any same-version `-debug.apk`, marked `(debug)`) from `app/build`: version, build number, size, built date, SHA-256 and a download link. Dirty builds, `aligned.apk`, `unsigned.apk` and `.idsig` files are left out, and at most 20 are shown (`Older builds (20 of 25)`). The page and the list are read again on every page load and download, so a new build shows up without restarting the server (a file is hashed again only when its size or modification time changes). If `build-info.json` can't be read while the server runs, the page says "No build available" and downloads return 404; the server still refuses to start without it. Older downloads use the same one-time token as the newest. `app/build.sh` keeps the 10 newest APKs (always keeping the current release APK).

Optional: compare the SHA-256 on the page with the one `serve.cjs` printed when it started. If they match, the file
wasn't changed on the way.

Other password commands: `status`, `sign-out-all`, `remove`. Setting a new password signs every device out.

## What protects it

- **Password before anything:** without it, every address shows only a plain "Private site" page asking for the
  password, which names nothing; the APK and every other path return 401. The password is stored only as a salted
  scrypt hash in `tools/apk-share/.auth/`, which git ignores.
- **Brute-force limit:** 10 wrong tries per visitor per 15 minutes, and 200 overall.
- **Search engines:** every response says `noindex`. The tunnel address is random and changes each run, so nothing
  stays findable once you stop it.
- **Short-lived:** the server stops after 60 minutes (`APK_SHARE_MINUTES` changes this). Each download button
  works for 30 minutes and 5 downloads; after that, reloading the page gives a new one. The button doesn't need the sign-in cookie, so it also works in a browser
  that hands downloads to a separate download manager.
- **Only APKs from the list:** the server serves the newest build, the older clean builds shown on the page, and that one page, never the repo. A file name is looked up in a list rebuilt from `build-info.json` and the build folder on every request; nothing from the request becomes a path.
- **HTTPS end to end** through the tunnel, and the sign-in cookie is `Secure` and `HttpOnly`.

The APK holds no secrets: no keys, accounts or car data. The main reason to protect it is that it's an unreleased
build for your car only.

## Visit log

Each request adds one JSON line to `tools/apk-share/.logs/visits.jsonl` (git-ignored; `APK_SHARE_LOG_DIR` moves it)
once the response is done: `at` (UTC), `ip` (from `CF-Connecting-IP`, else the socket address), `country` (from
`CF-IPCountry`, else null), `ua` (cut to 300 characters), `method`, `status`, `event` and, for downloads,
`file`. There is no path field. It never holds passwords, request bodies, cookies, `Authorization`, query strings or a download token. Lines older than 30 days are dropped at startup and every 24 hours; the file is capped
at 5 MB, oldest lines first; both are written to a temp file and renamed over the log, so a reader never sees a
half-written file. If the log can't be written the server prints one warning and carries on.

`event` is worked out from the same normalized path the router uses (`/./d/x` is `/d/x`); that path is never
written. A response that closes before it finished (an aborted download) carries `done: false`; finished
responses have no `done` field.

`event` is worked out from the route, method and status, because `site-access.cjs` has no sign-in hook:
- `signin-ok`: `POST /__site/login` answered 303. `signin-fail`: the same POST answered 401, 403 or 429.
- `signed-out`: `POST /__site/logout` answered 303.
- `download`: a file was sent (cookie or one-time link). `link-expired`: a `/d/` link answered 401.
- `page`: `GET /` answered 200. `gate`: the sign-in page was shown, or an unsigned request was redirected or got 401.
- `not-found`: 404. `other`: anything else.

## Tests

```bash
node --test tools/apk-share/serve.test.mjs
```

They cover:
- refusing to start without a password or without the APK
- nothing served before sign-in, including guessed download links
- exact file bytes and headers after sign-in
- one-time links expiring after 5 uses
- the `Secure` cookie and per-visitor lockout behind the tunnel
- the automatic stop
- the older builds list: which files count, order and cap, collapsed by default, downloads with the cookie and the one-time link, 404 for every other name (traversal, encoded, prototype names), a file deleted after startup, no inline styles, and `build.ps1` keeping 10
- the visit log: events, CF ip and country, no secrets (password, token, cookie, Authorization, query), user agent cut to 300, an unwritable folder, the 30-day prune and the 5 MB cap

The list tests use a temporary folder through `APK_SHARE_BUILD_DIR` (tests only); `app/build` is never touched.

Not tested yet: a live tunnel, and the car's own browser.
