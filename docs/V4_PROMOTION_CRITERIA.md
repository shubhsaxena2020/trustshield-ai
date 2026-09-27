# v4 promotion criteria (pre-registered; written before any final-holdout evaluation exists)

A v4 candidate may replace v3 in production only if, on the (not-yet-built) sealed final holdout defined in
`V4_FINAL_HOLDOUT_PROTOCOL.md`, ALL of the following hold:

1. Recall >= 90% and specificity >= 90%, matching the original v3 target (not yet met by v3 itself).
2. Real-source recall and specificity are each no worse than v3's sealed-holdout numbers (recall 82.1%, specificity 78.3%) —
   an improvement claim must not rest on synthetic-heavy averaging.
3. No fraud category present in the holdout regresses below v3's per-category performance on the same category, where v3's
   per-category numbers are available for comparison.
4. Leave-one-source-out recall does not collapse for any held-out source (a floor to be set once the final holdout's source
   mix is known; a collapse like the one observed in tonight's dev-split LOSBO experiment — see `V4_MODEL_CARD.md` — is
   disqualifying).
5. Calibration: predicted-probability deciles track observed fraud rate within a documented tolerance.
6. Latency and artifact size stay within the current Vercel Hobby budget (2 GiB / 1 vCPU, current cold/warm text latency as the
   ceiling).
7. Zero security-control regression (upload validation, rate limiting, model-integrity verification unchanged).

This is a hash-frozen document: these criteria are not edited after seeing the final holdout's results. A failed candidate is
closed, not re-scored against loosened criteria.
