# Build, install, and verify Saigai

Status: current
Owner: Project Lead (Saigai)
Verified: 2026-11-26 · M1 commit · `assembleDebug` + `lintDebug` executed on JDK 17.0.21.1, SDK 35, Gradle 8.11.1 (wrapper); device checks below remain unexecuted
Scope: How to produce a debug APK from this tree and what to check on the device. Milestone gates live in the design doc.

## Prerequisites

| Tool | Version used by the build files |
| --- | --- |
| JDK | 17 (AGP 8.7.3 rejects JDK 8 and is untested on JDK 25) |
| Android SDK | Platform 35, Build-Tools 35.x |
| Gradle | 8.11.1 |
| Android Studio | Ladybug (2024.2.1) or newer, if you prefer the IDE |

Set `ANDROID_HOME` (or `sdk.dir` in `local.properties`) before building.

## Build

The Gradle 8.11.1 wrapper is committed. Fetch the hand model once, then build:

```bash
python scripts/fetch_hand_model.py    # 7.8 MB, skipped if already present
./build-debug.sh                      # Windows: build-debug.bat
```

The wrapper scripts exist because this machine's default `java` is JDK 25, which
Gradle 8.11.1 cannot run on; they pin JDK 17 for the build only. A plain
`./gradlew :app:assembleDebug` works too if `JAVA_HOME` already points at JDK 17.

MediaPipe bundles OpenCV, so the build produces **per-ABI APKs — there is no
universal `app-debug.apk`**:

| APK | Size | Use |
| --- | --- | --- |
| `app/build/outputs/apk/debug/app-arm64-v8a-debug.apk` | ~53 MB | physical phone (the demo build) |
| `app/build/outputs/apk/debug/app-x86_64-debug.apk` | ~86 MB | x86_64 emulator |

If `app/src/main/assets/hand_landmarker.task` is missing the app still builds and
runs; the camera works and the Hand tracking panel reports `MODEL_MISSING`. It does
not crash.

### `./gradlew clean` may fail on Windows

A lint worker can hold `app/build/intermediates/lint-cache/*.jar` open, so `clean`
fails with `Unable to delete directory`. Fix: `./gradlew --stop` first, then clean.

### Toolchain this build was verified with

| Component | Version |
| --- | --- |
| JDK | Temurin 17.0.21.1+2 (`JAVA_HOME`) |
| Android SDK | platform 35, build-tools 35.0.0, platform-tools 37.0.3 |
| Gradle | 8.11.1 (wrapper, `distributionUrl` in `gradle/wrapper/gradle-wrapper.properties`) |
| AGP / Kotlin / Compose BOM | 8.7.3 / 2.0.21 / 2024.10.01 |

`./gradlew` uses whatever Java is on `PATH`; point `JAVA_HOME` at JDK 17 (AGP 8.7.3 does not support JDK 8, and the build is untested on JDK 21+).

### Lint

```bash
./gradlew :app:lintDebug
```

Expected: 0 errors. Two `GradleDependency` warnings are accepted on purpose — the pinned `androidx.core` / `androidx.activity` versions are the ones this build was verified against.

```bash
adb install -r app/build/outputs/apk/debug/app-arm64-v8a-debug.apk
```

Check what the APK actually asks for before trusting it:

```bash
$ANDROID_HOME/build-tools/35.0.0/aapt2 dump badging app/build/outputs/apk/debug/app-arm64-v8a-debug.apk | grep uses-permission
# expected: CAMERA and the generated DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION, nothing else
```

## Sign samples (hackathon M6)

The APK ships a baseline of 52 samples for five signs in
`app/src/main/assets/signs.json` (`have-fever`, `have-pain-here`, `thank-you`,
`where-atm`, `help-urgently`). The other three (`need-medicine`, `need-doctor`,
`withdraw-money`) have no samples yet.
Why no external ISL dataset is used: [`../decisions/DESIGN_NOTE_sign_data.md`](../decisions/DESIGN_NOTE_sign_data.md).

```bash
python scripts/eval_signs.py        # leave-one-out accuracy + gate margins (52/52 expected; check the overlap line)
```

To grow the baseline:

1. In the app, tap **Record sign samples**, pick a sign, hold it steady, tap
   **Capture sample** ~10 times. Samples live only in app storage (`files/signs.json`).
2. Tap **Export recordings** and share/copy the JSON, or pull it over USB:
   ```bash
   adb exec-out run-as org.yazhi.saigai cat files/signs.json > signs.json
   ```
