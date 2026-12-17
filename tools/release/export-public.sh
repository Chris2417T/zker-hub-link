#!/usr/bin/env bash
# Builds the public tree: `git archive` of HEAD (honouring export-ignore in .gitattributes) into <dest>, a separate git
# repository whose history is one commit per run. Refuses (non-zero, nothing committed, <dest> untouched) when the work tree
# is dirty or the exported files hold personal data, private hosts, keys or captures. Never pushes.
# <dest> must be empty, new, or a folder a previous run made (it holds .zker-public-export); never the source repo.
# Usage: bash tools/release/export-public.sh <dest> --name "<name>" --email "<email>" [--message "<msg>"]
set -euo pipefail

usage() { echo 'Usage: export-public.sh <dest> --name "<name>" --email "<email>" [--message "<msg>"]' >&2; exit 2; }

dest=''
name=''
email=''
message=''
while [ $# -gt 0 ]; do
    case "$1" in
        --name) [ $# -ge 2 ] || usage; name="$2"; shift 2 ;;
        --email) [ $# -ge 2 ] || usage; email="$2"; shift 2 ;;
        --message) [ $# -ge 2 ] || usage; message="$2"; shift 2 ;;
        -*) usage ;;
        *) [ -z "$dest" ] || usage; dest="$1"; shift ;;
    esac
done
[ -n "$dest" ] && [ -n "$name" ] && [ -n "$email" ] || usage

repo="$(git -C "$(dirname "${BASH_SOURCE[0]}")" rev-parse --show-toplevel)"
if [ -n "$(git -C "$repo" status --porcelain)" ]; then
    echo "Refusing: the work tree is dirty. Commit or discard changes first." >&2
    exit 1
fi
head="$(git -C "$repo" rev-parse --short=7 HEAD)"
[ -n "$message" ] || message="Release from private commit $head"

