#!/usr/bin/env bash
set -euo pipefail
candidate=$1
apk=$(realpath "$2")
verify=$(realpath .github/verify-update.sh)
[[ "$candidate" =~ ^v[0-9]+\.[0-9]+\.[0-9]+$ ]]
dir=$(mktemp -d)
trap 'rm -rf "$dir"' EXIT
cd "$dir"
previous=$(gh release view -R "$GITHUB_REPOSITORY" --json tagName --jq .tagName)
[[ "$previous" =~ ^v[0-9]+\.[0-9]+\.[0-9]+$ ]]
[[ "$previous" != "$candidate" && "$(printf '%s\n' "$previous" "$candidate" | sort -V | tail -1)" == "$candidate" ]]
gh release download "$previous" -R "$GITHUB_REPOSITORY" -p "JARVIS-$previous.apk"
cp "$apk" "JARVIS-$candidate.apk"
bash "$verify" "JARVIS-$previous.apk" "JARVIS-$candidate.apk"
