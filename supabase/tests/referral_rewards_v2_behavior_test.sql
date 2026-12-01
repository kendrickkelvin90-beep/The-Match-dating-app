\set ON_ERROR_STOP on
insert into auth.users(id) values
 ('00000000-0000-0000-0000-000000000001'),
 ('00000000-0000-0000-0000-000000000002'),
 ('00000000-0000-0000-0000-000000000003');
insert into public.referral_codes(user_id,code)
values ('00000000-0000-0000-0000-000000000001','KELVINTEST');
select set_config('request.jwt.claim.sub','00000000-0000-0000-0000-000000000002',false);
select public.apply_referral_code('KELVINTEST');
do $$ begin
 if (select balance from public.coin_wallets where user_id='00000000-0000-0000-0000-000000000002') <> 20 then
  raise exception 'Invitee signup reward was not exactly 20 coins';
 end if;
 if (select count(*) from public.referral_rewards where recipient_id='00000000-0000-0000-0000-000000000002' and reward_key='referral_invitee_signup_20') <> 1 then
  raise exception 'Invitee reward audit record missing or duplicated';
 end if;
end $$;
-- Main photo alone must leave referral pending.
insert into public.profile_photos(user_id,position) values ('00000000-0000-0000-0000-000000000002',0);
do $$ begin
 if (select status from public.referrals where referred_user_id='00000000-0000-0000-0000-000000000002') <> 'pending' then
  raise exception 'Photo-only referral incorrectly qualified';
 end if;
end $$;
-- Meaningful Like completes qualification and grants milestone 1.
insert into public.likes(liker_id,liked_id) values ('00000000-0000-0000-0000-000000000002','00000000-0000-0000-0000-000000000003');
do $$ begin
 if (select status from public.referrals where referred_user_id='00000000-0000-0000-0000-000000000002') <> 'successful' then
  raise exception 'Referral did not qualify after photo + Like';
 end if;
 if (select balance from public.coin_wallets where user_id='00000000-0000-0000-0000-000000000001') <> 10 then
  raise exception 'First milestone did not grant exactly 10 coins';
 end if;
end $$;
-- Reprocessing must not duplicate the milestone.
select private.grant_referral_milestones('00000000-0000-0000-0000-000000000001');
do $$ begin
 if (select balance from public.coin_wallets where user_id='00000000-0000-0000-0000-000000000001') <> 10 then
  raise exception 'Milestone replay duplicated coins';
 end if;
end $$;
