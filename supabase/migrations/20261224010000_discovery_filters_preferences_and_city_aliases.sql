-- Phase 2 discovery filters: private preferences, city/state aliases and admin maintenance.
-- This migration is intentionally NOT applied to production in this task.

create or replace function private.normalize_discovery_city(p_value text)
returns text language sql immutable parallel safe set search_path = ''
as $$
  select pg_catalog.btrim(pg_catalog.regexp_replace(
    pg_catalog.regexp_replace(pg_catalog.lower(coalesce(p_value,'')), '[^a-z0-9]+', ' ', 'g'),
    '[[:space:]]+', ' ', 'g'
  ));
$$;

create table if not exists private.discovery_city_state_aliases (
  normalized_alias text primary key,
  display_alias text not null,
  state_name text not null,
  requires_context boolean not null default false,
  context_terms text[] not null default '{}'::text[],
  created_at timestamptz not null default pg_catalog.now(),
  updated_at timestamptz not null default pg_catalog.now()
);
alter table private.discovery_city_state_aliases enable row level security;
revoke all on private.discovery_city_state_aliases from public, anon, authenticated;

insert into private.discovery_city_state_aliases
  (normalized_alias,display_alias,state_name,requires_context,context_terms)
values
('lagos','Lagos','Lagos',false,'{}'::text[]),
('ikeja','Ikeja','Lagos',false,'{}'::text[]),
('lekki','Lekki','Lagos',false,'{}'::text[]),
('victoria island','Victoria Island','Lagos',false,'{}'::text[]),
('ikoyi','Ikoyi','Lagos',false,'{}'::text[]),
('surulere','Surulere','Lagos',false,'{}'::text[]),
('yaba','Yaba','Lagos',false,'{}'::text[]),
('agege','Agege','Lagos',false,'{}'::text[]),
('alimosho','Alimosho','Lagos',false,'{}'::text[]),
('ikorodu','Ikorodu','Lagos',false,'{}'::text[]),
('epe','Epe','Lagos',false,'{}'::text[]),
('badagry','Badagry','Lagos',false,'{}'::text[]),
('festac','Festac','Lagos',false,'{}'::text[]),
('amuwo odofin','Amuwo-Odofin','Lagos',false,'{}'::text[]),
('apapa','Apapa','Lagos',false,'{}'::text[]),
('mushin','Mushin','Lagos',false,'{}'::text[]),
('oshodi','Oshodi','Lagos',false,'{}'::text[]),
('isolo','Isolo','Lagos',false,'{}'::text[]),
('ojodu','Ojodu','Lagos',false,'{}'::text[]),
('ogba','Ogba','Lagos',false,'{}'::text[]),
('gbagada','Gbagada','Lagos',false,'{}'::text[]),
('ajah','Ajah','Lagos',false,'{}'::text[]),
('sangotedo','Sangotedo','Lagos',false,'{}'::text[]),
('ibeju lekki','Ibeju-Lekki','Lagos',false,'{}'::text[]),
('egbeda','Egbeda','Lagos',false,'{}'::text[]),
('ikotun','Ikotun','Lagos',false,'{}'::text[]),
('ojo','Ojo','Lagos',false,'{}'::text[]),
('bariga','Bariga','Lagos',false,'{}'::text[]),
('ilupeju','Ilupeju','Lagos',false,'{}'::text[]),
('ketu','Ketu','Lagos',false,'{}'::text[]),
('magodo','Magodo','Lagos',false,'{}'::text[]),
('ifako ijaiye','Ifako-Ijaiye','Lagos',false,'{}'::text[]),
('ikota','Ikota','Lagos',false,'{}'::text[]),
('chevron','Chevron','Lagos',false,'{}'::text[]),
('oniru','Oniru','Lagos',false,'{}'::text[]),
('lekki phase 1','Lekki Phase 1','Lagos',false,'{}'::text[]),
('ikate','Ikate','Lagos',false,'{}'::text[]),
('jakande','Jakande','Lagos',false,'{}'::text[]),
('ojota','Ojota','Lagos',false,'{}'::text[]),
('ejigbo','Ejigbo','Lagos',false,'{}'::text[]),
('isheri','Isheri','Lagos',false,'{}'::text[]),
('berger','Berger','Lagos',false,'{}'::text[]),
('ogun','Ogun','Ogun',false,'{}'::text[]),
('abeokuta','Abeokuta','Ogun',false,'{}'::text[]),
('sagamu','Sagamu','Ogun',false,'{}'::text[]),
('ijebu ode','Ijebu-Ode','Ogun',false,'{}'::text[]),
('ota','Ota','Ogun',false,'{}'::text[]),
('sango ota','Sango-Ota','Ogun',false,'{}'::text[]),
('ifo','Ifo','Ogun',false,'{}'::text[]),
('mowe','Mowe','Ogun',false,'{}'::text[]),
('ibafo','Ibafo','Ogun',false,'{}'::text[]),
('ikenne','Ikenne','Ogun',false,'{}'::text[]),
('ewekoro','Ewekoro','Ogun',false,'{}'::text[]),
('agbara','Agbara','Ogun',false,'{}'::text[]),
('ado odo','Ado-Odo','Ogun',false,'{}'::text[]),
('ilaro','Ilaro','Ogun',false,'{}'::text[]),
('idiroko','Idiroko','Ogun',false,'{}'::text[]),
('imeko','Imeko','Ogun',false,'{}'::text[]),
('ayetoro','Ayetoro','Ogun',false,'{}'::text[]),
('owode','Owode','Ogun',false,'{}'::text[]),
('odogbolu','Odogbolu','Ogun',false,'{}'::text[]),
('sango','Sango','Ogun',false,'{}'::text[]),
('kuto','Kuto','Ogun',false,'{}'::text[]),
('oyo','Oyo','Oyo',false,'{}'::text[]),
('ibadan','Ibadan','Oyo',false,'{}'::text[]),
('ogbomoso','Ogbomoso','Oyo',false,'{}'::text[]),
('iseyin','Iseyin','Oyo',false,'{}'::text[]),
('saki','Saki','Oyo',false,'{}'::text[]),
('eruwa','Eruwa','Oyo',false,'{}'::text[]),
('igbo ora','Igbo-Ora','Oyo',false,'{}'::text[]),
('kisi','Kisi','Oyo',false,'{}'::text[]),
('kishi','Kishi','Oyo',false,'{}'::text[]),
('lanlate','Lanlate','Oyo',false,'{}'::text[]),
('moniya','Moniya','Oyo',false,'{}'::text[]),
('akinyele','Akinyele','Oyo',false,'{}'::text[]),
('apata','Apata','Oyo',false,'{}'::text[]),
('ojoo','Ojoo','Oyo',false,'{}'::text[]),
('bodija','Bodija','Oyo',false,'{}'::text[]),
('dugbe','Dugbe','Oyo',false,'{}'::text[]),
('oluyole','Oluyole','Oyo',false,'{}'::text[]),
('abuja','Abuja','Abuja FCT',false,'{}'::text[]),
('fct','FCT','Abuja FCT',false,'{}'::text[]),
('abuja fct','Abuja FCT','Abuja FCT',false,'{}'::text[]),
('garki','Garki','Abuja FCT',false,'{}'::text[]),
('wuse','Wuse','Abuja FCT',false,'{}'::text[]),
('maitama','Maitama','Abuja FCT',false,'{}'::text[]),
('asokoro','Asokoro','Abuja FCT',false,'{}'::text[]),
('gwarinpa','Gwarinpa','Abuja FCT',false,'{}'::text[]),
('kubwa','Kubwa','Abuja FCT',false,'{}'::text[]),
('nyanya','Nyanya','Abuja FCT',false,'{}'::text[]),
('lugbe','Lugbe','Abuja FCT',false,'{}'::text[]),
('jabi','Jabi','Abuja FCT',false,'{}'::text[]),
('utako','Utako','Abuja FCT',false,'{}'::text[]),
('kuje','Kuje','Abuja FCT',false,'{}'::text[]),
('bwari','Bwari','Abuja FCT',false,'{}'::text[]),
('gwagwalada','Gwagwalada','Abuja FCT',false,'{}'::text[]),
('kwali','Kwali','Abuja FCT',false,'{}'::text[]),
('abaji','Abaji','Abuja FCT',false,'{}'::text[]),
('karmo','Karmo','Abuja FCT',false,'{}'::text[]),
('mpape','Mpape','Abuja FCT',false,'{}'::text[]),
('dawaki','Dawaki','Abuja FCT',false,'{}'::text[]),
('apo','Apo','Abuja FCT',false,'{}'::text[]),
('lokogoma','Lokogoma','Abuja FCT',false,'{}'::text[]),
('galadimawa','Galadimawa','Abuja FCT',false,'{}'::text[]),
('durumi','Durumi','Abuja FCT',false,'{}'::text[]),
('life camp','Life Camp','Abuja FCT',false,'{}'::text[]),
('jahi','Jahi','Abuja FCT',false,'{}'::text[]),
('wuye','Wuye','Abuja FCT',false,'{}'::text[]),
('guzape','Guzape','Abuja FCT',false,'{}'::text[]),
('rivers','Rivers','Rivers',false,'{}'::text[]),
('port harcourt','Port Harcourt','Rivers',false,'{}'::text[]),
('ph','PH','Rivers',false,'{}'::text[]),
('obio akpor','Obio-Akpor','Rivers',false,'{}'::text[]),
('eleme','Eleme','Rivers',false,'{}'::text[]),
('oyigbo','Oyigbo','Rivers',false,'{}'::text[]),
('bonny','Bonny','Rivers',false,'{}'::text[]),
('omoku','Omoku','Rivers',false,'{}'::text[]),
('ahoada','Ahoada','Rivers',false,'{}'::text[]),
('okrika','Okrika','Rivers',false,'{}'::text[]),
('degema','Degema','Rivers',false,'{}'::text[]),
('ikwerre','Ikwerre','Rivers',false,'{}'::text[]),
('etche','Etche','Rivers',false,'{}'::text[]),
('emohua','Emohua','Rivers',false,'{}'::text[]),
('bori','Bori','Rivers',false,'{}'::text[]),
('tai','Tai','Rivers',false,'{}'::text[]),
('rumuokoro','Rumuokoro','Rivers',false,'{}'::text[]),
('rumuola','Rumuola','Rivers',false,'{}'::text[]),
('trans amadi','Trans-Amadi','Rivers',false,'{}'::text[]),
('delta','Delta','Delta',false,'{}'::text[]),
('asaba','Asaba','Delta',false,'{}'::text[]),
('warri','Warri','Delta',false,'{}'::text[]),
('effurun','Effurun','Delta',false,'{}'::text[]),
('sapele','Sapele','Delta',false,'{}'::text[]),
('ughelli','Ughelli','Delta',false,'{}'::text[]),
('agbor','Agbor','Delta',false,'{}'::text[]),
('oleh','Oleh','Delta',false,'{}'::text[]),
('ozoro','Ozoro','Delta',false,'{}'::text[]),
('kwale','Kwale','Delta',false,'{}'::text[]),
('oghara','Oghara','Delta',false,'{}'::text[]),
('koko','Koko','Delta',false,'{}'::text[]),
('abraka','Abraka','Delta',false,'{}'::text[]),
('udu','Udu','Delta',false,'{}'::text[]),
('okpanam','Okpanam','Delta',false,'{}'::text[]),
('ibusa','Ibusa','Delta',false,'{}'::text[]),
('issele uku','Issele-Uku','Delta',false,'{}'::text[]),
('bomadi','Bomadi','Delta',false,'{}'::text[]),
('patani','Patani','Delta',false,'{}'::text[]),
('enugu','Enugu','Enugu',false,'{}'::text[]),
('nsukka','Nsukka','Enugu',false,'{}'::text[]),
('udi','Udi','Enugu',false,'{}'::text[]),
('oji river','Oji River','Enugu',false,'{}'::text[]),
('agbani','Agbani','Enugu',false,'{}'::text[]),
('awgu','Awgu','Enugu',false,'{}'::text[]),
('ezeagu','Ezeagu','Enugu',false,'{}'::text[]),
('udenu','Udenu','Enugu',false,'{}'::text[]),
('igbo etiti','Igbo-Etiti','Enugu',false,'{}'::text[]),
('nike','Nike','Enugu',false,'{}'::text[]),
('emene','Emene','Enugu',false,'{}'::text[]),
('abakpa','Abakpa','Enugu',false,'{}'::text[]),
('independence layout','Independence Layout','Enugu',false,'{}'::text[]),
('new haven','New Haven','Enugu',false,'{}'::text[]),
('anambra','Anambra','Anambra',false,'{}'::text[]),
('awka','Awka','Anambra',false,'{}'::text[]),
('onitsha','Onitsha','Anambra',false,'{}'::text[]),
('nnewi','Nnewi','Anambra',false,'{}'::text[]),
('ekwulobia','Ekwulobia','Anambra',false,'{}'::text[]),
('ihiala','Ihiala','Anambra',false,'{}'::text[]),
('ogidi','Ogidi','Anambra',false,'{}'::text[]),
('nkpor','Nkpor','Anambra',false,'{}'::text[]),
('obosi','Obosi','Anambra',false,'{}'::text[]),
('umunze','Umunze','Anambra',false,'{}'::text[]),
('otuocha','Otuocha','Anambra',false,'{}'::text[]),
('atani','Atani','Anambra',false,'{}'::text[]),
('ozubulu','Ozubulu','Anambra',false,'{}'::text[]),
('agulu','Agulu','Anambra',false,'{}'::text[]),
('nnobi','Nnobi','Anambra',false,'{}'::text[]),
('oraifite','Oraifite','Anambra',false,'{}'::text[]),
('kano','Kano','Kano',false,'{}'::text[]),
('wudil','Wudil','Kano',false,'{}'::text[]),
('bichi','Bichi','Kano',false,'{}'::text[]),
('gwarzo','Gwarzo','Kano',false,'{}'::text[]),
('rano','Rano','Kano',false,'{}'::text[]),
('karaye','Karaye','Kano',false,'{}'::text[]),
('kura','Kura','Kano',false,'{}'::text[]),
('dawakin kudu','Dawakin Kudu','Kano',false,'{}'::text[]),
('dawakin tofa','Dawakin Tofa','Kano',false,'{}'::text[]),
('gezawa','Gezawa','Kano',false,'{}'::text[]),
('minjibir','Minjibir','Kano',false,'{}'::text[]),
('madobi','Madobi','Kano',false,'{}'::text[]),
('tudun wada','Tudun Wada','Kano',false,'{}'::text[]),
('fagge','Fagge','Kano',false,'{}'::text[]),
('nassarawa','Nassarawa','Kano',false,'{}'::text[]),
('gwale','Gwale','Kano',false,'{}'::text[]),
('dala','Dala','Kano',false,'{}'::text[]),
('tarauni','Tarauni','Kano',false,'{}'::text[]),
('ungogo','Ungogo','Kano',false,'{}'::text[]),
('edo','Edo','Edo',false,'{}'::text[]),
('benin city','Benin City','Edo',false,'{}'::text[]),
('ekpoma','Ekpoma','Edo',false,'{}'::text[]),
('auchi','Auchi','Edo',false,'{}'::text[]),
('kaduna','Kaduna','Kaduna',false,'{}'::text[]),
('zaria','Zaria','Kaduna',false,'{}'::text[]),
('kwara','Kwara','Kwara',false,'{}'::text[]),
('ilorin','Ilorin','Kwara',false,'{}'::text[]),
('offa','Offa','Kwara',false,'{}'::text[]),
('plateau','Plateau','Plateau',false,'{}'::text[]),
('jos','Jos','Plateau',false,'{}'::text[]),
('bukuru','Bukuru','Plateau',false,'{}'::text[]),
('cross river','Cross River','Cross River',false,'{}'::text[]),
('calabar','Calabar','Cross River',false,'{}'::text[]),
('ikom','Ikom','Cross River',false,'{}'::text[]),
('akwa ibom','Akwa Ibom','Akwa Ibom',false,'{}'::text[]),
('uyo','Uyo','Akwa Ibom',false,'{}'::text[]),
('eket','Eket','Akwa Ibom',false,'{}'::text[]),
('ikot ekpene','Ikot Ekpene','Akwa Ibom',false,'{}'::text[]),
('imo','Imo','Imo',false,'{}'::text[]),
('owerri','Owerri','Imo',false,'{}'::text[]),
('orlu','Orlu','Imo',false,'{}'::text[]),
('okigwe','Okigwe','Imo',false,'{}'::text[]),
('maryland','Maryland','Lagos',true,array['Lagos','Ikeja','Ojodu','Ogba','Gbagada','Ketu']::text[]),
('anthony','Anthony','Lagos',true,array['Lagos','Ikeja','Ojodu','Ogba','Gbagada','Ketu']::text[]),
('challenge','Challenge','Oyo',true,array['Oyo','Ibadan']::text[]),
('mokola','Mokola','Oyo',true,array['Oyo','Ibadan']::text[]),
('remo','Remo','Ogun',false,'{}'::text[]),
('ondo','Ondo','Ondo',false,'{}'::text[]),
('osun','Osun','Osun',false,'{}'::text[]),
('ekiti','Ekiti','Ekiti',false,'{}'::text[]),
('abia','Abia','Abia',false,'{}'::text[]),
('bayelsa','Bayelsa','Bayelsa',false,'{}'::text[]),
('ebonyi','Ebonyi','Ebonyi',false,'{}'::text[]),
('gombe','Gombe','Gombe',false,'{}'::text[]),
('kogi','Kogi','Kogi',false,'{}'::text[]),
('nasarawa','Nasarawa','Nasarawa',false,'{}'::text[]),
('benue','Benue','Benue',false,'{}'::text[]),
('niger','Niger','Niger',false,'{}'::text[]),
('akure','Akure','Ondo',false,'{}'::text[]),
('osogbo','Osogbo','Osun',false,'{}'::text[]),
('ile ife','Ile Ife','Osun',false,'{}'::text[]),
('iwo','Iwo','Osun',false,'{}'::text[]),
('oye ekiti','Oye Ekiti','Ekiti',false,'{}'::text[]),
('aba','Aba','Abia',false,'{}'::text[]),
('umuahia','Umuahia','Abia',false,'{}'::text[]),
('arochukwu','Arochukwu','Abia',false,'{}'::text[]),
('yenagoa','Yenagoa','Bayelsa',false,'{}'::text[]),
('abakaliki','Abakaliki','Ebonyi',false,'{}'::text[]),
('kabba','Kabba','Kogi',false,'{}'::text[]),
('keffi','Keffi','Nasarawa',false,'{}'::text[]),
('makurdi','Makurdi','Benue',false,'{}'::text[]),
('bida','Bida','Niger',false,'{}'::text[]),
('port harcourt','Portharcourt','Rivers',false,'{}'::text[]),
('river s state','River''s state','Rivers',false,'{}'::text[]),
('lag','Lag','Lagos',false,'{}'::text[]),
('benin','Benin','Edo',false,'{}'::text[]),
('federal capital territory','Federal Capital Territory','Abuja FCT',false,'{}'::text[]),
('odeda','Odeda','Ogun',false,'{}'::text[])
on conflict (normalized_alias) do update
set display_alias=excluded.display_alias,state_name=excluded.state_name,
    requires_context=excluded.requires_context,context_terms=excluded.context_terms,
    updated_at=pg_catalog.now();

