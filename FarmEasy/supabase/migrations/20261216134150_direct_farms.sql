-- Authenticated farms keep their existing identity. Demo accounts are isolated
-- store identities operated by admins. They have no shared password or Auth login.
set search_path=shop,pg_catalog;
alter table sellers drop constraint sellers_id_fkey,
 add column owner_id uuid unique references auth.users,
 add column demo boolean not null default false,
 add column bio text not null default '' check(length(bio)<=450),
 add column pickup text not null default '' check(length(pickup)<=220),
 add column pickup_cod boolean not null default false;
update sellers set owner_id=id;
alter table sellers add constraint seller_identity check(
 (demo and owner_id is null and name like 'Demo • %') or
 (not demo and owner_id is not null and id=owner_id));
insert into categories values ('Fruits'),('Vegetables'),('Grains'),('Pulses'),('Spices'),('Organic produce') on conflict do nothing;
alter table products add column grade text not null default 'Standard' check(grade in ('Premium','Grade A','Grade B','Standard')),
 add column harvested date, add column farming text not null default '' check(length(farming)<=100),
 add column freshness text not null default '' check(length(freshness)<=100),
 add column bulk_min int not null default 10 check(bulk_min between 2 and 10000),
 add column bulk_price int check(bulk_price between 100 and price-discount);
alter table cart drop constraint cart_qty_check, add check(qty between 1 and 10000);
alter table orders add column demo boolean not null default false,
 add column pickup boolean not null default false, add column platform_fee integer not null default 0 check(platform_fee=0),
 add column buyer_type text not null default 'Household' check(buyer_type in ('Household','Retailer','Restaurant','Wholesaler'));
alter table orders drop constraint orders_status_check,add check(status in
 ('pending','confirmed','accepted','packed','shipped','ready','delivered','cancelled','expired','failed','return_requested','return_approved','returned'));
create table route_accounts(seller uuid primary key references sellers,linked text unique not null check(linked ~ '^acc_[a-zA-Z0-9]+$'));
create table settlements(purchase uuid primary key references orders, linked text not null, amount bigint not null check(amount>0),
 provider text unique, state text not null default 'initiated', updated timestamptz not null default now());
alter table route_accounts enable row level security;
alter table settlements enable row level security;
revoke all on route_accounts,settlements from public,anon,authenticated;
create table public.market_notices(
 id bigint generated always as identity primary key,recipient uuid not null references auth.users,purchase uuid not null references shop.orders,
 status text not null,created timestamptz not null default now());
create index notices_owner on public.market_notices(recipient,id desc);
create index notices_purchase on public.market_notices(purchase);
alter table public.market_notices enable row level security;
revoke all on public.market_notices from anon,authenticated,public;
grant select on public.market_notices to authenticated;
create policy own_notices on public.market_notices for select to authenticated using (recipient=(select auth.uid()));
create function shop.notify_market() returns trigger language plpgsql security definer set search_path=shop,pg_catalog as $$
begin
 insert into public.market_notices(recipient,purchase,status)
 select distinct t.id,o.id,new.status from orders o join sellers s on s.id=o.seller
 cross join lateral (select o.uid id union select s.owner_id union select uid from admins where s.demo) t
 where o.id=new.purchase and t.id is not null and (t.id=o.uid or new.status not in ('pending','expired','failed'));
 return new;
end$$;
create trigger shop_notifications after insert on tracking for each row execute function shop.notify_market();
create function shop.unit_price(p products,n integer) returns int language sql immutable set search_path=shop,pg_catalog as $$
 select case when n>=p.bulk_min and p.bulk_price is not null then p.bulk_price else p.price-p.discount end
