-- Apply a consistent 100-character reason limit and a 24-hour open-report rate limit.
begin;
alter table public.member_reports drop constraint if exists member_reports_reason_check;
alter table public.member_reports add constraint member_reports_reason_check
  check (char_length(btrim(reason)) between 3 and 100);
-- Force member reports through the rate-limited RPCs; direct table inserts bypass the limit.
drop policy if exists "Members can submit reports" on public.member_reports;
revoke insert on public.member_reports from authenticated;

create or replace function public.submit_member_report_and_block(
  p_reported_user_id uuid,
  p_reason text,
  p_details text default null,
  p_block_reason text default 'Reported'
) returns void
language plpgsql security definer set search_path = ''
as $function$
declare v_reporter uuid := auth.uid();
begin
  if v_reporter is null then raise exception 'You must be signed in to report a member'; end if;
  if exists (select 1 from public.member_moderation mm where mm.user_id=v_reporter
    and (mm.status='banned' or (mm.status='suspended' and mm.expires_at>pg_catalog.now()))) then
    raise exception 'Your account cannot submit reports right now';
  end if;
  if p_reported_user_id is null or p_reported_user_id=v_reporter then raise exception 'Invalid member selected'; end if;
  if not exists(select 1 from public.profiles p where p.id=p_reported_user_id)
    or exists(select 1 from public.member_moderation mm where mm.user_id=p_reported_user_id
      and (mm.status='banned' or (mm.status='suspended' and mm.expires_at>pg_catalog.now()))) then
    raise exception 'This member cannot be reported right now';
  end if;
  if p_reason is null or char_length(btrim(p_reason))<3 or char_length(btrim(p_reason))>100 then
    raise exception 'A report reason between 3 and 100 characters is required';
  end if;
  if p_details is not null and char_length(p_details)>1000 then raise exception 'Report details must be 1,000 characters or fewer'; end if;
  perform pg_catalog.pg_advisory_xact_lock(pg_catalog.hashtextextended(v_reporter::text||':'||p_reported_user_id::text,0));
  if exists(select 1 from public.member_reports r where r.reporter_id=v_reporter and r.reported_user_id=p_reported_user_id
    and r.status in ('pending','reviewed') and r.created_at>pg_catalog.now()-interval '24 hours') then
    raise exception 'You already have an open report for this member. Please wait 24 hours before reporting again';
  end if;
  insert into public.member_reports(reporter_id,reported_user_id,reason,details)
  values(v_reporter,p_reported_user_id,btrim(p_reason),nullif(btrim(coalesce(p_details,'')),''));
  insert into public.member_blocks(blocker_id,blocked_id,block_reason)
  select v_reporter,p_reported_user_id,coalesce(nullif(btrim(p_block_reason),''),'Reported')
  where not exists(select 1 from public.member_blocks b where b.blocker_id=v_reporter and b.blocked_id=p_reported_user_id);
end;
$function$;
revoke all on function public.submit_member_report_and_block(uuid,text,text,text) from public,anon;
grant execute on function public.submit_member_report_and_block(uuid,text,text,text) to authenticated;

create or replace function public.submit_member_report(
  p_reported_user_id uuid,
  p_reason text,
  p_details text default null,
  p_source text default 'chat'
) returns uuid
language plpgsql security definer set search_path = ''
as $function$
declare v_reporter uuid:=auth.uid(); v_report_id uuid;
begin
  if v_reporter is null then raise exception 'You must be signed in to report a member'; end if;
  if p_reported_user_id is null or p_reported_user_id=v_reporter then raise exception 'Invalid member selected'; end if;
  if p_source is null or p_source not in ('chat','story') then raise exception 'Invalid report source'; end if;
  if p_reason is null or char_length(btrim(p_reason))<3 or char_length(btrim(p_reason))>100 then
    raise exception 'A report reason between 3 and 100 characters is required';
  end if;
  if p_details is not null and char_length(p_details)>1000 then raise exception 'Report details must be 1,000 characters or fewer'; end if;
  if exists(select 1 from public.member_moderation mm where mm.user_id=v_reporter
    and (mm.status='banned' or (mm.status='suspended' and mm.expires_at>pg_catalog.now()))) then
    raise exception 'Your account cannot submit reports right now';
  end if;
  if not exists(select 1 from public.profiles p where p.id=p_reported_user_id)
    or exists(select 1 from public.member_moderation mm where mm.user_id=p_reported_user_id
      and (mm.status='banned' or (mm.status='suspended' and mm.expires_at>pg_catalog.now()))) then
    raise exception 'This member cannot be reported right now';
  end if;
  perform pg_catalog.pg_advisory_xact_lock(pg_catalog.hashtextextended(v_reporter::text||':'||p_reported_user_id::text,0));
  if exists(select 1 from public.member_reports r where r.reporter_id=v_reporter and r.reported_user_id=p_reported_user_id
    and r.status in ('pending','reviewed') and r.created_at>pg_catalog.now()-interval '24 hours') then
    raise exception 'You already have an open report for this member. Please wait 24 hours before reporting again';
  end if;
  insert into public.member_reports(reporter_id,reported_user_id,reason,details)
  values(v_reporter,p_reported_user_id,btrim(p_reason),
    nullif(pg_catalog.left(pg_catalog.concat_ws(E'\n',case when p_source='chat' then 'Reported from chat.' else 'Reported from Story.' end,nullif(btrim(coalesce(p_details,'')),'')),1000),''))
  returning id into v_report_id;
  return v_report_id;
end;
$function$;
revoke all on function public.submit_member_report(uuid,text,text,text) from public,anon;
grant execute on function public.submit_member_report(uuid,text,text,text) to authenticated;
commit;