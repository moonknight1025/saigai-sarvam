#!/usr/bin/env python3
"""Leave-one-out evaluation of the sign classifier (M6).

Mirrors app/.../sign/SignClassifier.kt: mean-squared-error distance over the 42
normalised landmark floats, k=3 majority vote, unknown gate at 0.02.

Why leave-one-out: there are tens of samples per sign, not thousands. Holding each
sample out and asking the classifier to name it from the rest is the only honest
accuracy number this data supports — a train/test split on 33 samples is noise.

Usage: python scripts/eval_signs.py [path/to/signs.json]
Default path: app/src/main/assets/signs.json
Exit code 1 = at least one sample is misclassified or rejected.
"""

from __future__ import annotations

import collections
import itertools
import json
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
DEFAULT = ROOT / "app" / "src" / "main" / "assets" / "signs.json"
NEIGHBOURS = 3
THRESHOLD = 0.02


def distance(a: list[float], b: list[float]) -> float:
    return sum((x - y) ** 2 for x, y in zip(a, b)) / len(a)


def classify(samples: list[dict], features: list[float]) -> tuple[str | None, float]:
    nearest = sorted((distance(features, s["features"]), s["label"]) for s in samples)[:NEIGHBOURS]
    best_distance, best_label = nearest[0]
    if best_distance > THRESHOLD:
        return None, best_distance
    counts = collections.Counter(label for _, label in nearest)
    return counts.most_common(1)[0][0], best_distance


def main() -> int:
    path = Path(sys.argv[1]) if len(sys.argv) > 1 else DEFAULT
    if not path.is_file():
        print(f"not found: {path}", file=sys.stderr)
        return 1
    raw = json.loads(path.read_text(encoding="utf-8"))
    samples = raw.get("samples", [])
    if not samples:
        print(f"no samples in {path}", file=sys.stderr)
        return 1

    counts = collections.Counter(s["label"] for s in samples)
    print(f"baseline: {len(samples)} samples: "
          + ", ".join(f"{label} {count}" for label, count in sorted(counts.items())))
    print(f"review_status: {raw.get('review_status', 'missing')}")

    correct = rejected = wrong = 0
    failures: list[str] = []
    for index, sample in enumerate(samples):
        train = samples[:index] + samples[index + 1 :]
        prediction, dist = classify(train, sample["features"])
        if prediction is None:
            rejected += 1
            failures.append(f"sample {index} {sample['label']}: rejected (mse {dist:.4f})")
        elif prediction == sample["label"]:
            correct += 1
        else:
            wrong += 1
            failures.append(f"sample {index} {sample['label']}: named {prediction} (mse {dist:.4f})")

    total = len(samples)
    print(f"leave-one-out: {correct}/{total} correct, {rejected} rejected, {wrong} wrong "
          f"({100 * correct / total:.1f}%)")

    same: list[float] = []
    other: list[float] = []
    for index, sample in enumerate(samples):
        train = samples[:index] + samples[index + 1 :]
        same.append(min(distance(sample["features"], s["features"])
                        for s in train if s["label"] == sample["label"]))
        other.append(min(distance(sample["features"], s["features"])
                         for s in train if s["label"] != sample["label"]))
    print(f"nearest same-sign mse: max {max(same):.4f} (gate {THRESHOLD})")
    print(f"nearest other-sign mse: min {min(other):.4f}")

    print("threshold sweep (correct/rejected/wrong):")
    for threshold in (0.010, 0.015, 0.020, 0.025, 0.030, 0.040):
        ok = rej = bad = 0
        for index, sample in enumerate(samples):
            train = samples[:index] + samples[index + 1 :]
            nearest = sorted((distance(sample["features"], s["features"]), s["label"]) for s in train)[:NEIGHBOURS]
            if nearest[0][0] > threshold:
                rej += 1
                continue
            winner = collections.Counter(label for _, label in nearest).most_common(1)[0][0]
            if winner == sample["label"]:
                ok += 1
            else:
                bad += 1
        print(f"  {threshold:.3f}: {ok}/{rej}/{bad}")

    by_label: dict[str, list[list[float]]] = collections.defaultdict(list)
    for sample in samples:
        by_label[sample["label"]].append(sample["features"])
    for (label_a, a), (label_b, b) in itertools.combinations(by_label.items(), 2):
        closest = min(distance(x, y) for x in a for y in b)
        print(f"  {label_a} vs {label_b}: closest pair mse {closest:.4f}")

    if failures:
        print("\nFAILED:")
        for failure in failures:
            print(f"  - {failure}")
        return 1
    print("\nOK: every held-out sample is named correctly")
    return 0


if __name__ == "__main__":
    sys.exit(main())
