-- Record the administrator and timestamp for every report review decision.
begin;
alter table public.member_reports
  add column if not exists reviewed_by uuid references auth.users(id) on delete set null,
  add column if not exists reviewed_at timestamptz;

create or replace function public.admin_review_member_report(p_report_id uuid,p_status text)
returns void language plpgsql security definer set search_path = ''
as $function$
declare v_admin uuid:=auth.uid();
begin
  if v_admin is null or not public.is_match_admin() then
    raise exception 'Admin access denied' using errcode='42501';
  end if;
  if p_status not in ('reviewed','actioned') then raise exception 'Invalid report status'; end if;
  update public.member_reports
  set status=p_status,reviewed_by=v_admin,reviewed_at=pg_catalog.now()
  where id=p_report_id and status in ('pending','reviewed');
  if not found then raise exception 'Open member report not found'; end if;
end;
$function$;
revoke all on function public.admin_review_member_report(uuid,text) from public,anon;
grant execute on function public.admin_review_member_report(uuid,text) to authenticated;
commit;