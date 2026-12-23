-- Stories follow the saved Discover lane preference for transgender and bisexual members.
-- This changes Stories visibility only; Events and all other member lane rules remain unchanged.

create or replace function private.can_view_story_from_owner(p_owner_id uuid)
returns boolean
language sql
stable
security definer
set search_path to ''
as $function$
  select
    auth.uid() is not null
    and p_owner_id is not null
    and p_owner_id <> auth.uid()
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
        and private.member_dating_community(viewer.id) is not null
        and private.member_dating_community(owner.id) is not null
        and (
          case
            when lower(btrim(coalesce(viewer.gender_identity, ''))) in (
              'trans man', 'trans woman', 'transgender man', 'transgender woman',
              'transgender male', 'transgender female'
            )
              or lower(btrim(coalesce(viewer_onboarding.answers ->> 'sexual_orientation', '')))
                in ('bisexual', 'bi-sexual', 'bi sexual')
            then
              case lower(btrim(coalesce(viewer_onboarding.answers ->> 'discovery_dating_lane', 'both')))
                when 'straight' then private.member_dating_community(owner.id) = 'straight'
                when 'lgbtq' then private.member_dating_community(owner.id) = 'lgbtq'
                when 'both' then private.member_dating_community(owner.id) in ('straight', 'lgbtq')
                else private.member_dating_community(owner.id) = private.member_dating_community(viewer.id)
              end
            else
              private.member_dating_community(owner.id) = private.member_dating_community(viewer.id)
          end
        )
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
      and private.can_view_story_from_owner(user_id)
      and can_interact_with_member(user_id)
      and are_users_mutual_matches(auth.uid(), user_id)
    )
  )
);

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
          and private.can_view_story_from_owner(s.user_id)
          and can_interact_with_member(s.user_id)
          and are_users_mutual_matches(auth.uid(), s.user_id)
        )
      )
  )
);


-- Shared viewer/owner predicate is also used by Story upload notifications.
-- Keep its checks aligned with the authenticated Story read predicate.
create or replace function private.can_view_story_between(p_viewer_id uuid, p_owner_id uuid)
returns boolean
language sql
stable
security definer
set search_path to ''
as $function$
  select
    p_viewer_id is not null
    and p_owner_id is not null
    and p_owner_id <> p_viewer_id
    and exists (
      select 1
      from public.profiles viewer
      join public.profiles owner on owner.id = p_owner_id
      join public.member_onboarding viewer_onboarding on viewer_onboarding.user_id = viewer.id
      join public.member_onboarding owner_onboarding on owner_onboarding.user_id = owner.id
      where viewer.id = p_viewer_id
        and public.is_match_profile_complete(viewer.id)
        and public.is_match_profile_complete(owner.id)
        and viewer.age >= 18
        and owner.age >= 18
        and private.match_preference_accepts_gender(viewer.interested_in, owner.gender_identity)
        and private.match_preference_accepts_gender(owner.interested_in, viewer.gender_identity)
        and private.member_meets_partner_preferences(viewer.id, owner.id)
        and private.member_meets_partner_preferences(owner.id, viewer.id)
        and private.member_dating_community(viewer.id) is not null
        and private.member_dating_community(owner.id) is not null
        and (
          case
            when lower(btrim(coalesce(viewer.gender_identity, ''))) in (
              'trans man', 'trans woman', 'transgender man', 'transgender woman',
              'transgender male', 'transgender female'
            )
              or lower(btrim(coalesce(viewer_onboarding.answers ->> 'sexual_orientation', '')))
                in ('bisexual', 'bi-sexual', 'bi sexual')
            then
              case lower(btrim(coalesce(viewer_onboarding.answers ->> 'discovery_dating_lane', 'both')))
                when 'straight' then private.member_dating_community(owner.id) = 'straight'
                when 'lgbtq' then private.member_dating_community(owner.id) = 'lgbtq'
                when 'both' then private.member_dating_community(owner.id) in ('straight', 'lgbtq')
                else private.member_dating_community(owner.id) = private.member_dating_community(viewer.id)
              end
            else
              private.member_dating_community(owner.id) = private.member_dating_community(viewer.id)
          end
        )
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

create or replace function private.can_view_story_from_owner(p_owner_id uuid)
returns boolean
language sql
stable
security definer
set search_path to ''
as $function$
  select auth.uid() is not null
    and private.can_view_story_between(auth.uid(), p_owner_id);
$function$;

-- Story media must follow exactly the same lane selection, including My Matches stories.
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
          and private.can_view_story_from_owner(s.user_id)
          and can_interact_with_member(s.user_id)
          and are_users_mutual_matches(auth.uid(), s.user_id)
        )
      )
  )
);

-- Notifications use the same preference-aware predicate instead of a hard-coded same-lane check.
create or replace function public.notify_connected_members_of_story()
returns trigger
language plpgsql
security definer
set search_path to ''
as $function$
declare
  v_name text;
begin
  select coalesce(nullif(btrim(p.display_name), ''), 'A member')
    into v_name
  from public.profiles p
  where p.id = new.user_id;

  if private.member_dating_community(new.user_id) is null then
    return new;
  end if;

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
    and (
      (new.audience = 'everyone'
        and private.can_view_story_between(candidate.user_id, new.user_id))
      or (
        new.audience = 'matches'
        and private.can_view_story_between(candidate.user_id, new.user_id)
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
