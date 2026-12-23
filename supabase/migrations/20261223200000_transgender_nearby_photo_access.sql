-- Keep premium Nearby and profile-photo access consistent with the
-- mutually compatible cross-lane profiles exposed to transgender viewers.
do $migration$
declare
  old_definition text;
  new_definition text;
begin
  select pg_catalog.pg_get_functiondef(
    'public.premium_nearby_profiles_secure(double precision)'::regprocedure
  ) into old_definition;
  new_definition := pg_catalog.replace(
    old_definition,
    'private.member_dating_community(p.id)=private.member_dating_community(auth.uid())',
    '(private.member_dating_community(p.id) = private.member_dating_community(auth.uid()) or private.member_can_discover_across_lanes(auth.uid(), p.id))'
  );
  if new_definition = old_definition then
    raise exception 'Expected premium Nearby lane check was not found';
  end if;
  execute new_definition;

  select pg_catalog.pg_get_functiondef(
    'public.can_view_profile_photo_records(uuid)'::regprocedure
  ) into old_definition;
  new_definition := pg_catalog.regexp_replace(
    old_definition,
    'private[.]member_dating_community[(]p_owner_id[)]\s*=\s*private[.]member_dating_community[(]auth[.]uid[(][)][)]',
    '(private.member_dating_community(p_owner_id) = private.member_dating_community(auth.uid()) or private.member_can_discover_across_lanes(auth.uid(), p_owner_id))',
    'g'
  );
  if new_definition = old_definition then
    raise exception 'Expected profile-photo lane check was not found';
  end if;
  execute new_definition;
end;
$migration$;
