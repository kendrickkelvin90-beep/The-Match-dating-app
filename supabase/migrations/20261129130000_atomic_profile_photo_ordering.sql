-- Atomic, owner-scoped profile photo operations.
-- All position changes are serialized per member and committed as one transaction.
begin;
create or replace function public.add_my_profile_photo(p_storage_path text)
returns uuid language plpgsql security definer set search_path = ''
as $function$
declare v_user_id uuid := auth.uid(); v_photo_id uuid; v_count integer;
begin
  if v_user_id is null then raise exception 'Authentication required' using errcode = '28000'; end if;
  if p_storage_path is null
     or length(btrim(p_storage_path)) = 0
     or length(p_storage_path) > 505
     or p_storage_path not like ('b2://users/' || v_user_id::text || '/%')
     or position('..' in p_storage_path) > 0
     or position(pg_catalog.chr(92) in p_storage_path) > 0 then
    raise exception 'Invalid photo storage path' using errcode = '22023';
  end if;
  perform pg_catalog.pg_advisory_xact_lock(pg_catalog.hashtextextended(v_user_id::text, 0));
  perform 1 from public.profile_photos where user_id = v_user_id for update;
  select count(*) into v_count from public.profile_photos where user_id = v_user_id;
  if v_count >= 7 then raise exception 'A maximum of seven profile photos is allowed' using errcode = '22023'; end if;
  with ordered as (
    select id, (row_number() over (order by position, id) - 1)::integer as new_position
    from public.profile_photos where user_id = v_user_id
  )
  update public.profile_photos photo set position = ordered.new_position
  from ordered where photo.id = ordered.id and photo.position is distinct from ordered.new_position;
  insert into public.profile_photos(user_id, storage_path, position)
  values (v_user_id, p_storage_path, v_count) returning id into v_photo_id;
  return v_photo_id;
end;
$function$;

create or replace function public.set_my_main_profile_photo(p_photo_id uuid)
returns boolean language plpgsql security definer set search_path = ''
as $function$
declare v_user_id uuid := auth.uid(); v_count integer;
begin
  if v_user_id is null then raise exception 'Authentication required' using errcode = '28000'; end if;
  if p_photo_id is null then raise exception 'Photo ID is required' using errcode = '22023'; end if;
  perform pg_catalog.pg_advisory_xact_lock(pg_catalog.hashtextextended(v_user_id::text, 0));
  perform 1 from public.profile_photos where user_id = v_user_id for update;
  select count(*) into v_count from public.profile_photos where user_id = v_user_id;
  if v_count < 1 or v_count > 7 then raise exception 'Profile photo count is invalid' using errcode = '22023'; end if;
  if not exists (select 1 from public.profile_photos where id = p_photo_id and user_id = v_user_id) then
    raise exception 'Photo not found for this member' using errcode = '42501';
  end if;
  with ordered as (
    select id, (row_number() over (
      order by case when id = p_photo_id then 0 else 1 end, position, id
    ) - 1)::integer as new_position
    from public.profile_photos where user_id = v_user_id
  )
  update public.profile_photos photo set position = ordered.new_position
  from ordered where photo.id = ordered.id and photo.position is distinct from ordered.new_position;
  return true;
end;
$function$;

create or replace function public.delete_my_profile_photo(p_photo_id uuid)
returns text language plpgsql security definer set search_path = ''
as $function$
declare v_user_id uuid := auth.uid(); v_count integer; v_storage_path text;
begin
  if v_user_id is null then raise exception 'Authentication required' using errcode = '28000'; end if;
  if p_photo_id is null then raise exception 'Photo ID is required' using errcode = '22023'; end if;
  perform pg_catalog.pg_advisory_xact_lock(pg_catalog.hashtextextended(v_user_id::text, 0));
  perform 1 from public.profile_photos where user_id = v_user_id for update;
  select count(*) into v_count from public.profile_photos where user_id = v_user_id;
  if v_count <= 2 then raise exception 'At least two profile photos must be kept' using errcode = '22023'; end if;
  delete from public.profile_photos where id = p_photo_id and user_id = v_user_id
  returning storage_path into v_storage_path;
  if v_storage_path is null then raise exception 'Photo not found for this member' using errcode = '42501'; end if;
  with ordered as (
    select id, (row_number() over (order by position, id) - 1)::integer as new_position
    from public.profile_photos where user_id = v_user_id
  )
  update public.profile_photos photo set position = ordered.new_position
  from ordered where photo.id = ordered.id and photo.position is distinct from ordered.new_position;
  return v_storage_path;
end;
$function$;

revoke all on function public.add_my_profile_photo(text) from public, anon;
revoke all on function public.set_my_main_profile_photo(uuid) from public, anon;
revoke all on function public.delete_my_profile_photo(uuid) from public, anon;
grant execute on function public.add_my_profile_photo(text) to authenticated;
grant execute on function public.set_my_main_profile_photo(uuid) to authenticated;
grant execute on function public.delete_my_profile_photo(uuid) to authenticated;
commit;
