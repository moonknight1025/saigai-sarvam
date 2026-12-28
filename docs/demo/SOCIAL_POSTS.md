# Social posts — Sarvam AI Year-End Hackathon

Status: current
Scope: ready-to-post copy for the hackathon wall (approved posts score 4 pts each, max 5 per day).
Every claim here matches `README.md` / `CONTEXT.md` — including the limits.

Common links:

- Live page: <https://moonknight1025.github.io/saigai-sarvam/>
- APK / release: <https://github.com/moonknight1025/saigai-sarvam/releases/tag/v0.2.0-hackathon>

Handles (add where the platform resolves them): **@SarvamAI**, **@SarvamForDevs**.
Required hashtag: **#SarvamYearEndHackathon**.

Suggested pick for **today** (5/day cap): X, LinkedIn, Instagram, Threads, DEV.to/Hashnode.
Post the rest tomorrow / day after (Facebook, Bluesky, Reddit, YouTube, Medium).

All posts below avoid "fully offline", "ISL-validated", and native-review claims we can't support.

---

## 1. X (Twitter)

FORMAT: single post (278 weighted chars — X counts links as 23)

```text
Saigai (சைகை): an offline-first Android bridge for Deaf people at hospital/bank counters with no interpreter.
Cards, word chips & hand signs → speech. Staff speech → big captions.
Bulbul + Saaras + 105B by @SarvamAI @SarvamForDevs #SarvamYearEndHackathon
https://moonknight1025.github.io/saigai-sarvam/
```

HASHTAGS: #SarvamYearEndHackathon (only one — X performs worse with tag stacks)
NOTES: Attach a screenshot (Quick Cards or Bridge); link preview should be checked before posting.

Optional reply-thread follow-up:

```text
How it works: 20 Quick Cards with 120 bundled Bulbul clips (work in airplane mode), word chips → 105B sentence → confirm, Saaras v4 + 105B for staff speech with a number guard, MediaPipe landmarks on-device for 5 prototype signs. 6 language packs.
```

---

## 2. LinkedIn

FORMAT: long-form post (~270 words)

```text
At a government hospital counter in Tamil Nadu, a Deaf person usually has no interpreter. The clerk can't sign; the person can't hear.

We built Saigai (சைகை) for the Sarvam AI Year-End Hackathon — an Android app that sits on the counter phone:

→ Quick Cards: 20 hospital/bank phrases, pre-generated with Sarvam Bulbul and bundled in the APK, so they speak in airplane mode.
→ Word chips: pick PAIN, MEDICINE… Sarvam 105B writes one short sentence; nothing is spoken until the user confirms.
→ Staff speech: Saaras v4 transcribes, 105B shortens the reply, the original transcript always stays visible, and any rewrite that changes a number or dose is discarded.
→ Hand signs (prototype): MediaPipe landmarks on-device, nearest-neighbour classifier; 5 of 8 signs ship a baseline. Not ISL-validated, and the app says so.

Six language packs: English, Tamil, Hindi, Kannada, Telugu, Malayalam. The app holds no Sarvam key — a Cloudflare Worker proxy owns it.

What's honest: Hindi/Kannada/Telugu/Malayalam translations are unreviewed; the sign recogniser is a prototype; staff speech needs the network while cards and camera work offline.

Try it: https://moonknight1025.github.io/saigai-sarvam/

@SarvamAI @SarvamForDevs #SarvamYearEndHackathon #AndroidDev #Accessibility #BuildInPublic
```

HASHTAGS: #SarvamYearEndHackathon #AndroidDev #Accessibility #BuildInPublic
NOTES: Add the live page as link preview; 4:5 image works better than text-only.

---

## 3. Instagram

FORMAT: carousel (4 slides: bridge-tamil.jpg, cards-hindi.jpg, sign-recorder.jpg, words-kannada.jpg)

