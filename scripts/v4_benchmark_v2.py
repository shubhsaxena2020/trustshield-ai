"""v4 candidate benchmark on the NEW v4 development splits (train/dev/calibration) — DEVELOPMENT DATA ONLY.

Reads only datasets/processed/trustshield-text-v4-dev/{train,dev,calibration}.jsonl (built by v4_dataset_build.py, itself
restricted to non-spent, non-v2-reserved sources). Never reads v1's test split or the v2 holdout. Fits every candidate on
train, selects a decision threshold on calibration (pre-registered objective, not picked after seeing dev), reports on dev
(overall, real/synthetic, per-source, per-category, with Wilson confidence intervals and explicit reportability gating), and
runs leave-one-source-out (LOSO) for EVERY candidate, not just one. This is a baseline reproduction plus a small, disciplined
candidate set — not a hyperparameter search — per docs/V4_MODEL_SELECTION_POLICY.md. It selects nothing for production.

Independently reviewed (docs/CONVERSATIONAL_REVIEW.md-style second pass); the review's findings F1-F4 are addressed by this
version: every reported recall/specificity now carries a reportability gate and a Wilson interval, not just LOSO's; the
calibration split is used for an actual pre-registered threshold search; LOSO runs for all four candidates.

Usage: python scripts/v4_benchmark_v2.py [--out artifacts/v4_dev/v2_results.json]
"""
from __future__ import annotations

import argparse
import json
import math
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
# A recall/specificity point estimate is reported only when its class has at least this many examples in the slice; otherwise
# it is a coin-flip dressed up as a number (the exact bug this constant was introduced to prevent — see docs/V4_MODEL_CARD.md).
MIN_LOSO_POSITIVES = 20
MIN_COUNT_FOR_RATE = 20
# Pre-registered calibration objective (written before any candidate's calibration-split numbers were looked at): the highest
# recall among thresholds whose calibration-split specificity is >= this floor. This is the ONE objective used; it is not
# adjusted after seeing dev or LOSO results.
MIN_CALIBRATION_SPECIFICITY = 0.90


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


def wilson_interval(k: int, n: int, z: float = 1.96) -> tuple[float, float] | None:
    """95% Wilson score interval for a binomial rate k/n. None when n is 0 (undefined)."""
    if n == 0:
        return None
    p = k / n
    denom = 1 + z * z / n
    center = (p + z * z / (2 * n)) / denom
    half = (z * math.sqrt(p * (1 - p) / n + z * z / (4 * n * n))) / denom
    return (round(max(0.0, center - half), 4), round(min(1.0, center + half), 4))


def score_metrics(y: np.ndarray, pred: np.ndarray, score: np.ndarray | None) -> dict:
    """Every rate (recall, specificity, precision) carries n, a Wilson CI, and a `*_reportable` flag gated on class size —
    a point estimate from under MIN_COUNT_FOR_RATE examples of the relevant class is a coin-flip, not a finding."""
    tp = int(((y == 1) & (pred == 1)).sum()); fn = int(((y == 1) & (pred == 0)).sum())
    tn = int(((y == 0) & (pred == 0)).sum()); fp = int(((y == 0) & (pred == 1)).sum())
    n_pos, n_neg = tp + fn, tn + fp
    r = lambda v: None if v is None else round(v, 4)  # noqa: E731

    def rate(k: int, n: int) -> dict:
        return {"value": r(k / n) if n else None, "n": n, "ci95": wilson_interval(k, n) if n else None,
                "reportable": n >= MIN_COUNT_FOR_RATE}

    recall, specificity = rate(tp, n_pos), rate(tn, n_neg)
    precision_n = tp + fp
    precision = {"value": r(tp / precision_n) if precision_n else None, "n": precision_n,
                 "ci95": wilson_interval(tp, precision_n) if precision_n else None, "reportable": precision_n >= MIN_COUNT_FOR_RATE}
    f1 = (2 * precision["value"] * recall["value"] / (precision["value"] + recall["value"])
          if precision["value"] and recall["value"] else None)
    out = {"n": int(len(y)), "positives": n_pos, "tp": tp, "fn": fn, "tn": tn, "fp": fp,
           "recall": recall, "specificity": specificity, "precision": precision, "f1": r(f1)}
    if score is not None and len(set(y.tolist())) == 2:
        out["roc_auc"] = r(float(roc_auc_score(y, score)))
        out["pr_auc"] = r(float(average_precision_score(y, score)))
    return out


def by_slice(rows: list[dict], y: np.ndarray, pred: np.ndarray, score: np.ndarray, key) -> dict:
    slices: dict[str, list[int]] = {}
    for i, r in enumerate(rows):
        slices.setdefault(key(r), []).append(i)
    return {name: score_metrics(y[idx], pred[idx], score[idx]) for name, idx in slices.items() if len(idx) >= 15}


