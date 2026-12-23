-- Fix transgender and bisexual Discover timeouts by removing repeated,
-- whole-population visibility scans from candidate enrichment and avoiding
-- duplicate compatibility evaluation inside the secure Discover RPC.

create or replace function private.member_can_discover_across_lanes_fast(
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
    and (
      lower(btrim(coalesce(
        viewer_onboarding.answers ->> 'gender_identity',
        viewer_profile.gender_identity,
        ''
      ))) in ('trans man', 'transgender man', 'trans woman', 'transgender woman')
      or lower(btrim(coalesce(
        viewer_onboarding.answers ->> 'sexual_orientation',
        ''
      ))) = 'bisexual'
    )
    and private.member_dating_community(p_viewer_id) in ('straight', 'lgbtq')
    and private.member_dating_community(p_candidate_id) in ('straight', 'lgbtq')
    and private.member_dating_community(p_viewer_id)
        <> private.member_dating_community(p_candidate_id)
  from public.profiles viewer_profile
  left join public.member_onboarding viewer_onboarding
    on viewer_onboarding.user_id = viewer_profile.id
  where viewer_profile.id = p_viewer_id;
$function$;

revoke all on function private.member_can_discover_across_lanes_fast(uuid, uuid)
  from public, anon, authenticated;

-- discover_profiles_secure already evaluates mutual gender and partner
-- preferences. Use the lightweight lane predicate here and replace the
-- nested can_interact call with its block/moderation checks, avoiding a
-- second full compatibility evaluation for every candidate.
do $migration$
declare
  old_definition text;
  new_definition text;
begin
  select pg_catalog.pg_get_functiondef(
    'public.discover_profiles_secure(double precision,integer,integer,text)'::regprocedure
  ) into old_definition;

  new_definition := pg_catalog.replace(
    old_definition,
    'private.member_can_discover_across_lanes(auth.uid(), p.id)',
    'private.member_can_discover_across_lanes_fast(auth.uid(), p.id)'
  );

  new_definition := pg_catalog.replace(
    new_definition,
    $old$and (private.member_dating_community(p.id) is null
      or public.can_interact_with_member(p.id) is true)$old$,
    $new$and (
      private.member_dating_community(p.id) is null
      or (
        not exists (
          select 1
          from public.member_moderation moderation
          where moderation.user_id in (auth.uid(), p.id)
            and (
              moderation.status = 'banned'
              or (
                moderation.status = 'suspended'
                and moderation.expires_at > pg_catalog.now()
              )
            )
        )
        and not exists (
          select 1
          from public.member_blocks block_record
          where (block_record.blocker_id = auth.uid() and block_record.blocked_id = p.id)
             or (block_record.blocker_id = p.id and block_record.blocked_id = auth.uid())
        )
      )
    )$new$
  );

  if new_definition = old_definition
     or new_definition not like '%member_can_discover_across_lanes_fast%'
     or new_definition like '%public.can_interact_with_member(p.id)%' then
    raise exception 'Could not safely optimize discover_profiles_secure';
  end if;

  execute new_definition;
end;
$migration$;

-- The versioned eligibility RPC already performs the mutual gender and
-- partner-preference checks. Do not repeat them inside the cross-lane helper.
do $migration$
declare
  old_definition text;
  new_definition text;
begin
  select pg_catalog.pg_get_functiondef(
    'public.matchmaking_eligible_candidate_ids_v2(double precision,integer,integer,text,text,text[],boolean,text,integer,text[])'::regprocedure
  ) into old_definition;

  new_definition := pg_catalog.replace(
    old_definition,
    'private.member_can_discover_across_lanes(v_viewer_id, candidate.id)',
    'private.member_can_discover_across_lanes_fast(v_viewer_id, candidate.id)'
  );

  if new_definition = old_definition
     or new_definition not like '%member_can_discover_across_lanes_fast%' then
    raise exception 'Could not safely optimize versioned Discover eligibility RPC';
  end if;

  execute new_definition;
end;
$migration$;

-- Enrichment is requested only for a capped list of already-selected IDs.
-- Previously this function ran discover_profiles_secure across the entire
-- member population, then applied p_user_ids afterwards, repeating the most
-- expensive visibility query for each enrichment RPC.
create or replace function public.get_shared_dating_details(p_user_ids uuid[])
returns table(
  user_id uuid,
  interests text[],
  smoking text,
  drinking text,
  activity_level text,
  pets text,
  children text
)
language plpgsql
stable
security definer
set search_path to ''
as $function$
begin
  if auth.uid() is null then
    raise exception 'Authentication required' using errcode = '28000';
  end if;
  if coalesce(cardinality(p_user_ids), 0) > 100 then
    raise exception 'A maximum of 100 member IDs can be requested' using errcode = '22023';
  end if;

  if private.member_dating_community(auth.uid()) is null then
    return;
  end if;

  return query
  with viewer_profile as (
    select viewer.id, viewer.gender_identity, viewer.interested_in
    from public.profiles viewer
    where viewer.id = auth.uid()
      and public.is_match_profile_complete(viewer.id)
      and (
        select pg_catalog.count(*)
        from public.profile_photos own_photo
        where own_photo.user_id = viewer.id
      ) >= 2
      and not exists (
        select 1
        from public.member_moderation own_moderation
        where own_moderation.user_id = viewer.id
          and (
            own_moderation.status = 'banned'
            or (
              own_moderation.status = 'suspended'
              and own_moderation.expires_at > pg_catalog.now()
            )
          )
      )
  ),
  visible_members as (
    select candidate.id
    from public.profiles candidate
    cross join viewer_profile viewer
    where candidate.id = any(coalesce(p_user_ids, '{}'::uuid[]))
      and candidate.id <> viewer.id
      and coalesce(candidate.moderation_status, 'active') <> 'pending_review'
      and coalesce(candidate.profile_paused, false) is false
      and coalesce(candidate.discover_visibility, 'everyone') = 'everyone'
      and candidate.age between 18 and 99
      and public.is_match_profile_complete(candidate.id)
      and (
        select pg_catalog.count(*)
        from public.profile_photos candidate_photo
        where candidate_photo.user_id = candidate.id
      ) >= 2
      and not exists (
        select 1
        from public.member_moderation candidate_moderation
        where candidate_moderation.user_id = candidate.id
          and (
            candidate_moderation.status = 'banned'
            or (
              candidate_moderation.status = 'suspended'
              and candidate_moderation.expires_at > pg_catalog.now()
            )
          )
      )
      and not exists (
        select 1
        from public.member_blocks block_record
        where (block_record.blocker_id = viewer.id and block_record.blocked_id = candidate.id)
           or (block_record.blocker_id = candidate.id and block_record.blocked_id = viewer.id)
      )
      and (
        private.member_dating_community(candidate.id) = private.member_dating_community(viewer.id)
        or private.member_can_discover_across_lanes_fast(viewer.id, candidate.id)
      )
      and private.match_preference_accepts_gender(viewer.interested_in, candidate.gender_identity)
      and private.match_preference_accepts_gender(candidate.interested_in, viewer.gender_identity)
      and private.member_meets_partner_preferences(viewer.id, candidate.id)
      and private.member_meets_partner_preferences(candidate.id, viewer.id)
  )
  select
    details.user_id,
    case when details.share_interests then details.interests else null end,
    case when details.share_lifestyle then details.smoking else null end,
    case when details.share_lifestyle then details.drinking else null end,
    case when details.share_lifestyle then details.activity_level else null end,
    case when details.share_lifestyle then details.pets else null end,
    case when details.share_lifestyle then details.children else null end
  from public.member_dating_details details
  join visible_members visible on visible.id = details.user_id
  where details.user_id = any(coalesce(p_user_ids, '{}'::uuid[]))
    and (details.share_interests or details.share_lifestyle or details.share_profile_extras);
end;
$function$;

revoke all on function public.get_shared_dating_details(uuid[])
  from public, anon;
grant execute on function public.get_shared_dating_details(uuid[])
  to authenticated;

