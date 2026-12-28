#!/usr/bin/env python3
"""M1 static checks for Saigai.

The Android SDK is not required. These checks cover the M1 acceptance criteria that
can be verified without a device:

  * the phrase catalog is well formed, unique, bilingual, and covers all four categories
  * every UI string exists in both values/ and values-ta/ with the same keys
  * every R.string.<name> used from Kotlin is defined
  * the manifest declares CAMERA, INTERNET and RECORD_AUDIO, and strips
    ACCESS_NETWORK_STATE (v1.1: INTERNET is used only for the Saigai proxy, never
    for camera data)
  * resources and the manifest are well-formed XML

They do NOT prove the app builds, that Tamil glyphs shape correctly on a device, or
that TTS voices exist. Those are device checks and are listed in docs/guides/BUILD_AND_RUN.md.

Usage: python scripts/check_m1.py
Exit code 0 = all checks pass, 1 = at least one check failed.
"""

from __future__ import annotations

import json
import re
import sys
import xml.etree.ElementTree as ET
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
RES = ROOT / "app" / "src" / "main" / "res"
ASSETS_AUDIO = ROOT / "app" / "src" / "main" / "assets" / "audio"
ASSETS_SIGNS = ROOT / "app" / "src" / "main" / "assets" / "signs.json"
CATALOG = RES / "raw" / "phrases.json"
STRINGS_EN = RES / "values" / "strings.xml"
STRINGS_TA = RES / "values-ta" / "strings.xml"
PACKS = RES / "raw" / "packs.json"
LOCALES = {
    "ta": (RES / "values-ta" / "strings.xml", re.compile(r"[\u0B80-\u0BFF]"), "Tamil"),
    "hi": (RES / "values-hi" / "strings.xml", re.compile(r"[\u0900-\u097F]"), "Devanagari"),
    "kn": (RES / "values-kn" / "strings.xml", re.compile(r"[\u0C80-\u0CFF]"), "Kannada"),
    "te": (RES / "values-te" / "strings.xml", re.compile(r"[\u0C00-\u0C7F]"), "Telugu"),
    "ml": (RES / "values-ml" / "strings.xml", re.compile(r"[\u0D00-\u0D7F]"), "Malayalam"),
    "bn": (RES / "values-bn" / "strings.xml", re.compile(r"[\u0980-\u09FF]"), "Bengali"),
    "mr": (RES / "values-mr" / "strings.xml", re.compile(r"[\u0900-\u097F]"), "Devanagari"),
    "gu": (RES / "values-gu" / "strings.xml", re.compile(r"[\u0A80-\u0AFF]"), "Gujarati"),
    "pa": (RES / "values-pa" / "strings.xml", re.compile(r"[\u0A00-\u0A7F]"), "Gurmukhi"),
    "od": (RES / "values-od" / "strings.xml", re.compile(r"[\u0B00-\u0B7F]"), "Odia"),
}
MANIFEST = ROOT / "app" / "src" / "main" / "AndroidManifest.xml"
KOTLIN_DIR = ROOT / "app" / "src" / "main" / "java"
MERGED_MANIFESTS = sorted(
    (ROOT / "app" / "build" / "intermediates" / "merged_manifests").glob("*/*/*/AndroidManifest.xml")
)
ANDROID_NS = "{http://schemas.android.com/apk/res/android}"
TOOLS_NS = "{http://schemas.android.com/tools}"
BANNED_PERMISSIONS = {
    "android.permission.ACCESS_NETWORK_STATE": "only direct ConnectivityManager use needs it; nothing may probe the network",
    "com.google.android.gms.permission.AD_ID": "no advertising ID, ever",
}

# v1.1: INTERNET moved from banned to required when the proxy landed (M2).
# It is asserted present rather than ignored so a future removal is a deliberate
# edit with a design-note change, not an accident.
# M3: RECORD_AUDIO moved here for the same reason, when staff speech landed.
REQUIRED_PERMISSIONS = {
    "android.permission.CAMERA": "sign capture (M6) and the Live Bridge screen",
    "android.permission.INTERNET": "staff speech and replies go through the Saigai proxy",
    "android.permission.RECORD_AUDIO": "M3 hold-to-speak transcribes staff speech",
}

