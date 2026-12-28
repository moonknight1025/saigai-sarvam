# Two-minute demo script

Status: current
Owner: Project Lead (Saigai)
Scope: what to shoot, in what order, and what to say. Every claim here is one the
build actually makes — see `README.md#limits` for what it does not.

Record on the phone with a screen recorder that captures **media sounds**, or film
the phone with a second one. The Tamil audio is the point; a silent clip proves
nothing.

---

## 0:00–0:12 — The problem

Show an empty hospital/bank counter, or just the phone on a table.

> "A Deaf person at a Tamil Nadu government counter has no interpreter. They can
> read Tamil but cannot hear the clerk, and the clerk cannot read sign language.
> Saigai is the counter app that sits between them."

## 0:12–0:35 — Quick Cards (Sarvam Bulbul, offline)

Tap **Quick Cards**. Keep **தமிழ்** selected.

- Tap தமிழ் card "எனக்கு மருத்துவர் வேண்டும்" → Tamil audio plays.
- Say: "Every card already has Tamil audio from Sarvam Bulbul, generated once and
  bundled in the app."

Turn **airplane mode on**, tap another card.

> "That still works — the audio is in the app, not the network."

## 0:35–1:05 — Word chips (Sarvam 105B + Bulbul)

Airplane mode **off**. Go to **சொற்கள் / Words**.

- Select **வலி** (pain) and **மருந்து** (medicine).
- Tap **வாக்கியம் அமை / Make sentence**.
- Wait for the sentence; read it aloud on camera.
- Point at "Nothing is spoken until you confirm", then tap **Speak it**.

> "The chips are meanings, not sentences. Sarvam 105B writes one short sentence,
> and it is not spoken until the user confirms — because the app must not put words
> in a Deaf person's mouth."

## 1:05–1:35 — Staff speech (Saaras + 105B)

Hold **பேச அழுத்திப் பிடி / Hold to Speak** and say a sentence with a number, e.g.
*"Take 500 milligrams twice a day."* Release.

- Show the **Original** transcript, then the **Simplified** line.
- If the simplification is refused, show the red notice — that is the feature.

> "Saaras transcribes the clerk. 105B shortens it. The original always stays on
> screen, and if a rewrite changes any number or dose it is thrown away."

## 1:35–1:50 — Hand signs (prototype)

The APK ships a baseline of 52 samples for five signs (PAIN, FEVER, THANK_YOU, ATM,
HELP), so a fresh install already recognises these. Hold one of the five signs
steadily in front of the camera for about a second — the sign row names it and
speaks it in the selected language. (ATM and PAIN are close in feature space — if
the demo hand drifts, prefer THANK_YOU or FEVER.)

> "Static signs are recognised on-device from the same hand landmarks the
> skeleton draws — three ship with the app, the other five can be recorded in the
> recorder under the preview. This is a prototype: it uses hand shape only, and no ISL signer
> has validated these signs yet."

## 1:50–2:00 — Languages and close

Swipe the language chips: English · தமிழ் · हिन्दी · ಕನ್ನಡ · తెలుగు · മലയാളം · বাংলা · मराठी · ગુજરાતી · ਪੰਜਾਬੀ · ଓଡ଼ିଆ.
Tap one and show the whole screen change.

> "Eleven packs: 10 Indian languages plus English. Bengali, Marathi, Gujarati,
> Punjabi and Odia are new with Mayura translation. Only English and Tamil
> wording have been read by a native speaker; the rest are marked unreviewed
> in the app. It is not a certified interpreter, and it never claims to be."

---

## Shots to capture separately (for the submission form)

- Quick Cards tapping (Tamil audio audible)
- Word chips → sentence → confirm
- Airplane mode with a card still speaking
- The language row changing the whole UI

## What not to claim on camera

- Do not call the signs "ISL-validated".
- Do not say "fully offline" — staff speech needs the network, and the app says so.
- Do not show a number being preserved as evidence of safety in general; the guard
  checks numbers, not meaning.