$$;
create or replace function shop.farm_quote(u uuid,c text,collect boolean,kind text) returns jsonb language plpgsql set search_path=shop,pg_catalog as $$
declare a addresses; z zones; s uuid; subtotal bigint; saving int:=0; lines jsonb; farm sellers;
begin
 if not collect then
 select * into a from addresses where uid=u and selected;
 if not found then raise exception 'Select a delivery address'; end if;
 end if;
 select p.seller into s from cart b join products p on p.id=b.product where b.uid=u limit 1;
 if s is null or s=u then raise exception 'Choose another seller'; end if;
 select * into strict farm from sellers where id=s;
 if collect then
   if trim(farm.pickup)='' then raise exception 'Farm pickup unavailable'; end if;
   z.fee:=0; z.cod:=farm.pickup_cod;
 else
 select * into z from zones where seller=s and pin=a.pin;
 if not found then raise exception 'Delivery unavailable for this PIN'; end if;
 end if;
 if exists(select from cart b join products p on p.id=b.product join inventory i on i.product=p.id join sellers v on v.id=p.seller
 where b.uid=u and (p.seller<>s or not p.active or v.status<>'approved' or i.stock-i.held<b.qty)) then
 raise exception 'Check stock and use one seller per order'; end if;
 select sum(shop.unit_price(p,b.qty)::bigint*b.qty),jsonb_agg(jsonb_build_array(p.id,p.name,p.unit,shop.unit_price(p,b.qty),b.qty) order by p.id)
 into subtotal,lines from cart b join products p on p.id=b.product where b.uid=u;
 if c<>'' then
 select amount into saving from coupons where seller=s and code=c and expires>now();
 if not found or saving>=subtotal then raise exception 'Invalid coupon for this cart'; end if;
 end if;
 if subtotal+z.fee-saving>99999999 then raise exception 'Order value too high'; end if;
 return jsonb_build_object('address',case when collect then jsonb_build_object('line',farm.pickup,'district',farm.district,'state',farm.state) else to_jsonb(a)-'uid'-'selected' end,'pickup',collect,'demo',farm.demo,'buyer_type',kind,'platform_fee',0,'seller',s,'items',lines,'subtotal',subtotal,'fee',z.fee,'cod',z.cod,'coupon',saving,'total',subtotal+z.fee-saving);
end$$;

create or replace function shop.snapshot(u uuid,admin boolean) returns jsonb language sql set search_path=shop,pg_catalog as $$
 select jsonb_build_object(
 'admin',admin,'notices',(select jsonb_agg(n order by n.id desc) from (select id,purchase,status,created from public.market_notices where recipient=u order by id desc limit 15) n),'profile',(select jsonb_build_object('pin',pin_code,'district',district,'state',state,'name',name,'line',locality) from public.farmers where id=u),
 'categories',(select jsonb_agg(name order by name) from categories),
 'addresses',(select jsonb_agg(a order by selected desc) from addresses a where uid=u),
 'sellers',(select jsonb_agg(v) from sellers v where admin or id=u or status='approved'),
 'zones',(select jsonb_agg(z) from zones z where admin or seller=u or pin=coalesce((select pin from addresses where uid=u and selected),(select pin_code::text from public.farmers where id=u))),
 'coupons',(select jsonb_agg(c) from coupons c where seller=u or admin),
 'products',(select jsonb_agg(to_jsonb(p)||jsonb_build_object('demo',v.demo,'available',i.stock-i.held,'stock',case when p.seller=u or admin then i.stock end,
 'images',(select jsonb_agg(m.path) from images m where m.product=p.id),
 'reviews',(select jsonb_agg(jsonb_build_object('stars',r.stars,'body',r.body)) from reviews r where r.product=p.id),
 'qty',coalesce(b.qty,0),'saved',w.uid is not null,'listed',p.active and v.status='approved') order by p.name)
 from products p join sellers v on v.id=p.seller join inventory i on i.product=p.id left join cart b on b.uid=u and b.product=p.id left join wishlist w on w.uid=u and w.product=p.id
 where (p.active and v.status='approved') or p.seller=u or admin or b.uid is not null or w.uid is not null),
 'orders',(select jsonb_agg((to_jsonb(o)-'request'-'uid'-'address')||jsonb_build_object('mine',o.uid=u,'settlement',(select state from settlements where purchase=o.id),'transfer',(select provider from settlements where purchase=o.id),
 'address',case when o.uid=u or admin or o.status in ('confirmed','accepted','packed','shipped','ready','return_requested','return_approved') then o.address end,
 'lines',(select jsonb_agg(l) from items l where l.purchase=o.id),
 'tracking',(select jsonb_agg(t order by t.seq) from tracking t where t.purchase=o.id),
 'payments',(select jsonb_agg(to_jsonb(y)||jsonb_build_object('refund',r.status,'refund_id',r.provider)) from payments y left join refunds r on r.payment=y.id where y.purchase=o.id)) order by o.created desc)
 from orders o where admin or o.uid=u or (o.seller=u and o.status not in ('pending','expired','failed'))))
