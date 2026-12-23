-- Discovery filters Phase 2: private preferences and reviewed Nigerian city/state aliases.
-- This migration is preview-only until explicitly applied by the owner.

create schema if not exists private;

create table if not exists private.discover_preferences (
  user_id uuid primary key references auth.users(id) on delete cascade,
  preferences jsonb not null default '{}'::jsonb,
  show_online boolean not null default true,
  updated_at timestamptz not null default pg_catalog.now(),
  constraint discover_preferences_object check (pg_catalog.jsonb_typeof(preferences) = 'object')
);
alter table private.discover_preferences enable row level security;
drop policy if exists discover_preferences_owner_select on private.discover_preferences;
create policy discover_preferences_owner_select on private.discover_preferences
  for select to authenticated using (user_id = auth.uid());
drop policy if exists discover_preferences_owner_insert on private.discover_preferences;
create policy discover_preferences_owner_insert on private.discover_preferences
  for insert to authenticated with check (user_id = auth.uid());
drop policy if exists discover_preferences_owner_update on private.discover_preferences;
create policy discover_preferences_owner_update on private.discover_preferences
  for update to authenticated using (user_id = auth.uid()) with check (user_id = auth.uid());
revoke all on private.discover_preferences from anon, public;
grant select, insert, update on private.discover_preferences to authenticated;

create table if not exists private.nigeria_city_state_aliases (
  normalized_alias text primary key,
  display_alias text not null,
  state_name text not null,
  created_at timestamptz not null default pg_catalog.now(),
  updated_at timestamptz not null default pg_catalog.now()
);
alter table private.nigeria_city_state_aliases enable row level security;
revoke all on private.nigeria_city_state_aliases from anon, authenticated, public;

create or replace function private.normalize_discover_location(p_value text)
returns text
language sql immutable
set search_path = ''
as $$
  select pg_catalog.btrim(
    pg_catalog.regexp_replace(
      pg_catalog.regexp_replace(pg_catalog.lower(coalesce(p_value, '')), '[^a-z0-9]+', ' ', 'g'),
      '\\s+', ' ', 'g'
    )
  );
$$;

