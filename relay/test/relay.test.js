import { test, beforeEach } from "node:test";
import assert from "node:assert/strict";
import { generateKeyPairSync, privateDecrypt, createDecipheriv, constants } from "node:crypto";
import worker from "../src/index.js";
import { _resetCache } from "../src/github.js";
import { sign } from "../src/ticket.js";
import { slug } from "../src/validate.js";

const BASE = "https://relay.test";
const SECRET_TOKEN = "ghp_TEST_SECRET_never_leak_0123456789";
let calls;
let github; // (url, init) => Response

function env(extra = {}) {
  return {
    INBOX_REPO: "zenv99/openwild-inbox",
    SETUP_OWNER: "zenv99",
    TICKET_KEY: "k".repeat(48),
    GH_TOKEN: SECRET_TOKEN,
    RL_WRITE: { limit: async () => ({ success: true }) },
    RL_PHOTO: { limit: async () => ({ success: true }) },
    RL_READ: { limit: async () => ({ success: true }) },
    ...extra,
  };
}

beforeEach(() => {
  calls = [];
  _resetCache();
  github = (url, init) => new Response(JSON.stringify({ content: {} }), { status: 201 });
  globalThis.fetch = async (url, init = {}) => {
    calls.push({ url: String(url), init, body: init.body ? JSON.parse(init.body) : undefined });
    return github(String(url), init);
  };
});

const jpeg = (n = 1000) => {
  const b = new Uint8Array(n);
  b.set([0xff, 0xd8, 0xff, 0xe0]);
  b[n - 2] = 0xff;
  b[n - 1] = 0xd9;
  return b;
};

const call = (method, path, { body, headers = {}, e = env() } = {}) => {
  const isJson = body !== undefined && !(body instanceof Uint8Array);
  return worker.fetch(
    new Request(BASE + path, {
      method,
      headers: { ...(isJson ? { "Content-Type": "application/json" } : {}), "CF-Connecting-IP": "203.0.113.9", ...headers },
      body: isJson ? JSON.stringify(body) : body,
    }),
    e,
  );
};

const puts = () => calls.filter((c) => c.init.method === "PUT");
const pathOf = (c) => decodeURIComponent(new URL(c.url).pathname.replace("/repos/zenv99/openwild-inbox/contents/", ""));
const fileJson = (c) => JSON.parse(Buffer.from(c.body.content, "base64").toString("utf8"));

async function begin(body) {
  const r = await call("POST", "/v1/begin", { body });
  assert.equal(r.status, 200, await r.clone().text());
  return r.json();
}

test("slug matches the app's rule", () => {
  assert.equal(slug("Dieffenbachia seguine"), "dieffenbachia_seguine");
  assert.equal(slug("  ×Chitalpa 'Pink'  "), "chitalpa_pink");
  assert.equal(slug("../../etc/passwd"), "etc_passwd");
});

test("photo submission writes the same files the app used to write", async () => {
  const { id, ticket } = await begin({ type: "submission", region: "ID", name: "Dieffenbachia seguine" });
  assert.match(id, /^[0-9a-f]{12}$/);
  for (const [n, tag] of [[1, "leaves"], [2, "flower"]]) {
    const r = await call("PUT", `/v1/photo?n=${n}&tag=${tag}`, { body: jpeg(), headers: { "Content-Type": "image/jpeg", "X-Upload-Ticket": ticket } });
    assert.equal(r.status, 200);
  }
  const r = await call("POST", "/v1/finish", { body: { ticket, credit: "Zen", app_version: "1.0.6", photos: [{ n: 1, tag: "leaves" }, { n: 2, tag: "flower" }] } });
  assert.equal(r.status, 200);
  const p = puts();
  assert.deepEqual(p.map(pathOf), [
    `inbox/ID/dieffenbachia_seguine/${id}/1_leaves.jpg`,
    `inbox/ID/dieffenbachia_seguine/${id}/2_flower.jpg`,
    `inbox/ID/dieffenbachia_seguine/${id}/submission.json`,
  ]);
  assert.deepEqual(Buffer.from(p[0].body.content, "base64"), Buffer.from(jpeg()));
  assert.deepEqual(fileJson(p[2]), {
    species: "Dieffenbachia seguine", region: "ID", credit: "Zen", anonymous: false, license: "CC BY 4.0", own_photos: true,
    photos: [{ file: "1_leaves.jpg", stage: "leaves" }, { file: "2_flower.jpg", stage: "flower" }], app_version: "1.0.6",
  });
  assert.equal(p[0].init.headers.Authorization, `Bearer ${SECRET_TOKEN}`);
  assert.ok(!p[0].body.sha, "never overwrites");
});

