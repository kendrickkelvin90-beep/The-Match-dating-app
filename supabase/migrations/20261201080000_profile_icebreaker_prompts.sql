-- Optional profile icebreakers. Answers are private unless profile-extra sharing is enabled.
begin;

alter table public.member_dating_details
  add column if not exists profile_prompts jsonb not null default '[]'::jsonb;

alter table public.member_dating_details
  add constraint member_dating_details_profile_prompts_array_check
  check (jsonb_typeof(profile_prompts) = 'array' and jsonb_array_length(profile_prompts) <= 3);

create or replace function private.validate_member_profile_prompts()
returns trigger
language plpgsql
set search_path = ''
as $function$
declare
  item jsonb;
  prompt_key text;
  answer_text text;
  seen_keys text[] := '{}'::text[];
  allowed_keys text[] := array[
    'perfect_sunday',
    'small_joy',
    'talk_for_hours',
    'win_me_over',
    'current_goal',
    'ideal_first_hangout',
    'surprising_fact',
    'comfort_food',
    'never_skip_song',
    'value_most'
  ];
begin
  if jsonb_typeof(new.profile_prompts) <> 'array'
     or jsonb_array_length(new.profile_prompts) > 3 then
    raise exception 'Choose up to three profile prompts' using errcode = '22023';
  end if;

  for item in select value from jsonb_array_elements(new.profile_prompts)
  loop
    if jsonb_typeof(item) <> 'object' then
      raise exception 'Each profile prompt must be an object' using errcode = '22023';
    end if;
    prompt_key := item ->> 'id';
    answer_text := btrim(coalesce(item ->> 'answer', ''));
    if prompt_key is null or not (prompt_key = any(allowed_keys)) then
      raise exception 'Choose a supported profile prompt' using errcode = '22023';
    end if;
    if prompt_key = any(seen_keys) then
      raise exception 'A profile prompt can only be selected once' using errcode = '22023';
    end if;
    if char_length(answer_text) < 1 or char_length(answer_text) > 200 then
      raise exception 'Each profile prompt answer must be 1 to 200 characters' using errcode = '22023';
    end if;
    seen_keys := array_append(seen_keys, prompt_key);
  end loop;

  new.profile_prompts := coalesce(new.profile_prompts, '[]'::jsonb);
  return new;
end;
$function$;

drop trigger if exists validate_member_profile_prompts on public.member_dating_details;
create trigger validate_member_profile_prompts
  before insert or update of profile_prompts on public.member_dating_details
  for each row execute function private.validate_member_profile_prompts();

drop function if exists public.get_shared_profile_extras(uuid[]);
create function public.get_shared_profile_extras(p_user_ids uuid[])
returns table(
  user_id uuid,
  relationship_intention text,
  communication_style text,
  languages text[],
  education_level text,
  occupation text,
  favorite_music text,
  favorite_movies text,
  favorite_food text,
  profile_prompts jsonb
)
language plpgsql
stable
security definer
set search_path = ''
as $function$
begin
  if auth.uid() is null then
    raise exception 'Authentication required' using errcode = '28000';
  end if;
  if coalesce(cardinality(p_user_ids), 0) > 100 then
    raise exception 'A maximum of 100 member IDs can be requested' using errcode = '22023';
  end if;

  return query
  with currently_visible as (
    select shared.user_id
    from public.get_shared_dating_details(p_user_ids) shared
  )
  select d.user_id, d.relationship_intention, d.communication_style,
         d.languages, d.education_level, d.occupation,
         d.favorite_music, d.favorite_movies, d.favorite_food,
         d.profile_prompts
  from public.member_dating_details d
  join currently_visible visible on visible.user_id = d.user_id
  where d.user_id = any(coalesce(p_user_ids, '{}'::uuid[]))
    and d.share_profile_extras;
end;
$function$;

revoke all on function public.get_shared_profile_extras(uuid[]) from public, anon;
grant execute on function public.get_shared_profile_extras(uuid[]) to authenticated;

comment on column public.member_dating_details.profile_prompts is
  'Up to three optional icebreaker prompt answers; shared only through get_shared_profile_extras when the member opts in.';

commit;