CATEGORIES = {"hospital", "bank", "emergency", "general"}
TAMIL_RANGE = re.compile(r"[\u0B80-\u0BFF]")
PACK_IDS: list[str] = []
FAILURES: list[str] = []


def fail(message: str) -> None:
    FAILURES.append(message)


def check(condition: bool, message: str) -> None:
    if not condition:
        fail(message)


def load_strings(path: Path) -> dict[str, str]:
    tree = ET.parse(path)
    return {
        element.attrib["name"]: (element.text or "")
        for element in tree.getroot().findall("string")
    }


def check_xml() -> None:
    for path in [STRINGS_EN, *(path for path, _, _ in LOCALES.values()), MANIFEST]:
        try:
            ET.parse(path)
        except ET.ParseError as error:
            fail(f"{path.relative_to(ROOT)}: not well-formed XML: {error}")


def check_string_parity() -> None:
    """Every language pack must define exactly the same screen-text keys.

    A pack missing a key silently falls back to English mid-screen, which is worse
    than not shipping the language, so parity is enforced rather than assumed.
    """
    en = load_strings(STRINGS_EN)

    for pack_id, (path, script, name) in LOCALES.items():
        if not path.is_file():
            fail(f"values-{pack_id}/strings.xml is missing")
            continue
        localized = load_strings(path)
        only_en = sorted(set(en) - set(localized))
        only_local = sorted(set(localized) - set(en))
        check(not only_en, f"values-{pack_id}: strings missing vs values/: {only_en}")
        check(not only_local, f"values-{pack_id}: strings not present in values/: {only_local}")

        for key, value in localized.items():
            if key == "app_name":
                continue
            check(
                bool(script.search(value)),
                f"values-{pack_id} string '{key}' has no {name} script: {value!r}",
            )
            check(
                value.replace("%1$s", "").replace("%1$d", "").strip() != "",
                f"values-{pack_id} string '{key}' is only a placeholder",
            )
            if key == "hand_model_missing":
                # Machine translation once turned 'hand_landmarker.task' into a
                # translated filename; the string must keep the real asset path.
                check(
                    "assets/hand_landmarker.task" in value,
                    f"values-{pack_id} hand_model_missing must name assets/hand_landmarker.task: {value!r}",
                )


def check_packs() -> list[dict]:
    raw = json.loads(PACKS.read_text(encoding="utf-8"))
    packs = raw.get("packs", [])
    check(raw.get("version") == 1, f"packs.json version is {raw.get('version')}, expected 1")
    check(len(packs) >= 2, "need at least two language packs")

    ids = [entry.get("id", "") for entry in packs]
    check(len(ids) == len(set(ids)), f"duplicate pack ids: {ids}")

    codes = [entry.get("code", "") for entry in packs]
    check(len(codes) == len(set(codes)), f"duplicate pack codes: {codes}")

    speakers = [entry.get("speaker", "") for entry in packs]
    check(len(speakers) == len(set(speakers)), f"duplicate speakers: {speakers}")

    for entry in packs:
        pack_id = entry.get("id", "")
        check(bool(re.fullmatch(r"[a-z]{2}", pack_id)), f"pack id not a 2-letter code: {pack_id!r}")
        check(
            entry.get("code", "").startswith(f"{pack_id}-"),
            f"{pack_id}: code {entry.get('code')!r} does not match the pack id",
        )
        check(bool(entry.get("label", "").strip()), f"{pack_id}: empty label")
        check(bool(entry.get("speaker", "").strip()), f"{pack_id}: empty speaker")
    return packs


