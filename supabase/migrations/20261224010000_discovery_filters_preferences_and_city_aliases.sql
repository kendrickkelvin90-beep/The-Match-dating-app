-- Phase 2 discovery filters: private preferences, city/state aliases and admin maintenance.
-- This migration is intentionally NOT applied to production in this task.

create or replace function private.normalize_discovery_city(p_value text)
returns text language sql immutable parallel safe set search_path = ''
as $$
  select pg_catalog.btrim(pg_catalog.regexp_replace(
    pg_catalog.regexp_replace(pg_catalog.lower(pg_catalog.coalesce(p_value,'')), '[^a-z0-9]+', ' ', 'g'),
    '\\s+', ' ', 'g'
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
('maryland','Maryland','Lagos',true,array['Lagos','Ikeja','Lekki','Victoria Island','Ikoyi','Surulere','Yaba','Ojota','Ketu','Gbagada']::text[]),
('anthony','Anthony','Lagos',true,array['Lagos','Ikeja','Lekki','Victoria Island','Ikoyi','Surulere','Yaba','Ojota','Ketu','Gbagada']::text[]),
('challenge','Challenge','Lagos',true,array['Lagos','Ikeja','Lekki','Victoria Island','Ikoyi','Surulere','Yaba','Ojota','Ketu','Gbagada']::text[]),
('mokola','Mokola','Lagos',true,array['Lagos','Ikeja','Lekki','Victoria Island','Ikoyi','Surulere','Yaba','Ojota','Ketu','Gbagada']::text[])
on conflict (normalized_alias) do update
set display_alias=excluded.display_alias,state_name=excluded.state_name,
    requires_context=excluded.requires_context,context_terms=excluded.context_terms,
    updated_at=pg_catalog.now();

create table if not exists private.discover_preferences (
  user_id uuid primary key references auth.users(id) on delete cascade,
  preferences jsonb not null default '{}'::jsonb,
  show_online boolean not null default true,
  updated_at timestamptz not null default pg_catalog.now()
);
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
    'show_online',coalesce(v_row.show_online,true)
  );
end;
$$;

create or replace function public.save_my_discover_preferences(p_preferences jsonb,p_show_online boolean default true)
returns jsonb language plpgsql security definer set search_path = ''
as $$
declare v_user uuid := auth.uid();
begin
  if v_user is null then raise exception 'Authentication required' using errcode='28000'; end if;
  insert into private.discover_preferences(user_id,preferences,show_online,updated_at)
  values(v_user,coalesce(p_preferences,'{}'::jsonb),coalesce(p_show_online,true),pg_catalog.now())
  on conflict(user_id) do update set preferences=excluded.preferences,
    show_online=excluded.show_online,updated_at=pg_catalog.now();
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
  where pg_catalog.btrim(pg_catalog.coalesce(nullif(p.city,''),p.nearby_current_city,'')) <> ''
    and not exists (
      select 1 from private.discovery_city_state_aliases a
      where (not a.requires_context and pg_catalog.position(' '||a.normalized_alias||' ' in
          ' '||private.normalize_discovery_city(pg_catalog.coalesce(nullif(p.city,''),p.nearby_current_city,''))||' ')>0)
         or (a.requires_context
          and pg_catalog.position(' '||a.normalized_alias||' ' in
          ' '||private.normalize_discovery_city(pg_catalog.coalesce(nullif(p.city,''),p.nearby_current_city,''))||' ')>0
          and exists(select 1 from unnest(a.context_terms) t(term)
            where pg_catalog.position(' '||private.normalize_discovery_city(t.term)||' ' in
            ' '||private.normalize_discovery_city(pg_catalog.coalesce(nullif(p.city,''),p.nearby_current_city,''))||' ')>0))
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
