-- Prevent recipients from bypassing the View Once endpoint by
-- creating their own Storage signed URL while the media is still unopened.
-- The Edge Function uses the service role to sign the object, then the
-- receiver's authenticated atomic claim decides who receives that URL.
-- Senders retain their own preview access; ordinary chat media is unchanged.

drop policy if exists "Chat participants read chat media objects" on storage.objects;

create policy "Chat participants read chat media objects"
on storage.objects
for select
to authenticated
using (
  bucket_id = 'chat-media'
  and exists (
    select 1
    from public.chat_media cm
    where cm.storage_path = storage.objects.name
      and (auth.uid() = cm.sender_id or auth.uid() = cm.receiver_id)
      and public.can_chat_with_member(
        case
          when auth.uid() = cm.sender_id then cm.receiver_id
          else cm.sender_id
        end
      )
      and (
        private.is_match_premium(cm.sender_id)
        or public.are_users_mutual_matches(cm.sender_id, cm.receiver_id)
      )
      and (
        not cm.view_once
        or auth.uid() = cm.sender_id
      )
  )
);