# ---- destination guard: never the source repo, never inside or around it, never a folder this script did not make ----
if [ -e "$dest" ] && [ ! -d "$dest" ]; then echo "Refusing: $dest is not a folder." >&2; exit 1; fi
dest="$(realpath -m -- "$dest")"
# every worktree of the repository counts as the source: the main checkout and each linked one
while IFS= read -r wt; do
    wtReal="$(realpath -m -- "$wt")"
    case "$dest/" in
        "$wtReal"/*) echo "Refusing: $dest is the source repository or inside it." >&2; exit 1 ;;
    esac
    case "$wtReal/" in
        "$dest"/*) echo "Refusing: $dest contains the source repository." >&2; exit 1 ;;
    esac
done < <(git -C "$repo" worktree list --porcelain | sed -n 's/^worktree //p')
if [ -d "$dest" ] && [ -n "$(ls -A "$dest")" ]; then
    if [ ! -f "$dest/.zker-public-export" ] || [ ! -d "$dest/.git" ]; then
        echo "Refusing: $dest is not empty and was not made by a previous export." >&2
        exit 1
    fi
    if [ -n "$(git -C "$dest" status --porcelain)" ]; then
        echo "Refusing: $dest has uncommitted changes." >&2
        exit 1
    fi
fi

stage="$(mktemp -d)"
trap 'rm -rf "$stage"' EXIT
git -C "$repo" archive HEAD | tar -x -C "$stage"

# ---- scan the staged tree; <dest> is not touched until it is clean ----
problems=()
note() { problems+=("$1"); }

while IFS= read -r f; do note "forbidden file: ${f#"$stage"/}"; done < <(
    find "$stage" \( -name keys.properties -o -name '*.keystore' -o -name '*.jks' -o -name '*.p12' -o -name '*.apk' -o -name '*.jsonl' \) -type f)

# Markers are derived at run time from the source repository's history and never written in any file. Three categories:
# email (every author/committer address and its local part), name (multi-word author/committer names), host (share-url hosts).
# The identity given on the command line is allowed. Only the file path and the category are ever printed.
mdir="$(mktemp -d)"
trap 'rm -rf "$stage" "$mdir"' EXIT
lc() { tr '[:upper:]' '[:lower:]'; }
lowEmail="$(printf '%s' "$email" | lc)"
lowName="$(printf '%s' "$name" | lc)"
# A GitHub noreply address (ID+handle@users.noreply.github.com) publishes the handle, so the bare handle is allowed too
case "$lowEmail" in
    *@users.noreply.github.com) allowedLocal="${lowEmail%%@*}"; allowedLocal="${allowedLocal#*+}" ;;
    *) allowedLocal="${lowEmail%%@*}" ;;
esac
git -C "$repo" log --all --format='%ae%n%ce' | sort -u | grep -v '^$' | grep -viFx -- "noreply@anthropic.com" | grep -viFx -- "$email" > "$mdir/emails" || true
{
    cat "$mdir/emails"
    while IFS= read -r e; do
        local="${e%%@*}"
        [ "${#local}" -lt 4 ] || [ "$(printf '%s' "$local" | lc)" = "$allowedLocal" ] || printf '%s\n' "$local"
    done < "$mdir/emails"
} | sort -u > "$mdir/email"
git -C "$repo" log --all --format='%an%n%cn' | sort -u | awk -v n="$lowName" 'NF >= 2 && tolower($0) != n' > "$mdir/name"
{
    git -C "$repo" log --all -p -- '*charge_share_url.txt' | grep -E '^[-+]' || true
    find "$repo" -name charge_share_url.txt -not -path '*/.git/*' -type f -exec cat {} + 2>/dev/null || true
} | sed -nE 's#^[-+]?[[:space:]]*[a-zA-Z][a-zA-Z0-9+.-]*://([^/:[:space:]]+).*#\1#p' | grep -v -E '(^|\.)github\.io$' | sort -u > "$mdir/hosts" || true
# A GitHub Pages host is public by design (the share page); every other host that file ever held is private
{
    cat "$mdir/hosts"
    # the first label (the machine) and the rest (the network the other machines share), unless the rest is only a registered
    # or public name: it must keep at least three labels, so "example.com" and "ts.net" are never markers
    while IFS= read -r h; do
        first="${h%%.*}"; rest="${h#*.}"
        [ "${#first}" -lt 4 ] || [ "$first" = "$h" ] || printf '%s\n' "$first"
        [ "$first" = "$h" ] || [ "$(printf '%s' "$rest" | tr -cd . | wc -c)" -lt 2 ] || printf '%s\n' "$rest"
    done < "$mdir/hosts"
} | sort -u > "$mdir/host"
for c in email name host; do grep -v '^$' "$mdir/$c" > "$mdir/$c.f" || true; done

while IFS= read -r -d '' f; do
    # The allowed --email may contain a marker (e.g. its own local part), so it is removed before matching
    E="$email" perl -pe 'BEGIN{$e=$ENV{E}} s/\Q$e\E//gi' "$f" > "$mdir/content"
    for c in email name host; do
        if [ -s "$mdir/$c.f" ] && grep -aiqF -f "$mdir/$c.f" "$mdir/content"; then note "$c marker found in ${f#"$stage"/}"; fi
    done
done < <(find "$stage" -type f -print0)

if [ "${#problems[@]}" -gt 0 ]; then
    echo "Refusing to export. Nothing was committed:" >&2
    printf '  %s\n' "${problems[@]}" | sort -u >&2
    exit 1
fi

if command -v gitleaks >/dev/null 2>&1; then
    gitleaks detect --no-git -s "$stage" || { echo "Refusing: gitleaks found something. Nothing was committed." >&2; exit 1; }
else
    echo "gitleaks not installed — SKIPPED"
fi

# ---- replace <dest> (everything but .git) and commit ----
mkdir -p "$dest"
if [ ! -d "$dest/.git" ]; then git -C "$dest" init -q -b main; fi
find "$dest" -mindepth 1 -maxdepth 1 ! -name .git -exec rm -rf {} +
cp -a "$stage"/. "$dest"/
: > "$dest/.zker-public-export"
git -C "$dest" add -A
if git -C "$dest" diff --cached --quiet && git -C "$dest" rev-parse --verify -q HEAD >/dev/null; then
    echo "No change since the last export; nothing committed."
    exit 0
fi
git -C "$dest" -c user.name="$name" -c user.email="$email" commit -q -m "$message"
echo "Exported $head to $dest: $(git -C "$dest" rev-parse --short=7 HEAD) by $name. Not pushed."
