-- Provide the dashboard's aggregate metrics through a server-authorized RPC.
-- The browser must not receive direct read access to every member's likes or
-- private activity rows merely to display aggregate counts.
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
