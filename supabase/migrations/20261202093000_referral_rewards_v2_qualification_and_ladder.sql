-- Referral rewards v2: qualification, idempotent rewards, and invitee signup coins.
-- This migration is intentionally additive. It does not alter auth, signup, or profile flows.
begin;

alter table public.referral_rewards
  add column if not exists coin_amount integer not null default 0,
  add column if not exists boost_hours integer not null default 0,
  add column if not exists badge_key text,
  add column if not exists reward_key text;

do $$
declare c record;
begin
  for c in
    select conname
    from pg_constraint
    where conrelid = 'public.referral_rewards'::regclass
      and contype = 'c'
      and pg_get_constraintdef(oid) ilike '%premium_days%'
  loop
    execute format('alter table public.referral_rewards drop constraint %I', c.conname);
  end loop;
end $$;

alter table public.referral_rewards
  add constraint referral_rewards_premium_days_nonnegative check (premium_days >= 0),
  add constraint referral_rewards_coin_amount_nonnegative check (coin_amount >= 0),
  add constraint referral_rewards_boost_hours_nonnegative check (boost_hours >= 0);

alter table public.referral_rewards
  drop constraint if exists referral_rewards_reward_type_check;
alter table public.referral_rewards
  add constraint referral_rewards_reward_type_check
  check (reward_type = any (array['referrer','new_member','milestone','coins','boost','badge']));

create unique index if not exists referral_rewards_recipient_reward_key_uidx
  on public.referral_rewards(recipient_id, reward_key)
  where reward_key is not null;

create table if not exists public.referral_abuse_flags (
  id uuid primary key default gen_random_uuid(),
  referral_id uuid references public.referrals(id) on delete set null,
  referrer_id uuid not null references auth.users(id) on delete cascade,
  referred_user_id uuid not null references auth.users(id) on delete cascade,
  flag_type text not null,
  details jsonb not null default '{}'::jsonb,
  status text not null default 'open' check (status in ('open','reviewed','dismissed')),
  created_at timestamptz not null default now(),
  reviewed_at timestamptz,
  reviewed_by uuid references auth.users(id) on delete set null
);
create index if not exists referral_abuse_flags_status_created_idx
  on public.referral_abuse_flags(status, created_at desc);
alter table public.referral_abuse_flags enable row level security;
revoke all on public.referral_abuse_flags from anon, authenticated;
grant select on public.referral_abuse_flags to authenticated;
drop policy if exists referral_abuse_flags_admin_read on public.referral_abuse_flags;
create policy referral_abuse_flags_admin_read on public.referral_abuse_flags
  for select to authenticated using (
    exists (select 1 from public.app_admins a where a.user_id = (select auth.uid()))
  );

create table if not exists public.member_ambassador_badges (
  user_id uuid primary key references auth.users(id) on delete cascade,
  badge_key text not null default 'top_ambassador',
  awarded_at timestamptz not null default now()
);
alter table public.member_ambassador_badges enable row level security;
revoke all on public.member_ambassador_badges from anon, authenticated;

create or replace function private.grant_referral_coin_reward(
  p_user_id uuid, p_amount integer, p_reward_key text, p_description text,
  p_referral_id uuid default null, p_milestone integer default null
) returns boolean
language plpgsql security definer set search_path = ''
as $$
declare v_reward_id uuid; v_balance integer;
begin
  if p_amount <= 0 then return false; end if;
  insert into public.referral_rewards
    (recipient_id, referral_id, reward_type, premium_days, milestone_count, coin_amount, reward_key)
  values
    (p_user_id, p_referral_id, case when p_milestone is null then 'new_member' else 'milestone' end,
     0, p_milestone, p_amount, p_reward_key)
  on conflict (recipient_id, reward_key) where reward_key is not null do nothing
  returning id into v_reward_id;
  if v_reward_id is null then return false; end if;

  insert into public.coin_wallets(user_id, balance, updated_at)
  values (p_user_id, p_amount, now())
  on conflict (user_id) do update
    set balance = public.coin_wallets.balance + excluded.balance,
        updated_at = now()
  returning balance into v_balance;

  insert into public.coin_ledger(user_id, amount, balance_after, entry_type, reference_id, idempotency_key, description)
  values (p_user_id, p_amount, v_balance, 'consistency_reward', v_reward_id, p_reward_key, p_description)
  on conflict (user_id, idempotency_key) do nothing;
  return true;
end;
$$;

