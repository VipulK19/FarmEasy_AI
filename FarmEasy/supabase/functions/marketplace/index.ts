import { cleanJpeg } from "../_shared/jpeg.ts";
// This endpoint accepts user JWTs or signed Razorpay events. No client-supplied actor or prices.
const enc = new TextEncoder();
type Obj = Record<string, any>;
const env = (name:string) => Deno.env.get(name)?.trim() || "";
const reply = (body:Obj,status=200) => Response.json(body,{status,headers:{"Cache-Control":"no-store"}});
class Fault extends Error {
  readonly status:number;
  constructor(message:string,status=400){super(message);this.status=status}
}
class RefundRejected extends Fault {}
export async function signed(secret:string,data:Uint8Array,signature:string) {
  if(!secret || !/^[0-9a-f]{64}$/i.test(signature)) return false;
  const key=await crypto.subtle.importKey("raw",enc.encode(secret),{name:"HMAC",hash:"SHA-256"},false,["verify"]);
  return crypto.subtle.verify("HMAC",key,Uint8Array.from(signature.match(/../g)!,x=>parseInt(x,16)),new Uint8Array(data));
}
const publicOps=new Set(["support","respond","register","approval","farm","retire_demo","address","select_address","delete_address","zone","remove_zone",
 "coupon","remove_coupon","product","archive","wish","cart","review","retry","transition","quote","place","remove_image"]);
