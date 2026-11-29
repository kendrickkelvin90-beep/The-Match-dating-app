-- Call lifecycle mutations are handled only by the authenticated voice-call Edge Function.
-- Members need read access for their own call history and incoming-call polling.
revoke insert, update, delete, truncate, references, trigger
  on table public.call_sessions from authenticated;
grant select on table public.call_sessions to authenticated;