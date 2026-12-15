-- Run with a staging project containing a completed profile without any AI tickets. Never commit this transaction.
begin;
do $test$
declare u uuid; k text; n int; t uuid;
begin
select id into strict u from public.farmers f where country is not null
 and not exists (select from farmeasy_private.ai_tickets tkt where tkt.owner_id = f.id) limit 1;
perform pg_advisory_xact_lock(hashtextextended(u::text,0));
if exists (select from farmeasy_private.ai_tickets where owner_id=u) then
  raise exception 'Choose an unused staging account';
end if;
perform set_config('request.jwt.claim.sub',u::text,true);
foreach k in array array['chat','crop','voice','recommendations','speech'] loop
  begin
  n := case k when 'chat' then 60 when 'crop' then 30 when 'recommendations' then 10 else 40 end;
  for j in 1..n loop
    t := gen_random_uuid();
    assert public.farmeasy_ai_budget(t,k,false)='reserved';
  end loop;
  assert public.farmeasy_ai_budget(gen_random_uuid(),k,false)='hourly';
  assert public.farmeasy_ai_budget(t,k,true)='released';
  assert public.farmeasy_ai_budget(t,k,true)='released';
  assert public.farmeasy_ai_budget(gen_random_uuid(),k,false)='reserved';
  assert public.farmeasy_ai_budget(gen_random_uuid(),k,false)='hourly';
  -- Roll back this feature's reservations before testing the next one.
  raise exception using errcode = 'PZ001', message = 'reset test reservations';
  exception when sqlstate 'PZ001' then null;
  end;
end loop;
insert into farmeasy_private.ai_tickets(owner_id,ticket,feature) select u,gen_random_uuid(),'chat' from generate_series(1,120);
assert public.farmeasy_ai_budget(gen_random_uuid(),'voice',false)='daily';
assert public.farmeasy_ai_budget(gen_random_uuid(),'speech',false)='reserved';
assert not has_table_privilege('authenticated','farmeasy_private.ai_tickets','SELECT');
assert not has_function_privilege('anon','public.farmeasy_ai_budget(uuid,text,boolean)','EXECUTE');
end;
$test$;
rollback;
