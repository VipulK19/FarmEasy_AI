// A push is only a wake-up hint. Android fetches private data under the active user's RLS.
import { SignJWT, importPKCS8, exportPKCS8, exportSPKI } from "npm:jose@6.1.0";

const sources: Record<string,string[]> = {
  English: ["agriculture.economictimes.indiatimes.com/rss/recentstories","agriculturepost.com/feed/","www.agrifarming.in/feed"],
  Hindi: ["www.abplive.com/agriculture/feed","www.kisanofindia.com/feed","www.krishakjagat.org/feed/"],
  Marathi: ["marathi.abplive.com/agriculture/feed","agrowon.esakal.com/stories.rss","www.tv9marathi.com/agriculture/feed"]
};
const api = Deno.env.get("SUPABASE_URL")!;
const key = Deno.env.get("SUPABASE_SERVICE_ROLE_KEY")!;
async function rpc(name:string, args:object) {
  const r = await fetch(api+"/rest/v1/rpc/"+name,{method:"POST",
    headers:{apikey:key,authorization:"Bearer "+key,"content-type":"application/json"},body:JSON.stringify(args)});
  if(!r.ok) throw Error("rpc");
  return r.json();
}
async function changed(source:string) {
  const r=await fetch("https://"+source,{signal:AbortSignal.timeout(15000),redirect:"error"});
  if(!r.ok || !r.body) return false;
  const reader=r.body.getReader(), decoder=new TextDecoder();
  let text="",size=0;
  while(true){
    const {done,value}=await reader.read();
    if(done) break;
    if((size+=value.length)>1048576){ await reader.cancel(); return false; }
    text+=decoder.decode(value,{stream:true});
  }
  const dates=Array.from(text.matchAll(/<item\b[^>]*>[\s\S]*?<pubDate>([^<]+)<\/pubDate>/gi),
    m=>Date.parse(m[1])).filter(t=>Number.isFinite(t)&&t<=Date.now());
  if(!dates.length) return false;
  return await rpc("record_farm_feed",{source,stamp:Math.max(...dates)})===true;
}
async function vaultAccount(){
  let pem=await rpc("farm_sender_key",{});
  const client_email="farmeasy-fcm-sender@farmeasy-517516.iam.gserviceaccount.com";
  if(!pem){
    const {default:forge}=await import("npm:node-forge@1.3.1");
    const pair=await crypto.subtle.generateKey({name:"RSASSA-PKCS1-v1_5",modulusLength:2048,
      publicExponent:new Uint8Array([1,0,1]),hash:"SHA-256"},true,["sign","verify"]);
    const privateKey=await exportPKCS8(pair.privateKey);
    const cert=forge.pki.createCertificate();
    cert.publicKey=forge.pki.publicKeyFromPem(await exportSPKI(pair.publicKey));
    cert.serialNumber="01"+crypto.randomUUID().replaceAll("-","");
    cert.validity.notBefore=new Date(Date.now()-300000);
    cert.validity.notAfter=new Date(Date.now()+365*86400000);
    const name=[{name:"commonName",value:"FarmEasy FCM Sender"}];
    cert.setSubject(name);
    cert.setIssuer(name);
    cert.sign(forge.pki.privateKeyFromPem(privateKey),forge.md.sha256.create());
    pem=await rpc("farm_sender_key",{initial_key:privateKey,certificate:forge.pki.certificateToPem(cert)});
  }
  return {client_email,project_id:"farmeasy-517516",private_key:pem};
}
async function accessToken(account:Record<string,string>){
  if(account.project_id!=="farmeasy-517516" || account.client_email!=="farmeasy-fcm-sender@farmeasy-517516.iam.gserviceaccount.com") throw Error("sender");
  const url="https://oauth2.googleapis.com/token";
  const assertion=await new SignJWT({scope:"https://www.googleapis.com/auth/firebase.messaging"})
    .setProtectedHeader({alg:"RS256"}).setIssuer(account.client_email).setAudience(url)
    .setIssuedAt().setExpirationTime("5m").sign(await importPKCS8(account.private_key,"RS256"));
  const result=await fetch(url,{method:"POST",body:new URLSearchParams({grant_type:"urn:ietf:params:oauth:grant-type:jwt-bearer",assertion})});
  if(!result.ok) throw Error("oauth");
  return (await result.json()).access_token;
}
type Device={lang:string,token:string};
Deno.serve(async req=>{
  if(req.method!=="POST") return new Response(null,{status:405});
  try{
    const {ticket}=await req.json();
    if(typeof ticket!=="string" || !/^[0-9a-f]{8}(-[0-9a-f]{4}){3}-[0-9a-f]{12}$/.test(ticket)) return new Response(null,{status:400});
    const job=await rpc("claim_farm_push",{job:ticket});
    if(!job) return new Response(null,{status:403});
    const configured=Deno.env.get("FCM_SERVICE_ACCOUNT_JSON");
    const account=configured?JSON.parse(configured):await vaultAccount();
    const devices:Device[]=job.devices;
    // The device's profile language localizes labels only. Send a single sync
    // hint per device even when several publishers update in the same interval.
    let send = !job.news;
    if (job.news && devices.length) {
      const changes = await Promise.allSettled(Object.values(sources).flat().map(changed));
      send = changes.some(result => result.status === "fulfilled" && result.value);
    }
    // Existing 15-minute news cron also checks the hourly reminder window.
    // No profile fields are transmitted. Coalesce concurrent hints into one push.
    const slots = new Map<string,string>();
    if (job.news && devices.length) {
      try {
        for (const entry of await rpc("claim_farm_tips", {})) slots.set(entry.token,String(entry.slot));
      } catch { console.warn("Reminder claim unavailable"); }
    }
    const recipients = send ? devices : devices.filter(d=>slots.has(d.token));
    let delivered=0;
    if(recipients.length){
      const auth=await accessToken(account);
      const kind=!job.news?"market":send?"news":"tip";
      for(let i=0;i<recipients.length;i+=10) await Promise.allSettled(recipients.slice(i,i+10).map(async d=>{
        const r=await fetch("https://fcm.googleapis.com/v1/projects/farmeasy-517516/messages:send",{
          method:"POST",headers:{authorization:"Bearer "+auth,"content-type":"application/json"},
          body:JSON.stringify({message:{token:d.token,data:{kind,tip_slot:slots.get(d.token)},android:{priority:job.news?"NORMAL":"HIGH",collapse_key:kind,ttl:kind==="tip"?"1200s":"3600s"}}})
        });
        await r.body?.cancel();
        if(r.ok) delivered++;
      }));
    }
    return Response.json({accepted:delivered,requested:recipients.length},{status:delivered===recipients.length?200:502});
  }catch{return new Response(null,{status:500})}
});
