-- QEnglish initial schema. Runs on Supabase (auth.users, auth.uid() provided).
-- Conventions: every learner-owned table has user_id -> auth.users and RLS "own rows only".
-- Content tables (items, lessons, resources...) are readable by any authenticated user.
-- History is preserved: assessments/answers/feedback are append-only (no UPDATE/DELETE policy).

create type cefr_level as enum ('A1','A2','B1','B2','C1','C2');
create type skill_kind as enum (
  'grammar','vocabulary','reading','listening','writing','speaking',
  'pronunciation','business_communication','quality_terminology');
create type assessment_kind as enum ('diagnostic','weekly','monthly');
create type assessment_status as enum ('in_progress','completed','abandoned');
create type item_type as enum (
  'multiple_choice','sentence_construction','error_correction','translation',
  'reading_passage','listening','email_writing','technical_report','spoken_response','situation');
create type explanation_mode as enum ('arabic_first','mixed','english_first');
create type activity_kind as enum ('grammar','vocabulary','listening','writing','speaking','reading','review','quiz');

-- ---------- helpers ----------
create function set_updated_at() returns trigger language plpgsql as $$
begin new.updated_at = now(); new.version = coalesce(old.version,0) + 1; return new; end $$;

-- ---------- learner ----------
create table profiles (
  user_id uuid primary key references auth.users(id) on delete cascade,
  display_name text,
  job_title text default 'IQC Quality Engineer',
  industry text default 'TV and electronics manufacturing',
  ui_language text not null default 'en' check (ui_language in ('en','ar')),
  explanation_mode explanation_mode not null default 'mixed',
  daily_target_minutes int not null default 60 check (daily_target_minutes between 10 and 240),
  theme text not null default 'system' check (theme in ('light','dark','system')),
  timezone text not null default 'Africa/Cairo',
  reminder_time time,
  version int not null default 1,
  created_at timestamptz not null default now(),
  updated_at timestamptz not null default now()
);
create trigger profiles_upd before update on profiles for each row execute function set_updated_at();

-- ---------- assessment ----------
create table assessment_items (          -- content bank (global)
  id uuid primary key default gen_random_uuid(),
  code text unique not null,
  skill skill_kind not null,
  type item_type not null,
  cefr cefr_level not null,
  difficulty numeric(4,2) not null,       -- IRT-like b parameter, -3..+3
  prompt jsonb not null,                  -- stem, options, passage, audio_text...
  answer_key jsonb,                       -- null for AI-graded items
  rubric jsonb,                           -- for AI-graded items
  tags text[] not null default '{}',
  active boolean not null default true,
  version int not null default 1,
  created_at timestamptz not null default now()
);
create index on assessment_items (skill, cefr) where active;

create table assessments (
  id uuid primary key default gen_random_uuid(),
  user_id uuid not null references auth.users(id) on delete cascade,
  kind assessment_kind not null,
  status assessment_status not null default 'in_progress',
  engine_version text not null,
  started_at timestamptz not null default now(),
  completed_at timestamptz,
  client_id text,                         -- idempotency key for offline sync
  unique (user_id, client_id)
);
create index on assessments (user_id, started_at desc);

create table assessment_answers (
  id uuid primary key default gen_random_uuid(),
  assessment_id uuid not null references assessments(id) on delete cascade,
  user_id uuid not null references auth.users(id) on delete cascade,
  item_id uuid not null references assessment_items(id),
  response jsonb not null,
  score numeric(5,2),
  max_score numeric(5,2) not null default 1,
  grader text not null default 'auto' check (grader in ('auto','ai','manual')),
  evidence jsonb,                         -- why this score (rubric breakdown, errors found)
  time_spent_ms int,
  client_id text,
  answered_at timestamptz not null default now(),
  unique (assessment_id, item_id),
  unique (user_id, client_id)
);

create table skill_estimates (
  id uuid primary key default gen_random_uuid(),
  user_id uuid not null references auth.users(id) on delete cascade,
  assessment_id uuid not null references assessments(id) on delete cascade,
  skill skill_kind not null,
  cefr cefr_level not null,
  score numeric(5,2) not null check (score between 0 and 100),
  confidence numeric(3,2) not null check (confidence between 0 and 1),
  evidence jsonb not null default '[]',
  weaknesses jsonb not null default '[]',
  priorities jsonb not null default '[]',
  created_at timestamptz not null default now(),
  unique (assessment_id, skill)
);
create index on skill_estimates (user_id, skill, created_at desc);

