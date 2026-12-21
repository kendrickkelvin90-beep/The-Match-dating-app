-- Expand phone push alerts for meaningful member activity.
-- Existing Stories, event, likes, matches, messages and re-engagement alerts continue
-- to use the notifications table and the existing Firebase/OneSignal webhook.

begin;

alter table public.member_push_notification_preferences
  add column if not exists story_notifications boolean not null default true,
  add column if not exists event_notifications boolean not null default true,
  add column if not exists profile_view_notifications boolean not null default true,
  add column if not exists discovery_notifications boolean not null default true,
  add column if not exists promotion_notifications boolean not null default true,
  add column if not exists account_notifications boolean not null default true;

alter table public.notifications drop constraint if exists notifications_type_check;
alter table public.notifications add constraint notifications_type_check check (
  type = any (array[
    'verification_approved','verification_rejected','verification_reminder',
    'verification_grace_expired','like','match','message','premium_welcome',
    'premium_expired','story_uploaded','story_limit','membership_payment_rejected',
    'coins_credited','coin_purchase_rejected','account_suspended','account_banned',
    'event_published','advertising_campaign_approved','advertising_campaign_rejected',
    'premium_expiring','premium_expiring_soon','member_welcome_back',
    'profile_completion_reminder','profile_viewed','new_member_suggestion',
    'promotional_campaign'
  ]::text[])
);

-- Profile views are recorded only after a signed-in member successfully opens
-- an eligible profile. A pair can generate at most one alert every 24 hours.
create table if not exists private.member_profile_views (
  viewer_id uuid not null references auth.users(id) on delete cascade,
  viewed_user_id uuid not null references auth.users(id) on delete cascade,
  last_notified_at timestamptz not null default now(),
  primary key (viewer_id, viewed_user_id),
  check (viewer_id <> viewed_user_id)
);
alter table private.member_profile_views enable row level security;
revoke all on private.member_profile_views from public, anon, authenticated, service_role;

create or replace function public.record_member_profile_view(target_user_id uuid)
returns boolean
language plpgsql
security definer
set search_path = ''
as $function$
declare
  v_viewer_id uuid := auth.uid();
  v_should_notify boolean := false;
begin
  if v_viewer_id is null or target_user_id is null or target_user_id = v_viewer_id then
    return false;
  end if;

  if not public.can_interact_with_member(target_user_id)
     or not public.is_match_profile_complete(v_viewer_id)
     or not public.is_match_profile_complete(target_user_id)
     or private.member_dating_community(v_viewer_id) is null
     or private.member_dating_community(v_viewer_id) <> private.member_dating_community(target_user_id) then
    return false;
  end if;

  insert into private.member_profile_views(viewer_id, viewed_user_id, last_notified_at)
  values (v_viewer_id, target_user_id, now())
  on conflict (viewer_id, viewed_user_id) do update
    set last_notified_at = excluded.last_notified_at
    where private.member_profile_views.last_notified_at < now() - interval '24 hours'
  returning true into v_should_notify;

  if coalesce(v_should_notify, false) then
    insert into public.notifications(
      user_id, type, title, body, is_read, action_url, action_label
    ) values (
      target_user_id,
      'profile_viewed',
      'Someone viewed your profile',
      'A member stopped by your profile. Open The Match to see what is new.',
      false,
      '/#discover',
      'Explore Discover'
    );
  end if;

  return coalesce(v_should_notify, false);
end;
$function$;
revoke all on function public.record_member_profile_view(uuid) from public, anon;
grant execute on function public.record_member_profile_view(uuid) to authenticated;

-- Remind a recently active member to finish their profile, at most once a week.
create or replace function private.process_profile_completion_reminders()
returns integer
language plpgsql
security definer
set search_path = ''
as $function$
declare
  v_count integer := 0;
begin
  with due as (
    select u.id as user_id,
           coalesce(nullif(btrim(p.display_name), ''), 'there') as display_name
    from auth.users u
    join public.profiles p on p.id = u.id
    where u.confirmed_at is not null
      and u.last_sign_in_at between now() - interval '30 days' and now() - interval '48 hours'
      and not public.is_match_profile_complete(u.id)
      and coalesce(p.moderation_status, 'active') = 'active'
      and not exists (
        select 1 from public.member_moderation mm
        where mm.user_id = u.id
          and (mm.status = 'banned' or (mm.status = 'suspended' and mm.expires_at > now()))
      )
      and not exists (
        select 1 from public.notifications n
        where n.user_id = u.id
          and n.type = 'profile_completion_reminder'
          and n.created_at > now() - interval '7 days'
      )
  ), inserted as (
    insert into public.notifications(user_id,type,title,body,is_read,action_url,action_label)
    select user_id,
      'profile_completion_reminder',
      'Your profile is almost ready',
      'Add the missing details to complete your profile and improve your chances of making meaningful connections.',
      false,
      '/#profile',
      'Complete profile'
    from due
    returning id
  )
  select count(*)::integer into v_count from inserted;

  return v_count;
end;
$function$;
revoke all on function private.process_profile_completion_reminders() from public, anon, authenticated, service_role;

