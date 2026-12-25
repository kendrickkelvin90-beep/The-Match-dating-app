-- Require active account status to create Stories and emit Story notifications.
begin;
drop policy if exists "Members can create their own stories" on public.stories;
create policy "Members can create their own stories"
on public.stories for insert to authenticated
with check (
  auth.uid() = user_id
  and expires_at > pg_catalog.now()
  and expires_at <= pg_catalog.now() + interval '24 hours'
  and not exists (
    select 1 from public.member_moderation moderation
    where moderation.user_id = auth.uid()
      and (
        moderation.status = 'banned'
        or (moderation.status = 'suspended' and moderation.expires_at > pg_catalog.now())
      )
  )
);
create or replace function public.notify_connected_members_of_story()
returns trigger
language plpgsql
security definer
set search_path = ''
as $function$
declare
  v_name text;
  v_lane text;
begin
  if exists (
    select 1
    from public.member_moderation moderation
    where moderation.user_id = new.user_id
      and (
        moderation.status = 'banned'
        or (moderation.status = 'suspended' and moderation.expires_at > pg_catalog.now())
      )
  ) then
    return new;
  end if;

  select coalesce(nullif(btrim(p.display_name), ''), 'A member')
    into v_name
  from public.profiles p
  where p.id = new.user_id;

  v_lane := private.member_dating_community(new.user_id);
  if v_lane is null then return new; end if;

  insert into public.notifications(
    user_id, type, title, body, related_user_id, is_read, action_url, action_label
  )
  select distinct candidate.user_id,
    'story_uploaded',
    v_name || ' just uploaded a Story',
    v_name || ' just shared a new Story. Want to check it out? Open Discover to watch.',
    new.user_id,
    false,
    '/#discover',
    'Check it out'
  from (
    select p.id as user_id
    from public.profiles p
  ) candidate
  where candidate.user_id <> new.user_id
    -- Explicit lane check applies to both audience types.
    and private.member_dating_community(candidate.user_id) = v_lane
    and (
      (new.audience = 'everyone' and private.can_view_story_between(candidate.user_id, new.user_id))
      or (
        new.audience = 'matches'
        and private.can_view_story_match_between(candidate.user_id, new.user_id)
      )
    )
    and not exists (
      select 1 from public.member_blocks b
      where (b.blocker_id = candidate.user_id and b.blocked_id = new.user_id)
         or (b.blocker_id = new.user_id and b.blocked_id = candidate.user_id)
    )
    and not exists (
      select 1 from public.notifications prior
      where prior.user_id = candidate.user_id
        and prior.related_user_id = new.user_id
        and prior.type = 'story_uploaded'
        and prior.created_at > now() - interval '12 hours'
    );

  return new;
end;
$function$;
revoke all on function public.notify_connected_members_of_story() from public, anon, authenticated;
commit;