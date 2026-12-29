# Saigai — current state

Status: current
Owner: Project Lead (Saigai)
Verified: 2026-11-26 · M1 commit · `assembleDebug` and `lintDebug` succeed with JDK 17 / SDK 35 / Gradle 8.11.1 · not yet verified on a device
Scope: What is implemented, what is not, and what blocks each milestone. The contract is [`docs/decisions/DESIGN_DOC_B1.md`](docs/decisions/DESIGN_DOC_B1.md).

## Hackathon fork — device verification

Run on the physical **SM-G781B (S20 FE, Android 13)** on 2026-12-27, not an emulator:

- 0 crashes and 0 ANRs across tab switching, five-language switching, card taps and a
  microphone turn. (An API 35 emulator ANR-ed repeatedly under software rendering; that
  was environmental, confirmed by this run.)
- Bundled card audio plays in Hindi via `MediaPlayer` (`dumpsys audio`, our uid) — the
  per-pack audio is real, not just present in the APK.
- Airplane mode: cards still speak; "Hold to Speak" fails with the localised
  "could not reach the speech service" message instead of hanging.
- Tamil, Hindi and Kannada render across tabs, cards, word chips and buttons.

Re-checked on the same device on 2026-12-28 (fresh uninstall/reinstall of the debug
build on `06b878e` + the sign baseline; all five Indian languages shipped):

