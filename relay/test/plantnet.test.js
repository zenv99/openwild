import { test, beforeEach } from "node:test";
import assert from "node:assert/strict";
import worker from "../src/index.js";

const BASE = "https://relay.test";
const KEY = "pn_TEST_SECRET_never_leak_123456";
const INSTALL = "a".repeat(32);
let upstream; // (url, init) => Response
let seen;

const jpeg = (n = 2000) => {
  const b = new Uint8Array(n);
  b.set([0xff, 0xd8, 0xff, 0xe0]);
  b[n - 2] = 0xff;
  b[n - 1] = 0xd9;
  return b;
};

function kv() {
  const m = new Map();
  return { get: async (k) => m.get(k) ?? null, put: async (k, v) => void m.set(k, v), m };
}

const env = (extra = {}) => ({
  INBOX_REPO: "zenv99/openwild-inbox",
  TICKET_KEY: "k".repeat(48),
  GH_TOKEN: "ghp_x",
  PLANTNET_API_KEY: KEY,
  SETUP_KV: kv(),
  RL_WRITE: { limit: async () => ({ success: true }) },
  RL_PHOTO: { limit: async () => ({ success: true }) },
  RL_READ: { limit: async () => ({ success: true }) },
  RL_PLANTNET: { limit: async () => ({ success: true }) },
  ...extra,
});

function form(n = 1, bytes = jpeg(), organ = "leaf") {
  const f = new FormData();
  for (let i = 0; i < n; i++) {
    f.append("images", new Blob([bytes], { type: "image/jpeg" }), "p" + i + ".jpg");
    f.append("organs", organ);
  }
  return f;
}

const post = (e, { body = form(), headers = {} } = {}) =>
  worker.fetch(new Request(BASE + "/v1/plantnet", { method: "POST", headers: { "X-Install-Id": INSTALL, "CF-Connecting-IP": "203.0.113.9", ...headers }, body }), e);

beforeEach(() => {
  seen = [];
  upstream = () => new Response(JSON.stringify({ results: [{ score: 0.9, species: { scientificNameWithoutAuthor: "Taraxacum officinale" } }], remainingIdentificationRequests: 400 }), { status: 200 });
  globalThis.fetch = async (url, init = {}) => {
    seen.push({ url: String(url), init });
    return upstream(String(url), init);
  };
});

test("forwards photos to Pl@ntNet with the secret key and returns the answer", async () => {
  const res = await post(env());
  assert.equal(res.status, 200);
  const j = await res.json();
  assert.equal(j.results[0].species.scientificNameWithoutAuthor, "Taraxacum officinale");
  assert.equal(seen.length, 1);
  assert.ok(seen[0].url.startsWith("https://my-api.plantnet.org/v2/identify/all?"));
  assert.ok(seen[0].url.includes("api-key=" + KEY));
  assert.ok(seen[0].init.signal, "upstream call has a timeout");
});

test("never returns or logs the key, and stores nothing", async () => {
  const logs = [];
  const orig = console.error;
  console.error = (...a) => logs.push(a.join(" "));
  upstream = () => new Response("boom " + KEY, { status: 401 });
  const e = env();
  const res = await post(e);
  console.error = orig;
  const text = await res.text();
  assert.equal(res.status, 502);
  assert.ok(!text.includes(KEY));
  assert.ok(!logs.join("").includes(KEY));
  assert.equal(seen.length, 1, "no GitHub write, only the one Pl@ntNet call");
  assert.ok([...e.SETUP_KV.m.keys()].every((k) => k.startsWith("pn:")), "only counters are kept");
});

test("maps upstream 429, 404 and timeouts to clear errors", async () => {
  upstream = () => new Response("{}", { status: 429 });
  let res = await post(env());
  assert.equal(res.status, 429);
  assert.equal((await res.json()).error, "busy");
  upstream = () => new Response("{}", { status: 404 });
  res = await post(env());
  assert.equal(res.status, 404);
  upstream = () => { throw Object.assign(new Error("t"), { name: "TimeoutError" }); };
  res = await post(env());
  assert.equal(res.status, 504);
});

test("rate-limits per install and by the daily total", async () => {
  let res = await post(env({ RL_PLANTNET: { limit: async () => ({ success: false }) } }));
  assert.equal(res.status, 429);
  assert.equal(seen.length, 0);
  const e = env();
  e.SETUP_KV.m.set("pn:" + new Date().toISOString().slice(0, 10) + ":all", "450");
  res = await post(e);
  assert.equal(res.status, 429);
  assert.equal((await res.json()).why, "daily");
  assert.equal(seen.length, 0);
  const e2 = env();
  e2.SETUP_KV.m.set("pn:" + new Date().toISOString().slice(0, 10) + ":" + INSTALL, "30");
  res = await post(e2);
  assert.equal(res.status, 429);
});

test("rejects bad input before spending any quota", async () => {
  const e = env();
  assert.equal((await post(e, { headers: { "X-Install-Id": "nope" } })).status, 400);
  assert.equal((await post(e, { body: form(6) })).status, 400);
  assert.equal((await post(e, { body: form(1, new Uint8Array([1, 2, 3, 4, 5, 6])) })).status, 415);
  assert.equal((await post(e, { body: form(1, jpeg(), "root") })).status, 400);
  assert.equal((await post(e, { body: form(1, jpeg(1_600_000)) })).status, 413);
  assert.equal(seen.length, 0);
  assert.equal(e.SETUP_KV.m.size, 0);
});

test("says so when the secret is not set", async () => {
  const res = await post(env({ PLANTNET_API_KEY: undefined }));
  assert.equal(res.status, 503);
  assert.equal(seen.length, 0);
});
