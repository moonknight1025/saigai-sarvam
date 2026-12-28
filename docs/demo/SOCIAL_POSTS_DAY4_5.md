# Social posts, 28 and 29 December — Saigai demo and the Aram guards

Status: draft (28 Dec 2026), for Yazhi Foundry to post. Post 1 is Valav's own text.
Scope: ten new posts for the last two days of the Sarvam AI Year-End Hackathon. Each
approved post scores 4 points, at most 5 posts a day, and the daily count restarts at
12 AM IST. **Posts and updates close at 12 AM IST on 30 Dec**, so 29 Dec is the last day.

Before posting:

- Replace `[DEMO VIDEO LINK]` with the public or unlisted demo video link.
- Posts 6 to 10 describe the Prism check, the open-model fallback and the slip reader.
  Post them only after those changes are pushed and the proxy is redeployed, so a
  judge who opens the repo finds what the post describes.
- After each post goes live, add its link with the **Add a social post** form on the
  hackathon page, using the team's registered email, or it scores nothing.
- Every claim below matches `README.md`. Do not add "fully offline", "ISL-validated",
  "accurate" or "safe": the README says why each would be untrue.
- Tamil adaptations are drafts and need a native reader before posting.

Handles: **@SarvamAI**, **@SarvamForDevs** (X); **@sarvamai**, **@sarvamfordevs** (Instagram).
Required hashtag on every post: **#SarvamYearEndHackathon**.

Links:

- Live page: <https://moonknight1025.github.io/saigai-sarvam/>
- Repo: <https://github.com/moonknight1025/saigai-sarvam>
- Latest APK: <https://github.com/moonknight1025/saigai-sarvam/releases/tag/v0.3.1-hackathon>
- Demo video: `[DEMO VIDEO LINK]`

---

## 28 December (five posts)

### 1. LinkedIn — Valav's launch post (base voice for the rest)

```text
Try Saigai (சைகை): a sign-to-speech bridge for hospital and bank counters 👐

Built for the Sarvam AI Year-End Hackathon, Saigai is an Android app where Quick Cards, word chips and hand signs are spoken out loud, and the counter staff's speech comes back as large captions, in 10 Indian languages and English.

Four Sarvam products are in the loop: Bulbul speaks, Saaras transcribes the staff's speech, 105B composes and simplifies with a number guard, and Mayura translates the word-chip sentence into your chosen Indian language.

Quick Cards work in airplane mode, from 220 bundled audio clips. Staff speech captions and word-to-sentence need the network.

Watch the two-minute demo: [DEMO VIDEO LINK]
Try the APK: https://github.com/moonknight1025/saigai-sarvam/releases/tag/v0.3.1-hackathon
Live page: https://moonknight1025.github.io/saigai-sarvam/
Source: https://github.com/moonknight1025/saigai-sarvam

Honest limits, all in the README: the signs are a prototype (5 of 8 baselined, not ISL-validated), and nine language packs are machine-drafted and marked unreviewed in the app.

Feedback is very welcome, above all from ISL signers and native speakers.

@SarvamAI @SarvamForDevs #SarvamYearEndHackathon
```

NOTES: Valav's own text, lightly polished (the demo link added). Post this one first; the rest follow its facts and tone.

### 2. X — the demo

```text
Saigai (சைகை) on a real phone: tap a card at a hospital counter and it speaks Tamil from bundled Sarvam Bulbul audio, even in airplane mode. The clerk's reply comes back as big captions via Saaras.

Demo: [DEMO VIDEO LINK]

@SarvamAI @SarvamForDevs #SarvamYearEndHackathon
```

NOTES: Upload the video natively on X as well as linking it; native video gets more reach.

### 3. Instagram — reel

FORMAT: the demo as a reel, cut to 45–60 s (cards in airplane mode → word chips → staff captions).

```text
Tap a card. It speaks Tamil — even in airplane mode.
Pick PAIN + MEDICINE. Sarvam writes one sentence, and nothing is said until you confirm.
The clerk talks. Big captions come back.

Saigai (சைகை): a counter app for Deaf people, built for the Sarvam AI Year-End Hackathon. 11 language packs. Link in bio.

@sarvamai @sarvamfordevs
```

HASHTAGS: #SarvamYearEndHackathon #Accessibility #Tamil #AndroidDev #BuildInPublic
NOTES: Turn the Tamil audio up; burn captions into the video, since many viewers watch muted.

### 4. Threads — one detail

```text
A small rule in Saigai that we care about: when Sarvam 105B shortens what a hospital clerk said, the rewrite is thrown away if any number changes. "500 mg twice a day" must stay 500 mg. The original transcript is always on screen too. @SarvamAI @SarvamForDevs #SarvamYearEndHackathon
https://moonknight1025.github.io/saigai-sarvam/
```

