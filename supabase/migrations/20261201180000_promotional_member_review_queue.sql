-- Promotional/spam review queue. Pending review is visibility-only: it never bans or deletes an account.
begin;

alter table public.profiles
  add column if not exists moderation_status text not null default 'active';
alter table public.profiles drop constraint if exists profiles_moderation_status_check;
alter table public.profiles add constraint profiles_moderation_status_check
  check (moderation_status in ('active','pending_review'));

create table if not exists public.member_promotional_flags (
  id bigint generated always as identity primary key,
  member_id uuid not null references auth.users(id) on delete cascade,
  flagged_by uuid not null references auth.users(id) on delete restrict,
  source text not null check (source in ('admin','member_report')),
  reason text not null check (reason in ('Advertising','Fake account','Selling products','Other')),
  note text,
  status text not null default 'pending_review'
    check (status in ('pending_review','not_spam','actioned')),
  created_at timestamptz not null default now(),
  reviewed_at timestamptz,
  reviewed_by uuid references auth.users(id) on delete restrict
);
create unique index if not exists member_promotional_flags_one_pending_member
  on public.member_promotional_flags(member_id) where status='pending_review';
create index if not exists member_promotional_flags_queue_idx
  on public.member_promotional_flags(status,created_at desc);

alter table public.member_promotional_flags enable row level security;
revoke all on public.member_promotional_flags from public,anon,authenticated;
grant select on public.member_promotional_flags to authenticated;
drop policy if exists "Admins can read promotional flags" on public.member_promotional_flags;
create policy "Admins can read promotional flags"
  on public.member_promotional_flags for select to authenticated
  using ((select public.is_match_admin()));
grant select,insert,update,delete on public.member_promotional_flags to service_role;

alter table public.admin_actions drop constraint if exists admin_actions_action_check;
alter table public.admin_actions add constraint admin_actions_action_check
  check (action in ('suspended','banned','restored','promotional_flagged','promotional_restored'));

create or replace function public.record_promotional_review_action(
  p_member_id uuid,
  p_action text,
  p_reason text,
  p_note text,
  p_actor_id uuid
) returns jsonb
language plpgsql
security definer
set search_path = ''
as $function$
declare
  v_reason text := btrim(coalesce(p_reason,''));
  v_note text := nullif(btrim(coalesce(p_note,'')),'');
begin
  if p_actor_id is null or not exists (
    select 1 from public.app_admins where user_id=p_actor_id
  ) then
    raise exception 'Admin access denied.' using errcode='42501';
  end if;
  if p_member_id is null or p_member_id=p_actor_id then
    raise exception 'You cannot flag or review your own account.';
  end if;
  if exists(select 1 from public.app_admins where user_id=p_member_id) then
    raise exception 'Administrator accounts cannot be flagged here.';
  end if;
  if not exists(select 1 from public.profiles where id=p_member_id) then
    raise exception 'The selected member does not exist.';
  end if;

  if p_action='flag' then
    if v_reason not in ('Advertising','Fake account','Selling products','Other') then
      raise exception 'Choose a valid promotional review reason.';
    end if;
    if length(coalesce(v_note,''))>500 then
      raise exception 'The optional note must be 500 characters or fewer.';
    end if;
    update public.profiles set moderation_status='pending_review' where id=p_member_id;
    insert into public.member_promotional_flags(
      member_id,flagged_by,source,reason,note,status
    ) values(p_member_id,p_actor_id,'admin',v_reason,v_note,'pending_review')
    on conflict(member_id) where status='pending_review'
    do update set flagged_by=excluded.flagged_by,source='admin',
      reason=excluded.reason,note=excluded.note,created_at=now();
    insert into public.admin_actions(admin_id,member_id,action,reason)
      values(p_actor_id,p_member_id,'promotional_flagged',
        left(v_reason || case when v_note is null then '' else ': '||v_note end,500));
  elsif p_action='not_spam' then
    update public.member_promotional_flags
      set status='not_spam',reviewed_at=now(),reviewed_by=p_actor_id
      where member_id=p_member_id and status='pending_review';
    if not found then raise exception 'This member is not awaiting promotional review.'; end if;
    update public.profiles set moderation_status='active' where id=p_member_id;
    insert into public.admin_actions(admin_id,member_id,action,reason)
      values(p_actor_id,p_member_id,'promotional_restored',
        left(coalesce(nullif(v_reason,''),'Reviewed as not spam'),500));
  else
    raise exception 'Unsupported promotional review action.';
  end if;

  return jsonb_build_object('success',true,'member_id',p_member_id,'action',p_action);
end;
$function$;

revoke all on function public.record_promotional_review_action(uuid,text,text,text,uuid)
  from public,anon,authenticated;
grant execute on function public.record_promotional_review_action(uuid,text,text,text,uuid)
  to service_role;

-- A member report marked "Advertising or spam" enters the same queue automatically.
create or replace function public.capture_promotional_member_report()
returns trigger
language plpgsql
security definer
set search_path = ''
as $function$
declare
  v_reason text := coalesce(new.reason,'');
  v_details text := nullif(btrim(coalesce(new.details,'')),'');
