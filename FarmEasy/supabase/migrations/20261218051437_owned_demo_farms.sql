alter table shop.sellers drop constraint seller_identity,
add constraint seller_identity check (
  (demo and (owner_id is null or id=owner_id) and name like 'Demo • %')
  or (not demo and owner_id is not null and id=owner_id)
);
-- Seed-only profiles have no recipient. Signed-in demo farms should receive decisions.
create function shop.demo_decision() returns trigger language plpgsql security invoker set search_path='' as $$
begin
  insert into public.market_notices(recipient,status) values(new.owner_id,'Application '||new.status);
  return new;
end$$;
revoke all on function shop.demo_decision() from public,anon,authenticated;
create trigger demo_decision after update of status on shop.sellers for each row
when (new.demo and new.owner_id is not null and old.status is distinct from new.status and new.status<>'pending')
execute function shop.demo_decision();
