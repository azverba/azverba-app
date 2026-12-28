-- A provider that omits `usage` used to meter as zero tokens, so a call could cost nothing in the
-- table while costing real money at the provider, and the money cap could never see it. The server
-- now counts the tokens from the text when the provider does not report them; this column is how a
-- counted number stays distinguishable from a measured one.
alter table ai_usage add column if not exists usage_estimated boolean not null default false;

comment on column ai_usage.usage_estimated is
  'true when the provider reported no usage and the token counts were estimated from the text';