### 5. X — in Tamil

```text
மருத்துவமனைக் கவுண்டரில் சைகை மொழிபெயர்ப்பாளர் இல்லையென்றால்? “சைகை” செயலி அட்டையைத் தொட்டதும் தமிழில் பேசுகிறது; பணியாளர் சொல்வதைப் பெரிய எழுத்தில் காட்டுகிறது. Sarvam Bulbul, Saaras, 105B கொண்டு உருவாக்கியது.

[DEMO VIDEO LINK]

@SarvamAI @SarvamForDevs #SarvamYearEndHackathon
```

NOTES: Draft — needs a native Tamil reader before posting.

---

## 29 December (five posts, after the push and redeploy)

### 6. X — the meaning check

```text
Numbers aren't the only thing a rewrite can break. "Take after food" → "take before food" keeps every digit.

So Saigai now asks Sarvam Prism one yes/no question before showing a simplified reply: same meaning, nothing added? Below 0.9, the original stays.

@SarvamAI @SarvamForDevs #SarvamYearEndHackathon
```

### 7. LinkedIn — model proposes, code decides

```text
Day 5 of building Saigai (சைகை) for the Sarvam AI Year-End Hackathon, and the theme is guards.

Our counter app lets Sarvam 105B shorten what a hospital clerk says for a Deaf reader. A language model can be fluent and still wrong, so nothing it writes reaches the screen on trust:

1. Number guard (code): if the rewrite loses, changes or adds a number, it is dropped.
2. Meaning check (Sarvam Prism): a yes/no question with a probability, "does this keep the meaning and add nothing?" Below 0.9, it is dropped. If the check cannot run, it is dropped too.
3. The original transcript stays on screen whatever happens.

The same Prism check now runs on word-chip sentences, so the app cannot put a claim like "this medicine cures pain" in a Deaf person's mouth.

And when 105B is busy, the proxy retries once on an open-weight model (Gemma via Sarvam Token Factory), so the counter keeps working.

Repo: https://github.com/moonknight1025/saigai-sarvam

@SarvamAI @SarvamForDevs #SarvamYearEndHackathon #ResponsibleAI #Accessibility
```

### 8. Instagram — the slip reader

FORMAT: 3-slide carousel: a printed prescription → the app reading it → the Tamil version above the original.

```text
The clerk hands over a prescription. Now Saigai can read it.

Pick a photo → Sarvam Vision reads the text → Mayura puts it in your language. If the translation changes any dose or amount, it is not shown, and the printed original always stays on screen with a reminder to check with staff.

Built for the Sarvam AI Year-End Hackathon. Link in bio.

@sarvamai @sarvamfordevs
```

HASHTAGS: #SarvamYearEndHackathon #Accessibility #Tamil #DocumentAI #BuildInPublic
NOTES: Use a printed sample, never a real patient's prescription.

### 9. DEV / Hashnode — short technical write-up

Title: **Seven Sarvam products, one rule: the model proposes, the code decides**

Tags: `sarvamyearendhackathon`, `android`, `accessibility`, `ai`

```text
Saigai (சைகை) is an Android app for a Deaf person at a hospital or bank counter. For the Sarvam AI Year-End Hackathon we wired seven Sarvam products into it, and put a guard after every one that writes text.

- Bulbul: 220 card clips across 11 packs, generated once and bundled, so cards speak in airplane mode.
- Saaras v4: the clerk's speech to text.
- Sarvam 105B: word chips to one sentence; long replies to short ones.
- Mayura: that sentence into the reader's language, with a number guard.
- Sarvam Prism: a yes/no "same meaning, nothing added?" check at p ≥ 0.9. Fail closed.
- Document AI (Sarvam Vision): read a slip the clerk hands over.
- Token Factory: an open-weight fallback (Gemma) when 105B is busy, chosen by the proxy, never the client.

The Sarvam key lives in a Cloudflare Worker, never in the APK. The Prism questions live there too, so the app cannot spend credits on arbitrary prompts.

What is still not done: native review of nine language packs, ISL validation of the signs, and live testing of the newest guards on more devices. All listed in the README.

Repo: https://github.com/moonknight1025/saigai-sarvam
Demo: [DEMO VIDEO LINK]
```

### 10. X — Tamil, the slip reader

```text
பணியாளர் கொடுக்கும் மருந்துச் சீட்டை இப்போது “சைகை” படித்து உங்கள் மொழியில் காட்டும். எந்த மருந்தளவாவது மாறினால் மொழிபெயர்ப்பு காட்டப்படாது; அசல் சீட்டு எப்போதும் திரையில் இருக்கும். Sarvam Vision, Mayura கொண்டு.

@SarvamAI @SarvamForDevs #SarvamYearEndHackathon
```

NOTES: Draft — needs a native Tamil reader before posting.
