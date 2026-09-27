# v4 model card — `trustshield_text_v4_rc1`

**Status: RELEASE CANDIDATE ONLY. Not the default model. Not deployed anywhere. Final holdout status: NOT EVALUATED.**

## Intended use
A candidate replacement for the text-fraud classifier inside TrustShield's evidence fusion — never a standalone verdict. Trained
and evaluated on Indian/English consumer SMS-style fraud and legitimate messages (see `V4_DATA_STRATEGY.md`).

## Architecture
Word (1–2 gram) + character (`char_wb`, 3–5 gram) TF-IDF, `FeatureUnion`, `LinearSVC` wrapped in `CalibratedClassifierCV`
(sigmoid, 5-fold). Threshold candidate 0.5 (from the calibration split's curve; **not** the production v3 threshold of 0.16,
which is untouched). Artifact: 4.4 MB (`models/candidates/trustshield_text_v4_rc1/`).

## Training population
`datasets/processed/trustshield-text-v4-dev/train.jsonl`: v3's train+validation carryover plus 4,448 previously-unused rows from
the licensed, audited public India-SMS and UCI-SMS corpora (see `V4_DATA_STRATEGY.md`). Grouped train/dev/calibration split by
normalized template family, so no near-duplicate template spans splits.

## Development metrics (dev split; NOT the sealed holdout — no sealed v4 holdout exists)
| | Recall | Specificity | Precision | F1 |
|---|---|---|---|---|
| All | 0.90 (see artifacts/v4_dev/v2_results.json) | — | — | 0.903 |
| Real-source only | — | — | — | 0.838 |
| Synthetic | — | — | — | higher, inflates the "all" row |

Full per-source, per-category, real/synthetic and calibration-split numbers are in `artifacts/v4_dev/v2_results.json`.

## Known limitation — leave-one-source-out (the most important finding of this pass)
Retraining with one source fully excluded and testing only on that excluded source's dev rows:

| Held-out source | Recall | Specificity |
|---|---|---|
| india_spam_sms | **0.00** | 0.927 |
| ucI_sms_spam | 0.72 | 0.970 |
| ealvaradob_phishing-dataset | 0.60 | 1.00 |
| agy-gen-hardening-v2 (synthetic) | 0.875 | 0.860 |

**This candidate has not demonstrated source-robust fraud-semantic learning.** Recall collapsing to zero on india_spam_sms when
that source is withheld from training strongly suggests the model is partly learning that source's vocabulary/style rather than
a source-independent fraud signal. Per `V4_MODEL_SELECTION_POLICY.md`, a candidate with this profile is disqualified from being
treated as promotion-ready, regardless of its combined dev F1 of 0.90. **Recommendation: do not consider this candidate for
production promotion without materially more diverse fraud sources and a repeat of this exact leave-one-source-out check.**

## Not run this pass (documented, not fabricated)
- MiniLM/embedding and compact-transformer candidates (sentence-transformers/torch not installed in this environment).
- Structured meta-feature (evidence-signal) fusion experiment.
- Adversarial-robustness and OCR-robustness stress tests.
- Multilingual (Hindi/Hinglish) study — no such data available yet.
- A new sealed final holdout (none exists; see `V4_FINAL_HOLDOUT_PROTOCOL.md`).

## Ethical/privacy considerations
Same as v3: message text may contain personal financial details; no row's raw text leaves the training pipeline; the public
source corpora are licensed and provenance-recorded per `docs/DATASET_SOURCES.md`.

## Unsupported languages
English only (the same population as v3). Not validated for Hindi/Hinglish.
