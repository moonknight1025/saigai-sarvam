# Design note v1.1 — the network boundary

Status: current (supersedes the data-residency clause and the offline-only rule of
[`DESIGN_DOC_B1.md`](DESIGN_DOC_B1.md) for this build)
Owner: Project Lead (Saigai), hackathon fork
Written: 2026-12-26
Scope: exactly what now leaves the device, what does not, and what must stay true.
`DESIGN_DOC_B1.md` stays frozen and unedited; this note is the amendment.

## Why this note exists

`DESIGN_DOC_B1.md` states:

> Data Residency: 100% on-device processing. Zero video frames, hand coordinates, or
> voice recordings are stored permanently or transmitted to any cloud server.

and the v1.0 app declared no `INTERNET` permission at all, so the platform enforced
that claim rather than trusting convention. The hackathon build cannot keep both
halves of that statement: Sarvam speech-to-text and 100% on-device processing are
mutually exclusive. Pretending otherwise — leaving the claim in the README while the
manifest quietly gained a network permission — is the exact failure mode the original
`check_m1.py` was written to prevent.

So the claim changes, in writing, here.

## The boundary after v1.1

| Data | Leaves the device | Where it goes |
| --- | --- | --- |
| Camera frames | **no** | stays in the CameraX pipeline |
| Hand landmarks (21 points/hand) | **no** | stays in memory for the skeleton |
| Staff speech (audio) | **yes** | app → Saigai proxy → Sarvam `saaras:v4` → transcript |
| Transcript / staff text | **yes** | app → Saigai proxy → Sarvam `sarvam-105b` |
| Word-chip sentence (English) + target language code | **yes** | app → Saigai proxy → Sarvam `mayura:v1` translate ��� translated sentence |
| Quick Card speech | **no** | bundled `assets/audio/*.mp3`, generated once offline |
| Analytics / telemetry | **none** | no analytics SDK is present |

Audio is buffered in memory by `WavRecorder` and never written to a file: the mic
indicator is visible while recording, and the bytes are dropped after transcription.
`RECORD_AUDIO` is declared in the manifest and asserted by `scripts/check_m1.py`.

## Key custody

- The Sarvam key exists only as an encrypted Cloudflare Worker secret.
- The app holds **no** key and calls only `https://saigai-proxy.saigai-hack.workers.dev`.
- `proxy/README.md` documents the deploy; `proxy/src/limits.js` is the single source of
  the caps: 20 req/min per client, 300 req/day, 5 MB audio, 2,500-char TTS, 4,000-char
  prompt, 1,000-char translate, models restricted to `sarvam-105b` /
  `sarvam-105b-conversations` (chat) and `mayura:v1` (translate), languages to the 11
  shipped codes (`ta-IN`, `en-IN`, `hi-IN`, `kn-IN`, `te-IN`, `ml-IN`, `bn-IN`,
  `mr-IN`, `gu-IN`, `pa-IN`, `od-IN`). Four products are proxied: Bulbul, Saaras,
  105B and Mayura.

## What must stay true (and is checked)

1. **Quick Cards play with the radio off.** They use bundled audio, never TTS-only.
   `scripts/check_m1.py` fails if any of the 40 clips is missing or empty.
2. **The camera path never opens a socket.** Frames and landmarks are not inputs to any
   network call.
3. **The mic is visibly recording** while staff speech is captured, and no audio file is
   written to disk.
4. **`ACCESS_NETWORK_STATE` stays stripped** from the merged manifest — the app does not
   probe connectivity.

## What "offline" means now

Offline covers the signer's side: Quick Cards, the camera, the skeleton and hand
tracking all work in airplane mode. It does not cover the hearing person's speech; those
features must say why they are unavailable rather than failing silently.

## Safety statement

Saigai is **not** a certified interpreter and **not** a medical or legal tool. It must
never alter numbers, names, doses or amounts: if simplification would change one, the
original transcript is shown instead of a rewritten version. Sign definitions and phrase
wording have **not** been validated by ISL signers or a native Tamil reviewer (M0 is
still open); treat the catalog as provisional translation.

## Not verified at the time of writing

- No physical device was attached, so none of the above is device-tested yet.
- Simplification fidelity has not been evaluated against a held-out set.
- The proxy caps are KV-based and therefore approximate under concurrency.

## Known limitation: the number guard is not a meaning guard

`ReplySimplifier.preservesNumbers` compares numeric tokens only. It catches a
changed, dropped or invented number — a live test changed "500 மில்லிகிராம்" faithfully
and passed. It cannot catch a *semantic* addition: in the same live test the model
also emitted "பரிசோதனை முடிந்தது" ("the examination is finished"), which the source
("after the examination") only implies. That is why the original transcript is shown
above the rewrite at all times, and why the app is explicitly not a medical tool.
Strict name and dose-unit checking is future work, not a solved problem.
