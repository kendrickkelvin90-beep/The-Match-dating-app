-- Read-only assertions for the saved discovery-radius migration.
-- This test is intentionally safe to execute against production: it performs
-- catalog reads only and always rolls back its transaction.

BEGIN;

DO $radius_test$
DECLARE
  v_discover text := pg_catalog.pg_get_functiondef(
    'public.discover_profiles_secure(double precision,integer,integer,text)'::regprocedure
  );
  v_map text := pg_catalog.pg_get_functiondef(
    'public.nearby_map_markers_secure(double precision)'::regprocedure
  );
  v_cards text := pg_catalog.pg_get_functiondef(
    'public.premium_nearby_profiles_secure(double precision)'::regprocedure
  );
  v_save text := pg_catalog.pg_get_functiondef(
    'public.save_my_discover_preferences(jsonb,boolean)'::regprocedure
  );
  v_radius text := pg_catalog.pg_get_functiondef(
    'private.discovery_radius_km(double precision)'::regprocedure
  );
BEGIN
  IF v_discover NOT LIKE '%private.discovery_radius_km(p_max_distance_km)%' THEN
    RAISE EXCEPTION 'Discover secure RPC does not enforce the saved radius';
  END IF;
  IF lower(v_discover) NOT LIKE '%coalesce(my_loc.discovery_sharing, false)%'
     OR lower(v_discover) NOT LIKE '%coalesce(other_loc.discovery_sharing, false)%'
     OR lower(v_discover) NOT LIKE '%my_loc.discovery_latitude is not null%'
     OR lower(v_discover) NOT LIKE '%my_loc.discovery_longitude is not null%'
     OR lower(v_discover) NOT LIKE '%other_loc.discovery_latitude is not null%'
     OR lower(v_discover) NOT LIKE '%other_loc.discovery_longitude is not null%' THEN
    RAISE EXCEPTION 'Finite Discover radius must require both members to share fresh coordinates';
  END IF;

  IF v_map NOT LIKE '%private.discovery_radius_km(p_max_distance_km)%'
     OR v_map NOT LIKE '%LEFT JOIN private.profile_locations my_loc%' THEN
    RAISE EXCEPTION 'Nearby map RPC does not enforce the saved radius or safe Anywhere location handling';
  END IF;
  IF v_map NOT LIKE '%my_loc.nearby_latitude IS NOT NULL%'
     OR v_map NOT LIKE '%other_loc.nearby_latitude IS NOT NULL%' THEN
    RAISE EXCEPTION 'Finite Nearby map radius must require coordinates for both members';
  END IF;

  IF v_cards NOT LIKE '%private.discovery_radius_km(p_max_distance_km)%'
     OR v_cards NOT LIKE '%LEFT JOIN private.profile_locations my_loc%'
     OR v_cards NOT LIKE '%ELSE NULL END%'
     OR lower(v_cards) NOT LIKE '%my_loc.nearby_latitude is not null%'
     OR lower(v_cards) NOT LIKE '%other_loc.nearby_latitude is not null%'
     OR lower(v_cards) NOT LIKE '%other_loc.discovery_sharing is true%' THEN
    RAISE EXCEPTION 'Nearby cards must enforce finite-radius location sharing and return no distance without viewer coordinates';
  END IF;

  IF v_save NOT LIKE '%radiusKm%'
     OR v_save NOT LIKE '%Anywhere distance requires an active Premium membership%' THEN
    RAISE EXCEPTION 'Server preference save does not validate radius and Premium Anywhere';
  END IF;
  IF v_radius NOT LIKE '%v_saved_radius IN (''10'',''20'',''30'',''50'')%'
     OR v_radius NOT LIKE '%v_saved_radius = ''anywhere''%'
     OR v_radius NOT LIKE '%IF NOT v_is_premium THEN%'
     OR v_radius NOT LIKE '%RETURN greatest(1, least(50,%' THEN
    RAISE EXCEPTION 'Saved radius helper is missing the finite values or Premium-only Anywhere fallback';
  END IF;

  IF pg_catalog.has_function_privilege('authenticated',
       'private.discovery_radius_km(double precision)', 'EXECUTE') THEN
    RAISE EXCEPTION 'Authenticated clients must not execute the private radius helper directly';
  END IF;
END;
$radius_test$;

ROLLBACK;