test("report keeps the person's fields but the relay owns region, photos and licence", async () => {
  const { id, ticket } = await begin({ type: "report", region: "TH", name: "" });
  const r = await call("POST", "/v1/finish", {
    body: { ticket, app_version: "1.0.6", photos: [], fields: { kind: "wrong_id", note: "hi", embeddings: [[0.1, 0.2]], region: "XX", license: "none" } },
  });
  assert.equal(r.status, 200);
  const [c] = puts();
  assert.equal(pathOf(c), `reports/TH/unknown/${id}/report.json`);
  assert.deepEqual(fileJson(c), { kind: "wrong_id", note: "hi", embeddings: [[0.1, 0.2]], region: "TH", photos: [], license: "CC BY 4.0", own_photos: true, app_version: "1.0.6" });
});

test("online-ID report passes the sender's answers through: how sure, background, precise location, hashed sender", async () => {
  const { id, ticket } = await begin({ type: "report", region: "ID-BA", name: "Hibiscus rosa-sinensis" });
  await call("PUT", "/v1/photo?n=1&tag=flower", { body: jpeg(), headers: { "Content-Type": "image/jpeg", "X-Upload-Ticket": ticket } });
  const fields = {
    kind: "online_id", verdict: "correct", suggested: "Hibiscus rosa-sinensis", high_confidence: true, credit: "OpenWild test",
    license: "CC BY 4.0", consent: true, how_sure: 4, background: "gardener", share_location: true,
    lat: 10.123457, lon: 20.987654, location_precision: "precise", location_accuracy_m: 6, submitter: "a".repeat(64),
    observed_on: "2026-03-09", observed_hour: 14, observed_source: "photo", client_id: "c".repeat(32),
  };
  const r = await call("POST", "/v1/finish", { body: { ticket, app_version: "1.0.16", photos: [{ n: 1, tag: "flower" }], fields } });
  assert.equal(r.status, 200);
  const p = puts();
  assert.deepEqual(p.map(pathOf), [`reports/ID-BA/hibiscus_rosa_sinensis/${id}/1_flower.jpg`, `reports/ID-BA/hibiscus_rosa_sinensis/${id}/report.json`]);
  const saved = fileJson(p[1]);
  for (const k of ["how_sure", "background", "lat", "lon", "location_accuracy_m", "location_precision", "submitter", "consent", "observed_on", "observed_hour", "observed_source", "client_id"]) assert.deepEqual(saved[k], fields[k], k);
  assert.equal(saved.region, "ID-BA");
});

test("scan upload, meta last, and result polling", async () => {
  const { id, ticket } = await begin({ type: "scan", region: "ID" });
  assert.match(id, /^[0-9a-f]{16}$/);
  await call("PUT", "/v1/photo?n=1&tag=leaf", { body: jpeg(), headers: { "Content-Type": "image/jpeg", "X-Upload-Ticket": ticket } });
  await call("POST", "/v1/finish", { body: { ticket, photos: [{ n: 1, tag: "leaf" }], offline_top: "Piper sarmentosum", share: false, app_version: "1.0.6" } });
  const p = puts();
  assert.deepEqual(p.map(pathOf), [`scans/${id}/1_leaf.jpg`, `scans/${id}/meta.json`]);
  assert.deepEqual(fileJson(p[1]), { region: "ID", photos: [{ file: "1_leaf.jpg", part: "leaf" }], offline_top: "Piper sarmentosum", share: false, app_version: "1.0.6" });

  github = () => new Response("", { status: 404 });
  assert.equal((await call("GET", `/v1/scan/${id}`)).status, 404);
  github = () => new Response(JSON.stringify({ top: [{ name: "Piper sarmentosum", score: 0.9 }] }), { status: 200 });
  const ok = await call("GET", `/v1/scan/${id}`);
  assert.equal(ok.status, 200);
  assert.equal((await ok.json()).top[0].name, "Piper sarmentosum");
  assert.equal((await call("GET", "/v1/scan/..%2F..%2Fsecret")).status, 400);
});

test("feedback lands where the weekly bot reads it", async () => {
  const r = await call("POST", "/v1/feedback", { body: { region: "ID", species: "Dracaena trifasciata", kind: "vote", app_version: "1.0.6", fields: { correct: true, stage: "flower", photo: "https://commons.wikimedia.org/x" } } });
  assert.equal(r.status, 200);
  const [c] = puts();
  assert.match(pathOf(c), /^feedback\/ID\/dracaena_trifasciata\/vote_[0-9a-f]{12}\.json$/);
  assert.deepEqual(fileJson(c), { correct: true, stage: "flower", photo: "https://commons.wikimedia.org/x", kind: "vote", species: "Dracaena trifasciata", region: "ID", app_version: "1.0.6" });
});

