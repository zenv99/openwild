// OpenWild upload relay. The app sends photos, feedback, reports and online-check scans here, with no
// key of its own; the relay checks every request and writes exactly the files the app used to write
// straight to the inbox repo. Layout (unchanged):
//   inbox/<region>/<plant>/<id>/<n>_<stage>.jpg + submission.json   (photo submissions)
//   reports/<region>/<plant>/<id>/<n>_<part>.jpg + report.json       (wrong-ID reports)
//   feedback/<region>/<plant>/<kind>_<id>.json                       (votes, reviews, corrections)
//   scans/<id>/<n>_<part>.jpg + meta.json, answer in result.json     (online check)
//   POST /v1/plantnet: photos in, Pl@ntNet answer out, nothing stored    (key is the PLANTNET_API_KEY secret)
// The JSON file goes last, so the inbox bots only ever see complete uploads.

import * as v from "./validate.js";
import { BadRequest, LIMITS, SCAN_ID } from "./validate.js";
import { configured, createFile, readFile } from "./github.js";
import { sign, verify } from "./ticket.js";
import { handleSetup } from "./setup.js";
import { plantnet } from "./plantnet.js";
import { handleCancel, handleCheckout, handleSuccess, handleVerify, handleWebhook, requireOnlineUnlock } from "./unlock.js";

const json = (body, status = 200, extra = {}) =>
  new Response(JSON.stringify(body), {
    status,
    headers: { "Content-Type": "application/json", "Cache-Control": "no-store", "X-Content-Type-Options": "nosniff", ...extra },
  });

const hex = (bytes) => [...crypto.getRandomValues(new Uint8Array(bytes))].map((b) => b.toString(16).padStart(2, "0")).join("");

const clean = (s) => String(s).replace(/[\u0000-\u001f\u007f]/g, " ").slice(0, 120);

async function readCapped(request, max) {
  const len = Number(request.headers.get("Content-Length") || "0");
  if (len > max) throw new BadRequest("too large", 413);
  if (!request.body) return new Uint8Array(0);
  const reader = request.body.getReader();
  const parts = [];
  let total = 0;
  for (;;) {
    const { done, value } = await reader.read();
    if (done) break;
    total += value.byteLength;
    if (total > max) {
      await reader.cancel();
      throw new BadRequest("too large", 413);
    }
    parts.push(value);
  }
  const out = new Uint8Array(total);
  let o = 0;
  for (const p of parts) {
    out.set(p, o);
    o += p.byteLength;
  }
  return out;
}

async function readJson(request) {
  if (!(request.headers.get("Content-Type") || "").startsWith("application/json")) throw new BadRequest("expected JSON", 415);
  const bytes = await readCapped(request, LIMITS.jsonBytes);
  try {
    const o = JSON.parse(new TextDecoder().decode(bytes));
    if (!o || typeof o !== "object" || Array.isArray(o)) throw new Error();
    return o;
  } catch {
    throw new BadRequest("bad JSON");
  }
}

async function limited(env, binding, request, bucket) {
  const rl = env[binding];
  if (!rl) return false;
  const ip = request.headers.get("CF-Connecting-IP") || "unknown";
  const { success } = await rl.limit({ key: `${bucket}:${ip}` });
  return !success;
}

async function begin(request, env) {
  const b = await readJson(request);
  if (!v.TYPES.includes(b.type)) throw new BadRequest("bad type");
  const region = v.region(b.region);
  let folder;
  let id;
  let name = "";
  if (b.type === "submission") {
    name = v.plantName(b.name);
    id = hex(6);
    folder = `inbox/${region}/${v.plantSlug(name)}/${id}`;
  } else if (b.type === "report") {
    name = v.plantName(b.name, { optional: true });
    id = hex(6);
    folder = `reports/${region}/${v.plantSlug(name)}/${id}`;
  } else {
    const blocked = await requireOnlineUnlock(request, env);
    if (blocked) return blocked;
    id = hex(8);
    folder = `scans/${id}`;
  }
  const ticket = await sign(env, { t: b.type, r: region, n: name, i: id, f: folder });
  return json({ id, ticket });
}

async function ticketFrom(env, value) {
  const t = await verify(env, value);
  if (!t || !v.TYPES.includes(t.t)) throw new BadRequest("bad or expired ticket", 401);
  return t;
}

async function photo(request, env, url) {
  const t = await ticketFrom(env, request.headers.get("X-Upload-Ticket"));
  const slot = v.photoSlot(t.t, url.searchParams.get("n"), url.searchParams.get("tag"));
  if ((request.headers.get("Content-Type") || "") !== "image/jpeg") throw new BadRequest("expected image/jpeg", 415);
  const bytes = await readCapped(request, LIMITS.photoBytes);
  if (!v.isJpeg(bytes)) throw new BadRequest("not a JPEG", 415);
  const message =
    t.t === "submission" ? `Photo ${slot.file} for ${clean(t.n)}` : t.t === "report" ? `Report photo ${slot.file}` : "Online check photo";
  await createFile(env, `${t.f}/${slot.file}`, bytes, message);
  return json({ ok: true, file: slot.file });
}

