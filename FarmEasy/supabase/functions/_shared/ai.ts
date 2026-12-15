// Fixed destinations. The device never supplies an API key, endpoint or model ID.
type Provider = "nvidia" | "groq";
type Stage = "chat" | "vision" | "advice";
type Options = { prompt: string; system?: string; jpeg?: string };

export class ProviderLimit extends Error {
  readonly seconds: number;
  readonly stage: Stage;
  constructor(seconds: number, stage: Stage) {
    super("provider_429");
    this.seconds = seconds;
    this.stage = stage;
  }
}

// Clients predating the updated data-sharing notice use Groq alone.
export function providers(request: Request): Provider[] {
  const mode = request.headers.get("X-FarmEasy-AI");
  const order: Provider[] = mode === "nvidia-only" ? ["nvidia"] :
    mode === "dual-v1" && Deno.env.get("FARMEASY_AI_PRIMARY") !== "groq" ?
      ["nvidia", "groq"] : ["groq"];
  return order.filter(p => !!keyFor(p));
}

function keyFor(p: Provider) {
  return Deno.env.get(p === "nvidia" ? "NVIDIA_API_KEY" : "GROQ_API_KEY")?.trim();
}

function modelFor(p: Provider, vision: boolean) {
  if (p === "nvidia") return vision ?
    Deno.env.get("NVIDIA_VISION_MODEL") || "nvidia/nemotron-3-nano-omni-30b-a3b-reasoning" :
    Deno.env.get("NVIDIA_TEXT_MODEL") || "nvidia/nemotron-3-ultra-550b-a55b";
  return vision ? Deno.env.get("GROQ_VISION_MODEL") || "qwen/qwen3.8-27b" :
    Deno.env.get("GROQ_MODEL") || "openai/gpt-oss-120b";
}

class Unavailable extends Error {}

// Per warm worker and model. Avoid adding latency and load while a provider
// has explicitly asked us to back off. Never expand the user's daily budget.
const cooldown = new Map<string,number>();

export async function complete(order: Provider[], { prompt, system, jpeg }: Options) {
  const stage = jpeg ? "vision" : system ? "chat" : "advice";
  const limit = jpeg ? 1300 : system ? 900 : 1500;
  const messages = [
    ...(system ? [{ role: "system", content: system }] : []),
    { role: "user", content: jpeg ? [
      { type: "text", text: prompt },
      { type: "image_url", image_url: { url: "data:image/jpeg;base64," + jpeg } }
    ] : prompt }
  ];
  for (const [i, provider] of order.entries()) {
    const nvidia = provider === "nvidia";
    const model = modelFor(provider, !!jpeg);
    const remaining = (cooldown.get(provider + model) ?? 0) - Date.now();
    if (remaining > 0) {
      if (i + 1 < order.length) continue;
      throw new ProviderLimit(remaining / 1000, stage);
    }
    const endpoint = nvidia ? "https://integrate.api.nvidia.com/v1/chat/completions" :
      "https://api.groq.com/openai/v1/chat/completions";
    const started = Date.now();
    try {
      const response = await fetch(endpoint, {
        method: "POST",
        signal: AbortSignal.timeout(system ? 18000 : nvidia ? 24000 : 18000),
        headers: { Authorization: "Bearer " + keyFor(provider), "Content-Type": "application/json" },
        body: JSON.stringify({
          model, messages, temperature: system ? 0.3 : 0, stream: false,
          ...(nvidia ? { max_tokens: limit, chat_template_kwargs: { enable_thinking: false } } :
            { max_completion_tokens: limit, ...(model.startsWith("openai/") ? { reasoning_effort: "low" } : {}) }),
          ...(!system && !nvidia ? { response_format: { type: "json_object" } } : {})
        })
      });
      if (!response.ok) {
        await response.body?.cancel();
        if (response.status === 429) {
          const seconds = Number(response.headers.get("retry-after"));
          const delay = Number.isFinite(seconds) && seconds > 0 ? Math.min(seconds,3600) : 60;
          cooldown.set(provider + model, Date.now() + delay * 1000);
          throw new ProviderLimit(delay, stage);
        }
        if ([401, 404, 408, 410, 413].includes(response.status) || response.status >= 500)
          throw new Unavailable(String(response.status));
        throw new Error(String(response.status));
      }
      const result = await response.json();
      const choice = result?.choices?.[0];
      if (choice?.message?.refusal || choice?.finish_reason === "content_filter") throw new Error("refused");
      const raw = choice?.message?.content;
      if (typeof raw !== "string" || !raw.trim() || choice.finish_reason === "length")
        throw new Unavailable("incomplete");
      const text = raw.trim().replace(/^<think>[\s\S]*?<\/think>\s*/i, "");
      if (!text || /<\/?think>/i.test(text)) throw new Unavailable("incomplete");
      const value = system ? text : JSON.parse(text.replace(/^```(?:json)?\s*([\s\S]*?)\s*```$/i, "$1"));
      if (!system && (!value || typeof value !== "object" || Array.isArray(value)))
        throw new Unavailable("format");
      return { value, provider, model, ms: Date.now() - started,
        tokens: result.usage?.total_tokens ?? null };
    } catch (e) {
      const retry = e instanceof ProviderLimit || e instanceof Unavailable || e instanceof SyntaxError ||
        e instanceof TypeError || (e instanceof DOMException && ["TimeoutError","AbortError"].includes(e.name));
      if (!retry || i + 1 === order.length) throw e;
      // No prompt, image, key or upstream error body in logs.
      console.warn("AI fallback", provider, stage, e instanceof ProviderLimit ? "limited" : "unavailable");
    }
  }
  throw new Error("unconfigured");
}
