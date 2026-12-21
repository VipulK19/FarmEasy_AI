import { cleanJpeg } from "./jpeg.ts";

export async function savePhoto(req: Request, authorization: string) {
  const fail = (status:number) => Response.json({error:"photo_not_saved"},{status});
  const base = Deno.env.get("SUPABASE_URL");
  const service = Deno.env.get("SUPABASE_SERVICE_ROLE_KEY");
  const key = Deno.env.get("SUPABASE_ANON_KEY");
  if (!base || !service || !key) return fail(503);
  const id = req.headers.get("X-Report-Id") ?? "";
  if (!/^[0-9a-f]{8}-(?:[0-9a-f]{4}-){3}[0-9a-f]{12}$/.test(id)) return fail(400);
  try {
    const user = await fetch(base+"/auth/v1/user",{
      headers:{apikey:key,Authorization:authorization},signal:AbortSignal.timeout(6000)
    });
    if(!user.ok) return fail(401);
    const uid = (await user.json()).id;
    if(typeof uid!=="string" || !/^[0-9a-f-]{36}$/.test(uid)) return fail(401);
    const reader = req.body?.getReader();
    if(!reader) return fail(400);
    const data = new Uint8Array(1000000);
    let size = 0;
    while(true){
      const {value,done} = await reader.read();
      if(done)break;
      if(size+value.length>data.length){await reader.cancel();return fail(413);}
      data.set(value,size);
      size+=value.length;
    }
    const clean = cleanJpeg(data.subarray(0,size),1000000,1024);
    if(!clean) return fail(400);
    const saved = await fetch(base+"/storage/v1/object/crop-reports/"+uid+"/"+id+".jpg",{
      method:"POST",headers:{apikey:service,Authorization:"Bearer "+service,"Content-Type":"image/jpeg","cache-control":"0"},
      body:new Uint8Array(clean),signal:AbortSignal.timeout(12000)
    });
    return saved.ok ? Response.json({saved:true}) : fail(502);
  } catch { return fail(503); }
}
