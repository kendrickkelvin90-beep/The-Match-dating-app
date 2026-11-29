create or replace function private.guard_member_verification_profile_fields()
returns trigger
language plpgsql
set search_path = ''
as $function$
begin
  if (select auth.uid()) is null or coalesce(public.is_match_admin(), false) then
    return new;
  end if;

  if tg_op = 'INSERT' then
    new.is_verified := false;
    new.verification_level := 'none';
    new.verification_grace_started_at := null;
    return new;
  end if;

  if new.is_verified is distinct from old.is_verified
     or new.verification_level is distinct from old.verification_level
     or new.verification_grace_started_at is distinct from old.verification_grace_started_at then
    raise exception 'Verification status can only be changed through the official verification review process'
      using errcode = '42501';
  end if;

  return new;
end;
$function$;

revoke all on function private.guard_member_verification_profile_fields() from public, anon, authenticated, service_role;

drop trigger if exists guard_member_verification_profile_fields on public.profiles;

create trigger guard_member_verification_profile_fields
before insert or update of is_verified, verification_level, verification_grace_started_at
on public.profiles
for each row
execute function private.guard_member_verification_profile_fields();
