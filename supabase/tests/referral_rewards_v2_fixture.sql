\set ON_ERROR_STOP on
create extension if not exists pgcrypto;
create schema if not exists auth;
create schema if not exists private;
do $$ begin
  if not exists(select 1 from pg_roles where rolname='anon') then create role anon nologin; end if;
  if not exists(select 1 from pg_roles where rolname='authenticated') then create role authenticated nologin; end if;
end $$;
create table auth.users(id uuid primary key);
create or replace function auth.uid() returns uuid language sql stable as $$
  select nullif(current_setting('request.jwt.claim.sub', true),'')::uuid
$$;
create table public.app_admins(user_id uuid primary key references auth.users(id));
create table public.referral_codes(user_id uuid primary key references auth.users(id), code text unique not null);
create table public.referrals(
 id uuid primary key default gen_random_uuid(),
 referrer_id uuid not null references auth.users(id),
 referred_user_id uuid not null unique references auth.users(id),
 status text not null default 'pending',
 created_at timestamptz not null default now(),
 qualified_at timestamptz
);
create table public.referral_rewards(
 id uuid primary key default gen_random_uuid(),
 recipient_id uuid not null references auth.users(id),
 referral_id uuid references public.referrals(id),
 reward_type text not null check(reward_type in ('referrer','new_member','milestone')),
 premium_days integer not null check(premium_days>0),
 milestone_count integer,
 created_at timestamptz not null default now()
);
create table public.coin_wallets(
 user_id uuid primary key references auth.users(id),
 balance integer not null default 0,
 created_at timestamptz not null default now(),
 updated_at timestamptz not null default now(),
 extra_swipe_credits integer not null default 0
);
create table public.coin_ledger(
 id uuid primary key default gen_random_uuid(),
 user_id uuid not null references auth.users(id),
 amount integer not null check(amount<>0),
 balance_after integer not null check(balance_after>=0),
 entry_type text not null check(entry_type in ('purchase_credit','store_debit','membership_debit','annual_bonus','admin_adjustment','reversal','gift_send','gift_redeem','consistency_reward')),
 reference_id uuid,
 idempotency_key text not null,
 description text not null,
 created_at timestamptz not null default now(),
 unique(user_id,idempotency_key)
);
create table public.premium_memberships(
 user_id uuid primary key references auth.users(id),
 premium_until timestamptz not null,
 premium_started_at timestamptz
);
create table public.profile_boosts(
 id uuid primary key default gen_random_uuid(),
 user_id uuid not null references auth.users(id),
 starts_at timestamptz not null default now(),
 ends_at timestamptz not null,
 created_at timestamptz not null default now()
);
create table public.profile_photos(
 id uuid primary key default gen_random_uuid(),
 user_id uuid not null references auth.users(id),
 position integer not null
);
create table public.likes(
 id uuid primary key default gen_random_uuid(),
 liker_id uuid not null references auth.users(id),
 liked_id uuid not null references auth.users(id),
 created_at timestamptz not null default now()
);
create table public.messages(
 id uuid primary key default gen_random_uuid(),
 sender_id uuid not null references auth.users(id),
 receiver_id uuid not null references auth.users(id),
 body text not null,
 created_at timestamptz not null default now(),
 unsent_at timestamptz
);
