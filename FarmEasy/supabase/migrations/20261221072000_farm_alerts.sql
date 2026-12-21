-- One-use dispatch tickets. No API key or order content is placed in pg_net.
create extension if not exists pg_net;
create schema if not exists farm_alerts;
revoke all on schema farm_alerts from public,anon,authenticated;
create table farm_alerts.devices (
  token text primary key, owner_id uuid not null references auth.users(id) on delete cascade,
  language text not null, updated timestamptz not null default now()
);
create index alert_owner on farm_alerts.devices(owner_id);
create table farm_alerts.jobs (
  ticket uuid primary key default gen_random_uuid(), uid uuid, created timestamptz default now()
);
create table farm_alerts.feeds (publisher text primary key, published bigint not null);
revoke all on all tables in schema farm_alerts from public, anon, authenticated;

create function public.register_farm_device(device_token text,lang text)
returns void language plpgsql security definer set search_path='' as $$
declare u uuid := auth.uid();
begin
 if u is null or device_token is null or length(device_token) not between 40 and 4096
    or lang not in ('English','Hindi','Marathi') then raise exception 'Invalid device'; end if;
 perform pg_advisory_xact_lock(hashtextextended(u::text,0));
 insert into farm_alerts.devices(token,owner_id,language) values(device_token,u,lang)
 on conflict(token) do update set owner_id=u,language=lang,updated=now();
 delete from farm_alerts.devices where owner_id=u and token in
   (select token from farm_alerts.devices where owner_id=u order by updated desc offset 8);
end $$;
revoke all on function public.register_farm_device(text,text) from public,anon;
grant execute on function public.register_farm_device(text,text) to authenticated;

create function farm_alerts.dispatch(target uuid) returns void language plpgsql security definer set search_path='' as $$
declare job uuid;
begin
 if not exists(select from farm_alerts.devices where (target is null or owner_id=target) and updated>now()-interval '60 days') then return; end if;
 insert into farm_alerts.jobs(uid) values(target) returning ticket into job;
 perform net.http_post(url:='https://puadezkudvyyqpozsxkm.supabase.co/functions/v1/farm-alerts',
    headers:=jsonb_build_object('Content-Type','application/json','Authorization','Bearer '||
      (select decrypted_secret from vault.decrypted_secrets where name='farm_alerts_anon_jwt')),
    body:=jsonb_build_object('ticket',job),timeout_milliseconds:=55000);
exception when others then
 raise warning 'Push enqueue unavailable';
end $$;
create function farm_alerts.order_event() returns trigger language plpgsql security definer set search_path='' as $$
begin perform farm_alerts.dispatch(new.recipient); return new; end $$;
create trigger farm_push_notice after insert on public.market_notices for each row execute function farm_alerts.order_event();
revoke all on all functions in schema farm_alerts from public,anon,authenticated;

create function public.claim_farm_push(job uuid) returns jsonb language plpgsql security definer set search_path='' as $$
declare target uuid;
begin
 delete from farm_alerts.jobs where ticket=job and created>now()-interval '5 minutes' returning uid into target;
 if not found then return null; end if;
 return jsonb_build_object('news',target is null,'devices',coalesce((select jsonb_agg(jsonb_build_object('token',token,'lang',language))
 from farm_alerts.devices where (target is null or owner_id=target) and updated>now()-interval '60 days'),'[]'::jsonb));
end $$;
create function public.record_farm_feed(source text,stamp bigint) returns boolean language plpgsql security definer set search_path='' as $$
declare prior bigint;
begin
 perform pg_advisory_xact_lock(hashtextextended(source,1));
 select published into prior from farm_alerts.feeds where publisher=source;
 insert into farm_alerts.feeds values(source,stamp)
 on conflict(publisher) do update set published=greatest(excluded.published,farm_alerts.feeds.published);
 return prior is not null and stamp>prior;
end $$;
revoke all on function public.claim_farm_push(uuid),public.record_farm_feed(text,bigint) from public,anon,authenticated;
grant execute on function public.claim_farm_push(uuid),public.record_farm_feed(text,bigint) to service_role;
select cron.schedule('farm-news-update','*/15 * * * *',
  $$delete from farm_alerts.jobs where created<now()-interval '10 minutes';
    delete from farm_alerts.devices where updated<now()-interval '60 days';
    select farm_alerts.dispatch(null);$$);
