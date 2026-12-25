-- Hide blocked pairs from Likes and profile reads; count and return only eligible likes.
begin;
create or replace function public.get_my_incoming_like_count()
returns integer language sql stable security definer set search_path = ''
as $function$
  select count(*)::integer
  from public.likes l
  where l.liked_id = auth.uid()
    and auth.uid() is not null
    and not exists (
      select 1 from public.member_blocks b
      where (b.blocker_id = auth.uid() and b.blocked_id = l.liker_id)
         or (b.blocker_id = l.liker_id and b.blocked_id = auth.uid())
    );
$function$;

create or replace function public.get_my_visible_likes(p_direction text)
returns table(member_id uuid, created_at timestamptz)
language sql stable security definer set search_path = ''
as $function$
  select case when p_direction = 'incoming' then l.liker_id else l.liked_id end,
         l.created_at
  from public.likes l
  where auth.uid() is not null
    and p_direction in ('incoming','outgoing')
    and ((p_direction = 'incoming' and l.liked_id = auth.uid())
      or (p_direction = 'outgoing' and l.liker_id = auth.uid()))
    and not exists (
      select 1 from public.member_blocks b
      where (b.blocker_id = auth.uid() and b.blocked_id = case when p_direction = 'incoming' then l.liker_id else l.liked_id end)
         or (b.blocker_id = case when p_direction = 'incoming' then l.liker_id else l.liked_id end and b.blocked_id = auth.uid())
    )
  order by l.created_at desc;
$function$;
revoke all on function public.get_my_visible_likes(text) from public, anon;
grant execute on function public.get_my_visible_likes(text) to authenticated;
drop policy if exists "Members cannot read profiles across a block" on public.profiles;
create policy "Members cannot read profiles across a block"
on public.profiles as restrictive for select to authenticated
using (
  id = (select auth.uid())
  or (select public.is_match_admin())
  or not exists (
    select 1 from public.member_blocks b
    where (b.blocker_id = (select auth.uid()) and b.blocked_id = profiles.id)
       or (b.blocker_id = profiles.id and b.blocked_id = (select auth.uid()))
  )
);
commit;