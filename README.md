# Saigai (சைகை)

An offline, on-device Android bridge that turns isolated Indian Sign Language (ISL) gestures into spoken Tamil and English, and turns the hearing person's speech back into large Tamil/English captions. Built for hospital and bank counters in Tamil Nadu towns where interpreters are absent and indoor mobile data is unreliable.

- **Scope:** v1.0 MVP, 20 high-priority hospital/bank/emergency/general phrases, Android only.
- **Non-goals:** continuous ISL grammar, iOS/desktop/web, medical or legal advice.
- **Offline where it matters:** Quick Cards, the camera and hand tracking all work in airplane mode, because every card ships with pre-synthesized audio. The hearing person's speech goes to Sarvam through **our own proxy** — the app holds no API key. The boundary is written down in [`docs/decisions/DESIGN_NOTE_v1.1.md`](docs/decisions/DESIGN_NOTE_v1.1.md), which supersedes the v1.0 "100% on-device" clause.

The contract everything else follows is the frozen design doc: [`docs/decisions/DESIGN_DOC_B1.md`](docs/decisions/DESIGN_DOC_B1.md). Live status is [`CONTEXT.md`](CONTEXT.md); the doc index is [`docs/README.md`](docs/README.md).

## Status of this repository

> **Forked for the Sarvam AI Year-End Hackathon 2026** (track: Open Initiative).
> This repo starts from [`PREETHI2107/Saigai`](https://github.com/PREETHI2107/Saigai) at tag
> [`pre-hackathon-baseline`](../../releases/tag/pre-hackathon-baseline). Everything below the
> next heading was inherited; everything after it is hackathon work.

The two sections are kept apart deliberately so a reviewer can tell what already existed
from what was built between 26 and 29 December 2026.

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
./gradlew :app:testDebugUnitTest     # 11 JVM unit tests
./gradlew :app:lintDebug             # Android lint: 0 errors expected
```

Wraps in per-ABI APKs (MediaPipe bundles OpenCV, so there is no universal APK):

| APK | Use for |
| --- | --- |
| `app/build/outputs/apk/debug/app-arm64-v8a-debug.apk` | **physical phone — this is the demo build** (~53 MB) |
| `app/build/outputs/apk/debug/app-x86_64-debug.apk` | x86_64 emulator (~86 MB) |

Last verified build: JDK 17.0.21.1, Android SDK 35 (build-tools 35.0.0), Gradle 8.11.1 via the committed wrapper. `lintDebug` reports 0 errors and 8 warnings/infos: seven `GradleDependency` (dependency-version pins) and one `AutoboxingStateCreation`. APK permissions after merge: `CAMERA` only — `INTERNET` is stripped with `tools:node="remove"` because MediaPipe's Firebase transport adds it.

> Corrected during the hackathon: this paragraph previously claimed "2 dependency-pin warnings
> and one plural-candidate". A measured `lintDebug` run on 26 Dec 2026 reports seven dependency
> pins and no plural issue. The APK sizes above were also measured, not estimated: 47.3 MB
> (arm64-v8a) and 81.9 MB (x86_64).

Device verification steps (Tamil glyphs, TTS voices, latency) are in [`docs/guides/BUILD_AND_RUN.md`](docs/guides/BUILD_AND_RUN.md#device-checks). They have **not** been run yet.

## Built during the hackathon

Work added after the baseline tag. Each entry is committed only once it builds and passes
`scripts/check_m1.py`, tests and lint on a real toolchain.

| Change | State |
| --- | --- |
| **M1 — serverless proxy** (`proxy/`, Cloudflare Worker): holds the Sarvam key, `/v1/tts`, `/v1/stt`, `/v1/chat`, rate limit + size limits + daily cap. 17 mocked tests pass; **deployed and verified live** at <https://saigai-proxy.saigai-hack.workers.dev> — see [`proxy/README.md`](proxy/README.md) | done |
| **M2 — bundled Bulbul voices** | 20 cards × 2 languages synthesized once with `bulbul:v4-flash` (`nila_ta_customer`, `ishita_en_customer`) and shipped as `assets/audio/*.mp3`; now **100 clips across 5 packs** (2.3 MB, stored uncompressed); `PhraseSpeaker` prefers bundled clips and keeps device TTS only as a fallback; `INTERNET` added to the manifest and `check_m1.py` inverted to assert it; see [`docs/decisions/DESIGN_NOTE_v1.1.md`](docs/decisions/DESIGN_NOTE_v1.1.md) | done, **verified on device** |
| **M3 — staff speech** | hold-to-speak (hard 30 s cap) → `saaras:v4` transcript → `sarvam-105b-conversations` rewrite; original always shown; rewrite discarded if any number changed (`ReplySimplifier.preservesNumbers`); mic recording indicator; `RECORD_AUDIO` declared and asserted by `check_m1.py` | built; proxy path verified live, **UI not yet exercised with real speech** |
| **M6 — sign recognition (prototype)** | 8 static signs on the existing MediaPipe landmarks: `SignFeatures` normalises to wrist-relative/scale-invariant vectors, `SignClassifier` is nearest-neighbour (k=3) with a 0.02 MSE "unknown" gate, `SignRecognizer` requires 10 stable frames and a 2.5 s cooldown. A recorder dialog captures samples on-device (stored locally, never uploaded). Sign ids are phrase ids, so a recognised sign reuses the existing caption + bundled audio. | built; **needs samples + accuracy measurement** |
| **M5 — language packs** | packs are data: `res/raw/packs.json` (id, BCP-47 code, native label, Bulbul speaker, `reviewed` flag) + per-language wording in `phrases.json`/`words.json` + screen text in `values-ta|hi|kn|te`. Five packs ship: Tamil, English, Hindi, Kannada, Telugu. Adding a language is now data + audio, not code. **Hi/Kn/Te are unreviewed by native speakers** and the app says so on screen. | done, **verified on device** |
| **M4 — words to sentence** | 12 neutral word chips (`res/raw/words.json`) → `sarvam-105b-conversations` returns one short sentence → **user must press "Speak it"** before `bulbul:v4-flash` is called; generated MP3 played from memory via `ByteArrayMediaDataSource` (no temp file) | built, **verified on device (SM-G781B)** |
| **UI polish (hackathon)** | three tabs (Bridge / Cards / Words), app mark in the header, native-label language chips, hand-tracking + confidence + speech status merged from three bordered cards into one strip, softer 1dp borders, tighter cards. Screen text follows the selected pack, not the system locale. | done, **verified on device** |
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
- No analytics SDK, no advertising ID. `scripts/check_m1.py` fails if `AD_ID` or `ACCESS_NETWORK_STATE` appears, and fails if any of the 40 bundled clips is missing.
- Phrase wording and ISL gesture definitions are **pending** sign-off by qualified ISL contributors and a native Tamil reviewer (M0). Until then, treat the catalog as provisional translation, not validated output.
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
