import { test } from "node:test";
import assert from "node:assert/strict";
import { Buffer } from "node:buffer";
import relay from "../src/index.js";
import { issueUnlockToken, verifyUnlockToken, verifyStripeSignature, TOKEN_PREFIX, UNLOCK_TIER } from "../src/unlock.js";

const UNLOCK_KEY = "test-unlock-secret-key-at-least-32-bytes-long";
const TICKET_KEY = "test-ticket-secret-key-at-least-32-bytes-long";
const WEBHOOK_SECRET = "whsec_test_secret_for_stripe_webhook_1234";
const INSTALL = "0123456789abcdef0123456789abcdef";

function kv() {
  const m = new Map();
  return {
    m,
    async get(k) { return m.has(k) ? m.get(k) : null; },
    async put(k, v) { m.set(k, String(v)); },
  };
}

function baseEnv(extra = {}) {
  return {
    INBOX_REPO: "zenv99/openwild-inbox",
    GH_TOKEN: "ghp_test_token",
    TICKET_KEY,
    UNLOCK_KEY,
    PLANTNET_API_KEY: "pn_test_key",
    STRIPE_SECRET_KEY: "sk_test_123",
    STRIPE_PRICE_ID: "price_test_499",
    STRIPE_WEBHOOK_SECRET: WEBHOOK_SECRET,
    SETUP_KV: kv(),
    ...extra,
  };
}

function jpeg() {
  const b = new Uint8Array(64);
  b[0] = 0xff; b[1] = 0xd8; b[62] = 0xff; b[63] = 0xd9;
  return b;
}

function plantnetForm() {
  const f = new FormData();
  f.append("images", new Blob([jpeg()], { type: "image/jpeg" }), "p0.jpg");
  f.append("organs", "leaf");
  return f;
}

async function signStripe(rawBody, secret, ts = Math.floor(Date.now() / 1000)) {
  const key = await crypto.subtle.importKey("raw", new TextEncoder().encode(secret), { name: "HMAC", hash: "SHA-256" }, false, ["sign"]);
  const mac = await crypto.subtle.sign("HMAC", key, new TextEncoder().encode(`${ts}.${rawBody}`));
  const hex = [...new Uint8Array(mac)].map((b) => b.toString(16).padStart(2, "0")).join("");
  return `t=${ts},v1=${hex}`;
}

test("issueUnlockToken and verifyUnlockToken round-trip and reject tampering", async () => {
  const env = baseEnv();
  const { id, token } = await issueUnlockToken(env);
  assert.ok(token.startsWith(TOKEN_PREFIX + "."));
  const verified = await verifyUnlockToken(env, token);
  assert.equal(verified?.id, id);
  assert.equal(verified?.t, UNLOCK_TIER);

  // Tampered signature rejected
  const parts = token.split(".");
  assert.equal(await verifyUnlockToken(env, `${parts[0]}.${parts[1]}.AAAA`), null);
  // Wrong key rejected
  assert.equal(await verifyUnlockToken({ ...env, UNLOCK_KEY: "other-secret-key-at-least-32-bytes-long!" }, token), null);
  // Revoked token rejected
  await env.SETUP_KV.put(`unlock:id:${id}`, "revoked");
  assert.equal(await verifyUnlockToken(env, token), null);
});

test("unpaid requests are blocked with 402 on Pl@ntNet and scan routes without spending quota", async () => {
  const env = baseEnv();
  const origFetch = globalThis.fetch;
  let upstreamCalled = 0;
  globalThis.fetch = async () => { upstreamCalled++; return new Response("{}", { status: 200 }); };
  try {
    // Pl@ntNet blocked
    const r1 = await relay.fetch(new Request("https://relay.example/v1/plantnet", {
      method: "POST",
      headers: { "X-Install-Id": INSTALL },
      body: plantnetForm(),
    }), env);
    assert.equal(r1.status, 402);
    assert.equal((await r1.json()).error, "payment_required");

    // Deep scan begin blocked
    const r2 = await relay.fetch(new Request("https://relay.example/v1/begin", {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify({ type: "scan", region: "ID-BA" }),
    }), env);
    assert.equal(r2.status, 402);

    // Deep scan result poll blocked
    const r3 = await relay.fetch(new Request("https://relay.example/v1/scan/0123456789abcdef"), env);
    assert.equal(r3.status, 402);

    assert.equal(upstreamCalled, 0);
    assert.equal(env.SETUP_KV.m.size, 0);
  } finally {
    globalThis.fetch = origFetch;
  }
});

