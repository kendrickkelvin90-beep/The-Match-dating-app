-- Allow members to create only their own verification reminder.
-- Suppress repeat reminders for seven days to prevent inbox spam.
begin;

create or replace function private.guard_member_verification_reminder_insert()
returns trigger
language plpgsql
security definer
set search_path = ''
as $function$
begin
  if new.type = 'verification_reminder' then
    if auth.uid() is null or new.user_id <> auth.uid() or new.related_user_id is not null then
      raise exception 'Members may only create their own verification reminder.'
        using errcode = '42501';
    end if;

    if exists (
      select 1
      from public.notifications existing
      where existing.user_id = new.user_id
        and existing.type = 'verification_reminder'
        and existing.created_at > now() - interval '7 days'
    ) then
      return null;
    end if;
  end if;
  return new;
end;
$function$;

revoke all on function private.guard_member_verification_reminder_insert() from public, anon, authenticated;

drop trigger if exists guard_member_verification_reminder_insert on public.notifications;
create trigger guard_member_verification_reminder_insert
before insert on public.notifications
for each row execute function private.guard_member_verification_reminder_insert();

drop policy if exists members_create_own_verification_reminders on public.notifications;
create policy members_create_own_verification_reminders
on public.notifications
for insert
to authenticated
with check (
  user_id = auth.uid()
  and type = 'verification_reminder'
  and related_user_id is null
  and action_url is null
  and action_label is null
);

commit;