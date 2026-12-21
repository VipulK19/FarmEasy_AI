-- Prices and stock count whole sale packs. Fractional weight uses exact gram packs.
alter table shop.products
    add constraint canonical_pack check (unit in
      ('kg','100 g','250 g','500 g','750 g','quintal','tonne','dozen','piece','pack','litre','250 ml','500 ml')),
    add constraint reachable_bulk check (bulk_min between 2 and 99);

-- Existing codes are reusable. Optional campaign limits count orders placed,
-- including cancelled orders. A new code starts a new campaign.
alter table shop.coupons add column total_limit integer check(total_limit > 0),
    add column buyer_limit integer check(buyer_limit > 0);
create table shop.redemptions (
    purchase uuid primary key references shop.orders,
    seller uuid not null references shop.sellers,
    buyer uuid not null references auth.users,
    code text not null, saving int not null check(saving>0),
    redeemed_at timestamptz not null default now()
);
create index redemption_lookup on shop.redemptions(seller,code,buyer);
alter table shop.redemptions enable row level security;
revoke all on shop.redemptions from public,anon,authenticated;

create function shop.place_with_coupon(u uuid,d jsonb) returns jsonb
language plpgsql security definer set search_path=shop,pg_catalog as $$
declare
    c coupons; result jsonb; o orders;
    normalized text:=upper(trim(coalesce(d->>'code','')));
begin
    if u is null then raise exception 'Sign in required'; end if;
    perform pg_advisory_xact_lock(hashtextextended(u::text,32));
    select * into o from orders where uid=u and request=(d->>'id')::uuid;
    if found then return jsonb_build_object('id',o.id,'status',o.status); end if;
    result:=shop.store(u,'place',d);
    select * into strict o from orders where id=(result->>'id')::uuid and uid=u;
    if o.coupon>0 then
        select * into strict c from coupons where seller=o.seller and code=normalized
            and amount=o.coupon and expires>now() for update;
        if (c.total_limit is not null and (select count(*) from redemptions where seller=c.seller and code=c.code)>=c.total_limit)
          or (c.buyer_limit is not null and (select count(*) from redemptions where seller=c.seller and code=c.code and buyer=u)>=c.buyer_limit)
        then raise exception 'Coupon limit reached'; end if;
        insert into redemptions(purchase,seller,buyer,code,saving) values(o.id,o.seller,u,c.code,o.coupon);
    end if;
    return result;
end $$;
revoke all on function shop.place_with_coupon(uuid,jsonb) from public,anon,authenticated;
grant execute on function shop.place_with_coupon(uuid,jsonb) to service_role;

create or replace function public.shop_command(u uuid,op text,d jsonb) returns jsonb
language sql security invoker set search_path='' as $$
select case when op in ('snapshot','support','respond') then shop.help(u,op,d)
            when op='place' then shop.place_with_coupon(u,d)
            else shop.store(u,op,d) end
$$;
revoke all on function public.shop_command(uuid,text,jsonb) from public,anon,authenticated;
grant execute on function public.shop_command(uuid,text,jsonb) to service_role;