create or replace function private.grant_referral_premium_reward(
  p_user_id uuid, p_days integer, p_reward_key text, p_milestone integer
) returns boolean
language plpgsql security definer set search_path = ''
as $$
declare v_reward_id uuid;
begin
  insert into public.referral_rewards
    (recipient_id, referral_id, reward_type, premium_days, milestone_count, reward_key)
  values (p_user_id, null, 'milestone', p_days, p_milestone, p_reward_key)
  on conflict (recipient_id, reward_key) where reward_key is not null do nothing
  returning id into v_reward_id;
  if v_reward_id is null then return false; end if;

  insert into public.premium_memberships(user_id, premium_until, premium_started_at)
  values (p_user_id, now() + make_interval(days => p_days), now())
  on conflict (user_id) do update
    set premium_until = greatest(public.premium_memberships.premium_until, now())
                         + make_interval(days => p_days),
        premium_started_at = coalesce(public.premium_memberships.premium_started_at, now());
  return true;
end;
$$;

create or replace function private.grant_referral_boost_reward(
  p_user_id uuid, p_hours integer, p_reward_key text, p_milestone integer
) returns boolean
language plpgsql security definer set search_path = ''
as $$
declare v_reward_id uuid;
begin
  insert into public.referral_rewards
    (recipient_id, referral_id, reward_type, premium_days, milestone_count, boost_hours, reward_key)
  values (p_user_id, null, 'milestone', 0, p_milestone, p_hours, p_reward_key)
  on conflict (recipient_id, reward_key) where reward_key is not null do nothing
  returning id into v_reward_id;
  if v_reward_id is null then return false; end if;

  insert into public.profile_boosts(user_id, starts_at, ends_at)
  values (p_user_id, now(), now() + make_interval(hours => p_hours));
  return true;
end;
$$;

create or replace function private.grant_referral_milestones(p_referrer_id uuid)
returns void
language plpgsql security definer set search_path = ''
as $$
declare
  v_count integer;
  v_had_old_10_premium boolean;
begin
  perform pg_advisory_xact_lock(hashtextextended(p_referrer_id::text, 913771));
  select count(*) into v_count
  from public.referrals
  where referrer_id = p_referrer_id and status = 'successful';

  if v_count >= 1 then
    perform private.grant_referral_coin_reward(p_referrer_id, 10, 'referral_milestone_1', 'Referral milestone: 1 successful invite', null, 1);
  end if;
  if v_count >= 3 then
    perform private.grant_referral_coin_reward(p_referrer_id, 30, 'referral_milestone_3', 'Referral milestone: 3 successful invites', null, 3);
  end if;
  if v_count >= 5 then
    perform private.grant_referral_boost_reward(p_referrer_id, 24, 'referral_milestone_5', 5);
  end if;
  if v_count >= 10 then
    select exists (
      select 1 from public.referral_rewards
      where recipient_id = p_referrer_id and milestone_count = 10
        and premium_days >= 3
    ) into v_had_old_10_premium;
    if not v_had_old_10_premium then
      perform private.grant_referral_premium_reward(p_referrer_id, 3, 'referral_milestone_10_premium', 10);
    end if;
    perform private.grant_referral_coin_reward(p_referrer_id, 50, 'referral_milestone_10_coins', 'Referral milestone: 10 successful invites', null, 10);
  end if;
  if v_count >= 20 and not exists (
    select 1 from public.referral_rewards
    where recipient_id = p_referrer_id and milestone_count = 20 and premium_days >= 7
  ) then
    perform private.grant_referral_premium_reward(p_referrer_id, 7, 'referral_milestone_20', 20);
  end if;
  if v_count >= 50 then
    perform private.grant_referral_premium_reward(p_referrer_id, 30, 'referral_milestone_50', 50);
    insert into public.member_ambassador_badges(user_id, badge_key)
    values (p_referrer_id, 'top_ambassador')
    on conflict (user_id) do nothing;
    insert into public.referral_rewards
      (recipient_id, referral_id, reward_type, premium_days, milestone_count, badge_key, reward_key)
    values (p_referrer_id, null, 'badge', 0, 50, 'top_ambassador', 'referral_milestone_50_badge')
    on conflict (recipient_id, reward_key) where reward_key is not null do nothing;
  end if;
end;
$$;

create or replace function private.flag_referral_burst()
returns trigger
language plpgsql security definer set search_path = ''
as $function$
declare v_recent_count integer;
begin
  select count(*) into v_recent_count
  from public.referrals
  where referrer_id = new.referrer_id
    and created_at >= now() - interval '10 minutes';
  if v_recent_count >= 5 and not exists (
    select 1 from public.referral_abuse_flags
    where referral_id = new.id and flag_type = 'rapid_referral_signups'
  ) then
    insert into public.referral_abuse_flags
      (referral_id, referrer_id, referred_user_id, flag_type, details)
    values
      (new.id, new.referrer_id, new.referred_user_id, 'rapid_referral_signups',
       jsonb_build_object('referrals_in_10_minutes', v_recent_count));
  end if;
  return new;
end;
$function$;

drop trigger if exists referral_burst_abuse_flag on public.referrals;
create trigger referral_burst_abuse_flag
after insert on public.referrals
for each row execute function private.flag_referral_burst();

