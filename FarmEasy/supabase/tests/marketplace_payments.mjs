import { testImage } from "./jpeg_fixture.mjs"
import test from 'node:test'
import assert from 'node:assert/strict'
import {createHmac} from 'node:crypto'
const config={SUPABASE_URL:'https://example.org',SUPABASE_SERVICE_ROLE_KEY:'service',SUPABASE_ANON_KEY:'anon',
  RAZORPAY_KEY_ID:'rzp_test_fixture',RAZORPAY_KEY_SECRET:'fake-payment',RAZORPAY_WEBHOOK_SECRET:'fake-webhook'}
globalThis.Deno={serve:()=>{},env:{get:k=>config[k]}}
const {handle}=await import('../functions/marketplace/index.ts')
const sign=(key,raw)=>createHmac('sha256',key).update(raw).digest('hex')
const run=(body,headers={authorization:"Bearer buyer"})=>handle(new Request('https://example.org',{method:'POST',headers,body:JSON.stringify(body)}))
let order,ops,attempt,headers
test.beforeEach(()=>{
 order={id:'id1',total:3100,status:'pending',gateway:'order_1'}
 attempt={id:'pay_1',amount:3100,currency:'INR',order_id:'order_1',status:'captured',captured:true}
 ops=[]
 globalThis.fetch=async(url,init)=>{
   const body=init.body?JSON.parse(init.body):{}
   if(url.endsWith('/auth/v1/user'))return Response.json({id:'customer'})
   if(url.endsWith('shop_command')){
      ops.push(body)
      if(body.op==='refund_claim')return Response.json({claimed:true})
      if(body.op==='refund_info')return Response.json({payment:'pay_1',id:'unique-uuid',amount:3100})
      if(body.op==='bind')order.gateway=body.d.gateway
      return Response.json(order)
   }
   if(url.endsWith('/orders')){
     assert.equal(body.amount,3100)
     assert.equal(body.receipt,'id1')
     return Response.json({...body,id:'order_1'})
   }
   if(url.endsWith('/refunds'))return Response.json({items:[]})
   if(url.endsWith('/refund')){
     assert.equal(body.amount,3100)
     headers=init.headers
     return Response.json({id:'rfnd_1',amount:3100,payment_id:'pay_1',currency:'INR',status:'processed'})
   }
   if(url.endsWith('/payments'))return Response.json({items:[]})
   return Response.json(attempt)
 }
})
test('requires identity and rejects internal commands',async()=>{
 assert.equal((await run({op:'snapshot'},{})).status,401)
 assert.equal((await run({op:'settle',u:null})).status,403)
 assert.equal(ops.length,0)
})
test('server amount, reuses bound order, client cannot supply actor',async()=>{
 order.gateway=null
 const body={op:'pay',amount:1,id:'id1',uid:'admin'}
 assert.equal((await run(body)).status,200)
 assert.equal((await run(body)).status,200)
 assert.deepEqual(ops.map(x=>x.op),['prepare','bind','prepare'])
 assert.ok(ops.every(x=>x.u==='customer'))
})
test('verify uses stored order, rejects forged or uncaptured result',async()=>{
 const d={op:'verify',payment:'pay_1',gateway:'order_fake',id:'id1'}
 assert.equal((await run({...d,signature:sign('fake-payment','order_fake|pay_1')})).status,403)
 d.signature=sign('fake-payment','order_1|pay_1')
 attempt.status='authorized'
 await run(d)
 assert.ok(!ops.some(x=>x.op==='settle'))
 attempt.status='captured'
 assert.equal((await run(d)).status,200)
 assert.equal(ops.find(x=>x.op==='settle').d.amount,3100)
})
test('webhook HMAC authenticates original bytes and fetches provider state',async()=>{
 const d={event:'payment.captured',payload:{payment:{entity:{id:'pay_1'}}}}
 const h={'x-razorpay-signature':sign('fake-webhook',JSON.stringify(d)),'x-razorpay-event-id':'one'}
 assert.equal((await run({...d,amount:1},h)).status,401)
 assert.equal((await run(d,h)).status,200)
 assert.equal(ops[0].d.event,'one')
 assert.equal(ops[0].u,null)
})
test('aborted attempt reconciles before releasing',async()=>{
 await run({op:'abort',id:'id1'})
 assert.deepEqual(ops.map(x=>x.op),['pay_info','abort','sync'])
})
test('full refund requires a one-time server claim',async()=>{
 await run({op:'refund',payment:'pay_1',amount:1})
 assert.equal(ops.at(-2).op,'refund_claim')
 assert.equal(ops.at(-1).d.target,'processed')
})
test('recovers missing refund webhook without a second POST',async()=>{
 const base=globalThis.fetch
 let posts=0
 globalThis.fetch=async(url,init)=>{
   if(url.endsWith('/refunds'))return Response.json({items:[{id:'rfnd_1',amount:3100,payment_id:'pay_1',currency:'INR',status:'processed'}]})
   if(url.endsWith('/refund'))posts++
   return base(url,init)
 }
 assert.equal((await run({op:'refund',payment:'pay_1'})).status,200)
 assert.equal(posts,0)
 assert.equal(ops.at(-1).d.target,'processed')
})
test('explicit validation rejection releases claim but timeout does not',async()=>{
 const base=globalThis.fetch
 for(const code of [400,504]){
   globalThis.fetch=async(url,init)=>url.endsWith('/refund')?
     Response.json({error:{description:'invalid request sent'}},{status:code}):base(url,init)
   assert.equal((await run({op:'refund',payment:'pay_1'})).status,409)
   assert.equal(ops.at(-1).op,code===400?'refund_rejected':'refund_claim')
 }
})
test('live keys cannot open checkout',async()=>{
 config.RAZORPAY_KEY_ID='rzp_live_invalid'
 order.gateway=null
 assert.equal((await run({op:'pay',id:'id1'})).status,503)
 config.RAZORPAY_KEY_ID='rzp_test_fixture'
})
test("Route dispatch is gated and a retry only reconciles the same transfer",async()=>{
 const payload={op:'route',id:'id1'}
 assert.equal((await run(payload)).status,409)
 config.RAZORPAY_ROUTE_TEST='enabled'
 const original=globalThis.fetch
 let posts=0,leases=0
 globalThis.fetch=async(url,init)=>{
   const body=JSON.parse(init.body||'{}')
   if(body.op==='route_start')return Response.json({fresh:leases++===0,linked:'acc_1',amount:3100,payment:'pay_1'})
   if(url.endsWith('/transfers')){
      if(init.method==='POST'){
        posts++
        assert.equal(body.transfers[0].amount,3100)
        assert.equal(body.transfers[0].account,'acc_1')
      }
      return Response.json({items:[{source:'pay_1',recipient:'acc_1',currency:'INR',amount:3100,
        notes:{farmeasy_order:'id1'},id:'trf_1',status:'processed',settlement_status:'settled'}]})
   }
   return original(url,init)
 }
 config.RAZORPAY_KEY_ID='rzp_test_fixture'
 for(let i=0;i<2;i++)assert.equal((await (await run(payload)).json()).state,'settled')
 assert.equal(posts,1)
 delete config.RAZORPAY_ROUTE_TEST
})
test('proof uploads use private storage and ignore supplied file names',async()=>{
 const base=globalThis.fetch
 let uploaded=false
 globalThis.fetch=async(url,init)=>{
   if(url.includes('/storage/v1/object/')){
     assert.match(url,/\/supplier-proof\/customer\/[a-f0-9-]+\.jpg$/)
     uploaded=true
     return Response.json({})
   }
   return base(url,init)
 }
 const res=await handle(new Request('https://example.org',{method:'POST',headers:{
   authorization:'Bearer buyer','Content-Type':'image/jpeg','X-Product':'supplier-proof'
 },body:testImage}))
 assert.equal(res.status,200)
 assert.ok(uploaded)
 assert.deepEqual(ops.map(x=>x.op),['proof_check','proof'])
 assert.equal(ops[1].u,'customer')
})
test('review only signs the path returned by authorized database lookup',async()=>{
 const base=globalThis.fetch
 globalThis.fetch=async(url,init)=>{
   if(url.endsWith('shop_command'))return Response.json({path:'owner/proof.jpg'})
   if(url.includes('/storage/v1/object/sign/')){
     assert.ok(url.endsWith('supplier-proof/owner/proof.jpg'))
     assert.equal(JSON.parse(init.body).expiresIn,120)
     return Response.json({signedURL:'/object/sign/supplier-proof/owner/proof.jpg?token=fake'})
   }
   return base(url,init)
 }
 const res=await run({op:'document',id:'seller',path:'another/proof.jpg'})
 assert.match((await res.json()).url,/supplier-proof\/owner\/proof.jpg/)
})
