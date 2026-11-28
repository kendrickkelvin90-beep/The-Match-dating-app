-- Restore the signed-in Discover badge lookup without exposing arbitrary membership data.
-- Results are limited to IDs the current member is allowed to interact with.
create or replace function public.get_active_premium_member_ids(p_user_ids uuid[])
returns table(user_id uuid)
language plpgsql
stable
security definer
set search_path = ''
as $function$
declare
  v_viewer_id uuid := auth.uid();
begin
  if v_viewer_id is null then
    raise exception 'Authentication required' using errcode = '28000';
  end if;

  if coalesce(cardinality(p_user_ids), 0) > 100 then
    raise exception 'A maximum of 100 member IDs can be requested' using errcode = '22023';
  end if;

  return query
  select distinct pm.user_id
  from public.premium_memberships pm
  join unnest(coalesce(p_user_ids, array[]::uuid[])) requested(user_id)
    on requested.user_id = pm.user_id
  where pm.premium_until > pg_catalog.now()
    and public.can_interact_with_member(pm.user_id) is true;
end;
$function$;

revoke all on function public.get_active_premium_member_ids(uuid[]) from public;
revoke all on function public.get_active_premium_member_ids(uuid[]) from anon;
grant execute on function public.get_active_premium_member_ids(uuid[]) to authenticated;
grant execute on function public.get_active_premium_member_ids(uuid[]) to service_role;
