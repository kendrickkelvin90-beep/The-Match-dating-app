-- Notifications are member-private. Remove broad API privileges and grant only
-- the operations used by the client; row-level policies constrain each row/type.
revoke all privileges on table public.notifications from public, anon, authenticated;
grant select, insert, update on table public.notifications to authenticated;