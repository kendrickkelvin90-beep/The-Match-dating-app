-- Let transgender men, transgender women, and bisexual members view Stories
-- from the lane(s) selected in their private Discover preferences.
-- Other members keep the existing same-lane Story visibility.
-- The existing compatibility, profile-completion, block, moderation, and age
-- checks remain mandatory. Events and Story posting audiences are unchanged.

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
      cross join lateral (
        select
          lower(btrim(coalesce(
            viewer_onboarding.answers ->> 'gender_identity',
            viewer.gender_identity,
            ''
          ))) in (
            'trans man', 'transgender man', 'trans woman', 'transgender woman'
          )
          or lower(btrim(coalesce(
            viewer_onboarding.answers ->> 'sexual_orientation', ''
          ))) = 'bisexual' as is_trans_bi,
          case lower(btrim(coalesce(
            viewer_onboarding.answers ->> 'discovery_dating_lane', 'both'
          )))
            when 'straight' then array['straight']::text[]
            when 'lgbtq' then array['lgbtq']::text[]
            else array['straight', 'lgbtq']::text[]
          end as selected_lanes
      ) story_preferences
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
        and (
          (
            not story_preferences.is_trans_bi
            and private.member_dating_community(owner.id) =
                private.member_dating_community(viewer.id)
          )
          or
          (
            story_preferences.is_trans_bi
            and private.member_dating_community(owner.id) = any(story_preferences.selected_lanes)
            and (
              private.member_dating_community(owner.id) =
                private.member_dating_community(viewer.id)
              or private.member_can_discover_across_lanes(viewer.id, owner.id)
            )
          )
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
