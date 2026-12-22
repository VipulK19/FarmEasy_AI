-- Older clients still write numeric preferences. Only zero (opt-out) matters now.
create function public.set_hourly_farm_tips(device_token text, enabled boolean)
returns void language sql security invoker set search_path='' as $$
  select public.set_farm_tip_limit(device_token,case when enabled then 1 else 0 end);
$$;
revoke all on function public.set_hourly_farm_tips(text,boolean) from public,anon;
grant execute on function public.set_hourly_farm_tips(text,boolean) to authenticated;

-- The quarter-hour worker can recover a missed tick within the same hour.
-- Attempts are telemetry only. Never send twice or replay missed slots.
create or replace function public.claim_farm_tips() returns jsonb language plpgsql security definer set search_path='' as $$
declare
  local_now timestamp := now() at time zone 'Asia/Kolkata';
  slot bigint := floor((extract(epoch from now())+19800)/3600);
  result jsonb;
begin
  with current_devices as materialized (
    select distinct on (owner_id) owner_id, token, tip_limit from farm_alerts.devices
    where updated>now()-interval '30 days' order by owner_id,updated desc,token
  ), claimed as (
    insert into farm_alerts.tip_limits as limits(uid,last_slot,local_day,attempts)
    select owner_id,slot,local_now::date,1 from current_devices where tip_limit>0
    on conflict(uid) do update set last_slot=slot, local_day=local_now::date,
      attempts=case when limits.local_day=local_now::date then limits.attempts+1 else 1 end
    where limits.last_slot<slot
    returning uid
  )
  select coalesce(jsonb_agg(jsonb_build_object('token',token,'slot',slot)),'[]'::jsonb)
  into result from current_devices join claimed on uid=owner_id;
  return result;
end $$;
revoke all on function public.claim_farm_tips() from public,anon,authenticated;
grant execute on function public.claim_farm_tips() to service_role;
