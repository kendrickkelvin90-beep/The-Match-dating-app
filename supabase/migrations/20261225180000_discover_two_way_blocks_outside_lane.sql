-- Phase 1 safety fix: enforce two-way blocks regardless of dating-lane assignment.
-- Based on the discover_profiles_secure definition in 20261224010000_discovery_filters_preferences_and_city_aliases.sql.
begin;
CREATE OR REPLACE FUNCTION public.discover_profiles_secure(p_max_distance_km double precision DEFAULT 20050, p_min_age integer DEFAULT 18, p_max_age integer DEFAULT 79, p_city text DEFAULT NULL::text)
 RETURNS TABLE(id uuid, display_name text, age smallint, gender_identity text, interested_in text, bio text, city text, is_verified boolean, sexual_roles text[], verification_level text, distance_km double precision)
 LANGUAGE sql
 STABLE SECURITY DEFINER
 SET search_path TO ''
AS $function$
  select
    p.id,
    p.display_name,
    p.age,
    p.gender_identity,
    p.interested_in,
    p.bio,
    p.city,
    p.is_verified,
    p.sexual_roles,
    p.verification_level,
    case
      when coalesce(my_loc.discovery_sharing, false)
        and my_loc.discovery_latitude is not null
        and my_loc.discovery_longitude is not null
        and coalesce(other_loc.discovery_sharing, false)
        and other_loc.discovery_latitude is not null
        and other_loc.discovery_longitude is not null
      then public.calculate_distance_km(
        my_loc.discovery_latitude,
        my_loc.discovery_longitude,
        other_loc.discovery_latitude,
        other_loc.discovery_longitude
      )
      else null
    end as distance_km
  from public.profiles p
  left join private.profile_locations my_loc on my_loc.user_id = auth.uid()
  left join private.profile_locations other_loc on other_loc.user_id = p.id
  where auth.uid() is not null
    and private.enforce_discover_online_premium()
    and p.id <> auth.uid() AND coalesce(p.moderation_status, 'active') <> 'pending_review'
    and public.is_match_profile_complete(auth.uid())
    and public.is_match_profile_complete(p.id)
    and (
      select pg_catalog.count(*)
      from public.profile_photos viewer_photo
      where viewer_photo.user_id = auth.uid()
    ) >= 2
    and (
      select pg_catalog.count(*)
      from public.profile_photos candidate_photo
      where candidate_photo.user_id = p.id
    ) >= 2
    and coalesce(p.profile_paused, false) is false
    and coalesce(p.discover_visibility, 'everyone') = 'everyone'
    and private.member_dating_community(auth.uid()) is not null
    and ((private.member_dating_community(p.id) = private.member_dating_community(auth.uid()) or private.member_can_discover_across_lanes_fast(auth.uid(), p.id))
      or private.member_dating_community(p.id) is null)
    and (
      private.member_dating_community(p.id) is null
      or not exists (
        select 1
        from public.member_moderation moderation
        where moderation.user_id in (auth.uid(), p.id)
          and (
            moderation.status = 'banned'
            or (
              moderation.status = 'suspended'
              and moderation.expires_at > pg_catalog.now()
            )
          )
      )
    )
    and not exists (
      select 1
      from public.member_blocks block_record
      where (block_record.blocker_id = auth.uid() and block_record.blocked_id = p.id)
         or (block_record.blocker_id = p.id and block_record.blocked_id = auth.uid())
    )
    and exists (
      select 1
      from public.profiles viewer
      where viewer.id = auth.uid()
        and private.match_preference_accepts_gender(viewer.interested_in, p.gender_identity)
        and private.match_preference_accepts_gender(p.interested_in, viewer.gender_identity)
        and private.member_meets_partner_preferences(viewer.id, p.id)
        and private.member_meets_partner_preferences(p.id, viewer.id)
    )
    and p.age is not null
    and p.age between greatest(18, coalesce(p_min_age, 18))
      and least(
        case
          when exists (
            select 1
            from public.premium_memberships membership
            where membership.user_id = auth.uid()
              and membership.premium_until > pg_catalog.now()
          ) or exists (
            select 1
            from public.match_plus_memberships match_plus
            where match_plus.user_id = auth.uid()
              and match_plus.tier in ('quarterly', 'annual')
              and match_plus.expires_at > pg_catalog.now()
          ) then 99 else 79
        end,
        greatest(coalesce(p_min_age, 18), coalesce(p_max_age, 79))
      )
    and (
      nullif(btrim(coalesce(p_city, '')), '') is null
      or (
        exists (
          select 1
          from private.discovery_city_state_aliases selected
          where selected.normalized_alias = private.normalize_discovery_city(p_city)
            and (
              private.normalize_discovery_city(p_city) = private.normalize_discovery_city(selected.state_name)
              or private.normalize_discovery_city(p_city) = private.normalize_discovery_city(selected.state_name) || ' state'
              or (selected.state_name = 'Abuja FCT' and private.normalize_discovery_city(p_city) in ('abuja','fct','abuja fct'))
            )
            and (
              private.normalize_discovery_city(coalesce(p.nearby_current_state,'')) in (
                private.normalize_discovery_city(selected.state_name),
                private.normalize_discovery_city(selected.state_name) || ' state'
              )
              or exists (
                select 1 from private.discovery_city_state_aliases candidate_alias
                where candidate_alias.state_name = selected.state_name
                  and private.discovery_city_matches_alias(coalesce(p.city,''),candidate_alias.normalized_alias)
              )
              or exists (
                select 1 from private.discovery_city_state_aliases candidate_alias
                where candidate_alias.state_name = selected.state_name
                  and private.discovery_city_matches_alias(coalesce(p.nearby_current_city,''),candidate_alias.normalized_alias)
              )
            )
        )
        or (
          private.discovery_city_matches_alias(coalesce(p.city,''),private.normalize_discovery_city(p_city))
          or private.discovery_city_matches_alias(coalesce(p.nearby_current_city,''),private.normalize_discovery_city(p_city))
          or private.normalize_discovery_city(coalesce(p.nearby_current_state,'')) = private.normalize_discovery_city(p_city)
        )
        or exists (
          select 1 from private.discovery_city_state_aliases state_alias
          where private.normalize_discovery_city(p_city) = private.normalize_discovery_city(state_alias.state_name) || ' state'
            and (
              private.normalize_discovery_city(coalesce(p.nearby_current_state,'')) in (
                private.normalize_discovery_city(state_alias.state_name),
                private.normalize_discovery_city(state_alias.state_name) || ' state'
              )
              or exists (
                select 1 from private.discovery_city_state_aliases candidate_alias
                where candidate_alias.state_name=state_alias.state_name
                  and private.discovery_city_matches_alias(coalesce(p.city,''),candidate_alias.normalized_alias)
              )
              or exists (
                select 1 from private.discovery_city_state_aliases candidate_alias
                where candidate_alias.state_name=state_alias.state_name
                  and private.discovery_city_matches_alias(coalesce(p.nearby_current_city,''),candidate_alias.normalized_alias)
              )
            )
        )
      )
    )
    and (
      coalesce((select prefs.preferences ->> 'onlineNow' from private.discover_preferences prefs where prefs.user_id=auth.uid()),'false') <> 'true'
      or (
        coalesce((select candidate_prefs.show_online from private.discover_preferences candidate_prefs where candidate_prefs.user_id=p.id),true)
        and exists (
          select 1 from private.member_activity_state activity
          where activity.user_id=p.id
            and activity.last_seen_at >= pg_catalog.now() - interval '5 minutes'
        )
      )
    )
    and (
      coalesce(p_max_distance_km,20050) >= 20050
      or (
        coalesce(my_loc.discovery_sharing,false)
        and my_loc.discovery_latitude is not null
        and my_loc.discovery_longitude is not null
        and coalesce(other_loc.discovery_sharing,false)
        and other_loc.discovery_latitude is not null
        and other_loc.discovery_longitude is not null
        and public.calculate_distance_km(
          my_loc.discovery_latitude,my_loc.discovery_longitude,
          other_loc.discovery_latitude,other_loc.discovery_longitude
        ) <= greatest(1,least(p_max_distance_km,20050))
      )
    );
$function$;
commit;
