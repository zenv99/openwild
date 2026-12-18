// Pl@ntNet identification through the relay, so the app carries no Pl@ntNet key. The key is the Worker
// secret PLANTNET_API_KEY. Photos are read from the request, forwarded once and dropped: nothing is stored,
// logged or written anywhere. Limits: per install (a random id the app makes for itself, not a device ID),
// and a daily total kept under Pl@ntNet's free tier (about 500 identifications a day).

import { BadRequest, LIMITS } from "./validate.js";
import { requireOnlineUnlock } from "./unlock.js";

export const PLANTNET_ORIGIN = "https://my-api.plantnet.org";
export const PN = {
  maxPhotos: 5,
  maxPhotoBytes: 1_500_000, // the app sends 1280 px JPEGs, about 300 KB
  maxRequestBytes: 6_000_000,
  upstreamMs: 25_000,
  dailyTotal: 450, // free tier is ~500; keep a margin for retries
  dailyPerInstall: 30,
};
const ORGANS = new Set(["auto", "leaf", "flower", "fruit", "bark", "habit", "other"]);
const INSTALL = /^[0-9a-f]{32}$/;

const jsonReply = (body, status, extra = {}) =>
  new Response(JSON.stringify(body), {
    status,
    headers: { "Content-Type": "application/json", "Cache-Control": "no-store", "X-Content-Type-Options": "nosniff", ...extra },
  });

export const busy = (why) => jsonReply({ error: "busy", why }, 429, { "Retry-After": "300" });

const day = () => new Date().toISOString().slice(0, 10);

/** Counts one use against [key] for today. Returns false when the cap is already reached. KV is approximate; that is fine for a margin-protected cap. */
async function take(kv, key, cap) {
  if (!kv) return true;
  const n = Number((await kv.get(key)) || "0");
  if (n >= cap) return false;
  await kv.put(key, String(n + 1), { expirationTtl: 172800 });
  return true;
}

const isJpeg = (b) => b.length > 4 && b[0] === 0xff && b[1] === 0xd8 && b[b.length - 2] === 0xff && b[b.length - 1] === 0xd9;

export async function plantnet(request, env) {
  const blocked = await requireOnlineUnlock(request, env);
  if (blocked) return blocked;
  if (!env.PLANTNET_API_KEY) return jsonReply({ error: "not set up" }, 503, { "Retry-After": "3600" });
  const install = request.headers.get("X-Install-Id") || "";
  if (!INSTALL.test(install)) throw new BadRequest("bad install id");
  if (!(request.headers.get("Content-Type") || "").startsWith("multipart/form-data")) throw new BadRequest("expected multipart", 415);
  if (Number(request.headers.get("Content-Length") || "0") > PN.maxRequestBytes) throw new BadRequest("too large", 413);

  if (env.RL_PLANTNET) {
    const { success } = await env.RL_PLANTNET.limit({ key: "pn:" + install });
    if (!success) return busy("install");
  }

  let form;
  try {
    form = await request.formData();
  } catch {
    throw new BadRequest("bad form");
  }
  const images = form.getAll("images");
  const organs = form.getAll("organs").map(String);
  if (images.length < 1 || images.length > PN.maxPhotos || organs.length !== images.length) throw new BadRequest("bad photos");
  const out = new FormData();
  let total = 0;
  for (let i = 0; i < images.length; i++) {
    const f = images[i];
    if (typeof f === "string" || f.size > PN.maxPhotoBytes) throw new BadRequest("bad photo", 413);
    const bytes = new Uint8Array(await f.arrayBuffer());
    total += bytes.length;
    if (!isJpeg(bytes)) throw new BadRequest("not a JPEG", 415);
    if (!ORGANS.has(organs[i])) throw new BadRequest("bad organ");
    out.append("images", new Blob([bytes], { type: "image/jpeg" }), "p" + i + ".jpg");
    out.append("organs", organs[i]);
  }
  if (total > PN.maxRequestBytes) throw new BadRequest("too large", 413);

  // Only after the request is valid does it count against the daily caps.
  const d = day();
  if (!(await take(env.SETUP_KV, "pn:" + d + ":" + install, PN.dailyPerInstall))) return busy("install_daily");
  if (!(await take(env.SETUP_KV, "pn:" + d + ":all", PN.dailyTotal))) return busy("daily");

  let res;
  try {
    res = await fetch(
      PLANTNET_ORIGIN + "/v2/identify/all?no-reject=true&lang=en&api-key=" + encodeURIComponent(env.PLANTNET_API_KEY),
      { method: "POST", body: out, headers: { Accept: "application/json" }, signal: AbortSignal.timeout(PN.upstreamMs) },
    );
  } catch (e) {
    const timeout = e && (e.name === "TimeoutError" || e.name === "AbortError");
    return jsonReply({ error: timeout ? "timeout" : "unreachable" }, timeout ? 504 : 502);
  }
  if (res.status === 429) return busy("upstream");
  if (res.status === 404) return jsonReply({ error: "none" }, 404);
  if (!res.ok) return jsonReply({ error: "upstream" }, 502); // never forward Pl@ntNet's body or status for 401/403 (key problems)
  const text = await res.text();
  if (text.length > LIMITS.jsonBytes * 8) return jsonReply({ error: "upstream" }, 502);
  return new Response(text, { status: 200, headers: { "Content-Type": "application/json", "Cache-Control": "no-store", "X-Content-Type-Options": "nosniff" } });
}
