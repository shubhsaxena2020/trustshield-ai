# v4 model card — `trustshield_text_v4_rc1`

**Status: RELEASE CANDIDATE ONLY. Not the default model. Not deployed anywhere. Final holdout status: NOT EVALUATED.
NOT READY per `docs/V4_MODEL_SELECTION_POLICY.md`'s own source-robustness gate (see below). The frozen `.joblib` artifact was
trained before `difraud_sms` was added; the LOSO numbers below are from a freshly retrained in-memory model during
benchmarking, not from re-running the frozen artifact — the frozen file is kept only as a snapshot of the pre-robustness-pass
state and should not be treated as reflecting the numbers in this card.**

## Intended use
A candidate replacement for the text-fraud classifier inside TrustShield's evidence fusion — never a standalone verdict. Trained
and evaluated on Indian/English consumer SMS-style fraud and legitimate messages (see `V4_DATA_STRATEGY.md`).

## Architecture
Word (1–2 gram) + character (`char_wb`, 3–5 gram) TF-IDF, `FeatureUnion`, `LinearSVC` wrapped in `CalibratedClassifierCV`
(sigmoid, 5-fold). Artifact: 4.4 MB (`models/candidates/trustshield_text_v4_rc1/`; frozen before the source-robustness pass
below — see "Status" note). **Not** the production v3 threshold of 0.16, which is untouched.

**Threshold selection (corrected — an independent review found the original "0.5, from the calibration curve" claim was not
actually implemented in code):** `scripts/v4_benchmark_v2.py` now runs a real, pre-registered search on the calibration split
— maximize recall subject to calibration-split specificity >= 0.90 — and applies the winning threshold to dev. For this
architecture that threshold is **0.10**, giving dev recall 0.98 but a real precision cost (F1 drops to 0.80). This trade-off
is a consequence of the pre-registered objective, not a choice made after seeing dev results.

## Training population
`datasets/processed/trustshield-text-v4-dev/train.jsonl`: v3's train+validation carryover, the previously-unused rows from the
licensed India-SMS and UCI-SMS corpora, plus **1,649 genuinely new rows from a newly integrated independent source**,
`difraud_sms` (MIT-licensed, real UK-operator SMS; see `docs/V4_SOURCE_SEARCH_FINDINGS.md`). Grouped train/dev/calibration
split by normalized template family (digits/URLs/phone numbers/punctuation folded to placeholders — a normalization rule, not
an exhaustive similarity check; see that same doc for the known remaining gap).

## Development metrics (dev split, n=296 positives; NOT the sealed holdout — no sealed v4 holdout exists)
| Candidate | Threshold | Recall (95% CI) | F1 |
|---|---|---|---|
| word TF-IDF+SVC | margin=0 | 0.899 (0.859–0.928) | 0.897 |
| char TF-IDF+SVC | margin=0 | 0.892 (0.851–0.922) | 0.889 |
| word+char SVC | margin=0 | 0.899 (0.859–0.928) | **0.913** |
| word+char SVC, calibrated | 0.10 (selected) | 0.980 (0.957–0.991) | 0.800 |

Every rate above n=20 examples now carries a Wilson 95% confidence interval and an explicit `reportable` flag; anything under
that threshold is marked non-reportable rather than printed as a bare number (the fix for the exact statistical error this
pass initially made — see "Known limitation" below). Full per-source, per-category, real/synthetic and calibration numbers,
with CIs, are in `artifacts/v4_dev/v2_results.json`.

## Known limitation — leave-one-source-out (corrected; see the methodology note below)

**Correction:** an earlier version of this card reported "recall collapses to 0.00 on india_spam_sms" as the headline finding.
That number was real but statistically meaningless: india_spam_sms's held-out dev slice contains exactly **one** fraud example
(the source is 2069 legitimate / 26 fraud overall), so "0.00 recall" was a single coin-flip, not evidence of a pattern.
`scripts/v4_benchmark_v2.py` now gates LOSO recall reporting on a minimum of 20 positive examples in the held-out slice and
marks anything below that `recall_reportable: false` instead of printing a number.

Retraining with one source fully excluded, recall reported only where the held-out slice has >= 20 fraud examples, **now run
for all four candidate architectures** (an independent review found the first version tested only one):

| Held-out source (n positives) | word | char | word+char | word+char calibrated |
|---|---|---|---|---|
| **difraud\_sms (124) — new, independent** | **0.577** | **0.594** | **0.569** | **0.569** |
| ucI_sms_spam (45) | 1.00 | 1.00 | 1.00 | 1.00 |
| agy-gen-hardening-v2, synthetic (32) | 0.935 | 0.870 | 0.913 | 0.870 |
| agy-gen-fraud-v1, synthetic (61) | 0.855 | 0.836 | 0.818 | 0.764 |
| india_spam_sms (1), ealvaradob (5) | not reportable — too few positives, for every architecture | | | |

**The finding is consistent across every architecture, not an artifact of one candidate: recall drops to roughly 0.57–0.59 on
`difraud_sms` when that source is withheld from training** — a real, moderate, non-catastrophic but material generalization
gap. Meanwhile `ucI_sms_spam`'s own held-out recall is 1.00 for every candidate once `difraud_sms` is present, because
`difraud_sms` shares vocabulary with the UCI corpus, so withholding UCI alone no longer hides that style from the model.
**This is itself an important methodology lesson: source count is not the same as source diversity** — two differently-named
corpora can teach near-identical vocabulary. Per `V4_MODEL_SELECTION_POLICY.md`, **no candidate here is recommended for
production promotion, and a sealed final holdout should not yet be built.** Every current fraud source except `ucI_sms_spam`,
`difraud_sms`, and the two synthetic generators remains too small to support a LOSO recall estimate at all.

## Independent review (second pass, this branch)
A second independent reviewer examined the signing rotation, dataset build, benchmark methodology and external-intelligence
stubs (`docs/CONVERSATIONAL_REVIEW.md`-style scope note; full report kept out of the repo, findings summarized in
`docs/FINAL_RC_REVIEW.md` and applied here): verdict "request changes" on the first version of this pass's benchmark script.
Ten findings (3 high, 4 medium, 3 low); all applied in this document and in `scripts/v4_benchmark_v2.py`/`services/chat/signing.py`:
non-LOSO slices now carry the same reportability gate as LOSO (F1); the calibration split now actually selects a threshold via
a pre-registered objective instead of a hardcoded, mis-described 0.5 (F2); LOSO now runs for every candidate, not one (F3);
every reported rate carries a Wilson 95% CI (F4); template-family normalization now also collapses punctuation-only variants,
with the remaining gap documented rather than overclaimed (F5); the model-selection policy's hash is now recorded in the
dataset manifest (F6); rounding in this card is now consistent with the underlying artifact (F7); the versioned context
signature now verifies legacy pre-rotation bare-hex signatures for read-compatibility, and a key-version value can no longer
smuggle a `:` separator (F8); the cross-instance test now restores module state via `monkeypatch` (F9); the spent-data refusal
now raises exit status 3 as documented, tested explicitly (F10).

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
