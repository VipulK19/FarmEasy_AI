-- Keep the shared 20/hour limit. A reservation is only refundable using the
-- random ticket kept by the Edge Function, once, in its original UTC hour.
alter table public.advisory_quota
    add column crop_tickets uuid[] not null default '{}',
    add column crop_window timestamptz;

create function public.reserve_crop_check(ticket uuid) returns text
language plpgsql security definer set search_path = ''
as $$
declare
    caller uuid := auth.uid();
begin
    if ticket is null or caller is null or not exists (
        select 1 from public.farmers where id = caller and country is not null
    ) then return 'profile'; end if;
    if not public.consume_advisory_quota() then return 'hourly'; end if;
    update public.advisory_quota
       set crop_tickets = case when crop_window = window_start then array_append(crop_tickets, ticket)
                               else array[ticket] end,
           crop_window = window_start
     where user_id = caller;
    return 'reserved';
end;
$$;

create function public.release_crop_check(ticket uuid) returns boolean
language plpgsql security definer set search_path = ''
as $$
declare
    caller uuid := auth.uid();
    used integer;
begin
    select requests into used from public.advisory_quota
     where user_id = caller and window_start = date_trunc('hour', now())
       and crop_window = window_start and ticket = any(crop_tickets)
     for update;
    if not found then return false; end if;
    if used = 1 then
        delete from public.advisory_quota where user_id = caller;
    else
        update public.advisory_quota
           set requests = requests - 1, crop_tickets = array_remove(crop_tickets, ticket)
         where user_id = caller;
    end if;
    return true;
end;
$$;

revoke all on function public.reserve_crop_check(uuid), public.release_crop_check(uuid) from public, anon;
grant execute on function public.reserve_crop_check(uuid), public.release_crop_check(uuid) to authenticated;
