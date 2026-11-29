-- The no-argument legacy overload exposes every active boosted member ID.
-- The app uses the viewer-scoped p_user_ids overload, which filters through
-- matchmaking_eligible_candidate_ids(); remove the unused global overload from API access.
revoke all on function public.get_active_discover_boost_ids() from public, anon, authenticated;