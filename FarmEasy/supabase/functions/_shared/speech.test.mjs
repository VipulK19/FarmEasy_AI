import test from "node:test";
import assert from "node:assert/strict";
let handler;
globalThis.Deno = { env:{get: k => k}, serve:fn=>handler=fn };
await import("../groq-advisory/index.ts");

function recording(body, opt = true) {
  return new Request("https://example.org", {method:"POST",body,headers:{
    Authorization:"Bearer test","Content-Type":"application/octet-stream",
    "X-FarmEasy-Speech":opt ? "whisper-opt-in-v1" : ""
  }});
}
test("rejects missing consent, silence and oversized audio before quota", async () => {
  globalThis.fetch = () => assert.fail();
  assert.equal((await handler(recording(new Uint8Array(10000),false))).status,400);
  assert.equal((await handler(recording(new Uint8Array(10000)))).status,422);
  assert.equal((await handler(recording(new Uint8Array(480001)))).status,413);
});
test("Whisper receives only WAV audio, failed transcription refunds the same ticket", async () => {
  for (const ok of [true,false]) {
    const requests = [];
    globalThis.fetch = async (url, opts) => {
      if (url.includes("rpc/")) {
        requests.push(JSON.parse(opts.body));
        return Response.json("reserved");
      }
      assert.equal(url,"https://api.groq.com/openai/v1/audio/transcriptions");
      assert.equal(opts.body.get("model"),"whisper-large-v3");
      const wav = new DataView(await opts.body.get("file").arrayBuffer());
      assert.equal(wav.getUint32(24,true),16000);
      assert.equal(wav.getUint32(40,true),32000);
      return ok ? Response.json({text:"हवामान",language:"marathi"}) : new Response(null,{status:429});
    };
    const result = await handler(recording(new Uint8Array(32000).fill(10)));
    assert.equal(result.status,ok ? 200 : 503);
    assert.equal(requests[0].feature,"speech");
    assert.equal(requests.length,ok ? 1 : 2);
    if (!ok) assert.deepEqual(requests[1],{...requests[0],refund:true});
  }
});
test("daily limit stops the model and reports reset time", async () => {
  let calls = 0;
  globalThis.fetch = async () => { calls++; return Response.json("daily"); };
  const reply = await handler(recording(new Uint8Array(32000).fill(10)));
  assert.equal(calls,1);
  assert.equal(reply.status,429);
  assert.ok(Number(reply.headers.get("Retry-After")) > 0);
});
test("failed text requests refund the requested feature once", async () => {
  for (const feature of ["voice","recommendations","chat"]) {
    const calls = [];
    globalThis.fetch = async (url,opts) => {
      if (!url.includes("/rpc/")) return new Response(null,{status:500});
      calls.push(JSON.parse(opts.body));
      return Response.json("reserved");
    };
    const res = await handler(new Request("https://example.org",{method:"POST",headers:{authorization:"Bearer test"},
      body:JSON.stringify({feature,language:"English",prompt:"when to water?"})}));
    assert.equal(res.status,503);
    assert.equal(calls[0].feature,feature);
    assert.deepEqual(calls[1],{...calls[0],refund:true});
  }
});
