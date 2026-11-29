begin;

-- Keep premium status checks internal to RLS policies and trusted database routines.
-- A caller may check their own status, or a conversation participant may check
-- the sender's status only for an existing conversation-media row involving them.
create or replace function private.is_match_premium(p_user_id uuid)
returns boolean
language sql
stable
security definer
set search_path = ''
as $function$
  select
    auth.uid() is not null
    and p_user_id is not null
    and (
      p_user_id = auth.uid()
      or exists (
        select 1
        from public.chat_media cm
        where (cm.sender_id = p_user_id and cm.receiver_id = auth.uid())
           or (cm.receiver_id = p_user_id and cm.sender_id = auth.uid())
      )
    )
    and exists (
      select 1
      from public.premium_memberships pm
      where pm.user_id = p_user_id
        and pm.premium_until is not null
        and pm.premium_until > pg_catalog.now()
    );
$function$;

revoke all on function private.is_match_premium(uuid) from public, anon;
grant execute on function private.is_match_premium(uuid) to authenticated, service_role;

-- This parameterized public RPC allowed any signed-in member to probe another
-- member's Premium status. Its only internal database caller is SECURITY DEFINER.
revoke all on function public.is_match_premium(uuid) from public, anon, authenticated;
grant execute on function public.is_match_premium(uuid) to service_role;

drop policy if exists "Chat participants read chat media" on public.chat_media;
create policy "Chat participants read chat media"
on public.chat_media
for select
to authenticated
using (
  (auth.uid() = sender_id or auth.uid() = receiver_id)
  and public.can_chat_with_member(
    case when auth.uid() = sender_id then receiver_id else sender_id end
  )
  and (
    private.is_match_premium(sender_id)
    or public.are_users_mutual_matches(sender_id, receiver_id)
  )
  and ((not view_once) or opened_at is null or auth.uid() = sender_id)
);

drop policy if exists "Members send chat media to permitted conversations" on public.chat_media;
create policy "Members send chat media to permitted conversations"
on public.chat_media
for insert
to authenticated
with check (
  auth.uid() = sender_id
  and public.can_chat_with_member(receiver_id)
  and (
    private.is_match_premium(sender_id)
    or public.are_users_mutual_matches(sender_id, receiver_id)
  )
);

drop policy if exists "Premium Lite or higher coin tiers can view received likes" on public.likes;
create policy "Premium Lite or higher coin tiers can view received likes"
on public.likes
for select
to authenticated
using (
  auth.uid() = liked_id
  and (
    private.is_match_premium(auth.uid())
    or exists (
      select 1
      from public.lite_memberships lm
      where lm.user_id = auth.uid()
        and lm.lite_until > pg_catalog.now()
    )
    or public.match_plus_active_tier() = any(array['quarterly'::text, 'annual'::text])
  )
);

drop policy if exists "Premium members or mutual matches can send unless blocked" on public.messages;
create policy "Premium members or mutual matches can send unless blocked"
on public.messages
for insert
to authenticated
with check (
  auth.uid() = sender_id
  and public.can_chat_with_member(receiver_id)
  and (
    private.is_match_premium(auth.uid())
    or public.are_users_mutual_matches(sender_id, receiver_id)
  )
);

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
    where cm.storage_path = name
      and (auth.uid() = cm.sender_id or auth.uid() = cm.receiver_id)
      and public.can_chat_with_member(
        case when auth.uid() = cm.sender_id then cm.receiver_id else cm.sender_id end
      )
      and (
        private.is_match_premium(cm.sender_id)
        or public.are_users_mutual_matches(cm.sender_id, cm.receiver_id)
      )
      and ((not cm.view_once) or cm.opened_at is null or auth.uid() = cm.sender_id)
  )
);

commit;