insert into private.nigeria_city_state_aliases(normalized_alias, display_alias, state_name)
select private.normalize_discover_location(v.alias), v.alias, v.state_name
from (values
  ("Lagos", "Lagos"),
  ("Ikeja", "Lagos"),
  ("Lekki", "Lagos"),
  ("Victoria Island", "Lagos"),
  ("Ikoyi", "Lagos"),
  ("Surulere", "Lagos"),
  ("Yaba", "Lagos"),
  ("Agege", "Lagos"),
  ("Alimosho", "Lagos"),
  ("Ikorodu", "Lagos"),
  ("Epe", "Lagos"),
  ("Badagry", "Lagos"),
  ("Festac", "Lagos"),
  ("Amuwo-Odofin", "Lagos"),
  ("Apapa", "Lagos"),
  ("Mushin", "Lagos"),
  ("Oshodi", "Lagos"),
  ("Isolo", "Lagos"),
  ("Ojodu", "Lagos"),
  ("Ogba", "Lagos"),
  ("Gbagada", "Lagos"),
  ("Ajah", "Lagos"),
  ("Sangotedo", "Lagos"),
  ("Ibeju-Lekki", "Lagos"),
  ("Egbeda", "Lagos"),
  ("Ikotun", "Lagos"),
  ("Ojo", "Lagos"),
  ("Bariga", "Lagos"),
  ("Ilupeju", "Lagos"),
  ("Ketu", "Lagos"),
  ("Magodo", "Lagos"),
  ("Ifako-Ijaiye", "Lagos"),
  ("Ikota", "Lagos"),
  ("Chevron", "Lagos"),
  ("Oniru", "Lagos"),
  ("Lekki Phase 1", "Lagos"),
  ("Ikate", "Lagos"),
  ("Jakande", "Lagos"),
  ("Ojota", "Lagos"),
  ("Ejigbo", "Lagos"),
  ("Isheri", "Lagos"),
  ("Berger", "Lagos"),
  ("Abeokuta", "Ogun"),
  ("Sagamu", "Ogun"),
  ("Ijebu-Ode", "Ogun"),
  ("Ota", "Ogun"),
  ("Sango-Ota", "Ogun"),
  ("Sango", "Ogun"),
  ("Ifo", "Ogun"),
  ("Mowe", "Ogun"),
  ("Ibafo", "Ogun"),
  ("Ikenne", "Ogun"),
  ("Ewekoro", "Ogun"),
  ("Agbara", "Ogun"),
  ("Ado-Odo", "Ogun"),
  ("Ilaro", "Ogun"),
  ("Idiroko", "Ogun"),
  ("Imeko", "Ogun"),
  ("Ayetoro", "Ogun"),
  ("Owode", "Ogun"),
  ("Odogbolu", "Ogun"),
  ("Ibadan", "Oyo"),
  ("Ogbomoso", "Oyo"),
  ("Oyo", "Oyo"),
  ("Iseyin", "Oyo"),
  ("Saki", "Oyo"),
  ("Eruwa", "Oyo"),
  ("Igbo-Ora", "Oyo"),
  ("Kisi", "Oyo"),
  ("Kishi", "Oyo"),
  ("Lanlate", "Oyo"),
  ("Moniya", "Oyo"),
  ("Akinyele", "Oyo"),
  ("Apata", "Oyo"),
  ("Ojoo", "Oyo"),
  ("Bodija", "Oyo"),
  ("Dugbe", "Oyo"),
  ("Oluyole", "Oyo"),
  ("Abuja", "Abuja FCT"),
  ("Garki", "Abuja FCT"),
  ("Wuse", "Abuja FCT"),
  ("Maitama", "Abuja FCT"),
  ("Asokoro", "Abuja FCT"),
  ("Gwarinpa", "Abuja FCT"),
  ("Kubwa", "Abuja FCT"),
  ("Nyanya", "Abuja FCT"),
  ("Lugbe", "Abuja FCT"),
  ("Jabi", "Abuja FCT"),
  ("Utako", "Abuja FCT"),
  ("Kuje", "Abuja FCT"),
  ("Bwari", "Abuja FCT"),
  ("Gwagwalada", "Abuja FCT"),
  ("Kwali", "Abuja FCT"),
  ("Abaji", "Abuja FCT"),
  ("Karmo", "Abuja FCT"),
  ("Mpape", "Abuja FCT"),
  ("Dawaki", "Abuja FCT"),
  ("Apo", "Abuja FCT"),
  ("Lokogoma", "Abuja FCT"),
  ("Galadimawa", "Abuja FCT"),
  ("Durumi", "Abuja FCT"),
  ("Life Camp", "Abuja FCT"),
  ("Jahi", "Abuja FCT"),
  ("Wuye", "Abuja FCT"),
  ("Guzape", "Abuja FCT"),
  ("FCT", "Abuja FCT"),
  ("Abuja FCT", "Abuja FCT"),
  ("Port Harcourt", "Rivers"),
  ("PH", "Rivers"),
  ("Obio-Akpor", "Rivers"),
  ("Eleme", "Rivers"),
  ("Oyigbo", "Rivers"),
  ("Bonny", "Rivers"),
  ("Omoku", "Rivers"),
  ("Ahoada", "Rivers"),
  ("Okrika", "Rivers"),
  ("Degema", "Rivers"),
  ("Ikwerre", "Rivers"),
  ("Etche", "Rivers"),
  ("Emohua", "Rivers"),
  ("Bori", "Rivers"),
  ("Tai", "Rivers"),
  ("Rumuokoro", "Rivers"),
  ("Rumuola", "Rivers"),
  ("Trans-Amadi", "Rivers"),
  ("Asaba", "Delta"),
  ("Warri", "Delta"),
  ("Effurun", "Delta"),
  ("Sapele", "Delta"),
  ("Ughelli", "Delta"),
  ("Agbor", "Delta"),
  ("Oleh", "Delta"),
  ("Ozoro", "Delta"),
  ("Kwale", "Delta"),
  ("Oghara", "Delta"),
  ("Koko", "Delta"),
  ("Abraka", "Delta"),
  ("Udu", "Delta"),
  ("Okpanam", "Delta"),
  ("Ibusa", "Delta"),
  ("Issele-Uku", "Delta"),
  ("Bomadi", "Delta"),
  ("Patani", "Delta"),
  ("Enugu", "Enugu"),
  ("Nsukka", "Enugu"),
  ("Udi", "Enugu"),
  ("Oji River", "Enugu"),
  ("Agbani", "Enugu"),
  ("Awgu", "Enugu"),
  ("Ezeagu", "Enugu"),
  ("Udenu", "Enugu"),
  ("Igbo-Etiti", "Enugu"),
  ("Nike", "Enugu"),
  ("Emene", "Enugu"),
  ("Abakpa", "Enugu"),
  ("Independence Layout", "Enugu"),
  ("New Haven", "Enugu"),
  ("Awka", "Anambra"),
  ("Onitsha", "Anambra"),
  ("Nnewi", "Anambra"),
  ("Ekwulobia", "Anambra"),
  ("Ihiala", "Anambra"),
  ("Ogidi", "Anambra"),
  ("Nkpor", "Anambra"),
  ("Obosi", "Anambra"),
  ("Umunze", "Anambra"),
  ("Otuocha", "Anambra"),
  ("Atani", "Anambra"),
  ("Ozubulu", "Anambra"),
  ("Agulu", "Anambra"),
  ("Nnobi", "Anambra"),
  ("Oraifite", "Anambra"),
  ("Kano", "Kano"),
  ("Wudil", "Kano"),
  ("Bichi", "Kano"),
  ("Gwarzo", "Kano"),
  ("Rano", "Kano"),
  ("Karaye", "Kano"),
  ("Kura", "Kano"),
  ("Dawakin Kudu", "Kano"),
  ("Dawakin Tofa", "Kano"),
  ("Gezawa", "Kano"),
  ("Minjibir", "Kano"),
  ("Madobi", "Kano"),
  ("Tudun Wada", "Kano"),
  ("Fagge", "Kano"),
  ("Nassarawa", "Kano"),
  ("Gwale", "Kano"),
  ("Dala", "Kano"),
  ("Tarauni", "Kano"),
  ("Ungogo", "Kano"),
  ("Benin City", "Edo"),
  ("Ekpoma", "Edo"),
  ("Auchi", "Edo"),
  ("Kaduna", "Kaduna"),
  ("Zaria", "Kaduna"),
  ("Ilorin", "Kwara"),
  ("Offa", "Kwara"),
  ("Jos", "Plateau"),
  ("Bukuru", "Plateau"),
  ("Calabar", "Cross River"),
  ("Ikom", "Cross River"),
  ("Uyo", "Akwa Ibom"),
  ("Eket", "Akwa Ibom"),
  ("Ikot Ekpene", "Akwa Ibom"),
  ("Owerri", "Imo"),
  ("Orlu", "Imo"),
  ("Okigwe", "Imo")
) as v(alias,state_name)
on conflict (normalized_alias) do update
set display_alias = excluded.display_alias, state_name = excluded.state_name, updated_at = pg_catalog.now();

