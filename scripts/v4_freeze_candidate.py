"""Freeze the v4 release candidate as an artifact + manifest. Never touches v3 or any active model path.

The artifact is written under models/candidates/ — a directory the production TextClassifier never resolves paths into
(it only ever reads models/trained/<model_name>.joblib via models/metadata/<model_name>.json) — so this script cannot make the
candidate the default even by accident. Trains on train.jsonl ONLY (train+dev combined is intentionally NOT done here, so the
dev numbers already reported in artifacts/v4_dev/v2_results.json remain a fair held-out comparison of this exact artifact).
"""
from __future__ import annotations

import hashlib
import json
import platform
import subprocess
import sys
from datetime import datetime, timezone
from pathlib import Path

import joblib
import sklearn
from sklearn.calibration import CalibratedClassifierCV
from sklearn.feature_extraction.text import TfidfVectorizer
from sklearn.pipeline import FeatureUnion, Pipeline
from sklearn.svm import LinearSVC

ROOT = Path(__file__).resolve().parents[1]
DATA = ROOT / "datasets" / "processed" / "trustshield-text-v4-dev"
OUT_DIR = ROOT / "models" / "candidates" / "trustshield_text_v4_rc1"
NAME = "trustshield_text_v4_rc1"
SEED = 20260927
POSITIVE = "malicious_or_fraudulent"
# Calibration curve on datasets/processed/trustshield-text-v4-dev/calibration.jsonl favoured 0.5 for balanced recall/specificity
# (see artifacts/v4_dev/v2_results.json "calibration_at_0.5"); NOT the production v3 threshold, which stays 0.16 and untouched.
THRESHOLD_CANDIDATE = 0.5


def sha256_bytes(data: bytes) -> str:
    return hashlib.sha256(data).hexdigest()


def git_commit() -> str:
    try:
        return subprocess.check_output(["git", "rev-parse", "HEAD"], cwd=ROOT, text=True).strip()
    except Exception:
        return "unknown"


def main() -> int:
    if not DATA.exists():
        raise SystemExit("v4 dev dataset not built; run scripts/v4_dataset_build.py first")
    train = [json.loads(line) for line in (DATA / "train.jsonl").read_text(encoding="utf-8").splitlines() if line.strip()]
    x = [r["text"] for r in train]
    y = [1 if r["binary_label"] == POSITIVE else 0 for r in train]

    word = TfidfVectorizer(ngram_range=(1, 2), min_df=2, sublinear_tf=True, lowercase=True)
    char = TfidfVectorizer(analyzer="char_wb", ngram_range=(3, 5), min_df=2, sublinear_tf=True, lowercase=True)
    model = Pipeline([("f", FeatureUnion([("w", word), ("c", char)])),
                      ("m", CalibratedClassifierCV(LinearSVC(C=1.0, class_weight="balanced", random_state=SEED), method="sigmoid", cv=5))])
    model.fit(x, y)

    OUT_DIR.mkdir(parents=True, exist_ok=True)
    artifact_path = OUT_DIR / f"{NAME}.joblib"
    joblib.dump(model, artifact_path)
    artifact_hash = sha256_bytes(artifact_path.read_bytes())

    train_manifest = json.loads((DATA / "manifest.json").read_text(encoding="utf-8"))
    manifest = {
        "model_name": NAME, "status": "release_candidate_not_default_not_deployed",
        "artifact_filename": f"{NAME}.joblib", "artifact_sha256": artifact_hash,
        "architecture": "word(1,2)+char_wb(3,5) TF-IDF FeatureUnion -> LinearSVC, sigmoid-calibrated (CalibratedClassifierCV cv=5)",
        "threshold_candidate": THRESHOLD_CANDIDATE, "threshold_note": "NOT the production v3 threshold (0.16, untouched)",
        "python_version": sys.version, "platform": platform.platform(), "sklearn_version": sklearn.__version__,
        "source_commit": git_commit(), "training_seed": SEED, "created_at": datetime.now(timezone.utc).isoformat(),
        "dataset_manifest_sha256": sha256_bytes((DATA / "manifest.json").read_bytes()),
        "dataset_provenance": {"v4_dev_manifest": train_manifest, "policy": "docs/V4_MODEL_SELECTION_POLICY.md"},
        "development_metrics_source": "artifacts/v4_dev/v2_results.json (dev split, this exact architecture)",
        "final_holdout_status": "NOT EVALUATED — no v4 sealed holdout exists yet (docs/V4_FINAL_HOLDOUT_PROTOCOL.md)",
        "known_limitation": "leave-one-source-out recall collapses for india_spam_sms (0.0) and drops materially for "
                            "ucI_sms_spam (0.72) — see docs/V4_MODEL_CARD.md; this candidate has not demonstrated "
                            "source-robust fraud-semantic learning and should not be treated as a promotion-ready model.",
    }
    (OUT_DIR / f"{NAME}_manifest.json").write_text(json.dumps(manifest, indent=2), encoding="utf-8")
    print(f"wrote {artifact_path} ({artifact_path.stat().st_size} bytes, sha256={artifact_hash[:16]}...)")
    print(f"wrote {OUT_DIR / f'{NAME}_manifest.json'}")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