create table if not exists private.discover_preferences (
  user_id uuid primary key references auth.users(id) on delete cascade,
  preferences jsonb not null default '{}'::jsonb,
  preferences_migrated boolean not null default false,
  show_online boolean not null default true,
  updated_at timestamptz not null default pg_catalog.now()
);
alter table private.discover_preferences add column if not exists preferences_migrated boolean not null default false;
alter table private.discover_preferences enable row level security;
revoke all on private.discover_preferences from public, anon, authenticated;
drop policy if exists discover_preferences_owner_select on private.discover_preferences;
create policy discover_preferences_owner_select on private.discover_preferences
for select to authenticated using (user_id = auth.uid());
drop policy if exists discover_preferences_owner_insert on private.discover_preferences;
create policy discover_preferences_owner_insert on private.discover_preferences
for insert to authenticated with check (user_id = auth.uid());
drop policy if exists discover_preferences_owner_update on private.discover_preferences;
create policy discover_preferences_owner_update on private.discover_preferences
for update to authenticated using (user_id = auth.uid()) with check (user_id = auth.uid());

create or replace function public.get_my_discover_preferences()
returns jsonb language plpgsql stable security definer set search_path = ''
as $$
declare v_user uuid := auth.uid(); v_row private.discover_preferences%rowtype;
begin
  if v_user is null then raise exception 'Authentication required' using errcode='28000'; end if;
  select * into v_row from private.discover_preferences where user_id=v_user;
  return pg_catalog.jsonb_build_object(
    'preferences',coalesce(v_row.preferences,'{}'::jsonb),
    'show_online',coalesce(v_row.show_online,true),
    'has_saved',coalesce(v_row.preferences_migrated,false)
  );
