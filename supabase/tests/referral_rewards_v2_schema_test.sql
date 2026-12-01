-- Read-only schema smoke tests for referral rewards v2.
-- Run with: psql <database-url> -f supabase/tests/referral_rewards_v2_schema_test.sql
-- These checks do not create test members or issue rewards.

do $$
begin
  if not exists (
    select 1 from pg_proc
    where pronamespace = 'private'::regnamespace
      and proname = 'evaluate_referral_qualification'
  ) then
    raise exception 'Missing private.evaluate_referral_qualification';
  end if;

  if not exists (
    select 1 from pg_proc
    where pronamespace = 'private'::regnamespace
      and proname = 'grant_referral_milestones'
  ) then
    raise exception 'Missing private.grant_referral_milestones';
  end if;

  if not exists (
    select 1 from pg_trigger
    where tgrelid = 'public.profile_photos'::regclass
      and tgname = 'referral_main_photo_qualification_v2'
      and not tgisinternal
  ) then
    raise exception 'Missing main-photo qualification trigger';
  end if;

  if exists (
    select 1 from pg_trigger
    where tgrelid = 'public.profile_photos'::regclass
      and tgname = 'referral_main_photo_qualifies'
      and not tgisinternal
  ) then
    raise exception 'Legacy photo-only qualification trigger is still active';
  end if;

  if not exists (
    select 1 from pg_trigger
    where tgrelid = 'public.referrals'::regclass
      and tgname = 'referral_burst_abuse_flag'
      and not tgisinternal
  ) then
    raise exception 'Missing referral burst abuse trigger';
  end if;

  if not exists (
    select 1 from pg_trigger
    where tgrelid = 'public.likes'::regclass
      and tgname = 'referral_like_qualification_v2'
      and not tgisinternal
  ) then
    raise exception 'Missing Like qualification trigger';
  end if;

  if not exists (
    select 1 from pg_trigger
    where tgrelid = 'public.messages'::regclass
      and tgname = 'referral_message_qualification_v2'
      and not tgisinternal
  ) then
    raise exception 'Missing message qualification trigger';
  end if;

  if not exists (
    select 1 from pg_indexes
    where schemaname = 'public'
      and indexname = 'referral_rewards_recipient_reward_key_uidx'
  ) then
    raise exception 'Missing idempotent referral reward index';
  end if;

  if not exists (
    select 1 from information_schema.columns
    where table_schema = 'public' and table_name = 'referral_rewards'
      and column_name = 'coin_amount'
  ) then
    raise exception 'Missing referral reward coin_amount column';
  end if;

  if not exists (
    select 1 from information_schema.columns
    where table_schema = 'public' and table_name = 'referral_rewards'
      and column_name = 'boost_hours'
  ) then
    raise exception 'Missing referral reward boost_hours column';
  end if;
end;
$$;
