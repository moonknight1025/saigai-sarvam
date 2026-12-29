<img src="docs/screenshots/app-icon.png" width="96" height="96" align="right" alt="Saigai app icon: white open hand on deep blue" />

# Saigai (சைகை)

An Android app for a Deaf person at a hospital or bank counter where no interpreter exists. The Deaf person gets one of 10 Indian languages (or English) out loud; the staff member's speech comes back as large captions.

The launcher icon (`res/drawable/ic_launcher_foreground.xml`, adaptive icon) is the
same white open hand on deep blue as the in-app mark: sign in, speech out.

- **Android only.** No iOS, no web, no continuous ISL grammar.
- **Not** a certified interpreter and **not** a medical or legal tool.
- **Offline where it matters:** Quick Cards, the camera and hand tracking run in airplane mode because all card audio is bundled. The staff member's speech goes to Sarvam through **our own proxy** — the app holds no API key. See [`docs/decisions/DESIGN_NOTE_v1.1.md`](docs/decisions/DESIGN_NOTE_v1.1.md).

The contract everything else follows is the frozen design doc: [`docs/decisions/DESIGN_DOC_B1.md`](docs/decisions/DESIGN_DOC_B1.md). Live status is [`CONTEXT.md`](CONTEXT.md); the doc index is [`docs/README.md`](docs/README.md).

## Status of this repository

