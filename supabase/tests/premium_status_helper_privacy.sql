begin;

do $test$
declare
  v_viewer uuid := '10000000-0000-0000-0000-000000000001';
  v_partner uuid := '10000000-0000-0000-0000-000000000002';
  v_unrelated uuid := '10000000-0000-0000-0000-000000000003';
  v_result boolean;
  v_policy_count integer;
begin
  if has_function_privilege('authenticated','public.is_match_premium(uuid)','EXECUTE') then
    raise exception 'Authenticated can still call public premium-status RPC';
  end if;
  if has_function_privilege('anon','public.is_match_premium(uuid)','EXECUTE') then
    raise exception 'Anonymous can call public premium-status RPC';
  end if;
  if not has_function_privilege('service_role','public.is_match_premium(uuid)','EXECUTE') then
    raise exception 'Service role lost trusted premium-status access';
  end if;
  if not has_function_privilege('authenticated','private.is_match_premium(uuid)','EXECUTE') then
    raise exception 'Authenticated RLS policy cannot execute private helper';
  end if;
  if has_function_privilege('anon','private.is_match_premium(uuid)','EXECUTE') then
    raise exception 'Anonymous can execute private premium-status helper';
  end if;

  if not exists (
    select 1 from pg_proc p
    where p.oid = 'private.is_match_premium(uuid)'::regprocedure
      and p.prosecdef
      and coalesce(array_to_string(p.proconfig,','),'') like '%search_path=%'
  ) then
    raise exception 'Private helper is missing SECURITY DEFINER or fixed search_path';
  end if;

  select count(*) into v_policy_count
  from pg_policies
  where (schemaname='public' and tablename in ('chat_media','likes','messages')
         or schemaname='storage' and tablename='objects')
    and coalesce(qual,'') || coalesce(with_check,'') ilike '%private.is_match_premium%';
  if v_policy_count <> 5 then
    raise exception 'Expected five policies to use the private helper, found %',v_policy_count;
  end if;

  insert into public.premium_memberships(user_id,premium_until)
  values(v_partner,pg_catalog.now()+interval '30 days'),
        (v_viewer,pg_catalog.now()+interval '30 days');

  perform set_config('request.jwt.claim.sub',v_viewer::text,true);
  select private.is_match_premium(v_viewer) into v_result;
  if v_result is distinct from true then
    raise exception 'Member cannot check their own Premium status';
  end if;

  select private.is_match_premium(v_partner) into v_result;
  if v_result is distinct from false then
    raise exception 'Member can probe an unrelated member Premium status';
  end if;

  insert into public.chat_media(sender_id,receiver_id,storage_path,view_once)
  values(v_partner,v_viewer,'test/conversation-media',false);

  select private.is_match_premium(v_partner) into v_result;
  if v_result is distinct from true then
    raise exception 'Conversation participant cannot check sender Premium status for RLS';
  end if;

  select private.is_match_premium(v_unrelated) into v_result;
  if v_result is distinct from false then
    raise exception 'Unrelated member Premium status was exposed';
  end if;
end
$test$;

rollback;
