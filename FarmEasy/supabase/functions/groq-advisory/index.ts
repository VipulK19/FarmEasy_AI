import { complete, providers, ProviderLimit } from "../_shared/ai.ts";

const respond = (status: number, body: Record<string, unknown>) =>
  Response.json(body, { status, headers: { "Cache-Control": "no-store" } });

Deno.serve(async (request) => {
  if (request.method !== "POST") return respond(405, { error: "Method unavailable" });
  const authorization = request.headers.get("Authorization");
  if (!authorization?.startsWith("Bearer ")) return respond(401, { error: "Sign in required" });

  let input: { prompt?: unknown; language?: unknown } | null;
  try {
    const reader = request.body?.getReader();
    if (!reader) return respond(400, { error: "Missing request" });
    const decoder = new TextDecoder();
    let bytes = 0;
    let text = "";
    try {
      while (true) {
        const chunk = await reader.read();
        if (chunk.done) break;
        bytes += chunk.value.length;
        if (bytes > 16000) {
          await reader.cancel();
          return respond(413, { error: "Request too large" });
        }
        text += decoder.decode(chunk.value, { stream: true });
      }
      input = JSON.parse(text + decoder.decode());
    } finally {
      reader.releaseLock();
    }
  } catch {
    return respond(400, { error: "Invalid JSON" });
  }

  const prompt = typeof input?.prompt === "string" ? input.prompt.trim() : "";
  const language = input?.language;
  if (!prompt || prompt.length > 3000 || typeof language !== "string" || !["English", "Hindi", "Marathi"].includes(language)) {
    return respond(400, { error: "Invalid advisory prompt or language" });
  }
  const url = Deno.env.get("SUPABASE_URL");
  const key = Deno.env.get("SUPABASE_ANON_KEY");
  const order = providers(request);
  if (!url || !key || !order.length) return respond(503, { error: "Advisory not configured" });

  try {
    // PostgREST verifies the caller's JWT and atomically consumes their own allowance.
    const quota = await fetch(url + "/rest/v1/rpc/consume_advisory_quota", {
      method: "POST",
      headers: { apikey: key, Authorization: authorization, "Content-Type": "application/json" },
      body: "{}",
      signal: AbortSignal.timeout(5000),
    });
    if ([401, 403].includes(quota.status)) return respond(401, { error: "Sign in required" });
    if (!quota.ok) return respond(503, { error: "Advisory temporarily unavailable" });
    if (await quota.json() !== true) return respond(429, { error: "Advisory limit reached or onboarding is required" });

    const result = await complete(order, {
      prompt,
      system: "Give practical, tentative guidance for Indian farmers in " + language +
        ". Answer only in that language. Use everyday words and short sentences. " +
        (language === "Marathi" ? "शेतकऱ्याला समजेल अशा नैसर्गिक मराठीत लिहा. हिंदी शब्द टाळा. " :
          language === "Hindi" ? "सरल हिंदी में जवाब दें। " : "") +
        "Never invent benefits, prices, weather or pesticide doses. " +
        "Recommend local extension for confirmation. Preserve the requested format and omit personal identifiers."
    });
    const { value: answer, provider, model, ms, tokens } = result;
    return respond(200, { answer, advisory: { provider, model, ms, tokens } });
  } catch (e) {
    if (e instanceof ProviderLimit) return Response.json({ error: "provider_busy" }, {
      status: 503, headers: { "Retry-After": String(Math.ceil(e.seconds)), "Cache-Control": "no-store" }
    });
    if (e instanceof Error && /^\d{3}$/.test(e.message)) return respond(503, { error: "provider_" + e.message });
    return respond(503, { error: "Advisory temporarily unavailable" });
  }
});
