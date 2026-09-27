"""v4 candidate benchmark on the NEW v4 development splits (train/dev/calibration) — DEVELOPMENT DATA ONLY.

Reads only datasets/processed/trustshield-text-v4-dev/{train,dev,calibration}.jsonl (built by v4_dataset_build.py, itself
restricted to non-spent, non-v2-reserved sources). Never reads v1's test split or the v2 holdout. Fits candidates on train,
compares architectures on dev, calibrates the decision threshold on calibration, and reports per-source, per-category,
real-vs-synthetic and leave-one-source-out slices. This is a baseline reproduction plus a small, disciplined set of candidates —
not a hyperparameter search — per docs/V4_MODEL_SELECTION_POLICY.md. It selects nothing for production; see that policy.

Usage: python scripts/v4_benchmark_v2.py [--out artifacts/v4_dev/v2_results.json]
"""
from __future__ import annotations

import argparse
import json
import time
from pathlib import Path

import numpy as np
from sklearn.calibration import CalibratedClassifierCV
from sklearn.feature_extraction.text import TfidfVectorizer
from sklearn.metrics import average_precision_score, roc_auc_score
from sklearn.pipeline import FeatureUnion, Pipeline
from sklearn.svm import LinearSVC

ROOT = Path(__file__).resolve().parents[1]
DATA = ROOT / "datasets" / "processed" / "trustshield-text-v4-dev"
ALLOWED = {"train.jsonl", "dev.jsonl", "calibration.jsonl"}
POSITIVE = "malicious_or_fraudulent"
SEED = 20260927
MIN_LOSO_POSITIVES = 20  # a held-out slice with fewer positives cannot produce a statistically meaningful recall estimate


def load(name: str) -> list[dict]:
    if name not in ALLOWED:
        raise SystemExit(f"REFUSED: v4 benchmark reads only {sorted(ALLOWED)}, not {name!r}")
    return [json.loads(line) for line in (DATA / name).read_text(encoding="utf-8").splitlines() if line.strip()]


def word():
    return TfidfVectorizer(ngram_range=(1, 2), min_df=2, sublinear_tf=True, lowercase=True)


def char():
    return TfidfVectorizer(analyzer="char_wb", ngram_range=(3, 5), min_df=2, sublinear_tf=True, lowercase=True)


def svc():
    return LinearSVC(C=1.0, class_weight="balanced", random_state=SEED)


CANDIDATES = {
    "word_tfidf_svc": lambda: Pipeline([("f", word()), ("m", svc())]),
    "char_tfidf_svc": lambda: Pipeline([("f", char()), ("m", svc())]),
    "word_char_svc": lambda: Pipeline([("f", FeatureUnion([("w", word()), ("c", char())])), ("m", svc())]),
    "word_char_svc_calibrated": lambda: Pipeline([("f", FeatureUnion([("w", word()), ("c", char())])),
                                                  ("m", CalibratedClassifierCV(svc(), method="sigmoid", cv=5))]),
}


def score_metrics(y: np.ndarray, pred: np.ndarray, score: np.ndarray | None) -> dict:
    tp = int(((y == 1) & (pred == 1)).sum()); fn = int(((y == 1) & (pred == 0)).sum())
    tn = int(((y == 0) & (pred == 0)).sum()); fp = int(((y == 0) & (pred == 1)).sum())
    rec = tp / (tp + fn) if tp + fn else None
    spec = tn / (tn + fp) if tn + fp else None
    prec = tp / (tp + fp) if tp + fp else None
    f1 = 2 * prec * rec / (prec + rec) if prec and rec else None
    r = lambda v: None if v is None else round(v, 4)  # noqa: E731
    out = {"n": int(len(y)), "positives": int(y.sum()), "tp": tp, "fn": fn, "tn": tn, "fp": fp,
           "recall": r(rec), "specificity": r(spec), "precision": r(prec), "f1": r(f1)}
    if score is not None and len(set(y.tolist())) == 2:
        out["roc_auc"] = r(float(roc_auc_score(y, score)))
        out["pr_auc"] = r(float(average_precision_score(y, score)))
    return out


def by_slice(rows: list[dict], y: np.ndarray, pred: np.ndarray, score: np.ndarray, key) -> dict:
    slices: dict[str, list[int]] = {}
    for i, r in enumerate(rows):
        slices.setdefault(key(r), []).append(i)
    return {name: score_metrics(y[idx], pred[idx], score[idx]) for name, idx in slices.items() if len(idx) >= 15}