3. Commit it over `app/src/main/assets/signs.json`, then run `check_m1.py` and
   `eval_signs.py` before claiming the new samples work.

## Static checks (no Android SDK needed)

```bash
python scripts/check_m1.py
```

Covers: phrase catalog shape (20 phrases, kebab-case unique ids, all four categories, Tamil in `ta` and no Tamil in `en`), English/Tamil string-key parity, Tamil-character presence in every `values-ta` string, every `R.string.*` reference resolving, `CAMERA` declared, `INTERNET`/`ACCESS_NETWORK_STATE`/`AD_ID`/`RECORD_AUDIO` absent. Exit code 1 fails the check.

It also parses the **merged** manifests under `app/build/intermediates/merged_manifests/` after a build, because the source manifest cannot see permissions a dependency adds. MediaPipe's Firebase transport added `INTERNET` exactly that way; that regression is now guarded.

## Device checks

Run these on the baseline 4GB device and record the result in `CONTEXT.md`. These are the parts a static check cannot prove.

1. **Quick Cards offline.** Enable airplane mode, force-stop, relaunch. Quick Cards must speak, using the bundled clips in `assets/audio/` — not the device's TTS voice. Since v1.1 the app *does* hold `INTERNET` for staff speech, so a network error here means the card fell back to device TTS rather than finding its bundle: check `scripts/check_m1.py` first.
2. **Network features degrade honestly.** With the radio off, staff speech must say it is unavailable (no silent failure, no spinner forever), and Quick Cards must stay fully usable.
3. **Tamil glyphs.** Open Quick Cards in தமிழ் mode and confirm all five geometries render (no tofu, no detached vowel signs): right-side (`கா கி கீ`), below (`கு டு று`), left-reordered (`கெ கே கை`), two-part (`கொ கோ கௌ`), pulli/conjunct (`க் க்ஷ ஸ்ரீ`). The catalog contains `ஸ்ரீ`-free text, so add a temporary card if you need the conjunct row.
4. **Bundled Tamil voice.** Bundled Tamil clips should now play on a device with **no** Tamil TTS voice pack installed. Confirm the red `tts_tamil_missing` line does not appear when bundles are present; it is now only reachable when a clip is missing and no device voice exists.
5. **Language toggle.** Switch தமிழ் → ஆங்கிலம் → Both and confirm the caption surface and card labels change without a restart, and that a card speaks only the selected language(s).
6. **Camera permission flow.** Fresh install → Live Bridge shows the rationale and an "Allow camera" button. Deny, confirm Quick Cards still works and "Open settings" appears. Grant from settings, return, tap "Allow camera" again and confirm the panel switches to the camera preview.
7. **Caption scale.** Captions are 34sp and card labels 20sp by construction; confirm nothing clips at the device's largest font scale (Settings → Display → Font size) and in landscape.
8. **Live camera.** Grant the camera and confirm the preview shows live frames and `Camera running` appears. Tap `Flip camera`; the preview must switch lens with no crash.
9. **Hand tracking.** Hold one hand in frame: the panel should change from `No hand in frame.` to `Hands tracked: 1` and draw a 21-point skeleton; the Confidence bar should move. Two hands → `Hands tracked: 2`. This is hand detection only — no phrase is recognised, by design (no trained classifier yet).
10. **Tamil TTS fallback, offline.** Only relevant if a bundled clip is missing: install the Tamil TTS voice, speak a card in Both mode, then enable airplane mode and repeat.
11. **Staff speech (M3).** Grant the microphone. The `Allow microphone` button must appear before first use. Hold `Hold to Speak`: the button turns red and counts seconds, and stops itself at 30 s. Release: `Original` appears with the transcript, and `Simplified` below it when the rewrite is safe. Confirm no audio file is written (nothing in the app's cache grows during a turn).
12. **Number guard (M3).** Say a sentence with a dose or amount (e.g. "500 milligrams twice a day"). If the rewrite changes the number, the original must be shown with the red "changed a number" notice instead of the rewrite. This is the safety behaviour, not a bug.

## What still owes

- Every device check above on a **physical** device. Emulator coverage is recorded in `CONTEXT.md`.
- Native Tamil and ISL review of the phrase catalog (M0).
- The M0 dataset, without which no phrase classifier can be trained; the 30-frame buffer,
  TFLite classifier, 0.80 threshold and 1.2 s debounce are all still missing.
- A decision on the dependency-pin lint warnings.
