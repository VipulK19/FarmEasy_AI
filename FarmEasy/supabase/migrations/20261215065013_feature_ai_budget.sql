-- One row per successful or pending operation. No prompts, photos, audio or provider keys.
create schema if not exists farmeasy_private;
revoke all on schema farmeasy_private from public, anon;
grant usage on schema farmeasy_private to authenticated;

create table farmeasy_private.ai_tickets (
    owner_id uuid not null references auth.users(id) on delete cascade,
    ticket uuid not null,
    feature text not null check (feature in ('chat','crop','voice','recommendations','speech')),
    created_at timestamptz not null default now(),
    primary key(owner_id, ticket)
);
create index ai_tickets_window on farmeasy_private.ai_tickets(owner_id,created_at);
alter table farmeasy_private.ai_tickets enable row level security;
revoke all on farmeasy_private.ai_tickets from public, anon, authenticated;

create function farmeasy_private.ai_budget(ticket uuid, feature text, refund boolean)
returns text language plpgsql security definer set search_path = '' as $$
declare
    caller uuid := auth.uid();
    max_hour int := case feature when 'chat' then 60 when 'crop' then 30
        when 'voice' then 40 when 'recommendations' then 10 when 'speech' then 40 end;
    start_hour timestamptz := date_trunc('hour', now(), 'UTC');
    start_day timestamptz := date_trunc('day', now(), 'Asia/Kolkata');
    hourly_count int;
    daily_count int;
begin
    if caller is null or ticket is null or max_hour is null then return 'invalid'; end if;
    perform pg_advisory_xact_lock(hashtextextended(caller::text, 0));
    if refund then
        delete from farmeasy_private.ai_tickets t where t.owner_id = caller
            and t.ticket = $1 and t.feature = $2;
        return 'released';
    end if;
    if not exists (select 1 from public.farmers where id = caller and country is not null)
        then return 'profile'; end if;
    delete from farmeasy_private.ai_tickets t where t.owner_id = caller and t.created_at < least(start_day,start_hour);
    select count(*) filter (where t.feature = $2 and t.created_at >= start_hour),
           count(*) filter (where t.created_at >= start_day and (t.feature = 'speech') = ($2 = 'speech'))
      into hourly_count, daily_count from farmeasy_private.ai_tickets t where t.owner_id = caller;
    if daily_count >= (case when feature = 'speech' then 60 else 120 end) then return 'daily'; end if;
    if hourly_count >= max_hour then return 'hourly'; end if;
    insert into farmeasy_private.ai_tickets(owner_id,ticket,feature) values (caller,$1,$2)
        on conflict do nothing;
    if not found then return 'duplicate'; end if;
    return 'reserved';
end;
$$;
create function public.farmeasy_ai_budget(ticket uuid, feature text, refund boolean)
returns text language sql security invoker set search_path = '' as $$
    select farmeasy_private.ai_budget($1,$2,$3);
$$;
revoke all on function farmeasy_private.ai_budget(uuid,text,boolean), public.farmeasy_ai_budget(uuid,text,boolean) from public, anon;
grant execute on function farmeasy_private.ai_budget(uuid,text,boolean), public.farmeasy_ai_budget(uuid,text,boolean) to authenticated;
