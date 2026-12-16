-- Only the authenticated Edge handler can enter this schema through the service RPC.
create schema shop;
revoke all on schema shop from public,anon,authenticated;
set search_path=shop,pg_catalog;
create table admins(uid uuid primary key references auth.users);
create table sellers(id uuid primary key references auth.users, name text not null check(length(trim(name)) between 2 and 100),
 district text not null check(length(trim(district)) between 2 and 80), state text not null check(length(trim(state)) between 2 and 80),
 status text not null default 'pending' check(status in ('pending','approved','suspended')));
create table zones(seller uuid references sellers,pin text check(pin ~ '^[1-9][0-9]{5}$'),fee int not null check(fee between 0 and 10000000),cod boolean not null,primary key(seller,pin));
create index zone_pin on zones(pin);
create table categories(name text primary key);
insert into categories values ('Seeds'),('Fertilizers'),('Organic farming'),('Irrigation'),('Tools'),('Machinery');
create table products(id uuid primary key default gen_random_uuid(),seller uuid not null references sellers,
 category text not null references categories,name text not null check(length(trim(name)) between 2 and 120),
 description text not null check(length(trim(description)) between 2 and 2000),unit text not null check(length(trim(unit)) between 1 and 60),
 price int not null check(price between 100 and 99999999),discount int not null check(discount>=0 and price-discount>=100),active boolean not null default true);
create index product_seller on products(seller,category);
create table images(id uuid primary key default gen_random_uuid(),product uuid not null references products,path text not null unique);
create index image_product on images(product);
create table inventory(product uuid primary key references products,stock int not null check(stock between 0 and 1000000),held int not null default 0 check(held between 0 and stock));
create table cart(uid uuid references auth.users,product uuid references products,qty int not null check(qty between 1 and 99),primary key(uid,product));
create table wishlist(uid uuid references auth.users,product uuid references products,primary key(uid,product));
create table addresses(id uuid primary key default gen_random_uuid(),uid uuid not null references auth.users,
 recipient text not null check(length(trim(recipient)) between 2 and 80),phone text not null check(phone ~ '^[6-9][0-9]{9}$'),
 line text not null check(length(trim(line)) between 5 and 300),district text not null check(length(trim(district)) between 2 and 80),
 state text not null check(length(trim(state)) between 2 and 80),pin text not null check(pin ~ '^[1-9][0-9]{5}$'),selected boolean not null default true);
create unique index selected_address on addresses(uid) where selected;
create index address_owner on addresses(uid);
create table coupons(seller uuid references sellers,code text check(code ~ '^[A-Z0-9]{3,20}$'),amount int not null check(amount between 1 and 99999999),expires timestamptz not null,primary key(seller,code));
create table orders(id uuid primary key default gen_random_uuid(),uid uuid not null references auth.users,seller uuid not null references sellers,
 request uuid not null,address jsonb not null,items_total bigint not null,shipping int not null,coupon int not null,total bigint not null check(total between 100 and 99999999 and total=items_total+shipping-coupon),
 method text not null check(method in ('cod','online')),status text not null check(status in ('pending','confirmed','packed','shipped','delivered','cancelled','expired','failed','return_requested','return_approved','returned')),
 created timestamptz not null default now(),expires timestamptz not null default now()+interval '15 minutes',
 gateway text unique, preparing timestamptz, paid text unique, unique(uid,request),check(uid<>seller));
create index buyer_orders on orders(uid,created);
create index seller_orders on orders(seller,created);
create index pending_expiry on orders(expires) where status='pending';
create table items(purchase uuid references orders,product uuid references products,name text not null,unit text not null,price int not null,qty int not null check(qty>0),primary key(purchase,product));
create table tracking(seq bigint generated always as identity primary key,purchase uuid not null references orders,status text not null,note text not null default '' check(length(note)<=250),at timestamptz not null default now());
create index track_order on tracking(purchase,seq);
create table payments(id text primary key,purchase uuid not null references orders,amount bigint not null check(amount>0),status text not null check(status in ('captured','failed','refunded')),at timestamptz not null default now());
create index payment_order on payments(purchase);
create table refunds(id uuid primary key default gen_random_uuid(),payment text unique not null references payments,provider text unique,status text not null default 'requested' check(status in ('requested','pending','processed','failed')),at timestamptz not null default now());
create table events(id text primary key,at timestamptz not null default now());
create table reviews(purchase uuid,product uuid,stars int not null check(stars between 1 and 5),body text not null check(length(trim(body)) between 1 and 500),primary key(purchase,product),foreign key(purchase,product) references items);
create index review_product on reviews(product);
do $$declare t text; begin
 for t in select tablename from pg_tables where schemaname='shop' loop
 execute format('alter table shop.%I enable row level security',t);
 end loop;
