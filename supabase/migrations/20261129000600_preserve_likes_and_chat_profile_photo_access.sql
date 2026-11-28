-- Preserve photo access for incoming/outgoing likes and existing conversations,
-- including conversations that remain valid after a dating-lane change.
begin;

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
    and not exists (
      select 1 from public.member_blocks block_record
      where (block_record.blocker_id = auth.uid() and block_record.blocked_id = user_id)
         or (block_record.blocker_id = user_id and block_record.blocked_id = auth.uid())
    )
    and not exists (
      select 1 from public.member_moderation moderation
      where moderation.user_id in (auth.uid(), user_id)
        and (
          moderation.status = 'banned'
          or (moderation.status = 'suspended' and moderation.expires_at > now())
        )
    )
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
        select 1 from public.likes like_record
        where (like_record.liker_id = auth.uid() and like_record.liked_id = user_id)
           or (like_record.liker_id = user_id and like_record.liked_id = auth.uid())
      )
      or exists (
        select 1 from public.messages message_record
        where (message_record.sender_id = auth.uid() and message_record.receiver_id = user_id)
           or (message_record.sender_id = user_id and message_record.receiver_id = auth.uid())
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