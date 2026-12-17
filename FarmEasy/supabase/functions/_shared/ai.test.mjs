import test from "node:test";
import assert from "node:assert/strict";
import { complete, providers, ProviderLimit } from "./ai.ts";

let handler;
const env = { NVIDIA_API_KEY: "nim", GROQ_API_KEY: "groq", SUPABASE_URL: "https://example.org", SUPABASE_ANON_KEY: "anon" };
globalThis.Deno = { env: { get: k => env[k] }, serve: fn => handler = fn };
await import("../groq-advisory/index.ts");
const request = (mode = "") => new Request("https://example.org", {
  method: "POST", headers: { "X-FarmEasy-AI":mode, authorization:"Bearer user" },
  body: JSON.stringify({ prompt:"When should I check irrigation?", language:"Marathi" })
});
const answer = content => Response.json({choices:[{message:{content}}]});

test("legacy clients and rollback never share inputs with a new provider", () => {
  assert.deepEqual(providers(request()), ["groq"]);
  assert.deepEqual(providers(request("unknown")), ["groq"]);
  assert.deepEqual(providers(request("dual-v1")), ["groq","nvidia"]);
  delete env.GROQ_API_KEY;
  assert.deepEqual(providers(request("dual-v1")), ["nvidia"]);
  assert.deepEqual(providers(request()), []);
  env.GROQ_API_KEY = "groq";
  env.FARMEASY_AI_PRIMARY = "groq";
  assert.deepEqual(providers(request("dual-v1")), ["groq"]);
  delete env.FARMEASY_AI_PRIMARY;
  delete env.NVIDIA_API_KEY;
  assert.deepEqual(providers(request("dual-v1")), ["groq"]);
  assert.deepEqual(providers(request("nvidia-only")), []);
  env.NVIDIA_API_KEY = "nim";
});

test("app quota prevents all provider calls", async () => {
  let calls = 0;
  globalThis.fetch = async () => { calls++; return Response.json("hourly"); };
  assert.equal((await handler(request("dual-v1"))).status, 429);
  assert.equal(calls,1);
});

test("one quota charge for a rate limited primary and successful backup", async () => {
  const calls = [];
  env.GROQ_MODEL = "openai/gpt-oss-testing";
  globalThis.fetch = async (url, options) => {
    calls.push([new URL(url).host, options.headers.Authorization]);
    if (url.includes("/rpc/")) return Response.json("reserved");
    const input = JSON.parse(options.body);
    assert.match(input.messages[0].content,/Marathi/);
    if (url.includes("groq")) {
      assert.match(input.model,/gpt-oss/);
      return new Response(null,{status:429});
    }
    return answer("जमीन तपासा.");
  };
  const result = await (await handler(request("dual-v1"))).json();
  assert.equal(result.advisory.provider,"nvidia");
  delete env.GROQ_MODEL;
  assert.deepEqual(calls,[["example.org","Bearer user"],["api.groq.com","Bearer groq"],["integrate.api.nvidia.com","Bearer nim"]]);
});

test("healthy Groq responds alone for chat, vision and crop advice", async () => {
  const models = [];
  globalThis.fetch = async (url, options) => {
    assert.equal(new URL(url).host, "api.groq.com");
    models.push(JSON.parse(options.body).model);
    return answer('{"ok":true}');
  };
  for (const input of [{system:"chat"}, {jpeg:"ABCD"}, {}]) {
    await complete(providers(request("dual-v1")), {prompt:"check", ...input});
  }
  assert.deepEqual(models, ["openai/gpt-oss-120b","qwen/qwen3.8-27b","openai/gpt-oss-120b"]);
});

test("Omni gets JPEG, uncertain evidence is final, only final text leaves the adapter", async () => {
  let calls = 0;
  globalThis.fetch = async (_, options) => {
    calls++;
    const input = JSON.parse(options.body);
    assert.match(input.model,/nano-omni/);
    assert.equal(input.messages[0].content[1].image_url.url,"data:image/jpeg;base64,ABCD");
    return answer('<think>internal</think>{"clear":false}');
  };
  const vision = await complete(["nvidia","groq"],{jpeg:"ABCD",prompt:"check"});
  assert.deepEqual(vision.value,{clear:false});
  assert.equal(calls,1);
});

test("failover for transient errors, no retry on explicit refusals", async () => {
  for (const error of [410, 503, "malformed", "timeout", "refused"]) {
    let calls = 0;
    globalThis.fetch = async () => {
      if (++calls > 1) return answer('{"title":"OK"}');
      if (error === "malformed") return answer("bad");
      if (error === "timeout") throw new DOMException("timeout","TimeoutError");
      if (error === "refused") return Response.json({choices:[{message:{refusal:"blocked"}}]});
      return new Response(null,{status:error});
    };
    const run = complete(["nvidia","groq"],{prompt:"advice"});
    if (error === "refused") { await assert.rejects(run); assert.equal(calls,1); }
    else assert.equal((await run).provider,"groq");
  }
  globalThis.fetch = async () => new Response(null,{status:429});
  await assert.rejects(complete(["nvidia","groq"],{prompt:"advice"}), ProviderLimit);
});
