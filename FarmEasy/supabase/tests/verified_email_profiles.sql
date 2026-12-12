begin;

insert into auth.users(id, aud, role, email, email_confirmed_at)
values ('eeeeeeee-5555-5555-5555-555555555555', 'authenticated', 'authenticated', 'email-verified@example.test', now()),
       ('eeeeeeee-6666-6666-6666-666666666666', 'authenticated', 'authenticated', 'email-pending@example.test', null);

set local role authenticated;
select set_config('request.jwt.claim.sub', 'eeeeeeee-5555-5555-5555-555555555555', true);
do $$
declare profile public.farmers;
begin
    profile := public.save_my_profile('Email Test', 'Maharashtra', 'Kolhapur', 'Karveer', 'Kolhapur',
        '416001', 'English', null, null);
    if profile.id is distinct from auth.uid() or profile.email is distinct from 'email-verified@example.test'
        or profile.phone is not null then
        raise exception 'Verified email profile did not preserve authenticated identity';
    end if;
end $$;

select set_config('request.jwt.claim.sub', 'eeeeeeee-6666-6666-6666-666666666666', true);
do $$
begin
    perform public.save_my_profile('Pending Test', 'Maharashtra', 'Kolhapur', 'Karveer', 'Kolhapur',
        '416001', 'English', null, null);
    raise exception 'Unverified account unexpectedly saved a profile';
exception when insufficient_privilege then
    if sqlerrm <> 'Verified phone or email required' then raise; end if;
end $$;
rollback;
