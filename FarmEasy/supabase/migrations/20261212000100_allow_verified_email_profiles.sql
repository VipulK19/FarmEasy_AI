alter table public.farmers alter column phone drop not null;

create or replace function public.save_my_profile(
    full_name text, home_state text, home_district text, home_taluka text,
    home_locality text, home_pin text, language text,
    home_latitude double precision, home_longitude double precision
) returns public.farmers
language plpgsql security definer set search_path = ''
as $$
declare
    verified_phone text;
    verified_email text;
    saved public.farmers;
begin
    select case when u.phone_confirmed_at is not null then nullif(u.phone, '') end,
           case when u.email_confirmed_at is not null then nullif(u.email, '') end
      into verified_phone, verified_email
      from auth.users u
     where u.id = auth.uid();
    if verified_phone is null and verified_email is null then
        raise exception 'Verified phone or email required' using errcode = '42501';
    end if;
    if not coalesce(length(trim(full_name)) between 2 and 100
        and length(trim(home_state)) between 1 and 80 and length(trim(home_district)) between 1 and 80
        and length(trim(home_taluka)) between 1 and 80 and length(trim(home_locality)) between 1 and 120
        and home_pin ~ '^[1-9][0-9]{5}$' and language in ('English', 'Hindi', 'Marathi')
        and ((home_latitude is null and home_longitude is null) or
             (home_latitude between -90 and 90 and home_longitude between -180 and 180)), false)
    then
        raise exception 'Invalid profile details' using errcode = '22023';
    end if;
    insert into public.farmers (
        id, name, phone, email, state, district, country, taluka, locality, pin_code, preferred_language,
        latitude, longitude, time_zone
    ) values (
        auth.uid(), trim(full_name), '+' || ltrim(verified_phone, '+'), verified_email, trim(home_state), trim(home_district),
        'India', trim(home_taluka), trim(home_locality), home_pin, language, home_latitude, home_longitude, 'Asia/Kolkata'
    ) on conflict (id) do update set
        name = excluded.name, phone = excluded.phone, email = excluded.email, state = excluded.state, district = excluded.district,
        country = excluded.country, taluka = excluded.taluka, locality = excluded.locality,
        pin_code = excluded.pin_code, preferred_language = excluded.preferred_language,
        latitude = excluded.latitude, longitude = excluded.longitude, time_zone = excluded.time_zone,
        updated_at = now()
    returning * into saved;
    return saved;
end;
$$;

revoke all on function public.save_my_profile(text,text,text,text,text,text,text,double precision,double precision)
from public, anon;
grant execute on function public.save_my_profile(text,text,text,text,text,text,text,double precision,double precision)
to authenticated;
