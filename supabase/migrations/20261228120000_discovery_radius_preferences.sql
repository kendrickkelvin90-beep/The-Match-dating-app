-- Enforce the member's saved Discover/Nearby radius inside the secure RPCs.
-- Values live in private.discover_preferences.preferences.radiusKm.
-- "anywhere" is Premium-only and is never trusted from a client parameter.

CREATE OR REPLACE FUNCTION private.discovery_radius_km(p_requested double precision DEFAULT 50)
RETURNS double precision
LANGUAGE plpgsql
STABLE
SECURITY INVOKER
SET search_path = ''
AS $radius$
DECLARE
  v_user uuid := auth.uid();
  v_saved_radius text;
  v_is_premium boolean := false;
BEGIN
  IF v_user IS NULL THEN
    RAISE EXCEPTION 'Authentication required' USING errcode = '28000';
  END IF;

  SELECT prefs.preferences ->> 'radiusKm'
    INTO v_saved_radius
  FROM private.discover_preferences prefs
  WHERE prefs.user_id = v_user;

  IF v_saved_radius IS NULL THEN
    RETURN greatest(1, least(50, coalesce(p_requested, 50), 20050));
  END IF;

  IF v_saved_radius = 'anywhere' THEN
    SELECT (
      EXISTS (SELECT 1 FROM public.premium_memberships pm
        WHERE pm.user_id = v_user AND pm.premium_until > pg_catalog.now())
      OR EXISTS (SELECT 1 FROM public.match_plus_memberships mp
        WHERE mp.user_id = v_user AND mp.tier IN ('quarterly','annual')
          AND mp.expires_at > pg_catalog.now())
    ) INTO v_is_premium;
    IF NOT v_is_premium THEN
      RETURN greatest(1, least(50, coalesce(p_requested, 50), 20050));
    END IF;
    RETURN greatest(1, least(coalesce(p_requested, 20050), 20050));
  END IF;

  IF v_saved_radius IN ('10','20','30','50') THEN
    RETURN greatest(1, least(v_saved_radius::double precision,
      coalesce(p_requested, v_saved_radius::double precision), 20050));
  END IF;
  RETURN greatest(1, least(50, coalesce(p_requested, 50), 20050));
END;
$radius$;

REVOKE ALL ON FUNCTION private.discovery_radius_km(double precision) FROM PUBLIC, anon, authenticated;

DO $radius_patch$
DECLARE
  v_definition text;
  v_patched text;
  v_signature regprocedure;
