#!/usr/bin/env bash
# Publishes CI logs, test summaries and screenshots to the `ci-results` branch so they can be
# read without access to the Actions UI. Usage: publish-results.sh <subdir> <source-dir>
set -euo pipefail
SUB="$1"; SRC="$2"
WORK=$(mktemp -d)
git config --global user.name "jarvis-ci"
git config --global user.email "jarvis-ci@users.noreply.github.com"
URL="https://x-access-token:${GITHUB_TOKEN}@github.com/${GITHUB_REPOSITORY}.git"
if git ls-remote --exit-code --heads "$URL" ci-results >/dev/null 2>&1; then
  git clone -q --depth 1 --branch ci-results "$URL" "$WORK"
else
  git init -q "$WORK" && git -C "$WORK" checkout -q -b ci-results && git -C "$WORK" remote add origin "$URL"
fi
rm -rf "$WORK/$SUB" && mkdir -p "$WORK/$SUB"
cp -r "$SRC"/. "$WORK/$SUB/"
echo "${GITHUB_SHA}" > "$WORK/$SUB/COMMIT"
git -C "$WORK" add -A
git -C "$WORK" commit -q -m "CI results ($SUB) for ${GITHUB_SHA::7}" || exit 0
for i in 1 2 3; do git -C "$WORK" push -q origin ci-results && exit 0; git -C "$WORK" pull -q --rebase origin ci-results || true; done
