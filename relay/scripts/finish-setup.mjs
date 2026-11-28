#!/usr/bin/env node
// Maintainer step after /setup: moves the new GitHub App's key from the encrypted KV copy into Worker
// secrets, then deletes the KV copy. Prints nothing secret.
//   node scripts/finish-setup.mjs <path-to-setup-private-key.pem>
import { execFileSync } from "node:child_process";
import { readFileSync } from "node:fs";
import { createPrivateKey, privateDecrypt, createDecipheriv, constants } from "node:crypto";

const keyFile = process.argv[2];
if (!keyFile) throw new Error("usage: finish-setup.mjs <setup-private-key.pem>");
const wr = (args, input) => execFileSync("npx", ["-y", "wrangler@4", ...args], { input, encoding: "utf8", stdio: [input ? "pipe" : "ignore", "pipe", "pipe"] });

const ns = JSON.parse(readFileSync(new URL("../wrangler.jsonc", import.meta.url), "utf8").replace(/^\s*\/\/.*$/gm, "")).kv_namespaces[0].id;
const keys = JSON.parse(wr(["kv", "key", "list", "--namespace-id", ns, "--remote"]));
const appKeys = keys.map((k) => k.name).filter((n) => n.startsWith("app:"));
if (appKeys.length !== 1) throw new Error(`expected one app waiting in KV, found ${appKeys.length}`);
const blob = JSON.parse(wr(["kv", "key", "get", appKeys[0], "--namespace-id", ns, "--remote", "--text"]));

const priv = createPrivateKey(readFileSync(keyFile));
const aes = privateDecrypt({ key: priv, oaepHash: "sha256", padding: constants.RSA_PKCS1_OAEP_PADDING }, Buffer.from(blob.k, "base64"));
const c = Buffer.from(blob.c, "base64");
const d = createDecipheriv("aes-256-gcm", aes, Buffer.from(blob.iv, "base64"));
d.setAuthTag(c.subarray(c.length - 16));
const app = JSON.parse(Buffer.concat([d.update(c.subarray(0, c.length - 16)), d.final()]).toString("utf8"));

const pkcs8 = createPrivateKey(app.pem).export({ type: "pkcs8", format: "pem" });
wr(["secret", "put", "GH_APP_PRIVATE_KEY"], pkcs8);
wr(["secret", "put", "GH_APP_ID"], String(app.id));
wr(["kv", "key", "delete", appKeys[0], "--namespace-id", ns, "--remote"]);
console.log(`GitHub App ${app.slug} (id ${app.id}) is now the relay's credential; the KV copy is deleted.`);