create or replace function public.get_my_discovery_preferences()
returns jsonb
language plpgsql security definer
set search_path = ''
as $$
declare v_uid uuid := auth.uid(); v_row private.discover_preferences%rowtype;
begin
  if v_uid is null then raise exception 'Authentication required' using errcode='28000'; end if;
  select * into v_row from private.discover_preferences where user_id=v_uid;
  return pg_catalog.jsonb_build_object(
    'preferences', coalesce(v_row.preferences, '{}'::jsonb),
    'showOnline', coalesce(v_row.show_online, true)
  );
end;
$$;
revoke all on function public.get_my_discovery_preferences() from public, anon;
grant execute on function public.get_my_discovery_preferences() to authenticated;

create or replace function public.save_my_discovery_preferences(p_preferences jsonb)
returns jsonb
language plpgsql security definer
set search_path = ''
as $$
declare v_uid uuid := auth.uid(); v_saved jsonb;
begin
  if v_uid is null then raise exception 'Authentication required' using errcode='28000'; end if;
  if pg_catalog.jsonb_typeof(p_preferences) <> 'object' then
    raise exception 'Discovery preferences must be an object' using errcode='22023';
  end if;
  insert into private.discover_preferences(user_id,preferences,updated_at)
  values(v_uid,p_preferences,pg_catalog.now())
  on conflict(user_id) do update set preferences=excluded.preferences,updated_at=pg_catalog.now();
  select preferences into v_saved from private.discover_preferences where user_id=v_uid;
  return v_saved;
end;
$$;
revoke all on function public.save_my_discovery_preferences(jsonb) from public, anon;
grant execute on function public.save_my_discovery_preferences(jsonb) to authenticated;

