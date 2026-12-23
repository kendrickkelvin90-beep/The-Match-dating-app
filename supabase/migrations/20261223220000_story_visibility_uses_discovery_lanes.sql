-- Let transgender and bisexual members see Stories in the same lanes
-- selected in their private Discover preferences. Other members remain in
-- their assigned lane. Existing Story audience, mutual-match, compatibility,
-- block, moderation, profile-completeness and media rules remain enforced.

begin;

create or replace function private.member_story_lane_allowed(
  p_viewer_id uuid,
  p_owner_id uuid
)
returns boolean
language sql
stable
security definer
set search_path = ''
as $function$
  select
    p_viewer_id is not null
    and p_owner_id is not null
    and p_viewer_id <> p_owner_id
    and case
      when (
        lower(btrim(coalesce(
          viewer_onboarding.answers ->> 'gender_identity',
          viewer_profile.gender_identity,
          ''
        ))) in ('trans man', 'transgender man', 'trans woman', 'transgender woman')
        or lower(btrim(coalesce(
          viewer_onboarding.answers ->> 'sexual_orientation', ''
        ))) = 'bisexual'
      ) then
        case coalesce(
          nullif(lower(btrim(viewer_onboarding.answers ->> 'discovery_dating_lane')), ''),
          'both'
        )
          when 'straight' then private.member_dating_community(p_owner_id) = 'straight'
          when 'lgbtq' then private.member_dating_community(p_owner_id) = 'lgbtq'
          when 'both' then private.member_dating_community(p_owner_id) in ('straight', 'lgbtq')
          else false
        end
      else
        private.member_dating_community(p_owner_id) =
          private.member_dating_community(p_viewer_id)
    end
  from public.profiles viewer_profile
  join public.member_onboarding viewer_onboarding
    on viewer_onboarding.user_id = viewer_profile.id
  where viewer_profile.id = p_viewer_id;
$function$;

revoke all on function private.member_story_lane_allowed(uuid, uuid)
  from public, anon;
grant execute on function private.member_story_lane_allowed(uuid, uuid)
  to authenticated;

-- Preserve the complete reciprocal eligibility gate for Everyone Stories,
-- changing only the lane decision to follow the viewer's saved Discover lane.
create or replace function private.can_view_story_from_owner(p_owner_id uuid)
returns boolean
language sql
stable
security definer
set search_path = ''
as $function$
  select
    auth.uid() is not null
    and p_owner_id is not null
    and p_owner_id <> auth.uid()
    and private.member_story_lane_allowed(auth.uid(), p_owner_id)
    and exists (
      select 1
      from public.profiles viewer
      join public.profiles owner on owner.id = p_owner_id
      join public.member_onboarding viewer_onboarding on viewer_onboarding.user_id = viewer.id
      join public.member_onboarding owner_onboarding on owner_onboarding.user_id = owner.id
      where viewer.id = auth.uid()
        and public.is_match_profile_complete(viewer.id)
        and public.is_match_profile_complete(owner.id)
        and viewer.age >= 18
        and owner.age >= 18
        and private.match_preference_accepts_gender(viewer.interested_in, owner.gender_identity)
        and private.match_preference_accepts_gender(owner.interested_in, viewer.gender_identity)
        and private.member_meets_partner_preferences(viewer.id, owner.id)
        and private.member_meets_partner_preferences(owner.id, viewer.id)
        and nullif(btrim(viewer_onboarding.answers ->> 'sexual_orientation'), '') is not null
        and nullif(btrim(owner_onboarding.answers ->> 'sexual_orientation'), '') is not null
        and (select count(*) from public.profile_photos viewer_photo where viewer_photo.user_id = viewer.id) >= 2
        and (select count(*) from public.profile_photos owner_photo where owner_photo.user_id = owner.id) >= 2
        and not exists (
          select 1 from public.member_blocks block_record
          where (block_record.blocker_id = viewer.id and block_record.blocked_id = owner.id)
             or (block_record.blocker_id = owner.id and block_record.blocked_id = viewer.id)
        )
        and not exists (
          select 1 from public.member_moderation moderation
          where moderation.user_id in (viewer.id, owner.id)
            and (
              moderation.status = 'banned'
              or (moderation.status = 'suspended' and moderation.expires_at > now())
            )
        )
    );
$function$;

revoke all on function private.can_view_story_from_owner(uuid)
  from public, anon;
grant execute on function private.can_view_story_from_owner(uuid)
  to authenticated;

-- The notification-specific pair helper is also used outside an end-user RLS
-- context. Patch its original reciprocal eligibility definition to use the
-- same selected-lane helper as the Stories table and media policies.
do $migration$
declare
  old_definition text;
  new_definition text;
