-- Internal location timestamps are not part of the member-facing profile API.
revoke select (location_updated_at, nearby_location_updated_at)
  on table public.profiles from authenticated;