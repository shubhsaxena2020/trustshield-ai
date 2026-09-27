"""One-time v4 sealed-holdout evaluation — PREPARED, NOT RUN.

This script does not run tonight and cannot run yet: no v4 final holdout has been built or sealed
(docs/V4_FINAL_HOLDOUT_PROTOCOL.md — status "NOT constructed"). It exists so the evaluation procedure, and the access logging it
must produce, are reviewable now, before the holdout exists and long before anyone is tempted to skip logging under time
pressure. When a holdout is eventually sealed, this script's HOLDOUT_PATH must be updated to point at it, and running it still
requires --i-have-explicit-user-approval-for-the-one-time-evaluation, which this session has not been given.

When it does run, per docs/V4_PROMOTION_CRITERIA.md: exactly once, against the frozen candidate named on the command line,
with raw predictions and an access-log entry (model, dataset hash, timestamp, operator) appended to
models/evaluation/v4_holdout_access_log.json — never re-run to chase a better number.
"""
from __future__ import annotations

import argparse
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
HOLDOUT_PATH = ROOT / "datasets" / "holdout" / "trustshield-text-v4-holdout"  # does not exist yet
APPROVAL_FLAG = "--i-have-explicit-user-approval-for-the-one-time-evaluation"


def main() -> int:
    ap = argparse.ArgumentParser()
    ap.add_argument("--model", required=True, help="path to the frozen candidate .joblib")
    ap.add_argument(APPROVAL_FLAG, action="store_true")
    args = ap.parse_args()
    if not HOLDOUT_PATH.exists():
        print("REFUSED: no v4 final holdout exists yet (docs/V4_FINAL_HOLDOUT_PROTOCOL.md). Nothing to evaluate.", file=sys.stderr)
        return 3
    if not args.i_have_explicit_user_approval_for_the_one_time_evaluation:
        print(f"REFUSED: pass {APPROVAL_FLAG} only after the user has explicitly authorized this one-time evaluation.", file=sys.stderr)
        return 3
    raise NotImplementedError("holdout scoring logic is intentionally not implemented until a holdout exists to score")


if __name__ == "__main__":
    raise SystemExit(main())
