set search_path=shop,pg_catalog;
alter table sellers drop constraint sellers_status_check,
 add check(status in ('pending','approved','rejected','suspended')),
 add column kind text not null default 'Farmer' check(kind in ('Farmer','Supplier'));
alter table public.market_notices alter column purchase drop not null;
create table applications(
 applicant uuid primary key references auth.users on delete cascade,
 path text not null unique, reason text not null default '', submitted timestamptz not null default now(),
 revision uuid not null default gen_random_uuid());
alter table applications enable row level security;
revoke all on applications from public,anon,authenticated;
create index seller_review on sellers(status) where not demo;
create table category_photos(category text primary key references categories, path text unique not null);
alter table category_photos enable row level security;
revoke all on category_photos from public,anon,authenticated;
insert into category_photos values ('Fruits','produce/31.jpg'),('Vegetables','produce/32.jpg'),('Spices','produce/33.jpg'),('Pulses','produce/34.jpg'),('Grains','produce/35.jpg'),('Organic produce','produce/36.jpg');
create function shop.store(u uuid,op text,d jsonb) returns jsonb language plpgsql security definer set search_path=shop,pg_catalog as $$
declare
 admin boolean:=exists(select from admins where uid=u);
 k uuid:=(d->>'id')::uuid; x sellers; a applications; dest text:=d->>'target';
 reason_text text:=trim(coalesce(d->>'reason','')); result jsonb;
begin
 if op not in ('register','approval','snapshot','document','proof_check','proof') then
   return shop.command(u,op,d);
 end if;
 if u is null or not exists(select from public.farmers where id=u) then raise exception 'Complete your profile first'; end if;
 if op='snapshot' then
   result:=shop.command(u,op,d);
   return result||jsonb_build_object(
    'applications',(select jsonb_agg(to_jsonb(t)-'path') from applications t where admin or applicant=u),
    'categoryPhotos',(select jsonb_object_agg(category,path) from category_photos),
    'popular',(select jsonb_agg(product order by n desc) from
      (select i.product,count(*) n from items i join orders o on o.id=i.purchase where o.status='delivered' group by i.product) p));
 end if;
 if op='document' then
   if not admin and k<>u then raise exception 'Private application'; end if;
   select * into strict a from applications where applicant=k;
   return jsonb_build_object('path',a.path);
 end if;
 if op='approval' then
   if not admin or k is null or k=u then raise exception 'Another administrator must review this application'; end if;
 else k:=u; end if;
 perform pg_advisory_xact_lock(hashtextextended(k::text,32));
 select * into x from sellers where id=k for update;
 select * into a from applications where applicant=k for update;
 if op='approval' then
   if dest is null or not ((x.status='pending' and dest in ('approved','rejected')) or
     (x.status='approved' and dest='suspended') or (x.status='suspended' and dest='approved')) or x.id is null
     then raise exception 'Refresh applications before reviewing'; end if;
   if x.status='pending' and a.applicant is not null and (d->>'revision') is distinct from a.revision::text
     then raise exception 'Application changed. Refresh before reviewing'; end if;
   if dest='approved' and x.status='pending' and a.applicant is null then raise exception 'Request a document by rejecting this application'; end if;
   if dest='rejected' and length(reason_text) not between 4 and 300 then raise exception 'Give a reason for rejection'; end if;
   if dest='rejected' and a.applicant is null then
     insert into applications(applicant,path) values(k,'missing/'||k);
   end if;
   update applications set reason=case when dest='rejected' then reason_text else '' end where applicant=k;
   update sellers set status=dest where id=k;
   if not x.demo then insert into public.market_notices(recipient,status) values(k,'Application '||dest); end if;
   return '{}'::jsonb;
 end if;
 if x.status in ('approved','suspended') or (x.status='pending' and a.applicant is not null) then raise exception 'Application already submitted or suspended'; end if;
 if op='proof_check' then return '{}'::jsonb;
 elsif op='proof' then
   if d->>'path' !~ ('^'||u::text||'/[a-f0-9-]{36}[.]jpg$') then raise exception 'Invalid proof'; end if;
   insert into applications(applicant,path) values(u,d->>'path')
   on conflict(applicant) do update set path=excluded.path,revision=gen_random_uuid();
   return '{}'::jsonb;
 end if;
 if a.applicant is null or a.path like 'missing/%' then raise exception 'Upload a supporting document first'; end if;
 insert into sellers(id,owner_id,name,state,district,bio,kind) values(u,u,trim(d->>'name'),trim(d->>'state'),trim(d->>'district'),coalesce(d->>'bio',''),coalesce(d->>'kind','Farmer'))
 on conflict(id) do update set name=excluded.name,state=excluded.state,district=excluded.district,bio=excluded.bio,kind=excluded.kind,status='pending';
 update applications set reason='',submitted=now(),revision=gen_random_uuid() where applicant=u;
 insert into public.market_notices(recipient,status) select uid,'Supplier review requested' from admins where uid<>u;
 return '{}'::jsonb;
end$$;
revoke all on function shop.store(uuid,text,jsonb) from public,anon,authenticated;
grant execute on function shop.store(uuid,text,jsonb) to service_role;
create or replace function public.shop_command(u uuid,op text,d jsonb) returns jsonb language sql security invoker set search_path='' as $$select shop.store(u,op,d)$$;
reset search_path;
-- Hosted storage
insert into storage.buckets(id,name,public,file_size_limit,allowed_mime_types)
values ('supplier-proof','supplier-proof',false,1500000,array['image/jpeg']) on conflict(id) do nothing;
