#!/usr/bin/env bash
# Applies shim + migrations to a fresh DB and runs RLS tests. Requires local Postgres (run as postgres user).
set -euo pipefail
DB=${1:-qenglish_test}
psql -v ON_ERROR_STOP=1 -q -c "drop database if exists $DB" -c "create database $DB"
for f in scripts/pg_shim.sql supabase/migrations/*.sql supabase/tests/rls_test.sql; do
  echo "== $f"; psql -v ON_ERROR_STOP=1 -q -d $DB -f $f
done
