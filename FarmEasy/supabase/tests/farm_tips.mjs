import { PGlite } from '../../build/shop-test/node_modules/@electric-sql/pglite/dist/index.js'
import { readFileSync } from 'node:fs'
import {test} from 'node:test'
import assert from 'node:assert/strict'

test('one registered device per account, 24 hours, duplicates, opt out and role boundaries',async()=>{
  const db = new PGlite()
  try {
    const read = file => readFileSync(new URL('../migrations/'+file,import.meta.url),'utf8')
    const devices = read('20261221072000_farm_alerts.sql').match(/create table farm_alerts.devices[^;]*;/)[0]
    await db.exec(`create role authenticated;create role anon;create role service_role;
      create schema auth;create schema farm_alerts;create table auth.users(id uuid primary key);
      create function auth.uid() returns uuid language sql as $$ select 'aaaaaaaa-1111-4111-8111-111111111111'::uuid $$;
      insert into auth.users values(auth.uid());
      create function public.test_now() returns timestamptz language sql as $$ select current_setting('test.moment')::timestamptz $$;
      ${devices}
      insert into farm_alerts.devices values ('old',auth.uid(),'English','2026-12-18'),('new',auth.uid(),'Hindi','2026-12-19');
      ${read('20261221144000_hourly_farm_tips.sql').replaceAll('now()','public.test_now()')}
      ${read('20261221170000_round_the_clock_farm_tips.sql').replaceAll('now()','public.test_now()')}`)
    async function claim(hour,day=21) {
      await db.query("select set_config('test.moment',$1,false)",['2026-12-'+day+' '+hour+':00:00+05:30'])
      return (await db.query('select public.claim_farm_tips() as batch')).rows[0].batch.map(x=>x.token)
    }
    assert.deepEqual(await claim(8),[])
    await db.exec("set role authenticated;select public.set_hourly_farm_tips('new',true)")
    await assert.rejects(db.query('select public.claim_farm_tips()'),{code:'42501'})
    await assert.rejects(db.query("select public.set_farm_tip_limit('new',20)"))
    await db.exec("reset role;set role service_role")
    for (let h=0;h<24;h++){
      assert.deepEqual(await claim(h),['new'])
      assert.deepEqual(await claim(h),[])
    }
    assert.deepEqual(await claim(0,22),['new'])
    assert.deepEqual(await claim(23,21),[])
    await db.exec("reset role;select public.set_hourly_farm_tips('new',false)")
    assert.deepEqual(await claim(9,22),[])
  } finally { await db.close() }
})