end$$;
revoke all on all tables in schema shop from public,anon,authenticated;

-- Lock the order before changing any reservation. Called once per accepted transition.
create function shop.move(oid uuid,target text,n text default '') returns void language plpgsql set search_path=shop,pg_catalog as $$
declare o orders; line items;
begin
 select * into strict o from orders where id=oid for update;
 if o.status=target then return; end if;
 for line in select * from items where purchase=oid order by product loop
   if o.status='pending' then
     update inventory set held=held-line.qty,stock=stock-case when target='confirmed' then line.qty else 0 end where product=line.product;
   elsif target in ('cancelled','returned') then
     update inventory set stock=stock+line.qty where product=line.product;
   end if;
 end loop;
 if target in ('cancelled','returned') and o.paid is not null then
   insert into refunds(payment) values(o.paid) on conflict do nothing;
 end if;
 update orders set status=target where id=oid;
 insert into tracking(purchase,status,note) values(oid,target,coalesce(n,''));
end$$;
create function shop.expire() returns void language plpgsql security definer set search_path=shop,pg_catalog as $$
declare k uuid;
begin
 for k in select id from orders where status='pending' and expires<=now() order by id for update skip locked loop
   perform shop.move(k,'expired');
 end loop;
end$$;

create function shop.quote(u uuid,c text) returns jsonb language plpgsql set search_path=shop,pg_catalog as $$
declare a addresses; z zones; s uuid; subtotal bigint; saving int:=0; lines jsonb;
begin
 select * into a from addresses where uid=u and selected;
 if not found then raise exception 'Select a delivery address'; end if;
 select p.seller into s from cart b join products p on p.id=b.product where b.uid=u limit 1;
 if s is null or s=u then raise exception 'Choose another seller'; end if;
 select * into z from zones where seller=s and pin=a.pin;
 if not found then raise exception 'Delivery unavailable for this PIN'; end if;
 if exists(select from cart b join products p on p.id=b.product join inventory i on i.product=p.id join sellers v on v.id=p.seller
 where b.uid=u and (p.seller<>s or not p.active or v.status<>'approved' or i.stock-i.held<b.qty)) then
 raise exception 'Check stock and use one seller per order'; end if;
 select sum((p.price-p.discount)::bigint*b.qty),jsonb_agg(jsonb_build_array(p.id,p.name,p.unit,p.price-p.discount,b.qty) order by p.id)
 into subtotal,lines from cart b join products p on p.id=b.product where b.uid=u;
 if c<>'' then
 select amount into saving from coupons where seller=s and code=c and expires>now();
 if not found or saving>=subtotal then raise exception 'Invalid coupon for this cart'; end if;
 end if;
 if subtotal+z.fee-saving>99999999 then raise exception 'Order value too high'; end if;
 return jsonb_build_object('address',to_jsonb(a)-'uid'-'selected','seller',s,'items',lines,'subtotal',subtotal,'fee',z.fee,'cod',z.cod,'coupon',saving,'total',subtotal+z.fee-saving);
end$$;