def main() -> int:
    ap = argparse.ArgumentParser()
    ap.add_argument("--out", default=str(ROOT / "artifacts" / "v4_dev" / "v2_results.json"))
    args = ap.parse_args()
    train, dev, calib = load("train.jsonl"), load("dev.jsonl"), load("calibration.jsonl")
    xt, yt = [r["text"] for r in train], np.array([r["binary_label"] == POSITIVE for r in train], dtype=int)
    xd, yd = [r["text"] for r in dev], np.array([r["binary_label"] == POSITIVE for r in dev], dtype=int)
    xc, yc = [r["text"] for r in calib], np.array([r["binary_label"] == POSITIVE for r in calib], dtype=int)
    synth_d = np.array([bool(r.get("synthetic")) for r in dev])

    report: dict = {"protocol": "fit on train, compare on dev, calibrate threshold on calibration; development data only, no holdout read",
                    "sizes": {"train": len(train), "dev": len(dev), "calibration": len(calib)}, "candidates": {}}
    for name, build in CANDIDATES.items():
        t0 = time.perf_counter()
        model = build().fit(xt, yt)
        train_s = round(time.perf_counter() - t0, 3)
        t0 = time.perf_counter()
        if hasattr(model, "predict_proba"):
            score = model.predict_proba(xd)[:, 1]
        else:
            raw = model.decision_function(xd)
            score = 1 / (1 + np.exp(-raw))  # for slicing/AUC only; the model's own decision rule is margin > 0, used for `pred`
        infer_ms = round((time.perf_counter() - t0) / max(len(xd), 1) * 1000, 3)
        pred = (model.decision_function(xd) > 0).astype(int) if hasattr(model, "decision_function") else (score >= 0.5).astype(int)

        entry = {
            "all": score_metrics(yd, pred, score),
            "real": score_metrics(yd[~synth_d], pred[~synth_d], score[~synth_d]),
            "synthetic": score_metrics(yd[synth_d], pred[synth_d], score[synth_d]),
            "by_source": by_slice(dev, yd, pred, score, lambda r: r.get("source_name", "unknown")),
            "by_category": by_slice(dev, yd, pred, score, lambda r: r.get("category_label") or "none"),
            "train_seconds": train_s, "inference_ms_per_item": infer_ms,
        }
        if hasattr(model, "predict_proba"):
            cal_score = model.predict_proba(xc)[:, 1]
            cal_pred = (cal_score >= 0.5).astype(int)
            entry["calibration_at_0.5"] = score_metrics(yc, cal_pred, cal_score)
        report["candidates"][name] = entry
        print(f"{name}: dev F1={entry['all']['f1']} real F1={entry['real']['f1']} train={train_s}s infer={infer_ms}ms/item")

    # Leave-one-source-out: does the strongest candidate learn fraud semantics or dataset style? A source's recall here is
    # only reported when its held-out slice has enough POSITIVE examples to be statistically meaningful (>= MIN_LOSO_POSITIVES);
    # gating on total row count alone (an earlier version of this script did that) let a 1-positive slice produce a
    # dramatic-looking "0.00 recall" that was really a single coin-flip — see docs/V4_MODEL_CARD.md's correction.
    losbo = {}
    sources = sorted({r.get("source_name", "unknown") for r in train + dev})
    build_best = CANDIDATES["word_char_svc_calibrated"]
    for held_out in sources:
        tr_idx = [i for i, r in enumerate(train) if r.get("source_name") != held_out]
        te_idx = [i for i, r in enumerate(dev) if r.get("source_name") == held_out]
        n_pos = int(yd[te_idx].sum()) if te_idx else 0
        if len(tr_idx) < 50 or len(te_idx) < 15:
            continue
        entry = {"n": len(te_idx), "n_positives": n_pos, "n_negatives": len(te_idx) - n_pos}
        if n_pos < MIN_LOSO_POSITIVES:
            entry["recall_reportable"] = False
            entry["reason"] = f"only {n_pos} positive example(s) in this held-out slice; too few for a meaningful recall estimate"
        else:
            m = build_best().fit([xt[i] for i in tr_idx], yt[tr_idx])
            xte = [xd[i] for i in te_idx]
            pred = (m.predict_proba(xte)[:, 1] >= 0.5).astype(int) if hasattr(m, "predict_proba") else (m.decision_function(xte) > 0).astype(int)
            entry.update(score_metrics(yd[te_idx], pred, None))
            entry["recall_reportable"] = True
        losbo[held_out] = entry
    report["leave_one_source_out_word_char_svc_calibrated"] = losbo
    report["leave_one_source_out_min_positives_for_reportable_recall"] = MIN_LOSO_POSITIVES

    out = Path(args.out)
    out.parent.mkdir(parents=True, exist_ok=True)
    out.write_text(json.dumps(report, indent=2), encoding="utf-8")
    print(f"wrote {out}")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