BEGIN
  v_signature := 'public.discover_profiles_secure(double precision,integer,integer,text)'::regprocedure;
  SELECT pg_catalog.pg_get_functiondef(v_signature) INTO v_definition;
  v_patched := replace(v_definition,
    'coalesce(p_max_distance_km,20050) >= 20050',
    'private.discovery_radius_km(p_max_distance_km) >= 20050');
  v_patched := replace(v_patched,
    'greatest(1,least(p_max_distance_km,20050))',
    'greatest(1,least(private.discovery_radius_km(p_max_distance_km),20050))');
  IF v_patched = v_definition OR position('private.discovery_radius_km(p_max_distance_km)' IN v_patched) = 0 THEN
    RAISE EXCEPTION 'Could not safely patch discover_profiles_secure';
  END IF;
  EXECUTE v_patched;

  v_signature := 'public.nearby_map_markers_secure(double precision)'::regprocedure;
  SELECT pg_catalog.pg_get_functiondef(v_signature) INTO v_definition;
  v_patched := replace(v_definition,
    'JOIN private.profile_locations my_loc ON my_loc.user_id=auth.uid()',
    'LEFT JOIN private.profile_locations my_loc ON my_loc.user_id=auth.uid()');
  v_patched := replace(v_patched,
    'AND viewer.location_sharing IS TRUE',
    'AND (private.discovery_radius_km(p_max_distance_km) >= 20050 OR viewer.location_sharing IS TRUE)');
  v_patched := replace(v_patched,
    'AND my_loc.nearby_latitude IS NOT NULL AND my_loc.nearby_longitude IS NOT NULL AND my_loc.nearby_updated_at>=now()-interval ''7 days''',
    'AND (private.discovery_radius_km(p_max_distance_km) >= 20050 OR (my_loc.nearby_latitude IS NOT NULL AND my_loc.nearby_longitude IS NOT NULL AND my_loc.nearby_updated_at>=now()-interval ''7 days''))');
  v_patched := replace(v_patched,
    'AND public.calculate_distance_km(my_loc.nearby_latitude,my_loc.nearby_longitude,other_loc.nearby_latitude,other_loc.nearby_longitude) <=GREATEST(1,LEAST(COALESCE(p_max_distance_km,50),50)) AND public.can_interact_with_member(p.id) IS TRUE;',
    'AND (private.discovery_radius_km(p_max_distance_km) >= 20050 OR public.calculate_distance_km(my_loc.nearby_latitude,my_loc.nearby_longitude,other_loc.nearby_latitude,other_loc.nearby_longitude) <= private.discovery_radius_km(p_max_distance_km)) AND public.can_interact_with_member(p.id) IS TRUE;');
  IF v_patched = v_definition OR position('private.discovery_radius_km(p_max_distance_km)' IN v_patched) = 0 THEN
    RAISE EXCEPTION 'Could not safely patch nearby_map_markers_secure';
  END IF;
  EXECUTE v_patched;

  v_signature := 'public.premium_nearby_profiles_secure(double precision)'::regprocedure;
  SELECT pg_catalog.pg_get_functiondef(v_signature) INTO v_definition;
  v_patched := replace(v_definition,
    'JOIN private.profile_locations my_loc ON my_loc.user_id=auth.uid()',
    'LEFT JOIN private.profile_locations my_loc ON my_loc.user_id=auth.uid()');
  v_patched := replace(v_patched,
    'AND viewer.location_sharing IS TRUE',
    'AND (private.discovery_radius_km(p_max_distance_km) >= 20050 OR viewer.location_sharing IS TRUE)');
  v_patched := replace(v_patched,
    'AND my_loc.nearby_latitude IS NOT NULL AND my_loc.nearby_longitude IS NOT NULL AND my_loc.nearby_updated_at>=now()-interval ''7 days''',
    'AND (private.discovery_radius_km(p_max_distance_km) >= 20050 OR (my_loc.nearby_latitude IS NOT NULL AND my_loc.nearby_longitude IS NOT NULL AND my_loc.nearby_updated_at>=now()-interval ''7 days''))');
  v_patched := replace(v_patched,
    'AND public.calculate_distance_km(my_loc.nearby_latitude,my_loc.nearby_longitude,other_loc.nearby_latitude,other_loc.nearby_longitude) <=GREATEST(1,LEAST(COALESCE(p_max_distance_km,50),50)) AND public.can_interact_with_member(p.id) IS TRUE;',
    'AND (private.discovery_radius_km(p_max_distance_km) >= 20050 OR public.calculate_distance_km(my_loc.nearby_latitude,my_loc.nearby_longitude,other_loc.nearby_latitude,other_loc.nearby_longitude) <= private.discovery_radius_km(p_max_distance_km)) AND public.can_interact_with_member(p.id) IS TRUE;');
  v_patched := replace(v_patched,
    'public.calculate_distance_km(my_loc.nearby_latitude,my_loc.nearby_longitude,other_loc.nearby_latitude,other_loc.nearby_longitude)',
    'CASE WHEN my_loc.nearby_latitude IS NOT NULL AND my_loc.nearby_longitude IS NOT NULL AND my_loc.nearby_updated_at>=now()-interval ''7 days'' THEN public.calculate_distance_km(my_loc.nearby_latitude,my_loc.nearby_longitude,other_loc.nearby_latitude,other_loc.nearby_longitude) ELSE NULL END');
  IF v_patched = v_definition OR position('private.discovery_radius_km(p_max_distance_km)' IN v_patched) = 0 THEN
    RAISE EXCEPTION 'Could not safely patch premium_nearby_profiles_secure';
  END IF;
  EXECUTE v_patched;

  v_signature := 'public.save_my_discover_preferences(jsonb,boolean)'::regprocedure;
  SELECT pg_catalog.pg_get_functiondef(v_signature) INTO v_definition;
  v_patched := replace(v_definition,
    'if v_user is null then raise exception ''Authentication required'' using errcode=''28000''; end if;',
    'if v_user is null then raise exception ''Authentication required'' using errcode=''28000''; end if;
  if coalesce(p_preferences ->> ''radiusKm'', ''50'') not in (''10'', ''20'', ''30'', ''50'', ''anywhere'') then
    raise exception ''Invalid discovery radius'' using errcode=''22023'';
  end if;
  if p_preferences ->> ''radiusKm'' = ''anywhere'' and not (
    exists (select 1 from public.premium_memberships pm where pm.user_id=v_user and pm.premium_until>pg_catalog.now())
    or exists (select 1 from public.match_plus_memberships mp where mp.user_id=v_user and mp.tier in (''quarterly'',''annual'') and mp.expires_at>pg_catalog.now())
  ) then
    raise exception ''Anywhere distance requires an active Premium membership'' using errcode=''42501'';
  end if;');
  IF v_patched = v_definition THEN
    RAISE EXCEPTION 'Could not safely patch save_my_discover_preferences';
  END IF;
  EXECUTE v_patched;
END;
$radius_patch$;
