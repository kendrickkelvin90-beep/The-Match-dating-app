-- Anonymous users do not need direct table privileges for member-only data.
-- RLS remains enabled and authenticated member access is unchanged.
revoke all privileges on table public.likes from anon;
revoke all privileges on table public.premium_memberships from anon;
revoke all privileges on table public.profile_photos from anon;
