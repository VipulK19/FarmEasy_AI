-- Run with psql -v ON_ERROR_STOP=1 against a disposable Supabase database.
begin;

insert into auth.users(id, aud, role, phone, phone_confirmed_at)
values ('eeeeeeee-1111-1111-1111-111111111111', 'authenticated', 'authenticated', '919001111111', now()),
       ('eeeeeeee-2222-2222-2222-222222222222', 'authenticated', 'authenticated', '919002222222', now());

set local role authenticated;
select set_config('request.jwt.claim.sub', 'eeeeeeee-1111-1111-1111-111111111111', true);
select public.save_my_profile('First Test', 'Maharashtra', 'Kolhapur', 'Karveer', 'Kolhapur',
    '416001', 'English', 16.7, 74.2);
insert into public.farms(id, farmer_id, name, area_in_acres, soil_type, location_name, latitude, longitude)
values ('eeeeeeee-3333-3333-3333-333333333333', auth.uid(), 'First farm', 2, 'Loam', 'Kolhapur', 16.7, 74.2);
insert into public.crops(id, farm_id, crop_name, sowing_date, growth_stage)
values ('eeeeeeee-4444-4444-4444-444444444444', 'eeeeeeee-3333-3333-3333-333333333333',
    'Tomato', current_date, 'Sowing');

do $$
declare i integer;
begin
    for i in 1..20 loop
        if not public.consume_advisory_quota() then raise exception 'quota rejected request %', i; end if;
    end loop;
    if public.consume_advisory_quota() then raise exception 'quota exceeded'; end if;
end $$;

select set_config('request.jwt.claim.sub', 'eeeeeeee-2222-2222-2222-222222222222', true);
select public.save_my_profile('Second Test', 'Maharashtra', 'Kolhapur', 'Karveer', 'Kolhapur',
    '416001', 'Marathi', null, null);

do $$
begin
    if (select count(*) from public.farmers) <> 1 then raise exception 'profile isolation failed'; end if;
    if exists (select 1 from public.farms where id = 'eeeeeeee-3333-3333-3333-333333333333') then
        raise exception 'farm isolation failed';
    end if;
    update public.crops set growth_stage = 'Harvest' where id = 'eeeeeeee-4444-4444-4444-444444444444';
    if found then raise exception 'cross-account crop update allowed'; end if;
    begin
        update public.farmers set phone = 'spoofed' where id = auth.uid();
        raise exception 'direct phone update allowed';
    exception when insufficient_privilege then null;
    end;
    begin
        insert into public.orders(farmer_id, total_amount, delivery_address) values (auth.uid(), 1, 'Test');
        raise exception 'client-authored order allowed';
    exception when insufficient_privilege then null;
    end;
    if not public.consume_advisory_quota() then raise exception 'quota was shared across accounts'; end if;
end $$;
rollback;
