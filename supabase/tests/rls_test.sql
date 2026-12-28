\set ON_ERROR_STOP on
insert into auth.users (id,email) values ('11111111-1111-1111-1111-111111111111','a@x.com'),('22222222-2222-2222-2222-222222222222','b@x.com');
-- profile auto-created by trigger
do $$ begin assert (select count(*) from profiles)=2, 'profiles trigger'; end $$;

set role authenticated;
set request.jwt.claim.sub = '11111111-1111-1111-1111-111111111111';
-- A sees only own profile
do $$ begin assert (select count(*) from profiles)=1, 'A sees only own profile'; end $$;
insert into assessments (user_id,kind,engine_version) values ('11111111-1111-1111-1111-111111111111','diagnostic','t');
-- A cannot insert rows for B
do $$ begin
  begin insert into assessments (user_id,kind,engine_version) values ('22222222-2222-2222-2222-222222222222','diagnostic','t');
    raise exception 'FAIL: cross-user insert allowed';
  exception when insufficient_privilege then null; end;
end $$;
-- history is append-only: delete removes nothing
delete from assessments;
do $$ begin assert (select count(*) from assessments)=1, 'assessments not deletable'; end $$;

set request.jwt.claim.sub = '22222222-2222-2222-2222-222222222222';
do $$ begin assert (select count(*) from assessments)=0, 'B cannot see A assessments'; end $$;
-- global vocab visible, other users' private vocab hidden
reset role;
insert into vocabulary_terms (owner_id,term) values (null,'defect'),('11111111-1111-1111-1111-111111111111','private-a');
set role authenticated;
do $$ begin assert (select count(*) from vocabulary_terms)=1, 'B sees only global vocab'; end $$;
reset role;
select 'RLS TESTS PASSED' as result;
