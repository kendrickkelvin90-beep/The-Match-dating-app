-- These member-interaction tables are used only by authenticated member sessions.
-- Advertiser tables retain their separate anon-role JWT access policies.
revoke all privileges on table
  public.call_sessions,
  public.profile_passes,
  public.referral_codes,
  public.referral_rewards,
  public.referrals,
  public.stories,
  public.story_reactions,
  public.story_views
from anon;