test("path tricks and bad input are refused before anything is written", async () => {
  const { ticket } = await begin({ type: "submission", region: "ID", name: "Piper betle" });
  const bad = [
    ["PUT", "/v1/photo?n=1&tag=../../x", jpeg()],
    ["PUT", "/v1/photo?n=0&tag=leaves", jpeg()],
    ["PUT", "/v1/photo?n=13&tag=leaves", jpeg()],
    ["PUT", "/v1/photo?n=1&tag=Leaves%2F", jpeg()],
    ["PUT", "/v1/photo?n=1&tag=leaves", new TextEncoder().encode("<svg>not a jpeg</svg>".padEnd(400))],
  ];
  for (const [m, p, body] of bad) {
    const r = await call(m, p, { body, headers: { "Content-Type": "image/jpeg", "X-Upload-Ticket": ticket } });
    assert.ok(r.status >= 400 && r.status < 500, `${p} -> ${r.status}`);
  }
  for (const body of [
    { type: "submission", region: "../ID", name: "x" },
    { type: "submission", region: "ID", name: "///" },
    { type: "upload", region: "ID", name: "x" },
    { type: "submission", region: "id", name: "x" },
  ]) assert.equal((await call("POST", "/v1/begin", { body })).status, 400);
  assert.equal((await call("POST", "/v1/feedback", { body: { region: "ID", species: "x", kind: "../vote" } })).status, 400);
  assert.equal((await call("POST", "/v1/feedback", { body: { region: "ID", species: "x", kind: "vote", fields: { "a/b": 1 } } })).status, 400);
  assert.equal(puts().length, 0);
});

test("forged, altered and expired tickets are refused", async () => {
  const { ticket } = await begin({ type: "scan", region: "ID" });
  const [b, s] = ticket.split(".");
  const altered = Buffer.from(JSON.stringify({ ...JSON.parse(Buffer.from(b, "base64url")), f: "inbox/ID/x/y" })).toString("base64url") + "." + s;
  const expired = await sign(env(), { t: "scan", r: "ID", n: "", i: "a".repeat(16), f: `scans/${"a".repeat(16)}` }, -10);
  const other = await sign(env({ TICKET_KEY: "z".repeat(48) }), { t: "scan", r: "ID", n: "", i: "a".repeat(16), f: "scans/x" });
  for (const t of [altered, expired, other, "", "a.b.c"]) {
    const r = await call("PUT", "/v1/photo?n=1&tag=leaf", { body: jpeg(), headers: { "Content-Type": "image/jpeg", "X-Upload-Ticket": t } });
    assert.equal(r.status, 401);
  }
  assert.equal(puts().length, 0);
});

test("size limits", async () => {
  const { ticket } = await begin({ type: "scan", region: "ID" });
  const big = await call("PUT", "/v1/photo?n=1&tag=leaf", { body: jpeg(4 * 1024 * 1024 + 10), headers: { "Content-Type": "image/jpeg", "X-Upload-Ticket": ticket } });
  assert.equal(big.status, 413);
  const huge = await call("POST", "/v1/feedback", { body: { region: "ID", species: "x", kind: "vote", fields: { note: "a".repeat(300 * 1024) } } });
  assert.equal(huge.status, 413);
  const many = await call("POST", "/v1/finish", { body: { ticket, photos: [1, 2, 3, 4, 5, 6, 7].map((n) => ({ n, tag: "leaf" })) } });
  assert.equal(many.status, 400);
});

test("rate limit answers 429", async () => {
  const e = env({ RL_WRITE: { limit: async () => ({ success: false }) } });
  const r = await call("POST", "/v1/feedback", { e, body: { region: "ID", species: "x", kind: "vote" } });
  assert.equal(r.status, 429);
});

test("upstream errors never leak the credential", async () => {
  github = () => new Response(JSON.stringify({ message: `bad credentials ${SECRET_TOKEN}` }), { status: 403 });
  const errors = [];
  const orig = console.error;
  console.error = (...a) => errors.push(a.join(" "));
  const r = await call("POST", "/v1/feedback", { body: { region: "ID", species: "Piper betle", kind: "vote" } });
  console.error = orig;
  assert.equal(r.status, 502);
  const text = await r.text();
  assert.ok(!text.includes(SECRET_TOKEN) && !errors.join(" ").includes(SECRET_TOKEN));
});

test("relay refuses uploads until it has a credential, and setup is off once it does", async () => {
  const r = await call("POST", "/v1/feedback", { e: env({ GH_TOKEN: undefined }), body: { region: "ID", species: "x", kind: "vote" } });
  assert.equal(r.status, 503);
  assert.equal((await call("GET", "/setup", { e: env({ SETUP_PUBKEY: "x", SETUP_KV: {} }) })).status, 404);
  const h = await (await call("GET", "/v1/health")).json();
  assert.deepEqual(h, { ok: true, ready: true });
});

