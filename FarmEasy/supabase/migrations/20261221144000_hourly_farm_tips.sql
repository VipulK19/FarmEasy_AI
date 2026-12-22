-- Only app versions that register a tip limit receive hourly sync hints.
alter table farm_alerts.devices add column tip_limit smallint not null default 0
  check (tip_limit in (0,1,3,6));
create table farm_alerts.tip_limits (
  uid uuid primary key references auth.users(id) on delete cascade,
  last_slot bigint not null, local_day date not null, attempts int not null
);
revoke all on farm_alerts.tip_limits from public,anon,authenticated;
alter table farm_alerts.tip_limits enable row level security;

create function public.set_farm_tip_limit(device_token text, daily_limit int)
returns void language plpgsql security definer set search_path='' as $$
begin
  if daily_limit is null or daily_limit not in (0,1,3,6) then raise exception 'Invalid limit'; end if;
  update farm_alerts.devices set tip_limit=daily_limit
  where owner_id=auth.uid() and token=device_token;
  if not found then raise exception 'Device not registered'; end if;
end $$;
revoke all on function public.set_farm_tip_limit(text,int) from public,anon;
grant execute on function public.set_farm_tip_limit(text,int) to authenticated;

-- Claim once per account per Indian daytime hour, including across device changes.
-- Deliver only to the most recently active device. Never replay missed hours.
create function public.claim_farm_tips() returns jsonb language plpgsql security definer set search_path='' as $$
declare
  local_now timestamp := now() at time zone 'Asia/Kolkata';
  slot bigint := floor((extract(epoch from now())+19800)/3600);
  result jsonb;
begin
  if extract(hour from local_now) not between 8 and 19 or extract(minute from local_now)>=15 then
    return '[]'::jsonb;
  end if;
  with current_devices as materialized (
    select distinct on (owner_id) owner_id, token, tip_limit from farm_alerts.devices
    where updated>now()-interval '30 days' order by owner_id,updated desc,token
  ), claimed as (
    insert into farm_alerts.tip_limits as limits(uid,last_slot,local_day,attempts)
    select owner_id,slot,local_now::date,1 from current_devices where tip_limit>0
    on conflict(uid) do update set last_slot=slot, local_day=local_now::date,
      attempts=case when limits.local_day=local_now::date then limits.attempts+1 else 1 end
    where limits.last_slot<slot and (limits.local_day<local_now::date or
      limits.attempts<(select tip_limit from current_devices where owner_id=limits.uid))
    returning uid
  )
  select coalesce(jsonb_agg(jsonb_build_object('token',token,'slot',slot)),'[]'::jsonb)
  into result from current_devices join claimed on uid=owner_id;
  return result;
end $$;
revoke all on function public.claim_farm_tips() from public,anon,authenticated;
grant execute on function public.claim_farm_tips() to service_role;