const ref=(v:unknown,prefix:string)=>{
  if(typeof v!=="string"||!new RegExp("^"+prefix+"_[A-Za-z0-9]+$").test(v)) throw new Fault("Invalid reference");
  return v;
};
async function read(req:Request,max:number) {
  const stream=req.body?.getReader();
  if(!stream) throw new Fault("Missing body");
  const data=new Uint8Array(max);
  let size=0;
  while(true){
    const {done,value}=await stream.read();
    if(done)break;
    if(size+value.length>max){await stream.cancel();throw new Fault("Request too large",413)}
    data.set(value,size);size+=value.length;
  }
  return data.slice(0,size);
}
export async function handle(req:Request){
 try {
  if(req.method!=="POST") throw new Fault("POST required",405);
  const base=env("SUPABASE_URL"), service=env("SUPABASE_SERVICE_ROLE_KEY");
  const key=env("RAZORPAY_KEY_ID"),secret=env("RAZORPAY_KEY_SECRET"),hook=env("RAZORPAY_WEBHOOK_SECRET");
  const ready=/^rzp_test_[a-zA-Z0-9]+$/.test(key)&&!!secret&&!!hook&&hook!==secret;
  const headers={apikey:service,Authorization:"Bearer "+service,"Content-Type":"application/json"};
  const call=(url:string,init:RequestInit)=>fetch(url,{...init,signal:AbortSignal.timeout(10000)});
  async function rpc(u:string|null,op:string,d:Obj={}):Promise<Obj>{
    const res=await call(base+"/rest/v1/rpc/shop_command",{method:"POST",headers,body:JSON.stringify({u,op,d})});
    if(!res.ok){
      const err=await res.json().catch(()=>({}));
      throw new Fault(err.code==="P0001"?err.message:"Action unavailable. Check details, permissions and stock.",res.status>=500?503:400);
    }
    return res.json();
  }
  async function gateway(path:string,body?:Obj){
    if(!ready)throw new Fault("Test payments are not configured",503);
    const r=await call("https://api.razorpay.com/v1/"+path,{
      method:body?"POST":"GET",headers:{Authorization:"Basic "+btoa(key+":"+secret),"Content-Type":"application/json"},body:body?JSON.stringify(body):undefined});
    if(!r.ok){
      const err=(await r.json().catch(()=>null))?.error;
      const description=String(err?.description||"");
      if(path.endsWith("/refund")){
        const issue=/balance|insufficient funds/i.test(description)?"Insufficient Razorpay balance for this refund":
          /already.*refund/i.test(description)?"Check the existing refund in Razorpay":
          /receipt/i.test(description)?"Refund receipt rejected":
          /idempotenc/i.test(description)?"Check the existing refund reference":
          /enable|activat|permission/i.test(description)?"Check merchant refund permissions":
          r.status===409?"Refund still processing":"Review refund in Razorpay";
        const reason=/^[a-z_]{1,50}$/.test(err?.reason)?": "+err.reason:
          /^[a-zA-Z .,:'-]{4,145}$/.test(description)?": "+description:"";
        if(r.status===400 && /invalid request sent|insufficient (balance|funds)/i.test(description))
          throw new RefundRejected("Refund rejected. Check available Razorpay balance and payment details before retrying.",409);
        throw new Fault(issue+" ("+r.status+reason+"). Refresh before retrying.",409);
      }
      throw new Fault("Payment service unavailable. Refresh order status before retrying.",503);
    }
    return r.json();
  }
  async function settle(p:Obj,event?:string){
    ref(p.id,"pay");ref(p.order_id,"order");
    if(!["captured","failed"].includes(p.status))return;
    if(p.status==="captured"&&p.captured!==true)throw new Fault("Capture pending",409);
    await rpc(null,"settle",{payment:p.id,gateway:p.order_id,target:p.status,currency:p.currency,amount:p.amount,event});
  }
  async function refund(r:Obj){
    ref(r.id,"rfnd");ref(r.payment_id,"pay");
    if(r.currency!=="INR"||!["processed","pending","failed"].includes(r.status)) throw new Fault("Unknown refund",409);
    await rpc(null,"refund_event",{payment:r.payment_id,provider:r.id,target:r.status,amount:r.amount});
  }
  if(req.headers.has("x-razorpay-signature")){
    const raw=await read(req,256000);
    if(!ready||!await signed(hook,raw,req.headers.get("x-razorpay-signature")!))throw new Fault("Invalid webhook",401);
    const e=JSON.parse(new TextDecoder().decode(raw));
    const event=req.headers.get("x-razorpay-event-id")||undefined;
    if(["payment.captured","order.paid","payment.failed"].includes(e.event)){
      const id=ref(e.payload.payment.entity.id,"pay");
      const p=await gateway("payments/"+id);
      if(p.id!==id||!["captured","failed"].includes(p.status)) throw new Fault("Retry event",503);
      await settle(p,event);
    } else if(["refund.created","refund.processed","refund.failed"].includes(e.event)){
      const id=ref(e.payload.refund.entity.id,"rfnd");
      await refund(await gateway("refunds/"+id));
    }
    return reply({ok:true});
  }
  const auth=req.headers.get("authorization")||"";
  if(!auth.startsWith("Bearer "))throw new Fault("Sign in required",401);
  const user=await call(base+"/auth/v1/user",{headers:{apikey:env("SUPABASE_ANON_KEY"),Authorization:auth}});
  if(!user.ok)throw new Fault("Sign in required",401);
  const uid=(await user.json()).id;
  if(!uid)throw new Fault("Sign in required",401);
  if(req.headers.get("content-type")==="image/jpeg"){
    const id=req.headers.get("x-product");
    const seed=id?.match(/^produce\/([1-9]|[12][0-9]|3[0-6])\.jpg$/);
    const proof=id==="supplier-proof";
    if(seed){
      if(!(await rpc(uid,"snapshot")).admin)throw new Fault("Admin required",403);
    }else if(proof)await rpc(uid,"proof_check");
    else await rpc(uid,"image_check",{id});
    const bytes=cleanJpeg(await read(req,1500000),1500000,1600);
    if(!bytes)throw new Fault("Choose a valid JPEG up to 1600 pixels per side.");
    const path=seed?seed[0]:(proof?uid+"/":"")+crypto.randomUUID()+".jpg";
    const bucket=proof?"supplier-proof":"shop-images";
    const upload=await call(base+"/storage/v1/object/"+bucket+"/"+path,{method:"POST",headers:{...headers,"Content-Type":"image/jpeg","cache-control":proof?"0":"86400",...(seed?{"x-upsert":"true"}:{})},body:new Uint8Array(bytes)});
    if(!upload.ok)throw new Fault("Image upload failed",503);
    if(seed)return reply({path});
    try{return reply(await rpc(uid,proof?"proof":"image",proof?{path}:{id,path}));}
    catch(err){
      if(err instanceof Fault && err.status<500)
        await call(base+"/storage/v1/object/"+bucket,{method:"DELETE",headers,body:JSON.stringify({prefixes:[path]})});
      throw err;
    }
  }
  const d=JSON.parse(new TextDecoder().decode(await read(req,64000)));
  const op=d.op;
  if(op==="snapshot")return reply({...await rpc(uid,op),uid,online:ready,route:ready&&env("RAZORPAY_ROUTE_TEST")==="enabled"});
  if(op==="document"){
    const {path}=await rpc(uid,"document",{id:d.id});
    const signed=await call(base+"/storage/v1/object/sign/supplier-proof/"+path,{method:"POST",headers,body:JSON.stringify({expiresIn:120})});
    if(!signed.ok)throw new Fault("Document unavailable",404);
    const {signedURL}=await signed.json();
    if(!signedURL?.startsWith("/object/sign/supplier-proof/"))throw new Fault("Document unavailable",404);
    return reply({url:base+"/storage/v1"+signedURL});
  }
  if(op==="route"){
    if(!ready||env("RAZORPAY_ROUTE_TEST")!=="enabled")throw new Fault("Route test configuration required",409);
    // Only approved, delivered, non-demo purchases outside the return window qualify.
    const info=await rpc(uid,"route_start",{id:d.id});
    const path="payments/"+ref(info.payment,"pay")+"/transfers";
    const linked=ref(info.linked,"acc");
    // The first transaction acquires the only dispatch right. After a timeout
    // reconcile by payment instead of creating a second transfer.
    const transfers=await gateway(path,info.fresh?{transfers:[{account:linked,amount:info.amount,
      currency:"INR",notes:{farmeasy_order:d.id}}]}:undefined);
    const found=transfers.items?.filter((t:Obj)=>t.source===info.payment&&t.recipient===linked&&
      t.amount===info.amount&&t.currency==="INR"&&t.notes?.farmeasy_order===d.id);
    if(found?.length!==1)throw new Fault("Review this payment in Razorpay Route before any further transfer",409);
    const transfer=found[0];
    const state=transfer.status==="processed"&&transfer.settlement_status==="settled"?"settled":
      "transfer "+String(transfer.status)+" • "+String(transfer.settlement_status||"awaiting settlement");
    await rpc(uid,"route_result",{id:d.id,linked,amount:info.amount,provider:ref(transfer.id,"trf"),state});
    return reply({state});
  }
  if(op==="place"&&d.method==="online"&&!ready)throw new Fault("Test payments unavailable");
  if(publicOps.has(op))return reply(await rpc(uid,op,d));
  if(op==="refund"){
    const info=await rpc(uid,"refund_info",d);
    if(!info.id||info.status==="processed")return reply({});
    const payment=ref(info.payment,"pay");
    let r:Obj;
    if(info.provider)r=await gateway("refunds/"+ref(info.provider,"rfnd"));
    else {
      // A webhook can be delayed after an accepted request. Recover before dispatch.
      const prior=await gateway("payments/"+payment+"/refunds");
      if(!Array.isArray(prior.items)||prior.items.length>1||
          (prior.items.length===1&&prior.items[0].amount!==info.amount))
        throw new Fault("Reconcile partial or multiple refunds in Razorpay",409);
      if(prior.items.length)r=prior.items[0];
      else {
        const claim=await rpc(uid,"refund_claim",{id:d.id,payment});
        if(!claim.claimed)throw new Fault("Check the refund in Razorpay",409);
        try {
          r=await gateway("payments/"+payment+"/refund",{amount:info.amount});
        }catch(e){
          // Only explicit validation failures unlock a retry. Never retry ambiguous timeouts.
          if(e instanceof RefundRejected)await rpc(uid,"refund_rejected",{id:d.id,payment});
          throw e;
        }
      }
    }
    if(r.payment_id!==payment)throw new Fault("Refund mismatch",409);
    await refund(r);
    return reply({status:r.status});
  }
  if(!["pay","verify","sync","abort"].includes(op))throw new Fault("Unknown operation",403);
  const id=d.id;
  let order=await rpc(uid,op==="sync"?"sync":op==="pay"?"prepare":"pay_info",{id});
  if(op==="pay"){
    if(order.status!=="pending")throw new Fault("Order is no longer payable",409);
    if(!order.gateway){
      const created=await gateway("orders",{amount:order.total,currency:"INR",receipt:order.id});
      if(created.amount!==order.total||created.currency!=="INR"||created.receipt!==order.id)throw new Fault("Order mismatch",409);
      order=await rpc(uid,"bind",{id,gateway:ref(created.id,"order")});
    }
    if(order.status!=="pending")throw new Fault("Order expired",409);
    return reply({...order,key});
  }
  if(op==="verify"){
    const payment=ref(d.payment,"pay");
    if(!order.gateway||!await signed(secret,enc.encode(order.gateway+"|"+payment),d.signature||""))
      throw new Fault("Invalid payment signature",403);
    const p=await gateway("payments/"+payment);
    if(p.id!==payment||p.order_id!==order.gateway)throw new Fault("Payment mismatch",409);
    await settle(p);
  }else if(order.gateway){
    const list=await gateway("orders/"+ref(order.gateway,"order")+"/payments");
    const attempts=list.items.filter((p:Obj)=>p.order_id===order.gateway);
    for(const p of attempts.filter((p:Obj)=>p.status==="captured")) await settle(p);
    if(!attempts.some((p:Obj)=>p.status!=="failed")){
      for(const p of attempts) await settle(p);
      if(op==="abort")await rpc(uid,"abort",{id});
    }
  }else if(op==="abort")await rpc(uid,"abort",{id});
  return reply(await rpc(uid,"sync",{id}));
 }catch(e){
   if(e instanceof Fault)return reply({error:e.message},e.status);
   return reply({error:"Cannot confirm this operation. Refresh your orders before retrying."},503);
 }
}
Deno.serve(handle);