> **Forked for the Sarvam AI Year-End Hackathon 2026** (track: Open Initiative).
> This repo starts from [`PREETHI2107/Saigai`](https://github.com/PREETHI2107/Saigai) at tag
> [`pre-hackathon-baseline`](../../releases/tag/pre-hackathon-baseline). Everything below the
> next heading was inherited; everything after it is hackathon work.

The two sections are kept apart deliberately so a reviewer can tell what already existed
from what was built between 26 and 29 December 2026.

## What it does

Five ways to get a message across, in the order they were built:

| Feature | How it works |
| --- | --- |
| **Quick Cards** | 20 hospital/bank/emergency/general phrases. Tap a card, it speaks. Audio for all 11 packs is pre-generated with Sarvam Bulbul and bundled (220 clips), so it works with the radio off. |
| **Word chips** | Tap meanings (PAIN, HEAD, MEDICINE…). Sarvam 105B composes one short English sentence; Sarvam **Mayura** translates it into the selected pack language; **nothing is spoken until the user confirms**. |
| **Staff speech** | Hold the mic. Saaras v4 transcribes, 105B shortens the reply, and the original transcript always stays visible. Any rewrite that changes a number or dose is thrown away. |
| **Read a slip** | The clerk hands over a prescription, form or receipt. Pick a photo: Sarvam **Vision** (Document AI) reads it, 105B turns it into short bullet points (**Summary**), Mayura puts the bullets and the text in your language, and the same number guard applies to both. The machine-read original always stays on screen, with a reminder to check doses and amounts with staff. |
| **Hand signs (prototype)** | 8 static signs from the on-device MediaPipe landmarks, nearest-neighbour with an "unknown" gate. A 52-sample baseline for 5 signs ships in the APK; the other 3 are recorded in-app. Not validated by ISL signers. |

## Try it

**Open the live page:** <https://moonknight1025.github.io/saigai-sarvam/>

**No build needed — install the released APK:**

[**Download Saigai 0.5.1 — prescription-focused slip summary (arm64)**](https://github.com/moonknight1025/saigai-sarvam/releases/download/v0.5.1-hackathon/saigai-0.5.1-hackathon-arm64-debug.apk) · [release page](https://github.com/moonknight1025/saigai-sarvam/releases/tag/v0.5.1-hackathon)

- 60 MB, `versionCode 7` / `0.5.1-hackathon`, debug-signed, Android 8+ **arm64** phone (verified on a Samsung S20 FE, Android 13 — prescription-focused slip summary + Prism-gated word chips included — and an Android 15 emulator).
- Open the APK on the phone, allow "install unknown apps" when prompted, then grant **camera** and **microphone** on first launch.
- SHA-256: `f6f53c04f5fec8b9888047e62a6d3ea9a19c25fee28d1e7a09a0cde22192fa49`.

Build it yourself:

Prerequisites: **JDK 17**, **Android SDK 35** (build-tools 35.0.0), an arm64 Android phone with USB debugging.

```bash
git clone https://github.com/moonknight1025/saigai-sarvam.git
cd saigai-sarvam

export SAIGAI_JDK=/path/to/jdk-17          # Gradle 8.11 does not run on JDK 21+
export ANDROID_HOME=/path/to/android-sdk

python scripts/fetch_hand_model.py          # 7.8 MB MediaPipe model (git-ignored)
python scripts/check_m1.py                  # static checks, no SDK needed
./build-debug.sh                            # or build-debug.bat on Windows

adb install -r app/build/outputs/apk/debug/app-arm64-v8a-debug.apk
```

First launch: grant **camera** (sign recognition + hand skeleton) and **microphone** (staff speech). The app points at the already-deployed proxy:

```text
https://saigai-proxy.saigai-hack.workers.dev
```

Override with `./gradlew :app:assembleDebug -PsaigaiProxyUrl=https://your-worker.workers.dev`. To run your own proxy, see [`proxy/README.md`](proxy/README.md) — it holds the Sarvam key as a Worker secret, so the key never reaches the APK.

**Word chips now work in all 10 Indian languages**: 105B composes the sentence in English and Mayura translates it into the selected pack before you confirm.

**Trying the sign feature:** the app ships a baseline of 52 samples for **five** signs (`have-fever`, `have-pain-here`, `thank-you`, `where-atm`, `help-urgently`) — hold one steady in view of the camera and the sign row names it and speaks it in the selected language. For the other three signs (`need-medicine`, `need-doctor`, `withdraw-money`) tap *Record sign samples*, capture ~10 samples each, and recognition then runs live on the same landmark stream. *Export recordings* shares the sample JSON so a bigger baseline can be committed; *Clear recordings* goes back to the bundled baseline.

Why no external ISL dataset is used, and what the baseline scores: [`docs/decisions/DESIGN_NOTE_sign_data.md`](docs/decisions/DESIGN_NOTE_sign_data.md).

## Sarvam products used, and where

| Product | Model | Used for | Where in the code |
| --- | --- | --- | --- |
| **Bulbul** (text to speech) | `bulbul:v4-flash` | Every Quick Card, in 11 packs, pre-generated once and bundled (220 clips); also speaks the confirmed word-chip sentence in the selected language | `scripts/generate_card_audio.py`, `tts/PhraseSpeaker.kt`, `speech/WordSentenceClient.kt` |
| **Saaras** (speech to text) | `saaras:v4` | The staff member's speech → transcript captions | `speech/StaffSpeechClient.kt` → proxy `/v1/stt` |
| **Sarvam 105B** (chat) | `sarvam-105b-conversations` | Word chips → one English sentence; simplifying the staff reply | `speech/WordSentenceClient.kt`, `speech/StaffSpeechClient.kt` → proxy `/v1/chat` |
| **Mayura** (translate) | `mayura:v1` | The word-chip sentence → translated into the selected Indian language, with the same number guard (falls back to English if a number changes) | `speech/WordSentenceClient.kt`, `speech/ProxyClient.kt` → proxy `/v1/translate` |
| **Sarvam Prism** (decisions) | `sarvam-prism` | A second guard after the number guard: a staff rewrite or a word-chip sentence is shown only if Prism says, with p ≥ 0.9, that it kept the meaning and added nothing. If the check cannot run, the generated text is not used | `speech/StaffSpeechClient.kt`, `speech/WordSentenceClient.kt` → proxy `/v1/check` |
| **Document AI** (Sarvam Vision) | `sarvam-vision-v1` | Read a slip: photo → text | `speech/SlipReader.kt`, `ui/SlipReaderPanel.kt` → proxy `/v1/doc/parse`, `/v1/doc/result` |
| **Token Factory** (open weights) | `gemma4` | Fallback for word chips and staff rewrites when 105B is overloaded or down, chosen by the proxy only | proxy `src/handler.js` (`handleChat`) |

Sarvam is the whole language layer, not a single call: audio, transcription, sentence generation **and translation** all come from it. The API key lives only in the Cloudflare Worker (`wrangler secret`), with rate limits, size limits and a daily cap in [`proxy/src/limits.js`](proxy/src/limits.js).

## Screenshots

| Bridge (Tamil) | Quick Cards (Hindi) |
| --- | --- |
| ![Bridge in Tamil](docs/screenshots/bridge-tamil.jpg) | ![Quick Cards in Hindi](docs/screenshots/cards-hindi.jpg) |

| Word chips (Kannada) | Sign recorder (Tamil) |
| --- | --- |
| ![Word chips in Kannada](docs/screenshots/words-kannada.jpg) | ![Sign sample recorder](docs/screenshots/sign-recorder.jpg) |

All four are from a physical **Samsung S20 FE (SM-G781B, Android 13)**, not a mockup.

## Limits — read these before trusting it

1. **Nine of the 11 packs are unreviewed.** Hindi, Kannada, Telugu, Malayalam, Bengali, Marathi, Gujarati, Punjabi and Odia were machine-drafted for the hackathon (Sarvam Translate) and have never been read by a native speaker; the app labels unreviewed packs on screen. English and Tamil wording have been reviewed (Tamil by a native speaker, 28 Dec 2026).
2. **Signs are an unvalidated prototype.** Eight static shapes, nearest-neighbour on raw landmarks. Only **5 of the 8** signs ship samples (52 total; leave-one-out 52/52 on those five — a separability check, not a claim for other signers); the other three say "train needed" until recorded. **`where-atm` and `have-pain-here` overlap in feature space** (closest pair MSE 0.0045, below the 0.02 gate) because both are an open hand near the head and wrist-normalisation removes position — see the sign-data note. Signs that differ by *movement* will collapse into another class. No ISL signer has checked them. No external ISL dataset is used — the landmark-format candidate on Hugging Face is empty (only `.gitattributes`), and the image datasets are alphabet labels.
3. **The number guard checks numbers, not meaning, so Prism now checks meaning.** The number guard refuses a rewrite that changes a figure ("500 mg"); in testing the model still added a clause that was only implied. Since 28 Dec a Sarvam Prism yes/no check must also pass (p ≥ 0.9) before a rewrite is shown. Prism is a model too, so the original transcript is still always shown. Live-tested through the deployed proxy (28 Dec): `/v1/translate` with `auto` source, `/v1/check` both kinds, and a real `/v1/doc/parse` → `/v1/doc/result` slip read all returned 200; the slip reader (pick photo → parsed text) and a Prism-gated word-chip sentence were exercised in the app on an Android 15 emulator. **Prism is not fully deterministic**: in 4 live checks of "pain, medicine" one valid sentence scored 0.81 (< 0.9) and was correctly dropped by the fail-closed gate — expect an occasional "try again". The `gemma4` fallback path is still mock-tested only (105B was healthy).
4. **Slip reading is machine OCR.** Handwritten prescriptions will often misread. A translation that changes any number is dropped, and the screen tells the user to confirm every dose and amount with staff. The 12 strings added for these features are machine-drafted in every pack, Tamil included, and need native review.
5. **The proxy caps are approximate.** They are KV counters, eventually consistent under concurrency.
6. **No iOS, no web, no continuous ISL grammar**, and no medical or legal advice.

## Existing before the hackathon

Inherited unchanged from the baseline tag — **not** written during the hackathon.

Milestone **M1 — Android app and Quick Cards foundation** is implemented in the upstream tree:

| Piece | Where |
| --- | --- |
| 20-phrase bilingual catalog (hospital 8, bank 5, emergency 4, general 3) | `app/src/main/res/raw/phrases.json` |
| App shell, tab + language toggle (தமிழ் / ஆங்கிலம் / Both) | `app/src/main/java/org/yazhi/saigai/ui/SaigaiApp.kt` |
| Quick Cards with category chips and tap-to-speak | `ui/QuickCardsScreen.kt` |
| Live Bridge screen: camera permission flow, high-contrast captions, replay | `ui/LiveBridgeScreen.kt` |
| Live CameraX preview + front/rear flip | `ui/CameraPreview.kt` |
| On-device MediaPipe hand landmarks (21 points/hand) + skeleton + real confidence | `cam/HandTracker.kt`, `ui/HandSkeleton.kt` |
| Offline Tamil/English TTS with "Both" sequencing and Tamil-voice-missing notice | `tts/PhraseSpeaker.kt` |
| UI strings in English and Tamil | `res/values/strings.xml`, `res/values-ta/strings.xml` |
| Static checks (catalog, string parity, no-INTERNET, manifest) | `scripts/check_m1.py` |

Verified on an Android 15 x86_64 emulator: launch, Quick Cards, Tamil rendering, tap-to-speak with Tamil→English sequencing, camera permission grant/deny, live preview, camera flip, hand-tracker init. See [`CONTEXT.md`](CONTEXT.md) for exactly what was and was not proven.

Not built yet: **ISL phrase classification** (needs the uncollected M0 dataset — the app says so rather than guessing), speech-to-text (M3), pilot build (M4/M5).

## Verify

```bash
python scripts/fetch_hand_model.py   # one-off: 7.8 MB MediaPipe model into assets/
python scripts/check_m1.py           # static checks; no Android SDK needed
./build-debug.sh                     # or build-debug.bat on Windows; pins JDK 17
./gradlew :app:testDebugUnitTest     # 50 JVM unit tests
python scripts/eval_signs.py         # leave-one-out accuracy + gate margins for the sign baseline
./gradlew :app:lintDebug             # Android lint: 0 errors expected
```

Wraps in per-ABI APKs (MediaPipe bundles OpenCV, so there is no universal APK):

| APK | Use for |
| --- | --- |
| `app/build/outputs/apk/debug/app-arm64-v8a-debug.apk` | **physical phone — this is the demo build** (~53 MB) |
| `app/build/outputs/apk/debug/app-x86_64-debug.apk` | x86_64 emulator (~86 MB) |

Last verified build: JDK 17.0.21.1, Android SDK 35 (build-tools 35.0.0), Gradle 8.11.1 via the committed wrapper. APK permissions after merge (measured with aapt2 on the `arm64-v8a` debug APK, 28 Dec 2026): `CAMERA`, `RECORD_AUDIO`, `INTERNET` and the generated `DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION` — `ACCESS_NETWORK_STATE` and `AD_ID` are stripped/absent, asserted by `scripts/check_m1.py`.

> Corrected during the hackathon: this paragraph previously claimed "2 dependency-pin warnings
> and one plural-candidate" and "`CAMERA` only". A measured `lintDebug` run on 26 Dec 2026
> reports seven dependency pins and no plural issue; the permission list above reflects the
> v1.1 design note (`INTERNET` and `RECORD_AUDIO` are expected). The APK sizes above were also
> measured, not estimated: 47.3 MB (arm64-v8a) and 81.9 MB (x86_64).

Device verification steps (Tamil glyphs, TTS voices, latency) are in [`docs/guides/BUILD_AND_RUN.md`](docs/guides/BUILD_AND_RUN.md#device-checks). They have **not** been run yet.

## Built during the hackathon

Work added after the baseline tag. Each entry is committed only once it builds and passes
`scripts/check_m1.py`, tests and lint on a real toolchain.

| Change | State |
| --- | --- |
| **M1 — serverless proxy** (`proxy/`, Cloudflare Worker): holds the Sarvam key, `/v1/tts`, `/v1/stt`, `/v1/chat`, rate limit + size limits + daily cap. 17 mocked tests pass; **deployed and verified live** at <https://saigai-proxy.saigai-hack.workers.dev> — see [`proxy/README.md`](proxy/README.md) | done |
| **M2 — bundled Bulbul voices** | 20 cards × 2 languages synthesized once with `bulbul:v4-flash` (`nila_ta_customer`, `ishita_en_customer`) and shipped as `assets/audio/*.mp3`; now **220 clips across 11 packs** (5 MB, stored uncompressed); `PhraseSpeaker` prefers bundled clips and keeps device TTS only as a fallback; `INTERNET` added to the manifest and `check_m1.py` inverted to assert it; see [`docs/decisions/DESIGN_NOTE_v1.1.md`](docs/decisions/DESIGN_NOTE_v1.1.md) | done, **verified on device** |
| **M3 — staff speech** | hold-to-speak (hard 30 s cap) → `saaras:v4` transcript → `sarvam-105b-conversations` rewrite; original always shown; rewrite discarded if any number changed (`ReplySimplifier.preservesNumbers`); mic recording indicator; `RECORD_AUDIO` declared and asserted by `check_m1.py` | built; proxy path verified live, **UI not yet exercised with real speech** |
| **M6 — sign recognition (prototype)** | 8 static signs on the existing MediaPipe landmarks: `SignFeatures` normalises to wrist-relative/scale-invariant vectors, `SignClassifier` is nearest-neighbour (k=3) with a 0.02 MSE "unknown" gate, `SignRecognizer` requires 10 stable frames and a 2.5 s cooldown. An inline recorder panel under the live preview captures samples on-device (stored locally, never uploaded) and exports them as JSON; a 52-sample baseline for 5 of the 8 signs ships in `assets/signs.json`. Sign ids are phrase ids, so a recognised sign reuses the existing caption + bundled audio, spoken in the currently selected language. | built; 5/8 signs baselined, LOO 52/52 (ATM/PAIN overlap below the gate — see sign-data note), recorder + export verified on device; sign speaks in the selected language (user-verified on device across packs); 3 signs still need samples |
| **M5 — language packs** | packs are data: `res/raw/packs.json` (id, BCP-47 code, native label, Bulbul speaker, `reviewed` flag) + per-language wording in `phrases.json`/`words.json` + screen text in `values-*`. Eleven packs ship — **10 Indian languages** (Tamil, Hindi, Kannada, Telugu, Malayalam, Bengali, Marathi, Gujarati, Punjabi, Odia) plus English first. Adding a language is now data + audio, not code. **The nine non-English/Tamil packs are unreviewed by native speakers** and the app says so on screen; English and Tamil wording are reviewed. | done, **verified on device** |
| **M4 — words to sentence** | 12 neutral word chips (`res/raw/words.json`) → `sarvam-105b-conversations` returns one short sentence → **user must press "Speak it"** before `bulbul:v4-flash` is called; generated MP3 played from memory via `ByteArrayMediaDataSource` (no temp file) | built, **verified on device (SM-G781B)** |
| **UI polish (hackathon)** | three tabs (Bridge / Cards / Words), app mark in the header, native-label language chips, hand-tracking + confidence + speech status merged from three bordered cards into one strip, softer 1dp borders, tighter cards. Screen text follows the selected pack, not the system locale. | done, **verified on device** |
| **Aram guards + slip reader (28 Dec)** | Sarvam Prism meaning check on staff rewrites and word chips (fail closed); Token Factory `gemma4` fallback in the proxy; Read a slip with Sarvam Vision + Mayura + number guard. 18 new proxy tests (38 total), `SlipTextTest` added, `check_m1.py` passes (46 JVM tests), lint 0 errors. | built; **proxy redeployed (version 71e26305); live Prism + Document AI + auto-translate verified; slip reader (Tamil translation, numbers preserved) + Prism-gated word chips verified on the S20 FE and emulator** |
| Toolchain portability: `build-debug.sh` / `.bat` no longer hardcode one machine's JDK path; both honour `SAIGAI_JDK` | done |
| README split into inherited vs hackathon work; measured lint/APK figures replacing estimates | done |

*(This table grows as milestones land. Nothing is listed here that has not been built and run.)*

## Build

Requires **JDK 17** and **Android SDK platform 35** (build-tools 35.0.0). The committed Gradle
wrapper supplies Gradle 8.11.1 itself.

```bash
export JAVA_HOME=/path/to/jdk-17
export ANDROID_HOME=/path/to/android-sdk
./gradlew :app:assembleDebug
```

Gradle 8.11.1 + AGP 8.7.3 will not run on JDK 21 or later; if your default `java` is newer, set
`JAVA_HOME` to a JDK 17 as above or export `SAIGAI_JDK` and use `build-debug.sh` / `build-debug.bat`,
which pin JDK 17 for the build only. See [`docs/guides/BUILD_AND_RUN.md`](docs/guides/BUILD_AND_RUN.md).

`local.properties` (holding `sdk.dir`) is git-ignored; never commit it.

## Privacy and review status

- **Camera frames and hand landmarks never leave the device.** They are not inputs to any network call.
- **Staff audio and text do.** They go app → Saigai proxy → Sarvam (`saaras:v4`, then `sarvam-105b`). Neither the app nor the Worker stores a recording. This is stated in-app and in [`DESIGN_NOTE_v1.1.md`](docs/decisions/DESIGN_NOTE_v1.1.md).
- No analytics SDK, no advertising ID. `scripts/check_m1.py` fails if `AD_ID` or `ACCESS_NETWORK_STATE` appears, and fails if any of the 220 bundled clips is missing.
- ISL gesture definitions are **pending** sign-off by qualified ISL contributors (M0); Tamil wording was reviewed by a native speaker on 28 Dec 2026. Until ISL review lands, treat the signs as unvalidated output.
- Saigai is **not** a certified interpreter and **not** a medical or legal tool.

## Repo layout

```text
app/src/main/          Android app (Kotlin, Jetpack Compose, Material 3)
proxy/                 Cloudflare Worker that holds the Sarvam key (see proxy/README.md)
scripts/check_m1.py    Static M1 checks
docs/decisions/        Frozen contracts (design doc v1.0)
docs/guides/           How-to docs (build, device checks)
.github/ISSUE_DRAFTS/  Milestone issues M0–M5, ready to post
```
