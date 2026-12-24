-- Extend server-side Super Like eligibility and Story upload notices to coin tiers.
begin;

create or replace function public.is_match_premium(p_user_id uuid)
returns boolean
language sql
stable
security definer
set search_path = ''
as $function$
  select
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
    );
$function$;

revoke all on function public.is_match_premium(uuid) from public, anon, authenticated;
grant execute on function public.is_match_premium(uuid) to service_role;

create or replace function public.notify_free_story_uploaded()
returns trigger
language plpgsql
security definer
set search_path = ''
as $function$
declare
  v_is_paid boolean := false;
begin
  select
    exists (
      select 1
      from public.premium_memberships pm
      where pm.user_id = new.user_id
        and pm.premium_until > pg_catalog.now()
    )
    or exists (
      select 1
      from public.match_plus_memberships mpm
      where mpm.user_id = new.user_id
        and mpm.tier in ('plus', 'quarterly', 'annual')
        and mpm.expires_at > pg_catalog.now()
    )
  into v_is_paid;

  if not v_is_paid then
    insert into public.notifications (user_id, type, title, body, is_read)
    values (
      new.user_id,
      'story_uploaded',
      'Your Story was uploaded successfully',
      'Your Story is live for 24 hours. Your next free Story will be available after the 24-hour allowance resets. Match Plus includes up to 3 Stories daily; Quarterly and Annual include unlimited Stories.',
      false
    );
  end if;

  return new;
end;
$function$;

commit;
