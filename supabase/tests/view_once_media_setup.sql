-- Minimal isolated fixture for the View Once claim migration.
create extension if not exists pgcrypto;
do $roles$
begin
  if not exists(select 1 from pg_roles where rolname='anon') then
    create role anon nologin;
  end if;
  if not exists(select 1 from pg_roles where rolname='authenticated') then
    create role authenticated nologin;
  end if;
end
$roles$;
create schema if not exists auth;
create schema if not exists private;
create schema if not exists storage;
create or replace function auth.uid()
returns uuid language sql stable
as $$ select nullif(current_setting('request.jwt.claim.sub', true),'')::uuid $$;

create table public.chat_media (
  id uuid primary key default gen_random_uuid(),
  sender_id uuid not null,
  receiver_id uuid not null,
  storage_path text not null,
  media_type text not null,
  view_once boolean not null default false,
  opened_at timestamptz,
  created_at timestamptz not null default now()
);
grant select on public.chat_media to authenticated;

create or replace function public.can_interact_with_member(target_user_id uuid)
returns boolean language sql stable security definer set search_path=''
as $fn$ select target_user_id is not null $fn$;

create or replace function public.can_chat_with_member(target_user_id uuid)
returns boolean language sql stable security definer set search_path=''
as $fn$ select target_user_id is not null $fn$;

create table public.test_premium_senders(user_id uuid primary key);
create table storage.objects (
  bucket_id text not null,
  name text not null,
  primary key(bucket_id,name)
);
alter table storage.objects enable row level security;
grant usage on schema storage to authenticated;
grant select on storage.objects to authenticated;
create table public.test_mutual_matches(user_a uuid not null,user_b uuid not null,primary key(user_a,user_b));

create or replace function public.is_match_premium(p_user_id uuid)
returns boolean language sql stable security definer set search_path=''
as $$ select exists(select 1 from public.test_premium_senders where user_id=p_user_id) $$;

create or replace function public.are_users_mutual_matches(p_user_a uuid,p_user_b uuid)
returns boolean language sql stable security definer set search_path=''
as $$ select exists(select 1 from public.test_mutual_matches where (user_a=p_user_a and user_b=p_user_b) or (user_a=p_user_b and user_b=p_user_a)) $$;

create or replace function private.is_match_premium(p_user_id uuid)
returns boolean language sql stable security definer set search_path=''
as $$ select public.is_match_premium(p_user_id) $$;

grant usage on schema auth to authenticated;
grant execute on function auth.uid() to public;
grant execute on function public.can_interact_with_member(uuid) to authenticated;
grant execute on function public.can_chat_with_member(uuid) to authenticated;
grant execute on function public.is_match_premium(uuid) to authenticated;
grant execute on function public.are_users_mutual_matches(uuid,uuid) to authenticated;
grant usage on schema private to authenticated;
grant execute on function private.is_match_premium(uuid) to authenticated;

create policy "Chat participants read chat media objects" on storage.objects
for select to authenticated
using (
  bucket_id='chat-media'
  and exists (
    select 1 from public.chat_media cm
    where cm.storage_path=storage.objects.name
      and (auth.uid()=cm.sender_id or auth.uid()=cm.receiver_id)
      and public.can_chat_with_member(
        case when auth.uid()=cm.sender_id then cm.receiver_id else cm.sender_id end
      )
      and (private.is_match_premium(cm.sender_id) or public.are_users_mutual_matches(cm.sender_id,cm.receiver_id))
      and ((not cm.view_once) or cm.opened_at is null or auth.uid()=cm.sender_id)
  )
);

insert into public.test_premium_senders values ('00000000-0000-4000-8000-000000000001');
insert into public.test_mutual_matches values ('00000000-0000-4000-8000-000000000005','00000000-0000-4000-8000-000000000006');

insert into public.chat_media(id,sender_id,receiver_id,storage_path,media_type,view_once)
values
 ('aaaaaaaa-aaaa-4aaa-8aaa-aaaaaaaaaaaa','00000000-0000-4000-8000-000000000001','00000000-0000-4000-8000-000000000002','00000000-0000-4000-8000-000000000001/once.jpg','image',true),
 ('bbbbbbbb-bbbb-4bbb-8bbb-bbbbbbbbbbbb','00000000-0000-4000-8000-000000000003','00000000-0000-4000-8000-000000000004','00000000-0000-4000-8000-000000000003/blocked.jpg','image',true),
 ('cccccccc-cccc-4ccc-8ccc-cccccccccccc','00000000-0000-4000-8000-000000000005','00000000-0000-4000-8000-000000000006','00000000-0000-4000-8000-000000000005/mutual.jpg','image',true),
 ('dddddddd-dddd-4ddd-8ddd-dddddddddddd','00000000-0000-4000-8000-000000000001','00000000-0000-4000-8000-000000000002','00000000-0000-4000-8000-000000000001/regular.jpg','image',false),
 ('eeeeeeee-eeee-4eee-8eee-eeeeeeeeeeee','00000000-0000-4000-8000-000000000001','00000000-0000-4000-8000-000000000002','00000000-0000-4000-8000-000000000001/unopened.jpg','image',true);

insert into storage.objects(bucket_id,name) values
 ('chat-media','00000000-0000-4000-8000-000000000001/once.jpg'),
 ('chat-media','00000000-0000-4000-8000-000000000003/blocked.jpg'),
 ('chat-media','00000000-0000-4000-8000-000000000005/mutual.jpg'),
 ('chat-media','00000000-0000-4000-8000-000000000001/regular.jpg'),
 ('chat-media','00000000-0000-4000-8000-000000000001/unopened.jpg');

create or replace function public.test_assert(p_condition boolean,p_message text)
returns void language plpgsql
as $$
begin
  if p_condition is distinct from true then
    raise exception 'TEST ASSERTION FAILED: %',p_message;
  end if;
end;
$$;
