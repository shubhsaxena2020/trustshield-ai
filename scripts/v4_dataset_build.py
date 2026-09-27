"""Build the v4 development dataset — REAL-WORLD DATA EXPANSION, DEVELOPMENT DATA ONLY.

Combines the existing v3 train+validation (already dev data, never spent) with every row of the public, licensed,
already-audited SMS corpora (`datasets/processed/public/*.jsonl`) that v3's train/validation did not already use. Those corpora
are real-world messages (not synthetic) with documented provenance and license in docs/DATASET_SOURCES.md; they were never part
of the v1 test split or the v2 holdout. The Mendeley financial-scams and reportsmishing/Smishing-Dataset-IMC25 corpora are
explicitly reserved for the sealed v2 holdout per docs/DATASET_SOURCES.md and are refused here even though they are not literally
inside `datasets/holdout/`.

This script reads ONLY the paths in ALLOWED_INPUTS. Any other path — in particular anything under datasets/holdout/, any
test.jsonl, or the two reserved-for-v2 corpora by name — raises SystemExit(3), mirroring services/../_v2_spent_guard.py's
fail-closed posture for a script that is not itself part of that guard's registry.

Leakage control: rows are grouped into "template families" by a normalized key (digits, amounts, phone-like numbers and URLs
folded to placeholders) so that near-duplicate template variants ("Your OTP is 123456" / "Your OTP is 987654") cannot land in
different splits. Splitting is by GROUP, not by row, with a deterministic seed; no group spans TRAIN/DEV/CALIBRATION.

Output: datasets/processed/trustshield-text-v4-dev/{train,dev,calibration}.jsonl + manifest.json (source counts, real/synthetic
counts, group counts, SHA-256 of each output file) + leakage_report.md.
"""
from __future__ import annotations

import hashlib
import json
import re
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
OUT = ROOT / "datasets" / "processed" / "trustshield-text-v4-dev"
SEED = 20260927

ALLOWED_INPUTS = {
    ROOT / "datasets" / "processed" / "trustshield-text-v3" / "train.jsonl",
    ROOT / "datasets" / "processed" / "trustshield-text-v3" / "validation.jsonl",
    ROOT / "datasets" / "processed" / "public" / "india_spam_sms.jsonl",
    ROOT / "datasets" / "processed" / "public" / "ucI_sms_spam.jsonl",
}
REFUSED_NAME_FRAGMENTS = ("holdout", "test.jsonl", "mendeley", "smishing-dataset-imc25", "reportsmishing")


def load(path: Path) -> list[dict]:
    resolved = path.resolve()
    if any(frag in str(resolved).lower() for frag in REFUSED_NAME_FRAGMENTS) or resolved not in {p.resolve() for p in ALLOWED_INPUTS}:
        raise SystemExit(f"REFUSED: v4 dataset build reads only the whitelisted dev/public files, not {path}")
    return [json.loads(line) for line in path.read_text(encoding="utf-8").splitlines() if line.strip()]


_DIGITS = re.compile(r"\d")
_URL = re.compile(r"(https?://\S+|www\.\S+|\b[a-z0-9-]+\.(?:com|in|xyz|top|link|info|org|net)\b\S*)", re.I)
_PHONE = re.compile(r"\b\d{10}\b")


def template_key(text: str) -> str:
    """Normalizes a message to its 'template family': digits, amounts, phone numbers and URLs become placeholders."""
    t = text.lower().strip()
    t = _URL.sub("<url>", t)
    t = _PHONE.sub("<phone>", t)
    t = _DIGITS.sub("#", t)
    t = re.sub(r"\s+", " ", t)
    return t


def group_hash(key: str) -> int:
    return int(hashlib.sha256(f"{SEED}:{key}".encode()).hexdigest(), 16)


def sha256_file(path: Path) -> str:
    return hashlib.sha256(path.read_bytes()).hexdigest()


def main() -> int:
    v3_ids: set[str] = set()
    dev_rows: list[dict] = []
    for name in ("train.jsonl", "validation.jsonl"):
        rows = load(ROOT / "datasets" / "processed" / "trustshield-text-v3" / name)
        for r in rows:
            v3_ids.add(r["id"])
            r["v4_origin"] = "v3_dev_carryover"
        dev_rows += rows

    new_public_rows: list[dict] = []
    for name in ("india_spam_sms.jsonl", "ucI_sms_spam.jsonl"):
        for r in load(ROOT / "datasets" / "processed" / "public" / name):
            if r["id"] not in v3_ids:
                r["v4_origin"] = "public_unused_by_v3"
                r.setdefault("synthetic", False)
                new_public_rows.append(r)

    all_rows = dev_rows + new_public_rows
    for r in all_rows:
        r["template_family"] = template_key(r["text"])

    groups: dict[str, list[dict]] = {}
    for r in all_rows:
        groups.setdefault(r["template_family"], []).append(r)

    split_names = ("train", "dev", "calibration")
    buckets: dict[str, list[dict]] = {s: [] for s in split_names}
    for key, rows in groups.items():
        h = group_hash(key) % 100
        split = "train" if h < 70 else "dev" if h < 85 else "calibration"
        buckets[split] += rows

    OUT.mkdir(parents=True, exist_ok=True)
    manifest = {
        "seed": SEED, "v3_dev_carryover_rows": len(dev_rows), "new_public_rows_added": len(new_public_rows),
        "total_rows": len(all_rows), "template_groups": len(groups), "splits": {}, "excluded_by_name": list(REFUSED_NAME_FRAGMENTS),
        "note": "development data only; never evaluated as a promotion decision; v1 test split and v2 holdout never read",
    }
    for split in split_names:
        rows = buckets[split]
        path = OUT / f"{split}.jsonl"
        path.write_text("\n".join(json.dumps(r, ensure_ascii=False) for r in rows) + "\n", encoding="utf-8")
        by_source = {}
        for r in rows:
            by_source[r.get("source_name", "unknown")] = by_source.get(r.get("source_name", "unknown"), 0) + 1
        manifest["splits"][split] = {
            "rows": len(rows), "positives": sum(r["binary_label"] == "malicious_or_fraudulent" for r in rows),
            "real": sum(not r.get("synthetic") for r in rows), "synthetic": sum(bool(r.get("synthetic")) for r in rows),
            "by_source": by_source, "sha256": sha256_file(path),
        }
    (OUT / "manifest.json").write_text(json.dumps(manifest, indent=2), encoding="utf-8")

    report = ["# v4 development dataset: leakage report\n",
              f"Template families: {len(groups)}. No family spans TRAIN/DEV/CALIBRATION (grouped split, seed {SEED}).\n",
              f"Rows carried over from v3 train+validation (already dev, never spent): {len(dev_rows)}.\n",
              f"New real-world rows added from public/licensed corpora, previously unused by v3: {len(new_public_rows)}.\n",
              "\n## Split sizes\n"]
    for split in split_names:
        m = manifest["splits"][split]
        report.append(f"- **{split}**: {m['rows']} rows, {m['positives']} fraud/malicious, real={m['real']} synthetic={m['synthetic']}, sha256={m['sha256'][:16]}...\n")
    (OUT / "leakage_report.md").write_text("".join(report), encoding="utf-8")
    print(json.dumps(manifest["splits"], indent=2))
    print(f"wrote {OUT}")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
