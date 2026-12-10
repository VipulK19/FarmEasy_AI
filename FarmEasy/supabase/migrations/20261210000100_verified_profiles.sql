-- Preserve deployed profiles while adding verified onboarding.
alter table public.farmers
    alter column state drop default,
    alter column district drop default,
    add column if not exists country text,
    add column if not exists taluka text,
    add column if not exists locality text,
    add column if not exists pin_code text,
    add column if not exists latitude double precision,
    add column if not exists longitude double precision,
    add column if not exists time_zone text;

create or replace function public.save_my_profile(
    full_name text, home_state text, home_district text, home_taluka text,
    home_locality text, home_pin text, language text,
    home_latitude double precision, home_longitude double precision
) returns public.farmers
language plpgsql security definer set search_path = ''
as $$
declare
    verified_phone text;
    saved public.farmers;
begin
    select u.phone into verified_phone
      from auth.users u
     where u.id = auth.uid() and u.phone_confirmed_at is not null;
    if verified_phone is null then
        raise exception 'Verified mobile number required' using errcode = '42501';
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
        id, name, phone, state, district, country, taluka, locality, pin_code, preferred_language,
        latitude, longitude, time_zone
    ) values (
        auth.uid(), trim(full_name), '+' || ltrim(verified_phone, '+'), trim(home_state), trim(home_district),
        'India', trim(home_taluka), trim(home_locality), home_pin, language, home_latitude, home_longitude, 'Asia/Kolkata'
    ) on conflict (id) do update set
        name = excluded.name, phone = excluded.phone, state = excluded.state, district = excluded.district,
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
revoke insert, update, delete on public.farmers from anon, authenticated;
grant select on public.farmers to authenticated;
revoke insert, update, delete on public.orders from anon, authenticated;

create policy "Farmers can update own crops" on public.crops for update to authenticated
using (exists (select 1 from public.farms where farms.id = crops.farm_id and farms.farmer_id = auth.uid()))
with check (exists (select 1 from public.farms where farms.id = crops.farm_id and farms.farmer_id = auth.uid()));

alter table public.disease_analyses add column if not exists root_cause text;
-- API grants accompany owner-only RLS, including on projects with restrictive defaults.
revoke all on public.farms, public.crops from anon;
grant select, insert, update, delete on public.farms, public.crops to authenticated;
alter table public.farms
    add constraint farms_coordinates_valid check (latitude between -90 and 90 and longitude between -180 and 180) not valid;
