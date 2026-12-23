-- Extend the existing transgender cross-lane Discover access to bisexual members.
-- This is limited to Discover/Nearby eligibility and the existing compatible
-- cross-lane interaction checks that already call this private helper.
-- Story and event visibility are intentionally unchanged.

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
    and (
      lower(btrim(coalesce(
        viewer_onboarding.answers ->> 'gender_identity', viewer_profile.gender_identity, ''
      ))) in ('trans man', 'transgender man', 'trans woman', 'transgender woman')
      or lower(btrim(coalesce(
        viewer_onboarding.answers ->> 'sexual_orientation', ''
      ))) = 'bisexual'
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

-- Add a separate versioned RPC so existing callers of the original function
-- retain their exact signature and behaviour. The new RPC accepts an optional
-- private lane filter for transgender and bisexual viewers.
do $migration$
declare
  old_definition text;
  new_definition text;
begin
  select pg_catalog.pg_get_functiondef(
    'public.matchmaking_eligible_candidate_ids(double precision,integer,integer,text,text,text[],boolean,text,integer)'::regprocedure
  ) into old_definition;

  new_definition := pg_catalog.replace(
    old_definition,
    'FUNCTION public.matchmaking_eligible_candidate_ids(',
    'FUNCTION public.matchmaking_eligible_candidate_ids_v2('
  );
  new_definition := pg_catalog.replace(
    new_definition,
    'p_max_results integer DEFAULT 100)',
    'p_max_results integer DEFAULT 100, p_dating_lanes text[] DEFAULT NULL)'
  );

  if new_definition = old_definition then
    raise exception 'Could not create versioned Discover eligibility RPC header';
  end if;

  new_definition := pg_catalog.replace(
    new_definition,
    '  if coalesce(p_show_me, ''everyone'') not in (''everyone'', ''men'', ''women'', ''nonbinary'') then',
    $validation$  if coalesce(cardinality(p_dating_lanes), 0) > 0 and (
    exists (
      select 1 from unnest(p_dating_lanes) requested(lane_name)
      where requested.lane_name not in ('straight', 'lgbtq')
    )
    or not exists (
      select 1
      from public.profiles viewer
      left join public.member_onboarding onboarding on onboarding.user_id = viewer.id
      where viewer.id = v_viewer_id
        and (
          lower(btrim(coalesce(onboarding.answers ->> 'gender_identity', viewer.gender_identity, '')))
            in ('trans man', 'transgender man', 'trans woman', 'transgender woman')
          or lower(btrim(coalesce(onboarding.answers ->> 'sexual_orientation', ''))) = 'bisexual'
        )
    )
  ) then
    raise exception 'Dating-lane filters are available only for transgender and bisexual members'
      using errcode = '42501';
  end if;

  if coalesce(p_show_me, 'everyone') not in ('everyone', 'men', 'women', 'nonbinary') then$validation$
  );

  new_definition := pg_catalog.regexp_replace(
    new_definition,
    'and[[:space:]]*[(][[:space:]]*[(]private[.]member_dating_community[(]candidate[.]id[)][[:space:]]*=[[:space:]]*private[.]member_dating_community[(]v_viewer_id[)][[:space:]]*or[[:space:]]*private[.]member_can_discover_across_lanes[(]v_viewer_id,[[:space:]]*candidate[.]id[)][)][[:space:]]*or[[:space:]]*private[.]member_dating_community[(]candidate[.]id[)][[:space:]]*is[[:space:]]*null[)]',
    'and ((private.member_dating_community(candidate.id) = private.member_dating_community(v_viewer_id) or private.member_can_discover_across_lanes(v_viewer_id, candidate.id)) or private.member_dating_community(candidate.id) is null) and (coalesce(cardinality(p_dating_lanes), 0) = 0 or private.member_dating_community(candidate.id) = any(p_dating_lanes))',
    'g'
  );

  new_definition := pg_catalog.replace(
    new_definition,
    'not in (''everyone'', ''men'', ''women'', ''nonbinary'')',
    'not in (''everyone'', ''men'', ''women'', ''nonbinary'', ''men_and_women'')'
  );

  new_definition := pg_catalog.replace(
    new_definition,
    'coalesce(p_show_me, ''everyone'') = ''everyone''',
    'coalesce(p_show_me, ''everyone'') = ''everyone'' or (p_show_me = ''men_and_women'' and ((pg_catalog.lower(discovered.gender_identity) like ''%man%'' and pg_catalog.lower(discovered.gender_identity) not like ''%woman%'') or pg_catalog.lower(discovered.gender_identity) like ''%woman%''))'
  );

  new_definition := pg_catalog.regexp_replace(
    new_definition,
    'and[[:space:]]*[(][[:space:]]*coalesce[(]cardinality[(]p_role_preferences[)][[:space:]]*,[[:space:]]*0[)][[:space:]]*=[[:space:]]*0[[:space:]]*or[[:space:]]*discovered[.]sexual_roles[[]1[]][[:space:]]*=[[:space:]]*any[(]p_role_preferences[)][[:space:]]*[)]',
    'and (coalesce(cardinality(p_role_preferences), 0) = 0 or private.member_dating_community(candidate.id) <> ''lgbtq'' or discovered.sexual_roles[1] = any(p_role_preferences))',
    'g'
  );

  if new_definition not like '%Dating-lane filters are available only for transgender and bisexual members%' then
    raise exception 'Dating-lane filter authorization guard was not inserted';
  end if;
  if new_definition not like '%private.member_dating_community(candidate.id) = any(p_dating_lanes)%' then
    raise exception 'Dating-lane filter was not inserted into the versioned RPC';
  end if;
  if new_definition not like '%men_and_women%' then
    raise exception 'Both-gender Discover filter was not inserted';
  end if;
  if new_definition not like '%private.member_dating_community(candidate.id) <> ''lgbtq''%' then
    raise exception 'Queer-only role filtering was not inserted into the versioned RPC';
  end if;

  execute new_definition;
end;
$migration$;

revoke all on function public.matchmaking_eligible_candidate_ids_v2(
  double precision, integer, integer, text, text, text[], boolean, text, integer, text[]
) from public, anon;
grant execute on function public.matchmaking_eligible_candidate_ids_v2(
  double precision, integer, integer, text, text, text[], boolean, text, integer, text[]
) to authenticated;