```text
No interpreter at the counter — so we put one in an Android phone.

Saigai (சைகை) speaks Quick Cards and word chips out loud, turns the counter staff's speech into large captions, and reads hand signs on-device with MediaPipe. Six language packs: English, Tamil, Hindi, Kannada, Telugu, Malayalam.

Voice cards work in airplane mode — 120 clips generated once with Sarvam Bulbul and bundled in the app. Staff speech runs through Saaras v4 and Sarvam 105B, with a number guard so doses aren't rewritten. Nothing leaves the phone except the staff audio/text sent through our own proxy.

Honest notes: hand signs are an unvalidated prototype (5 of 8 signs baselined), and Hindi/Kannada/Telugu/Malayalam translations aren't native-reviewed yet.

Built for the Sarvam AI Year-End Hackathon. APK + live page in bio.

@sarvamai @sarvamfordevs
```
HASHTAGS: #SarvamYearEndHackathon #AndroidDev #Accessibility #IndianSignLanguage #Tamil #BuildInPublic
NOTES: Hook is 64 chars (visible before "more"); final slide should carry the live-page URL/handle; add links only in bio.

---

## 4. Threads

FORMAT: short post (~360 chars)

```text
Built Saigai (சைகை) for the Sarvam hackathon: an Android counter app where cards, word chips and hand signs speak out loud, and the clerk's speech becomes big captions. 6 language packs, signs on-device, key stays in a proxy. Prototype limits listed in the README. @SarvamAI @SarvamForDevs #SarvamYearEndHackathon
https://moonknight1025.github.io/saigai-sarvam/
```

HASHTAGS: #SarvamYearEndHackathon
NOTES: Threads accepts 500 chars; attach one screenshot.

---

## 5. DEV.to / Hashnode (technical article)

FORMAT: article, ~430 words

Title: **Building Saigai: an offline-first sign-to-speech Android bridge with Sarvam**

Tags: `sarvamyearendhackathon`, `android`, `kotlin`, `accessibility`, `ai`

```text
At a hospital or bank counter in a Tamil Nadu town, a Deaf person usually has no interpreter. Saigai (சைகை) is an Android app that sits on the counter phone and bridges both ways: signs and phrases become speech, the clerk's speech becomes large captions.

## Four ways to say it

1. **Quick Cards** — 20 phrases across hospital, bank, emergency and general. All 120 audio clips (20 × 6 languages) are generated once with Sarvam Bulbul (`bulbul:v4-flash`) and bundled in the APK, so a card speaks in airplane mode.
2. **Word chips → sentence** — pick neutral meanings (PAIN, HEAD, MEDICINE…). Sarvam 105B (`sarvam-105b-conversations`) composes one short sentence and **nothing is spoken until the user confirms**.
3. **Staff speech → captions** — hold the mic: Saaras v4 (`saaras:v4`) transcribes, 105B shortens the reply, the original transcript always stays on screen, and a rewrite that changes any number or dose is thrown away (`ReplySimplifier.preservesNumbers`).
4. **Hand signs (prototype)** — MediaPipe Hand Landmarker runs on-device on the camera stream; 42 wrist-relative, scale-normalised landmark floats feed a k=3 nearest-neighbour classifier with a 0.02 MSE "unknown" gate and a 10-frame stability + 2.5 s cooldown. 5 of 8 signs ship a 52-sample baseline; the rest can be recorded in-app under the live camera preview.

## The key stays out of the APK

The app holds no Sarvam key. Requests go app → Cloudflare Worker proxy (`/v1/tts`, `/v1/stt`, `/v1/chat`) → Sarvam; the Worker owns the key and enforces per-client rate limits, size limits and a daily cap. Camera frames and hand landmarks never leave the device.

## What we are not claiming

- Signs are an unvalidated prototype (static hand shape only, 3 of 8 signs unsampled, no ISL signer review).
- Hindi, Kannada, Telugu and Malayalam translations are machine-drafted and marked unreviewed in the app; English and Tamil wording are reviewed.
- Cards, camera and signs work offline; staff speech and word-to-sentence need the network and fail with a localised message when offline.

## Try it

APK (arm64, 56 MB): https://github.com/moonknight1025/saigai-sarvam/releases/tag/v0.2.0-hackathon
Live page: https://moonknight1025.github.io/saigai-sarvam/
Source: https://github.com/moonknight1025/saigai-sarvam

Built with the Sarvam language stack (Bulbul, Saaras, 105B) for the Sarvam AI Year-End Hackathon. @SarvamAI @SarvamForDevs #SarvamYearEndHackathon
```