-- ---------- plans ----------
create table learning_plans (
  id uuid primary key default gen_random_uuid(),
  user_id uuid not null references auth.users(id) on delete cascade,
  assessment_id uuid references assessments(id),
  version int not null default 1,
  status text not null default 'active' check (status in ('active','superseded')),
  long_term_objectives jsonb not null default '[]',
  priority_ranking jsonb not null default '[]',   -- [{skill, priority, reasons:[...]}]
  time_allocation jsonb not null default '{}',    -- minutes per activity kind
  rationale text,
  created_at timestamptz not null default now()
);
create index on learning_plans (user_id, created_at desc);

create table learning_milestones (
  id uuid primary key default gen_random_uuid(),
  plan_id uuid not null references learning_plans(id) on delete cascade,
  user_id uuid not null references auth.users(id) on delete cascade,
  period text not null check (period in ('month','week')),
  seq int not null,
  title text not null,
  objectives jsonb not null default '[]',
  target_metrics jsonb not null default '{}',
  due_date date,
  completed_at timestamptz,
  unique (plan_id, period, seq)
);

-- ---------- content ----------
create table courses (
  id uuid primary key default gen_random_uuid(),
  path text not null check (path in ('general','quality','business','writing_lab')),
  title text not null, description text, cefr_from cefr_level, cefr_to cefr_level,
  active boolean not null default true, version int not null default 1
);
create table modules (
  id uuid primary key default gen_random_uuid(),
  course_id uuid not null references courses(id) on delete cascade,
  seq int not null, title text not null, unique (course_id, seq)
);
create table lessons (
  id uuid primary key default gen_random_uuid(),
  module_id uuid not null references modules(id) on delete cascade,
  seq int not null, title text not null,
  skill skill_kind not null, cefr cefr_level not null,
  minutes int not null default 10,
  body jsonb not null,                     -- original explanation blocks (ar/en)
  tags text[] not null default '{}',
  prerequisites uuid[] not null default '{}',
  version int not null default 1,
  unique (module_id, seq)
);
create table exercises (
  id uuid primary key default gen_random_uuid(),
  lesson_id uuid references lessons(id) on delete cascade,
  skill skill_kind not null, type item_type not null, cefr cefr_level not null,
  prompt jsonb not null, answer_key jsonb, rubric jsonb,
  tags text[] not null default '{}', version int not null default 1
);
create table plan_activities (            -- daily plan rows
  id uuid primary key default gen_random_uuid(),
  user_id uuid not null references auth.users(id) on delete cascade,
  plan_id uuid references learning_plans(id) on delete set null,
  plan_date date not null,
  kind activity_kind not null,
  planned_minutes int not null,
  lesson_id uuid references lessons(id),
  exercise_ids uuid[] not null default '{}',
  reason text not null,                   -- every recommendation is explained
  status text not null default 'pending' check (status in ('pending','in_progress','done','skipped')),
  skip_reason text,
  actual_seconds int not null default 0,
  unique (user_id, plan_date, kind)
);
create table learning_sessions (
  id uuid primary key default gen_random_uuid(),
  user_id uuid not null references auth.users(id) on delete cascade,
  plan_date date not null,
  started_at timestamptz not null default now(),
  ended_at timestamptz,
  active_seconds int not null default 0,  -- engaged time, not app-open time
  device text, client_id text,
  unique (user_id, client_id)
);
create table quiz_results (
  id uuid primary key default gen_random_uuid(),
  user_id uuid not null references auth.users(id) on delete cascade,
  exercise_id uuid references exercises(id),
  lesson_id uuid references lessons(id),
  skill skill_kind not null,
  correct boolean, score numeric(5,2), response jsonb, client_id text,
  created_at timestamptz not null default now(),
  unique (user_id, client_id)
);
create table mistakes (
  id uuid primary key default gen_random_uuid(),
  user_id uuid not null references auth.users(id) on delete cascade,
  source text not null check (source in ('assessment','quiz','writing','conversation')),
  source_id uuid,
  skill skill_kind not null,
  category text not null,                 -- e.g. 'article_omission', 'subject_verb_agreement'
  severity smallint not null default 2 check (severity between 1 and 3),
  original text, corrected text, explanation jsonb,
  created_at timestamptz not null default now()
);
create index on mistakes (user_id, category, created_at desc);

