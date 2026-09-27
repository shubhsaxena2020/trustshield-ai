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

## Known limitation — leave-one-source-out (corrected; see the methodology note below)

**Correction:** an earlier version of this card reported "recall collapses to 0.00 on india_spam_sms" as the headline finding.
That number was real but statistically meaningless: india_spam_sms's held-out dev slice contains exactly **one** fraud example
(the source is 2069 legitimate / 26 fraud overall), so "0.00 recall" was a single coin-flip, not evidence of a pattern.
`scripts/v4_benchmark_v2.py` now gates LOSO recall reporting on a minimum of 20 positive examples in the held-out slice and
marks anything below that `recall_reportable: false` instead of printing a number.

Retraining with one source fully excluded, recall reported only where the held-out slice has >= 20 fraud examples:

| Held-out source | n positives | Recall | Specificity | Reportable |
|---|---|---|---|---|
| ucI_sms_spam | 47 | **0.72** | 0.97 | yes |
| agy-gen-hardening-v2 (synthetic) | 32 | 0.875 | 0.86 | yes |
| agy-gen-fraud-v1 (synthetic) | 61 | 0.80 | — (all-positive slice) | yes |
| india_spam_sms | 1 | not reportable | — | **no — too few positives** |
| ealvaradob_phishing-dataset | 5 | not reportable | — | **no — too few positives** |

**The genuine, statistically meaningful finding is ucI_sms_spam: recall 0.72 when that source is withheld from training**,
against ~0.85-0.93 recall when it is included. That is real evidence of imperfect — not catastrophic, but material — reliance
on that source's vocabulary/style. Per `V4_MODEL_SELECTION_POLICY.md`, this still disqualifies the candidate from being treated
as promotion-ready: it has not yet demonstrated source-robust fraud-semantic learning on the one source large enough to test it
against. **Recommendation: do not consider this candidate for production promotion, and do not build a final sealed holdout,
until materially more independent sources exist and this exact check can be repeated on each of them with an adequate sample
size.** Every current fraud source except `ucI_sms_spam` and the two synthetic generators is too small to support a LOSO
recall estimate at all — that is itself the strongest argument for new sources over more rows from existing ones.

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
