begin;
drop function if exists public.submit_member_report(uuid,text,text,text);
CREATE OR REPLACE FUNCTION public.submit_member_report_and_block(
  p_reported_user_id uuid,
  p_reason text,
  p_details text DEFAULT NULL,
  p_block_reason text DEFAULT 'Reported'
) RETURNS void
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path TO ''
AS $function$
DECLARE
  v_reporter uuid := auth.uid();
BEGIN
  IF v_reporter IS NULL THEN
    RAISE EXCEPTION 'You must be signed in to report a member';
  END IF;
  IF EXISTS (
    SELECT 1 FROM public.member_moderation mm
    WHERE mm.user_id = v_reporter
      AND (mm.status = 'banned' OR (mm.status = 'suspended' AND mm.expires_at > now()))
  ) THEN
    RAISE EXCEPTION 'Your account cannot submit reports right now';
  END IF;
  IF p_reported_user_id IS NULL OR p_reported_user_id = v_reporter THEN
    RAISE EXCEPTION 'Invalid member selected';
  END IF;
  IF NOT EXISTS (SELECT 1 FROM public.profiles p WHERE p.id = p_reported_user_id)
     OR EXISTS (
       SELECT 1 FROM public.member_moderation mm
       WHERE mm.user_id = p_reported_user_id
         AND (mm.status = 'banned' OR (mm.status = 'suspended' AND mm.expires_at > now()))
     ) THEN
    RAISE EXCEPTION 'This member cannot be reported right now';
  END IF;
  IF length(btrim(coalesce(p_reason, ''))) < 3 OR length(p_reason) > 1000 THEN
    RAISE EXCEPTION 'A report reason between 3 and 1000 characters is required';
  END IF;

  INSERT INTO public.member_reports (
    reporter_id, reported_user_id, reason, details
  ) VALUES (
    v_reporter, p_reported_user_id, btrim(p_reason), nullif(btrim(coalesce(p_details, '')), '')
  );

  INSERT INTO public.member_blocks (blocker_id, blocked_id, block_reason)
  SELECT v_reporter, p_reported_user_id, coalesce(nullif(btrim(p_block_reason), ''), 'Reported')
  WHERE NOT EXISTS (
    SELECT 1 FROM public.member_blocks mb
    WHERE mb.blocker_id = v_reporter AND mb.blocked_id = p_reported_user_id
  );
END;
$function$;

REVOKE ALL ON FUNCTION public.submit_member_report_and_block(uuid,text,text,text) FROM PUBLIC, anon;
GRANT EXECUTE ON FUNCTION public.submit_member_report_and_block(uuid,text,text,text) TO authenticated;

alter table public.member_reports drop constraint if exists member_reports_reason_check;
alter table public.member_reports add constraint member_reports_reason_check
  check (char_length(btrim(reason)) between 3 and 100);
create policy "Members can submit reports"
on public.member_reports for insert to authenticated
with check (auth.uid() = reporter_id);
grant insert on public.member_reports to authenticated;
commit;