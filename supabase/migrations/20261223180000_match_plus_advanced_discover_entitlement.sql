-- Align server-side advanced Discover entitlement with the app's existing Match Plus rules.
-- Premium remains valid; only active quarterly and annual Match Plus memberships unlock these filters.
do $discover_entitlement_migration$
declare
  v_definition text;
  v_position integer;
  v_old text := $old$
  select exists (
    select 1
    from public.premium_memberships pm
    where pm.user_id = v_viewer_id
      and pm.premium_until > pg_catalog.now()
  ) into v_is_premium;
  $old$;
  v_new text := $new$
  select (
    exists (
      select 1
      from public.premium_memberships pm
      where pm.user_id = v_viewer_id
        and pm.premium_until > pg_catalog.now()
    )
    or exists (
      select 1
      from public.match_plus_memberships mp
      where mp.user_id = v_viewer_id
        and mp.tier in ('quarterly', 'annual')
        and mp.expires_at > pg_catalog.now()
    )
  ) into v_is_premium;
  $new$;
begin
  select pg_catalog.pg_get_functiondef(
    'public.matchmaking_eligible_candidate_ids_v2(double precision,integer,integer,text,text,text[],boolean,text,integer,text[])'::pg_catalog.regprocedure
  ) into v_definition;
  v_position := pg_catalog.strpos(v_definition, v_old);
  if v_definition is null or v_position = 0 then
    raise exception 'Expected Premium-only entitlement check was not found; refusing to rewrite the Discover function.';
  end if;
  if pg_catalog.strpos(pg_catalog.substr(v_definition, v_position + pg_catalog.length(v_old)), v_old) > 0 then
    raise exception 'Entitlement check matched more than once; refusing to rewrite the Discover function.';
  end if;
  execute pg_catalog.replace(v_definition, v_old, v_new);
end;
$discover_entitlement_migration$;
