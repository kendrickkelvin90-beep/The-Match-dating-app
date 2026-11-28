-- Current profile photo records use private B2 object references.
-- The old Supabase bucket has no active database references; retain its objects
-- but prevent anonymous public reads of legacy media.
update storage.buckets
set public = false
where id = 'profile-photos'
  and public = true;
