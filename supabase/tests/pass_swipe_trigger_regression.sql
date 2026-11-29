-- Regression test for profile_passes invoking the likes swipe trigger.
-- Run in an isolated PostgreSQL test database after migrations are applied.
begin;

select set_config('request.jwt.claim.sub', '00000000-0000-4000-8000-000000000001', true);

create temporary table profile_passes (
  passer_id uuid not null,
  passed_id uuid not null,
  created_at timestamptz not null default now()
);

create trigger regression_pass_swipe
before insert on profile_passes
for each row execute function public.enforce_daily_swipe_limit();

-- Must succeed: profile_passes rows do not have NEW.liked_id.
insert into profile_passes (passer_id, passed_id)
values (
  '00000000-0000-4000-8000-000000000001',
  '00000000-0000-4000-8000-000000000002'
);

rollback;
