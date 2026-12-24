-- Extend the existing Premium-level entitlements to coin-funded Quarterly and Annual memberships.
-- Match Plus remains limited to the specific benefits in its plan.
begin;

create or replace function private.is_match_premium(p_user_id uuid)
returns boolean
language sql
stable
security definer
set search_path = ''
as $function$
  select
    auth.uid() is not null
    and p_user_id is not null
    and (
      p_user_id = auth.uid()
      or exists (
        select 1
        from public.chat_media cm
        where (cm.sender_id = p_user_id and cm.receiver_id = auth.uid())
           or (cm.receiver_id = p_user_id and cm.sender_id = auth.uid())
      )
    )
    and (
      exists (
        select 1
        from public.premium_memberships pm
        where pm.user_id = p_user_id
          and pm.premium_until is not null
          and pm.premium_until > pg_catalog.now()
      )
      or exists (
        select 1
        from public.match_plus_memberships mpm
        where mpm.user_id = p_user_id
          and mpm.tier in ('quarterly', 'annual')
          and mpm.expires_at > pg_catalog.now()
      )
    );
$function$;

revoke all on function private.is_match_premium(uuid) from public, anon;
grant execute on function private.is_match_premium(uuid) to authenticated, service_role;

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
  select distinct requested.user_id
  from unnest(coalesce(p_user_ids, array[]::uuid[])) requested(user_id)
  where (
      exists (
        select 1
        from public.premium_memberships pm
        where pm.user_id = requested.user_id
          and pm.premium_until > pg_catalog.now()
      )
      or exists (
        select 1
        from public.match_plus_memberships mpm
        where mpm.user_id = requested.user_id
          and mpm.tier in ('quarterly', 'annual')
          and mpm.expires_at > pg_catalog.now()
      )
    )
    and public.can_interact_with_member(requested.user_id) is true;
end;
$function$;

grant execute on function public.activate_my_profile_boost() to authenticated;

commit;
