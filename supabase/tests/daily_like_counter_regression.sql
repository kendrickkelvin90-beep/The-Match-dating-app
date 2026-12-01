-- Regression test: only Likes count toward the daily free allowance.
-- Run against an isolated Supabase/Postgres test database after migrations.
begin;

do $test$
declare
  v_user uuid;
  v_target uuid;
  v_before integer;
  v_after integer;
begin
  select id into v_user from auth.users order by created_at limit 1;
  if v_user is null then
    raise exception 'A test auth user is required.';
  end if;

  select id into v_target from auth.users where id <> v_user limit 1;
  v_target := coalesce(v_target, v_user);
  perform set_config('request.jwt.claim.sub', v_user::text, true);

  select public.get_my_daily_swipe_count() into v_before;

  insert into public.match_swipe_history(user_id, target_user_id, action, created_at)
  values (v_user, v_target, 'pass', now());

  select public.get_my_daily_swipe_count() into v_after;
  if v_after <> v_before then
    raise exception 'Pass incorrectly changed the daily Like count.';
  end if;

  insert into public.match_swipe_history(user_id, target_user_id, action, created_at)
  values (v_user, v_target, 'like', now());

  select public.get_my_daily_swipe_count() into v_after;
  if v_after <> v_before + 1 then
    raise exception 'Like did not increment the daily Like count exactly once.';
  end if;
end
$test$;

rollback;
