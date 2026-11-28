// GitHub access for the relay. Preferred: a GitHub App installed on the inbox repo only, so every
// token is short-lived (1 hour) and scoped to contents:write on that one repo. Fallback: a fine-grained
// token in GH_TOKEN. Neither is ever logged or sent back to a caller.

import { Buffer } from "node:buffer";

// GITHUB_API is only for local tests against a mock; production always uses the real API.
const apiBase = (env) => env.GITHUB_API || "https://api.github.com";
const UA = "openwild-relay";

let cached = null; // { token, until } for the current isolate

export function configured(env) {
  return Boolean((env.GH_APP_ID && env.GH_APP_PRIVATE_KEY) || env.GH_TOKEN);
}

export function _resetCache() {
  cached = null;
}

const b64url = (buf) => Buffer.from(buf).toString("base64url");

async function appJwt(env) {
  const pem = String(env.GH_APP_PRIVATE_KEY).replace(/\\n/g, "\n");
  if (!pem.includes("BEGIN PRIVATE KEY")) throw new Error("GH_APP_PRIVATE_KEY must be PKCS#8");
  const der = Buffer.from(pem.replace(/-----[^-]+-----/g, "").replace(/\s+/g, ""), "base64");
  const key = await crypto.subtle.importKey("pkcs8", der, { name: "RSASSA-PKCS1-v1_5", hash: "SHA-256" }, false, ["sign"]);
  const now = Math.floor(Date.now() / 1000);
  const head = b64url(JSON.stringify({ alg: "RS256", typ: "JWT" }));
  const body = b64url(JSON.stringify({ iat: now - 60, exp: now + 540, iss: String(env.GH_APP_ID) }));
  const sig = await crypto.subtle.sign("RSASSA-PKCS1-v1_5", key, new TextEncoder().encode(`${head}.${body}`));
  return `${head}.${body}.${b64url(sig)}`;
}

async function gh(env, path, { method = "GET", token, body, accept = "application/vnd.github+json" } = {}) {
  return fetch(`${apiBase(env)}${path}`, {
    method,
    headers: {
      Authorization: `Bearer ${token}`,
      Accept: accept,
      "User-Agent": UA,
      "X-GitHub-Api-Version": "2022-11-28",
      ...(body ? { "Content-Type": "application/json" } : {}),
    },
    body: body ? JSON.stringify(body) : undefined,
  });
}

export async function token(env) {
  if (env.GH_APP_ID && env.GH_APP_PRIVATE_KEY) {
    if (cached && cached.until > Date.now()) return cached.token;
    const jwt = await appJwt(env);
    const repo = env.INBOX_REPO;
    const inst = await gh(env, `/repos/${repo}/installation`, { token: jwt });
    if (!inst.ok) throw new Error(`app not installed on inbox (${inst.status})`);
    const { id } = await inst.json();
    const r = await gh(env, `/app/installations/${id}/access_tokens`, {
      method: "POST",
      token: jwt,
      body: { repositories: [repo.split("/")[1]], permissions: { contents: "write" } },
    });
    if (!r.ok) throw new Error(`token request failed (${r.status})`);
    const t = await r.json();
    const until = Math.min(Date.parse(t.expires_at) || 0, Date.now() + 55 * 60_000) - 5 * 60_000;
    cached = { token: t.token, until };
    return t.token;
  }
  if (env.GH_TOKEN) return env.GH_TOKEN;
  throw new Error("relay has no GitHub credential yet");
}

const encodePath = (p) => p.split("/").map(encodeURIComponent).join("/");

/**
 * Create one new file. Never overwrites (no sha is sent, so GitHub refuses an existing path).
 * Retries a few times when another upload committed at the same moment.
 */
export async function createFile(env, path, bytes, message) {
  const content = Buffer.from(bytes).toString("base64");
  for (let attempt = 0; ; attempt++) {
    const r = await gh(env, `/repos/${env.INBOX_REPO}/contents/${encodePath(path)}`, {
      method: "PUT",
      token: await token(env),
      body: { message, content },
    });
    if (r.ok) return;
    if (r.status === 401) cached = null;
    const retry = (r.status === 409 || r.status === 401 || r.status >= 500) && attempt < 3;
    if (!retry) {
      const err = new Error(`write failed (${r.status})`);
      err.upstream = r.status;
      throw err;
    }
    await new Promise((ok) => setTimeout(ok, 300 * (attempt + 1) + Math.random() * 300));
  }
}

/** Raw text of a file, or null if it does not exist yet. */
export async function readFile(env, path) {
  const r = await gh(env, `/repos/${env.INBOX_REPO}/contents/${encodePath(path)}`, {
    token: await token(env),
    accept: "application/vnd.github.raw+json",
  });
  if (r.status === 404) return null;
  if (!r.ok) throw new Error(`read failed (${r.status})`);
  return r.text();
}