create or replace function public.set_my_online_visibility(p_show_online boolean)
returns boolean
language plpgsql security definer
set search_path = ''
as $$
declare v_uid uuid := auth.uid();
begin
  if v_uid is null then raise exception 'Authentication required' using errcode='28000'; end if;
  insert into private.discover_preferences(user_id,show_online,updated_at)
  values(v_uid,coalesce(p_show_online,true),pg_catalog.now())
  on conflict(user_id) do update set show_online=excluded.show_online,updated_at=pg_catalog.now();
  return coalesce(p_show_online,true);
end;
$$;
revoke all on function public.set_my_online_visibility(boolean) from public, anon;
grant execute on function public.set_my_online_visibility(boolean) to authenticated;

create or replace function public.admin_upsert_nigeria_city_state_alias(p_alias text,p_state_name text)
returns boolean
language plpgsql security definer
set search_path = ''
as $$
declare v_alias text := private.normalize_discover_location(p_alias);
begin
  if auth.uid() is null then raise exception 'Authentication required' using errcode='28000'; end if;
  if not coalesce(public.is_match_admin(),false) then raise exception 'Admin access required' using errcode='42501'; end if;
  if v_alias = '' or pg_catalog.length(v_alias) > 100 or pg_catalog.btrim(coalesce(p_state_name,'')) = '' then
    raise exception 'A valid alias and state are required' using errcode='22023';
  end if;
  insert into private.nigeria_city_state_aliases(normalized_alias,display_alias,state_name)
  values(v_alias,pg_catalog.btrim(p_alias),pg_catalog.btrim(p_state_name))
  on conflict(normalized_alias) do update
    set display_alias=excluded.display_alias,state_name=excluded.state_name,updated_at=pg_catalog.now();
  return true;
end;
$$;
revoke all on function public.admin_upsert_nigeria_city_state_alias(text,text) from public, anon;
grant execute on function public.admin_upsert_nigeria_city_state_alias(text,text) to authenticated;

create or replace function public.admin_discovery_city_coverage()
returns table(total_profiles bigint, matched_profiles bigint, unmatched_profiles bigint)
language plpgsql security definer
set search_path = ''
as $$
begin
  if auth.uid() is null then raise exception 'Authentication required' using errcode='28000'; end if;
  if not coalesce(public.is_match_admin(),false) then raise exception 'Admin access required' using errcode='42501'; end if;
  return query
  with city_rows as (
    select id, private.normalize_discover_location(pg_catalog.concat_ws(' ',city,nearby_current_city,nearby_current_state)) as normalized_city
    from public.profiles
    where nullif(pg_catalog.btrim(pg_catalog.concat_ws(' ',city,nearby_current_city,nearby_current_state)),'') is not null
  ), classified as (
    select c.id,
      exists (
        select 1 from private.nigeria_city_state_aliases a
        where (' ' || c.normalized_city || ' ') like ('% ' || a.normalized_alias || ' %')
           or c.normalized_city = private.normalize_discover_location(a.state_name)
      ) as matched
    from city_rows c
  )
  select count(*),
         count(*) filter(where matched),
         count(*) - count(*) filter(where matched)
  from classified;
end;
$$;
revoke all on function public.admin_discovery_city_coverage() from public, anon;
grant execute on function public.admin_discovery_city_coverage() to authenticated;

-- Alias resolver: whole-phrase matches only; unknown city strings remain unmapped.
create or replace function private.discover_location_matches(p_profile_city text,p_profile_current_city text,p_profile_state text,p_selected_location text)
returns boolean
language sql stable
set search_path = ''
as $$
  with supplied as (
    select private.normalize_discover_location(p_selected_location) as selected
  ), profile_text as (
    select private.normalize_discover_location(pg_catalog.concat_ws(' ',p_profile_city,p_profile_current_city,p_profile_state)) as combined
  )
  select exists (
    select 1
    from private.nigeria_city_state_aliases a, supplied s, profile_text p
    where (s.selected = private.normalize_discover_location(a.state_name)
       or s.selected = a.normalized_alias)
      and (' ' || p.combined || ' ') like ('% ' || a.normalized_alias || ' %')
  )
  or exists (
    select 1 from supplied s, profile_text p
    where s.selected <> ''
      and (' ' || p.combined || ' ') like ('% ' || s.selected || ' %')
  );
$$;