end;
$$;

create or replace function public.save_my_discover_preferences(p_preferences jsonb,p_show_online boolean default true)
returns jsonb language plpgsql security definer set search_path = ''
as $$
declare v_user uuid := auth.uid();
begin
  if v_user is null then raise exception 'Authentication required' using errcode='28000'; end if;
  insert into private.discover_preferences(user_id,preferences,preferences_migrated,show_online,updated_at)
  values(v_user,coalesce(p_preferences,'{}'::jsonb),true,coalesce(p_show_online,true),pg_catalog.now())
  on conflict(user_id) do update set preferences=excluded.preferences,
    preferences_migrated=true,show_online=excluded.show_online,updated_at=pg_catalog.now();
  return public.get_my_discover_preferences();
end;
$$;

create or replace function public.set_my_online_visibility(p_show_online boolean)
returns boolean language plpgsql security definer set search_path = ''
as $$
declare v_user uuid := auth.uid();
begin
  if v_user is null then raise exception 'Authentication required' using errcode='28000'; end if;
  insert into private.discover_preferences(user_id,show_online,updated_at)
  values(v_user,coalesce(p_show_online,true),pg_catalog.now())
  on conflict(user_id) do update set show_online=excluded.show_online,updated_at=pg_catalog.now();
  return coalesce(p_show_online,true);
