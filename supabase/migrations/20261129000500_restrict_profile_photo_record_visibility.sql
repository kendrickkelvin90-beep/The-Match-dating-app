-- Profile-photo object keys must not be enumerable by every signed-in member.
-- Preserve own-photo management, eligible dating discovery, existing chats/matches,
-- and published event-organiser photos in the viewer's event community.
begin;

drop policy if exists "Members can view profile photo records" on public.profile_photos;
drop policy if exists members_view_eligible_profile_photo_records on public.profile_photos;

create policy members_view_eligible_profile_photo_records
on public.profile_photos
for select
to authenticated
using (
  user_id = auth.uid()
  or public.is_match_admin()
  or (
    auth.uid() is not null
    and public.can_interact_with_member(user_id) is true
    and (
      (
        private.member_dating_community(user_id) =
          private.member_dating_community(auth.uid())
        and private.member_meets_partner_preferences(auth.uid(), user_id)
        and private.member_meets_partner_preferences(user_id, auth.uid())
        and private.match_preference_accepts_gender(
          (select viewer.interested_in from public.profiles viewer where viewer.id = auth.uid()),
          (select owner.gender_identity from public.profiles owner where owner.id = user_id)
        )
        and private.match_preference_accepts_gender(
          (select owner.interested_in from public.profiles owner where owner.id = user_id),
          (select viewer.gender_identity from public.profiles viewer where viewer.id = auth.uid())
        )
      )
      or exists (
        select 1
        from public.match_events event_record
        where event_record.organiser_id = user_id
          and event_record.status = 'published'
          and event_record.community = private.member_dating_community(auth.uid())
      )
    )
  )
);

commit;