-- Approved additive workspace storage. Does not alter existing learner/auth tables.
-- Operational drafts/favourites are not fabricated assessment or activity records.
create table public.learning_workspace (
  user_id uuid not null references auth.users(id) on delete cascade,
  key text not null check (length(key) between 1 and 90),
  payload jsonb not null check (octet_length(payload::text) <= 48000),
  deleted boolean not null default false,
  version bigint not null default 1 check (version > 0),
  last_request_id uuid not null,
  fingerprint text not null,
  updated_at timestamptz not null default now(),
  primary key(user_id,key)
);
alter table public.learning_workspace enable row level security;
create policy workspace_owner on public.learning_workspace for all to authenticated
  using (user_id = auth.uid()) with check (user_id = auth.uid());
-- Remove broad platform defaults from this new table before granting only needed operations.
revoke all on public.learning_workspace from public, anon, authenticated;
grant select,insert,update,delete on public.learning_workspace to authenticated;
