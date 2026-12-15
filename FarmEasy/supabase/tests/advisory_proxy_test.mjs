import assert from "node:assert/strict";
import { test } from "node:test";

let handler;
let providerCalls = 0;
let quotaMode = "allow";
globalThis.Deno = {
  env: { get: (name) => ({
    SUPABASE_URL: "https://db.invalid", SUPABASE_ANON_KEY: "fixture", GROQ_API_KEY: "fixture"
  })[name] },
  serve: (callback) => { handler = callback; }
};
globalThis.fetch = async (url) => {
  if (url.includes("farmeasy_ai_budget")) {
    if (quotaMode === "unauthorized") return new Response("", { status: 401 });
    return Response.json(quotaMode === "allow" ? "reserved" : "hourly");
  }
  providerCalls++;
  return Response.json({ choices: [{ message: { content: "Test response" } }] });
};

await import("../functions/groq-advisory/index.ts");

const url = "https://function.invalid";
const payload = { language: "English", prompt: "Tomato symptoms" };
function request(data, authorization = "Bearer test") {
  return new Request(url, { method: "POST", headers: { Authorization: authorization }, body: JSON.stringify(data) });
}

test("rejects GET", async () => assert.equal((await handler(new Request(url))).status, 405));
test("requires a bearer token", async () => assert.equal((await handler(request(payload, ""))).status, 401));
test("rejects an unsupported language", async () => {
  assert.equal((await handler(request({ ...payload, language: "invalid" }))).status, 400);
});
test("rejects an oversized request", async () => {
  assert.equal((await handler(request({ ...payload, prompt: "x".repeat(17000) }))).status, 413);
});
test("rejects unauthorized callers before contacting Groq", async () => {
  quotaMode = "unauthorized";
  assert.equal((await handler(request(payload))).status, 401);
  assert.equal(providerCalls, 0);
});
test("enforces quota before contacting Groq", async () => {
  quotaMode = "limit";
  assert.equal((await handler(request(payload))).status, 429);
  assert.equal(providerCalls, 0);
});
test("returns successful advisory text", async () => {
  quotaMode = "allow";
  const result = await (await handler(request(payload))).json();
  assert.equal(result.answer, "Test response");
  assert.equal(result.advisory.provider, "groq");
  assert.deepEqual(Object.keys(result.advisory).sort(), ["model", "ms", "provider", "tokens"]);
  assert.equal(providerCalls, 1);
});
