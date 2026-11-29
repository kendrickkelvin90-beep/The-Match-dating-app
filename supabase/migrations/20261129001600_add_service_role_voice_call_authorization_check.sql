-- One service-role-only check keeps call authorization consistent and avoids
-- issuing multiple table queries on every one-second call-status poll.
create or replace function public.can_voice_call_members(
  p_user_id uuid,
  p_other_id uuid
)
returns boolean
language sql
stable
security definer
set search_path = ''
as $function$
  select
    p_user_id is not null
    and p_other_id is not null
    and p_user_id <> p_other_id
    and exists (
      select 1 from public.likes forward_like
      where forward_like.liker_id = p_user_id
        and forward_like.liked_id = p_other_id
    )
    and exists (
      select 1 from public.likes reverse_like
      where reverse_like.liker_id = p_other_id
        and reverse_like.liked_id = p_user_id
    )
    and not exists (
      select 1 from public.member_blocks block_record
      where (block_record.blocker_id = p_user_id and block_record.blocked_id = p_other_id)
         or (block_record.blocker_id = p_other_id and block_record.blocked_id = p_user_id)
    )
    and not exists (
      select 1 from public.member_moderation moderation
      where moderation.user_id in (p_user_id, p_other_id)
        and (
          moderation.status = 'banned'
          or (moderation.status = 'suspended' and moderation.expires_at > now())
        )
    );
$function$;

revoke all on function public.can_voice_call_members(uuid,uuid) from public, anon, authenticated;
grant execute on function public.can_voice_call_members(uuid,uuid) to service_role;