-- Message notification privacy and safe media previews.
-- This migration is committed for review only; it is not applied to any database.

begin;

alter table public.member_push_notification_preferences
  add column if not exists show_message_text boolean not null default true,
  add column if not exists notification_sound boolean not null default true;

create or replace function public.notify_match_message()
returns trigger
language plpgsql
security definer
set search_path = ''
as $function$
declare
  v_name text;
  v_show_text boolean := true;
  v_body text;
  v_view_once_reply boolean := false;
  v_is_fresh_media_caption boolean := false;
  v_sender_blocked boolean := false;
  v_sender_ineligible boolean := false;
begin
  if left(new.body, 13) = '[[MATCH_GIFT:' and right(new.body, 2) = ']]' and length(new.body) = 51 then
    return new;
  end if;

  if new.sender_id = new.receiver_id then
    return new;
  end if;

  select nullif(btrim(display_name), '')
    into v_name
  from public.profiles
  where id = new.sender_id;

  select coalesce((
    select p.show_message_text
    from public.member_push_notification_preferences p
    where p.user_id = new.receiver_id
  ), true) into v_show_text;

  if new.reply_to_media_id is not null then
    select coalesce(cm.view_once, false),
           (cm.sender_id = new.sender_id and cm.receiver_id = new.receiver_id
            and cm.created_at > now() - interval '30 seconds')
      into v_view_once_reply, v_is_fresh_media_caption
    from public.chat_media cm
    where cm.id = new.reply_to_media_id
      and (
        (cm.sender_id = new.sender_id and cm.receiver_id = new.receiver_id)
        or (cm.sender_id = new.receiver_id and cm.receiver_id = new.sender_id)
      );
    -- A caption saved immediately after its attachment is represented by
    -- the attachment's Photo/Video notification, avoiding a second alert.
    if v_is_fresh_media_caption then
      return new;
    end if;
  end if;

  select exists (
    select 1
    from public.member_blocks mb
    where (mb.blocker_id = new.sender_id and mb.blocked_id = new.receiver_id)
       or (mb.blocker_id = new.receiver_id and mb.blocked_id = new.sender_id)
  ) into v_sender_blocked;

  select exists (
    select 1
    from public.member_moderation mm
    where mm.user_id = new.sender_id
      and (mm.status = 'banned' or (mm.status = 'suspended' and mm.expires_at > now()))
  ) into v_sender_ineligible;

  if v_sender_blocked or v_sender_ineligible then
    return new;
  end if;

  v_body := case
    when not v_show_text then 'New message from ' || coalesce(v_name, 'A member')
    when v_view_once_reply then 'New message'
    else left(regexp_replace(btrim(coalesce(new.body, 'New message')), '[[:space:]]+', ' ', 'g'), 100)
  end;

  insert into public.notifications (
    user_id, type, title, body, related_user_id, action_url, action_label
  )
  values (
    new.receiver_id,
    'message',
    coalesce(v_name, 'A member'),
    v_body,
    new.sender_id,
    '/#messages',
    'Open messages'
  );

  return new;
end;
$function$;

create or replace function public.notify_match_chat_media()
returns trigger
language plpgsql
security definer
set search_path = ''
as $function$
declare
  v_name text;
  v_show_text boolean := true;
  v_body text;
  v_sender_blocked boolean := false;
  v_sender_ineligible boolean := false;
begin
  if new.sender_id = new.receiver_id then
    return new;
  end if;

  select nullif(btrim(display_name), '')
    into v_name
  from public.profiles
  where id = new.sender_id;

  select coalesce((
    select p.show_message_text
    from public.member_push_notification_preferences p
    where p.user_id = new.receiver_id
  ), true) into v_show_text;

  select exists (
    select 1
    from public.member_blocks mb
    where (mb.blocker_id = new.sender_id and mb.blocked_id = new.receiver_id)
       or (mb.blocker_id = new.receiver_id and mb.blocked_id = new.sender_id)
  ) into v_sender_blocked;

  select exists (
    select 1
    from public.member_moderation mm
    where mm.user_id = new.sender_id
      and (mm.status = 'banned' or (mm.status = 'suspended' and mm.expires_at > now()))
  ) into v_sender_ineligible;

  if v_sender_blocked or v_sender_ineligible then
    return new;
  end if;

  v_body := case
    when not v_show_text then 'New message from ' || coalesce(v_name, 'A member')
    when coalesce(new.view_once, false) then 'New message'
    when new.media_type = 'video' then 'Video'
    when new.media_type in ('audio', 'voice', 'voice_note') then 'Voice note'
    else 'Photo'
  end;

  insert into public.notifications (
    user_id, type, title, body, related_user_id, action_url, action_label
  )
  values (
    new.receiver_id,
    'message',
    coalesce(v_name, 'A member'),
    v_body,
    new.sender_id,
    '/#messages',
    'Open messages'
  );

  return new;
end;
$function$;

drop trigger if exists notify_match_chat_media_after_insert on public.chat_media;
create trigger notify_match_chat_media_after_insert
after insert on public.chat_media
for each row
execute function public.notify_match_chat_media();

commit;
