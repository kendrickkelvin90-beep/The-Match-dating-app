-- Align the database photo-position limit with the app's seven-photo limit.
-- Existing rows remain unchanged; current positions are all within 0..4.
ALTER TABLE public.profile_photos
  DROP CONSTRAINT IF EXISTS profile_photos_position_check;

ALTER TABLE public.profile_photos
  ADD CONSTRAINT profile_photos_position_check
  CHECK (position >= 0 AND position <= 6);
