-- Evaluate sensitive profile-photo visibility inside a tightly scoped SECURITY DEFINER
-- helper so RLS does not require exposing private helper functions to API roles.
begin;

create or replace function public.can_view_profile_photo_records(p_owner_id uuid)
returns boolean
language sql
stable
security definer
set search_path = ''
as $function$
  select auth.uid() is not null
    and p_owner_id is not null
    and (
      p_owner_id = auth.uid()
      or public.is_match_admin()
      or (
        not exists (
          select 1 from public.member_blocks block_record
          where (block_record.blocker_id = auth.uid() and block_record.blocked_id = p_owner_id)
             or (block_record.blocker_id = p_owner_id and block_record.blocked_id = auth.uid())
        )
        and not exists (
          select 1 from public.member_moderation moderation
          where moderation.user_id in (auth.uid(), p_owner_id)
            and (
              moderation.status = 'banned'
              or (moderation.status = 'suspended' and moderation.expires_at > now())
            )
        )
        and (
          (
            private.member_dating_community(p_owner_id) =
              private.member_dating_community(auth.uid())
            and private.member_meets_partner_preferences(auth.uid(), p_owner_id)
            and private.member_meets_partner_preferences(p_owner_id, auth.uid())
            and private.match_preference_accepts_gender(
              (select viewer.interested_in from public.profiles viewer where viewer.id = auth.uid()),
              (select owner.gender_identity from public.profiles owner where owner.id = p_owner_id)
            )
            and private.match_preference_accepts_gender(
              (select owner.interested_in from public.profiles owner where owner.id = p_owner_id),
              (select viewer.gender_identity from public.profiles viewer where viewer.id = auth.uid())
            )
          )
          or exists (
            select 1 from public.likes like_record
            where (like_record.liker_id = auth.uid() and like_record.liked_id = p_owner_id)
               or (like_record.liker_id = p_owner_id and like_record.liked_id = auth.uid())
          )
          or exists (
            select 1 from public.messages message_record
            where (message_record.sender_id = auth.uid() and message_record.receiver_id = p_owner_id)
               or (message_record.sender_id = p_owner_id and message_record.receiver_id = auth.uid())
          )
          or exists (
            select 1
            from public.match_events event_record
            where event_record.organiser_id = p_owner_id
              and event_record.status = 'published'
              and event_record.community = private.member_dating_community(auth.uid())
          )
        )
      )
    );
$function$;

revoke all on function public.can_view_profile_photo_records(uuid) from public, anon;
grant execute on function public.can_view_profile_photo_records(uuid) to authenticated;

drop policy if exists members_view_eligible_profile_photo_records on public.profile_photos;
create policy members_view_eligible_profile_photo_records
on public.profile_photos
for select
to authenticated
using (public.can_view_profile_photo_records(user_id));

commit;