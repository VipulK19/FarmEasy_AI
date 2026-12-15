import { withBudget } from "./budget.ts";

const maxBytes = 16000 * 2 * 15;
const fail = (status: number, error: string) => Response.json({error}, {status});

// Only accept bounded, raw 16 kHz mono signed PCM. Build our own WAV header so
// arbitrary containers, URLs, metadata and misleading durations cannot pass through.
export async function transcribe(request: Request, authorization: string) {
  if (request.headers.get("X-FarmEasy-Speech") !== "whisper-opt-in-v1") return fail(400,"opt_in_required");
  const key = Deno.env.get("GROQ_API_KEY");
  if (!key) return fail(503,"speech_unavailable");
  const reader = request.body?.getReader();
  if (!reader) return fail(400,"missing_audio");
  const buffer = new Uint8Array(44 + maxBytes);
  let size = 0;
  try {
    while (true) {
      const {done,value} = await reader.read();
      if (done) break;
      if (size + value.length > maxBytes) {
        await reader.cancel();
        return fail(413,"audio_too_long");
      }
      buffer.set(value,44 + size);
      size += value.length;
    }
  } catch { return fail(400,"invalid_audio"); }
  finally { reader.releaseLock(); }
  if (size < 9600 || size % 2) return fail(400,"invalid_audio");
  const view = new DataView(buffer.buffer);
  let active = 0;
  for (let i=44; i<44+size; i+=2) if (Math.abs(view.getInt16(i,true)) > 180) active++;
  if (active < 400) return fail(422,"no_speech");
  const ascii = (pos: number, text: string) => buffer.set(new TextEncoder().encode(text),pos);
  ascii(0,"RIFF"); view.setUint32(4,36+size,true); ascii(8,"WAVEfmt ");
  view.setUint32(16,16,true); view.setUint16(20,1,true); view.setUint16(22,1,true);
  view.setUint32(24,16000,true); view.setUint32(28,32000,true);
  view.setUint16(32,2,true); view.setUint16(34,16,true); ascii(36,"data"); view.setUint32(40,size,true);
  return withBudget(authorization,"speech",async () => {
    const form = new FormData();
    form.append("model","whisper-large-v3");
    form.append("response_format","verbose_json");
    form.append("file",new Blob([buffer.slice(0,44+size)],{type:"audio/wav"}),"question.wav");
    const result = await fetch("https://api.groq.com/openai/v1/audio/transcriptions",{
      method:"POST", signal:AbortSignal.timeout(18000), headers:{Authorization:"Bearer "+key}, body:form
    });
    if (!result.ok) {
      await result.body?.cancel();
      return fail(503,result.status === 429 ? "speech_busy" : "speech_unavailable");
    }
    const {text, language, segments} = await result.json();
    if (typeof text !== "string" || !text.trim() || text.length > 1500 ||
        (Array.isArray(segments) && segments.every(s => s.no_speech_prob > 0.65))) return fail(422,"no_speech");
    return Response.json({text:text.trim(),language:typeof language === "string" ? language : ""},
      { headers:{"Cache-Control":"no-store"} });
  });
}