HASHTAGS: #SarvamYearEndHackathon
NOTES: On DEV use the four tags above (+ `#SarvamYearEndHackathon` in the body); on Hashnode add the same tags and a cover image (`docs/screenshots/sign-recorder.jpg`).

---

## 6. Facebook

FORMAT: short post (65 words)

```text
At hospital and bank counters, a Deaf person often has no interpreter. Saigai (சைகை) is an Android app that turns hand signs, quick phrase cards and word chips into speech — and turns the staff's replies into large captions, in English, Tamil, Hindi, Kannada, Telugu and Malayalam. Voice cards even work in airplane mode. Built for the Sarvam hackathon. Free APK: https://moonknight1025.github.io/saigai-sarvam/ @SarvamAI @SarvamForDevs #SarvamYearEndHackathon
```

HASHTAGS: #SarvamYearEndHackathon
NOTES: Attach one screenshot; link in the post body for Facebook.

---

## 7. Bluesky

FORMAT: single post (≤300 chars)

```text
Saigai (சைகை): Android bridge for Deaf people at hospital/bank counters with no interpreter. On-device hand signs, offline voice cards, staff speech → captions via Sarvam Saaras + 105B. Prototype. @SarvamAI @SarvamForDevs #SarvamYearEndHackathon
https://moonknight1025.github.io/saigai-sarvam/
```

HASHTAGS: #SarvamYearEndHackathon
NOTES: Verify the @ handles resolve on Bluesky (or replace with `sarvam.ai` link text); check the 300-char limit after adding the link.

---

## 8. Reddit (r/AndroidDev or r/accessibility; r/india only if the sub allows project posts)

FORMAT: text post

Title:
```text
I built an offline-first Android app that speaks phrase cards and hand signs for Deaf people at hospital counters — feedback welcome
```

Body:
```text
I'm building Saigai (சைகை) for the Sarvam AI Year-End Hackathon — an Android app for hospital/bank counters in Tamil Nadu where no interpreter is present.

What it does:
- Quick Cards: 20 phrases, with 120 audio clips pre-generated and bundled, so cards speak in airplane mode.
- Word chips: pick meanings (PAIN, MEDICINE…); Sarvam 105B writes a short sentence; nothing is spoken until the user confirms.
- Staff speech: Saaras v4 transcribes, 105B shortens the reply, original transcript always stays visible, and any rewrite that changes a number/dose is discarded.
- Hand signs (prototype): MediaPipe Hand Landmarker on-device → 42 normalised landmarks → k=3 nearest-neighbour with a 0.02 MSE unknown gate + 10-frame stability. 5 of 8 signs ship a sample baseline; the rest are recorded in-app. Static shapes only, not ISL-validated.

6 language packs (English, Tamil, Hindi, Kannada, Telugu, Malayalam). The Sarvam key stays in a Cloudflare Worker proxy, not the APK; camera frames/landmarks never leave the device. Staff speech and the 105B calls need network; cards/camera/signs work offline.

Honest limits: hi/kn/te/ml translations are unreviewed, signs are unvalidated, PAIN and ATM overlap in feature space — written up in the repo.

Live page + APK: https://moonknight1025.github.io/saigai-sarvam/
Source: https://github.com/moonknight1025/saigai-sarvam

Built with the Sarvam language stack (Bulbul, Saaras, 105B). @SarvamAI @SarvamForDevs #SarvamYearEndHackathon — happy to hear what you'd change.
```

HASHTAGS: #SarvamYearEndHackathon
NOTES: Check each subreddit's self-promotion rules; disclose the hackathon in the first line as above; reply honestly to critique.

---

## 9. YouTube

FORMAT: video description + companion Community post

