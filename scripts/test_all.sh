#!/usr/bin/env bash
set -e
cd "$(dirname "$0")/.."
echo "== DB migration + RLS"; su postgres -c "./scripts/test_db.sh" 2>/dev/null || ./scripts/test_db.sh
echo "== backend"; (cd backend && python -m pytest -q tests)
