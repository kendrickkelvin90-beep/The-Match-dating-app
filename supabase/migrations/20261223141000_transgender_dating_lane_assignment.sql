-- Keep transgender members in the lane that matches their gender identity
-- and the gender they choose to date. Trans status by itself never assigns a lane.
-- This central private helper is used by Discover, Nearby, Stories, Events,
-- profile interaction checks, and same-lane enforcement.

create or replace function private.member_dating_community(p_user_id uuid)
returns text
language sql
stable
security definer
set search_path to ''
as $function$
  select
    case
      -- Explicit single-gender dating preferences for trans men and trans women
      -- take precedence over legacy orientation-derived assignments.
      when normalized.gender_identity in ('trans man', 'transgender man', 'trans woman', 'transgender woman')
        and normalized.interested_in in (
          'both', 'both men and women', 'men and women', 'all genders',
          'all', 'everyone', 'men, women', 'women and men'
        ) then 'lgbtq'
      when normalized.gender_identity in ('trans man', 'transgender man')
        and normalized.interested_in in ('women', 'woman') then 'straight'
      when normalized.gender_identity in ('trans man', 'transgender man')
        and normalized.interested_in in ('men', 'man') then 'lgbtq'
      when normalized.gender_identity in ('trans woman', 'transgender woman')
        and normalized.interested_in in ('men', 'man') then 'straight'
      when normalized.gender_identity in ('trans woman', 'transgender woman')
        and normalized.interested_in in ('women', 'woman') then 'lgbtq'

      -- For all other cases, preserve the member's explicit private orientation.
      when normalized.orientation in (
        'straight / heterosexual',
        'straight',
        'heterosexual',
        'heterosexual / straight',
        'hetero'
      ) then 'straight'
      when normalized.orientation is not null
        and normalized.orientation not in (
          'prefer not to say',
          'prefer not to disclose',
          'rather not say',
          'not disclosed',
          'not listed',
          'unknown'
        ) then 'lgbtq'
      when normalized.legacy_community in ('straight', 'lgbtq')
        then normalized.legacy_community

      -- Keep the existing fallback for other gender identities. Do not treat
      -- trans man, trans woman, or generic transgender alone as a queer signal.
      when normalized.gender_identity in (
        'genderqueer', 'non-binary', 'nonbinary', 'agender',
        'genderfluid', 'gender fluid', 'homme'
      ) then 'lgbtq'
      when normalized.gender_identity = 'man'
        and normalized.interested_in in (
          'men', 'all genders', 'men and women',
          'both men and women', 'tous les genres'
        ) then 'lgbtq'
      when normalized.gender_identity = 'woman'
        and normalized.interested_in in (
          'women', 'all genders', 'men and women',
          'both men and women', 'tous les genres'
        ) then 'lgbtq'
      when normalized.gender_identity = 'man'
        and normalized.interested_in in ('women', 'woman') then 'straight'
      when normalized.gender_identity = 'woman'
        and normalized.interested_in in ('men', 'man') then 'straight'
      else null
    end
  from public.profiles profile
  left join public.member_onboarding onboarding
    on onboarding.user_id = profile.id
  cross join lateral (
    select
      lower(btrim(coalesce(onboarding.answers ->> 'gender_identity', profile.gender_identity, ''))) as gender_identity,
      lower(btrim(coalesce(onboarding.answers ->> 'interested_in', profile.interested_in, ''))) as interested_in,
      nullif(lower(btrim(coalesce(onboarding.answers ->> 'sexual_orientation', ''))), '') as orientation,
      lower(btrim(coalesce(onboarding.answers ->> 'dating_community', ''))) as legacy_community
  ) normalized
  where profile.id = p_user_id;
$function$;
