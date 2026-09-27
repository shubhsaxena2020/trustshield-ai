# v4 model selection policy (pre-registered before candidate comparison)

Selection balances, in this stated order of priority: (1) fraud recall, (2) legitimate specificity, (3) precision, (4) F1,
(5) calibration quality, (6) real-data performance specifically (not the synthetic-inflated blend), (7) source robustness
(leave-one-source-out does not collapse), (8) inference latency, (9) artifact size, (10) Vercel/Hobby feasibility (CPU-only,
fits the 2 GiB budget, no new paid dependency).

**Development targets (not guarantees): recall >= 0.90, specificity >= 0.90 on the real-data slice of the dev split.** If no
candidate reaches both robustly, that is reported as a finding, not concealed by picking the highest single F1.

A candidate is disqualified regardless of dev F1 if: it requires a paid API or GPU-class runtime to serve, its leave-one-source-out
recall on any single-source-held-out slice falls to a small fraction of its in-distribution recall (learning dataset style, not
fraud semantics), or its artifact exceeds a size that would jeopardize the ~4 MiB Vercel Hobby app-upload budget once bundled.

This policy is written and hashed into the release manifest before any candidate's dev-split numbers were looked at with intent
to select (the baseline architecture reproduction in Phase J happened first per the brief's own ordering); it is not modified
after seeing results.
