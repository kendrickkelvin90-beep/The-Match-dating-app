begin;
drop function if exists public.admin_review_member_report(uuid,text);
alter table public.member_reports drop column if exists reviewed_at;
alter table public.member_reports drop column if exists reviewed_by;
commit;