create or replace function private.evaluate_referral_qualification(p_referred_user_id uuid)
returns void
language plpgsql security definer set search_path = ''
as $$
declare v_referral public.referrals%rowtype;
begin
  select * into v_referral
  from public.referrals
  where referred_user_id = p_referred_user_id and status = 'pending'
  for update;
  if not found then return; end if;

  if not exists (
    select 1 from public.profile_photos
    where user_id = p_referred_user_id and position = 0
  ) then return; end if;

  if not (
    exists (select 1 from public.likes where liker_id = p_referred_user_id)
    or exists (select 1 from public.messages where sender_id = p_referred_user_id and unsent_at is null)
  ) then return; end if;

  update public.referrals
  set status = 'successful', qualified_at = now()
  where id = v_referral.id and status = 'pending';

  if found then
    perform private.grant_referral_milestones(v_referral.referrer_id);
  end if;
end;
$$;

create or replace function private.on_referral_activity_qualify()
returns trigger
language plpgsql security definer set search_path = ''
as $$
begin
  if tg_table_name = 'profile_photos' then
    if new.position = 0 then perform private.evaluate_referral_qualification(new.user_id); end if;
  elsif tg_table_name = 'likes' then
    perform private.evaluate_referral_qualification(new.liker_id);
  elsif tg_table_name = 'messages' then
    if new.unsent_at is null then perform private.evaluate_referral_qualification(new.sender_id); end if;
  end if;
  return new;
end;
$$;

drop trigger if exists referral_main_photo_qualifies on public.profile_photos;
drop trigger if exists referral_main_photo_qualification_v2 on public.profile_photos;
create trigger referral_main_photo_qualification_v2
after insert or update of position on public.profile_photos
for each row execute function private.on_referral_activity_qualify();

drop trigger if exists referral_like_qualification_v2 on public.likes;
create trigger referral_like_qualification_v2
after insert on public.likes
for each row execute function private.on_referral_activity_qualify();

drop trigger if exists referral_message_qualification_v2 on public.messages;
create trigger referral_message_qualification_v2
after insert on public.messages
for each row execute function private.on_referral_activity_qualify();

create or replace function public.apply_referral_code(p_code text)
returns boolean
language plpgsql security definer set search_path = ''
as $$
declare
  v_user uuid := auth.uid();
  v_referrer uuid;
  v_referral_id uuid;
begin
  if v_user is null then raise exception 'You must be signed in.'; end if;
  select user_id into v_referrer
  from public.referral_codes where code = upper(trim(p_code));
  if v_referrer is null then raise exception 'That referral code is invalid.'; end if;
  if v_referrer = v_user then raise exception 'You cannot use your own referral code.'; end if;
  if exists (select 1 from public.profile_photos where user_id = v_user and position = 0) then
    raise exception 'Referral codes must be applied before your main photo is uploaded.';
  end if;

  insert into public.referrals(referrer_id, referred_user_id)
  values (v_referrer, v_user)
  returning id into v_referral_id;

  perform private.grant_referral_coin_reward(
    v_user, 20, 'referral_invitee_signup_20', 'Welcome reward for joining with a referral code',
    v_referral_id, null
  );
  return true;
exception
  when unique_violation then
    raise exception 'This account has already used a referral code.';
end;
$$;

-- Re-evaluate pending referrals that already satisfy both requirements.
do $$
declare r record;
begin
  for r in select referred_user_id from public.referrals where status = 'pending' loop
    perform private.evaluate_referral_qualification(r.referred_user_id);
  end loop;
end $$;

-- Safe backfill: only grant newly introduced milestone rewards to already-qualified users.
-- The helper is idempotent. Existing 10-referral Premium awards are detected and never repeated.
do $$
declare r record;
begin
  for r in
    select distinct referrer_id
    from public.referrals
    where status = 'successful'
  loop
    perform private.grant_referral_milestones(r.referrer_id);
  end loop;
end $$;

revoke all on function private.grant_referral_coin_reward(uuid,integer,text,text,uuid,integer) from public, anon, authenticated;
revoke all on function private.grant_referral_premium_reward(uuid,integer,text,integer) from public, anon, authenticated;
revoke all on function private.grant_referral_boost_reward(uuid,integer,text,integer) from public, anon, authenticated;
revoke all on function private.grant_referral_milestones(uuid) from public, anon, authenticated;
revoke all on function private.evaluate_referral_qualification(uuid) from public, anon, authenticated;
revoke all on function private.flag_referral_burst() from public, anon, authenticated;
revoke all on function private.on_referral_activity_qualify() from public, anon, authenticated;
revoke all on function public.apply_referral_code(text) from public, anon;
grant execute on function public.apply_referral_code(text) to authenticated;

commit;
