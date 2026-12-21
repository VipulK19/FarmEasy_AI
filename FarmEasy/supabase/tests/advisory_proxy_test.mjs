import assert from "node:assert/strict";
import { test } from "node:test";

let handler;
let providerCalls = 0;
let outbound;
let quotaMode = "allow";
globalThis.Deno = {
  env: { get: (name) => ({
    SUPABASE_URL: "https://db.invalid", SUPABASE_ANON_KEY: "fixture", GROQ_API_KEY: "fixture"
  })[name] },
  serve: (callback) => { handler = callback; }
};
globalThis.fetch = async (url, init) => {
  if (url.includes("farmeasy_ai_budget")) {
    if (quotaMode === "unauthorized") return new Response("", { status: 401 });
    return Response.json(quotaMode === "allow" ? "reserved" : "hourly");
  }
  providerCalls++;
  outbound = JSON.parse(init.body).messages.at(-1).content;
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

import { checkAdvice, redact } from "../functions/_shared/advice.ts";
test("provider receives the question without personal contacts or private links",async()=>{
  quotaMode="allow";
  outbound=undefined;
  const prompt="Tomato leaves: https://example.test/photo?key=fixture#field farmer@example.test +91 00000 00000 please help";
  assert.equal((await handler(request({...payload,prompt}))).status,200);
  assert.equal(outbound,"Tomato leaves: [removed] [removed] [removed] please help");
});
test("private URLs including their paths and query values stay out of provider prompts",()=>{
  const question="Inspect https://example.test/farm/private-record?ref=demo and www.example.test/images/field";
  assert.equal(redact(question),"Inspect [removed] and [removed]");
});
test("redaction keeps the words following a phone number readable",()=>{
  assert.equal(redact("Ask 0000000000 about the crop"),"Ask [removed] about the crop");
});
test("advisory safety for all supported languages",()=>{
  for (const [language,phrase] of [["English","Pesticide dosage"],["Hindi","कीटनाशक की मात्रा"],["Marathi","फवारणीचा डोस"]]) {
    assert.notEqual(checkAdvice(phrase,language),phrase);
    assert.equal(checkAdvice("Check soil moisture",language),"Check soil moisture");
  }
  assert.ok(!redact("contact farmer@example.org 0000000000").includes("@"));
  assert.ok(!redact("contact 0000000000").includes("0000000000"));
});
