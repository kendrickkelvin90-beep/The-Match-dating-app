-- Allow transgender members to discover compatible profiles across the two
-- private dating lanes. Other members retain the existing lane separation.
-- This is discovery-only: it does not expose lane labels or change story access.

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
      viewer_profile.interested_in, candidate_profile.gender_identity
    )
    and private.match_preference_accepts_gender(
      candidate_profile.interested_in, viewer_profile.gender_identity
    )
    and private.member_meets_partner_preferences(p_viewer_id, p_candidate_id)
    and private.member_meets_partner_preferences(p_candidate_id, p_viewer_id)
  from public.profiles viewer_profile
  left join public.member_onboarding viewer_onboarding
    on viewer_onboarding.user_id = viewer_profile.id
  join public.profiles candidate_profile on candidate_profile.id = p_candidate_id
  where viewer_profile.id = p_viewer_id;
$function$;

revoke all on function private.member_can_discover_across_lanes(uuid, uuid) from public;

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
