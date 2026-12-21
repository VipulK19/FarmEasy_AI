-- Run in a project with a user and at least one listing. Changes roll back.
begin;
select set_config('request.jwt.claim.sub',(select id::text from auth.users order by created_at limit 1),true) is not null;
set local role authenticated;
do $$
declare test_id text;
begin
select id into strict test_id from public.dealer_directory where not exists(select from public.dealer_favourites where dealer=id) limit 1;
insert into public.dealer_favourites(dealer) values(test_id);
if not exists(select from public.dealer_directory d cross join lateral public.nearby_dealers(d.lat,d.lon,5) n
 where d.id=test_id and n.id=test_id and n.favourite and n.metres<0.1) then raise exception 'missing favourite'; end if;
begin
insert into public.dealer_favourites(owner,dealer) values(gen_random_uuid(),test_id);
raise exception 'cross-owner accepted';
exception when insufficient_privilege then null; end;
perform public.rate_dealer(test_id,3);
perform public.rate_dealer(test_id,5);
if not exists(select from public.dealer_directory d cross join lateral public.nearby_dealers_v2(d.lat,d.lon,5) n
 where d.id=test_id and n.id=test_id and n.my_stars=5 and n.votes>=1 and n.community_rating between 1 and 5)
 then raise exception 'rating upsert failed'; end if;
begin
perform public.rate_dealer(test_id,6);
raise exception 'invalid score accepted';
exception when check_violation then null; end;
perform set_config('request.jwt.claim.sub',gen_random_uuid()::text,true);
if exists(select from public.dealer_ratings where dealer=test_id) then raise exception 'cross-user rating read';end if;
if exists(select from public.dealer_favourites where dealer=test_id) then raise exception 'cross-user read';end if;
delete from public.dealer_favourites where dealer=test_id;
if found then raise exception 'cross-user delete';end if;
end $$;
select 'ownership checks passed' as result;
rollback;
