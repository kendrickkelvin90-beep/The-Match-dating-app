-- Remove legacy precise coordinates from the broadly readable profiles table.
-- Current discovery/nearby coordinates are stored in private.profile_locations
-- and all location RPCs already read/write that private table.
begin;

update public.profiles
set latitude = null,
    longitude = null,
    nearby_latitude = null,
    nearby_longitude = null
where latitude is not null
   or longitude is not null
   or nearby_latitude is not null
   or nearby_longitude is not null;

commit;