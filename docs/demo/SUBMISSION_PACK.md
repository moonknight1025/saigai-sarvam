# Saigai — final submission pack

Status: current
Owner: Project Lead (Saigai)
Verified: 2026-12-29 · v0.5.0-hackathon
Scope: Copy-paste answers, links, and the pre-submit checklist for the Sarvam final submission form (https://tally.so/r/GeLR4p). Team emails go in the form only.

## Form fields

**Submission URL:** https://tally.so/r/GeLR4p
**Deadline:** Dec 29, 11:59 PM IST

### Team

- One submission per team; add every member's name and email in the form.
- Known commit identities in this repo (confirm names and emails before pasting):
  - `moonknight1025 <supriyapadmashini@gmail.com>`
  - `VPookieee <preebhava1@gmail.com>`
- Do not add personal emails to this public doc; keep them in the Tally form.

### Project

- **Name:** Saigai (சைகை)
- **Track:** Open Initiative
- **One-liner:** A Deaf-first Android bridge for Tamil Nadu hospital and bank counters — 11 language packs, Sarvam speech in and out, bundled offline Quick Cards, Prism-guarded meaning checks, and a slip reader.
- **GitHub repo (public):** https://github.com/moonknight1025/saigai-sarvam
- **Live page:** https://moonknight1025.github.io/saigai-sarvam/
- **APK (arm64, 60 MB, v0.5.0):** https://github.com/moonknight1025/saigai-sarvam/releases/tag/v0.5.0-hackathon
- **Proxy endpoint:** https://saigai-proxy.saigai-hack.workers.dev (Sarvam key lives only in the Worker secret; the app holds none)
- **Test account:** not applicable — no login; the live page is a public static site and the APK is a direct download.
- **Demo video:** record with [`DEMO_SCRIPT.md`](DEMO_SCRIPT.md), upload (unlisted YouTube or view-only Drive), paste the link.

### Sarvam products used (short answer)

Bulbul v4-flash text-to-speech (220 pre-generated bundled card clips + confirmed word-chip speech), Saaras v4 speech-to-text (staff speech), Sarvam 105B chat (word-chip sentences, staff-reply simplification, slip bullets), Mayura v1 translation (10 Indian languages + English), Sarvam Prism meaning check (fail-closed guard), Sarvam Vision / Document AI (Read a slip), Token Factory `gemma4` fallback in the proxy.

### Short description (paste-ready)

> Saigai (சைகை) is an Android bridge for a Deaf person at a Tamil Nadu hospital or bank counter with no interpreter. Quick Cards speak 20 hospital/bank/emergency/general phrases in 11 language packs using 220 Sarvam Bulbul clips bundled in the APK, so they work in airplane mode. Word chips let the user compose a message: Sarvam 105B writes one short sentence, Mayura translates it, Prism checks meaning, and nothing is spoken until the user confirms. The staff member's speech is transcribed on-device flow by Saaras v4 and simplified by 105B with a number guard, and Read a slip uses Sarvam Vision to parse a prescription or form into guarded, translated bullets. The API key lives only in our Cloudflare Worker proxy. Sign recognition is an on-device prototype and is labelled as such; nine language packs are marked unreviewed.

## Pre-submit checks

1. **Demo video (~2 minutes)** shows the problem, the solution, and the app working (Quick Cards with audio in airplane mode, word chips + confirm, staff speech, Read a slip, languages). `CONTEXT.md` still lists the video as to-record.
2. **Open every link in a private window:** repo, README, live page, release page, APK asset download, proxy health (if linked). No login should be required.
3. **README states** what it does, how to build/run, the live link, APK link, and every Sarvam product/model used.
4. **No API keys or passwords in code or history.** `.env` / `.dev.vars` are git-ignored; the app holds no key; Worker secrets stay in Cloudflare. Check before submitting with:
   `git log --all -p | grep -E "sk_[A-Za-z0-9_]{16,}"` (expect no output) and `cat proxy/wrangler.toml` (no secrets).
5. **Latest main is pushed** and public: `git status` clean, `git log origin/main -1`, `python scripts/check_m1.py`.
6. **Team details** entered for every member in Tally.
7. **Deadline:** submit before Dec 29, 11:59 PM IST — do not wait for the last hour.