test("GitHub App: short-lived token scoped to the inbox repo, cached", async () => {
  const { privateKey } = generateKeyPairSync("rsa", { modulusLength: 2048 });
  const e = env({ GH_TOKEN: undefined, GH_APP_ID: "12345", GH_APP_PRIVATE_KEY: privateKey.export({ type: "pkcs8", format: "pem" }) });
  github = (url, init) => {
    if (url.endsWith("/repos/zenv99/openwild-inbox/installation")) return new Response(JSON.stringify({ id: 99 }), { status: 200 });
    if (url.endsWith("/app/installations/99/access_tokens")) return new Response(JSON.stringify({ token: "ghs_inst", expires_at: new Date(Date.now() + 3600e3).toISOString() }), { status: 201 });
    return new Response("{}", { status: 201 });
  };
  for (let i = 0; i < 2; i++) assert.equal((await call("POST", "/v1/feedback", { e, body: { region: "ID", species: "Piper betle", kind: "vote" } })).status, 200);
  const tokenCalls = calls.filter((c) => c.url.includes("access_tokens"));
  assert.equal(tokenCalls.length, 1, "token cached");
  assert.deepEqual(tokenCalls[0].body, { repositories: ["openwild-inbox"], permissions: { contents: "write" } });
  const jwt = calls[0].init.headers.Authorization.split(" ")[1];
  const claims = JSON.parse(Buffer.from(jwt.split(".")[1], "base64url"));
  assert.equal(claims.iss, "12345");
  assert.ok(claims.exp - claims.iat <= 600);
  assert.equal(puts()[0].init.headers.Authorization, "Bearer ghs_inst");
});

test("setup: manifest flow parks the app key encrypted, never on the page", async () => {
  const { publicKey, privateKey } = generateKeyPairSync("rsa", { modulusLength: 2048 });
  const kv = new Map();
  const e = env({
    GH_TOKEN: undefined,
    SETUP_PUBKEY: publicKey.export({ type: "spki", format: "der" }).toString("base64"),
    SETUP_KV: { put: async (k, val, o) => kv.set(k, { val, o }) },
  });
  const start = await call("GET", "/setup", { e });
  assert.equal(start.status, 200);
  const html = await start.text();
  const state = decodeURIComponent(html.match(/state=([^"&]+)/)[1]);
  assert.match(html, /name="manifest"/);
  github = (url) =>
    url.includes("/app-manifests/abcdef123/conversions")
      ? new Response(JSON.stringify({ id: 777, slug: "openwild-inbox-relay", pem: "-----BEGIN RSA PRIVATE KEY-----\nSECRETPEM\n-----END RSA PRIVATE KEY-----", owner: { login: "zenv99" }, client_secret: "cs", webhook_secret: "ws" }), { status: 201 })
      : new Response("{}", { status: 404 });
  const done = await call("GET", `/setup/done?code=abcdef123&state=${encodeURIComponent(state)}`, { e });
  const page = await done.text();
  assert.ok(page.includes("/apps/openwild-inbox-relay/installations/new"));
  assert.ok(!page.includes("SECRETPEM"));
  const { val, o } = kv.get("app:777");
  assert.equal(o.expirationTtl, 172800);
  assert.ok(!val.includes("SECRETPEM"));
  const blob = JSON.parse(val);
  const aes = privateDecrypt({ key: privateKey, oaepHash: "sha256", padding: constants.RSA_PKCS1_OAEP_PADDING }, Buffer.from(blob.k, "base64"));
  const c = Buffer.from(blob.c, "base64");
  const d = createDecipheriv("aes-256-gcm", aes, Buffer.from(blob.iv, "base64"));
  d.setAuthTag(c.subarray(c.length - 16));
  const plain = JSON.parse(Buffer.concat([d.update(c.subarray(0, c.length - 16)), d.final()]).toString());
  assert.deepEqual(Object.keys(plain).sort(), ["id", "pem", "slug"]);

  const bad = await call("GET", "/setup/done?code=abcdef123&state=forged.sig", { e });
  assert.match(await bad.text(), /expired/);
  github = () => new Response(JSON.stringify({ id: 1, slug: "x", pem: "p", owner: { login: "someone-else" } }), { status: 201 });
  const st2 = decodeURIComponent((await (await call("GET", "/setup", { e })).text()).match(/state=([^"&]+)/)[1]);
  assert.match(await (await call("GET", `/setup/done?code=abcdef123&state=${encodeURIComponent(st2)}`, { e })).text(), /Wrong account/);
});