Video description:
```text
Saigai (சைகை) — an offline-first Android bridge for Deaf people at hospital and bank counters with no interpreter. Sign in, speech out. Speech in, big captions out.

Built for the Sarvam AI Year-End Hackathon 2026 (Open Initiative) with the Sarvam stack:
- Bulbul (bulbul:v4-flash): 20 Quick Cards × 6 languages pre-generated and bundled — they speak in airplane mode.
- Saaras (saaras:v4): staff speech to transcript captions.
- Sarvam 105B (sarvam-105b-conversations): word chips to one sentence (spoken only after confirm) and staff-reply simplification with a number guard.

Chapters
0:00 The problem
0:12 Quick Cards (offline audio)
0:35 Word chips → sentence
1:05 Staff speech → captions
1:35 Hand signs (prototype)
1:50 Six language packs

Honest limits: hand signs are an unvalidated prototype (5 of 8 signs baselined, static shapes only); Hindi, Kannada, Telugu and Malayalam translations are unreviewed by native speakers; staff speech and word-to-sentence need the network. Not a certified interpreter or a medical tool.

APK (arm64, 56 MB): https://github.com/moonknight1025/saigai-sarvam/releases/tag/v0.2.0-hackathon
Live page: https://moonknight1025.github.io/saigai-sarvam/
Source: https://github.com/moonknight1025/saigai-sarvam

@sarvamai @sarvamfordevs #SarvamYearEndHackathon
```

Community post:
```text
We built Saigai (சைகை) for the Sarvam AI Year-End Hackathon: an Android app where Quick Cards, word chips and hand signs are spoken out loud, and the counter staff's speech comes back as big captions — in English, Tamil, Hindi, Kannada, Telugu and Malayalam. Voice cards work in airplane mode; Saaras + 105B handle staff speech; MediaPipe landmarks run on-device for 5 prototype signs. Full demo + honest limits in the video. @SarvamAI @SarvamForDevs #SarvamYearEndHackathon
https://moonknight1025.github.io/saigai-sarvam/
```

HASHTAGS: #SarvamYearEndHackathon
NOTES: Make the demo video public/unlisted so judges can open it without download; chapters need the first timestamp to be 0:00.

---

## 10. Medium

FORMAT: short essay (~330 words), different angle from DEV

Title: **The interpreter isn't there. What an Android phone can — and can't — do about it.**

Tags: `sarvam`, `accessibility`, `android`, `indian-sign-language`, `hackathon`

```text
A Deaf person walks up to a government hospital counter in a Tamil Nadu town. There is no interpreter. The clerk can't sign; the person can't hear. Every hospital and bank counter has a phone in it, though.

Saigai (சைகை) is what we put on that phone for the Sarvam AI Year-End Hackathon. It is not a universal translator, and it does not pretend to understand Indian Sign Language grammar. What it does is four small, honest things:

- Speaks 20 curated hospital/bank phrases from cards, with audio pre-generated once by Sarvam Bulbul and bundled in the app — so it works with the radio off.
- Turns a handful of word chips into one short sentence with Sarvam 105B, and refuses to speak it until the user confirms, because the app must never put words in a Deaf person's mouth.
- Hears the clerk with Saaras v4, shows the transcript, and overlays a simplified line from 105B — while discarding any rewrite that changes a number or dose.
- Reads eight static hand shapes on-device with MediaPipe landmarks and a nearest-neighbour classifier. Five of the eight ship a sample baseline; the other three say "train needed" instead of guessing. No ISL signer has validated these shapes, and the app says so.

The key detail is architectural: the app carries no Sarvam key. A Cloudflare Worker proxy owns it — rate limits, size limits, daily cap — and camera frames and hand landmarks never leave the phone.

What we are not claiming: that this replaces an interpreter, that the signs are ISL-validated, or that every language pack has been read by a native speaker (Hindi, Kannada, Telugu, Malayalam are marked unreviewed in the app; English and Tamil are reviewed).

Cards, camera and signs work online or offline. Staff speech needs the network, and says so when it's gone.

Try it: https://moonknight1025.github.io/saigai-sarvam/

Built with Sarvam (Bulbul, Saaras, 105B). @SarvamAI @SarvamForDevs #SarvamYearEndHackathon
```

HASHTAGS: #SarvamYearEndHackathon
NOTES: Medium doesn't index all tags — keep 5; pull quote the "must never put words in a Deaf person's mouth" line as the cover text if desired.
