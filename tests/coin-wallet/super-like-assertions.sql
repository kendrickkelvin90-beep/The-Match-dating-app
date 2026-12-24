-- Super Like redemption, inventory, notification, and mutual-like tests.
begin;
select set_config('request.jwt.claim.sub','11111111-1111-4111-8111-111111111111',true);
insert into public.coin_wallets(user_id,balance)
values('11111111-1111-4111-8111-111111111111',0)
on conflict(user_id) do nothing;
update public.coin_store_inventory set quantity=0
where user_id='11111111-1111-4111-8111-111111111111'
  and item_code in ('super_like_1','super_like_5');
insert into public.coin_store_inventory(user_id,item_code,quantity)
values('11111111-1111-4111-8111-111111111111','super_like_1',1)
on conflict(user_id,item_code) do update set quantity=excluded.quantity;

do $$
declare v_result jsonb; v_quantity integer;
begin
  v_result := public.send_super_like(
    '22222222-2222-4222-8222-222222222222',
    'super-like-req-001'
  );
  perform public.test_assert((v_result->>'remaining')::integer=0,'one Super Like is consumed');
  perform public.test_assert((v_result->>'matched')::boolean=false,'first Super Like is not falsely matched');
  select quantity into v_quantity from public.coin_store_inventory
  where user_id='11111111-1111-4111-8111-111111111111' and item_code='super_like_1';
  perform public.test_assert(v_quantity=0,'inventory quantity decremented exactly once');
  perform public.test_assert(exists(select 1 from public.likes
    where liker_id='11111111-1111-4111-8111-111111111111'
      and liked_id='22222222-2222-4222-8222-222222222222'),'Super Like also records a normal like');
  perform public.test_assert(exists(select 1 from public.super_likes
    where sender_id='11111111-1111-4111-8111-111111111111'
      and recipient_id='22222222-2222-4222-8222-222222222222'),'Super Like event is recorded');
  perform public.test_assert(exists(select 1 from public.notifications
    where user_id='22222222-2222-4222-8222-222222222222'
      and type='like' and title='You received a Super Like'),'recipient receives a notification');

  v_result := public.send_super_like(
    '22222222-2222-4222-8222-222222222222',
    'super-like-req-001'
  );
  perform public.test_assert((v_result->>'already_processed')::boolean=true,'same request is idempotent');
  select quantity into v_quantity from public.coin_store_inventory
  where user_id='11111111-1111-4111-8111-111111111111' and item_code='super_like_1';
  perform public.test_assert(v_quantity=0,'idempotent retry does not consume another item');
end
$$;

-- Verify the larger Super Like pack is consumable and mutual likes are detected.
insert into public.likes(liker_id,liked_id)
values('11111111-1111-4111-8111-111111111111','33333333-3333-4333-8333-333333333333');
update public.coin_store_inventory set quantity=0
where user_id='33333333-3333-4333-8333-333333333333'
  and item_code in ('super_like_1','super_like_5');
insert into public.coin_store_inventory(user_id,item_code,quantity)
values('33333333-3333-4333-8333-333333333333','super_like_5',2)
on conflict(user_id,item_code) do update set quantity=excluded.quantity;
select set_config('request.jwt.claim.sub','33333333-3333-4333-8333-333333333333',true);

do $$
declare v_result jsonb; v_quantity integer;
begin
  v_result := public.send_super_like(
    '11111111-1111-4111-8111-111111111111',
    'super-like-req-002'
  );
  perform public.test_assert((v_result->>'remaining')::integer=9,'one send leaves nine Super Likes across the remaining pack and singles');
  perform public.test_assert((v_result->>'matched')::boolean=true,'mutual likes are detected');
  select quantity into v_quantity from public.coin_store_inventory
  where user_id='33333333-3333-4333-8333-333333333333' and item_code='super_like_5';
  perform public.test_assert(v_quantity=1,'one five-pack is consumed, leaving one five-pack');
  select quantity into v_quantity from public.coin_store_inventory
  where user_id='33333333-3333-4333-8333-333333333333' and item_code='super_like_1';
  perform public.test_assert(v_quantity=4,'the remaining four sends are preserved as single-use inventory');
end
$$;

-- Quarterly is Premium-level for this benefit and must not consume coin inventory.
insert into public.match_plus_memberships(user_id,tier,started_at,expires_at)
values('44444444-4444-4444-8444-444444444444','quarterly',now(),now()+interval '90 days')
on conflict(user_id) do update set tier='quarterly',started_at=excluded.started_at,expires_at=excluded.expires_at;
select set_config('request.jwt.claim.sub','44444444-4444-4444-8444-444444444444',true);
do $premium$
declare v_result jsonb;
begin
  v_result := public.send_super_like('22222222-2222-4222-8222-222222222222','super-like-premium-included');
  perform public.test_assert((v_result->>'premium_used')::boolean=true,'Quarterly includes the Premium-level Super Like entitlement');
  perform public.test_assert((v_result->>'remaining')::integer=0,'included Super Like does not consume coin inventory');
  perform public.test_assert(not exists(select 1 from public.coin_store_inventory where user_id='44444444-4444-4444-8444-444444444444' and item_code in ('super_like_1','super_like_5') and quantity>0),'Premium-level Super Like did not require a coin purchase');
end
$premium$;

select set_config('request.jwt.claim.sub','55555555-5555-4555-8555-555555555555',true);
select public.test_expect_error(
  $select$select public.send_super_like('22222222-2222-4222-8222-222222222222','super-like-no-stock')$select$,
  'NO_SUPER_LIKES'
);
select set_config('request.jwt.claim.sub','44444444-4444-4444-8444-444444444444',true);
select public.test_expect_error(
  $select$select public.send_super_like('44444444-4444-4444-8444-444444444444','super-like-self')$select$,
  'Choose another member'
);
rollback;
