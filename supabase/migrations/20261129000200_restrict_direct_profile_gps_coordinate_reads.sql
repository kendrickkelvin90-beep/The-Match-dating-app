-- Keep precise GPS coordinates exclusively in private.profile_locations.
-- Public profile reads remain available for normal profile fields, while the
-- legacy coordinate columns cannot be selected by ordinary authenticated members.
begin;

revoke select on table public.profiles from authenticated;
revoke select (latitude, longitude, nearby_latitude, nearby_longitude)
  on table public.profiles from authenticated;

grant select (
  id,
  display_name,
  gender_identity,
  interested_in,
  bio,
  city,
  avatar_url,
  created_at,
  updated_at,
  age,
  location_sharing,
  is_verified,
  sexual_roles,
  verification_level,
  verification_grace_started_at,
  location_updated_at,
  nearby_location_updated_at,
  nearby_current_city,
  nearby_current_state,
  gender_presentation,
  discovery_role_preferences,
  profile_paused,
  pronouns,
  discover_visibility
) on table public.profiles to authenticated;

commit;
