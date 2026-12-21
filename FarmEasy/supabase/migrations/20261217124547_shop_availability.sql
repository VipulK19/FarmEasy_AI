-- Only a change token is public to signed-in users. Fetch all prices and stock through shop_command.
create table public.shop_availability (
    product uuid primary key references shop.products(id) on delete cascade,
    revision uuid not null default gen_random_uuid()
);
alter table public.shop_availability enable row level security;
revoke all on public.shop_availability from anon,authenticated,public;
grant select on public.shop_availability to authenticated;
create policy read_shop_availability on public.shop_availability for select to authenticated using(true);
create function shop.pulse_inventory() returns trigger language plpgsql security invoker
set search_path='' as $$
begin
    insert into public.shop_availability(product) values(new.product)
    on conflict(product) do update set revision=excluded.revision;
    return new;
end$$;
revoke all on function shop.pulse_inventory() from public,anon,authenticated;
create trigger pulse_inventory after insert or update of held, stock on shop.inventory
for each row execute function shop.pulse_inventory();
-- Hosted Realtime only
alter publication supabase_realtime add table public.shop_availability;
