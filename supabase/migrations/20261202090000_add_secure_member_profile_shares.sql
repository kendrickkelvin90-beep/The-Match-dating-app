-- Secure, owner-controlled share links for public profile previews.
create table if not exists public.member_profile_shares (
  user_id uuid primary key references auth.users(id) on delete cascade,
  token text not null unique check (length(token) = 64),
  enabled boolean not null default true,
  created_at timestamptz not null default now(),
  updated_at timestamptz not null default now()
);

alter table public.member_profile_shares enable row level security;
revoke all on table public.member_profile_shares from anon, authenticated;
grant all on table public.member_profile_shares to service_role;

comment on table public.member_profile_shares is
  'Private owner-controlled share tokens. Access is mediated only by the share-profile Edge Function.';
