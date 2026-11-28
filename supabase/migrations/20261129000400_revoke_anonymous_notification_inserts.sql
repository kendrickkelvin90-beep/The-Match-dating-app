-- Notifications are private to signed-in members and trusted server functions.
revoke insert on table public.notifications from anon, public;