$$;

create or replace function shop.command(u uuid,op text,d jsonb) returns jsonb language plpgsql security definer set search_path=shop,pg_catalog as $$
declare
 collect boolean:=coalesce((d->>'pickup')::boolean,false);
 kind text:=coalesce(d->>'buyer_type','Household');
 tr settlements; dest text; fresh boolean;
 admin boolean:=exists(select from admins where uid=u);
 seller_ok boolean:=exists(select from sellers where id=u and status='approved');
 k uuid:=(d->>'id')::uuid; p products; o orders; q jsonb; s uuid; target text:=d->>'target';
 c text:=upper(trim(coalesce(d->>'code',''))); pay text:=d->>'payment'; r refunds; amount bigint;
begin
 if u is not null then
   if not exists(select from public.farmers where id=u) then raise exception 'Complete your profile first'; end if;
   perform pg_advisory_xact_lock(hashtextextended(u::text,32));
 elsif op not in ('settle','refund_event','expire') then raise exception 'Sign in required'; end if;
 if op in ('snapshot','quote','place','expire') then perform shop.expire(); end if;
 if op='expire' then return '{}'::jsonb;
 elsif op='snapshot' then return shop.snapshot(u,admin);
 elsif op='register' then
   insert into sellers(id,owner_id,name,state,district,bio) values(u,u,d->>'name',d->>'state',d->>'district',coalesce(d->>'bio',''));
 elsif op='farm' and (admin or seller_ok) then
   s:=case when admin then coalesce((d->>'seller')::uuid,u) else u end;
   update sellers set bio=d->>'bio',pickup=trim(d->>'pickup'),pickup_cod=(d->>'pickup_cod')::boolean where id=s and status='approved';
   if not found then raise exception 'Approve farmer first'; end if;
 elsif op='retire_demo' and admin then
   update sellers set status='suspended' where demo;
   update products set active=false where seller in (select id from sellers where demo);
 elsif op in ('route_start','route_result') and admin then
   select * into strict o from orders where id=k and not demo and method='online' and status='delivered' and paid is not null for update;
   if not exists(select from tracking where purchase=k and status='delivered' and at<=now()-interval '7 days')
     or exists(select from refunds where payment=o.paid)
     or not exists(select from payments where id=o.paid and status='captured') then raise exception 'Await return window or resolve refunds'; end if;
   select a.linked into dest from route_accounts a join sellers v on v.id=a.seller where v.status='approved' and not v.demo and a.seller=o.seller;
   if dest is null then raise exception 'Approved Route account required'; end if;
   if op='route_start' then
      insert into settlements(purchase,linked,amount) values(k,dest,o.total-o.platform_fee) on conflict do nothing;
      fresh:=found;
      select * into strict tr from settlements where purchase=k;
      return jsonb_build_object('fresh',fresh,'linked',tr.linked,'amount',tr.amount,'payment',o.paid,'provider',tr.provider);
   end if;
   update settlements set state=d->>'state',provider=d->>'provider',updated=now()
    where purchase=k and (provider is null or provider=d->>'provider') and linked=d->>'linked' and amount=(d->>'amount')::bigint;
   if not found then raise exception 'Transfer mismatch'; end if;
 elsif op='approval' and admin and k<>u and target in ('approved','suspended') then
   update sellers set status=target where id=k;
 elsif op='address' then
   update addresses set selected=false where uid=u;
   if k is not null then delete from addresses where uid=u and id=k; if not found then raise exception 'Address unavailable'; end if; end if;
   insert into addresses(id,uid,recipient,phone,line,district,state,pin) values(coalesce(k,gen_random_uuid()),u,d->>'recipient',d->>'phone',d->>'line',d->>'district',d->>'state',d->>'pin');
 elsif op='select_address' then
   update addresses set selected=false where uid=u;
   update addresses set selected=true where uid=u and id=k;
   if not found then raise exception 'Address unavailable'; end if;
 elsif op='delete_address' then delete from addresses where uid=u and id=k;
 elsif op in ('zone','coupon','remove_zone','remove_coupon','product') and (seller_ok or admin) then
   s:=case when admin then coalesce((d->>'seller')::uuid,u) else u end;
   perform 1 from sellers where id=s and status='approved' for update;
   if not found then raise exception 'Seller approval required'; end if;
   if op='zone' then
     insert into zones values(s,d->>'pin',(d->>'fee')::int,(d->>'cod')::boolean)
     on conflict(seller,pin) do update set fee=excluded.fee,cod=excluded.cod;
   elsif op='remove_zone' then delete from zones where seller=s and pin=d->>'pin';
   elsif op='remove_coupon' then delete from coupons where seller=s and code=c;
   elsif op='coupon' then
     insert into coupons values(s,c,(d->>'amount')::int,now()+interval '30 days') on conflict(seller,code) do update set amount=excluded.amount,expires=excluded.expires;
   else
     insert into products(id,seller,name,description,category,unit,price,discount,bulk_min,bulk_price)
     values(coalesce(k,gen_random_uuid()),s,d->>'name',d->>'description',d->>'category',d->>'unit',(d->>'price')::int,(d->>'discount')::int,coalesce((d->>'bulk_min')::int,10),(d->>'bulk_price')::int)
     on conflict(id) do update set name=excluded.name,description=excluded.description,category=excluded.category,unit=excluded.unit,price=excluded.price,discount=excluded.discount,bulk_min=excluded.bulk_min,bulk_price=excluded.bulk_price,active=true
     where products.seller=s returning * into strict p;
     if (d->>'harvested')::date>current_date then raise exception 'Enter an actual harvest date'; end if;
     if p.category in ('Fruits','Vegetables','Grains','Pulses','Spices','Organic produce') and
      (nullif(d->>'harvested','') is null or coalesce(trim(d->>'farming'),'')='' or coalesce(trim(d->>'freshness'),'')='') then raise exception 'Harvest date, freshness and growing method required'; end if;
     update products set grade=coalesce(d->>'grade','Standard'),harvested=(d->>'harvested')::date,
       farming=coalesce(d->>'farming',''),freshness=coalesce(d->>'freshness','') where id=p.id;
     insert into inventory(product,stock) values(p.id,(d->>'stock')::int)
     on conflict(product) do update set stock=excluded.stock where inventory.stock=(d->>'previous')::int;
     if not found then raise exception 'Stock changed. Refresh first'; end if;
     return jsonb_build_object('id',p.id);
   end if;
 elsif op in ('archive','image_check','image','remove_image') then
   select * into strict p from products where id=k and (admin or (seller=u and seller_ok)) for update;
   if op='archive' then update products set active=false where id=k;
   elsif op='image' then
     if (select count(*) from images where product=k)>=6 then raise exception 'Maximum six photos'; end if;
     insert into images(product,path) values(k,d->>'path');
   elsif op='remove_image' then delete from images where product=k and path=d->>'path';
   end if;
 elsif op in ('wish','cart') then
   if op='wish' and d->>'save'='false' then delete from wishlist where uid=u and product=k;
   elsif op='cart' and d->>'qty'='0' then delete from cart where uid=u and product=k;
   else
     select a.* into strict p from products a join sellers v on v.id=a.seller where a.id=k and a.active and v.status='approved' and v.id<>u;
     if op='wish' then insert into wishlist values(u,k) on conflict do nothing;
     else
       if exists(select from cart b join products a on a.id=b.product where b.uid=u and a.seller<>p.seller) then raise exception 'Check out or remove the other seller’s items first'; end if;
       if (d->>'qty')::int>(select stock-held from inventory where product=k) then raise exception 'Insufficient stock'; end if;
       insert into cart values(u,k,(d->>'qty')::int) on conflict(uid,product) do update set qty=excluded.qty;
     end if;
   end if;
 elsif op='quote' then return shop.farm_quote(u,c,collect,kind);
 elsif op='place' then
   select * into o from orders where request=k and uid=u;
   if found then return jsonb_build_object('id',o.id,'status',o.status); end if;
   -- Lock seller before products, and products in stable order.
   perform 1 from sellers where id in (select a.seller from cart b join products a on a.id=b.product where b.uid=u) order by id for update;
   perform 1 from inventory i join cart b using(product) where b.uid=u order by i.product for update of i;
   q:=shop.farm_quote(u,c,collect,kind);
   if q is distinct from d->'quote' then raise exception 'Cart, price or address changed. Review again'; end if;
   if d->>'method'='cod' and not (q->>'cod')::boolean then raise exception 'Cash on delivery unavailable'; end if;
   insert into orders(uid,seller,request,address,items_total,shipping,coupon,total,method,status,demo,pickup,buyer_type)
   values(u,(q->>'seller')::uuid,k,q->'address',(q->>'subtotal')::bigint,(q->>'fee')::int,(q->>'coupon')::int,(q->>'total')::bigint,d->>'method','pending',(q->>'demo')::boolean,collect,kind) returning * into o;
   insert into items select o.id,(x->>0)::uuid,x->>1,x->>2,(x->>3)::int,(x->>4)::int from jsonb_array_elements(q->'items') x;
   update inventory i set held=held+b.qty from cart b where b.uid=u and i.product=b.product;
   delete from cart where uid=u;
   insert into tracking(purchase,status) values(o.id,'pending');
   if o.method='cod' then perform shop.move(o.id,'confirmed'); end if;
   return jsonb_build_object('id',o.id);
 elsif op='review' then
   perform 1 from orders where id=k and uid=u and status='delivered';
   if not found then raise exception 'Delivered purchases only'; end if;
   insert into reviews values(k,(d->>'product')::uuid,(d->>'stars')::int,d->>'body')
   on conflict(purchase,product) do update set stars=excluded.stars,body=excluded.body;
 elsif op='retry' then
   select * into strict o from orders where id=k and uid=u and status in ('failed','expired','cancelled') and paid is null;
   if exists(select from cart where uid=u) then raise exception 'Empty your cart before retrying'; end if;
   insert into cart select u,product,qty from items where purchase=k;
 elsif op='transition' then
   select * into strict o from orders where id=k for update;
   if (target='shipped' and o.pickup) or (target='ready' and not o.pickup) then raise exception 'Use the selected fulfillment method'; end if;
   if target='return_requested' and (exists(select from settlements where purchase=k) or exists(select from tracking where purchase=k and status='delivered' and at<=now()-interval '7 days')) then raise exception 'Return window closed'; end if;
   if o.uid=u and ((target='cancelled' and o.status in ('pending','confirmed','accepted','packed','ready')) or
      (target='return_requested' and o.status='delivered')) then null;
   elsif (admin or (seller_ok and o.seller=u)) and
     (o.status||'>'||target) in ('confirmed>accepted','accepted>packed','accepted>cancelled','packed>ready','ready>delivered','ready>cancelled','confirmed>cancelled','packed>cancelled','packed>shipped','shipped>delivered','return_requested>return_approved','return_requested>delivered','return_approved>returned') then null;
   else raise exception 'Transition unavailable'; end if;
   if (target in ('shipped','return_requested') or o.status='return_requested') and length(trim(coalesce(d->>'note','')))<3 then raise exception 'Enter tracking details or a reason'; end if;
   if target='delivered' and o.method='cod' and o.paid is null then
     insert into payments values('cod_'||k,k,o.total,'captured',now());
     update orders set paid='cod_'||k where id=k;
   end if;
   perform shop.move(k,target,d->>'note');

 elsif op in ('pay_info','prepare','bind','abort','sync') then
   select * into strict o from orders where id=k and method='online' and (uid=u or (op='sync' and admin)) for update;
   if o.status='pending' and o.expires<=now() then perform shop.move(k,'expired'); o.status:='expired'; end if;
   if op='abort' and o.status='pending' then perform shop.move(k,'failed'); o.status:='failed'; end if;
   if op='prepare' and o.gateway is null and o.status='pending' then
      if o.preparing>now()-interval '45 seconds' then raise exception 'Payment setup in progress. Check orders in a minute'; end if;
      update orders set preparing=now() where id=k;
   end if;
   if op='bind' and o.gateway is null and o.status='pending' then
      update orders set gateway=d->>'gateway' where id=k returning * into o;
   end if;
   return jsonb_build_object('id',o.id,'gateway',o.gateway,'total',o.total,'status',o.status);
 elsif op='settle' and u is null then
   select * into strict o from orders where gateway=d->>'gateway' and method='online' for update;
   if d->>'currency' is distinct from 'INR' or (d->>'amount')::bigint is distinct from o.total or target not in ('captured','failed') then raise exception 'Payment mismatch'; end if;
   if d->>'event' is not null then
     insert into events values(d->>'event',now()) on conflict do nothing;
     if not found then return '{}'::jsonb; end if;
   end if;
   if exists(select from payments where id=pay and purchase<>o.id) then raise exception 'Payment mismatch'; end if;
   insert into payments values(pay,o.id,o.total,target,now()) on conflict(id) do update set status=excluded.status where payments.status='failed';
   if o.status='pending' and o.expires<=now() then perform shop.move(o.id,'expired'); o.status:='expired'; end if;
   if target='captured' and o.status='pending' then
     update orders set paid=pay where id=o.id;
     perform shop.move(o.id,'confirmed');
   elsif target='captured' and pay is distinct from o.paid then
     insert into refunds(payment) values(pay) on conflict do nothing;
   elsif target='failed' and o.status='pending' then perform shop.move(o.id,'failed'); end if;
 elsif op in ('refund_info','refund_claim','refund_rejected') then
   select * into strict o from orders where id=k and (admin or (seller=u and seller_ok)) for update;
   select * into strict r from refunds where payment=pay and exists(select from payments where id=pay and purchase=k) for update;
   if op='refund_rejected' then
     update refunds set status='requested' where id=r.id and status='pending' and provider is null and o.method='online';
     return '{}'::jsonb;
   end if;
   if op='refund_claim' then
     if o.method<>'online' or r.provider is not null or r.status<>'requested' then
       raise exception 'Refund already submitted. Check Razorpay before any further action';
     end if;
     update refunds set status='pending' where id=r.id;
     return jsonb_build_object('claimed',true);
   end if;
   if o.method='cod' then
      if not admin or length(trim(coalesce(d->>'note','')))<4 then raise exception 'Admin must record proof of cash repayment'; end if;
      if r.status<>'processed' then
        update refunds set status='processed',provider='cash_'||r.id where payment=pay;
        update payments set status='refunded' where id=pay;
        insert into tracking(purchase,status,note) values(k,'cash refunded',d->>'note');
      end if;
      return '{}'::jsonb;
   end if;
   return to_jsonb(r)||jsonb_build_object('amount',o.total);
 elsif op='refund_event' and u is null then
   select * into strict r from refunds where payment=pay for update;
   select y.amount into strict amount from payments y where y.id=pay;
   if amount is distinct from (d->>'amount')::bigint or (r.provider is not null and r.provider<>d->>'provider') then raise exception 'Refund mismatch'; end if;
   if r.status<>'processed' then
     update refunds set status=target,provider=d->>'provider' where payment=pay;
     if target='processed' then update payments set status='refunded' where id=pay; end if;
   end if;
 else raise exception 'Operation unavailable'; end if;
 return '{}'::jsonb;
end$$;
revoke all on all functions in schema shop from public,anon,authenticated;
reset search_path;
-- Hosted Realtime only
alter publication supabase_realtime add table public.market_notices;