-- ---------- vocabulary + SRS ----------
create table vocabulary_terms (
  id uuid primary key default gen_random_uuid(),
  owner_id uuid references auth.users(id) on delete cascade,  -- null = global
  term text not null, arabic text, definition text, pronunciation text,
  example text, professional_use text, related text[] default '{}', common_mistakes text,
  collection text not null default 'general', cefr cefr_level,
  unique nulls not distinct (owner_id, term)
);
create table srs_cards (
  id uuid primary key default gen_random_uuid(),
  user_id uuid not null references auth.users(id) on delete cascade,
  term_id uuid not null references vocabulary_terms(id) on delete cascade,
  ease numeric(4,2) not null default 2.5,
  interval_days int not null default 0,
  repetitions int not null default 0,
  lapses int not null default 0,
  due_at timestamptz not null default now(),
  last_reviewed_at timestamptz,
  version int not null default 1,
  updated_at timestamptz not null default now(),
  unique (user_id, term_id)
);
create index on srs_cards (user_id, due_at);
create trigger srs_upd before update on srs_cards for each row execute function set_updated_at();
create table srs_reviews (                -- append-only history
  id uuid primary key default gen_random_uuid(),
  user_id uuid not null references auth.users(id) on delete cascade,
  card_id uuid not null references srs_cards(id) on delete cascade,
  quality smallint not null check (quality between 0 and 5),
  interval_before int, interval_after int,
  reviewed_at timestamptz not null default now(), client_id text,
  unique (user_id, client_id)
);

-- ---------- writing + conversation ----------
create table writing_submissions (
  id uuid primary key default gen_random_uuid(),
  user_id uuid not null references auth.users(id) on delete cascade,
  doc_type text not null check (doc_type in (
    'quality_report','iqc_report','rma_report','ncr','8d','capa','supplier_email',
    'followup_email','meeting_minutes','problem_statement','presentation')),
  mode text not null check (mode in ('teacher','editor')),
  original_text text not null,            -- never modified
  context jsonb not null default '{}',
  client_id text,
  created_at timestamptz not null default now(),
  unique (user_id, client_id)
);
create table writing_feedback (
  id uuid primary key default gen_random_uuid(),
  submission_id uuid not null references writing_submissions(id) on delete cascade,
  user_id uuid not null references auth.users(id) on delete cascade,
  prompt_version text not null, provider text not null, model text not null,
  errors jsonb not null default '[]',
  scores jsonb not null default '{}',     -- grammar, vocabulary, terminology, tone, clarity, structure
  corrected_text text, professional_text text,
  explanations jsonb not null default '[]',
  facts_preserved boolean,                -- numbers/dates/quantities check result
  followup_exercise jsonb,
  created_at timestamptz not null default now()
);
create table conversations (
  id uuid primary key default gen_random_uuid(),
  user_id uuid not null references auth.users(id) on delete cascade,
  scenario text not null, modality text not null default 'text' check (modality in ('text','voice')),
  started_at timestamptz not null default now(), ended_at timestamptz
);
create table conversation_messages (
  id uuid primary key default gen_random_uuid(),
  conversation_id uuid not null references conversations(id) on delete cascade,
  user_id uuid not null references auth.users(id) on delete cascade,
  role text not null check (role in ('user','assistant','system')),
  content text not null, audio_ref text, created_at timestamptz not null default now()
);
create table conversation_assessments (
  id uuid primary key default gen_random_uuid(),
  conversation_id uuid not null references conversations(id) on delete cascade,
  user_id uuid not null references auth.users(id) on delete cascade,
  scores jsonb not null, repeated_errors jsonb default '[]',
  recommendations jsonb default '[]', created_at timestamptz not null default now()
);

-- ---------- analytics ----------
create table progress_snapshots (
  id uuid primary key default gen_random_uuid(),
  user_id uuid not null references auth.users(id) on delete cascade,
  period text not null check (period in ('day','week','month')),
  period_start date not null,
  metrics jsonb not null,                 -- computed from stored rows only
  readiness jsonb,
  created_at timestamptz not null default now(),
  unique (user_id, period, period_start)
);

