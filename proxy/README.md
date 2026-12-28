# Saigai proxy (Cloudflare Worker)

**Deployed:** <https://saigai-proxy.saigai-hack.workers.dev>

Verified on 26 Dec 2026 from this machine:

- `GET /health` → `{"ok":true,"limits":{...}}`
- `POST /v1/chat` → `{"content":"proxy-ok","model":"sarvam-105b-conversations"}` (one paid call, secret confirmed wired)
- `POST /v1/tts` with 3,000 chars → `413 text_too_long` (refused before calling Sarvam)
- `POST /v1/tts` with `fr-FR` → `400 language_not_allowed`

The only component that holds the Sarvam API key. The Android app talks to this
Worker; the key never ships in the APK and is never in git.

| Route | Purpose | Sarvam API |
| --- | --- | --- |
| `GET /health` | Liveness + the limits below | none |
| `POST /v1/tts` | JSON `{text, language_code, speaker}` → `audio/mpeg` | `bulbul:v4-flash` |
| `POST /v1/stt` | `multipart/form-data` `file` + `language_code` → `{transcript}` | `saaras:v4` |
| `POST /v1/chat` | JSON `{messages, model?, max_tokens?}` → `{content, model, fallback}`. If 105B answers 429/5xx or is unreachable, retries once on Token Factory `gemma4` (open weights); the client cannot pick it | `sarvam-105b-conversations`, fallback `gemma4` via `/v2/chat/completions` |
| `POST /v1/translate` | JSON `{input, source_language_code ('auto' allowed), target_language_code}` → `{translated_text}` | `mayura:v1` |
| `POST /v1/check` | JSON `{kind: 'rewrite'\|'chips', source, candidate}` → `{pass, probability, threshold}`. The yes/no question is fixed in the proxy; pass needs p ≥ 0.9 | `sarvam-prism` via `/v2/systemone` |
| `POST /v1/doc/parse` | `multipart/form-data` `file` (JPEG, PNG or PDF, ≤ 4 MB) + optional `language_code` → `{job_id}` | `sarvam-vision-v1` via `/doc-ai/v1/job/parse` |
| `POST /v1/doc/result` | JSON `{job_id}` → `{status: pending\|completed\|failed, text}`. Waits up to ~12 s inside the Worker | Document AI job status + results |

> **Not yet called live (28 Dec 2026).** `/v1/check`, `/v1/doc/*` and the `gemma4` fallback are covered by mocked tests built from Sarvam's published API reference, but the Worker has not been redeployed with them. Redeploy (`npm run deploy`), then run one real call of each before the demo. Document AI results are read defensively (any block with a `text` field, in page and reading order) because the docs do not publish the results schema.

## Limits (enforced, from `src/limits.js`)

| Limit | Value |
| --- | --- |
| Audio per STT request | 5 MB (30 s of 16 kHz mono WAV is ~960 KB; Sarvam caps STT at 30 s) |
| JSON body | 32 KB |
| TTS text | 2,500 chars (Sarvam's Bulbul REST limit) |
| Prompt text | 4,000 chars across all messages |
| `max_tokens` | capped at 512 |
| Per-client burst | 20 requests/minute |
| Global daily cap | 300 requests per UTC day |
| Chat models | `sarvam-105b`, `sarvam-105b-conversations` only (fallback `gemma4` is chosen by the proxy, never the client) |
| Prism check text | 2,000 chars across source + candidate; pass at p ≥ 0.9 |
| Slip upload | 4 MB, JPEG/PNG/PDF; result text capped at 4,000 chars |
| Languages | the 11 shipped packs: `ta-IN`, `en-IN`, `hi-IN`, `kn-IN`, `te-IN`, `ml-IN`, `bn-IN`, `mr-IN`, `gu-IN`, `pa-IN`, `od-IN` |

Two honest caveats:

- **KV counters are eventually consistent.** The minute bucket and daily cap are
  approximate if requests arrive simultaneously from different edges. They are a
  budget guard, not a billing system.
- **A missing `USAGE` KV binding fails closed (503).** Misconfiguration is loud
  on purpose: a proxy that silently loses its cap is worse than one that refuses.

## Test locally (no credits spent)

Sarvam is mocked in every test, so `npm test` cannot consume quota.

```bash
cd proxy
npm install
npm test          # 17 tests, node --test
```

## Deploy

Requires a Cloudflare account (the free plan is enough) and, once, an
interactive `wrangler login`.

### 1. Log in

```bash
cd proxy
npx wrangler login
```

### 2. Create the KV namespace

Already created for this account (26 Dec 2026); the ids are committed in
`wrangler.toml`. To recreate from scratch:

```bash
npx wrangler kv namespace create USAGE
npx wrangler kv namespace create USAGE --preview
```

Paste the printed `id` and `preview_id` into `wrangler.toml`.

### 3. Store the Sarvam key as a secret

```bash
npx wrangler secret put SARVAM_API_KEY
# paste the key at the prompt; it is encrypted at rest and never echoed back
```

Optional shared app token:

```bash
npx wrangler secret put APP_TOKEN
```

### 4. Deploy

```bash
npx wrangler deploy
```

The output prints the Worker URL, e.g. `https://saigai-proxy.<subdomain>.workers.dev`.

> **First-deploy gotcha:** a brand-new `workers.dev` subdomain needs a certificate
> provisioned before HTTPS works. Right after the first deploy, `http://` answered
> immediately while `https://` failed the TLS handshake (alert 40). It started
> serving HTTPS about 90 seconds later. If you see handshake failures on a fresh
> deploy, wait and retry rather than re-deploying.

> **Preview URLs:** `preview_urls = false` in `wrangler.toml`. Every extra public
> entry point is another way to spend the credit budget.

### 5. Verify

```bash
curl https://saigai-proxy.saigai-hack.workers.dev/health
```

Expect `{"ok":true,"limits":{...}}`. This route calls no Sarvam API and costs
nothing. Note that Cloudflare's WAF returns `403 error code: 1010` for some
non-browser user agents (Python's `urllib` was blocked here); use `curl` or a
real HTTP client when verifying from a script.

### 6. Point the app at it

The Worker URL goes into the app as `SAIGAI_PROXY_BASE_URL` (build config, not a
secret). Until M2 adds the `INTERNET` permission the app cannot reach it at all —
that is expected, because M1 landed the proxy before the app is allowed to talk.

## Deployed state (26 Dec 2026)

| Item | Value |
| --- | --- |
| Worker URL | `https://saigai-proxy.saigai-hack.workers.dev` |
| Account | `supriyapadmashini@gmail.com` (`bdff86ea...`) — free plan |
| `workers.dev` subdomain | `saigai-hack` (registered for this deploy; `saigai` was taken) |
| KV namespace `USAGE` | `ca6cba78...` / preview `c06d4c3f...` |
| `SARVAM_API_KEY` | stored as an encrypted Worker secret, never in git |
| Preview URLs | disabled |

Credit spend during M1: **1 chat call**. All 17 tests mock Sarvam, and the two
limit checks were refused before reaching Sarvam.
