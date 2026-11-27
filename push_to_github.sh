#!/usr/bin/env bash
# Push this project to https://github.com/yd613/EventCat.git
# Usage: bash push_to_github.sh [github_token]
# If no token is given, the cached git credential is used.

set -e
cd "$(dirname "$0")"

REPO="https://github.com/yd613/EventCat.git"
TOKEN="$1"

if ! git rev-parse --git-dir >/dev/null 2>&1; then
  git init -b main
fi
git remote remove origin 2>/dev/null || true
if [ -n "$TOKEN" ]; then
  git remote add origin "https://yd613:${TOKEN}@github.com/yd613/EventCat.git"
else
  git remote add origin "$REPO"
fi

git add -A
if ! git diff --cached --quiet; then
  git commit -m "Add push helper script"
fi

git push -u origin main
echo "Pushed to $REPO"