create function shop.snapshot(u uuid,admin boolean) returns jsonb language sql set search_path=shop,pg_catalog as $$
 select jsonb_build_object(
 'admin',admin,'profile',(select jsonb_build_object('pin',pin_code,'district',district,'state',state,'name',name,'line',locality) from public.farmers where id=u),
 'categories',(select jsonb_agg(name order by name) from categories),
 'addresses',(select jsonb_agg(a order by selected desc) from addresses a where uid=u),
 'sellers',(select jsonb_agg(v) from sellers v where admin or id=u or status='approved'),
 'zones',(select jsonb_agg(z) from zones z where admin or seller=u or pin=coalesce((select pin from addresses where uid=u and selected),(select pin_code::text from public.farmers where id=u))),
 'coupons',(select jsonb_agg(c) from coupons c where seller=u or admin),
 'products',(select jsonb_agg(to_jsonb(p)||jsonb_build_object('available',i.stock-i.held,'stock',case when p.seller=u or admin then i.stock end,
 'images',(select jsonb_agg(m.path) from images m where m.product=p.id),
 'reviews',(select jsonb_agg(jsonb_build_object('stars',r.stars,'body',r.body)) from reviews r where r.product=p.id),
 'qty',coalesce(b.qty,0),'saved',w.uid is not null,'listed',p.active and v.status='approved') order by p.name)
 from products p join sellers v on v.id=p.seller join inventory i on i.product=p.id left join cart b on b.uid=u and b.product=p.id left join wishlist w on w.uid=u and w.product=p.id
 where (p.active and v.status='approved') or p.seller=u or admin or b.uid is not null or w.uid is not null),
 'orders',(select jsonb_agg((to_jsonb(o)-'request'-'uid'-'address')||jsonb_build_object('mine',o.uid=u,
 'address',case when o.uid=u or admin or o.status in ('confirmed','packed','shipped','return_requested','return_approved') then o.address end,
 'lines',(select jsonb_agg(l) from items l where l.purchase=o.id),
 'tracking',(select jsonb_agg(t order by t.seq) from tracking t where t.purchase=o.id),
 'payments',(select jsonb_agg(to_jsonb(y)||jsonb_build_object('refund',r.status,'refund_id',r.provider)) from payments y left join refunds r on r.payment=y.id where y.purchase=o.id)) order by o.created desc)
 from orders o where admin or o.uid=u or (o.seller=u and o.status not in ('pending','expired','failed'))))
$$;

create function shop.command(u uuid,op text,d jsonb) returns jsonb language plpgsql security definer set search_path=shop,pg_catalog as $$
declare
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
   insert into sellers(id,name,state,district) values(u,d->>'name',d->>'state',d->>'district');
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
     insert into products(id,seller,name,description,category,unit,price,discount)
     values(coalesce(k,gen_random_uuid()),s,d->>'name',d->>'description',d->>'category',d->>'unit',(d->>'price')::int,(d->>'discount')::int)
     on conflict(id) do update set name=excluded.name,description=excluded.description,category=excluded.category,unit=excluded.unit,price=excluded.price,discount=excluded.discount,active=true
     where products.seller=s returning * into strict p;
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
 elsif op='quote' then return shop.quote(u,c);
 elsif op='place' then
   select * into o from orders where request=k and uid=u;
   if found then return jsonb_build_object('id',o.id,'status',o.status); end if;
   -- Lock seller before products, and products in stable order.
   perform 1 from sellers where id in (select a.seller from cart b join products a on a.id=b.product where b.uid=u) order by id for update;
   perform 1 from inventory i join cart b using(product) where b.uid=u order by i.product for update of i;
   q:=shop.quote(u,c);
   if q is distinct from d->'quote' then raise exception 'Cart, price or address changed. Review again'; end if;
   if d->>'method'='cod' and not (q->>'cod')::boolean then raise exception 'Cash on delivery unavailable'; end if;
   insert into orders(uid,seller,request,address,items_total,shipping,coupon,total,method,status)
   values(u,(q->>'seller')::uuid,k,q->'address',(q->>'subtotal')::bigint,(q->>'fee')::int,(q->>'coupon')::int,(q->>'total')::bigint,d->>'method','pending') returning * into o;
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
   if o.uid=u and ((target='cancelled' and o.status in ('pending','confirmed','packed')) or
      (target='return_requested' and o.status='delivered')) then null;
   elsif (admin or (seller_ok and o.seller=u)) and
     (o.status||'>'||target) in ('confirmed>packed','confirmed>cancelled','packed>cancelled','packed>shipped','shipped>delivered','return_requested>return_approved','return_requested>delivered','return_approved>returned') then null;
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
 elsif op='refund_info' then
   select * into strict o from orders where id=k and (admin or (seller=u and seller_ok)) for update;
   select * into strict r from refunds where payment=pay and exists(select from payments where id=pay and purchase=k);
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
grant usage on schema shop to service_role;
grant execute on function shop.command(uuid,text,jsonb) to service_role;
create function public.shop_command(u uuid,op text,d jsonb) returns jsonb language sql security invoker set search_path='' as $$select shop.command(u,op,d)$$;
revoke all on function public.shop_command(uuid,text,jsonb) from public,anon,authenticated;
grant execute on function public.shop_command(uuid,text,jsonb) to service_role;
reset search_path;
-- Supabase infrastructure
insert into storage.buckets(id,name,public,file_size_limit,allowed_mime_types) values ('shop-images','shop-images',true,1500000,array['image/jpeg']);
create extension if not exists pg_cron;
select cron.schedule('farmeasy-release-unpaid','* * * * *','select shop.expire()');