-- ---------- resources ----------
create table educational_resources (
  id uuid primary key default gen_random_uuid(),
  title text not null, url text not null unique, provider text not null,
  skill skill_kind, cefr cefr_level, topic text, minutes int,
  integration text not null default 'link_only' check (integration in ('link_only','embed_permitted','redistribution_permitted')),
  verified_at timestamptz
);
create table resource_licenses (
  resource_id uuid primary key references educational_resources(id) on delete cascade,
  license text not null,                  -- e.g. 'CC BY-NC-SA 4.0', 'free-access, all rights reserved'
  license_url text, attribution text not null,
  open_license boolean not null,          -- free access is NOT the same as open license
  verified_by text, verified_at timestamptz
);

-- ---------- AI ----------
create table prompt_versions (
  id uuid primary key default gen_random_uuid(),
  name text not null, version text not null, template text not null,
  created_at timestamptz not null default now(), unique (name, version)
);
create table ai_usage (
  id uuid primary key default gen_random_uuid(),
  user_id uuid not null references auth.users(id) on delete cascade,
  feature text not null, provider text not null, model text not null,
  input_tokens int not null default 0, output_tokens int not null default 0,
  est_cost_usd numeric(10,6) not null default 0,
  latency_ms int, ok boolean not null default true, error text,
  created_at timestamptz not null default now()
);
create index on ai_usage (user_id, created_at desc);

-- ================= Row Level Security =================
do $$
declare t text;
begin
  -- learner-owned: full CRUD on own rows
  foreach t in array array['profiles','learning_sessions','plan_activities','quiz_results','mistakes',
    'srs_cards','writing_submissions','conversations','conversation_messages','progress_snapshots'] loop
    execute format('alter table %I enable row level security', t);
    execute format('create policy %I on %I for all to authenticated using (%s = auth.uid()) with check (%s = auth.uid())',
      t||'_own', t, case when t='profiles' then 'user_id' else 'user_id' end,
      case when t='profiles' then 'user_id' else 'user_id' end);
  end loop;
  -- append-only history: select + insert only (no update/delete => nothing lost)
  foreach t in array array['assessments','assessment_answers','skill_estimates','learning_plans',
    'learning_milestones','srs_reviews','writing_feedback','conversation_assessments','ai_usage'] loop
    execute format('alter table %I enable row level security', t);
    execute format('create policy %I on %I for select to authenticated using (user_id = auth.uid())', t||'_sel', t);
    execute format('create policy %I on %I for insert to authenticated with check (user_id = auth.uid())', t||'_ins', t);
  end loop;
  -- global content: read-only for authenticated
  foreach t in array array['assessment_items','courses','modules','lessons','exercises',
    'educational_resources','resource_licenses','prompt_versions'] loop
    execute format('alter table %I enable row level security', t);
    execute format('create policy %I on %I for select to authenticated using (true)', t||'_read', t);
  end loop;
end $$;

-- assessments may be completed once: allow status/completed_at update on own rows only
create policy assessments_complete on assessments for update to authenticated
  using (user_id = auth.uid() and status = 'in_progress') with check (user_id = auth.uid());
-- milestones can be marked complete
create policy milestones_upd on learning_milestones for update to authenticated
  using (user_id = auth.uid()) with check (user_id = auth.uid());
-- plans: allow superseding old plan
create policy plans_upd on learning_plans for update to authenticated
  using (user_id = auth.uid()) with check (user_id = auth.uid());

-- vocabulary: global rows readable, own rows writable
alter table vocabulary_terms enable row level security;
create policy vocab_read on vocabulary_terms for select to authenticated using (owner_id is null or owner_id = auth.uid());
create policy vocab_write on vocabulary_terms for all to authenticated using (owner_id = auth.uid()) with check (owner_id = auth.uid());

-- auto-create profile on signup
create function handle_new_user() returns trigger language plpgsql security definer set search_path = public as $$
begin insert into profiles (user_id, display_name) values (new.id, split_part(new.email,'@',1)) on conflict do nothing; return new; end $$;
create trigger on_auth_user_created after insert on auth.users for each row execute function handle_new_user();
