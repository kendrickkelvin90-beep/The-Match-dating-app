begin;
drop policy if exists "Members cannot read profiles across a block" on public.profiles;
create or replace function public.get_my_incoming_like_count()
returns integer language sql stable security definer set search_path = ''
as $function$
  select count(*)::integer
  from public.likes l
  where l.liked_id = auth.uid()
    and auth.uid() is not null;
$function$;
drop function if exists public.get_my_visible_likes(text);
commit;