test("free routes (submission, report, feedback, health) stay ungated when paywall is enabled", async () => {
  const env = baseEnv();
  const rHealth = await relay.fetch(new Request("https://relay.example/v1/health"), env);
  assert.equal(rHealth.status, 200);

  // Submission begin succeeds without X-Unlock-Token
  const rSub = await relay.fetch(new Request("https://relay.example/v1/begin", {
    method: "POST",
    headers: { "Content-Type": "application/json" },
    body: JSON.stringify({ type: "submission", region: "ID-BA", name: "Ficus benjamina" }),
  }), env);
  assert.equal(rSub.status, 200);
  assert.ok((await rSub.json()).ticket);

  // Report begin succeeds without X-Unlock-Token
  const rRep = await relay.fetch(new Request("https://relay.example/v1/begin", {
    method: "POST",
    headers: { "Content-Type": "application/json" },
    body: JSON.stringify({ type: "report", region: "ID-BA", name: "Ficus benjamina" }),
  }), env);
  assert.equal(rRep.status, 200);
});

test("valid unlock token passes Pl@ntNet, scan begin, and /v1/unlock/verify", async () => {
  const env = baseEnv();
  const { token } = await issueUnlockToken(env);
  const origFetch = globalThis.fetch;
  globalThis.fetch = async () => new Response(JSON.stringify({ results: [], remainingIdentificationRequests: 499 }), { status: 200 });
  try {
    // Verify endpoint
    const rv = await relay.fetch(new Request("https://relay.example/v1/unlock/verify", {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify({ token }),
    }), env);
    assert.equal(rv.status, 200);
    assert.equal((await rv.json()).ok, true);

    // Invalid verify returns 402
    const rvBad = await relay.fetch(new Request("https://relay.example/v1/unlock/verify", {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify({ token: "OW1.fake.sig" }),
    }), env);
    assert.equal(rvBad.status, 402);

    // Pl@ntNet succeeds with token
    const rPn = await relay.fetch(new Request("https://relay.example/v1/plantnet", {
      method: "POST",
      headers: { "X-Install-Id": INSTALL, "X-Unlock-Token": token },
      body: plantnetForm(),
    }), env);
    assert.equal(rPn.status, 200);

    // Scan begin succeeds with token
    const rScan = await relay.fetch(new Request("https://relay.example/v1/begin", {
      method: "POST",
      headers: { "Content-Type": "application/json", "X-Unlock-Token": token },
      body: JSON.stringify({ type: "scan", region: "ID-BA" }),
    }), env);
    assert.equal(rScan.status, 200);
  } finally {
    globalThis.fetch = origFetch;
  }
});

test("Stripe webhook verifies signature, mints idempotent token, and success page returns deep link", async () => {
  const env = baseEnv();
  const payload = JSON.stringify({
    type: "checkout.session.completed",
    data: { object: { id: "cs_test_a1b2c3d4e5f6", payment_status: "paid" } },
  });

  // Bad signature rejected
  const bad = await relay.fetch(new Request("https://relay.example/v1/unlock/webhook", {
    method: "POST",
    headers: { "Stripe-Signature": "t=123,v1=deadbeef" },
    body: payload,
  }), env);
  assert.equal(bad.status, 400);

  // Valid signature mints token
  const sig = await signStripe(payload, WEBHOOK_SECRET);
  const ok = await relay.fetch(new Request("https://relay.example/v1/unlock/webhook", {
    method: "POST",
    headers: { "Stripe-Signature": sig },
    body: payload,
  }), env);
  assert.equal(ok.status, 200);
  const minted = await env.SETUP_KV.get("unlock:session:cs_test_a1b2c3d4e5f6");
  assert.ok(minted && minted.startsWith("OW1."));

  // Success page serves deep link + token
  const page = await relay.fetch(new Request("https://relay.example/v1/unlock/success?session_id=cs_test_a1b2c3d4e5f6"), env);
  assert.equal(page.status, 200);
  const html = await page.text();
  assert.ok(html.includes("openwild://unlock?token="));
  assert.ok(html.includes(minted));

  // Replay-expired signature rejected
  assert.equal(await verifyStripeSignature(payload, await signStripe(payload, WEBHOOK_SECRET, 1000), WEBHOOK_SECRET, 2000), false);
});
