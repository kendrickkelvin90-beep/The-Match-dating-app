-- Fix Pass swipe trigger: keep likes-only NEW.liked_id access out of
-- boolean expressions that PostgreSQL may evaluate for profile_passes rows.
create or replace function public.enforce_daily_swipe_limit()
returns trigger
language plpgsql
security definer
set search_path = ''
as $function$
declare
  v_user uuid;
  v_swipes_today integer;
  v_remaining integer;
begin
  if tg_table_name = 'likes' then
    v_user := new.liker_id;
  else
    v_user := new.passer_id;
  end if;

  if auth.uid() is null or auth.uid() <> v_user then
    raise exception 'You can only swipe as yourself.';
  end if;

  -- Pass is always free and unlimited. Return before any likes-only fields
  -- are referenced; NEW on profile_passes has passed_id, not liked_id.
  if tg_table_name = 'profile_passes' then
    return new;
  end if;

  -- Like Back responds to an existing incoming Like and consumes no allowance.
  -- Keep this lookup in a nested branch so NEW.liked_id is never evaluated
  -- when this trigger runs for a profile_passes row.
  if tg_table_name = 'likes' then
    if exists (
      select 1
      from public.likes incoming
      where incoming.liker_id = new.liked_id
        and incoming.liked_id = new.liker_id
    ) then
      return new;
    end if;
  end if;

  perform pg_catalog.pg_advisory_xact_lock(pg_catalog.hashtextextended(v_user::text, 0));

  if public.match_has_unlimited_swipes() then
    return new;
  end if;

  select count(*)::integer into v_swipes_today
  from public.match_swipe_history h
  where h.user_id = v_user
    and h.action = 'like'
    and h.created_at >= (date_trunc('day', now() at time zone 'Africa/Lagos') at time zone 'Africa/Lagos');

  if v_swipes_today >= 20 then
    insert into public.coin_wallets(user_id) values (v_user)
    on conflict (user_id) do nothing;

    update public.coin_wallets
    set extra_swipe_credits = extra_swipe_credits - 1,
        updated_at = now()
    where user_id = v_user and extra_swipe_credits > 0
    returning extra_swipe_credits into v_remaining;

    if not found then
      raise exception 'Your included daily Likes have been used. Purchase extra Likes to keep discovering, or come back tomorrow.';
    end if;
  end if;

  return new;
end;
$function$;
