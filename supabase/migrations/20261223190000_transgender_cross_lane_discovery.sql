-- Allow transgender members to discover and interact with mutually compatible
-- profiles across the two private dating lanes. Other members retain lane
-- separation. Story and event visibility remain unchanged; lane labels stay private.

create or replace function private.member_can_discover_across_lanes(
  p_viewer_id uuid,
  p_candidate_id uuid
)
returns boolean
language sql
stable
security definer
set search_path to ''
as $function$
  select
    p_viewer_id is not null
    and p_candidate_id is not null
    and p_viewer_id <> p_candidate_id
    and lower(btrim(coalesce(
      viewer_onboarding.answers ->> 'gender_identity', viewer_profile.gender_identity, ''
    ))) in (
      'trans man', 'transgender man', 'trans woman', 'transgender woman'
    )
    and private.member_dating_community(p_viewer_id) in ('straight', 'lgbtq')
    and private.member_dating_community(p_candidate_id) in ('straight', 'lgbtq')
    and private.member_dating_community(p_viewer_id)
        <> private.member_dating_community(p_candidate_id)
    and private.match_preference_accepts_gender(
      coalesce(viewer_onboarding.answers ->> 'interested_in', viewer_profile.interested_in),
      coalesce(candidate_onboarding.answers ->> 'gender_identity', candidate_profile.gender_identity)
    )
    and private.match_preference_accepts_gender(
      coalesce(candidate_onboarding.answers ->> 'interested_in', candidate_profile.interested_in),
      coalesce(viewer_onboarding.answers ->> 'gender_identity', viewer_profile.gender_identity)
    )
    and private.member_meets_partner_preferences(p_viewer_id, p_candidate_id)
    and private.member_meets_partner_preferences(p_candidate_id, p_viewer_id)
  from public.profiles viewer_profile
  left join public.member_onboarding viewer_onboarding
    on viewer_onboarding.user_id = viewer_profile.id
  join public.profiles candidate_profile on candidate_profile.id = p_candidate_id
  left join public.member_onboarding candidate_onboarding
    on candidate_onboarding.user_id = candidate_profile.id
  where viewer_profile.id = p_viewer_id;
$function$;

revoke all on function private.member_can_discover_across_lanes(uuid, uuid) from public;

-- Keep all supported "both/all genders" preference labels consistent
-- between client classification, discovery, and like validation.
create or replace function private.match_preference_accepts_gender(
  p_preference text,
  p_gender_identity text
)
returns boolean
language sql
immutable
set search_path to ''
as $function$
  select case
    when pg_catalog.lower(pg_catalog.btrim(coalesce(p_preference, '')))
      in ('all genders', 'everyone', 'all', 'not sure yet', 'i''ll decide later')
      then true
    when pg_catalog.lower(pg_catalog.btrim(coalesce(p_preference, '')))
      in ('men', 'man')
      then pg_catalog.lower(coalesce(p_gender_identity, '')) like '%man%'
       and pg_catalog.lower(coalesce(p_gender_identity, '')) not like '%woman%'
    when pg_catalog.lower(pg_catalog.btrim(coalesce(p_preference, '')))
      in ('women', 'woman')
      then pg_catalog.lower(coalesce(p_gender_identity, '')) like '%woman%'
    when pg_catalog.lower(pg_catalog.btrim(coalesce(p_preference, '')))
      in ('both', 'men and women', 'both men and women', 'men, women', 'women and men')
      then (
        (pg_catalog.lower(coalesce(p_gender_identity, '')) like '%man%'
          and pg_catalog.lower(coalesce(p_gender_identity, '')) not like '%woman%')
        or pg_catalog.lower(coalesce(p_gender_identity, '')) like '%woman%'
      )
    when pg_catalog.lower(pg_catalog.btrim(coalesce(p_preference, '')))
      in ('non-binary people', 'nonbinary people', 'non-binary', 'nonbinary')
      then pg_catalog.lower(coalesce(p_gender_identity, '')) like '%non-binary%'
        or pg_catalog.lower(coalesce(p_gender_identity, '')) like '%nonbinary%'
    else false
  end;
$function$;

-- Allow cross-lane likes and passes only when the initiating member is
-- transgender and the pair is mutually compatible. Reciprocal Like Back
-- continues to use the existing incoming-like exception.
create or replace function private.enforce_same_dating_community_on_like()
returns trigger
language plpgsql
security definer
set search_path to ''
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
    select 1 from public.likes incoming
    where incoming.liker_id = new.liked_id and incoming.liked_id = new.liker_id
  ) into v_is_like_back;
  v_liker_lane := private.member_dating_community(new.liker_id);
  v_liked_lane := private.member_dating_community(new.liked_id);
  if not v_is_like_back and (v_liker_lane is null or v_liked_lane is null) then
    raise exception 'Complete your dating orientation before liking profiles.' using errcode = '23514';
  end if;
  if not v_is_like_back and v_liker_lane <> v_liked_lane
     and not private.member_can_discover_across_lanes(new.liker_id, new.liked_id) then
    raise exception 'You can only like members in your dating lane.' using errcode = '23514';
  end if;
  select coalesce(o.answers ->> 'gender_identity', p.gender_identity),
         coalesce(o.answers ->> 'interested_in', p.interested_in)
    into v_liker_gender, v_liker_preference
  from public.profiles p
  left join public.member_onboarding o on o.user_id = p.id
  where p.id = new.liker_id;
  select coalesce(o.answers ->> 'gender_identity', p.gender_identity),
         coalesce(o.answers ->> 'interested_in', p.interested_in)
    into v_liked_gender, v_liked_preference
  from public.profiles p
  left join public.member_onboarding o on o.user_id = p.id
  where p.id = new.liked_id;
  if not private.match_preference_accepts_gender(v_liker_preference, v_liked_gender)
     or not private.match_preference_accepts_gender(v_liked_preference, v_liker_gender)
     or not private.member_meets_partner_preferences(new.liker_id, new.liked_id)
     or not private.member_meets_partner_preferences(new.liked_id, new.liker_id) then
    raise exception 'This member does not meet both members'' dating preferences.' using errcode = '23514';
  end if;
  if exists (
    select 1 from public.member_blocks b
    where (b.blocker_id = new.liker_id and b.blocked_id = new.liked_id)
       or (b.blocker_id = new.liked_id and b.blocked_id = new.liker_id)
  ) or exists (
    select 1 from public.member_moderation m
    where m.user_id in (new.liker_id, new.liked_id)
      and (m.status = 'banned' or (m.status = 'suspended' and m.expires_at > pg_catalog.now()))
  ) then
    raise exception 'This interaction is not available.' using errcode = '23514';
  end if;
  return new;
