-- Let members privately view and remove only the blocks they created.
begin;
drop policy if exists "Admins only can read member blocks" on public.member_blocks;
drop policy if exists "Members can view their own blocks" on public.member_blocks;
create policy "Members can view their own blocks"
on public.member_blocks for select to authenticated
using (blocker_id = (select auth.uid()));

create or replace function public.get_my_blocked_members()
returns table(blocked_id uuid, display_name text, created_at timestamptz, block_reason text)
language sql stable security definer set search_path = ''
as $function$
  select b.blocked_id, coalesce(p.display_name,'Member'), b.created_at, b.block_reason
  from public.member_blocks b
  left join public.profiles p on p.id=b.blocked_id
  where b.blocker_id=auth.uid()
  order by b.created_at desc;
$function$;
revoke all on function public.get_my_blocked_members() from public, anon;
grant execute on function public.get_my_blocked_members() to authenticated;
commit;