end;
$$;

create or replace function public.admin_upsert_discovery_city_alias(p_alias text,p_state_name text)
returns boolean language plpgsql security definer set search_path = ''
as $$
declare v_alias text := private.normalize_discovery_city(p_alias);
begin
  if auth.uid() is null then raise exception 'Authentication required' using errcode='28000'; end if;
  if not coalesce(public.is_match_admin(),false) then raise exception 'Administrator access required' using errcode='42501'; end if;
  if v_alias='' or pg_catalog.btrim(coalesce(p_state_name,''))='' then
    raise exception 'Alias and state are required' using errcode='22023';
  end if;
  insert into private.discovery_city_state_aliases(normalized_alias,display_alias,state_name)
  values(v_alias,pg_catalog.btrim(p_alias),pg_catalog.btrim(p_state_name))
  on conflict(normalized_alias) do update set display_alias=excluded.display_alias,
    state_name=excluded.state_name,requires_context=false,context_terms='{}'::text[],updated_at=pg_catalog.now();
  return true;
end;
$$;

create or replace function public.admin_unmatched_discovery_city_count()
returns bigint language plpgsql stable security definer set search_path = ''
as $$
declare v_count bigint;
begin
  if auth.uid() is null then raise exception 'Authentication required' using errcode='28000'; end if;
  if not coalesce(public.is_match_admin(),false) then raise exception 'Administrator access required' using errcode='42501'; end if;
  select pg_catalog.count(*) into v_count
  from public.profiles p
  where pg_catalog.btrim(coalesce(nullif(p.city,''),p.nearby_current_city,'')) <> ''
    and not exists (
      select 1 from private.discovery_city_state_aliases a
      where (not a.requires_context and pg_catalog.strpos(' '||private.normalize_discovery_city(coalesce(nullif(p.city,''),p.nearby_current_city,''))||' ',
          ' '||a.normalized_alias||' ')>0)
         or (a.requires_context
          and pg_catalog.strpos(' '||private.normalize_discovery_city(coalesce(nullif(p.city,''),p.nearby_current_city,''))||' ',
          ' '||a.normalized_alias||' ')>0
          and exists(select 1 from unnest(a.context_terms) t(term)
            where pg_catalog.strpos(' '||private.normalize_discovery_city(coalesce(nullif(p.city,''),p.nearby_current_city,''))||' ',
            ' '||private.normalize_discovery_city(t.term)||' ')>0))
    );
  return v_count;
