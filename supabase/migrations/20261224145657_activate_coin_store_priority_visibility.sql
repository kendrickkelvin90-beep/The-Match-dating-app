-- Activate purchased Priority Visibility coin-store items and expose their
-- active members to the existing privacy-filtered Discover ranking.
begin;

create table if not exists public.member_priority_visibility (
  user_id uuid primary key references auth.users(id) on delete cascade,
  started_at timestamptz not null default now(),
  expires_at timestamptz not null,
  created_at timestamptz not null default now(),
  updated_at timestamptz not null default now(),
  constraint member_priority_visibility_expiry_check check (expires_at > started_at)
);
alter table public.member_priority_visibility enable row level security;
revoke all on table public.member_priority_visibility from public, anon, authenticated;

create or replace function public.activate_my_priority_visibility(p_item_code text)
returns jsonb language plpgsql security definer set search_path = ''
as $function$
declare
  v_uid uuid := auth.uid();
  v_now timestamptz := now();
  v_duration interval;
  v_remaining integer;
  v_expires_at timestamptz;
begin
  if v_uid is null then raise exception 'Authentication required.'; end if;
  v_duration := case p_item_code
    when 'priority_7d' then interval '7 days'
    when 'priority_30d' then interval '30 days'
    else null end;
  if v_duration is null then raise exception 'Choose a valid Priority Visibility item.'; end if;
  perform pg_catalog.pg_advisory_xact_lock(pg_catalog.hashtextextended(v_uid::text, 7310));
  update public.coin_store_inventory
     set quantity = quantity - 1, updated_at = v_now
   where user_id = v_uid and item_code = p_item_code and quantity > 0
   returning quantity into v_remaining;
  if not found then raise exception 'You do not own an unused Priority Visibility item of this duration.'; end if;
  insert into public.member_priority_visibility(user_id, started_at, expires_at, updated_at)
  values (v_uid, v_now, v_now + v_duration, v_now)
  on conflict (user_id) do update
    set started_at = case
          when public.member_priority_visibility.expires_at > v_now
            then public.member_priority_visibility.started_at else v_now end,
        expires_at = greatest(public.member_priority_visibility.expires_at, v_now) + v_duration,
        updated_at = v_now
  returning expires_at into v_expires_at;
  return pg_catalog.jsonb_build_object('success', true, 'expires_at', v_expires_at, 'remaining_inventory', v_remaining);
end;
$function$;

create or replace function public.get_active_discover_priority_ids(p_user_ids uuid[])
returns setof uuid language plpgsql stable security definer set search_path = ''
as $function$
declare v_viewer_id uuid := auth.uid();
begin
  if v_viewer_id is null then raise exception 'Authentication required' using errcode = '28000'; end if;
  if coalesce(cardinality(p_user_ids), 0) > 100 then raise exception 'A maximum of 100 member IDs can be requested' using errcode = '22023'; end if;
  return query
  select distinct priority.user_id
  from public.member_priority_visibility priority
  join public.matchmaking_eligible_candidate_ids() eligible on eligible.user_id = priority.user_id
  join unnest(coalesce(p_user_ids, '{}'::uuid[])) requested(user_id) on requested.user_id = eligible.user_id
  where priority.started_at <= pg_catalog.now() and priority.expires_at > pg_catalog.now();
end;
$function$;

revoke all on function public.activate_my_priority_visibility(text) from public, anon;
grant execute on function public.activate_my_priority_visibility(text) to authenticated;
revoke all on function public.get_active_discover_priority_ids(uuid[]) from public, anon;
grant execute on function public.get_active_discover_priority_ids(uuid[]) to authenticated;
commit;