begin;
drop function if exists public.get_my_blocked_members();
drop policy if exists "Members can view their own blocks" on public.member_blocks;
create policy "Admins only can read member blocks"
on public.member_blocks as restrictive for select to authenticated
using ((select public.is_match_admin()));
commit;