-- Preference modes: keep every existing non-empty preference filtering as before,
-- while new preference rows default to informational-only Preference mode.
begin;

alter table public.member_dating_details
  add column if not exists partner_preference_modes jsonb not null default '{}'::jsonb;

alter table public.member_dating_details
  drop constraint if exists member_dating_details_partner_preference_modes_object_check;
alter table public.member_dating_details
  add constraint member_dating_details_partner_preference_modes_object_check
  check (pg_catalog.jsonb_typeof(partner_preference_modes) = 'object');

-- Preserve the old behaviour for members who already had an actual selected value.
update public.member_dating_details
set partner_preference_modes = coalesce(partner_preference_modes, '{}'::jsonb) ||
  (select coalesce(pg_catalog.jsonb_object_agg(pref.key, 'dealbreaker'::text), '{}'::jsonb)
   from pg_catalog.jsonb_each_text(coalesce(partner_preferences, '{}'::jsonb)) pref
   where pref.value <> 'any')
where partner_preference_modes = '{}'::jsonb;

create or replace function private.validate_partner_preference_modes()
returns trigger
language plpgsql
set search_path = ''
as $function$
declare
  preference record;
begin
  if pg_catalog.jsonb_typeof(coalesce(new.partner_preference_modes, '{}'::jsonb)) <> 'object' then
    raise exception 'Partner preference modes must be an object' using errcode = '22023';
  end if;
  for preference in
    select key, value from pg_catalog.jsonb_each_text(coalesce(new.partner_preference_modes, '{}'::jsonb))
  loop
    if preference.key not in ('smoking','drinking','activity_level','pets','children','relationship_intention')
       or preference.value not in ('preference','dealbreaker') then
      raise exception 'Unsupported partner preference mode' using errcode = '22023';
    end if;
  end loop;
  new.partner_preference_modes := coalesce(new.partner_preference_modes, '{}'::jsonb);
  return new;
end;
$function$;

drop trigger if exists validate_partner_preference_modes on public.member_dating_details;
create trigger validate_partner_preference_modes
  before insert or update of partner_preference_modes on public.member_dating_details
  for each row execute function private.validate_partner_preference_modes();
revoke all on function private.validate_partner_preference_modes() from public, anon, authenticated;

create or replace function private.member_meets_partner_preferences(
  p_viewer_id uuid,
  p_candidate_id uuid
)
returns boolean
language sql
stable
security definer
set search_path = ''
as $function$
  select coalesce((
    select
      (coalesce(viewer.partner_preference_modes ->> 'smoking',
          case when coalesce(viewer.partner_preferences ->> 'smoking','any') <> 'any' then 'dealbreaker' else 'preference' end) <> 'dealbreaker'
        or coalesce(viewer.partner_preferences ->> 'smoking','any') = 'any'
        or viewer.partner_preferences ->> 'smoking' = candidate.smoking)
      and (coalesce(viewer.partner_preference_modes ->> 'drinking',
          case when coalesce(viewer.partner_preferences ->> 'drinking','any') <> 'any' then 'dealbreaker' else 'preference' end) <> 'dealbreaker'
        or coalesce(viewer.partner_preferences ->> 'drinking','any') = 'any'
        or viewer.partner_preferences ->> 'drinking' = candidate.drinking)
      and (coalesce(viewer.partner_preference_modes ->> 'activity_level',
          case when coalesce(viewer.partner_preferences ->> 'activity_level','any') <> 'any' then 'dealbreaker' else 'preference' end) <> 'dealbreaker'
        or coalesce(viewer.partner_preferences ->> 'activity_level','any') = 'any'
        or viewer.partner_preferences ->> 'activity_level' = candidate.activity_level)
      and (coalesce(viewer.partner_preference_modes ->> 'pets',
          case when coalesce(viewer.partner_preferences ->> 'pets','any') <> 'any' then 'dealbreaker' else 'preference' end) <> 'dealbreaker'
        or coalesce(viewer.partner_preferences ->> 'pets','any') = 'any'
        or viewer.partner_preferences ->> 'pets' = candidate.pets)
      and (coalesce(viewer.partner_preference_modes ->> 'children',
          case when coalesce(viewer.partner_preferences ->> 'children','any') <> 'any' then 'dealbreaker' else 'preference' end) <> 'dealbreaker'
        or coalesce(viewer.partner_preferences ->> 'children','any') = 'any'
        or viewer.partner_preferences ->> 'children' = candidate.children)
      and (coalesce(viewer.partner_preference_modes ->> 'relationship_intention',
          case when coalesce(viewer.partner_preferences ->> 'relationship_intention','any') <> 'any' then 'dealbreaker' else 'preference' end) <> 'dealbreaker'
        or coalesce(viewer.partner_preferences ->> 'relationship_intention','any') = 'any'
        or viewer.partner_preferences ->> 'relationship_intention' = candidate.relationship_intention)
    from public.member_dating_details viewer
    cross join public.member_dating_details candidate
    where viewer.user_id = p_viewer_id and candidate.user_id = p_candidate_id
  ), true);
$function$;

revoke all on function private.member_meets_partner_preferences(uuid, uuid) from public, anon, authenticated;

comment on column public.member_dating_details.partner_preference_modes is
  'Owner-private Preference or Deal-breaker mode for each partner criterion. Only Deal-breakers filter Discover; existing selected criteria are migrated as Deal-breakers.';
commit;