end;
$$;

revoke all on function public.get_my_discover_preferences() from public,anon;
revoke all on function public.save_my_discover_preferences(jsonb,boolean) from public,anon;
revoke all on function public.set_my_online_visibility(boolean) from public,anon;
revoke all on function public.admin_upsert_discovery_city_alias(text,text) from public,anon;
revoke all on function public.admin_unmatched_discovery_city_count() from public,anon;
grant execute on function public.get_my_discover_preferences() to authenticated;
grant execute on function public.save_my_discover_preferences(jsonb,boolean) to authenticated;
grant execute on function public.set_my_online_visibility(boolean) to authenticated;
grant execute on function public.admin_upsert_discovery_city_alias(text,text) to authenticated;
grant execute on function public.admin_unmatched_discovery_city_count() to authenticated;

-- Secure city/state, online-presence and finite-distance enforcement.
create or replace function private.discovery_city_matches_alias(p_city text,p_alias text)
returns boolean language sql stable set search_path = ''
as $$
  select case
    when private.normalize_discovery_city(p_city)='' or private.normalize_discovery_city(p_alias)='' then false
    when private.normalize_discovery_city(p_alias) in ('ph','port harcourt')
      then pg_catalog.strpos(' '||private.normalize_discovery_city(p_city)||' ',' port harcourt ')>0
        or pg_catalog.strpos(' '||private.normalize_discovery_city(p_city)||' ',' ph ')>0
    else exists (
      select 1 from private.discovery_city_state_aliases a
      where a.normalized_alias=private.normalize_discovery_city(p_alias)
        and pg_catalog.strpos(' '||private.normalize_discovery_city(p_city)||' ',' '||a.normalized_alias||' ')>0
        and (
          (
            pg_catalog.strpos(' '||private.normalize_discovery_city(p_city)||' ',' '||a.normalized_alias||' ')>0
            and (
              not a.requires_context
              or exists(select 1 from unnest(a.context_terms) t(term)
                where pg_catalog.strpos(' '||private.normalize_discovery_city(p_city)||' ',' '||private.normalize_discovery_city(t.term)||' ')>0)
            )
          )
          or pg_catalog.strpos(' '||private.normalize_discovery_city(p_city)||' ',' '||private.normalize_discovery_city(a.state_name)||' ')>0
        )
    )
  end;
$$;

create or replace function private.enforce_discover_online_premium()
returns boolean language plpgsql stable security definer set search_path = ''
as $online_guard$
declare
  v_online boolean := false;
  v_premium boolean := false;
begin
  select coalesce((prefs.preferences ->> 'onlineNow')::boolean,false)
    into v_online
  from (select 1) seed
  left join private.discover_preferences prefs on prefs.user_id=auth.uid();
  if not v_online then return true; end if;
  select (
    exists(select 1 from public.premium_memberships pm
      where pm.user_id=auth.uid() and pm.premium_until>pg_catalog.now())
    or exists(select 1 from public.match_plus_memberships mp
      where mp.user_id=auth.uid() and mp.tier in ('quarterly','annual') and mp.expires_at>pg_catalog.now())
  ) into v_premium;
  if not v_premium then
    raise exception 'Online now requires an active Premium membership' using errcode='42501';
  end if;
  return true;
end;
$online_guard$;

