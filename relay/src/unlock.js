// Paid unlock for OpenWild online search ($4.99 beta).
// Offline OpenWild stays 100% free; only online search (/v1/plantnet and scan uploads) requires a valid
// HMAC-signed unlock token when UNLOCK_KEY is configured. No user accounts or PII are stored: KV holds
// only opaque session/token IDs so Stripe webhooks and refunds can issue or revoke tokens.

import { Buffer } from "node:buffer";
import { BadRequest } from "./validate.js";

export const TOKEN_PREFIX = "OW1";
export const BETA_PRICE_USD = "4.99";
export const UNLOCK_TIER = "online_search_beta";
const SESSION_ID_RE = /^cs_(test|live)_[A-Za-z0-9_]{8,128}$/;
const STRIPE_API = "https://api.stripe.com";
const WEBHOOK_TOLERANCE_SEC = 300;
const enc = new TextEncoder();

const jsonReply = (body, status = 200, extra = {}) =>
  new Response(JSON.stringify(body), {
    status,
    headers: { "Content-Type": "application/json", "Cache-Control": "no-store", "X-Content-Type-Options": "nosniff", ...extra },
  });

const htmlReply = (html, status = 200) =>
  new Response(html, {
    status,
    headers: {
      "Content-Type": "text/html; charset=utf-8",
      "Cache-Control": "no-store",
      "X-Content-Type-Options": "nosniff",
      "Content-Security-Policy": "default-src 'none'; style-src 'unsafe-inline'; base-uri 'none'; form-action 'none'",
    },
  });

const hex = (bytes) => [...crypto.getRandomValues(new Uint8Array(bytes))].map((b) => b.toString(16).padStart(2, "0")).join("");

