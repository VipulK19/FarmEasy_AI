create extension if not exists postgis with schema extensions;
create table public.dealer_directory (
 id text primary key check (id ~ '^(osm:(node|way):[0-9]+|farm:[a-z0-9-]+)$'),
 name text not null check (length(trim(name))>0),
 categories text[] not null check (cardinality(categories)>0 and categories <@ array['seed','fertilizer','pesticide','equipment','tractor','irrigation','nursery','service']),
 lat double precision not null check(lat between -90 and 90),
 lon double precision not null check(lon between -180 and 180),
 position extensions.geography(point,4326) generated always as
   (extensions.st_setsrid(extensions.st_makepoint(lon,lat),4326)::extensions.geography) stored,
 address text not null default '',phone text not null default '',hours text not null default '',
 image text check(image like 'https://%'), rating numeric check(rating between 1 and 5),
 review_count integer check(review_count>0),reviews_url text check(reviews_url like 'https://%'),
 verified_at timestamptz check(verified_at is null or id like 'farm:%'),
 active boolean not null default true, updated_at timestamptz not null default now()
);
create index dealer_geo on public.dealer_directory using gist(position);
create table public.dealer_favourites (
 owner uuid not null default auth.uid() references auth.users(id) on delete cascade,
 dealer text not null references public.dealer_directory(id) on delete cascade,
 primary key(owner,dealer)
);
create index favourite_dealer on public.dealer_favourites(dealer);
alter table public.dealer_directory enable row level security;
alter table public.dealer_favourites enable row level security;
revoke all on public.dealer_directory,public.dealer_favourites from public,anon,authenticated;
grant select on public.dealer_directory to authenticated;
grant select,insert,delete on public.dealer_favourites to authenticated;
grant all on public.dealer_directory,public.dealer_favourites to service_role;
create policy dealer_public_list on public.dealer_directory for select to authenticated
 using(active and (id like 'osm:%' or verified_at is not null));
create policy favourite_list on public.dealer_favourites for select to authenticated using(owner=(select auth.uid()));
create policy favourite_remove on public.dealer_favourites for delete to authenticated using(owner=(select auth.uid()));
create policy favourite_save on public.dealer_favourites for insert to authenticated
 with check(owner=(select auth.uid()) and exists(select from public.dealer_directory d where d.id=dealer));
create function public.nearby_dealers(latitude double precision,longitude double precision,radius_km integer)
returns table (id text,name text,categories text[],lat double precision,lon double precision,
 address text,phone text,hours text,image text,rating numeric,review_count integer,reviews_url text,
 verified boolean,favourite boolean,metres double precision)
language sql stable security invoker set search_path='' as $$
 with origin as (
   select extensions.st_setsrid(extensions.st_makepoint(longitude,latitude),4326)::extensions.geography as point
   where latitude between -90 and 90 and longitude between -180 and 180 and radius_km in (5,10,20,50,100)
 )
 select d.id,d.name,d.categories,d.lat,d.lon,d.address,d.phone,d.hours,d.image,d.rating,d.review_count,d.reviews_url,
 d.verified_at is not null,f.dealer is not null,extensions.st_distance(d.position,o.point) as metres
 from origin o join public.dealer_directory d on extensions.st_dwithin(d.position,o.point,radius_km*1000+100)
 left join public.dealer_favourites f on f.dealer=d.id and f.owner=(select auth.uid())
 order by metres,d.id limit 1000
$$;
revoke all on function public.nearby_dealers(double precision,double precision,integer) from public,anon;
grant execute on function public.nearby_dealers(double precision,double precision,integer) to authenticated;
