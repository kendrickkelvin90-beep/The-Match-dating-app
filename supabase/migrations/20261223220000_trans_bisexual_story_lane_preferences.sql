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