def select_threshold(cal_score: np.ndarray, yc: np.ndarray) -> tuple[float, dict]:
    """The ONE pre-registered calibration objective: highest-recall threshold whose calibration-split specificity clears
    MIN_CALIBRATION_SPECIFICITY. Falls back to 0.5 (documented, not silently) if no threshold on the grid clears the floor."""
    best_t, best_recall, best_metrics = 0.5, -1.0, None
    for t in np.linspace(0.05, 0.95, 19):
        pred = (cal_score >= t).astype(int)
        m = score_metrics(yc, pred, None)
        spec = m["specificity"]["value"]
        rec = m["recall"]["value"]
        if spec is not None and rec is not None and spec >= MIN_CALIBRATION_SPECIFICITY and rec > best_recall:
            best_t, best_recall, best_metrics = float(t), rec, m
    if best_metrics is None:
        pred = (cal_score >= 0.5).astype(int)
        return 0.5, {**score_metrics(yc, pred, None), "objective_met": False,
                    "note": f"no threshold reached calibration specificity >= {MIN_CALIBRATION_SPECIFICITY}; fixed 0.5 used"}
    return best_t, {**best_metrics, "objective_met": True}


def main() -> int:
    ap = argparse.ArgumentParser()
    ap.add_argument("--out", default=str(ROOT / "artifacts" / "v4_dev" / "v2_results.json"))
    args = ap.parse_args()
    train, dev, calib = load("train.jsonl"), load("dev.jsonl"), load("calibration.jsonl")
    xt, yt = [r["text"] for r in train], np.array([r["binary_label"] == POSITIVE for r in train], dtype=int)
    xd, yd = [r["text"] for r in dev], np.array([r["binary_label"] == POSITIVE for r in dev], dtype=int)
    xc, yc = [r["text"] for r in calib], np.array([r["binary_label"] == POSITIVE for r in calib], dtype=int)
    synth_d = np.array([bool(r.get("synthetic")) for r in dev])

    report: dict = {
        "protocol": "fit on train; select ONE threshold per calibrated candidate on calibration (pre-registered objective, "
                    "not chosen after seeing dev/LOSO); report dev with reportability-gated rates; run LOSO for every "
                    "candidate. Development data only, v1 test split and v2 holdout never read.",
        "calibration_objective": f"max recall subject to specificity >= {MIN_CALIBRATION_SPECIFICITY} on the calibration split",
        "min_count_for_reportable_rate": MIN_COUNT_FOR_RATE,
        "sizes": {"train": len(train), "dev": len(dev), "calibration": len(calib)}, "candidates": {},
    }
    for name, build in CANDIDATES.items():
        t0 = time.perf_counter()
        model = build().fit(xt, yt)
        train_s = round(time.perf_counter() - t0, 3)
        is_calibrated = hasattr(model, "predict_proba")
        t0 = time.perf_counter()
        if is_calibrated:
            score = model.predict_proba(xd)[:, 1]
            cal_score = model.predict_proba(xc)[:, 1]
            threshold, threshold_report = select_threshold(cal_score, yc)
            pred = (score >= threshold).astype(int)
        else:
            raw = model.decision_function(xd)
            score = 1 / (1 + np.exp(-raw))  # for AUC/slicing only; the decision rule below is the SVC's own margin, not this
            pred = (model.decision_function(xd) > 0).astype(int)
            threshold, threshold_report = None, {"note": "not a probability model; decision rule is the SVC margin (0), no calibration search"}
        infer_ms = round((time.perf_counter() - t0) / max(len(xd), 1) * 1000, 3)

        entry = {
            "threshold_used": threshold, "threshold_selection": threshold_report,
            "all": score_metrics(yd, pred, score),
            "real": score_metrics(yd[~synth_d], pred[~synth_d], score[~synth_d]),
            "synthetic": score_metrics(yd[synth_d], pred[synth_d], score[synth_d]),
            "by_source": by_slice(dev, yd, pred, score, lambda r: r.get("source_name", "unknown")),
            "by_category": by_slice(dev, yd, pred, score, lambda r: r.get("category_label") or "none"),
            "train_seconds": train_s, "inference_ms_per_item": infer_ms,
        }
        report["candidates"][name] = entry
        rec = entry["all"]["recall"]
        print(f"{name}: dev F1={entry['all']['f1']} recall={rec['value']}(n={rec['n']},reportable={rec['reportable']}) "
              f"train={train_s}s infer={infer_ms}ms/item")

    # Leave-one-source-out for EVERY candidate: does each learn fraud semantics or dataset style? A source's LOSO recall is
    # only reported when its held-out slice has >= MIN_LOSO_POSITIVES positives (see score_metrics' own gating too).
    sources = sorted({r.get("source_name", "unknown") for r in train + dev})
    report["leave_one_source_out"] = {}
    for cand_name, build in CANDIDATES.items():
        losbo: dict[str, dict] = {}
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
                m = build().fit([xt[i] for i in tr_idx], yt[tr_idx])
                xte = [xd[i] for i in te_idx]
                pred = (m.predict_proba(xte)[:, 1] >= 0.5).astype(int) if hasattr(m, "predict_proba") else (m.decision_function(xte) > 0).astype(int)
                entry.update(score_metrics(yd[te_idx], pred, None))
                entry["recall_reportable"] = True
            losbo[held_out] = entry
        report["leave_one_source_out"][cand_name] = losbo
        reportable = {k: v["recall"]["value"] for k, v in losbo.items() if v.get("recall_reportable")}
        print(f"LOSO {cand_name}: {reportable}")
    report["leave_one_source_out_min_positives_for_reportable_recall"] = MIN_LOSO_POSITIVES

    out = Path(args.out)
    out.parent.mkdir(parents=True, exist_ok=True)
    out.write_text(json.dumps(report, indent=2), encoding="utf-8")
    print(f"wrote {out}")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
