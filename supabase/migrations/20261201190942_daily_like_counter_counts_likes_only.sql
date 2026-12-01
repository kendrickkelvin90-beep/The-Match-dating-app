create or replace function public.get_my_daily_swipe_count()
returns integer
language sql
stable
security definer
set search_path = ''
as $function$
  select count(*)::integer
  from public.match_swipe_history h
  where h.user_id = auth.uid()
    and auth.uid() is not null
    and h.action = 'like'
    and h.created_at >= (
      date_trunc('day', now() at time zone 'Africa/Lagos')
      at time zone 'Africa/Lagos'
    );
$function$;
