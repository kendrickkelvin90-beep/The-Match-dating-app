-- Static security and regression checks for atomic profile photo RPCs.
DO $test$
DECLARE v_definition text; v_function regprocedure;
BEGIN
  FOREACH v_function IN ARRAY ARRAY[
    'public.add_my_profile_photo(text)'::regprocedure,
    'public.set_my_main_profile_photo(uuid)'::regprocedure,
    'public.delete_my_profile_photo(uuid)'::regprocedure
  ] LOOP
    SELECT pg_catalog.pg_get_functiondef(v_function) INTO v_definition;
    IF position('SECURITY DEFINER' IN upper(v_definition)) = 0
       OR position('auth.uid()' IN v_definition) = 0
       OR position('pg_advisory_xact_lock' IN v_definition) = 0
       OR position('FOR UPDATE' IN upper(v_definition)) = 0 THEN
      RAISE EXCEPTION 'Photo RPC % is missing owner checks or per-member transaction locking', v_function;
    END IF;
    IF has_function_privilege('anon', v_function, 'EXECUTE') THEN
      RAISE EXCEPTION 'Anonymous execution must be revoked for %', v_function;
    END IF;
    IF NOT has_function_privilege('authenticated', v_function, 'EXECUTE') THEN
      RAISE EXCEPTION 'Authenticated execution must be granted for %', v_function;
    END IF;
  END LOOP;
  SELECT pg_catalog.pg_get_functiondef('public.delete_my_profile_photo(uuid)'::regprocedure) INTO v_definition;
  IF position('v_count <= 2' IN v_definition) = 0 OR position('return v_storage_path' IN lower(v_definition)) = 0 THEN
    RAISE EXCEPTION 'Delete RPC must preserve the two-photo minimum and return the removed storage path';
  END IF;
  SELECT pg_catalog.pg_get_functiondef('public.add_my_profile_photo(text)'::regprocedure) INTO v_definition;
  IF position('v_count >= 7' IN v_definition) = 0 THEN
    RAISE EXCEPTION 'Upload RPC must enforce the seven-photo maximum';
  END IF;
  RAISE NOTICE 'Atomic profile photo RPC regression checks passed';
END
$test$;
