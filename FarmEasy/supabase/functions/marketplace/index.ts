// This endpoint accepts user JWTs or signed Razorpay events. No client-supplied actor or prices.
const enc = new TextEncoder();
type Obj = Record<string, any>;
const env = (name:string) => Deno.env.get(name)?.trim() || "";
const reply = (body:Obj,status=200) => Response.json(body,{status,headers:{"Cache-Control":"no-store"}});
class Fault extends Error {
  readonly status:number;
  constructor(message:string,status=400){super(message);this.status=status}
}
export async function signed(secret:string,data:Uint8Array,signature:string) {
  if(!secret || !/^[0-9a-f]{64}$/i.test(signature)) return false;
  const key=await crypto.subtle.importKey("raw",enc.encode(secret),{name:"HMAC",hash:"SHA-256"},false,["verify"]);
  return crypto.subtle.verify("HMAC",key,Uint8Array.from(signature.match(/../g)!,x=>parseInt(x,16)),data);
}
const publicOps=new Set(["register","approval","address","select_address","delete_address","zone","remove_zone",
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
  async function gateway(path:string,body?:Obj,idempotency?:string){
    if(!ready)throw new Fault("Test payments are not configured",503);
    const r=await call("https://api.razorpay.com/v1/"+path,{
      method:body?"POST":"GET",headers:{Authorization:"Basic "+btoa(key+":"+secret),"Content-Type":"application/json",
      ...(idempotency?{"X-Refund-Idempotency":idempotency}:{})},body:body?JSON.stringify(body):undefined});
    if(!r.ok)throw new Fault("Payment service unavailable. Refresh order status before retrying.",503);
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
    await rpc(uid,"image_check",{id});
    const bytes=await read(req,1500000);
    if(bytes[0]!==255||bytes[1]!==216||bytes[2]!==255||bytes.at(-2)!==255||bytes.at(-1)!==217)throw new Fault("Choose a JPEG");
    const path=crypto.randomUUID()+".jpg";
    const upload=await call(base+"/storage/v1/object/shop-images/"+path,{method:"POST",headers:{...headers,"Content-Type":"image/jpeg"},body:bytes});
    if(!upload.ok)throw new Fault("Image upload failed",503);
    return reply(await rpc(uid,"image",{id,path}));
  }
  const d=JSON.parse(new TextDecoder().decode(await read(req,64000)));
  const op=d.op;
  if(op==="snapshot")return reply({...await rpc(uid,op),uid,online:ready});
  if(op==="place"&&d.method==="online"&&!ready)throw new Fault("Test payments unavailable");
  if(publicOps.has(op))return reply(await rpc(uid,op,d));
  if(op==="refund"){
    const info=await rpc(uid,"refund_info",d);
    if(!info.id||info.status==="processed")return reply({});
    const payment=ref(info.payment,"pay");
    const r=info.provider?await gateway("refunds/"+ref(info.provider,"rfnd")):
      await gateway("payments/"+payment+"/refund",{amount:info.amount,speed:"normal",receipt:info.id},info.id);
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
