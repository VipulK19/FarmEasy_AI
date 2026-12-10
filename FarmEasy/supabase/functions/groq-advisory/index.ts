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
  const groqKey = Deno.env.get("GROQ_API_KEY");
  if (!url || !key || !groqKey) return respond(503, { error: "Advisory not configured" });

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

    const upstream = await fetch("https://api.groq.com/openai/v1/chat/completions", {
      method: "POST",
      headers: { Authorization: "Bearer " + groqKey, "Content-Type": "application/json" },
      signal: AbortSignal.timeout(12000),
      body: JSON.stringify({
        model: Deno.env.get("GROQ_MODEL") ?? "openai/gpt-oss-120b",
        max_completion_tokens: 900,
        temperature: 0.3,
        messages: [{
          role: "system",
          content: "Provide tentative agricultural guidance for Indian farmers in " + language +
            ". Never invent government benefits, market prices or pesticide doses. Use local extension for confirmation. " +
            "Keep sections explicitly requested by the supplied prompt and omit personal identifiers.",
        }, { role: "user", content: prompt }],
      }),
    });
    if (!upstream.ok) return respond(503, { error: "Advisory provider unavailable" });
    const answer = (await upstream.json())?.choices?.[0]?.message?.content;
    if (typeof answer !== "string" || !answer.trim()) return respond(502, { error: "Empty advisory" });
    return respond(200, { answer: answer.trim() });
  } catch {
    return respond(503, { error: "Advisory temporarily unavailable" });
  }
});
