-- Phase 1: private member-reminder configuration, preferences, ledger, and dry-run only.
-- This migration deliberately creates NO scheduler, trigger, notification insert,
-- email sender, push sender, or live-delivery function.
begin;

-- Serialize concurrent installations of this migration.
select pg_catalog.pg_advisory_xact_lock(
  pg_catalog.hashtextextended('the-match:member-reminders:migration:v1', 0)
);

create schema if not exists private;
grant usage on schema private to service_role;

-- The live-delivery switch is deliberately OFF on first installation.
create table if not exists private.member_reminder_system_config (
  singleton boolean primary key default true check (singleton),
  live_delivery_enabled boolean not null default false,
  updated_at timestamptz not null default pg_catalog.now()
);
alter table private.member_reminder_system_config enable row level security;
revoke all on table private.member_reminder_system_config from public, anon, authenticated;
grant all on table private.member_reminder_system_config to service_role;
insert into private.member_reminder_system_config(singleton, live_delivery_enabled)
values (true, false)
on conflict (singleton) do nothing;

-- Missing preference rows mean ON. Members cannot access this table in Phase 1;
-- the future Settings UI can be added in a separately approved phase.
create table if not exists private.member_reminder_preferences (
  user_id uuid not null references auth.users(id) on delete cascade,
  reminder_type text not null check (reminder_type = any (array[
    'unseen_likes',
    'unread_messages',
    'new_match',
    'nearby_new_members',
    'inactivity_3_day',
    'inactivity_7_day',
    'inactivity_14_day',
    'profile_no_photo',
    'profile_no_bio',
    'upcoming_events',
    'weekly_digest'
  ]::text[])),
  enabled boolean not null default true,
  updated_at timestamptz not null default pg_catalog.now(),
  primary key (user_id, reminder_type)
);
alter table private.member_reminder_preferences enable row level security;
revoke all on table private.member_reminder_preferences from public, anon, authenticated;
grant all on table private.member_reminder_preferences to service_role;

-- A future live dispatcher must insert a ledger row transactionally before
-- attempting delivery. The unique WAT-day constraint is the central daily cap;
-- the idempotency key prevents duplicate attempts for the same member/type/day.
create table if not exists private.member_reminder_delivery_ledger (
  id uuid primary key default gen_random_uuid(),
  user_id uuid not null references auth.users(id) on delete cascade,
  reminder_type text not null check (reminder_type = any (array[
    'unseen_likes',
    'unread_messages',
    'new_match',
    'nearby_new_members',
    'inactivity_3_day',
    'inactivity_7_day',
    'inactivity_14_day',
    'profile_no_photo',
    'profile_no_bio',
    'upcoming_events',
    'weekly_digest'
  ]::text[])),
  idempotency_key text not null unique,
  wat_day date not null,
  channel text not null check (channel in ('in_app','email','push')),
  delivered_at timestamptz not null default pg_catalog.now(),
  metadata jsonb not null default '{}'::jsonb,
  constraint member_reminder_one_per_wat_day unique (user_id, wat_day)
);
alter table private.member_reminder_delivery_ledger enable row level security;
revoke all on table private.member_reminder_delivery_ledger from public, anon, authenticated;
grant all on table private.member_reminder_delivery_ledger to service_role;
create index if not exists member_reminder_ledger_type_recent_idx
  on private.member_reminder_delivery_ledger(user_id, reminder_type, delivered_at desc);

-- Review-only output. It stores candidates and the reason they would or would
-- not be selected. It contains no member name, email, message body, or precise GPS.
create table if not exists private.member_reminder_dry_runs (
  id bigint generated always as identity primary key,
  run_id uuid not null,
  user_id uuid not null references auth.users(id) on delete cascade,
  reminder_type text not null check (reminder_type = any (array[
    'unseen_likes',
    'unread_messages',
    'new_match',
    'nearby_new_members',
    'inactivity_3_day',
    'inactivity_7_day',
    'inactivity_14_day',
    'profile_no_photo',
    'profile_no_bio',
    'upcoming_events',
    'weekly_digest'
  ]::text[])),
  priority smallint not null,
  actual_count integer not null check (actual_count >= 0),
  metrics jsonb not null default '{}'::jsonb,
  eligible boolean not null,
  selected_for_day boolean not null default false,
  would_send boolean not null default false,
  blocked_reason text,
  idempotency_key text not null,
  evaluated_at timestamptz not null default pg_catalog.now(),
  constraint member_reminder_dry_run_once_per_run
    unique (run_id, user_id, reminder_type)
);
alter table private.member_reminder_dry_runs enable row level security;
revoke all on table private.member_reminder_dry_runs from public, anon, authenticated;
grant all on table private.member_reminder_dry_runs to service_role;
create index if not exists member_reminder_dry_runs_run_idx
  on private.member_reminder_dry_runs(run_id, user_id);
