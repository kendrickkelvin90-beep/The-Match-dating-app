-- Keep Events available in the member's own private dating lane only.
-- The Discover card label remains neutral ("Discover Events").
begin;

drop policy if exists "All members can view published events" on public.match_events;
drop policy if exists "Members can view published events in their own orientation lane" on public.match_events;
drop policy if exists "Members can view published events in their own community" on public.match_events;
drop policy if exists "Members can view published events" on public.match_events;
create policy "Members can view published events in their own community"
on public.match_events
for select to authenticated
using (
  (
    status = 'published'
    and ends_at >= pg_catalog.now()
    and community = public.current_member_dating_community()
  )
  or organiser_id = (select auth.uid())
  or is_match_admin()
);

drop policy if exists "Members view published event poster assets" on public.match_event_poster_assets;
drop policy if exists "Members view permitted event poster assets" on public.match_event_poster_assets;
create policy "Members view permitted event poster assets"
on public.match_event_poster_assets
for select to authenticated
using (
  organiser_id = (select auth.uid())
  or is_match_admin()
  or exists (
    select 1
    from public.match_events event
    where event.id = match_event_poster_assets.event_id
      and event.status = 'published'
      and event.ends_at >= pg_catalog.now()
      and event.community = public.current_member_dating_community()
  )
);

drop policy if exists "Members view published event ticket options" on public.match_event_ticket_types;
drop policy if exists "Members and organisers can view permitted ticket options" on public.match_event_ticket_types;
create policy "Members and organisers can view permitted ticket options"
on public.match_event_ticket_types
for select to authenticated
using (
  (
    is_active
    and exists (
      select 1
      from public.match_events event
      where event.id = match_event_ticket_types.event_id
        and event.status = 'published'
        and event.ends_at >= pg_catalog.now()
        and event.community = public.current_member_dating_community()
    )
  )
  or exists (
    select 1 from public.match_events event
    where event.id = match_event_ticket_types.event_id
      and event.organiser_id = (select auth.uid())
      and event.status = 'pending_review'
  )
  or is_match_admin()
);

drop policy if exists "Members can respond privately to published events" on public.match_event_responses;
drop policy if exists "Members can respond privately to published events in their lane" on public.match_event_responses;
create policy "Members can respond privately to published events in their lane"
on public.match_event_responses
for insert to authenticated
with check (
  member_id = (select auth.uid())
  and exists (
    select 1
    from public.match_events event
    where event.id = match_event_responses.event_id
      and event.status = 'published'
      and event.ends_at >= pg_catalog.now()
      and event.community = public.current_member_dating_community()
  )
);

drop policy if exists "Members can update only their own event response" on public.match_event_responses;
drop policy if exists "Members can update only their own event response in their lane" on public.match_event_responses;
create policy "Members can update only their own event response in their lane"
on public.match_event_responses
for update to authenticated
using (member_id = (select auth.uid()))
with check (
  member_id = (select auth.uid())
  and exists (
    select 1
    from public.match_events event
    where event.id = match_event_responses.event_id
      and event.status = 'published'
      and event.ends_at >= pg_catalog.now()
      and event.community = public.current_member_dating_community()
  )
);

drop policy if exists "Members can report published events" on public.match_event_reports;
drop policy if exists "Members can report published events in their lane" on public.match_event_reports;
create policy "Members can report published events in their lane"
on public.match_event_reports
for insert to authenticated
with check (
  reporter_id = (select auth.uid())
  and status = 'open'
  and exists (
    select 1
    from public.match_events event
    where event.id = match_event_reports.event_id
      and event.status = 'published'
      and event.ends_at >= pg_catalog.now()
      and event.community = public.current_member_dating_community()
  )
);

commit;
