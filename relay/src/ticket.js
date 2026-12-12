// Upload tickets: a short-lived, HMAC-signed note of where one upload may write. The relay issues it in
// /v1/begin with a folder it picked itself, then only accepts photos and the final JSON for that folder.

import { Buffer } from "node:buffer";

const enc = new TextEncoder();

async function key(env) {
  if (!env.TICKET_KEY || String(env.TICKET_KEY).length < 32) throw new Error("TICKET_KEY missing");
  return crypto.subtle.importKey("raw", enc.encode(env.TICKET_KEY), { name: "HMAC", hash: "SHA-256" }, false, ["sign", "verify"]);
}

export async function sign(env, payload, ttlSeconds = 3600) {
  const body = Buffer.from(JSON.stringify({ ...payload, x: Math.floor(Date.now() / 1000) + ttlSeconds })).toString("base64url");
  const sig = await crypto.subtle.sign("HMAC", await key(env), enc.encode(body));
  return `${body}.${Buffer.from(sig).toString("base64url")}`;
}

/** The payload, or null if the ticket is forged, malformed or expired. */
export async function verify(env, ticket) {
  if (typeof ticket !== "string" || ticket.length > 2048) return null;
  const [body, sig, extra] = ticket.split(".");
  if (!body || !sig || extra !== undefined) return null;
  let ok = false;
  try {
    ok = await crypto.subtle.verify("HMAC", await key(env), Buffer.from(sig, "base64url"), enc.encode(body));
  } catch {
    return null;
  }
  if (!ok) return null;
  let p;
  try {
    p = JSON.parse(Buffer.from(body, "base64url").toString("utf8"));
  } catch {
    return null;
  }
  if (!p || typeof p.x !== "number" || p.x < Date.now() / 1000) return null;
  return p;
}
