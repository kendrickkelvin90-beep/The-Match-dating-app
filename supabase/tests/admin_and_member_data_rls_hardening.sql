-- Run after 20261201120000_admin_and_member_data_rls_hardening.sql.
DO $tests$
DECLARE
  permissive_boundaries integer;
  missing_owner_policies integer;
  readiness_definition text;
BEGIN
  SELECT count(*) INTO permissive_boundaries
  FROM pg_policies
  WHERE schemaname = 'public'
    AND policyname = 'match_advertiser_data_boundary'
    AND permissive = 'PERMISSIVE';
  IF permissive_boundaries <> 0 THEN
    RAISE EXCEPTION 'Found % permissive advertiser-boundary policies', permissive_boundaries;
  END IF;

  SELECT count(*) INTO missing_owner_policies
  FROM (VALUES
    ('member_onboarding', 'Members manage own onboarding'),
    ('member_private_details', 'Members manage own private details'),
    ('app_admins', 'Users can view their own admin access')
  ) expected(tablename, policyname)
  WHERE NOT EXISTS (
    SELECT 1 FROM pg_policies p
    WHERE p.schemaname = 'public'
      AND p.tablename = expected.tablename
      AND p.policyname = expected.policyname
  );
  IF missing_owner_policies <> 0 THEN
    RAISE EXCEPTION 'One or more owner-only RLS policies are missing';
  END IF;

  IF EXISTS (
    SELECT 1 FROM pg_policies
    WHERE schemaname = 'public'
      AND tablename IN ('member_onboarding', 'member_private_details')
      AND policyname IN ('Members manage own onboarding', 'Members manage own private details')
      AND (
        qual NOT ILIKE '%auth.uid%'
        OR qual NOT ILIKE '%user_id%'
        OR with_check NOT ILIKE '%auth.uid%'
        OR with_check NOT ILIKE '%user_id%'
      )
  ) THEN
    RAISE EXCEPTION 'Private member-data policies are not scoped to the signed-in owner';
  END IF;

  IF NOT EXISTS (
    SELECT 1 FROM information_schema.columns
    WHERE table_schema = 'public'
      AND table_name = 'app_admins'
      AND column_name = 'role'
  ) THEN
    RAISE EXCEPTION 'app_admins.role was not created';
  END IF;

  SELECT pg_get_functiondef('public.get_admin_community_readiness()'::regprocedure)
    INTO readiness_definition;
  IF readiness_definition NOT ILIKE '%is_match_super_admin%'
     OR readiness_definition NOT ILIKE '%< 10%' THEN
    RAISE EXCEPTION 'Dating-lane RPC is missing super-admin enforcement or small-count masking';
  END IF;

  SELECT pg_get_functiondef('public.get_admin_dashboard_metrics()'::regprocedure)
    INTO readiness_definition;
  IF readiness_definition NOT ILIKE '%is_match_admin%' THEN
    RAISE EXCEPTION 'Dashboard metrics RPC is missing its server-side admin check';
  END IF;

  SELECT pg_get_functiondef('public.get_admin_activity_detail(text,integer)'::regprocedure)
    INTO readiness_definition;
  IF readiness_definition NOT ILIKE '%is_match_admin%' THEN
    RAISE EXCEPTION 'Admin activity detail RPC is missing its server-side admin check';
  END IF;
END
$tests$;

-- Non-admin callers must be denied even if they invoke the RPC directly.
BEGIN;
SELECT set_config('request.jwt.claim.sub', '00000000-0000-0000-0000-000000000001', true);
SET LOCAL ROLE authenticated;
DO $denial$
BEGIN
  BEGIN
    PERFORM * FROM public.get_admin_community_readiness();
    RAISE EXCEPTION 'A non-admin unexpectedly read dating-lane aggregates';
  EXCEPTION WHEN insufficient_privilege THEN
    NULL;
  END;
END
$denial$;
ROLLBACK;
