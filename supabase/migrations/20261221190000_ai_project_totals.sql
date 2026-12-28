-- Project-level AI usage totals, readable from a learner's own (RLS-scoped) connection.
--
-- check_budget() needs the project-wide spend and request counts to enforce the project caps, but a
-- learner's connection can only see its own ai_usage rows. It used to open a second pooled connection
-- with the service role for that read, so every AI call held two of the pool's ten connections and
-- five concurrent calls could stall for the 30-second checkout timeout.
--
-- This function returns only the three aggregates and never a row, so the project cap still sees the
-- whole project while the request keeps a single connection. It is SECURITY DEFINER on purpose: it
-- runs as the migration owner (postgres, which bypasses RLS) and exposes nothing but the totals.
create or replace function ai_project_totals()
returns table (month_usd numeric, day_calls bigint, month_calls bigint)
language sql
security definer
set search_path = public
stable
as $$
  select coalesce(sum(est_cost_usd) filter (where created_at >= date_trunc('month', now())), 0)::numeric(14,6),
         count(*) filter (where created_at >= date_trunc('day', now())),
         count(*) filter (where created_at >= date_trunc('month', now()))
  from ai_usage;
$$;

revoke all on function ai_project_totals() from public;
grant execute on function ai_project_totals() to authenticated;
do $$
begin
  if exists (select 1 from pg_roles where rolname = 'service_role') then
    grant execute on function ai_project_totals() to service_role;
  end if;
end $$;
