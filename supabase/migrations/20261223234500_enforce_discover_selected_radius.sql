-- Enforce finite Discover radius only when both members have consented,
-- usable discovery coordinates. Broad Premium reset (20,050 km) remains broad.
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
    and (
      not coalesce(my_loc.discovery_sharing, false)
      or my_loc.discovery_latitude is null
      or my_loc.discovery_longitude is null
      or not coalesce(other_loc.discovery_sharing, false)
      or other_loc.discovery_latitude is null
      or other_loc.discovery_longitude is null
      or public.calculate_distance_km(
        my_loc.discovery_latitude,
        my_loc.discovery_longitude,
        other_loc.discovery_latitude,
        other_loc.discovery_longitude
      ) <= greatest(1, least(coalesce(p_max_distance_km, 20050), 20050))
    );
$old$;

  v_new := $new$
    and (
      coalesce(p_max_distance_km, 20050) >= 20050
      or (
        coalesce(my_loc.discovery_sharing, false)
        and my_loc.discovery_latitude is not null
        and my_loc.discovery_longitude is not null
        and coalesce(other_loc.discovery_sharing, false)
        and other_loc.discovery_latitude is not null
        and other_loc.discovery_longitude is not null
        and public.calculate_distance_km(
          my_loc.discovery_latitude,
          my_loc.discovery_longitude,
          other_loc.discovery_latitude,
          other_loc.discovery_longitude
        ) <= greatest(1, least(coalesce(p_max_distance_km, 20050), 20050))
      )
    );
$new$;

  v_updated := pg_catalog.replace(v_definition, v_old, v_new);
  if v_updated = v_definition then
    raise exception 'Expected Discover distance condition was not found';
  end if;
  execute v_updated;
end
$migration$;

commit;
