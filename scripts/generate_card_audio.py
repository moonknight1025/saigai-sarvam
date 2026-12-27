#!/usr/bin/env python3
"""Generate the bundled Bulbul audio for every Quick Card, once.

M2 requirement: cards must speak with no device Tamil voice and no network, so
each phrase is synthesized ahead of time and shipped as an app asset.

This script never sees the Sarvam key. It calls the deployed proxy, which holds
it. Results are cached: an existing non-empty file is skipped, so re-running
costs nothing. Requests are paced to stay under the proxy's 20/min per-client
limit.

Usage:
    python scripts/generate_card_audio.py                 # generate what is missing
    python scripts/generate_card_audio.py --force         # regenerate everything
    python scripts/generate_card_audio.py --only need-doctor
    python scripts/generate_card_audio.py --dry-run       # show the plan, no calls
"""

from __future__ import annotations

import argparse
import json
import os
import sys
import time
import urllib.error
import urllib.request
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
CATALOG = ROOT / "app" / "src" / "main" / "res" / "raw" / "phrases.json"
OUT_DIR = ROOT / "app" / "src" / "main" / "assets" / "audio"

DEFAULT_PROXY = "https://saigai-proxy.saigai-hack.workers.dev"
PACKS = ROOT / "app" / "src" / "main" / "res" / "raw" / "packs.json"

# Stay under the proxy's per-client limit (20 requests/minute).
MIN_INTERVAL_SECONDS = 3.5


def asset_name(phrase_id: str, lang: str) -> str:
    # Android asset names are safest as lowercase [a-z0-9_].
    return f"{phrase_id.replace('-', '_')}_{lang}.mp3"


def synthesize(proxy: str, text: str, language_code: str, speaker: str) -> bytes:
    body = json.dumps(
        {"text": text, "language_code": language_code, "speaker": speaker}
    ).encode("utf-8")
    request = urllib.request.Request(
        f"{proxy.rstrip('/')}/v1/tts",
        data=body,
        headers={
            "content-type": "application/json",
            # A normal UA: Cloudflare's WAF rejects some default library agents.
            "user-agent": "saigai-card-audio/1.0",
        },
        method="POST",
    )
    with urllib.request.urlopen(request, timeout=90) as response:
        return response.read()


def main() -> int:
    parser = argparse.ArgumentParser()
    parser.add_argument("--force", action="store_true", help="regenerate existing files")
    parser.add_argument("--only", help="one phrase id")
    parser.add_argument("--dry-run", action="store_true", help="list work, make no calls")
    parser.add_argument(
        "--proxy",
        default=os.environ.get("SAIGAI_PROXY_BASE_URL", DEFAULT_PROXY),
        help="proxy base URL",
    )
    args = parser.parse_args()

    catalog = json.loads(CATALOG.read_text(encoding="utf-8"))
    phrases = catalog["phrases"]
    # The proxy decides the voice, so the script only needs to know which packs
    # exist; speaker ids live in packs.json and are documented in the TTS reference.
    packs = json.loads(PACKS.read_text(encoding="utf-8"))["packs"]
    if args.only:
        phrases = [p for p in phrases if p["id"] == args.only]
        if not phrases:
            print(f"no phrase with id {args.only!r}", file=sys.stderr)
            return 1

    OUT_DIR.mkdir(parents=True, exist_ok=True)

    planned = []
    for phrase in phrases:
        for lang in [pack["id"] for pack in packs]:
            target = OUT_DIR / asset_name(phrase["id"], lang)
            if target.is_file() and target.stat().st_size > 0 and not args.force:
                continue
            planned.append((phrase, lang, target))

    total = len(phrases) * len(packs)
    print(f"proxy      : {args.proxy}")
    print(f"cards      : {len(phrases)} phrases x {len(packs)} languages = {total} files")
    print(f"to generate: {len(planned)} (the rest are cached)")
    if not planned:
        print("nothing to do")
        return 0
    if args.dry_run:
        for phrase, lang, target in planned:
            print(f"  would write {target.name}")
        return 0

    made = 0
    for index, (phrase, lang, target) in enumerate(planned, start=1):
        pack = next(entry for entry in packs if entry["id"] == lang)
        language_code, speaker = pack["code"], pack["speaker"]
        text = phrase["texts"][lang]
        if index > 1:
            time.sleep(MIN_INTERVAL_SECONDS)
        try:
            audio = synthesize(args.proxy, text, language_code, speaker)
        except urllib.error.HTTPError as exc:
            detail = exc.read().decode("utf-8", "replace")[:200]
            print(f"FAILED {target.name}: HTTP {exc.code} {detail}", file=sys.stderr)
            return 1
        except Exception as exc:  # noqa: BLE001 - report, do not guess
            print(f"FAILED {target.name}: {type(exc).__name__}: {exc}", file=sys.stderr)
            return 1

        if not audio:
            print(f"FAILED {target.name}: empty response", file=sys.stderr)
            return 1

        target.write_bytes(audio)
        made += 1
        print(f"[{index}/{len(planned)}] {target.name:32} {len(audio):>7} bytes")

    print(f"generated {made} file(s) into {OUT_DIR}")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