CREATE OR REPLACE FUNCTION public.discover_profiles_secure(p_max_distance_km double precision DEFAULT 20050, p_min_age integer DEFAULT 18, p_max_age integer DEFAULT 79, p_city text DEFAULT NULL::text)
 RETURNS TABLE(id uuid, display_name text, age smallint, gender_identity text, interested_in text, bio text, city text, is_verified boolean, sexual_roles text[], verification_level text, distance_km double precision)
 LANGUAGE sql
 STABLE SECURITY DEFINER
 SET search_path TO ''
AS $function$
  select
    p.id,
    p.display_name,
    p.age,
    p.gender_identity,
    p.interested_in,
    p.bio,
    p.city,
    p.is_verified,
    p.sexual_roles,
    p.verification_level,
    case
      when coalesce(my_loc.discovery_sharing, false)
        and my_loc.discovery_latitude is not null
        and my_loc.discovery_longitude is not null
        and coalesce(other_loc.discovery_sharing, false)
        and other_loc.discovery_latitude is not null
        and other_loc.discovery_longitude is not null
      then public.calculate_distance_km(
        my_loc.discovery_latitude,
        my_loc.discovery_longitude,
        other_loc.discovery_latitude,
        other_loc.discovery_longitude
      )
      else null
    end as distance_km
  from public.profiles p
  left join private.profile_locations my_loc on my_loc.user_id = auth.uid()
  left join private.profile_locations other_loc on other_loc.user_id = p.id
  where auth.uid() is not null
    and private.enforce_discover_online_premium()
    and p.id <> auth.uid() AND coalesce(p.moderation_status, 'active') <> 'pending_review'
    and public.is_match_profile_complete(auth.uid())
    and public.is_match_profile_complete(p.id)
    and (
      select pg_catalog.count(*)
      from public.profile_photos viewer_photo
      where viewer_photo.user_id = auth.uid()
    ) >= 2
    and (
      select pg_catalog.count(*)
      from public.profile_photos candidate_photo
      where candidate_photo.user_id = p.id
    ) >= 2
    and coalesce(p.profile_paused, false) is false
    and coalesce(p.discover_visibility, 'everyone') = 'everyone'
    and private.member_dating_community(auth.uid()) is not null
    and ((private.member_dating_community(p.id) = private.member_dating_community(auth.uid()) or private.member_can_discover_across_lanes_fast(auth.uid(), p.id))
      or private.member_dating_community(p.id) is null)
    and (
      private.member_dating_community(p.id) is null
      or (
        not exists (
          select 1
          from public.member_moderation moderation
          where moderation.user_id in (auth.uid(), p.id)
            and (
              moderation.status = 'banned'
              or (
                moderation.status = 'suspended'
                and moderation.expires_at > pg_catalog.now()
              )
            )
        )
        and not exists (
          select 1
          from public.member_blocks block_record
          where (block_record.blocker_id = auth.uid() and block_record.blocked_id = p.id)
             or (block_record.blocker_id = p.id and block_record.blocked_id = auth.uid())
        )
      )
    )
    and exists (
      select 1
      from public.profiles viewer
      where viewer.id = auth.uid()
        and private.match_preference_accepts_gender(viewer.interested_in, p.gender_identity)
        and private.match_preference_accepts_gender(p.interested_in, viewer.gender_identity)
        and private.member_meets_partner_preferences(viewer.id, p.id)
        and private.member_meets_partner_preferences(p.id, viewer.id)
    )
    and p.age is not null
    and p.age between greatest(18, coalesce(p_min_age, 18))
      and least(
        case
          when exists (
            select 1
            from public.premium_memberships membership
            where membership.user_id = auth.uid()
              and membership.premium_until > pg_catalog.now()
          ) or exists (
            select 1
            from public.match_plus_memberships match_plus
            where match_plus.user_id = auth.uid()
              and match_plus.tier in ('quarterly', 'annual')
              and match_plus.expires_at > pg_catalog.now()
          ) then 99 else 79
        end,
        greatest(coalesce(p_min_age, 18), coalesce(p_max_age, 79))
      )
    and (
      nullif(btrim(coalesce(p_city, '')), '') is null
      or (
        exists (
          select 1
          from private.discovery_city_state_aliases selected
          where selected.normalized_alias = private.normalize_discovery_city(p_city)
            and (
              private.normalize_discovery_city(p_city) = private.normalize_discovery_city(selected.state_name)
              or private.normalize_discovery_city(p_city) = private.normalize_discovery_city(selected.state_name) || ' state'
              or (selected.state_name = 'Abuja FCT' and private.normalize_discovery_city(p_city) in ('abuja','fct','abuja fct'))
            )
            and (
              private.normalize_discovery_city(coalesce(p.nearby_current_state,'')) in (
                private.normalize_discovery_city(selected.state_name),
                private.normalize_discovery_city(selected.state_name) || ' state'
              )
              or exists (
                select 1 from private.discovery_city_state_aliases candidate_alias
                where candidate_alias.state_name = selected.state_name
                  and private.discovery_city_matches_alias(coalesce(p.city,''),candidate_alias.normalized_alias)
              )
              or exists (
                select 1 from private.discovery_city_state_aliases candidate_alias
                where candidate_alias.state_name = selected.state_name
                  and private.discovery_city_matches_alias(coalesce(p.nearby_current_city,''),candidate_alias.normalized_alias)
              )
            )
        )
        or (
          private.discovery_city_matches_alias(coalesce(p.city,''),private.normalize_discovery_city(p_city))
          or private.discovery_city_matches_alias(coalesce(p.nearby_current_city,''),private.normalize_discovery_city(p_city))
          or private.normalize_discovery_city(coalesce(p.nearby_current_state,'')) = private.normalize_discovery_city(p_city)
        )
        or exists (
          select 1 from private.discovery_city_state_aliases state_alias
          where private.normalize_discovery_city(p_city) = private.normalize_discovery_city(state_alias.state_name) || ' state'
            and (
              private.normalize_discovery_city(coalesce(p.nearby_current_state,'')) in (
                private.normalize_discovery_city(state_alias.state_name),
                private.normalize_discovery_city(state_alias.state_name) || ' state'
              )
              or exists (
                select 1 from private.discovery_city_state_aliases candidate_alias
                where candidate_alias.state_name=state_alias.state_name
                  and private.discovery_city_matches_alias(coalesce(p.city,''),candidate_alias.normalized_alias)
              )
              or exists (
                select 1 from private.discovery_city_state_aliases candidate_alias
                where candidate_alias.state_name=state_alias.state_name
                  and private.discovery_city_matches_alias(coalesce(p.nearby_current_city,''),candidate_alias.normalized_alias)
              )
            )
        )
      )
    )
    and (
      coalesce((select prefs.preferences ->> 'onlineNow' from private.discover_preferences prefs where prefs.user_id=auth.uid()),'false') <> 'true'
      or (
        coalesce((select candidate_prefs.show_online from private.discover_preferences candidate_prefs where candidate_prefs.user_id=p.id),true)
        and exists (
          select 1 from private.member_activity_state activity
          where activity.user_id=p.id
            and activity.last_seen_at >= pg_catalog.now() - interval '5 minutes'
        )
      )
    )
    and (
      coalesce(p_max_distance_km,20050) >= 20050
      or (
        coalesce(my_loc.discovery_sharing,false)
        and my_loc.discovery_latitude is not null
        and my_loc.discovery_longitude is not null
        and coalesce(other_loc.discovery_sharing,false)
        and other_loc.discovery_latitude is not null
        and other_loc.discovery_longitude is not null
        and public.calculate_distance_km(
          my_loc.discovery_latitude,my_loc.discovery_longitude,
          other_loc.discovery_latitude,other_loc.discovery_longitude
        ) <= greatest(1,least(p_max_distance_km,20050))
      )
    );
