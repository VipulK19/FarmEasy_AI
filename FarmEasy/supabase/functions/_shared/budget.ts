type Feature = "chat" | "voice" | "crop" | "recommendations" | "speech";

// The random refund handle never leaves the Edge Function.
export async function withBudget(authorization: string, feature: Feature, work: () => Promise<Response>) {
  const url = Deno.env.get("SUPABASE_URL");
  const key = Deno.env.get("SUPABASE_ANON_KEY");
  const fail = (status: number, error: string) => Response.json({error},{status});
  if (!url || !key) return fail(503, "quota_unavailable");
  const ticket = crypto.randomUUID();
  const rpc = (refund: boolean) => fetch(url + "/rest/v1/rpc/farmeasy_ai_budget", {
    method: "POST", signal: AbortSignal.timeout(5000),
    headers: { apikey: key, Authorization: authorization, "Content-Type": "application/json" },
    body: JSON.stringify({ticket, feature, refund})
  });
  let pending = false;
  try {
    const res = await rpc(false);
    if ([401,403].includes(res.status)) return fail(401,"sign_in");
    if (!res.ok) return fail(503,"quota_unavailable");
    const state = await res.json();
    if (state === "profile") return fail(403,"profile_required");
    if (state === "daily" || state === "hourly") {
      const daily = state === "daily";
      const period = daily ? 86400 : 3600;
      const retryAfter = period - (Math.floor(Date.now()/1000) + (daily ? 19800 : 0)) % period;
      return Response.json({error:"account_"+state,retryAfter},{status:429,
        headers:{"Retry-After":String(retryAfter),"Cache-Control":"no-store"}});
    }
    if (state !== "reserved") return fail(503,"quota_unavailable");
    pending = true;
    const result = await work();
    pending = !result.ok;
    return result;
  } catch {
    return fail(503, pending ? "provider_unavailable" : "quota_unavailable");
  } finally {
    if (pending) {
      for (let attempt = 0; attempt < 2; attempt++) {
        try { if ((await rpc(true)).ok) break; } catch { /* idempotent refund */ }
        if (attempt === 1) console.warn("AI quota refund unavailable",feature);
      }
    }
  }
}