-- Send one weekly, preference-matched discovery nudge only when a genuinely
-- new, complete member is eligible for that recipient under both members'
-- dating preferences and private community rules.
create or replace function private.process_new_member_suggestions()
returns integer
language plpgsql
security definer
set search_path = ''
as $function$
declare
  v_count integer := 0;
begin
  with eligible_viewers as (
    select viewer.id as user_id
    from public.profiles viewer
    join auth.users viewer_auth on viewer_auth.id = viewer.id
    where viewer_auth.confirmed_at is not null
      and viewer_auth.last_sign_in_at > now() - interval '30 days'
      and public.is_match_profile_complete(viewer.id)
      and coalesce(viewer.profile_paused, false) = false
      and coalesce(viewer.moderation_status, 'active') = 'active'
      and exists (
        select 1
        from public.profiles candidate
        join auth.users candidate_auth on candidate_auth.id = candidate.id
        where candidate.id <> viewer.id
          and candidate_auth.confirmed_at is not null
          and candidate_auth.created_at > now() - interval '7 days'
          and public.is_match_profile_complete(candidate.id)
          and coalesce(candidate.profile_paused, false) = false
          and coalesce(candidate.moderation_status, 'active') = 'active'
          and candidate.age >= 18
          and viewer.age >= 18
          and private.member_dating_community(candidate.id) is not null
          and private.member_dating_community(candidate.id) = private.member_dating_community(viewer.id)
          and private.match_preference_accepts_gender(viewer.interested_in, candidate.gender_identity)
          and private.match_preference_accepts_gender(candidate.interested_in, viewer.gender_identity)
          and private.member_meets_partner_preferences(viewer.id, candidate.id)
          and private.member_meets_partner_preferences(candidate.id, viewer.id)
          and not exists (
            select 1 from public.member_blocks b
            where (b.blocker_id = viewer.id and b.blocked_id = candidate.id)
               or (b.blocker_id = candidate.id and b.blocked_id = viewer.id)
          )
          and not exists (
            select 1 from public.member_moderation mm
            where mm.user_id in (viewer.id, candidate.id)
              and (mm.status = 'banned' or (mm.status = 'suspended' and mm.expires_at > now()))
          )
      )
      and not exists (
        select 1 from public.notifications n
        where n.user_id = viewer.id
          and n.type = 'new_member_suggestion'
          and n.created_at > now() - interval '7 days'
      )
  ), inserted as (
    insert into public.notifications(user_id,type,title,body,is_read,action_url,action_label)
    select user_id,
      'new_member_suggestion',
      'New people are waiting to meet you',
      'New members who fit your saved preferences have joined The Match. Take a look at Discover.',
      false,
      '/#discover',
      'Explore members'
    from eligible_viewers
    returning id
  )
  select count(*)::integer into v_count from inserted;

  return v_count;
end;
$function$;
revoke all on function private.process_new_member_suggestions() from public, anon, authenticated, service_role;

-- Notify members about a campaign only after it is approved, paid, live and
-- within its active dates. Each member receives no more than one promo alert
-- every seven days, and can turn this category off in Settings.
create or replace function public.notify_members_of_live_campaign()
returns trigger
language plpgsql
security definer
set search_path = ''
as $function$
begin
  if new.status = 'active'
     and new.payment_status = 'confirmed'
     and new.approved_at is not null
     and new.go_live_at is not null
     and new.go_live_at <= now()
     and new.ends_at > now()
     and (
       tg_op = 'INSERT'
       or old.status is distinct from 'active'
       or old.go_live_at is distinct from new.go_live_at
     ) then
    insert into public.notifications(
      user_id,type,title,body,is_read,action_url,action_label
    )
    select p.id,
      'promotional_campaign',
      'A featured offer is waiting for you',
      left(new.headline || ' — ' || new.description, 450),
      false,
      '/#discover',
      'Explore Discover'
    from public.profiles p
    where public.is_match_profile_complete(p.id)
      and coalesce(p.moderation_status, 'active') = 'active'
      and not exists (
        select 1 from public.member_moderation mm
        where mm.user_id = p.id
          and (mm.status = 'banned' or (mm.status = 'suspended' and mm.expires_at > now()))
      )
      and not exists (
        select 1 from public.notifications n
        where n.user_id = p.id
          and n.type = 'promotional_campaign'
          and n.created_at > now() - interval '7 days'
      );
  end if;
  return new;
end;
$function$;
revoke all on function public.notify_members_of_live_campaign() from public, anon, authenticated;
drop trigger if exists advertising_campaign_notify_members on public.advertising_campaigns;
create trigger advertising_campaign_notify_members
after insert or update of status, go_live_at on public.advertising_campaigns
for each row execute function public.notify_members_of_live_campaign();

do $schedule$
begin
  if exists (select 1 from cron.job where jobname = 'profile-completion-reminders') then
    perform cron.unschedule('profile-completion-reminders');
  end if;
  perform cron.schedule(
    'profile-completion-reminders',
    '0 8 * * *',
    'select private.process_profile_completion_reminders();'
  );

  if exists (select 1 from cron.job where jobname = 'new-member-discovery-suggestions') then
    perform cron.unschedule('new-member-discovery-suggestions');
  end if;
  perform cron.schedule(
    'new-member-discovery-suggestions',
    '30 8 * * *',
    'select private.process_new_member_suggestions();'
  );
end
$schedule$;

commit;
