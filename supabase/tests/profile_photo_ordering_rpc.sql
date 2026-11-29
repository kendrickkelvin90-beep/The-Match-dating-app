-- Integration and privilege regression checks for atomic profile photo RPCs.
BEGIN;
DO $test$
DECLARE
  v_definition text;
  v_function regprocedure;
  v_user uuid := gen_random_uuid();
  v_other uuid := gen_random_uuid();
  v_limit_user uuid := gen_random_uuid();
  v_first uuid;
  v_second uuid;
  v_third uuid;
  v_added uuid;
  v_two_a uuid;
  v_two_b uuid;
  v_ok boolean;
  v_path text;
  v_rejected boolean;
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
      RAISE EXCEPTION 'Photo RPC % is missing owner checks or transaction locking', v_function;
    END IF;
    IF has_function_privilege('anon', v_function, 'EXECUTE') THEN
      RAISE EXCEPTION 'Anonymous execution must be revoked for %', v_function;
    END IF;
    IF NOT has_function_privilege('authenticated', v_function, 'EXECUTE') THEN
      RAISE EXCEPTION 'Authenticated execution must be granted for %', v_function;
    END IF;
  END LOOP;

  INSERT INTO public.profile_photos(user_id,storage_path,position)
  VALUES (v_user,'b2://first',0) RETURNING id INTO v_first;
  INSERT INTO public.profile_photos(user_id,storage_path,position)
  VALUES (v_user,'b2://second',2) RETURNING id INTO v_second;
  INSERT INTO public.profile_photos(user_id,storage_path,position)
  VALUES (v_user,'b2://third',2) RETURNING id INTO v_third;

  -- A second member owns two photos, allowing cross-member access to be tested
  -- independently from the two-photo minimum.
  INSERT INTO public.profile_photos(user_id,storage_path,position)
  VALUES (v_other,'b2://other-a',0) RETURNING id INTO v_two_a;
  INSERT INTO public.profile_photos(user_id,storage_path,position)
  VALUES (v_other,'b2://other-b',1) RETURNING id INTO v_two_b;

  PERFORM set_config('request.jwt.claim.sub',v_user::text,true);
  SELECT public.set_my_main_profile_photo(v_second) INTO v_ok;
  IF v_ok IS DISTINCT FROM true THEN RAISE EXCEPTION 'Main-photo RPC did not return true'; END IF;
  IF NOT EXISTS (SELECT 1 FROM public.profile_photos WHERE id=v_second AND position=0)
     OR NOT EXISTS (SELECT 1 FROM public.profile_photos WHERE id=v_first AND position=1)
     OR NOT EXISTS (SELECT 1 FROM public.profile_photos WHERE id=v_third AND position=2) THEN
    RAISE EXCEPTION 'Main-photo selection did not produce the expected stable order';
  END IF;

  SELECT public.add_my_profile_photo('b2://users/'||v_user::text||'/added') INTO v_added;
  IF NOT EXISTS (SELECT 1 FROM public.profile_photos WHERE id=v_added AND position=3) THEN
    RAISE EXCEPTION 'Photo append did not add the next contiguous position';
  END IF;

  v_rejected := false;
  BEGIN
    PERFORM public.add_my_profile_photo('b2://users/'||v_other::text||'/foreign');
  EXCEPTION WHEN SQLSTATE '22023' THEN
    v_rejected := true;
  END;
  IF NOT v_rejected THEN RAISE EXCEPTION 'Append RPC accepted another member storage path'; END IF;

  SELECT public.delete_my_profile_photo(v_second) INTO v_path;
  IF v_path IS DISTINCT FROM 'b2://second' THEN RAISE EXCEPTION 'Delete RPC returned the wrong storage path'; END IF;
  IF NOT EXISTS (SELECT 1 FROM public.profile_photos WHERE id=v_first AND position=0)
     OR NOT EXISTS (SELECT 1 FROM public.profile_photos WHERE id=v_third AND position=1)
     OR NOT EXISTS (SELECT 1 FROM public.profile_photos WHERE id=v_added AND position=2) THEN
    RAISE EXCEPTION 'Delete RPC did not promote the next photo and compact positions';
  END IF;

  PERFORM set_config('request.jwt.claim.sub',v_other::text,true);
  v_rejected := false;
  BEGIN
    PERFORM public.set_my_main_profile_photo(v_first);
  EXCEPTION WHEN SQLSTATE '42501' THEN
    v_rejected := true;
  END;
  IF NOT v_rejected THEN RAISE EXCEPTION 'Cross-member photo reorder was not rejected'; END IF;

  v_rejected := false;
  BEGIN
    PERFORM public.delete_my_profile_photo(v_two_a);
  EXCEPTION WHEN SQLSTATE '22023' THEN
    v_rejected := true;
  END;
  IF NOT v_rejected THEN RAISE EXCEPTION 'Delete RPC did not preserve the two-photo minimum'; END IF;

  INSERT INTO public.profile_photos(user_id,storage_path,position)
  SELECT v_limit_user,'b2://limit-'||n,n-1 FROM generate_series(1,7) n;
  PERFORM set_config('request.jwt.claim.sub',v_limit_user::text,true);
  v_rejected := false;
  BEGIN
    PERFORM public.add_my_profile_photo('b2://users/'||v_limit_user::text||'/eighth');
  EXCEPTION WHEN SQLSTATE '22023' THEN
    v_rejected := true;
  END;
  IF NOT v_rejected THEN RAISE EXCEPTION 'Append RPC did not enforce the seven-photo maximum'; END IF;

  RAISE NOTICE 'Atomic profile photo RPC integration checks passed';
END
$test$;
ROLLBACK;
