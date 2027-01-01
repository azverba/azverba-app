# Database backups

The Supabase database holds every learner's history since 21 November 2026. This
folder explains where the copies are; the copies themselves are not on `main`.

## Where the backups live

`.github/workflows/db-backup.yml` runs nightly at 04:17 Cairo time (02:17 UTC) and
on demand (`workflow_dispatch`). Each run:

1. `pg_dump`s the `public` and `auth` schemas through the Supabase session pooler.
2. Gzips the dump and **encrypts it with gpg (AES-256, symmetric)** before it
   goes anywhere. The plaintext exists only on the runner, in a temp directory
   that is deleted inside the same step.
3. Writes a `.sha256` of the ciphertext next to it and a `.manifest.json` with
   the dump time, size, the checksum of the encrypted file, the checksum of the
   decrypted content, the server version, the number of RLS policies and the
   exact row count of every table.
4. Uploads all of it as a workflow artifact named `db-backup-YYYY-MM-DD`,
   kept for 30 days.
5. Commits it to the **`db-backups` branch**, under `db/`, keeping the newest 14
   dumps. That branch is the copy that survives artifact expiry. It is a
   separate branch so the blobs never land in `main`'s history, which git never
   shrinks, and so a backup push does not trigger the web deploy.

Everything on that branch is ciphertext. A dump of `auth` carries password
hashes and refresh tokens, so an unencrypted copy in git would be a standing
credential leak; the branch is only ever as safe as the key.

## The key

`BACKUP_ENCRYPTION_KEY` — a repository secret, set in
Settings → Secrets and variables → Actions. A copy is kept privately outside the
repository, which is the copy to reach for when the repository itself is gone.

Lose the key and every dump on the branch is unreadable. It is not stored in the
repository, in this folder, or on the branch, by design.

## The restore test

Every run has a second job, `verify`, that works from the encrypted artifact it
just made and:

- checks the ciphertext's checksum;
- proves the file is really opaque: it is not a valid gzip, no plaintext SQL is
  visible in it, and a wrong passphrase cannot decrypt it;
- decrypts it with `BACKUP_ENCRYPTION_KEY` and checks the decrypted content
  against the manifest's checksum;
- checks the copy committed to `db-backups` is byte-identical to the artifact,
  and that no unencrypted dump is left on the branch;
- restores the dump into a scratch Postgres 17 and compares the row count of
  every table with the live database as it was at dump time, failing the run on
  any difference, plus the number of RLS policies in `public`;
- compares with the live database right now as a warning only (rows written
  since the dump explain a difference there).

A backup that has never been restored is not a backup, so a red `verify` job
means the backup cannot be trusted.

## Restoring by hand

Under pressure, in order:

```bash
# 1. Get the encrypted dump off the branch (or the artifact, same bytes).
git fetch origin db-backups
git show origin/db-backups:db/azverba-YYYY-MM-DD.sql.gz.gpg > backup.sql.gz.gpg
git show origin/db-backups:db/azverba-YYYY-MM-DD.manifest.json > backup.manifest.json

# 2. Decrypt. It prompts for BACKUP_ENCRYPTION_KEY.
gpg --output backup.sql.gz --decrypt backup.sql.gz.gpg
sha256sum backup.sql.gz          # must equal .sha256 in the manifest
gunzip -c backup.sql.gz > backup.sql

# 3. Restore into an empty database.
createdb restored
# roles the grants name; skip any that already exist
for r in anon authenticated service_role supabase_admin supabase_auth_admin \
         supabase_storage_admin authenticator dashboard_user pgbouncer; do
  psql postgres -c "create role \"$r\" nologin" 2>/dev/null || true
done
psql restored -c 'drop schema if exists public cascade'
psql -v ON_ERROR_STOP=1 restored < backup.sql

# 4. Check it against the manifest.
#    every table's row count must match .table_counts
psql restored -Atc "select count(*) from pg_policies where schemaname='public'"   # must equal .rls_policies
```

The dump is taken with `--no-owner`, so objects come back owned by whoever runs
the restore. Grants are kept, which is why the roles above have to exist first.

In CI, the same steps run in `.github/workflows/db-backup.yml`; running that
workflow by hand (`workflow_dispatch`) is the cheap way to prove the backup path
still works without touching production.

## What is in the dump

`public` (the app's own data) and `auth` (user accounts: emails, password
hashes, refresh tokens). `auth` is included on purpose — a restore without it
leaves every learner locked out — and that is exactly why the dump is encrypted.

`storage`, `realtime`, `vault`, `graphql` and `extensions` are Supabase-managed
and hold no app data (no uploaded files are used by this project).

## Required secrets

- `SUPABASE_DB_PASSWORD` — the database password on its own, not a connection
  string. The workflow builds the session-pooler URI itself
  (`postgresql://postgres.<project-ref>:<password>@aws-0-<region>.pooler.supabase.com:5432/postgres?sslmode=require`),
  strips surrounding whitespace from the value, and percent-encodes the password
  with `urllib.parse.quote`, so `@ : / # ? % & +` and spaces are safe and nobody
  encodes anything by hand. Host, port, user and database name are plain values
  in the workflow's `env:` block. The direct `db.<project-ref>.supabase.co` host
  is IPv6-only and does not work from GitHub's runners, which is why the pooler
  is used.
- `SUPABASE_DB_URL` — temporary fallback, used unchanged only when
  `SUPABASE_DB_PASSWORD` is not set. Remove it once a run on
  `SUPABASE_DB_PASSWORD` is green.
- `BACKUP_ENCRYPTION_KEY` — the dump passphrase. Without it the workflow refuses
  to run rather than write an unencrypted backup.
