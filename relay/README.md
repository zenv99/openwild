# OpenWild upload relay

A small Cloudflare Worker between the app and the private `openwild-inbox` repository. The app carries
no key; the relay holds the only credential, checks every request and writes exactly the files the app
used to write itself, so the inbox bots did not change.

| Request | What it does |
| --- | --- |
| `POST /v1/begin` `{type: submission\|report\|scan, region, name}` | Picks the folder and id, returns `{id, ticket}` (signed, 1 hour) |
| `PUT /v1/photo?n=1&tag=leaves` + `X-Upload-Ticket`, body `image/jpeg` | Writes `<folder>/<n>_<tag>.jpg` (JPEG only, at most 4 MB) |
| `POST /v1/finish` `{ticket, photos:[{n,tag}], ...}` | Writes `submission.json` / `report.json` / `meta.json` last, built by the relay |
| `POST /v1/feedback` `{region, species, kind, fields}` | Writes `feedback/<region>/<plant>/<kind>_<id>.json` |
| `GET /v1/scan/<id>` | The online-check answer, or 404 while it is pending |
| `POST /v1/plantnet` multipart `images` + `organs`, header `X-Install-Id` | Forwards up to 5 JPEGs to Pl@ntNet and returns its answer. Nothing is stored. 429 busy when an install or the daily total (450) is used up, 504 on timeout |
| `GET /v1/health` | `{ok, ready}` |

Safety: the relay chooses every path (region, kind and tag are pattern-checked, plant names only reach a
path through the same slug rule the app used), never overwrites a file, caps sizes, rate-limits per IP,
keeps no request logs, and never logs or returns its credential.

## Credential

Preferred: a private GitHub App installed on `openwild-inbox` only, with Contents: write. The relay
signs a JWT with the app key and gets a 1-hour installation token limited to that repository. Set it up
once by opening `https://openwild-relay.q-21f.workers.dev/setup` (GitHub's manifest flow: create, then
install on the inbox only); then a maintainer runs `node scripts/finish-setup.mjs <setup-key.pem>` to
move the key into Worker secrets. `/setup` switches itself off once the relay has a credential.

Fallback: a fine-grained token (Contents: write on `openwild-inbox` only) in the `GH_TOKEN` secret.

The Pl@ntNet route needs the secret `PLANTNET_API_KEY` (free key from my.plantnet.org).

Secrets, set with `npx wrangler secret put NAME`, never committed: `TICKET_KEY`, `GH_APP_ID`,
`GH_APP_PRIVATE_KEY` (PKCS#8 PEM), or `GH_TOKEN`.

## Develop

    npm test              # node:test, no network
    npx wrangler deploy   # from relay/

## Online Search Unlock ($4.99 beta)

When `UNLOCK_KEY` is set as a Worker secret (unless `PAYWALL_ENABLED=false`), online search routes
(`POST /v1/plantnet`, `POST /v1/begin` with `type: "scan"`, and `GET /v1/scan/<id>`) require a valid
HMAC-signed `X-Unlock-Token` header and return `402 Payment Required` without one. Community photo
submissions, reports, feedback, and health checks stay free and ungated.

Unlock endpoints:
- `POST /v1/unlock/checkout` — creates a Stripe Checkout Session for `STRIPE_PRICE_ID` ($4.99 one-time)
- `POST /v1/unlock/webhook` — verifies `Stripe-Signature` and mints/revokes tokens in `SETUP_KV`
- `GET /v1/unlock/success?session_id=...` — shows an `openwild://unlock?token=...` deep link and copyable unlock code
- `GET /v1/unlock/cancel` — cancellation page
- `POST /v1/unlock/verify` — verifies a token and returns `{ ok: true, tier }` or `402`

Additional secrets for paid unlock (never committed): `UNLOCK_KEY`, `STRIPE_SECRET_KEY`, `STRIPE_PRICE_ID`, `STRIPE_WEBHOOK_SECRET`.
