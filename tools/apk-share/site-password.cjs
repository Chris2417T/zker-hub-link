'use strict';
// Manage the download page's password (adapted from the sibling project's site-password.cjs, F266):
//   node tools/apk-share/site-password.cjs set            choose or change the password (signs every device out)
//   node tools/apk-share/site-password.cjs status         show whether a password is set
//   node tools/apk-share/site-password.cjs sign-out-all   end every signed-in session, keep the password
//   node tools/apk-share/site-password.cjs remove         delete the password (the server then refuses to start)
// The password is stored only as a salted scrypt hash in tools/apk-share/.auth/ (ignored by git).
const fs = require('node:fs');
const path = require('node:path');
const {setSitePassword, signOutEverywhere, removeSitePassword, checkPasswordStrength, MIN_PASSWORD} = require('./site-access.cjs');

const authDirectory = process.env.APK_SHARE_AUTH_DIR || path.join(__dirname, '.auth');
const configured = () => fs.existsSync(path.join(authDirectory, 'site-password.json'));

function promptHidden(question) {
  return new Promise((resolve, reject) => {
    const input = process.stdin;
    if (!input.isTTY) return reject(new Error('Run this command in an interactive terminal so the password is not echoed or logged.'));
    process.stdout.write(question);
    input.setRawMode(true); input.resume(); input.setEncoding('utf8');
    let value = '';
    const finish = error => { input.setRawMode(false); input.pause(); input.removeListener('data', onData); process.stdout.write('\n'); error ? reject(error) : resolve(value); };
    function onData(chunk) {
      for (const ch of chunk) {
        if (ch === '\r' || ch === '\n') return finish();
        if (ch === '\u0003') return finish(new Error('Cancelled.'));
        if (ch === '\u007f' || ch === '\b') { value = value.slice(0, -1); continue; }
        if (ch >= ' ') value += ch;
      }
    }
    input.on('data', onData);
  });
}

async function main() {
  const command = process.argv[2] || 'status';
  if (command === 'status') {
    console.log(configured() ? 'Download page password: SET.' : 'Download page password: NOT SET. The server will refuse to start.');
    return;
  }
  if (command === 'set') {
    console.log(`Choose a password of at least ${MIN_PASSWORD} characters. You will type it on the car screen, so a few short random words work well.`);
    const first = await promptHidden('New password: ');
    const problem = checkPasswordStrength(first);
    if (problem) throw new Error(problem);
    const second = await promptHidden('Repeat the password: ');
    if (first !== second) throw new Error('The passwords did not match. Nothing was changed.');
    setSitePassword(authDirectory, first);
    console.log('Password saved. All devices are signed out. Restart the download server to apply it.');
    return;
  }
  if (command === 'sign-out-all') { signOutEverywhere(authDirectory); console.log('Every device is signed out. The password is unchanged.'); return; }
  if (command === 'remove') { removeSitePassword(authDirectory); console.log('Password removed. The download server will refuse to start until a new one is set.'); return; }
  throw new Error('Unknown command. Use: set, status, sign-out-all or remove.');
}

main().catch(error => { console.error(error.message); process.exitCode = 1; });
