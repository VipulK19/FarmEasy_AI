// No connection URL or persistent data directory. Use only disposable identities.
import { PGlite } from '../../build/shop-test/node_modules/@electric-sql/pglite/dist/index.js'
import { uuid_ossp } from '../../build/shop-test/node_modules/@electric-sql/pglite/dist/contrib/uuid_ossp.js'
import { readFileSync } from 'node:fs'
import { test, before, after, afterEach } from 'node:test'
import assert from 'node:assert/strict'

const db = new PGlite({extensions:{uuid_ossp}})
const sql = path => readFileSync(new URL(path,import.meta.url),'utf8')
const first = 'aaaaaaaa-1111-4111-8111-111111111111'
const second = 'bbbbbbbb-2222-4222-8222-222222222222'
before(async () => {
  await db.exec(`
    create role anon;
    create role authenticated;
    create role service_role;
    create schema auth;
    create table auth.users(id uuid primary key, aud text, role text, phone text,
      phone_confirmed_at timestamptz, email text, email_confirmed_at timestamptz);
    create function auth.uid() returns uuid stable language sql as $$
      select nullif(current_setting('request.jwt.claim.sub',true),'')::uuid
    $$;
    create schema storage;
    create table storage.buckets(id text primary key,name text,public boolean,file_size_limit bigint,allowed_mime_types text[]);
    create table storage.objects(bucket_id text,name text);
    alter table storage.objects enable row level security;
    create function storage.foldername(text) returns text[] immutable language sql as $$
      select (string_to_array($1,'/'))[1:-1+array_length(string_to_array($1,'/'),1)]
    $$;
    grant usage on schema auth, storage to authenticated;
    grant select,insert,delete on storage.objects to authenticated;
    set plpgsql.check_asserts=on;
  `)
  for(const file of [
    '20260101_init_farmeasy_schema','20261210000100_verified_profiles',
    '20261210000200_advisory_quota','20261212000100_allow_verified_email_profiles',
    '20261213155755_private_crop_reports','20261213162049_crop_rate_limits',
    '20261215065013_feature_ai_budget','20261220075654_private_crop_ingest'
  ]) await db.exec(sql('../migrations/'+file+'.sql'))
  // Only storage configuration is needed here. Commerce runs in its own database.
  for(const file of ['20261216131443_marketplace','20261217063840_supplier_storefront']){
    const insert = sql('../migrations/'+file+'.sql').match(/insert into storage[.]buckets[^;]+;/i)
    assert.ok(insert)
    await db.exec(insert[0])
  }
})
afterEach(async()=>{await db.exec('rollback')})
after(async()=>{await db.close()})
for(const file of ['ownership_and_advisory','verified_email_profiles']){
  test(file, async()=>{ await db.exec(sql(file+'.sql')) })
}
test('AI budgets for a completed synthetic profile', async()=>{
  const budget = 'cccccccc-3333-4333-8333-333333333333'
  await db.exec(`
    insert into auth.users(id,email,email_confirmed_at) values ('${budget}','sample@example.test',now());
    select set_config('request.jwt.claim.sub','${budget}',false);
    select public.save_my_profile('Example User','Maharashtra','Pune','Haveli','Pune',
       '411001','English',null,null);
  `)
  await db.exec(sql('feature_budget.sql'))
})
test('storage owner reads and removes only their own photo',async()=>{
  await db.exec(`begin;
    insert into storage.objects values ('crop-reports','${first}/one.jpg'),('crop-reports','${second}/two.jpg');
    set local role authenticated;
    select set_config('request.jwt.claim.sub','${first}',true);`)
  assert.deepEqual((await db.query('select name from storage.objects')).rows,[{name:first+'/one.jpg'}])
  assert.equal((await db.query('delete from storage.objects where name=$1',[second+'/two.jpg'])).affectedRows,0)
  assert.equal((await db.query('delete from storage.objects where name=$1',[first+'/one.jpg'])).affectedRows,1)
})
test('authenticated storage writes must go through the image service',async()=>{
  await db.exec(`begin; set local role authenticated; select set_config('request.jwt.claim.sub','${first}',true)`)
  await assert.rejects(db.query("insert into storage.objects values ('crop-reports',$1)",[first+'/example.jpg']),{code:'42501'})
})
test('two farmers see only their own diagnosis history and deletions',async()=>{
  await db.exec('begin')
  for (const [i,owner] of [first,second].entries()) {
    await db.query('insert into auth.users(id,email,email_confirmed_at) values ($1,$2,now())',
      [owner,'farmer'+i+'@example.test'])
    await db.exec('set local role authenticated')
    await db.query("select set_config('request.jwt.claim.sub',$1,true)",[owner])
    await db.exec("select public.save_my_profile('Test Owner','Maharashtra','Pune','Haveli','Pune','411001','English',null,null)")
    const report = crypto.randomUUID()
    await db.query(`insert into public.disease_analyses(id,farmer_id,crop_name,condition_name,severity,image_storage_path,report)
      values($1,auth.uid(),'Tomato','Test','unassessed',$2,'{}')`,[report,owner+'/'+report+'.jpg'])
    assert.deepEqual((await db.query('select farmer_id from public.disease_analyses')).rows,[{farmer_id:owner}])
    await db.exec('reset role')
  }
  await db.exec('set local role authenticated')
  assert.equal((await db.query('delete from public.disease_analyses where farmer_id=$1',[first])).affectedRows,0)
  assert.equal((await db.query('delete from public.disease_analyses where farmer_id=$1',[second])).affectedRows,1)
})
test('private buckets, public product images and JPEG limits', async()=>{
  const rows = (await db.query('select id,public,file_size_limit,allowed_mime_types from storage.buckets order by id')).rows
  assert.deepEqual(rows.map(r=>[r.id,r.public,Number(r.file_size_limit),r.allowed_mime_types]),[
    ['crop-reports',false,1000000,['image/jpeg']],
    ['shop-images',true,1500000,['image/jpeg']],
    ['supplier-proof',false,1500000,['image/jpeg']]
  ])
})
