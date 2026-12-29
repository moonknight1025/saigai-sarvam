# Two-minute demo script

Status: current
Owner: Project Lead (Saigai)
Verified: 2026-12-29 · v0.5.0-hackathon
Scope: what to shoot, in what order, and what to say. Every claim here is one the build actually makes — see `README.md#limits` for what it does not.

Record on the phone with a screen recorder that captures **media sounds**, or film the phone with a second one. The Tamil audio is the point; a silent clip proves nothing.

---

## 0:00–0:12 — The problem

Show an empty hospital/bank counter, or just the phone on a table.

> "A Deaf person at a Tamil Nadu government counter has no interpreter. They can read Tamil but cannot hear the clerk, and the clerk cannot read sign language. Saigai is the counter app that sits between them."

## 0:12–0:32 — Quick Cards (Sarvam Bulbul, offline)

Tap **Quick Cards**. Keep **தமிழ்** selected.

- Tap the Tamil card "எனக்கு மருத்துவர் வேண்டும்" → Tamil audio plays.
- Say: "Every card already has Tamil audio from Sarvam Bulbul, generated once and bundled in the app."

Turn **airplane mode on**, tap another card.

> "That still works — the audio is in the app, not the network."

## 0:32–1:00 — Word chips (105B + Mayura + Prism + Bulbul)

Airplane mode **off**. Go to **சொற்கள் / Words**.

- Select **வலி** (pain) and **மருந்து** (medicine).
- Tap **வாக்கியம் அமை / Make sentence**.
- Wait for the sentence; read it aloud on camera. Mention it was written in English by Sarvam 105B, translated by Mayura, and only shown after Sarvam Prism confirms the meaning was kept.
- Point at "Nothing is spoken until you confirm", then tap **Speak it**.

> "The chips are meanings, not sentences. Sarvam writes and translates one short sentence, Prism checks the meaning, and it is not spoken until the user confirms — the app must not put words in a Deaf person's mouth."

## 1:00–1:25 — Staff speech (Saaras + 105B + Prism)

Hold **பேச அழுத்திப் பிடி / Hold to Speak** and say a sentence with a number, e.g. *"Take 500 milligrams twice a day."* Release.

- Show the **Original** transcript, then the **Simplified** line.
- If the simplification is refused, show the notice — that is the feature working.

> "Saaras transcribes the clerk. 105B shortens it. The original always stays on screen, and a rewrite is thrown away if it changes any number or fails the Prism meaning check."

## 1:25–1:42 — Read a slip (Sarvam Vision + Mayura)

Open **Read a slip**, pick a prescription or form photo. Let Sarvam Vision parse it.

- Show the parsed text, then the **Summary** bullets translated into the selected pack language, with the reminder to check doses and amounts with staff.

> "Sarvam Vision reads the paper. 105B makes short bullets, Mayura translates them, and the same number guard and Prism check apply. The machine-read original stays on screen because OCR can misread handwriting."

## 1:42–1:52 — Hand signs (prototype)

The APK ships a baseline of 52 samples for five of the eight signs (PAIN, FEVER, THANK_YOU, ATM, HELP). Hold one steadily in front of the camera for about a second — the sign row names it and speaks it in the selected language. The other three signs can be recorded on-device with the recorder under the preview. (ATM and PAIN are close in feature space — if the demo hand drifts, prefer THANK_YOU or FEVER.)

> "Static signs are recognised on-device from the same hand landmarks the skeleton draws. This is a prototype: it uses hand shape only, and no ISL signer has validated these signs yet."

## 1:52–2:00 — Languages and close

Swipe the language chips: English · தமிழ் · हिन्दी · ಕನ್ನಡ · తెలుగు · മലയാളം · বাংলা · मराठी · ગુજરાતી · ਪੰਜਾਬੀ · ଓଡ଼ିଆ.
Tap one and show the whole screen change.

> "Eleven packs: 10 Indian languages plus English. Only English and Tamil wording have been read by a native speaker; the rest are marked unreviewed in the app. It is not a certified interpreter, and it never claims to be."

---

## Shots to capture separately (for the submission form)

- Quick Cards tapping (Tamil audio audible) and airplane mode
- Word chips → sentence → confirm → speech
- Staff speech with a number in the original and simplified lines
- Read a slip → parsed text + translated Summary
- The language row changing the whole UI

## What not to claim on camera

- Do not call the signs "ISL-validated".
- Do not say "fully offline" — staff speech, word chips and slip reading need the network, and the app says so; only Quick Cards/camera/hand tracking are offline.
- Do not show a number being preserved as evidence of safety in general; the guards check numbers and Prism meaning, not every possible error.
- Do not imply all 11 language packs are native-reviewed.