end;
$function$;

create or replace function private.enforce_same_dating_community_on_pass()
returns trigger
language plpgsql
security definer
set search_path to ''
as $function$
declare
  v_passer_lane text;
  v_passed_lane text;
begin
  v_passer_lane := private.member_dating_community(new.passer_id);
  v_passed_lane := private.member_dating_community(new.passed_id);
  if v_passer_lane is null or v_passed_lane is null then
    raise exception 'Complete your dating orientation before passing profiles.' using errcode = '23514';
  end if;
  if v_passer_lane <> v_passed_lane
     and not private.member_can_discover_across_lanes(new.passer_id, new.passed_id) then
    raise exception 'You can only pass members in your dating lane.' using errcode = '23514';
  end if;
  return new;
end;
$function$;

-- Patch the existing security-definer RPCs without replacing their unrelated
-- eligibility, moderation, blocking, age, distance, photo, or preference rules.
do $migration$
declare
  item record;
  old_definition text;
  new_definition text;
begin
  for item in
    select *
    from (values
      (
        'public.discover_profiles_secure(double precision,integer,integer,text)'::regprocedure,
        'private[.]member_dating_community[(]p[.]id[)]\s*=\s*private[.]member_dating_community[(]auth[.]uid[(][)][)]',
        '(private.member_dating_community(p.id) = private.member_dating_community(auth.uid()) or private.member_can_discover_across_lanes(auth.uid(), p.id))'
      ),
      (
        'public.matchmaking_eligible_candidate_ids(double precision,integer,integer,text,text,text[],boolean,text,integer)'::regprocedure,
        'private[.]member_dating_community[(]candidate[.]id[)]\s*=\s*private[.]member_dating_community[(]v_viewer_id[)]',
        '(private.member_dating_community(candidate.id) = private.member_dating_community(v_viewer_id) or private.member_can_discover_across_lanes(v_viewer_id, candidate.id))'
      ),
      (
        'public.nearby_profiles_secure(double precision)'::regprocedure,
        'private[.]member_dating_community[(]candidate[.]id[)]\s*=\s*private[.]member_dating_community[(]viewer[.]id[)]',
        '(private.member_dating_community(candidate.id) = private.member_dating_community(viewer.id) or private.member_can_discover_across_lanes(viewer.id, candidate.id))'
      ),
      (
        'public.nearby_map_markers_secure(double precision)'::regprocedure,
        'private[.]member_dating_community[(]p[.]id[)]\s*=\s*private[.]member_dating_community[(]auth[.]uid[(][)][)]',
        '(private.member_dating_community(p.id) = private.member_dating_community(auth.uid()) or private.member_can_discover_across_lanes(auth.uid(), p.id))'
      ),
      (
        'public.can_interact_with_member(uuid)'::regprocedure,
        'private[.]member_dating_community[(]target_user_id[)]\s*=\s*private[.]member_dating_community[(]auth[.]uid[(][)][)]',
        '(private.member_dating_community(target_user_id) = private.member_dating_community(auth.uid()) or private.member_can_discover_across_lanes(auth.uid(), target_user_id))'
      ),
      (
        'public.member_can_interact_with_discover_profile(uuid)'::regprocedure,
        'private[.]member_dating_community[(]target_user_id[)]\s*=\s*private[.]member_dating_community[(]auth[.]uid[(][)][)]',
        '(private.member_dating_community(target_user_id) = private.member_dating_community(auth.uid()) or private.member_can_discover_across_lanes(auth.uid(), target_user_id))'
      ),
      (
        'public.record_member_profile_view(uuid)'::regprocedure,
        'private[.]member_dating_community[(]v_viewer_id[)]\s*<>\s*private[.]member_dating_community[(]target_user_id[)]',
        '(private.member_dating_community(v_viewer_id) <> private.member_dating_community(target_user_id) and not private.member_can_discover_across_lanes(v_viewer_id, target_user_id))'
      ),
      (
        'public.get_shared_dating_details(uuid[])'::regprocedure,
        'private[.]member_dating_community[(]candidate[.]id[)]\s*=\s*private[.]member_dating_community[(]viewer[.]id[)]',
        '(private.member_dating_community(candidate.id) = private.member_dating_community(viewer.id) or private.member_can_discover_across_lanes(viewer.id, candidate.id))'
      )
    ) as patch(function_oid, pattern, replacement)
  loop
    select pg_catalog.pg_get_functiondef(item.function_oid) into old_definition;
    new_definition := pg_catalog.regexp_replace(
      old_definition, item.pattern, item.replacement, 'g'
    );
    if new_definition = old_definition then
      raise exception 'Expected lane check was not found in function %', item.function_oid;
    end if;
    execute new_definition;
  end loop;
end;
$migration$;
