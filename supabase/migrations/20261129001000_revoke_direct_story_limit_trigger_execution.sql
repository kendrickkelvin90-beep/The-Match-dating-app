-- This is a trigger-only function; authenticated clients must not invoke it as an RPC.
revoke all on function public.enforce_story_upload_limit() from public, anon, authenticated;