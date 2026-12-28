# Sign data — why no external ISL dataset is used

Status: provisional (orange)
Owner: Project Lead (Saigai)
Verified: 2026-12-28 · Hugging Face API queried for each candidate; baseline evaluated with `scripts/eval_signs.py`
Scope: Where the M6 sign samples come from, what external datasets were checked, and what
is still uncovered. Supersedes the untracked question in `CONTEXT.md` ("seed a dataset
from the internet"). Expires when an ISL reviewer signs off the eight sign definitions
or a labelled phrase-level dataset exists.

## Decision

**No external ISL dataset is used or trained on.** The classifier learns only from
samples recorded inside the app (`SignStore`, `files/signs.json`). A 33-sample
baseline for **3 of the 8** signs ships in `app/src/main/assets/signs.json` so a
fresh install recognises something.

## What was checked (2026-12-28)

| Candidate (Hugging Face) | What it actually contains | Usable? |
| --- | --- | --- |
| `LIGHTscrn/Indian-Sign-language-landmarks-30frames` | repository holds only `.gitattributes`; `usedStorage: 0` | **No data at all.** The one landmark-format dataset is an empty shell. |
| `Hemg/Indian_sign_language_dataset` | 42,745 **images**, labels are digits `1`–`9` and letters `A`–`Z` (292 MB) | No — alphabet dataset, not phrase signs, not landmarks. |
| `akritRihal/Indian_Sign_Language_dataset` | 9,139 train / 1,613 test **images**, labels are digits and lowercase Latin letters (516 MB) | No — same reason. |
| `ajeet-123/Indian_Sign_Language` | README only, `usedStorage: 0` | No data. |

## Why not map an alphabet dataset onto our phrases

Our eight signs are **phrase-level gestures** (`have-pain-here`, `have-fever`,
`need-medicine`, `need-doctor`, `withdraw-money`, `where-atm`, `help-urgently`,
`thank-you`). An alphabet dataset labels `A`–`Z` and `1`–`9`. Composing a phrase
from letter labels is not ISL research, it is invention — and shipping it would
present an unvalidated mapping as sign language. Extracting MediaPipe landmarks
from the image datasets first does not change the label mismatch.

## What the baseline covers

Pulled from the S20 FE's in-app recording (33 samples, `review_status:
recorded-in-app-unvalidated-isl`), committed verbatim as `assets/signs.json`:

| Sign | Samples |
| --- | --- |
| `have-fever` | 12 |
| `have-pain-here` | 11 |
| `thank-you` | 10 |

`python scripts/eval_signs.py` (leave-one-out, same distance / k=3 / gate as
`SignClassifier.kt`):

- **33/33 correct**, 0 rejected, 0 wrong — 100% on 3 classes, which is a
  separability check, not a generalisation claim.
- Nearest same-sign MSE: max **0.0171** (gate **0.02**).
- Nearest other-sign MSE: min **0.0393**.

So the gate sits between the two, with ~1.4× headroom on each side. Adding
samples from a new signer or lighting should be re-checked with the same script;
a failure there means the gate or the feature vector needs revisiting, not that
the result should be quietly lowered.

## Still uncovered — and the honest path

1. The other **five signs** (`need-medicine`, `need-doctor`, `withdraw-money`,
   `where-atm`, `help-urgently`) have **zero** samples; the app says "train
   needed" and does not guess.
2. A signer should record ~10 samples per sign in the app (Recorder → capture),
   then **Export recordings** and commit the JSON over `assets/signs.json` after
   running `eval_signs.py` and `check_m1.py`.
3. The eight shapes are this project's prototypes, **not ISL-validated**. An ISL
   contributor must review them (M0) before anyone claims sign-language support.

## How to reproduce

```bash
python scripts/check_m1.py         # validates assets/signs.json shape + normalisation
python scripts/eval_signs.py       # leave-one-out accuracy + gate margins
adb exec-out run-as org.yazhi.saigai cat files/signs.json > /tmp/signs.json
```
