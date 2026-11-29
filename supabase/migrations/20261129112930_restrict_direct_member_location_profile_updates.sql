revoke update (
  latitude,
  longitude,
  location_sharing,
  location_updated_at,
  nearby_latitude,
  nearby_longitude,
  nearby_location_updated_at,
  nearby_current_city,
  nearby_current_state
) on table public.profiles from authenticated, anon;
