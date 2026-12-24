-- Correct the active-window column used by the Priority Visibility lookup.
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
revoke all on function public.get_active_discover_priority_ids(uuid[]) from public, anon;
grant execute on function public.get_active_discover_priority_ids(uuid[]) to authenticated;