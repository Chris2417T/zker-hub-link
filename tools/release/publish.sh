#!/usr/bin/env bash
# The owner's one-command publish: checks the build, exports the public copy, pushes it, creates the GitHub Release of the
# current version with its APK. OWNER ONLY (DECISIONS GR32, GR34): agents never run it for real; use --dry-run to rehearse.
# Usage: bash tools/release/publish.sh [--dest <folder>] [--no-release] [--dry-run]
set -euo pipefail

usage() { echo 'Usage: publish.sh [--dest <folder>] [--no-release] [--dry-run]' >&2; exit 2; }
fail() { echo "Stopped: $1" >&2; exit 1; }

dest="$HOME/Dev/projects/zker-hub-link-public"
noRelease=0
dryRun=0
while [ $# -gt 0 ]; do
    case "$1" in
        --dest) [ $# -ge 2 ] || usage; dest="$2"; shift 2 ;;
        --no-release) noRelease=1; shift ;;
        --dry-run) dryRun=1; shift ;;
        *) usage ;;
    esac
done

name='tcmean'
email='5118651+tcmean@users.noreply.github.com'
ghRepo='tcmean/zker-hub-link'
here="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
repo="$(git -C "$here" rev-parse --show-toplevel)"

# ---- checks ----
[ -z "$(git -C "$repo" status --porcelain)" ] || fail "the work tree is dirty. Commit or discard changes first."
version="$(sed -n 's/^versionName=//p' "$repo/app/version.properties" | tr -d '\r')"
[ -n "$version" ] || fail "no versionName in app/version.properties."
info="$repo/app/build/build-info.json"
[ -f "$info" ] || fail "$info is missing. Run bash app/build.sh first."
jstr() { sed -n "s/.*\"$1\": *\"\([^\"]*\)\".*/\1/p" "$info" | head -n 1; }
infoVersion="$(jstr versionName)"
infoCommit="$(jstr commit)"
infoApk="$(jstr apk)"
infoSha="$(jstr sha256)"
infoDirty="$(sed -n 's/.*"dirty": *\([a-z]*\).*/\1/p' "$info" | head -n 1)"
head="$(git -C "$repo" rev-parse HEAD)"
[ "$infoVersion" = "$version" ] || fail "the build is version '$infoVersion', not $version. Rebuild."
[ -n "$infoCommit" ] && [ "${head#"$infoCommit"}" != "$head" ] || fail "the build is of commit '$infoCommit', not HEAD ${head:0:7}. Rebuild."
[ "$infoDirty" = "false" ] || fail "the build was made from a dirty tree. Rebuild on a clean commit."
apk="$repo/app/build/$infoApk"
[ -n "$infoApk" ] && [ -f "$apk" ] || fail "the APK '$infoApk' is not in app/build."
[ "$(sha256sum "$apk" | cut -d' ' -f1)" = "$infoSha" ] || fail "the APK's sha256 does not match build-info.json. Rebuild."

notes="$(mktemp)"
tmpDest=''
trap 'rm -f "$notes"; [ -z "$tmpDest" ] || rm -rf "$tmpDest"' EXIT
awk -v h="## $version" '$0 == h { on = 1; print; next } /^## / { on = 0 } on' "$repo/app/res/raw/changelog.txt" > "$notes"
[ -s "$notes" ] || fail "app/res/raw/changelog.txt has no '## $version' section."

command -v gh >/dev/null 2>&1 || fail "gh is not installed."
gh auth status >/dev/null 2>&1 || fail "gh is not logged in (gh auth login)."
if [ "$noRelease" -eq 0 ] && gh release view "v$version" --repo "$ghRepo" >/dev/null 2>&1; then
    fail "the release v$version already exists on $ghRepo."
fi

size="$(stat -c %s "$apk")"
message="Zker Hub Link $version"
pushCmd="git -C $dest push origin main"
relCmd="gh release create v$version $apk --repo $ghRepo --title \"$message\" --notes-file <changelog $version> --target main"

# ---- dry run: export to a temporary folder, print what would run ----
if [ "$dryRun" -eq 1 ]; then
    tmpDest="$(mktemp -d)"
    bash "$here/export-public.sh" "$tmpDest" --name "$name" --email "$email" --message "$message"
    echo "Dry run: checks and export passed (version $version, commit ${head:0:7}, $infoApk, $size bytes)."
    echo "Would run: $pushCmd"
    if [ "$noRelease" -eq 0 ]; then echo "Would run: $relCmd"; fi
    exit 0
fi

# ---- confirm ----
echo "About to publish:"
echo "  version: $version"
echo "  commit:  ${head:0:7}"
echo "  APK:     $infoApk ($size bytes)"
echo "  dest:    $dest"
if [ "$noRelease" -eq 1 ]; then echo "  release: none (--no-release)"; else echo "  release: v$version on $ghRepo"; fi
printf 'Type the version (%s) to continue: ' "$version"
answer=''
read -r answer || true
[ "$answer" = "$version" ] || fail "'$answer' is not $version. Nothing was exported or pushed."

# ---- publish ----
bash "$here/export-public.sh" "$dest" --name "$name" --email "$email" --message "$message"
git -C "$dest" push origin main
if [ "$noRelease" -eq 0 ]; then
    gh release create "v$version" "$apk" --repo "$ghRepo" --title "$message" --notes-file "$notes" --target main
fi
echo "Published $version."
