-- A reciprocal like is not a new discovery swipe: the member is responding
-- to an existing incoming like. Keep it free and allow existing incoming
-- interest to be reciprocated after dating-lane assignment changes.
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

  -- Like Back responds to a like already sent by this member. It must not
  -- consume the daily swipe allowance or purchased extra-swipe credits.
  if tg_table_name = 'likes' and exists (
    select 1
    from public.likes incoming
    where incoming.liker_id = new.liked_id
      and incoming.liked_id = new.liker_id
  ) then
    return new;
  end if;

  perform pg_catalog.pg_advisory_xact_lock(pg_catalog.hashtextextended(v_user::text, 0));

  if public.match_has_unlimited_swipes() then
    return new;
  end if;

  select count(*)::integer into v_swipes_today
  from public.match_swipe_history h
  where h.user_id = v_user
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
      raise exception 'Your included daily swipes have been used. Purchase extra likes to keep discovering, or come back tomorrow.';
    end if;
  end if;

  return new;
end;
$function$;

create or replace function public.record_match_swipe_history()
returns trigger
language plpgsql
security definer
set search_path = ''
as $function$
declare
  v_user uuid;
  v_target uuid;
  v_action text;
begin
  if tg_table_name = 'likes' then
    v_user := new.liker_id;
    v_target := new.liked_id;
    v_action := 'like';

    -- A reciprocal Like Back is not a swipe and must not be recorded as one.
    if exists (
      select 1
      from public.likes incoming
      where incoming.liker_id = v_target
        and incoming.liked_id = v_user
    ) then
      return new;
    end if;
  else
    v_user := new.passer_id;
    v_target := new.passed_id;
    v_action := 'pass';
  end if;

  if v_user is not null and v_target is not null and auth.uid() = v_user then
    insert into public.match_swipe_history(user_id,target_user_id,action,created_at)
    values(v_user,v_target,v_action,coalesce(new.created_at,now()));
  end if;
  return new;
end;
$function$;

create or replace function private.enforce_same_dating_community_on_like()
returns trigger
language plpgsql
security definer
set search_path = ''
as $function$
declare
  v_liker_lane text;
  v_liked_lane text;
  v_liker_gender text;
  v_liker_preference text;
  v_liked_gender text;
  v_liked_preference text;
  v_is_like_back boolean;
begin
  select exists (
    select 1
    from public.likes incoming
    where incoming.liker_id = new.liked_id
      and incoming.liked_id = new.liker_id
  ) into v_is_like_back;

  v_liker_lane := private.member_dating_community(new.liker_id);
  v_liked_lane := private.member_dating_community(new.liked_id);

  -- New discovery likes remain in the same dating lane. A Like Back is the
  -- explicit reciprocal response to an existing incoming like, so it may
  -- complete an already-visible connection even if lane assignment changed.
  if not v_is_like_back and (v_liker_lane is null or v_liked_lane is null) then
    raise exception 'Complete your dating orientation before liking profiles.'
      using errcode = '23514';
  end if;

  if not v_is_like_back and v_liker_lane <> v_liked_lane then
    raise exception 'You can only like members in your dating lane.'
      using errcode = '23514';
  end if;

  select gender_identity, interested_in
    into v_liker_gender, v_liker_preference
  from public.profiles
  where id = new.liker_id;

  select gender_identity, interested_in
    into v_liked_gender, v_liked_preference
  from public.profiles
  where id = new.liked_id;

  if not private.match_preference_accepts_gender(v_liker_preference, v_liked_gender)
     or not private.match_preference_accepts_gender(v_liked_preference, v_liker_gender)
     or not private.member_meets_partner_preferences(new.liker_id, new.liked_id)
     or not private.member_meets_partner_preferences(new.liked_id, new.liker_id) then
    raise exception 'This member does not meet both members'' dating preferences.'
      using errcode = '23514';
  end if;

  if exists (
    select 1
    from public.member_blocks block_record
    where (block_record.blocker_id = new.liker_id and block_record.blocked_id = new.liked_id)
       or (block_record.blocker_id = new.liked_id and block_record.blocked_id = new.liker_id)
  ) or exists (
    select 1
    from public.member_moderation moderation
    where moderation.user_id in (new.liker_id, new.liked_id)
      and (
        moderation.status = 'banned'
        or (
          moderation.status = 'suspended'
          and moderation.expires_at > pg_catalog.now()
        )
      )
  ) then
    raise exception 'This interaction is not available.'
      using errcode = '23514';
  end if;

  return new;
end;
$function$;

revoke all on function private.enforce_same_dating_community_on_like()
  from public, anon, authenticated;
