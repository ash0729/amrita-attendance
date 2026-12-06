#!/usr/bin/env bash
# End-to-end test of the browser feedback helper against the local mock portal. Usage: ./browser-test.sh [port]
set -euo pipefail
cd "$(dirname "$0")"
PORT="${1:-8765}"
python3 -I browser/build-bookmarklet.py
python3 -I test/mock-portal.py "$PORT" >/dev/null &
MOCK=$!
trap 'kill $MOCK 2>/dev/null || true' EXIT
for _ in $(seq 50); do curl -fs "http://localhost:$PORT/__state" >/dev/null 2>&1 && break; sleep 0.1; done
node test/feedback-helper.test.mjs "$PORT"

AUMS_PORT=$((PORT+1))
python3 -I test/mock-aums.py "$AUMS_PORT" >/dev/null &
AUMS_MOCK=$!
trap 'kill $MOCK 2>/dev/null || true; kill $AUMS_MOCK 2>/dev/null || true' EXIT
for _ in $(seq 50); do curl -fs "http://127.0.0.1:$AUMS_PORT/__ping" >/dev/null 2>&1 && break; sleep 0.1; done
node test/aums-core.test.mjs
for f in test/aums-*.e2e.mjs; do
  [ -e "$f" ] || continue
  node "$f" "$AUMS_PORT"
done
