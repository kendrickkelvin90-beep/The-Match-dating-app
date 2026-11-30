-- Harden the shared advertiser boundary: it must constrain access, not grant it.
-- PostgreSQL permissive policies are ORed together; making this policy
-- RESTRICTIVE preserves each table's existing member/admin ownership policies.
DO $migration$
DECLARE
  policy_row record;
  boundary_expression text := $expr$
    (CURRENT_USER = 'supabase_auth_admin'::name)
    OR ((SELECT auth.jwt() ->> 'user_role') IS DISTINCT FROM 'advertiser')
    OR private.is_dual_member_advertiser()
  $expr$;
BEGIN
  FOR policy_row IN
    SELECT schemaname, tablename
    FROM pg_policies
    WHERE schemaname = 'public'
      AND policyname = 'match_advertiser_data_boundary'
  LOOP
    EXECUTE format(
      'ALTER TABLE %I.%I ENABLE ROW LEVEL SECURITY',
      policy_row.schemaname,
      policy_row.tablename
    );
    EXECUTE format(
      'DROP POLICY IF EXISTS %I ON %I.%I',
      'match_advertiser_data_boundary',
      policy_row.schemaname,
      policy_row.tablename
    );
    EXECUTE format(
      'CREATE POLICY %I ON %I.%I AS RESTRICTIVE FOR ALL TO public USING (%s) WITH CHECK (%s)',
      'match_advertiser_data_boundary',
      policy_row.schemaname,
      policy_row.tablename,
      boundary_expression,
      boundary_expression
    );
  END LOOP;
END
$migration$;

-- Separate the sensitive dating-lane aggregate from ordinary admin access.
ALTER TABLE public.app_admins
  ADD COLUMN IF NOT EXISTS role text NOT NULL DEFAULT 'admin';

DO $roles$
DECLARE
  admin_total integer;
BEGIN
  SELECT count(*) INTO admin_total FROM public.app_admins;
  IF admin_total = 1 THEN
    UPDATE public.app_admins
       SET role = 'super_admin'
     WHERE user_id = (SELECT user_id FROM public.app_admins LIMIT 1);
  ELSIF NOT EXISTS (
    SELECT 1 FROM public.app_admins WHERE role = 'super_admin'
  ) THEN
    RAISE NOTICE 'No super-admin was assigned automatically; assign one trusted owner explicitly.';
  END IF;
END
$roles$;

DO $constraint$
BEGIN
  IF NOT EXISTS (
    SELECT 1 FROM pg_constraint
    WHERE conrelid = 'public.app_admins'::regclass
      AND conname = 'app_admins_role_check'
  ) THEN
    ALTER TABLE public.app_admins
      ADD CONSTRAINT app_admins_role_check
      CHECK (role IN ('admin', 'super_admin'));
  END IF;
END
$constraint$;

CREATE OR REPLACE FUNCTION public.is_match_super_admin()
RETURNS boolean
LANGUAGE sql
STABLE
SECURITY DEFINER
SET search_path = ''
AS $function$
  SELECT EXISTS (
    SELECT 1
    FROM public.app_admins a
    WHERE a.user_id = (SELECT auth.uid())
      AND a.role = 'super_admin'
  );
$function$;

REVOKE ALL ON FUNCTION public.is_match_super_admin() FROM PUBLIC;
REVOKE ALL ON FUNCTION public.is_match_super_admin() FROM anon;
GRANT EXECUTE ON FUNCTION public.is_match_super_admin() TO authenticated;

-- Dashboard totals are admin-only even when callers bypass the dashboard UI.
CREATE OR REPLACE FUNCTION public.get_admin_dashboard_metrics()
RETURNS TABLE(
  total_profiles bigint,
  total_likes bigint,
  total_messages bigint,
  pending_verification_requests bigint,
  pending_premium_payments bigint,
  pending_member_reports bigint,
  stories_count bigint,
  chat_media_count bigint
)
LANGUAGE plpgsql
STABLE
SECURITY DEFINER
SET search_path = ''
AS $function$
BEGIN
  IF auth.uid() IS NULL OR NOT public.is_match_admin() THEN
    RAISE EXCEPTION 'Admin access required' USING errcode = '42501';
  END IF;

  RETURN QUERY
  SELECT
    (SELECT count(*)::bigint FROM public.profiles),
    (SELECT count(*)::bigint FROM public.likes),
    (SELECT count(*)::bigint FROM public.messages),
    (SELECT count(*)::bigint FROM public.verification_requests WHERE status = 'pending'),
    (SELECT count(*)::bigint FROM public.premium_payment_requests WHERE status = 'pending'),
    (SELECT count(*)::bigint FROM public.member_reports WHERE status = 'pending'),
    (SELECT count(*)::bigint FROM public.stories),
    (SELECT count(*)::bigint FROM public.chat_media);
END;
$function$;

REVOKE ALL ON FUNCTION public.get_admin_dashboard_metrics() FROM PUBLIC;
REVOKE ALL ON FUNCTION public.get_admin_dashboard_metrics() FROM anon;
GRANT EXECUTE ON FUNCTION public.get_admin_dashboard_metrics() TO authenticated;

