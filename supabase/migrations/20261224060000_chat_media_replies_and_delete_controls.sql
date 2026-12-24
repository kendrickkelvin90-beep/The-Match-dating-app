-- Chat media replies and per-user / everyone deletion controls.
-- This migration is committed to the chat-media feature branch only.

alter table public.messages
  add column if not exists reply_to_media_id uuid;

do $$
begin
  if not exists (
    select 1 from pg_constraint
    where conrelid = 'public.messages'::regclass
      and conname = 'messages_reply_to_media_id_fkey'
  ) then
    alter table public.messages
      add constraint messages_reply_to_media_id_fkey
      foreign key (reply_to_media_id)
      references public.chat_media(id)
      on delete set null;
  end if;
end;
$$;

create index if not exists messages_reply_to_media_id_idx
  on public.messages(reply_to_media_id)
  where reply_to_media_id is not null;

alter table public.chat_media
  add column if not exists deleted_at timestamptz,
  add column if not exists deleted_by uuid references auth.users(id),
  add column if not exists reply_to_message_id uuid references public.messages(id) on delete set null,
  add column if not exists reply_to_media_id uuid references public.chat_media(id) on delete set null;

create or replace function public.validate_chat_media_reply()
returns trigger
language plpgsql
security definer
set search_path = ''
as $$
declare
  v_message public.messages%rowtype;
  v_media public.chat_media%rowtype;
begin
  if new.reply_to_message_id is not null and new.reply_to_media_id is not null then
    raise exception 'A media item can reply to only one message or media item';
  end if;

  if new.reply_to_message_id is not null then
    select * into v_message from public.messages where id = new.reply_to_message_id;
    if not found or v_message.unsent_at is not null or not (
      (v_message.sender_id = new.sender_id and v_message.receiver_id = new.receiver_id)
      or (v_message.sender_id = new.receiver_id and v_message.receiver_id = new.sender_id)
    ) then
      raise exception 'The reply target is not available in this conversation';
    end if;
  elsif new.reply_to_media_id is not null then
    if new.reply_to_media_id = new.id then
      raise exception 'A media item cannot reply to itself';
    end if;
    select * into v_media from public.chat_media where id = new.reply_to_media_id;
    if not found or v_media.deleted_at is not null or not (
      (v_media.sender_id = new.sender_id and v_media.receiver_id = new.receiver_id)
      or (v_media.sender_id = new.receiver_id and v_media.receiver_id = new.sender_id)
    ) then
      raise exception 'The media reply target is not available in this conversation';
    end if;
  end if;
  return new;
end;
$$;

drop trigger if exists validate_chat_media_reply on public.chat_media;
create trigger validate_chat_media_reply
before insert or update of reply_to_message_id, reply_to_media_id, sender_id, receiver_id
on public.chat_media
for each row execute function public.validate_chat_media_reply();

create table if not exists public.chat_media_hidden_for (
  media_id uuid not null references public.chat_media(id) on delete cascade,
  user_id uuid not null references auth.users(id) on delete cascade,
  hidden_at timestamptz not null default now(),
  primary key (media_id, user_id)
);

alter table public.chat_media_hidden_for enable row level security;
revoke all on public.chat_media_hidden_for from public, anon, authenticated;
grant select on public.chat_media_hidden_for to authenticated;

drop policy if exists chat_media_hidden_for_read_own on public.chat_media_hidden_for;
create policy chat_media_hidden_for_read_own
on public.chat_media_hidden_for
for select to authenticated
using (user_id = (select auth.uid()));

create or replace function public.validate_chat_message_reply()
returns trigger
language plpgsql
security definer
set search_path = ''
as $$
declare
  v_target public.messages%rowtype;
  v_media public.chat_media%rowtype;
begin
  if new.reply_to_message_id is not null and new.reply_to_media_id is not null then
    raise exception 'A message can reply to only one message or media item';
  end if;

  if new.reply_to_message_id is not null then
    if new.reply_to_message_id = new.id then
      raise exception 'A message cannot reply to itself';
    end if;

    select * into v_target
    from public.messages
    where id = new.reply_to_message_id;

    if not found
       or v_target.unsent_at is not null
       or not (
         (v_target.sender_id = new.sender_id and v_target.receiver_id = new.receiver_id)
         or
         (v_target.sender_id = new.receiver_id and v_target.receiver_id = new.sender_id)
       ) then
      raise exception 'The reply target is not available in this conversation';
    end if;
  elsif new.reply_to_media_id is not null then
    select * into v_media
    from public.chat_media
    where id = new.reply_to_media_id;

    if not found
       or v_media.deleted_at is not null
       or not (
         (v_media.sender_id = new.sender_id and v_media.receiver_id = new.receiver_id)
         or
         (v_media.sender_id = new.receiver_id and v_media.receiver_id = new.sender_id)
       ) then
      raise exception 'The media reply target is not available in this conversation';
    end if;
  end if;

  return new;
end;
$$;

drop trigger if exists validate_chat_message_reply on public.messages;
create trigger validate_chat_message_reply
before insert or update of reply_to_message_id, reply_to_media_id, sender_id, receiver_id
on public.messages
for each row execute function public.validate_chat_message_reply();

create or replace function public.hide_chat_media_for_me(p_media_id uuid)
returns boolean
language plpgsql
security definer
set search_path = ''
as $$
declare
  v_media public.chat_media%rowtype;
  v_user uuid := auth.uid();
begin
  if v_user is null then raise exception 'Please sign in.'; end if;

  select * into v_media
  from public.chat_media
  where id = p_media_id
  for share;

  if not found or v_user not in (v_media.sender_id, v_media.receiver_id) then
    raise exception 'Media not found or access denied.';
  end if;

  insert into public.chat_media_hidden_for(media_id, user_id)
  values (p_media_id, v_user)
  on conflict do nothing;

  return true;
end;
$$;

revoke all on function public.hide_chat_media_for_me(uuid) from public, anon;
grant execute on function public.hide_chat_media_for_me(uuid) to authenticated;

create or replace function public.mark_chat_media_deleted_for_everyone(p_media_id uuid)
returns table(storage_path text)
language plpgsql
security definer
set search_path = ''
as $$
declare
  v_media public.chat_media%rowtype;
  v_user uuid := auth.uid();
begin
  if v_user is null then raise exception 'Please sign in.'; end if;

  select * into v_media
  from public.chat_media
  where id = p_media_id
  for update;

  if not found then raise exception 'Media not found.'; end if;
  if v_media.sender_id <> v_user then
    raise exception 'Only the sender can delete media for everyone.';
  end if;
  if public.can_chat_with_member(v_media.receiver_id) is distinct from true then
    raise exception 'This conversation is unavailable.';
  end if;

  if v_media.deleted_at is null then
    if v_media.created_at < now() - interval '15 minutes' then
      raise exception 'You can delete media for everyone only within 15 minutes.';
    end if;

    update public.chat_media
    set deleted_at = now(), deleted_by = v_user
    where id = p_media_id;
  elsif v_media.deleted_by <> v_user then
    raise exception 'This media was already deleted.';
  end if;

  return query select v_media.storage_path;
end;
$$;

revoke all on function public.mark_chat_media_deleted_for_everyone(uuid) from public, anon;
grant execute on function public.mark_chat_media_deleted_for_everyone(uuid) to authenticated;
