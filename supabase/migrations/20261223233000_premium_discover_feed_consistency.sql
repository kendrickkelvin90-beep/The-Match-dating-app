-- Keep Match Plus quarterly/annual members aligned across the secure Discover RPCs.
-- Also match every selected role in a candidate's saved role array, not only array[1].
begin;

do $migration$
declare
  v_definition text;
  v_updated text;
  v_old text;
  v_new text;
begin
  select pg_catalog.pg_get_functiondef(p.oid)
    into v_definition
  from pg_catalog.pg_proc p
  join pg_catalog.pg_namespace n on n.oid = p.pronamespace
  where n.nspname = 'public'
    and p.proname = 'discover_profiles_secure'
    and p.pronargs = 4;

  if v_definition is null then
    raise exception 'Could not find public.discover_profiles_secure/4';
  end if;

  v_old := $old$
          when exists (
            select 1
            from public.premium_memberships membership
            where membership.user_id = auth.uid()
              and membership.premium_until > pg_catalog.now()
          ) then 99 else 79
$old$;

  v_new := $new$
          when exists (
            select 1
            from public.premium_memberships membership
            where membership.user_id = auth.uid()
              and membership.premium_until > pg_catalog.now()
          ) or exists (
            select 1
            from public.match_plus_memberships match_plus
            where match_plus.user_id = auth.uid()
              and match_plus.tier in ('quarterly', 'annual')
              and match_plus.expires_at > pg_catalog.now()
          ) then 99 else 79
$new$;

  v_updated := pg_catalog.replace(v_definition, v_old, v_new);
  if v_updated = v_definition then
    raise exception 'Expected Premium age-entitlement block was not found in discover_profiles_secure';
  end if;
  execute v_updated;

  select pg_catalog.pg_get_functiondef(p.oid)
    into v_definition
  from pg_catalog.pg_proc p
  join pg_catalog.pg_namespace n on n.oid = p.pronamespace
  where n.nspname = 'public'
    and p.proname = 'matchmaking_eligible_candidate_ids_v2'
    and p.pronargs = 10;

  if v_definition is null then
    raise exception 'Could not find public.matchmaking_eligible_candidate_ids_v2/10';
  end if;

  v_old := $old$and (coalesce(cardinality(p_role_preferences), 0) = 0 or private.member_dating_community(candidate.id) <> 'lgbtq' or discovered.sexual_roles[1] = any(p_role_preferences))$old$;
  v_new := $new$and (coalesce(cardinality(p_role_preferences), 0) = 0 or private.member_dating_community(candidate.id) <> 'lgbtq' or coalesce(discovered.sexual_roles, '{}'::text[]) && p_role_preferences)$new$;

  v_updated := pg_catalog.replace(v_definition, v_old, v_new);
  if v_updated = v_definition then
    raise exception 'Expected first-role-only filter was not found in matchmaking_eligible_candidate_ids_v2';
  end if;
  execute v_updated;

  -- Match the selected city against both the profile's chosen city and the
  -- current city/state fields populated by Nearby location updates.
  select pg_catalog.pg_get_functiondef(p.oid)
    into v_definition
  from pg_catalog.pg_proc p
  join pg_catalog.pg_namespace n on n.oid = p.pronamespace
  where n.nspname = 'public'
    and p.proname = 'discover_profiles_secure'
    and p.pronargs = 4;

  v_old := $old$
      nullif(btrim(coalesce(p_city, '')), '') is null
      or regexp_replace(lower(coalesce(p.city, '')), '[^a-z0-9]+', ' ', 'g')
         like '%' || regexp_replace(lower(btrim(p_city)), '[^a-z0-9]+', ' ', 'g') || '%'
$old$;

  v_new := $new$
      nullif(btrim(coalesce(p_city, '')), '') is null
      or regexp_replace(lower(coalesce(p.city, '')), '[^a-z0-9]+', ' ', 'g')
         like '%' || regexp_replace(lower(btrim(p_city)), '[^a-z0-9]+', ' ', 'g') || '%'
      or regexp_replace(lower(coalesce(p.nearby_current_city, '')), '[^a-z0-9]+', ' ', 'g')
         like '%' || regexp_replace(lower(btrim(p_city)), '[^a-z0-9]+', ' ', 'g') || '%'
      or regexp_replace(lower(coalesce(p.nearby_current_state, '')), '[^a-z0-9]+', ' ', 'g')
         like '%' || regexp_replace(lower(btrim(p_city)), '[^a-z0-9]+', ' ', 'g') || '%'
$new$;

  v_updated := pg_catalog.replace(v_definition, v_old, v_new);
  if v_updated = v_definition then
    raise exception 'Expected city filter was not found in discover_profiles_secure';
  end if;
  execute v_updated;
end
$migration$;

commit;