begin
  select pg_catalog.pg_get_functiondef(
    'private.can_view_story_between(uuid,uuid)'::regprocedure
  ) into old_definition;
  new_definition := pg_catalog.regexp_replace(
    old_definition,
    'and private[.]member_dating_community[(]viewer[.]id[)] is not null[[:space:]]+and private[.]member_dating_community[(]owner[.]id[)][[:space:]]*=[[:space:]]*private[.]member_dating_community[(]viewer[.]id[)]',
    'and private.member_story_lane_allowed(viewer.id, owner.id)',
    'g'
  );  if new_definition = old_definition then
    raise exception 'Expected Story notification lane predicate was not found';
  end if;
  execute new_definition;
end;
$migration$;

drop policy if exists "Members can view stories allowed by audience" on public.stories;
create policy "Members can view stories allowed by audience"
on public.stories
for select
to authenticated
using (
  expires_at > now()
  and (
    user_id = auth.uid()
    or (
      audience = 'everyone'
      and private.can_view_story_from_owner(user_id)
    )
    or (
      audience = 'matches'
      and private.member_story_lane_allowed(auth.uid(), user_id)
      and public.can_interact_with_member(user_id)
      and public.are_users_mutual_matches(auth.uid(), user_id)
    )
  )
);

drop policy if exists "Members read permitted story media" on storage.objects;
create policy "Members read permitted story media"
on storage.objects
for select
to authenticated
using (
  bucket_id = 'story-media'
  and exists (
    select 1
    from public.stories s
    where s.media_url = objects.name
      and s.expires_at > now()
      and (
        s.user_id = auth.uid()
        or (
          s.audience = 'everyone'
          and private.can_view_story_from_owner(s.user_id)
        )
        or (
          s.audience = 'matches'
          and private.member_story_lane_allowed(auth.uid(), s.user_id)
          and public.can_interact_with_member(s.user_id)
          and public.are_users_mutual_matches(auth.uid(), s.user_id)
        )
      )
  )
);

-- Keep Story-view inserts aligned with the same lane and audience checks.
drop policy if exists "Members can record their own story views" on public.story_views;
create policy "Members can record their own story views"
on public.story_views
for insert
to authenticated
with check (
  auth.uid() = viewer_id
  and exists (
    select 1
    from public.stories s
    where s.id = story_views.story_id
      and s.user_id <> auth.uid()
      and s.expires_at > now()
      and (
        (s.audience = 'everyone' and private.can_view_story_from_owner(s.user_id))
        or (
          s.audience = 'matches'
          and private.member_story_lane_allowed(auth.uid(), s.user_id)
          and public.can_interact_with_member(s.user_id)
          and public.are_users_mutual_matches(auth.uid(), s.user_id)
        )
      )
  )
);

-- Story upload notifications follow the same selected lane(s), not merely
-- the uploader's own assigned lane.
create or replace function public.notify_connected_members_of_story()
returns trigger
language plpgsql
security definer
set search_path = ''
as $function$
declare
  v_name text;
begin
  select coalesce(nullif(btrim(p.display_name), ''), 'A member')
    into v_name
  from public.profiles p
  where p.id = new.user_id;

  insert into public.notifications(
    user_id, type, title, body, related_user_id, is_read, action_url, action_label
  )
  select distinct candidate.id,
    'story_uploaded',
    v_name || ' just uploaded a Story',
    v_name || ' just shared a new Story. Want to check it out? Open Discover to watch.',
    new.user_id,
    false,
    '/#discover',
    'Check it out'
  from public.profiles candidate
  where candidate.id <> new.user_id
    and private.member_story_lane_allowed(candidate.id, new.user_id)
    and (
      (new.audience = 'everyone' and private.can_view_story_between(candidate.id, new.user_id))
      or (
        new.audience = 'matches'
        and private.can_view_story_match_between(candidate.id, new.user_id)
        and public.are_users_mutual_matches(candidate.id, new.user_id)
      )
    )
    and not exists (
      select 1 from public.member_blocks b
      where (b.blocker_id = candidate.id and b.blocked_id = new.user_id)
         or (b.blocker_id = new.user_id and b.blocked_id = candidate.id)
    )
    and not exists (
      select 1 from public.notifications prior
      where prior.user_id = candidate.id
        and prior.related_user_id = new.user_id
        and prior.type = 'story_uploaded'
        and prior.created_at > now() - interval '12 hours'
    );

  return new;
end;
$function$;

revoke all on function public.notify_connected_members_of_story()
  from public, anon, authenticated;

commit;
