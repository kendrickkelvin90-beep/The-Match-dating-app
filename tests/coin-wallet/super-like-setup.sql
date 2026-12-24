-- Minimal existing app tables required to exercise Discover Super Likes.
create table if not exists public.profiles (
  id uuid primary key references auth.users(id) on delete cascade
);
create table if not exists public.likes (
  liker_id uuid not null references auth.users(id) on delete cascade,
  liked_id uuid not null references auth.users(id) on delete cascade,
  created_at timestamptz not null default now(),
  primary key(liker_id, liked_id),
  constraint likes_not_self check (liker_id <> liked_id)
);
insert into public.profiles(id)
select id from auth.users
on conflict(id) do nothing;

-- Minimal membership and interaction helpers used by the current Super Like RPC.
-- Production definitions are supplied by the membership migrations; this disposable
-- test database models only the entitlement decision needed by this integration test.
create or replace function public.is_match_premium(p_user_id uuid)
returns boolean
language sql
stable
as $premium_fixture$
  select exists (
    select 1 from public.match_plus_memberships m
    where m.user_id = p_user_id
      and m.tier in ('quarterly', 'annual')
      and m.expires_at > now()
  );
$premium_fixture$;

create or replace function public.member_can_interact_with_discover_profile(p_member_id uuid)
returns boolean
language sql
stable
as $interaction_fixture$
  select public.can_interact_with_member(p_member_id);
$interaction_fixture$;

-- Disposable message/ticket fixture for Profile Boost first-message tests.
-- The profiles table is created by super-like-setup.sql before this file runs.
create table if not exists public.messages (
  id uuid primary key default gen_random_uuid(),
  sender_id uuid not null references auth.users(id) on delete cascade,
  receiver_id uuid not null references auth.users(id) on delete cascade,
  body text not null,
  created_at timestamptz not null default now(),
  read_at timestamptz
);
alter table public.messages enable row level security;
grant select, insert on public.messages to authenticated;
drop policy if exists messages_fixture_select_participants on public.messages;
create policy messages_fixture_select_participants
  on public.messages for select to authenticated
  using (sender_id=(select auth.uid()) or receiver_id=(select auth.uid()));
drop policy if exists messages_fixture_insert_sender on public.messages;
create policy messages_fixture_insert_sender
  on public.messages for insert to authenticated
  with check (false); -- Only the production mutual-match policy or the new Boost-ticket policy may authorize inserts.
