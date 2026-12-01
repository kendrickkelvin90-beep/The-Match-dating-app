-- Member-controlled push categories and explicit mutual-match notifications.
begin;

create table if not exists public.member_push_notification_preferences (
  user_id uuid primary key references auth.users(id) on delete cascade,
  match_notifications boolean not null default true,
  like_notifications boolean not null default true,
  message_notifications boolean not null default true,
  updated_at timestamptz not null default now()
);

alter table public.member_push_notification_preferences enable row level security;
revoke all privileges on table public.member_push_notification_preferences from public, anon, authenticated;
grant select, insert, update on table public.member_push_notification_preferences to authenticated;
grant select on table public.member_push_notification_preferences to service_role;

drop policy if exists member_push_preferences_read_own on public.member_push_notification_preferences;
create policy member_push_preferences_read_own
  on public.member_push_notification_preferences
  for select to authenticated
  using ((select auth.uid()) = user_id);

drop policy if exists member_push_preferences_insert_own on public.member_push_notification_preferences;
create policy member_push_preferences_insert_own
  on public.member_push_notification_preferences
  for insert to authenticated
  with check ((select auth.uid()) = user_id);

drop policy if exists member_push_preferences_update_own on public.member_push_notification_preferences;
create policy member_push_preferences_update_own
  on public.member_push_notification_preferences
  for update to authenticated
  using ((select auth.uid()) = user_id)
  with check ((select auth.uid()) = user_id);

alter table public.notifications drop constraint if exists notifications_type_check;
alter table public.notifications
  add constraint notifications_type_check check (type = any (array[
    'verification_approved','verification_rejected','verification_reminder',
    'verification_grace_expired','like','match','message','premium_welcome',
    'premium_expired','story_uploaded','story_limit','membership_payment_rejected',
    'coins_credited','coin_purchase_rejected','account_suspended','account_banned',
    'event_published','advertising_campaign_approved','advertising_campaign_rejected',
    'premium_expiring','premium_expiring_soon','member_welcome_back'
  ]::text[]));

create or replace function public.notify_match_message()
returns trigger
language plpgsql
security definer
set search_path = ''
as $function$
declare
  v_name text;
begin
  -- Gift notifications are sent by notify_member_gift_received().
  -- Do not create a second generic notification for the DM delivery marker.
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

  insert into public.notifications (
    user_id,
    type,
    title,
    body,
    related_user_id,
    action_url,
    action_label
  )
  values (
    new.receiver_id,
    'message',
    coalesce(v_name, 'A member'),
    left(new.body, 500),
    new.sender_id,
    '/#messages',
    'Open messages'
  );

  return new;
end;
$function$;

create or replace function public.notify_match_like()
returns trigger
language plpgsql
security definer
set search_path = ''
as $function$
declare
  v_is_mutual boolean := false;
begin
  if new.liker_id = new.liked_id then
    return new;
  end if;

  select exists (
    select 1
    from public.likes reciprocal
    where reciprocal.liker_id = new.liked_id
      and reciprocal.liked_id = new.liker_id
  ) into v_is_mutual;

  if v_is_mutual then
    -- Upgrade the original incoming-like alert to a match alert when possible.
    with prior_like as (
      select n.id
      from public.notifications n
      where n.user_id = new.liker_id
        and n.related_user_id = new.liked_id
        and n.type = 'like'
      order by n.created_at desc, n.id desc
      limit 1
    )
    update public.notifications n
       set type = 'match',
           title = 'It''s a match!',
           body = 'You both liked each other. Open The Match to connect.',
           action_url = '/#matches',
           action_label = 'View match'
      from prior_like
     where n.id = prior_like.id;

    if not found then
      insert into public.notifications(
        user_id, type, title, body, related_user_id, action_url, action_label
      )
      values (
        new.liker_id, 'match', 'It''s a match!',
        'You both liked each other. Open The Match to connect.',
        new.liked_id, '/#matches', 'View match'
      );
    end if;

    insert into public.notifications(
      user_id, type, title, body, related_user_id, action_url, action_label
    )
    values (
      new.liked_id, 'match', 'It''s a match!',
      'You both liked each other. Open The Match to connect.',
      new.liker_id, '/#matches', 'View match'
    );
  else
    insert into public.notifications(
      user_id, type, title, body, related_user_id, action_url, action_label
    )
    values (
      new.liked_id, 'like', 'Someone likes you',
      'Someone likes you on The Match!',
      new.liker_id, '/#likes', 'View likes'
    );
  end if;

  return new;
end;
$function$;

commit;