$function$;

CREATE OR REPLACE FUNCTION public.matchmaking_eligible_candidate_ids_v2(p_max_distance_km double precision DEFAULT 20050, p_min_age integer DEFAULT 18, p_max_age integer DEFAULT 79, p_city text DEFAULT NULL::text, p_show_me text DEFAULT 'everyone'::text, p_role_preferences text[] DEFAULT '{}'::text[], p_verified_only boolean DEFAULT false, p_connection_goal text DEFAULT NULL::text, p_max_results integer DEFAULT 100, p_dating_lanes text[] DEFAULT NULL::text[])
 RETURNS TABLE(user_id uuid)
 LANGUAGE plpgsql
 SECURITY DEFINER
 SET search_path TO ''
AS $function$
declare
  v_viewer_id uuid := auth.uid();
  v_is_premium boolean := false;
  v_online_now boolean := false;
  v_allowed_roles text[] := array[
    'Top', 'Bottom', 'Versatile', 'Vers Top', 'Vers Bottom', 'Side',
    'Dominant Top', 'Dominant Bottom', 'Submissive Top',
    'Submissive Bottom', 'Switch', 'Exploring'
  ];
begin
  if v_viewer_id is null then
    raise exception 'Authentication required' using errcode = '28000';
  end if;

  if coalesce(cardinality(p_dating_lanes), 0) > 0 and (
    exists (
      select 1 from unnest(p_dating_lanes) requested(lane_name)
      where requested.lane_name not in ('straight', 'lgbtq')
    )
    or not exists (
      select 1
      from public.profiles viewer
      left join public.member_onboarding onboarding on onboarding.user_id = viewer.id
      where viewer.id = v_viewer_id
        and (
          lower(btrim(coalesce(onboarding.answers ->> 'gender_identity', viewer.gender_identity, '')))
            in ('trans man', 'transgender man', 'trans woman', 'transgender woman')
          or lower(btrim(coalesce(onboarding.answers ->> 'sexual_orientation', ''))) = 'bisexual'
        )
    )
  ) then
    raise exception 'Dating-lane filters are available only for transgender and bisexual members'
      using errcode = '42501';
  end if;

  if coalesce(p_show_me, 'everyone') not in ('everyone', 'men', 'women', 'nonbinary', 'men_and_women') then
    raise exception 'Invalid gender discovery filter' using errcode = '22023';
  end if;

  if p_connection_goal is not null
     and p_connection_goal not in ('relationship', 'dating', 'friendship', 'casual', 'exploring') then
    raise exception 'Invalid connection goal filter' using errcode = '22023';
  end if;

  if coalesce(cardinality(p_role_preferences), 0) > 12
     or exists (
       select 1
       from unnest(coalesce(p_role_preferences, '{}'::text[])) requested(role_name)
       where not (requested.role_name = any(v_allowed_roles))
     ) then
    raise exception 'Invalid role discovery filter' using errcode = '22023';
  end if;

  select (
    exists (
      select 1
      from public.premium_memberships pm
      where pm.user_id = v_viewer_id
        and pm.premium_until > pg_catalog.now()
    )
    or exists (
      select 1
      from public.match_plus_memberships mp
      where mp.user_id = v_viewer_id
        and mp.tier in ('quarterly', 'annual')
        and mp.expires_at > pg_catalog.now()
    )
  ) into v_is_premium;

  select coalesce((prefs.preferences ->> 'onlineNow')::boolean,false)
    into v_online_now
  from (select 1) seed
  left join private.discover_preferences prefs on prefs.user_id=v_viewer_id;

  if v_online_now and not v_is_premium then
    raise exception 'Online now requires an active Premium membership'
      using errcode = '42501';
  end if;

  if (coalesce(cardinality(p_role_preferences), 0) > 0 or coalesce(p_verified_only, false))
     and not v_is_premium then
    raise exception 'Advanced discovery filters require an active Premium membership'
      using errcode = '42501';
  end if;

  return query
  with viewer_is_eligible as (
    select 1
    from public.profiles viewer
    where viewer.id = v_viewer_id
      and public.is_match_profile_complete(viewer.id)
      and (
        select pg_catalog.count(*)
        from public.profile_photos own_photo
        where own_photo.user_id = viewer.id
      ) >= 2
      and not exists (
        select 1
        from public.member_moderation own_moderation
        where own_moderation.user_id = viewer.id
          and (
            own_moderation.status = 'banned'
            or (
              own_moderation.status = 'suspended'
              and own_moderation.expires_at > pg_catalog.now()
            )
          )
      )
  ),
  discover_candidates as (
    select
      discovered.id as candidate_id,
      discovered.gender_identity,
      discovered.is_verified,
      discovered.verification_level,
      discovered.sexual_roles
    from public.discover_profiles_secure(
      p_max_distance_km,
      p_min_age,
      p_max_age,
      p_city
    ) discovered
    join public.profiles candidate on candidate.id = discovered.id
    where exists (select 1 from viewer_is_eligible)
      and coalesce(candidate.moderation_status, 'active') <> 'pending_review'
      and public.is_match_profile_complete(candidate.id)
      and (
        select pg_catalog.count(*)
        from public.profile_photos candidate_photo
        where candidate_photo.user_id = candidate.id
      ) >= 2
      and not exists (
        select 1
        from public.member_moderation candidate_moderation
        where candidate_moderation.user_id = candidate.id
          and (
            candidate_moderation.status = 'banned'
            or (
              candidate_moderation.status = 'suspended'
              and candidate_moderation.expires_at > pg_catalog.now()
            )
          )
      )
      and not exists (
        select 1
        from public.member_blocks block_record
        where (block_record.blocker_id = v_viewer_id and block_record.blocked_id = candidate.id)
           or (block_record.blocker_id = candidate.id and block_record.blocked_id = v_viewer_id)
      )
      and exists (
        select 1
        from public.profiles viewer
        where viewer.id = v_viewer_id
          and private.match_preference_accepts_gender(viewer.interested_in, candidate.gender_identity)
          and private.match_preference_accepts_gender(candidate.interested_in, viewer.gender_identity)
      and private.member_meets_partner_preferences(v_viewer_id, candidate.id)
      and private.member_meets_partner_preferences(candidate.id, v_viewer_id)
      )
      -- Members are shown only others in the same private lane derived from
      -- their saved orientation; the orientation answer itself is never exposed.
      and (
        p_connection_goal is null
        or exists (
          select 1
          from public.member_onboarding goal_onboarding
          where goal_onboarding.user_id = candidate.id
            and case pg_catalog.lower(coalesce(goal_onboarding.answers ->> 'relationship_goal', ''))
              when 'a relationship' then 'relationship'
              when 'relationship' then 'relationship'
              when 'dating' then 'dating'
              when 'friendship' then 'friendship'
              when 'something casual' then 'casual'
              when 'casual' then 'casual'
              when 'still figuring it out' then 'exploring'
              when 'exploring' then 'exploring'
              else ''
            end = p_connection_goal
        )
      )
      and private.member_dating_community(v_viewer_id) is not null
      and ((private.member_dating_community(candidate.id) = private.member_dating_community(v_viewer_id) or private.member_can_discover_across_lanes_fast(v_viewer_id, candidate.id)) or private.member_dating_community(candidate.id) is null) and (coalesce(cardinality(p_dating_lanes), 0) = 0 or private.member_dating_community(candidate.id) = any(p_dating_lanes))
      and (
        coalesce(p_show_me, 'everyone') = 'everyone' or (p_show_me = 'men_and_women' and ((pg_catalog.lower(discovered.gender_identity) like '%man%' and pg_catalog.lower(discovered.gender_identity) not like '%woman%') or pg_catalog.lower(discovered.gender_identity) like '%woman%'))
        or (
          p_show_me = 'men'
          and pg_catalog.lower(discovered.gender_identity) like '%man%'
          and pg_catalog.lower(discovered.gender_identity) not like '%woman%'
        )
        or (
          p_show_me = 'women'
          and pg_catalog.lower(discovered.gender_identity) like '%woman%'
        )
        or (
          p_show_me = 'nonbinary'
          and (
            pg_catalog.lower(discovered.gender_identity) like '%non-binary%'
            or pg_catalog.lower(discovered.gender_identity) like '%nonbinary%'
          )
        )
      )
      and (coalesce(cardinality(p_role_preferences), 0) = 0 or private.member_dating_community(candidate.id) <> 'lgbtq' or coalesce(discovered.sexual_roles, '{}'::text[]) && p_role_preferences)
      and (
        not coalesce(p_verified_only, false)
        or discovered.is_verified
        or discovered.verification_level in ('basic', 'enhanced')
      )
  )
  select candidate_id
  from discover_candidates
  -- Rotate the capped candidate window every six hours per viewer. The previous
  -- UUID ordering permanently favoured the same first 100 accounts.
  order by
    pg_catalog.md5(
      v_viewer_id::text || ':' || candidate_id::text || ':' ||
      pg_catalog.floor(pg_catalog.date_part('epoch', pg_catalog.now()) / 21600)::bigint::text
    ),
    candidate_id
  limit greatest(1, least(coalesce(p_max_results, 100), 100));
end;
$function$;
