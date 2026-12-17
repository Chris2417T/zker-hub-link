# Contributing

Thanks for helping. These rules keep the app safe in a car.

1. **Read-only on the car.** No vehicle writes, no camera open, no wake lock, no background parts beyond the ones documented
   in the README. `app/build.sh` runs `ClassGate`, `ReflectGate` and the JVM tests that enforce it. Never weaken or skip a
   check to make a build pass.
2. **No GPL or unlicensed code.** Only your own code, or code under a permissive licence (MIT / Apache-2.0 / BSD) that is compatible with GPL-3.0-only and that you credit in
   `NOTICE`. Ideas and facts from other projects are fine; copying their code is not.
3. **Credit facts with their source.** A signal id, value code or data set learned from another project or open data goes in
   `NOTICE` (and the About page) with the name, URL and licence. Car findings are labelled measured, community-reported or unverified.
4. **Tests must pass.** Run `bash app/build.sh` (JVM tests, class gate, build) and `node --test tools/**/*.test.mjs` before
   you open a pull request. Add a test with every behaviour change.
5. **Licence.** Contributions are accepted under GPL-3.0-only, the same licence the project uses (inbound = outbound, see
   section 5 of the licence).
6. Keep changes small and match the surrounding code. Raise `app/version.properties` and add a `app/res/raw/changelog.txt`
   entry for a release change.

## Reporting a problem

Open an issue and pick a form (GitHub issue forms in `.github/ISSUE_TEMPLATE/`):

- **Bug report**: something in the app is wrong or crashes.
- **Feature request**: an idea for the app.
- **Car reading / finding**: a signal, value or behaviour you saw on a car. Read [docs/findings/](docs/findings/README.md) first.
- Security problems: never a public issue; use private vulnerability reporting (see [SECURITY.md](SECURITY.md)).

What we need to reproduce a bug:

- The app version and build, from **App > About**.
- Car model, head-unit software version and market.
- The feature area, the steps, what you expected and what happened, and how often.
- Screenshots, and optionally a log excerpt: with the head unit connected over adb,
  `adb logcat -d -t 500 | grep -i zkerhub > log.txt` and, for a crash, `adb logcat -b crash -d > crash.txt` (the crash buffer holds the
  exception line that the filter can drop); read both files and delete anything personal before posting.

Privacy: never report while driving. Remove VIN, plate, location, account ids, phone numbers and raw captures before posting.
Every form has a checkbox confirming this.

## Triage

Labels: `bug` and `enhancement` are set by the forms. The owner creates `car-finding`, `needs-info` (we asked a question) and
`confirmed` (reproduced) by hand.

A report becomes a fix like this: reproduce it, write a failing test, fix it, then add a release note in
`app/res/raw/changelog.txt`. A pull request uses the template in `.github/pull_request_template.md`.