async function finish(request, env) {
  const b = await readJson(request);
  const t = await ticketFrom(env, b.ticket);
  const photos = v.photoList(t.t, b.photos ?? []);
  const appVersion = v.appVersion(b.app_version);
  let path;
  let body;
  let message;
  if (t.t === "submission") {
    if (photos.length === 0) throw new BadRequest("no photos");
    const credit = v.credit(b.credit);
    body = {
      species: t.n,
      region: t.r,
      credit,
      anonymous: credit === "Anonymous",
      license: "CC BY 4.0",
      own_photos: true,
      photos: photos.map((p) => ({ file: p.file, stage: p.tag })),
      app_version: appVersion,
    };
    path = `${t.f}/submission.json`;
    message = `Submission ${t.i}: ${clean(t.n)}`;
  } else if (t.t === "report") {
    const f = v.fields(b.fields, ["region", "photos", "license", "own_photos", "app_version"]);
    body = { ...f, region: t.r, photos: photos.map((p) => ({ file: p.file, part: p.tag })), license: "CC BY 4.0", own_photos: true, app_version: appVersion };
    path = `${t.f}/report.json`;
    message = `Report ${t.i}: ${clean(t.n || "unknown")}`;
  } else {
    if (photos.length === 0) throw new BadRequest("no photos");
    const share = b.share === true;
    body = { region: t.r, photos: photos.map((p) => ({ file: p.file, part: p.tag })), offline_top: v.shortText(b.offline_top), share, app_version: appVersion };
    if (share) Object.assign(body, { license: "CC BY 4.0", own_photos: true });
    path = `${t.f}/meta.json`;
    message = `Online check ${t.i}`;
  }
  const text = t.t === "scan" ? JSON.stringify(body) : JSON.stringify(body, null, 2);
  await createFile(env, path, new TextEncoder().encode(text), message);
  return json({ ok: true, id: t.i });
}

async function feedback(request, env) {
  const b = await readJson(request);
  const region = v.region(b.region);
  const species = v.plantName(b.species);
  const kind = v.kind(b.kind);
  const f = v.fields(b.fields, ["kind", "species", "region", "app_version"]);
  const body = { ...f, kind, species, region, app_version: v.appVersion(b.app_version) };
  const id = hex(6);
  const path = `feedback/${region}/${v.plantSlug(species)}/${kind}_${id}.json`;
  await createFile(env, path, new TextEncoder().encode(JSON.stringify(body, null, 2)), `Feedback (${kind}): ${clean(species)}`);
  return json({ ok: true });
}

async function scanResult(env, id) {
  if (!SCAN_ID.test(id)) throw new BadRequest("bad id");
  const text = await readFile(env, `scans/${id}/result.json`);
  if (text === null) return json({ pending: true }, 404);
  try {
    return json(JSON.parse(text));
  } catch {
    return json({ error: "result unreadable" }, 502);
  }
}

export default {
  async fetch(request, env) {
    const url = new URL(request.url);
    const { pathname } = url;
    const m = request.method;
    try {
      if (m === "GET" && pathname.startsWith("/setup")) {
        if (await limited(env, "RL_WRITE", request, "setup")) return json({ error: "slow down" }, 429, { "Retry-After": "60" });
        return (await handleSetup(request, env, url)) ?? json({ error: "not found" }, 404);
      }
      if (m === "GET" && pathname === "/v1/health") return json({ ok: true, ready: configured(env) });
      if (!pathname.startsWith("/v1/")) return json({ error: "not found" }, 404);
      if (m === "POST" && pathname === "/v1/unlock/webhook") return await handleWebhook(request, env);
      if (m === "GET" && pathname === "/v1/unlock/success") {
        if (await limited(env, "RL_READ", request, "unlock_success")) return json({ error: "slow down" }, 429, { "Retry-After": "60" });
        return await handleSuccess(request, env, url);
      }
      if (m === "GET" && pathname === "/v1/unlock/cancel") return handleCancel();
      if (m === "POST" && pathname === "/v1/unlock/verify") {
        if (await limited(env, "RL_READ", request, "unlock_verify")) return json({ error: "slow down" }, 429, { "Retry-After": "60" });
        return await handleVerify(request, env);
      }
      if (m === "POST" && pathname === "/v1/unlock/checkout") {
        if (await limited(env, "RL_WRITE", request, "unlock_checkout")) return json({ error: "slow down" }, 429, { "Retry-After": "60" });
        return await handleCheckout(request, env, url);
      }
      if (!configured(env)) return json({ error: "relay not set up yet" }, 503, { "Retry-After": "3600" });

      if (m === "GET") {
        const s = pathname.match(/^\/v1\/scan\/([^/]+)$/);
        if (!s) return json({ error: "not found" }, 404);
        if (await limited(env, "RL_READ", request, "read")) return json({ error: "slow down" }, 429, { "Retry-After": "60" });
        const blocked = await requireOnlineUnlock(request, env);
        if (blocked) return blocked;
        return await scanResult(env, s[1]);
      }
      const route =
        m === "POST" && pathname === "/v1/begin" ? ["RL_WRITE", begin]
        : m === "PUT" && pathname === "/v1/photo" ? ["RL_PHOTO", photo]
        : m === "POST" && pathname === "/v1/finish" ? ["RL_WRITE", finish]
        : m === "POST" && pathname === "/v1/feedback" ? ["RL_WRITE", feedback]
        : m === "POST" && pathname === "/v1/plantnet" ? ["RL_READ", plantnet]
        : null;
      if (!route) return json({ error: "not found" }, 404);
      if (await limited(env, route[0], request, route[0])) return json({ error: "slow down" }, 429, { "Retry-After": "60" });
      return await route[1](request, env, url);
    } catch (e) {
      if (e instanceof BadRequest) return json({ error: e.message }, e.status);
      if (e && e.upstream === 422) return json({ error: "already sent" }, 409);
      console.error("relay error:", e && e.message ? e.message : "unknown");
      return json({ error: "could not save, try again later" }, 502);
    }
  },
};