def check_catalog() -> list[dict]:
    raw = json.loads(CATALOG.read_text(encoding="utf-8"))
    phrases = raw.get("phrases", [])
    check(raw.get("version") == 2, f"phrases.json version is {raw.get('version')}, expected 2")
    check(
        15 <= len(phrases) <= 20,
        f"phrase count {len(phrases)} is outside the 15-20 scope of design doc §3",
    )
    check(
        raw.get("review_status", "").startswith("pending"),
        "review_status must stay 'pending...' until M0 sign-off lands",
    )

    seen: dict[str, int] = {}
    counts = {category: 0 for category in CATEGORIES}
    for entry in phrases:
        key = entry.get("id", "")
        seen[key] = seen.get(key, 0) + 1
        check(bool(re.fullmatch(r"[a-z0-9]+(-[a-z0-9]+)*", key)), f"phrase id not kebab-case: {key!r}")
        category = entry.get("category")
        check(category in CATEGORIES, f"{key}: unknown category {category!r}")
        if category in counts:
            counts[category] += 1
        texts = entry.get("texts", {})
        check(bool(texts), f"{key}: no texts")
        for pack_id in PACK_IDS:
            check(
                bool(str(texts.get(pack_id, "")).strip()),
                f"{key}: no wording for pack '{pack_id}'",
            )
        check(
            bool(TAMIL_RANGE.search(texts.get("ta", ""))),
            f"{key}: 'ta' contains no Tamil characters: {texts.get('ta')!r}",
        )
        check(
            not TAMIL_RANGE.search(texts.get("en", "")),
            f"{key}: 'en' contains Tamil characters: {texts.get('en')!r}",
        )
    duplicates = sorted(key for key, count in seen.items() if count > 1)
    check(not duplicates, f"duplicate phrase ids: {duplicates}")

    empty = sorted(category for category, count in counts.items() if count == 0)
    check(not empty, f"categories with no phrases: {empty}")
    return phrases


def check_string_references() -> None:
    defined = set(load_strings(STRINGS_EN))
    referenced: set[str] = set()
    for source in KOTLIN_DIR.rglob("*.kt"):
        referenced.update(re.findall(r"R\.string\.([a-z0-9_]+)", source.read_text(encoding="utf-8")))
    missing = sorted(referenced - defined)
    check(not missing, f"R.string references with no definition: {missing}")

    unused = sorted(defined - referenced)
    if unused:
        print(f"note: defined but unreferenced strings: {unused}")


def check_manifest() -> None:
    text = MANIFEST.read_text(encoding="utf-8")
    permissions = manifest_permissions(MANIFEST)
    for permission, reason in REQUIRED_PERMISSIONS.items():
        check(
            permission in permissions,
            f"manifest must declare {permission}: {reason}",
        )
    check(
        "com.google.android.gms.permission.AD_ID" not in permissions,
        "manifest must not declare the advertising ID permission",
    )
    check(
        'android:required="false"' in text and "camera.any" in text,
        "camera hardware must stay optional so Quick Cards works on camera-less devices",
    )


def manifest_permissions(path: Path) -> set[str]:
    """Permissions a manifest actually grants.

    Elements carrying tools:node="remove" are directives to strip a permission a
    dependency merged in — they mean the opposite of granted, so they are skipped.
    """
    tree = ET.parse(path)
    return {
        element.attrib.get(f"{ANDROID_NS}name")
        for element in tree.getroot().findall("uses-permission")
        if element.attrib.get(f"{TOOLS_NS}node") != "remove"
    }


def check_merged_manifest() -> None:
    """Check the *merged* manifest produced by a build.

    The source manifest cannot catch a permission that a dependency merges in.
    MediaPipe did exactly that: it silently added INTERNET and ACCESS_NETWORK_STATE
    through Firebase datatransport, and the app kept claiming to be offline while
    holding a network permission. Only runs when a build output exists.
    """
    if not MERGED_MANIFESTS:
        print("note: no merged manifest yet, run ./build-debug.sh to enable that check")
        return
    for manifest in MERGED_MANIFESTS:
        permissions = manifest_permissions(manifest)
        variant = manifest.parent.name
        for permission, reason in BANNED_PERMISSIONS.items():
            check(
                permission not in permissions,
                f"merged manifest ({variant}) declares {permission}: {reason}",
            )
        for permission, reason in REQUIRED_PERMISSIONS.items():
            check(
                permission in permissions,
                f"merged manifest ({variant}) must declare {permission}: {reason}",
            )


