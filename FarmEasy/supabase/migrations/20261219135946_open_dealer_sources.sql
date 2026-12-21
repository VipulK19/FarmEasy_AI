alter table public.dealer_directory drop constraint dealer_directory_id_check,
 add constraint dealer_directory_id_check check (id ~ '^(osm:(node|way):[0-9]+|farm:[a-z0-9-]+|overture:[0-9a-f-]{36})$'),
 add column business_page text check (business_page ~ '^https://www[.]facebook[.]com/[0-9]+/?$');
alter policy dealer_public_list on public.dealer_directory
 using(active and (id like 'osm:%' or id like 'overture:%' or verified_at is not null));

create table public.dealer_ratings (
 owner uuid not null default auth.uid() references auth.users on delete cascade,
 dealer text not null references public.dealer_directory on delete cascade,
 stars smallint not null check(stars between 1 and 5),
 primary key(owner,dealer)
);
create index dealer_rating_lookup on public.dealer_ratings(dealer);
alter table public.dealer_ratings enable row level security;
revoke all on public.dealer_ratings from public,anon,authenticated;
grant select,insert,update(stars),delete on public.dealer_ratings to authenticated;
create policy my_dealer_rating on public.dealer_ratings for all to authenticated
 using(owner=(select auth.uid()))
 with check(owner=(select auth.uid()) and exists(select from public.dealer_directory d where d.id=dealer));

create schema if not exists dealer_private;
grant usage on schema dealer_private to authenticated;
create function dealer_private.summary(listing text) returns table(score numeric,votes integer)
language sql stable security definer set search_path='' as $$
 select round(avg(stars),1),count(*)::integer from public.dealer_ratings
 where dealer=listing and exists(select from public.dealer_directory d where d.id=listing and d.active
 and (d.id like 'osm:%' or d.id like 'overture:%' or d.verified_at is not null))
$$;
revoke all on function dealer_private.summary(text) from public,anon;
grant execute on function dealer_private.summary(text) to authenticated;

-- Keep the original API working for installed clients.
create function public.nearby_dealers_v2(latitude double precision,longitude double precision,radius_km integer)
returns table(id text,name text,categories text[],lat double precision,lon double precision,
 address text,phone text,hours text,image text,rating numeric,review_count integer,reviews_url text,
 verified boolean,favourite boolean,metres double precision,business_page text,
 community_rating numeric,votes integer,my_stars smallint)
language sql stable security invoker set search_path='' as $$
 select n.*,d.business_page,s.score,s.votes,r.stars
 from public.nearby_dealers(latitude,longitude,radius_km) n
 join public.dealer_directory d on d.id=n.id
 cross join lateral dealer_private.summary(n.id) s
 left join public.dealer_ratings r on r.dealer=n.id and r.owner=(select auth.uid())
 order by n.metres,n.id
$$;
revoke all on function public.nearby_dealers_v2(double precision,double precision,integer) from public,anon;
grant execute on function public.nearby_dealers_v2(double precision,double precision,integer) to authenticated;
notify pgrst,'reload schema';
create function public.rate_dealer(listing text,score integer) returns void
language sql security invoker set search_path='' as $$
 insert into public.dealer_ratings(dealer,stars) values(listing,score)
 on conflict(owner,dealer) do update set stars=excluded.stars
$$;
revoke all on function public.rate_dealer(text,integer) from public,anon;
grant execute on function public.rate_dealer(text,integer) to authenticated;
