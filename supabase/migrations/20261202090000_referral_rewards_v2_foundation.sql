-- Referral rewards v2 foundation. Safe to deploy before enabling the new qualification worker.
-- Reward grants are recorded once per member + milestone and are auditable.
begin;

alter table public.referral_rewards
  add column if not exists coin_amount integer not null default 0,
  add column if not exists boost_hours integer not null default 0,
  add column if not exists badge_key text,
  add column if not exists reward_key text;

alter table public.referral_rewards
  drop constraint if exists referral_rewards_reward_type_check;
alter table public.referral_rewards
  add constraint referral_rewards_reward_type_check
  check (reward_type = any (array['referrer','new_member','milestone','coins','boost','badge']));

alter table public.referral_rewards
  add constraint referral_rewards_coin_amount_nonnegative check (coin_amount >= 0),
  add constraint referral_rewards_boost_hours_nonnegative check (boost_hours >= 0);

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

commit;