- **Live site published:** <https://moonknight1025.github.io/saigai-sarvam/> (GitHub Pages from `docs/`, HTTP 200, screenshots served). Linked from README.
- **Release published:** [Saigai 0.2.0 — hackathon build](https://github.com/moonknight1025/saigai-sarvam/releases/tag/v0.2.0-hackathon)
  with `saigai-0.2.0-hackathon-arm64-debug.apk` (56.5 MB, versionCode 2,
  SHA-256 `04c48e2d…499bb34b4d`); release page HTTP 200 and asset download
  verified unauthenticated. README links it under "Try it". Still to do by the
  team: the 2-minute demo video. Native review of hi/kn/te/ml remains open.
- Stale tracker line replaced: `hand_classifier_pending` ("needs the trained
  model (M2)") became `hand_sign_prototype` ("Sign recognition runs
  on-device; it is a prototype and not ISL-validated.") in all six locales;
  device-checked. Launcher icon now matches the in-app mark.

- Bundled sign baseline loads on a clean install: Recorder shows 11 samples for
  PAIN (12/11/10 across `have-fever`/`have-pain-here`/`thank-you`) with no
  `files/signs.json` present, and the sign row reports `Sign: —` rather than
  "train needed".
- Recorder panel is localised in Tamil; **Export recordings** opens the Android
  share chooser. First attempt crashed with
  `Calling startActivity() from outside of an Activity context` — the localised
  context is not an Activity; fixed with `FLAG_ACTIVITY_NEW_TASK`, re-tested on
  device (chooser opens, 0 crashes after the fix).
- The recorder used to be a modal `AlertDialog` that dimmed and covered the camera
  preview, so the user could not see the hand while positioning a sign. It is now
  an inline panel under the preview (`ui/SignRecorderPanel.kt`); while it is open
  the tracking strip, caption and staff-speech cards are hidden so the preview and
  the whole panel (chips, Capture, Clear, Export) fit on one screen, and the
  classifier is muted so a held hand cannot fire a guessed label mid-recording.
  Verified on the S20 FE: live preview stays visible with Capture enabled.
- Dedupe: pushing the same samples into app storage alongside the baselined
  copy keeps the count at 11 (no double counting).
- Launcher icon updated to match the in-app mark: white open hand on flat
  `#0B3D91`, amber waves removed, adaptive foreground/background, monochrome and
  the API 24-25 `mipmap-anydpi` fallbacks all rewritten. Verified on the S20 FE
  App info screen (new icon shown); README icon re-rendered from the new shapes.
- **0.5.0 — slip summary, staff language fix, CI (28 Dec):** Read a slip now adds a
  bullet **Summary**: 105B summarises the Document AI text into 2–5 English bullets
  (numbers kept; strict guard: summary numeric tokens must equal the slip's),
  then Mayura translates bullet-by-bullet into the pack language (newline-safe;
  joined translated bullets must also keep every number). New string
  `slip_summary` in all 11 locales. Staff speech rewrite prompt now uses
  `ReplySimplifier.languageName` for all 11 pack languages instead of only
  Tamil/English. Added `.github/workflows/ci.yml` (proxy tests, check_m1,
  eval_signs, Gradle tests + lint). Gates: 50 JVM tests, check_m1 OK, lint 0
  errors/8 pin warnings. Live proxy check of the summary flow: 105B returned 4
  bullets with all numbers (500, 28-12-2026) and per-bullet Mayura → Tamil kept
  every number. **2026-12-29 device check on the S20 FE (v0.5.0):** installed build launched,
  Quick Cards rendered and played bundled MediaPlayer audio in English and
  Hindi (AudioTrack EOS logged), word chips `pain` + `medicine` hit the
  fail-closed Prism notice once ("The sentence added something you did not
  choose…") then succeeded on retry with "Nothing is spoken until you confirm"
  and "Speak it" creating/playing the dynamic Bulbul clip; 0 crashes in
  `logcat -b crash`. The new **Read a slip Summary bullets UI was not exercised
  in this pass** (still pending). Version 0.5.0-hackathon / versionCode 6;
  release v0.5.0 published (SHA-256 `a9c89333…c7d54c`).
- **0.4.0 — Prism, Vision, slip reader (applied from Valav/Claude patch, 28 Dec):**
  5 commits applied cleanly (`git am`): proxy `/v1/check` (Sarvam Prism, fixed
  questions, pass ≥ 0.9, fail closed), `/v1/chat` Token Factory `gemma4` fallback
  on 429/5xx/unreachable, `/v1/doc/parse` + `/v1/doc/result` (Sarvam Vision
  `sarvam-vision-v1`), `/v1/translate` accepts `auto` source and optional OCR
  language hint; app adds SlipReader/SlipReaderPanel + Prism gates on staff
  rewrite and word chips, 12 new strings × 11 locales, SlipTextTest. Proxy
  redeployed (version 71e26305). Gates: proxy 38 tests, `check_m1.py` OK, 46 JVM
  tests, lint 0 errors / 8 pin warnings. **Live-checked via deployed proxy:**
  translate `auto` → Tamil 200; `/v1/check` rewrite + chips 200 (p 0.968 / 0.942);
  `/v1/doc/parse` → `/v1/doc/result` completed on a test prescription image with
  text in order. **Emulator (Android 15 x86_64):** Read a slip panel picked a
  pushed photo → parsed text + "Machine-read…" note shown; word chips with Prism
  produced "I need medicine for the pain." on retry. **Prism is nondeterministic:**
  one of four live checks of "pain, medicine" scored 0.81 and was correctly
  dropped (fail-closed); the retry passed — the now-and-then "try again" is real
  behaviour, not a crashed path. Token Factory fallback still mock-only (105B was
  healthy). **Physically verified on the S20 FE after unlock:** installed 0.4.0
  over 0.3.1; Tamil **Read a slip** picked a pushed prescription photo → Sarvam
  Vision parsed it → Mayura translated to Tamil with `28-12-2026` and `500`
  preserved (number guard passed), original English shown, check-staff note
  shown; Tamil word chips with the Prism gate produced "வலிக்கு மருந்து தேவை."
  and "பேசு" started MediaPlayer and completed; 0 app crashes. Version bumped to
  0.4.0-hackathon (versionCode 5); release v0.4.0-hackathon published (SHA-256
  `bdd09fec…2212d6`); README + live page updated.
- **0.3.1 physically verified on the S20 FE** (2026-12-28): installed over 0.2.0,
  launched in English; all five new chips (বাংলা, मराठी, ગુજરાતી, ਪੰਜਾਬੀ, ଓଡ଼ିଆ)
  render their scripts, UI strings and unreviewed banner; Odia word chips composed
  "ଯନ୍ତ୍ରଣା ପାଇଁ ମୋତେ ଔଷଧ ଆବଶ୍ୟକ।" via 105B + Mayura, "କହିଦିଅନ୍ତୁ।" started
  MediaPlayer and completed; camera flip works; 0 app crashes. Two translation
  bugs found on the phone were fixed in 0.3.1: `hand_model_missing` had the
  asset filename translated in all five new locales (now guarded by
  `check_m1.py`), and Odia `tts_ready` contained a stray English "output".
  Release [v0.3.1-hackathon](https://github.com/moonknight1025/saigai-sarvam/releases/tag/v0.3.1-hackathon)
  (versionCode 4, SHA-256 `727a04c8…f6da2d4d3`, 60 MB) is the current one;
  v0.3.0 marked pre-release. README + live page point at 0.3.1.
- **Release 0.3.0 published:** [v0.3.0-hackathon](https://github.com/moonknight1025/saigai-sarvam/releases/tag/v0.3.0-hackathon)
  (`saigai-0.3.0-hackathon-arm64-debug.apk`, 60 MB, versionCode 3, SHA-256
  `6e7e377b…d8da20380`). Verified on an Android 15 x86_64 emulator: launch, English
  default, Bengali UI + unreviewed banner, word chips composed + Mayura-translated
  ("ব্যথার জন্য ওষুধ প্রয়োজন।"), confirm→TTS path completes, 0 app crashes.
  Physical S20 FE re-check of 0.3.0 still pending (phone was recording demos).
- **2026-12-28 (later) — 11 packs + Mayura.** Added 5 Indian languages
  (Bengali `bn`, Marathi `mr`, Gujarati `gu`, Punjabi `pa`, Odia `od`) → 11 packs
  = 10 Indian languages + English; 220 bundled Bulbul clips (100 generated through
  the proxy, 0 failures); strings/phrases/words translated with Sarvam Translate
  (machine-drafted, `reviewed=false`). Proxy redeployed (version 7e65b5bc):
  allowlist widened to 11 codes and new `/v1/translate` endpoint (`mayura:v1`,
  1,000-char cap, 20 proxy tests pass; live 200 checked for translate + bn TTS).
  App: word chips now compose in English with 105B → translate with Mayura to the
  selected pack language → number guard (`ReplySimplifier.translatedOrOriginal`,
  falls back to English if a digit changes) → Bulbul speaks with the pack speaker.
  Version bumped to 0.3.0-hackathon (versionCode 3). `check_m1.py`, 41 JVM tests
  pass; **not yet device-verified** (phone was recording the demo) and no 0.3.0
  release published yet.
- Language chips now list **English first**, then தமிழ், हिन्दी, ಕನ್ನಡ, తెలుగు, മലയാളം,
  and English is the default pack on first launch (`packs.json` order; device-checked
  on the S20 FE, `LanguagePackTest` updated).
- APK permissions (aapt2, `arm64-v8a` debug): `CAMERA`, `RECORD_AUDIO`,
  `INTERNET`, `DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION` only.
- `python scripts/eval_signs.py`: leave-one-out 33/33 for the 3 baselined signs;
  nearest other-sign MSE 0.0393 vs gate 0.02; dataset decision recorded in
  [`docs/decisions/DESIGN_NOTE_sign_data.md`](docs/decisions/DESIGN_NOTE_sign_data.md).
- Later on 2026-12-28 the user recorded 19 more samples on the S20 FE
  (`where-atm` 10, `help-urgently` 9), merged into `assets/signs.json` →
  **52 samples / 5 of 8 signs**. Fresh install checked on device: Recorder shows
  PAIN 11, ATM 10, HELP 9, Tamil strings, camera preview visible above the panel,
  0 crashes. Eval: leave-one-out 52/52, but `where-atm` and `have-pain-here`
  overlap (closest pair MSE 0.0045 < 0.02 gate; 57 cross-class pairs under the
  gate), and HELP sample 43 is 0.016 from a PAIN sample — the gate no longer
  guarantees "unknown" around those signs. Kept and documented; still unfixed
  feature-level issue: wrist-relative features drop hand position. Remaining
  unsampled signs: `need-medicine`, `need-doctor`, `withdraw-money`.

- **Sign-recognition language fix verified on device by the user**: after
  switching the output language, a recognised sign (baseline PAIN/FEVER/
  THANK_YOU) speaks in the selected language — reported working across all
  language packs on 2026-12-28, with the app still alive and no new
  crash/ANR in `logcat -b crash` / `am_crash`.

- **2026-12-29 — final submission prep:** repo is public on `main` with release
  `v0.5.0-hackathon` (arm64 APK) and live page
  <https://moonknight1025.github.io/saigai-sarvam/>; README documents every Sarvam
  product/model and the build/run steps; `docs/demo/DEMO_SCRIPT.md`
  updated to cover the 0.5.0 slip reader and fix the sign baseline count (5 of 8).
  No API keys in repo or history (`.env`/`.dev.vars` ignored; key lives in the
  Worker secret). Remaining: record the ~2-minute demo video and paste every
  member's name/email into the Tally form before Dec 29, 11:59 PM IST.

- **2026-12-29 — 0.5.1-hackathon (versionCode 7):** Read a slip summary now targets the
  prescribed medicines and their dosage (medicine, strength, how many, how often,
  when, how many days) for prescriptions, and key amounts/dates/lines for other slips.
  Prompt forbids describing appearance (handwriting, ink, paper, layout, image
  quality); `SlipText.isAppearanceBullet` also drops such bullets before the strict
  number guard. 3 new unit tests (53 total). README + live page point at the new APK
  (SHA-256 `f6f53c04…2192fa49`). Slip summary UI still not exercised on device.

Still not device-confirmed: live recognition of the two new signs (`where-atm`,
`help-urgently`) with a hand in front of the camera — only the recorder counts
were checked on device — and any native-speaker review of hi/kn/te/ml. `M7`:
the README, demo script and the public release link
([v0.2.0-hackathon](https://github.com/moonknight1025/saigai-sarvam/releases/tag/v0.2.0-hackathon))
are done; the 2-minute demo video is still to record.

> **Milestone numbering, hackathon fork.** This file describes the *inherited*
> plan (M0–M5: M2 = sign recognition, M3 = STT). The hackathon effort in
> [`README.md`](README.md#built-during-the-hackathon) uses its own M1–M7 order
> (M1 = proxy, M2 = bundled voices, M3 = staff speech, M4 = words-to-sentence,
> M5 = language packs, M6 = signs, M7 = submission). Read the README table for
> what the hackathon actually built; keep the M0–M5 rows here for the inherited plan.

## Milestones

| Milestone | State | Evidence or gap |
| --- | --- | --- |
| M0 — Scope and dataset readiness | **partly done** | 20-phrase shortlist in `app/src/main/res/raw/phrases.json` (`review_status: pending-isl-review`). Tamil wording reviewed by a native speaker (2026-12-28); English reviewed. ISL sign-shape review still open. |
| M1 — Android app and Quick Cards foundation | **built, device-verification pending** | `python scripts/check_m1.py` passes; `./gradlew :app:assembleDebug` produced per-ABI APKs (arm64 51.8 MB, `org.yazhi.saigai` 0.1.0-m1) and `./gradlew :app:lintDebug` reports 0 errors, 7 dependency-pin warnings and 1 autoboxing notice. APK badging as of the hackathon build shows **CAMERA and INTERNET** (INTERNET added in v1.1 for the proxy only — see [`docs/decisions/DESIGN_NOTE_v1.1.md`](docs/decisions/DESIGN_NOTE_v1.1.md)), `ACCESS_NETWORK_STATE` stripped, camera feature not required. |
| M2 — On-device sign recognition | **input stage built, classifier blocked** | Live CameraX preview + camera flip run on an Android 15 x86_64 emulator. MediaPipe Hand Landmarker (bundled `hand_landmarker.task`, CPU delegate) initialises and analyses frames. **No phrase classifier exists**: it requires the M0 dataset, which has not been collected or ISL-reviewed, so no gesture is mapped to a phrase. See "M2 partial" below. |
| M3 — Speech-to-text | **open** | Mic button is a disabled placeholder; no STT engine, no `RECORD_AUDIO` permission. |
| M4 — MVP verification | **open** | No benchmark device, no test report, no rollback switch beyond the manual Quick Cards tab. |
| M5 — Controlled field pilot | **open** | Not scheduled; depends on M4 gate. |

## What the emulator run proved (Android 15, x86_64)

Installed and exercised on an emulator, screenshots captured at `/tmp`-equivalent local paths:

- App launches, no crash, no ANR.
- Quick Cards render all 20 phrases; Tamil glyphs correct including two-part `கொ`.
- Tap card → caption surface → TTS. logcat shows `ta-IN` synthesis dispatched, then `en-IN`, proving the "Both" sequencing chains through `UtteranceProgressListener`.
- Camera permission: rationale → system dialog → grant → live preview ("Camera running"); revoke → rationale + "Camera off", Quick Cards still works.
- Camera flip rebinds the lens without crashing.
- Hand tracking initialises (`No hand in frame.`) with no JNI/link error.

Not proven: hand **detection** accuracy or the skeleton drawing (no hand can be placed in front of an emulated camera here), real-device performance, audio intelligibility.

## M2 partial — what exists and what does not

Built: `ui/CameraPreview.kt` (CameraX preview + `ImageAnalysis`), `cam/HandTracker.kt` (MediaPipe Hand Landmarker, 21 landmarks per hand, LIVE_STREAM, CPU), `ui/HandSkeleton.kt` (skeleton renderer), real confidence readout from the presence score.

Missing, and deliberately not faked: the 30-frame sliding buffer, the quantised TFLite LSTM/1D-CNN classifier, the >0.80 phrase threshold and the 1.2 s debounce. Those need the M0 dataset. The screen says so instead of guessing a phrase.

Two build facts found the hard way and now guarded:

- MediaPipe's transitive Firebase `datatransport` **silently merged `INTERNET` and `ACCESS_NETWORK_STATE`** into the APK. Both are now stripped with `tools:node="remove"`, and `scripts/check_m1.py` fails if a merged manifest ever regains them.
- MediaPipe ships OpenCV + JNI libraries for four ABIs (~160 MB). `splits.abi` limits builds to `arm64-v8a` (52.7 MB) and `x86_64` (85.7 MB). There is no longer a single universal `app-debug.apk`.

## Known limitations of the M1 tree

1. **Not run on a physical device.** Emulator only: no latency measurement, no audio intelligibility check, no thermal behaviour. The device checklist in `docs/guides/BUILD_AND_RUN.md#device-checks` is unexecuted.
2. **Two dependency-pin warnings stand.** lint prefers newer `androidx.core` / `androidx.activity` releases than the versions this build was verified against; bumping them is a deliberate, separate change.
3. **Tamil rendering unverified on device.** System Noto Sans Tamil is assumed; the five glyph geometries in the `tamil-localization` skill have not been eyeballed on hardware.
4. **Tamil TTS availability varies by device, and the first Tamil utterance may need a download.** The screen reports a missing Tamil voice and falls back to English audio. On the test emulator the Google TTS engine fetched `ta-in-x-multi-r45.zvoice` over the network on first use (the TTS app has INTERNET; Saigai does not). Install the Tamil voice pack before the demo, then test in airplane mode.
5. **Two-way speech is unimplemented.** The mic button is disabled. Using Android's `SpeechRecognizer` was rejected because it delegates to a separate service that may transmit audio, which would falsify the offline claim; the frozen doc requires bundled Vosk/Whisper instead.
5. **Phrase wording is provisional.** Not reviewed by an ISL contributor or native Tamil reviewer (M0).

## Next move

Run M0 phrase review in parallel with a device build of M1: install the debug APK on the baseline 4GB device, then walk the checks in [`docs/guides/BUILD_AND_RUN.md`](docs/guides/BUILD_AND_RUN.md#device-checks) and record results here.
