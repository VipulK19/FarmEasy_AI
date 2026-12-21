create table shop.support_requests (
  id uuid primary key default gen_random_uuid(),
  customer uuid not null references auth.users,
  purchase uuid references shop.orders,
  question text not null check(length(trim(question)) between 5 and 500),
  answer text check(length(trim(answer)) between 2 and 500),
  created timestamptz not null default now()
);
create index support_customer on shop.support_requests(customer, created desc);
create index support_order on shop.support_requests(purchase);
alter table shop.support_requests enable row level security;
revoke all on shop.support_requests from public,anon,authenticated;

create function shop.help(u uuid,op text,d jsonb) returns jsonb language plpgsql security definer
set search_path=shop,pg_catalog as $$
declare
    admin boolean:=exists(select from admins where uid=u);
    k uuid:=(d->>'id')::uuid;
    who uuid;
    payload jsonb;
begin
    if u is null or not exists(select from public.farmers where id=u) then raise exception 'Complete your profile first'; end if;
    if op='snapshot' then
        payload:=shop.store(u,op,d);
        return payload||jsonb_build_object('support',(select jsonb_agg(to_jsonb(t)-'customer'||jsonb_build_object('mine',t.customer=u) order by t.created desc)
             from support_requests t where admin or t.customer=u));
    elsif op='support' then
        perform pg_advisory_xact_lock(hashtextextended(u::text,32));
        if k is not null and not exists(select from orders where id=k and uid=u) then raise exception 'Order unavailable'; end if;
        if (select count(*) from support_requests where customer=u and answer is null)>=5 then raise exception 'Five requests are awaiting replies'; end if;
        insert into support_requests(customer,purchase,question) values(u,k,d->>'body');
        insert into public.market_notices(recipient,status) select uid,'Support request' from admins;
    elsif op='respond' and admin then
        update support_requests set answer=d->>'body' where id=k and answer is null returning customer into who;
        if not found then raise exception 'Request already answered or unavailable'; end if;
        insert into public.market_notices(recipient,status) values(who,'Support reply');
    else raise exception 'Action unavailable'; end if;
    return '{}'::jsonb;
end$$;
revoke all on function shop.help(uuid,text,jsonb) from public,anon,authenticated;
grant execute on function shop.help(uuid,text,jsonb) to service_role;
create or replace function public.shop_command(u uuid,op text,d jsonb) returns jsonb language sql security invoker set search_path='' as $$
select case when op in ('snapshot','support','respond') then shop.help(u,op,d) else shop.store(u,op,d) end
$$;