-- Activity-detail rows are intentionally metadata-only and server-authorized.
-- Do not return story captions, media storage paths, or media contents to admins.
CREATE OR REPLACE FUNCTION public.get_admin_activity_detail(
  p_type text,
  p_limit integer DEFAULT 100
)
RETURNS TABLE(record jsonb)
LANGUAGE plpgsql
STABLE
SECURITY DEFINER
SET search_path = ''
AS $function$
DECLARE
  v_limit integer := greatest(1, least(coalesce(p_limit, 100), 200));
BEGIN
  IF auth.uid() IS NULL OR NOT public.is_match_admin() THEN
    RAISE EXCEPTION 'Admin access required' USING errcode = '42501';
  END IF;

  IF p_type = 'stories' THEN
    RETURN QUERY
    SELECT jsonb_build_object(
      '_title', 'Story ' || left(s.id::text, 8),
      'id', s.id,
      'user_id', s.user_id,
      'story_group_id', s.story_group_id,
      'media_type', s.media_type,
      'created_at', s.created_at,
      'expires_at', s.expires_at
    )
    FROM public.stories s
    ORDER BY s.created_at DESC
    LIMIT v_limit;
  ELSIF p_type = 'chatMedia' THEN
    RETURN QUERY
    SELECT jsonb_build_object(
      '_title', 'Chat media ' || left(m.id::text, 8),
      'id', m.id,
      'sender_id', m.sender_id,
      'receiver_id', m.receiver_id,
      'media_type', m.media_type,
      'view_once', m.view_once,
      'opened_at', m.opened_at,
      'created_at', m.created_at
    )
    FROM public.chat_media m
    ORDER BY m.created_at DESC
    LIMIT v_limit;
  ELSIF p_type = 'likes' THEN
    RETURN QUERY
    SELECT jsonb_build_object(
      '_title', 'Like ' || left(l.id::text, 8),
      'id', l.id,
      'liker_id', l.liker_id,
      'liked_id', l.liked_id,
      'created_at', l.created_at
    )
    FROM public.likes l
    ORDER BY l.created_at DESC
    LIMIT v_limit;
  ELSE
    RAISE EXCEPTION 'Unsupported activity type' USING errcode = '22023';
  END IF;
END;
$function$;

REVOKE ALL ON FUNCTION public.get_admin_activity_detail(text, integer) FROM PUBLIC;
REVOKE ALL ON FUNCTION public.get_admin_activity_detail(text, integer) FROM anon;
GRANT EXECUTE ON FUNCTION public.get_admin_activity_detail(text, integer) TO authenticated;

-- Keep the existing RPC name for compatibility, but require super-admin
-- server-side and mask every aggregate below 10 before it leaves Postgres.
CREATE OR REPLACE FUNCTION public.get_admin_community_readiness()
RETURNS TABLE(
  total_profiles bigint,
  lgbtq_members bigint,
  straight_members bigint,
  community_selection_needed bigint,
  fresh_nearby_locations bigint,
  legacy_members_with_fresh_location bigint
)
LANGUAGE plpgsql
STABLE
SECURITY DEFINER
SET search_path = ''
AS $function$
BEGIN
  IF auth.uid() IS NULL OR NOT public.is_match_super_admin() THEN
    RAISE EXCEPTION 'Super-admin access required' USING errcode = '42501';
  END IF;

  RETURN QUERY
  WITH counts AS (
    SELECT
      count(*)::bigint AS total_profiles,
      count(*) FILTER (
        WHERE private.member_dating_community(p.id) = 'lgbtq'
      )::bigint AS lgbtq_members,
      count(*) FILTER (
        WHERE private.member_dating_community(p.id) = 'straight'
      )::bigint AS straight_members,
      count(*) FILTER (
        WHERE private.member_dating_community(p.id) IS NULL
      )::bigint AS community_selection_needed,
      count(*) FILTER (
        WHERE p.location_sharing IS TRUE
          AND locations.nearby_latitude IS NOT NULL
          AND locations.nearby_longitude IS NOT NULL
          AND locations.nearby_updated_at >= now() - interval '7 days'
      )::bigint AS fresh_nearby_locations,
      count(*) FILTER (
        WHERE private.member_dating_community(p.id) IS NULL
          AND p.location_sharing IS TRUE
          AND locations.nearby_latitude IS NOT NULL
          AND locations.nearby_longitude IS NOT NULL
          AND locations.nearby_updated_at >= now() - interval '7 days'
      )::bigint AS legacy_members_with_fresh_location
    FROM public.profiles p
    LEFT JOIN private.profile_locations locations
      ON locations.user_id = p.id
  )
  SELECT
    CASE WHEN c.total_profiles < 10 THEN NULL ELSE c.total_profiles END,
    CASE WHEN c.lgbtq_members < 10 THEN NULL ELSE c.lgbtq_members END,
    CASE WHEN c.straight_members < 10 THEN NULL ELSE c.straight_members END,
    CASE WHEN c.community_selection_needed < 10 THEN NULL ELSE c.community_selection_needed END,
    CASE WHEN c.fresh_nearby_locations < 10 THEN NULL ELSE c.fresh_nearby_locations END,
    CASE WHEN c.legacy_members_with_fresh_location < 10 THEN NULL ELSE c.legacy_members_with_fresh_location END
  FROM counts c;
END;
$function$;

REVOKE ALL ON FUNCTION public.get_admin_community_readiness() FROM PUBLIC;
REVOKE ALL ON FUNCTION public.get_admin_community_readiness() FROM anon;
GRANT EXECUTE ON FUNCTION public.get_admin_community_readiness() TO authenticated;
