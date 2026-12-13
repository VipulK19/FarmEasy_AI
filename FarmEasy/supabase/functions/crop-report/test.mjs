// Run with Node 24. All provider and Supabase calls are simulated.
import test from "node:test";
import assert from "node:assert/strict";
let handler;
globalThis.Deno = { env: {get: () => "mock"}, serve: fn => handler = fn };
await import("./index.ts");

const vision = {
  clear:true, crop:"tomato", part:"leaf", status:"disease", condition:"early blight",
  observed:"Brown patches with concentric rings on older leaves"
};
const advice = {
  title:"Early blight", cause:"A possible fungal infection", damage:"Loss of leaf area",
  organic:"Keep debris off leaves", action:"Inspect nearby leaves", prevention:"Clean tools",
  regional:"Check leaf wetness"
};
const body = {image:"/9j/" + "A".repeat(128), language:"English"};
async function run(candidate, extra = {}, response = advice) {
  let calls = 0;
  globalThis.fetch = async () => {
    if (++calls === 1) return Response.json(true);
    return Response.json({choices:[{message:{content:JSON.stringify(calls === 2 ? candidate : response)}}]});
  };
  const result = await handler(new Request("https://example.invalid", {
    method:"POST",headers:{authorization:"Bearer test"},body:JSON.stringify({...body,...extra})
  }));
  return {status:result.status, data:await result.json(), calls};
}

test("rejects unclear, unsupported, crop-only, contradictory and evidence-free responses before advice", async () => {
  for (const override of [{clear:false},{crop:"cactus"},{condition:"tomato"},{observed:""},
    {status:"healthy"},{part:"unknown"},{status:"uncertain"},{crop:"apple"}]) {
    const {data,calls} = await run({...vision,...override});
    assert.equal(data.status,"uncertain");
    assert.equal(calls,2);
  }
});

test("route and accepted leaf prediction are independent vetoes", async () => {
  for (const extra of [{route:"leaf:Potato"},{route:"produce:apple"},{local:"Tomato - healthy"}]) {
    assert.equal((await run(vision,extra)).data.reason,"disagreement");
  }
  const matching = await run(vision,{route:"leaf:Tomato",local:"Tomato - Early blight"});
  assert.equal(matching.data.condition,vision.condition);
  assert.equal((await run(vision)).data.condition,"abnormal leaf symptoms");
});

test("healthy, decay, pest and possible deficiency retain distinct status codes",async () => {
  for (const [status,condition] of [["healthy","no visible damage"],["disease","visible decay"],
      ["pest","chewing damage"],["nutrient","possible nutrient stress"]]) {
    const {data} = await run({...vision,status,condition});
    assert.equal(data.status,status);
    assert.equal(data.confidence,undefined);
    assert.equal(data.severity,undefined);
  }
});

test("unsafe sections are omitted and invalid requests rejected", async () => {
  const {data} = await run(vision,{}, {...advice,action:"spray 99 ml",organic:"खुराक १२"});
  assert.doesNotMatch(JSON.stringify(data),/99|१२/);
  assert.equal((await run(vision,{image:"bad"})).status,400);
  assert.equal((await run(vision,{language:"bad"})).status,400);
  assert.equal((await run(vision,{}, {...advice,title:"tomato"})).status,502);
});
