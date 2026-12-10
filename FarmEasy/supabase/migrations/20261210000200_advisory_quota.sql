create table public.advisory_quota (
    user_id uuid primary key references auth.users(id) on delete cascade,
    window_start timestamptz not null,
    requests integer not null check (requests between 1 and 20)
);
alter table public.advisory_quota enable row level security;
revoke all on public.advisory_quota from anon, authenticated;

create function public.consume_advisory_quota() returns boolean
language plpgsql security definer set search_path = ''
as $$
declare
    caller uuid := auth.uid();
    current_window timestamptz := date_trunc('hour', now());
    applied integer;
begin
    if caller is null or not exists (select 1 from public.farmers where id = caller and country is not null) then
        return false;
    end if;
    insert into public.advisory_quota as quota (user_id, window_start, requests)
    values (caller, current_window, 1)
    on conflict (user_id) do update
       set window_start = excluded.window_start,
           requests = case when quota.window_start < excluded.window_start then 1 else quota.requests + 1 end
     where quota.window_start < excluded.window_start or quota.requests < 20
    returning requests into applied;
    return applied is not null;
end;
$$;
revoke all on function public.consume_advisory_quota() from public, anon;
grant execute on function public.consume_advisory_quota() to authenticated;
