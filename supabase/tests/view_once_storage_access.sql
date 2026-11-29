-- Verify recipients cannot create their own Storage access path
-- for View Once media, whether unopened or already claimed.
\set ON_ERROR_STOP on

set role authenticated;
select set_config('request.jwt.claim.sub','00000000-0000-4000-8000-000000000002',false);

select public.test_assert(
  (select count(*) = 0 from storage.objects
   where bucket_id='chat-media'
     and name='00000000-0000-4000-8000-000000000001/unopened.jpg'),
  'recipient must not directly read unopened View Once objects'
);
select public.test_assert(
  (select count(*) = 0 from storage.objects
   where bucket_id='chat-media'
     and name='00000000-0000-4000-8000-000000000001/once.jpg'),
  'recipient must not directly read already-claimed View Once objects'
);
select public.test_assert(
  (select count(*) = 1 from storage.objects
   where bucket_id='chat-media'
     and name='00000000-0000-4000-8000-000000000001/regular.jpg'),
  'recipient must retain access to ordinary chat media'
);

reset role;
set role authenticated;
select set_config('request.jwt.claim.sub','00000000-0000-4000-8000-000000000001',false);
select public.test_assert(
  (select count(*) = 1 from storage.objects
   where bucket_id='chat-media'
     and name='00000000-0000-4000-8000-000000000001/unopened.jpg'),
  'sender must retain preview access to unopened View Once media'
);
select public.test_assert(
  (select count(*) = 1 from storage.objects
   where bucket_id='chat-media'
     and name='00000000-0000-4000-8000-000000000001/once.jpg'),
  'sender must retain preview access after receiver claim'
);

reset role;
set role authenticated;
select set_config('request.jwt.claim.sub','00000000-0000-4000-8000-000000000007',false);
select public.test_assert(
  (select count(*) = 0 from storage.objects where bucket_id='chat-media'),
  'unrelated members must not read chat media objects'
);
reset role;

select 'View Once Storage privacy checks passed' as result;
