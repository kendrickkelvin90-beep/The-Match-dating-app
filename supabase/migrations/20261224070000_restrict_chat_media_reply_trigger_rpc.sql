-- Trigger-only validation must not be callable as a PostgREST RPC.
-- PostgreSQL invokes trigger functions without requiring callers to hold EXECUTE.
revoke execute on function public.validate_chat_media_reply()
  from public, anon, authenticated;