begin
  if lower(v_reason) like 'advertising or spam:%' then
    update public.profiles set moderation_status='pending_review'
      where id=new.reported_user_id;
    insert into public.member_promotional_flags(
      member_id,flagged_by,source,reason,note,status
    ) values(
      new.reported_user_id,new.reporter_id,'member_report','Advertising',
      left(coalesce(v_reason,'') || case when v_details is null then '' else E'\n'||v_details end,500),
      'pending_review'
    )
    on conflict(member_id) where status='pending_review'
    do update set note=left(coalesce(member_promotional_flags.note,'') ||
      E'\n' || excluded.note,500),created_at=now();
  end if;
  return new;
end;
$function$;

drop trigger if exists capture_promotional_member_report on public.member_reports;
create trigger capture_promotional_member_report
  after insert on public.member_reports
  for each row execute function public.capture_promotional_member_report();

-- A later suspend/ban/restore resolves the pending promotional queue entry.
create or replace function public.resolve_promotional_flag_after_moderation()
returns trigger
language plpgsql
security definer
set search_path = ''
as $function$
begin
  if new.action in ('suspended','banned','restored') then
    update public.member_promotional_flags
      set status='actioned',reviewed_at=now(),reviewed_by=new.admin_id
      where member_id=new.member_id and status='pending_review';
    update public.profiles set moderation_status='active'
      where id=new.member_id and moderation_status='pending_review';
  end if;
  return new;
end;
$function$;
drop trigger if exists resolve_promotional_flag_after_moderation on public.admin_actions;
create trigger resolve_promotional_flag_after_moderation
  after insert on public.admin_actions
  for each row execute function public.resolve_promotional_flag_after_moderation();

-- Apply the pending-review visibility rule to the exact server-side RPCs
-- currently used by Discover and Nearby. Keep all existing eligibility logic intact.
do $migration$
declare
  v_signature text;
  v_oid regprocedure;
  v_definition text;
  v_updated text;
  v_specs text[][] := array[
    array['public.discover_profiles_secure(double precision,integer,integer,text)','p[.]id[[:space:]]*<>[[:space:]]*auth[.]uid[(][)]','p.id <> auth.uid()'],
    array['public.nearby_profiles_secure(double precision)','candidate[.]id[[:space:]]*<>[[:space:]]*viewer[.]id','candidate.id <> viewer.id'],
    array['public.nearby_map_markers_secure(double precision)','p[.]id[[:space:]]*<>[[:space:]]*auth[.]uid[(][)]','p.id <> auth.uid()'],
    array['public.premium_nearby_profiles_secure(double precision)','p[.]id[[:space:]]*<>[[:space:]]*auth[.]uid[(][)]','p.id <> auth.uid()']
  ];
  v_spec text[];
begin
  foreach v_spec slice 1 in array v_specs loop
    v_signature := v_spec[1];
    v_oid := pg_catalog.to_regprocedure(v_signature);
    if v_oid is null then
      raise exception 'Expected visibility RPC is missing: %',v_signature;
    end if;
    v_definition := pg_catalog.pg_get_functiondef(v_oid);
    v_updated := pg_catalog.regexp_replace(
      v_definition,
      v_spec[2],
      v_spec[3] || ' AND coalesce(' ||
        case when v_signature like '%nearby_profiles_secure%' and v_signature not like '%nearby_map%' and v_signature not like '%premium_nearby%' then 'candidate' else 'p' end ||
        '.moderation_status, ''active'') <> ''pending_review''',
      'i'
    );
    if v_updated=v_definition then
      raise exception 'Could not add pending-review guard to %',v_signature;
    end if;
    execute v_updated;
  end loop;

  -- The Discover candidate-ID gate is a second server-side boundary.
  v_oid := pg_catalog.to_regprocedure(
    'public.matchmaking_eligible_candidate_ids(double precision,integer,integer,text,text,text[],boolean,text,integer)'
  );
  if v_oid is not null then
    v_definition := pg_catalog.pg_get_functiondef(v_oid);
    v_updated := pg_catalog.replace(
      v_definition,
      'and public.is_match_profile_complete(candidate.id)',
      'and coalesce(candidate.moderation_status, ''active'') <> ''pending_review''
      and public.is_match_profile_complete(candidate.id)'
    );
    if v_updated=v_definition then
      raise exception 'Could not add pending-review guard to matchmaking_eligible_candidate_ids';
    end if;
    execute v_updated;
  end if;
end;
$migration$;

-- Prevent ordinary members from changing the moderation visibility field through profile updates.
-- Trusted SECURITY DEFINER review/report RPCs and the service role can change it.
create or replace function public.guard_profile_moderation_status()
returns trigger
language plpgsql
set search_path = ''
as $function$
begin
  if new.moderation_status is distinct from old.moderation_status
     and current_user not in ('postgres','service_role')
     and not public.is_match_admin() then
    raise exception 'Only administrators can change moderation visibility status.'
      using errcode='42501';
  end if;
  return new;
end;
$function$;
revoke all on function public.guard_profile_moderation_status()
  from public,anon,authenticated;
drop trigger if exists guard_profile_moderation_status on public.profiles;
create trigger guard_profile_moderation_status
  before update of moderation_status on public.profiles
  for each row execute function public.guard_profile_moderation_status();

comment on column public.profiles.moderation_status is
  'Visibility review state only: pending_review hides a profile from new Discover and Nearby results without banning or deleting the account.';

commit;
