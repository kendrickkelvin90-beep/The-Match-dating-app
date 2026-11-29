-- Keep the legacy no-argument overload backward-compatible without exposing
-- global boost IDs. It now returns only active boosts among the viewer's eligible
-- discovery candidates, just like the p_user_ids overload.
create or replace function public.get_active_discover_boost_ids()
returns setof uuid
language sql
stable
security definer
set search_path = ''
as $function$
  select distinct boost.user_id
  from public.profile_boosts boost
  join public.matchmaking_eligible_candidate_ids() eligible
    on eligible.user_id = boost.user_id
  where boost.starts_at <= now()
    and boost.ends_at > now();
$function$;

revoke all on function public.get_active_discover_boost_ids() from public, anon;
grant execute on function public.get_active_discover_boost_ids() to authenticated;