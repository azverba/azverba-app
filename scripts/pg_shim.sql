-- Emulates the Supabase pieces the migration depends on, for local/CI testing on plain Postgres.
create schema if not exists auth;
create table if not exists auth.users (id uuid primary key default gen_random_uuid(), email text);
create or replace function auth.uid() returns uuid language sql stable as
$$ select nullif(current_setting('request.jwt.claim.sub', true), '')::uuid $$;
do $$ begin
  if not exists (select from pg_roles where rolname='authenticated') then create role authenticated nologin; end if;
  if not exists (select from pg_roles where rolname='anon') then create role anon nologin; end if;
end $$;
grant usage on schema auth, public to authenticated;
-- Supabase grants API roles default access to new public tables; RLS then restricts rows.
alter default privileges in schema public grant select, insert, update, delete on tables to authenticated;