create index if not exists member_reminder_dry_runs_recent_idx
  on private.member_reminder_dry_runs(user_id, reminder_type, evaluated_at desc);

-- Evaluates actual source rows and writes exclusively to
-- private.member_reminder_dry_runs. It never inserts/updates/deletes public.notifications,
-- never writes the delivery ledger, and never calls an external service.
create or replace function private.run_member_reminders_dry_run(
  p_run_id uuid default null
)
returns uuid
language plpgsql
security definer
set search_path = ''
as $function$
declare
  v_run_id uuid := coalesce(p_run_id, gen_random_uuid());
  v_live_enabled boolean := false;
  v_wat_now timestamp without time zone :=
    pg_catalog.timezone('Africa/Lagos', pg_catalog.now());
  v_wat_day date;
  v_quiet_hours boolean;
begin
  -- Serialize dry-run batches so concurrent runs cannot race the candidate review.
  perform pg_catalog.pg_advisory_xact_lock(
    pg_catalog.hashtextextended('the-match:member-reminders:dry-run:v1', 0)
  );

  select coalesce(cfg.live_delivery_enabled, false)
    into v_live_enabled
  from private.member_reminder_system_config cfg
  where cfg.singleton = true;
  v_live_enabled := coalesce(v_live_enabled, false);

  v_wat_day := v_wat_now::date;
  v_quiet_hours :=
    v_wat_now::time >= time '22:00'
    or v_wat_now::time < time '08:00';

  with
  member_base as (
    select
      u.id as user_id,
      p.city,
      p.bio,
      p.age,
      p.gender_identity,
      p.interested_in,
      p.profile_paused,
      p.location_sharing,
      activity.last_seen_at
    from auth.users u
    join public.profiles p on p.id = u.id
    left join private.member_activity_state activity on activity.user_id = u.id
    where u.confirmed_at is not null
      and not exists (
        select 1
        from public.member_moderation mm
        where mm.user_id = u.id
          and (
            mm.status = 'banned'
            or (mm.status = 'suspended' and mm.expires_at > pg_catalog.now())
          )
      )
  ),
  likes_counts as (
    select l.liked_id as user_id, pg_catalog.count(distinct l.liker_id)::integer as n
    from public.likes l
    join public.notifications n
      on n.user_id = l.liked_id
     and n.related_user_id = l.liker_id
     and n.type = 'like'
     and n.is_read = false
    where l.liker_id <> l.liked_id
      and not exists (
        select 1 from public.member_blocks b
        where (b.blocker_id = l.liker_id and b.blocked_id = l.liked_id)
           or (b.blocker_id = l.liked_id and b.blocked_id = l.liker_id)
      )
      and not exists (
        select 1 from public.member_moderation mm
        where mm.user_id in (l.liker_id, l.liked_id)
          and (mm.status = 'banned'
            or (mm.status = 'suspended' and mm.expires_at > pg_catalog.now()))
      )
    group by l.liked_id
  ),
  message_counts as (
    select m.receiver_id as user_id, pg_catalog.count(*)::integer as n
    from public.messages m
    where m.read_at is null
      and m.unsent_at is null
      and m.sender_id <> m.receiver_id
      and not exists (
        select 1 from public.member_blocks b
        where (b.blocker_id = m.sender_id and b.blocked_id = m.receiver_id)
           or (b.blocker_id = m.receiver_id and b.blocked_id = m.sender_id)
      )
      and not exists (
        select 1 from public.member_moderation mm
        where mm.user_id in (m.sender_id, m.receiver_id)
          and (mm.status = 'banned'
            or (mm.status = 'suspended' and mm.expires_at > pg_catalog.now()))
      )
    group by m.receiver_id
  ),
  likes_recent_counts as (
    select l.liked_id as user_id, pg_catalog.count(distinct l.liker_id)::integer as n
    from public.likes l
    where l.created_at >= pg_catalog.now() - interval '7 days'
      and l.liker_id <> l.liked_id
      and not exists (
        select 1 from public.member_blocks b
        where (b.blocker_id = l.liker_id and b.blocked_id = l.liked_id)
           or (b.blocker_id = l.liked_id and b.blocked_id = l.liker_id)
      )
      and not exists (
        select 1 from public.member_moderation mm
        where mm.user_id in (l.liker_id, l.liked_id)
          and (mm.status = 'banned'
            or (mm.status = 'suspended' and mm.expires_at > pg_catalog.now()))
      )
    group by l.liked_id
  ),
  message_recent_counts as (
    select m.receiver_id as user_id, pg_catalog.count(*)::integer as n
    from public.messages m
    where m.created_at >= pg_catalog.now() - interval '7 days'
      and m.unsent_at is null
      and m.sender_id <> m.receiver_id
      and not exists (
        select 1 from public.member_blocks b
        where (b.blocker_id = m.sender_id and b.blocked_id = m.receiver_id)
           or (b.blocker_id = m.receiver_id and b.blocked_id = m.sender_id)
      )
      and not exists (
        select 1 from public.member_moderation mm
        where mm.user_id in (m.sender_id, m.receiver_id)
          and (mm.status = 'banned'
            or (mm.status = 'suspended' and mm.expires_at > pg_catalog.now()))
      )
    group by m.receiver_id
  ),
  match_counts as (
    select l1.liker_id as user_id, pg_catalog.count(*)::integer as n
    from public.likes l1
    join public.likes l2
      on l2.liker_id = l1.liked_id
     and l2.liked_id = l1.liker_id
    where l1.liker_id < l1.liked_id
      and greatest(l1.created_at, l2.created_at)
          >= pg_catalog.now() - interval '7 days'
      and not exists (
        select 1 from public.member_blocks b
        where (b.blocker_id = l1.liker_id and b.blocked_id = l1.liked_id)
           or (b.blocker_id = l1.liked_id and b.blocked_id = l1.liker_id)
      )
      and not exists (
        select 1 from public.member_moderation mm
        where mm.user_id in (l1.liker_id, l1.liked_id)
          and (mm.status = 'banned'
            or (mm.status = 'suspended' and mm.expires_at > pg_catalog.now()))
      )
    group by l1.liker_id
    union all
    select l1.liked_id as user_id, pg_catalog.count(*)::integer as n
    from public.likes l1
    join public.likes l2
      on l2.liker_id = l1.liked_id
     and l2.liked_id = l1.liker_id
    where l1.liker_id < l1.liked_id
      and greatest(l1.created_at, l2.created_at)
          >= pg_catalog.now() - interval '7 days'
      and not exists (
        select 1 from public.member_blocks b
        where (b.blocker_id = l1.liker_id and b.blocked_id = l1.liked_id)
           or (b.blocker_id = l1.liked_id and b.blocked_id = l1.liker_id)
      )
      and not exists (
        select 1 from public.member_moderation mm
        where mm.user_id in (l1.liker_id, l1.liked_id)
          and (mm.status = 'banned'
            or (mm.status = 'suspended' and mm.expires_at > pg_catalog.now()))
      )
    group by l1.liked_id
  ),
  nearby_counts as (
    select viewer.user_id, pg_catalog.count(*)::integer as n
    from member_base viewer
    join public.profiles vp on vp.id = viewer.user_id
    join private.profile_locations vl on vl.user_id = viewer.user_id
    join public.profiles candidate
      on candidate.id <> viewer.user_id
    join auth.users candidate_auth
      on candidate_auth.id = candidate.id
     and candidate_auth.confirmed_at is not null
     and candidate_auth.created_at >= pg_catalog.now() - interval '7 days'
    join private.profile_locations cl on cl.user_id = candidate.id
    where public.is_match_profile_complete(viewer.user_id)
      and public.is_match_profile_complete(candidate.id)
      and coalesce(viewer.profile_paused, false) = false
      and coalesce(candidate.profile_paused, false) = false
      and viewer.age >= 18 and candidate.age >= 18
      and coalesce(viewer.location_sharing, false) = true
      and coalesce(candidate.location_sharing, false) = true
      and coalesce(vl.discovery_sharing, false) = true
      and coalesce(cl.discovery_sharing, false) = true
      and vl.discovery_latitude is not null and vl.discovery_longitude is not null
      and cl.discovery_latitude is not null and cl.discovery_longitude is not null
      and public.calculate_distance_km(
        vl.discovery_latitude, vl.discovery_longitude,
        cl.discovery_latitude, cl.discovery_longitude
      ) <= 50
      and private.member_dating_community(viewer.user_id) is not null
      and private.member_dating_community(candidate.id)
          = private.member_dating_community(viewer.user_id)
      and private.match_preference_accepts_gender(viewer.interested_in, candidate.gender_identity)
      and private.match_preference_accepts_gender(candidate.interested_in, viewer.gender_identity)
      and private.member_meets_partner_preferences(viewer.user_id, candidate.id)
      and private.member_meets_partner_preferences(candidate.id, viewer.user_id)
      and not exists (
        select 1 from public.member_blocks b
        where (b.blocker_id = viewer.user_id and b.blocked_id = candidate.id)
           or (b.blocker_id = candidate.id and b.blocked_id = viewer.user_id)
      )
      and not exists (
        select 1 from public.member_moderation mm
        where mm.user_id in (viewer.user_id, candidate.id)
          and (mm.status = 'banned'
            or (mm.status = 'suspended' and mm.expires_at > pg_catalog.now()))
      )
    group by viewer.user_id
  ),
  photo_counts as (
    select pp.user_id, pg_catalog.count(*)::integer as n
    from public.profile_photos pp
    group by pp.user_id
  ),
  event_counts as (
    select mb.user_id, pg_catalog.count(*)::integer as n
    from member_base mb
    join public.match_events e
      on pg_catalog.lower(pg_catalog.btrim(e.city)) =
         pg_catalog.lower(pg_catalog.btrim(mb.city))
     and e.status = 'published'
     and e.starts_at > pg_catalog.now()
     and e.starts_at <= pg_catalog.now() + interval '7 days'
    where nullif(pg_catalog.btrim(coalesce(mb.city, '')), '') is not null
    group by mb.user_id
  ),
  digest_counts as (
    select
      mb.user_id,
      coalesce(lc.n, 0) as likes_n,
      coalesce(mc.n, 0) as matches_n,
      coalesce(msg.n, 0) as messages_n,
      coalesce(nc.n, 0) as nearby_n,
      coalesce(ec.n, 0) as events_n
    from member_base mb
    left join likes_recent_counts lc on lc.user_id = mb.user_id
    left join (
      select user_id, pg_catalog.sum(n)::integer as n from match_counts group by user_id
    ) mc on mc.user_id = mb.user_id
    left join message_recent_counts msg on msg.user_id = mb.user_id
    left join nearby_counts nc on nc.user_id = mb.user_id
    left join event_counts ec on ec.user_id = mb.user_id
  ),
  candidates as (
    select user_id, 'unseen_likes'::text as reminder_type, 10::smallint as priority,
           n as actual_count, jsonb_build_object('unseen_likes', n) as metrics
    from likes_counts where n > 0
    union all
    select user_id, 'unread_messages', 20, n,
           jsonb_build_object('unread_messages', n)
    from message_counts where n > 0
    union all
    select user_id, 'new_match', 30, pg_catalog.sum(n)::integer,
           jsonb_build_object('new_matches', pg_catalog.sum(n)::integer)
    from match_counts group by user_id having pg_catalog.sum(n) > 0
    union all
    select user_id, 'nearby_new_members', 40, n,
           jsonb_build_object('new_nearby_members', n, 'radius_km', 50)
    from nearby_counts where n > 0
    union all
    select mb.user_id, 'inactivity_3_day', 50, 1,
           jsonb_build_object('inactive_days', 3)
    from member_base mb
    where mb.last_seen_at <= pg_catalog.now() - interval '3 days'
      and mb.last_seen_at > pg_catalog.now() - interval '7 days'
    union all
    select mb.user_id, 'inactivity_7_day', 51, 1,
           jsonb_build_object('inactive_days', 7)
    from member_base mb
    where mb.last_seen_at <= pg_catalog.now() - interval '7 days'
      and mb.last_seen_at > pg_catalog.now() - interval '14 days'
    union all
    select mb.user_id, 'inactivity_14_day', 52, 1,
           jsonb_build_object('inactive_days', 14)
    from member_base mb
    where mb.last_seen_at <= pg_catalog.now() - interval '14 days'
      and mb.last_seen_at > pg_catalog.now() - interval '60 days'
    union all
    select mb.user_id, 'profile_no_photo', 60, 1,
           jsonb_build_object('missing_photo', true)
    from member_base mb
    left join photo_counts pc on pc.user_id = mb.user_id
    where coalesce(pc.n, 0) = 0
    union all
    select mb.user_id, 'profile_no_bio', 61, 1,
           jsonb_build_object('missing_bio', true)
    from member_base mb
    where nullif(pg_catalog.btrim(coalesce(mb.bio, '')), '') is null
    union all
    select user_id, 'upcoming_events', 70, n,
           jsonb_build_object('upcoming_events', n, 'window_days', 7)
    from event_counts where n > 0
    union all
    select dc.user_id, 'weekly_digest', 80,
           (dc.likes_n + dc.matches_n + dc.messages_n + dc.nearby_n + dc.events_n),
           jsonb_build_object(
             'period_days', 7,
             'likes', dc.likes_n,
             'matches', dc.matches_n,
             'messages', dc.messages_n,
             'new_nearby_members', dc.nearby_n,
             'upcoming_events', dc.events_n
           )
    from digest_counts dc
    where (dc.likes_n + dc.matches_n + dc.messages_n + dc.nearby_n + dc.events_n) > 0
  ),
  with_preferences as (
    select
      c.*,
      coalesce(pref.enabled, true) as preference_enabled,
      exists (
        select 1 from private.member_reminder_delivery_ledger ledger
        where ledger.user_id = c.user_id
          and ledger.reminder_type = c.reminder_type
          and ledger.delivered_at > pg_catalog.now() - interval '7 days'
      ) as repeated_within_7_days,
      exists (
        select 1 from private.member_reminder_delivery_ledger ledger
        where ledger.user_id = c.user_id
          and ledger.wat_day = v_wat_day
      ) as already_sent_today
    from candidates c
    left join private.member_reminder_preferences pref
      on pref.user_id = c.user_id
     and pref.reminder_type = c.reminder_type
  ),
  eligible_ranked as (
    select
      wp.user_id,
      wp.reminder_type,
      pg_catalog.row_number() over (
        partition by wp.user_id
        order by wp.priority asc, wp.reminder_type asc
      ) as eligible_rank
    from with_preferences wp
    where wp.preference_enabled
      and not wp.repeated_within_7_days
      and not wp.already_sent_today
  ),
  ranked as (
    select wp.*, er.eligible_rank
    from with_preferences wp
    left join eligible_ranked er
      on er.user_id = wp.user_id
     and er.reminder_type = wp.reminder_type
  )
  insert into private.member_reminder_dry_runs(
    run_id, user_id, reminder_type, priority, actual_count, metrics,
    eligible, selected_for_day, would_send, blocked_reason, idempotency_key
  )
  select
    v_run_id,
    r.user_id,
    r.reminder_type,
    r.priority,
    r.actual_count,
    r.metrics,
    (
      r.preference_enabled
      and not r.repeated_within_7_days
      and not r.already_sent_today
    ) as eligible,
    (
      r.preference_enabled
      and not r.repeated_within_7_days
      and not r.already_sent_today
      and r.eligible_rank = 1
    ) as selected_for_day,
    (
      r.preference_enabled
      and not r.repeated_within_7_days
      and not r.already_sent_today
      and r.eligible_rank = 1
      and v_live_enabled
      and not v_quiet_hours
    ) as would_send,
    case
      when not r.preference_enabled then 'preference_disabled'
      when r.repeated_within_7_days then 'same_type_sent_within_7_days'
      when r.already_sent_today then 'one_reminder_already_sent_today_wat'
      when r.eligible_rank is distinct from 1 then 'higher_priority_reminder_selected'
      when not v_live_enabled then 'global_kill_switch_off'
      when v_quiet_hours then 'quiet_hours_22_to_08_wat'
      else null
    end as blocked_reason,
    pg_catalog.md5(
      r.user_id::text || ':' || r.reminder_type || ':' || v_wat_day::text
    ) as idempotency_key
  from ranked r
  on conflict (run_id, user_id, reminder_type) do update
    set priority = excluded.priority,
        actual_count = excluded.actual_count,
        metrics = excluded.metrics,
        eligible = excluded.eligible,
        selected_for_day = excluded.selected_for_day,
        would_send = excluded.would_send,
        blocked_reason = excluded.blocked_reason,
        idempotency_key = excluded.idempotency_key,
        evaluated_at = pg_catalog.now();

  return v_run_id;
