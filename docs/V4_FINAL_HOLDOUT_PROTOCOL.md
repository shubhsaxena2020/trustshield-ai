# v4 final holdout protocol

**Status tonight: NOT constructed. NOT sealed. NOT evaluated.** This document only pre-registers the design; building the
holdout itself needs new source material this pass did not acquire (see `V4_DATA_STRATEGY.md`), so sealing it now would either
reuse v4-dev data (contaminating it) or reuse spent/v2-reserved data (forbidden). Constructing it is deferred to a future pass
with genuinely new sources.

## Requirements when it is built
- Independent of the v1 test split and the v2 holdout, and independent of `trustshield-text-v4-dev` (train/dev/calibration).
- Source-separated and template-separated from every split above (reuse `v4_dataset_build.py`'s template-family grouping).
- Meaningful real-data representation across the fraud categories in `V4_LABEL_ONTOLOGY.md`, with sufficient legitimate hard
  negatives (see the hard-negative categories planned in `V4_RESEARCH_PLAN.md`).
- Minimum per-slice counts documented before sealing, not chosen post hoc to flatter a result.
- Full provenance/licensing record per row source, and a SHA-256 manifest recorded at seal time.

## Access policy once sealed
No model may be run against it, no prediction file produced, no manual inspection for tuning, until the user explicitly
authorizes the one-time evaluation. Until then its status is recorded as **UNOPENED FOR MODEL EVALUATION**.
