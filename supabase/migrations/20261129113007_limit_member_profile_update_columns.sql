revoke update on table public.profiles from authenticated, anon;

grant update (
  display_name,
  gender_identity,
  interested_in,
  bio,
  city,
  avatar_url,
  age,
  sexual_roles,
  gender_presentation,
  discovery_role_preferences,
  profile_paused,
  pronouns,
  discover_visibility,
  updated_at
) on table public.profiles to authenticated;
