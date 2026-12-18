-- Reuse the inventory change feed. Never publish photo paths or proof metadata.
create function shop.pulse_photo() returns trigger language plpgsql security invoker
set search_path='' as $$
declare
    target uuid := case when tg_op='DELETE' then old.product else new.product end;
begin
    insert into public.shop_availability(product)
    select target where exists(select from shop.products where id=target)
    on conflict(product) do update set revision=excluded.revision;
    return null;
end$$;
revoke all on function shop.pulse_photo() from public,anon,authenticated;
create trigger pulse_photo after insert or delete or update of path on shop.images
for each row execute function shop.pulse_photo();

-- A newly uploaded photo is the cover, including on cart and search cards.
alter table shop.images add column uploaded_at timestamptz not null default now();
-- Keep all other fields and grants of the deployed snapshot unchanged.
do $migration$
declare
    source text := pg_get_functiondef('shop.snapshot(uuid,boolean)'::regprocedure);
begin
    if position('jsonb_agg(m.path)' in source)=0 then
        raise exception 'Review shop.snapshot before changing image order';
    end if;
    execute replace(source,'jsonb_agg(m.path)','jsonb_agg(m.path order by m.uploaded_at desc, m.id)');
end
$migration$;
