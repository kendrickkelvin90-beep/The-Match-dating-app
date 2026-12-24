-- Story replies are distinct from ordinary chat messages so RLS can
-- enforce Premium-only Story replies, including to unmatched members.
alter table public.messages
  add column if not exists story_id uuid null
  references public.stories(id) on delete set null;

create index if not exists messages_story_id_idx
  on public.messages (story_id)
  where story_id is not null;

drop policy if exists "Premium members or mutual matches can send unless blocked"
  on public.messages;

create policy "Premium members or mutual matches can send unless blocked"
  on public.messages
  for insert
  to authenticated
  with check (
    auth.uid() = sender_id
    and can_chat_with_member(receiver_id)
    and (
      (
        story_id is not null
        and exists (
          select 1
          from public.stories s
          where s.id = messages.story_id
            and s.user_id = messages.receiver_id
            and s.user_id <> auth.uid()
            and s.expires_at > now()
        )
        and (
          exists (
            select 1
            from public.premium_memberships pm
            where pm.user_id = auth.uid()
              and pm.premium_until is not null
              and pm.premium_until > now()
          )
          or exists (
            select 1
            from public.match_plus_memberships mpm
            where mpm.user_id = auth.uid()
              and mpm.tier in ('quarterly', 'annual')
              and mpm.expires_at > now()
          )
        )
      )
      or (
        story_id is null
        and (
          private.is_match_premium(auth.uid())
          or are_users_mutual_matches(sender_id, receiver_id)
        )
      )
    )
  );

-- Keep the separate Boost-ticket path from bypassing Story-reply entitlement.
drop policy if exists "messages_boost_initiated_conversation_insert"
  on public.messages;

create policy "messages_boost_initiated_conversation_insert"
  on public.messages
  for insert
  to authenticated
  with check (
    story_id is null
    and sender_id = (select auth.uid())
    and can_chat_with_member(receiver_id)
    and exists (
      select 1
      from public.profile_boost_message_tickets t
      where t.used_at is not null
        and (
          (t.user_id = messages.sender_id and t.recipient_id = messages.receiver_id)
          or
          (t.user_id = messages.receiver_id and t.recipient_id = messages.sender_id)
        )
    )
  );
