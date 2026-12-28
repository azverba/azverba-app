-- Add only the metadata needed for ordered, idempotent conversation turns.
alter table conversation_messages add column if not exists turn_index int;
alter table conversation_messages add column if not exists client_id uuid;
create unique index if not exists conversation_turn_order on conversation_messages (conversation_id,turn_index);
create unique index if not exists conversation_turn_client on conversation_messages (user_id,client_id) where client_id is not null;
alter table conversation_assessments add column if not exists message_id uuid references conversation_messages(id) on delete cascade;
alter table conversation_assessments add column if not exists feedback jsonb;
create unique index if not exists conversation_feedback_message on conversation_assessments (message_id) where message_id is not null;
-- Keep child records attached to a conversation owned by the same learner.
create policy conversation_messages_parent on conversation_messages as restrictive for all to authenticated
 using (exists(select 1 from conversations c where c.id=conversation_id and c.user_id=auth.uid()))
 with check (exists(select 1 from conversations c where c.id=conversation_id and c.user_id=auth.uid()));
create policy conversation_assessments_parent on conversation_assessments as restrictive for all to authenticated
 using (exists(select 1 from conversations c where c.id=conversation_id and c.user_id=auth.uid()))
 with check (exists(select 1 from conversations c where c.id=conversation_id and c.user_id=auth.uid()));