def check_card_audio(phrases: list[dict]) -> None:
    """Every Quick Card must ship a Tamil and an English clip.

    M2 bundles Sarvam bulbul:v4-flash audio so cards speak with the radio off and
    on devices with no Tamil voice pack. A missing clip silently degrades a card
    to device TTS, so it is checked rather than assumed.
    """
    if not ASSETS_AUDIO.is_dir():
        fail("no bundled card audio: run python scripts/generate_card_audio.py")
        return

    missing: list[str] = []
    empty: list[str] = []
    for phrase in phrases:
        base = str(phrase.get("id", "")).replace("-", "_")
        for lang in PACK_IDS:
            path = ASSETS_AUDIO / f"{base}_{lang}.mp3"
            if not path.is_file():
                missing.append(path.name)
            elif path.stat().st_size == 0:
                empty.append(path.name)

    check(not missing, f"missing bundled card audio: {sorted(missing)[:8]}")
    check(not empty, f"empty bundled card audio: {sorted(empty)[:8]}")
    if not missing and not empty:
        print("card audio: " + str(len(phrases) * len(PACK_IDS)) + " clips bundled for packs " + ", ".join(PACK_IDS))


def check_sign_baseline(phrases: list[dict]) -> None:
    """Validate the bundled sign-sample baseline (assets/signs.json).

    The baseline is 3 recorded signs so a fresh install can recognise something.
    A sample whose landmarks are not wrist-relative and unit-radius would never
    match live frames, so the shape is checked rather than trusted.
    """
    if not ASSETS_SIGNS.is_file():
        fail("no bundled sign baseline: app/src/main/assets/signs.json missing")
        return
    try:
        raw = json.loads(ASSETS_SIGNS.read_text(encoding="utf-8"))
    except json.JSONDecodeError as error:
        fail(f"assets/signs.json is not valid JSON: {error}")
        return

    check(raw.get("version") == 1, f"signs.json version is {raw.get('version')}, expected 1")
    check(
        str(raw.get("review_status", "")).startswith("recorded-in-app"),
        "signs.json review_status must stay honest (recorded-in-app-...)",
    )
    samples = raw.get("samples")
    check(isinstance(samples, list) and len(samples) > 0, "signs.json has no samples")
    if not isinstance(samples, list):
        return

    phrase_ids = {phrase.get("id") for phrase in phrases}
    bad_labels: list[str] = []
    bad_features: list[str] = []
    for index, sample in enumerate(samples):
        if not isinstance(sample, dict):
            bad_features.append(f"sample {index}: not an object")
            continue
        label = sample.get("label")
        if label not in phrase_ids:
            bad_labels.append(f"sample {index}: {label!r}")
        features = sample.get("features")
        if not isinstance(features, list) or len(features) != 42:
            bad_features.append(f"sample {index}: features length "
                                f"{len(features) if isinstance(features, list) else 'missing'}")
            continue
        if abs(features[0]) > 1e-4 or abs(features[1]) > 1e-4:
            bad_features.append(f"sample {index}: wrist not at origin")
            continue
        radius = max(
            (features[i * 2] ** 2 + features[i * 2 + 1] ** 2) ** 0.5 for i in range(21)
        )
        if abs(radius - 1.0) > 1e-3:
            bad_features.append(f"sample {index}: hand radius {radius:.4f} is not 1")

    check(not bad_labels, f"signs.json labels not in the phrase catalog: {bad_labels[:5]}")
    check(not bad_features, f"signs.json has malformed features: {bad_features[:5]}")
    if not bad_labels and not bad_features:
        labels = sorted({sample["label"] for sample in samples})
        print(f"sign baseline: {len(samples)} samples across {len(labels)} signs: {', '.join(labels)}")


def main() -> int:
    global PACK_IDS
    PACK_IDS = [entry["id"] for entry in json.loads(PACKS.read_text(encoding="utf-8"))["packs"]]
    check_xml()
    check_packs()
    check_string_parity()
    phrases = check_catalog()
    check_card_audio(phrases)
    check_sign_baseline(phrases)
    check_string_references()
    check_manifest()
    check_merged_manifest()

    print(f"phrase catalog: {len(phrases)} phrases, packs: {', '.join(PACK_IDS)}")
    for category in sorted(CATEGORIES):
        count = sum(1 for phrase in phrases if phrase.get("category") == category)
        print(f"  {category:10} {count}")

    if FAILURES:
        print(f"\nFAILED ({len(FAILURES)}):")
        for failure in FAILURES:
            print(f"  - {failure}")
        return 1
    print("\nOK: M1 static checks passed")
    return 0


if __name__ == "__main__":
    sys.exit(main())