const escHtml = (s) =>
  String(s).replace(/&/g, "&amp;").replace(/</g, "&lt;").replace(/>/g, "&gt;").replace(/"/g, "&quot;");

function timingSafeEqualHex(a, b) {
  if (typeof a !== "string" || typeof b !== "string" || a.length !== b.length) return false;
  let diff = 0;
  for (let i = 0; i < a.length; i++) diff |= a.charCodeAt(i) ^ b.charCodeAt(i);
  return diff === 0;
}

/** True when the relay should enforce the online-search paywall. */
export function paywallEnabled(env) {
  if (env.PAYWALL_ENABLED === "false") return false;
  return env.PAYWALL_ENABLED === "true" || Boolean(env.UNLOCK_KEY && String(env.UNLOCK_KEY).length >= 32);
}

async function importHmacKey(secret, usages) {
  if (!secret || String(secret).length < 32) throw new Error("UNLOCK_KEY missing");
  return crypto.subtle.importKey("raw", enc.encode(String(secret)), { name: "HMAC", hash: "SHA-256" }, false, usages);
}

/** Signs a durable online-search unlock token: OW1.<payload_b64url>.<sig_b64url>. */
export async function issueUnlockToken(env, id = hex(8), nowSec = Math.floor(Date.now() / 1000)) {
  const payload = { v: 1, id, t: UNLOCK_TIER, iat: nowSec };
  const body = Buffer.from(JSON.stringify(payload)).toString("base64url");
  const sig = await crypto.subtle.sign("HMAC", await importHmacKey(env.UNLOCK_KEY, ["sign"]), enc.encode(body));
  return { id, token: `${TOKEN_PREFIX}.${body}.${Buffer.from(sig).toString("base64url")}`, payload };
}

/** Verifies a token's signature, format, and optional KV revocation status. Returns payload or null. */
export async function verifyUnlockToken(env, rawToken) {
  if (typeof rawToken !== "string") return null;
  const token = rawToken.trim();
  if (token.length < 20 || token.length > 512) return null;
  const parts = token.split(".");
  if (parts.length !== 3 || parts[0] !== TOKEN_PREFIX) return null;
  const [, body, sig] = parts;
  if (!body || !sig) return null;

  let ok = false;
  try {
    const key = await importHmacKey(env.UNLOCK_KEY, ["verify"]);
    ok = await crypto.subtle.verify("HMAC", key, Buffer.from(sig, "base64url"), enc.encode(body));
  } catch {
    return null;
  }
  if (!ok) return null;

  let payload;
  try {
    payload = JSON.parse(Buffer.from(body, "base64url").toString("utf8"));
  } catch {
    return null;
  }
  if (!payload || payload.v !== 1 || payload.t !== UNLOCK_TIER || typeof payload.id !== "string" || !/^[0-9a-f]{16}$/.test(payload.id)) {
    return null;
  }
  if (env.SETUP_KV) {
    const status = await env.SETUP_KV.get(`unlock:id:${payload.id}`);
    if (status === "revoked") return null;
  }
  return payload;
}

/**
 * Enforces the paywall on online-search routes when enabled.
 * Returns null when allowed, or a 402/503 Response when blocked.
 */
export async function requireOnlineUnlock(request, env) {
  if (!paywallEnabled(env)) return null;
  if (!env.UNLOCK_KEY || String(env.UNLOCK_KEY).length < 32) {
    return jsonReply({ error: "unlock not configured" }, 503, { "Retry-After": "3600" });
  }
  const token = request.headers.get("X-Unlock-Token") || "";
  const verified = await verifyUnlockToken(env, token);
  if (!verified) {
    return jsonReply({ error: "payment_required", price_usd: BETA_PRICE_USD, tier: UNLOCK_TIER }, 402);
  }
  return null;
}

/** POST /v1/unlock/verify: verifies a pasted or deep-linked unlock token. */
export async function handleVerify(request, env) {
  if (!env.UNLOCK_KEY || String(env.UNLOCK_KEY).length < 32) {
    return jsonReply({ error: "unlock not configured" }, 503, { "Retry-After": "3600" });
  }
  let token = request.headers.get("X-Unlock-Token") || "";
  if (!token) {
    if (!(request.headers.get("Content-Type") || "").startsWith("application/json")) {
      throw new BadRequest("expected JSON", 415);
    }
    let body;
    try {
      body = await request.json();
    } catch {
      throw new BadRequest("bad JSON");
    }
    token = typeof body?.token === "string" ? body.token : "";
  }
  const verified = await verifyUnlockToken(env, token);
  if (!verified) return jsonReply({ ok: false, error: "payment_required", price_usd: BETA_PRICE_USD }, 402);
  return jsonReply({ ok: true, tier: verified.t, id: verified.id }, 200);
}

/** Verifies Stripe's Stripe-Signature header (t=...,v1=...) using Web Crypto HMAC-SHA256. */
export async function verifyStripeSignature(rawBody, sigHeader, secret, nowSec = Math.floor(Date.now() / 1000)) {
  if (!sigHeader || !secret) return false;
  const pairs = sigHeader.split(",").map((p) => p.trim().split("="));
  const tEntry = pairs.find(([k]) => k === "t");
  const v1s = pairs.filter(([k]) => k === "v1").map(([, v]) => v);
  if (!tEntry || !tEntry[1] || v1s.length === 0) return false;
  const timestamp = Number(tEntry[1]);
  if (!Number.isFinite(timestamp) || Math.abs(nowSec - timestamp) > WEBHOOK_TOLERANCE_SEC) return false;

  const key = await crypto.subtle.importKey("raw", enc.encode(secret), { name: "HMAC", hash: "SHA-256" }, false, ["sign"]);
  const mac = await crypto.subtle.sign("HMAC", key, enc.encode(`${tEntry[1]}.${rawBody}`));
  const expected = [...new Uint8Array(mac)].map((b) => b.toString(16).padStart(2, "0")).join("");
  return v1s.some((sig) => timingSafeEqualHex(sig, expected));
}

async function getOrMintForSession(env, sessionId) {
  const kvKey = `unlock:session:${sessionId}`;
  if (env.SETUP_KV) {
    const existing = await env.SETUP_KV.get(kvKey);
    if (existing) return existing;
  }
  const { id, token } = await issueUnlockToken(env);
  if (env.SETUP_KV) {
    await env.SETUP_KV.put(kvKey, token);
    await env.SETUP_KV.put(`unlock:id:${id}`, "active");
  }
  return token;
}

/** POST /v1/unlock/checkout: creates a $4.99 one-time Stripe Checkout session. */
export async function handleCheckout(request, env, url) {
  if (!env.STRIPE_SECRET_KEY || !env.STRIPE_PRICE_ID) {
    return jsonReply({ error: "checkout not configured" }, 503, { "Retry-After": "3600" });
  }
  const origin = url.origin;
  const params = new URLSearchParams({
    mode: "payment",
    "line_items[0][price]": env.STRIPE_PRICE_ID,
    "line_items[0][quantity]": "1",
    success_url: `${origin}/v1/unlock/success?session_id={CHECKOUT_SESSION_ID}`,
    cancel_url: `${origin}/v1/unlock/cancel`,
  });
  let res;
  try {
    res = await fetch(`${STRIPE_API}/v1/checkout/sessions`, {
      method: "POST",
      headers: {
        Authorization: `Bearer ${env.STRIPE_SECRET_KEY}`,
        "Content-Type": "application/x-www-form-urlencoded",
      },
      body: params.toString(),
      signal: AbortSignal.timeout(15_000),
    });
  } catch {
    return jsonReply({ error: "checkout unavailable" }, 502);
  }
  if (!res.ok) return jsonReply({ error: "checkout unavailable" }, 502);
  const data = await res.json();
  if (!data?.url) return jsonReply({ error: "checkout unavailable" }, 502);
  return jsonReply({ url: data.url }, 200);
}

/** POST /v1/unlock/webhook: handles Stripe checkout.session.completed and charge.refunded. */
export async function handleWebhook(request, env) {
  if (!env.STRIPE_WEBHOOK_SECRET || !env.UNLOCK_KEY) {
    return jsonReply({ error: "webhook not configured" }, 503);
  }
  const rawBody = await request.text();
  if (rawBody.length > 65_536) throw new BadRequest("too large", 413);
  const sig = request.headers.get("Stripe-Signature") || "";
  if (!(await verifyStripeSignature(rawBody, sig, env.STRIPE_WEBHOOK_SECRET))) {
    return jsonReply({ error: "invalid signature" }, 400);
  }
  let event;
  try {
    event = JSON.parse(rawBody);
  } catch {
    throw new BadRequest("bad JSON");
  }
  if (event.type === "checkout.session.completed") {
    const s = event.data?.object;
    if (s && typeof s.id === "string" && SESSION_ID_RE.test(s.id) && s.payment_status === "paid") {
      await getOrMintForSession(env, s.id);
    }
  } else if (event.type === "charge.refunded") {
    const sessionId = event.data?.object?.metadata?.checkout_session_id;
    if (sessionId && SESSION_ID_RE.test(sessionId) && env.SETUP_KV) {
      const tok = await env.SETUP_KV.get(`unlock:session:${sessionId}`);
      if (tok) {
        const verified = await verifyUnlockToken(env, tok);
        if (verified) await env.SETUP_KV.put(`unlock:id:${verified.id}`, "revoked");
      }
    }
  }
  return jsonReply({ received: true }, 200);
}

/** GET /v1/unlock/success?session_id=...: shows the deep link and copyable unlock code after payment. */
export async function handleSuccess(request, env, url) {
  const sessionId = url.searchParams.get("session_id") || "";
  if (!SESSION_ID_RE.test(sessionId)) return htmlReply("<h1>Invalid session</h1>", 400);
  if (!env.UNLOCK_KEY) return htmlReply("<h1>Unlock not configured</h1>", 503);

  let token = env.SETUP_KV ? await env.SETUP_KV.get(`unlock:session:${sessionId}`) : null;
  if (!token) {
    if (!env.STRIPE_SECRET_KEY) return htmlReply("<h1>Payment pending</h1><p>Please refresh in a moment.</p>", 202);
    let res;
    try {
      res = await fetch(`${STRIPE_API}/v1/checkout/sessions/${encodeURIComponent(sessionId)}`, {
        headers: { Authorization: `Bearer ${env.STRIPE_SECRET_KEY}` },
        signal: AbortSignal.timeout(15_000),
      });
    } catch {
      return htmlReply("<h1>Temporary error</h1><p>Please refresh this page in a moment.</p>", 502);
    }
    if (!res.ok) return htmlReply("<h1>Session not found</h1>", 404);
    const session = await res.json();
    if (session.payment_status !== "paid") {
      return htmlReply("<h1>Payment not completed</h1><p>If you were charged, refresh in a moment.</p>", 402);
    }
    token = await getOrMintForSession(env, sessionId);
  }

  const deepLink = `openwild://unlock?token=${encodeURIComponent(token)}`;
  const html = `<!doctype html>
<html lang="en"><head><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1">
<title>OpenWild Online Search Unlocked</title>
<style>body{font-family:system-ui,sans-serif;max-width:480px;margin:32px auto;padding:0 16px;background:#111713;color:#eef3ee;line-height:1.5}
.card{background:#1b251e;border-radius:14px;padding:20px;border:1px solid #2f4235}
.btn{display:block;text-align:center;background:#4caf6b;color:#0b140d;font-weight:700;text-decoration:none;padding:14px 16px;border-radius:10px;margin:16px 0}
.code{word-break:break-all;font-family:monospace;font-size:13px;background:#0e1410;padding:12px;border-radius:8px;border:1px solid #2f4235;user-select:all}
.muted{color:#a9bbb0;font-size:13px}</style></head>
<body><div class="card">
<h1>Online search unlocked</h1>
<p>Thank you for supporting OpenWild. Tap below to activate online search in the app:</p>
<a class="btn" href="${escHtml(deepLink)}">Open in OpenWild</a>
<p class="muted">If the app does not open automatically, copy this unlock code and paste it in OpenWild (Online search &rarr; Enter unlock code / Restore):</p>
<div class="code">${escHtml(token)}</div>
<p class="muted">Save this code in case you reinstall OpenWild or switch phones. Offline OpenWild stays free forever.</p>
</div></body></html>`;
  return htmlReply(html, 200);
}

/** GET /v1/unlock/cancel: shown if the user cancels Stripe Checkout. */
export function handleCancel() {
  const html = `<!doctype html>
<html lang="en"><head><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1">
<title>Checkout Cancelled — OpenWild</title>
<style>body{font-family:system-ui,sans-serif;max-width:480px;margin:32px auto;padding:0 16px;background:#111713;color:#eef3ee;line-height:1.5}
.card{background:#1b251e;border-radius:14px;padding:20px;border:1px solid #2f4235}</style></head>
<body><div class="card"><h1>No charge made</h1>
<p>You can return to OpenWild anytime. Offline packs, offline identification, and survival guides remain 100% free.</p>
</div></body></html>`;
  return htmlReply(html, 200);
}
