// One-time setup of the relay's GitHub App with GitHub's manifest flow, so the owner only clicks:
//   /setup -> "Create GitHub App" on github.com -> "Install" on the inbox repo only.
// The app's private key never appears on a page. It is encrypted to an offline public key
// (SETUP_PUBKEY) and parked in KV for at most two days; the maintainer moves it into a Worker secret
// with scripts/finish-setup.mjs and deletes the KV copy. Setup turns itself off once the app is set.

import { Buffer } from "node:buffer";
import { configured } from "./github.js";
import { sign, verify } from "./ticket.js";

const esc = (s) => String(s).replace(/[&<>"']/g, (c) => `&#${c.charCodeAt(0)};`);

const page = (title, body) =>
  new Response(
    `<!doctype html><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1">` +
      `<title>${esc(title)}</title><body style="font:17px/1.5 system-ui;max-width:34rem;margin:2rem auto;padding:0 1rem">` +
      `<h1 style="font-size:1.4rem">${esc(title)}</h1>${body}</body>`,
    {
      headers: {
        "Content-Type": "text/html; charset=utf-8",
        "Cache-Control": "no-store",
        "Content-Security-Policy": "default-src 'none'; style-src 'unsafe-inline'; form-action https://github.com",
        "Referrer-Policy": "no-referrer",
      },
    },
  );

export function manifest(base) {
  return {
    name: "OpenWild Inbox Relay",
    url: "https://github.com/zenv99/openwild",
    description: "Writes photos and feedback sent from the OpenWild app into the openwild-inbox repository.",
    hook_attributes: { url: `${base}/setup/no-webhook`, active: false },
    redirect_url: `${base}/setup/done`,
    setup_url: `${base}/setup/installed`,
    public: false,
    default_permissions: { contents: "write", metadata: "read" },
    default_events: [],
  };
}

async function encryptFor(pubB64, data) {
  const pub = await crypto.subtle.importKey("spki", Buffer.from(pubB64, "base64"), { name: "RSA-OAEP", hash: "SHA-256" }, false, ["encrypt"]);
  const aes = await crypto.subtle.generateKey({ name: "AES-GCM", length: 256 }, true, ["encrypt"]);
  const iv = crypto.getRandomValues(new Uint8Array(12));
  const c = await crypto.subtle.encrypt({ name: "AES-GCM", iv }, aes, new TextEncoder().encode(JSON.stringify(data)));
  const k = await crypto.subtle.encrypt({ name: "RSA-OAEP" }, pub, await crypto.subtle.exportKey("raw", aes));
  const b = (x) => Buffer.from(x).toString("base64");
  return JSON.stringify({ k: b(k), iv: b(iv), c: b(c) });
}

export async function handleSetup(request, env, url) {
  if (configured(env) || !env.SETUP_PUBKEY || !env.SETUP_KV) return null; // setup is off
  const base = `${url.protocol}//${url.host}`;

  if (url.pathname === "/setup") {
    const state = await sign(env, { t: "setup" }, 3600);
    const action = `https://github.com/settings/apps/new?state=${encodeURIComponent(state)}`;
    return page(
      "OpenWild relay setup, step 1 of 2",
      `<p>This creates a private GitHub App that can only write files to the repository you install it on.</p>` +
        `<form method="post" action="${esc(action)}"><input type="hidden" name="manifest" value="${esc(JSON.stringify(manifest(base)))}">` +
        `<button style="font-size:1.1rem;padding:.6rem 1.2rem">Create the GitHub App</button></form>` +
        `<p>On GitHub, press <b>Create GitHub App for ${esc(env.SETUP_OWNER)}</b>.</p>`,
    );
  }

  if (url.pathname === "/setup/done") {
    const code = url.searchParams.get("code") || "";
    if (!/^[A-Za-z0-9_-]{8,128}$/.test(code) || !(await verify(env, url.searchParams.get("state")))) {
      return page("Setup link expired", `<p>Open <a href="/setup">/setup</a> again.</p>`);
    }
    const r = await fetch(`https://api.github.com/app-manifests/${code}/conversions`, {
      method: "POST",
      headers: { Accept: "application/vnd.github+json", "User-Agent": "openwild-relay", "X-GitHub-Api-Version": "2022-11-28" },
    });
    if (!r.ok) return page("GitHub did not accept the setup code", `<p>Open <a href="/setup">/setup</a> again.</p>`);
    const app = await r.json();
    if (!app.owner || String(app.owner.login).toLowerCase() !== String(env.SETUP_OWNER).toLowerCase()) {
      return page("Wrong account", `<p>The app must belong to ${esc(env.SETUP_OWNER)}.</p>`);
    }
    const blob = await encryptFor(env.SETUP_PUBKEY, { id: app.id, slug: app.slug, pem: app.pem });
    await env.SETUP_KV.put(`app:${app.id}`, blob, { expirationTtl: 172800 });
    const install = `https://github.com/apps/${encodeURIComponent(app.slug)}/installations/new`;
    return page(
      "Step 2 of 2: install it on the inbox only",
      `<p>Choose <b>Only select repositories</b>, pick <b>${esc(String(env.INBOX_REPO).split("/")[1])}</b>, then press <b>Install</b>.</p>` +
        `<p><a href="${esc(install)}" style="font-size:1.1rem">Install the app</a></p>`,
    );
  }

  if (url.pathname === "/setup/installed") {
    return page("All set", `<p>The app is installed. Tell the OpenWild bot "done" and it will switch the relay on.</p>`);
  }
  return null;
}