end;
$function$;

revoke all on function private.run_member_reminders_dry_run(uuid)
  from public, anon, authenticated;
grant execute on function private.run_member_reminders_dry_run(uuid)
  to service_role;

-- Central SQL reservation gate for a future sender. This function reserves one
-- ledger slot only; it does not create an in-app notification or contact a channel.
-- It refuses every reservation while the master switch is OFF.
create or replace function private.reserve_member_reminder_delivery(
  p_run_id uuid,
  p_user_id uuid,
  p_reminder_type text,
  p_channel text
)
returns boolean
language plpgsql
security definer
set search_path = ''
as $function$
declare
  v_now_wat timestamp without time zone :=
    pg_catalog.timezone('Africa/Lagos', pg_catalog.now());
  v_inserted integer := 0;
  v_idempotency_key text;
begin
  if p_run_id is null or p_user_id is null or p_reminder_type is null
     or p_channel is null
     or p_channel not in ('in_app','email','push') then
    return false;
  end if;

  if not exists (
    select 1
    from private.member_reminder_system_config cfg
    where cfg.singleton = true
      and cfg.live_delivery_enabled = true
  ) then
    return false;
  end if;

  if v_now_wat::time >= time '22:00' or v_now_wat::time < time '08:00' then
    return false;
  end if;

  if not exists (
    select 1
    from private.member_reminder_dry_runs d
    join auth.users u on u.id = d.user_id and u.confirmed_at is not null
    left join private.member_reminder_preferences pref
      on pref.user_id = d.user_id and pref.reminder_type = d.reminder_type
    where d.run_id = p_run_id
      and d.user_id = p_user_id
      and d.reminder_type = p_reminder_type
      and d.eligible = true
      and d.selected_for_day = true
      and d.evaluated_at >= pg_catalog.now() - interval '30 minutes'
      and coalesce(pref.enabled, true) = true
      and not exists (
        select 1 from private.member_reminder_delivery_ledger prior
        where prior.user_id = d.user_id
          and prior.reminder_type = d.reminder_type
          and prior.delivered_at > pg_catalog.now() - interval '7 days'
      )
      and not exists (
        select 1 from public.member_moderation mm
        where mm.user_id = d.user_id
          and (mm.status = 'banned'
            or (mm.status = 'suspended' and mm.expires_at > pg_catalog.now()))
      )
  ) then
    return false;
  end if;

  select d.idempotency_key
    into v_idempotency_key
  from private.member_reminder_dry_runs d
  where d.run_id = p_run_id
    and d.user_id = p_user_id
    and d.reminder_type = p_reminder_type
    and d.selected_for_day = true
    and d.evaluated_at >= pg_catalog.now() - interval '30 minutes';

  if v_idempotency_key is null then
    return false;
  end if;

  insert into private.member_reminder_delivery_ledger(
    user_id, reminder_type, idempotency_key, wat_day, channel, metadata
  )
  values (
    p_user_id,
    p_reminder_type,
    v_idempotency_key,
    v_now_wat::date,
    p_channel,
    jsonb_build_object('dry_run_id', p_run_id)
  )
  on conflict do nothing;

  get diagnostics v_inserted = row_count;
  return v_inserted = 1;
end;
$function$;

revoke all on function private.reserve_member_reminder_delivery(uuid,uuid,text,text)
  from public, anon, authenticated;
grant execute on function private.reserve_member_reminder_delivery(uuid,uuid,text,text)
  to service_role;

comment on table private.member_reminder_system_config is
  'Private member-reminder master switch. live_delivery_enabled defaults false; Phase 1 adds no live sender.';
comment on table private.member_reminder_preferences is
  'Per-member reminder opt-outs. Missing preference rows are treated as enabled.';
comment on table private.member_reminder_delivery_ledger is
  'Future live-delivery idempotency ledger; unique member/WAT day enforces one reminder daily.';
comment on table private.member_reminder_dry_runs is
  'Private dry-run review output only. No notification, email, push, or delivery-ledger writes.';
comment on function private.run_member_reminders_dry_run(uuid) is
  'Evaluates real member activity and writes only private.member_reminder_dry_runs. Never sends or writes public.notifications.';
comment on function private.reserve_member_reminder_delivery(uuid,uuid,text,text) is
  'Future sender reservation gate. Reserves a unique WAT-day ledger slot only when the kill switch, quiet hours, preferences, dry-run selection, moderation, and seven-day cooldown permit it. Does not send.';

commit;
