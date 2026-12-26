# Saigai proxy (Cloudflare Worker)

The only component that holds the Sarvam API key. The Android app talks to this
Worker; the key never ships in the APK and is never in git.

| Route | Purpose | Sarvam API |
| --- | --- | --- |
| `GET /health` | Liveness + the limits below | none |
| `POST /v1/tts` | JSON `{text, language_code, speaker}` → `audio/mpeg` | `bulbul:v4-flash` |
| `POST /v1/stt` | `multipart/form-data` `file` + `language_code` → `{transcript}` | `saaras:v4` |
| `POST /v1/chat` | JSON `{messages, model?, max_tokens?}` → `{content}` | `/v2/chat/completions` |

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
| Chat models | `sarvam-105b`, `sarvam-105b-conversations` only |
| Languages | `ta-IN`, `en-IN`, `hi-IN` only |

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

```bash
npx wrangler kv namespace create USAGE
npx wrangler kv namespace create USAGE --preview
```

Paste the printed `id` and `preview_id` into `wrangler.toml`, replacing
`REPLACE_WITH_KV_NAMESPACE_ID` / `REPLACE_WITH_KV_PREVIEW_ID`.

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

### 5. Verify

```bash
curl https://saigai-proxy.<subdomain>.workers.dev/health
```

Expect `{"ok":true,"limits":{...}}`. This route calls no Sarvam API and costs
nothing.

### 6. Point the app at it

The Worker URL goes into the app as `SAIGAI_PROXY_BASE_URL` (build config, not a
secret). Until M2 adds the `INTERNET` permission the app cannot reach it at all —
that is expected, because M1 lands the proxy before the app is allowed to talk.

## Not done here

Deployment was **not** performed: this machine has no Cloudflare credentials
(`wrangler login` is interactive, no `CLOUDFLARE_API_TOKEN` is set). Everything
above is verified locally under `workerd` via `wrangler dev`; the hosted URL does
not exist yet and must not be claimed until step 4 has run.
