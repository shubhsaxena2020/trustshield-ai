# Independent review — payment advisory

**Scope:** Current pushed branch `android/P6-laneB-features` at `a8c6c2f`, compared with `origin/android-finals` (`d32fcda`). Static review only. This is not a code change review backed by execution: Gradle/JVM/instrumentation/emulator tests were not run (lane brief assigns Gradle to lead). `git diff --check` reported no whitespace errors.

## Findings

1. **Production payee context remains unproven (acceptance gap).** The presenter parses input, evaluates `PaymentAdvisoryEngine`, and attaches a recognized advisory to `ResultUiState`; `ResultScreen` conditionally renders it. It calls `QrPayeePaymentBridge` only when `ResultInput.registeredPayees` is non-empty; otherwise supplied `registeredPayeeCount`/match values (default zero/false) yield no actual registered-payee comparison. Static production search did not establish a caller provisioning this list from `RegisteredPayeeStore`. QR bridge/test source demonstrates a component path, not production store-to-Result wiring.

2. **Store/key lifecycle not production-wired.** `RegisteredPayeeStore` persists HMAC-SHA256 identifiers and masked display values through SharedPreferences, but its salt is caller-supplied. No production keystore-backed provider, durable salt lifecycle, restart/rotation policy, or use by the advisory caller was found. Do not claim persisted matching meets the architecture privacy gate yet.

3. **Policy/spec reconciliation is open.** The engine makes whole-word literal urgency matches (including `abhi` in benign credit text), and its rule is lexical rather than intent-aware. A warning alone yields CHECK, while the documented two-caution threshold applies to caution-only cases. The documentation itself identifies differing outcomes from legacy fixture expectations (S11, L02). The team should explicitly approve these intended behaviors against the payment-advisory policy before treating the matrix as acceptance.

4. **Input coverage limitation is documented, not closed.** Non-receipt typed text is ignored unless OCR was used; amount-only requests are explicitly out of scope. OCR/parser misreads can change the amount/status/payee signal. This means the feature is not a general detector for ordinary payment-request messages.

5. **Runtime and UX evidence is absent.** New JVM and instrumentation test sources cover parser, engine, store, QR bridge, UI and accessibility, but source presence is not a passing result. No compile/test execution, emulator rendering/TalkBack evidence, or device evidence is established by this review. Localization, hint/disclaimer order, and accessibility therefore remain runtime-unverified.

## Positive source evidence

- Advisory objects require user confirmation and the implementation avoids claiming settlement; the copy/spec points users to bank SMS or UPI history.
- Parser/engine distinguish receipt-like fields, include bounded urgency scanning, and carry only a masked UPI identifier into the relevant hint.
- `ResultPresenter` now calculates/attaches the advisory, fixing the earlier missing presenter attachment; card rendering remains conditional on a recognized payment input.
- Added QR integration and UI/a11y test sources exercise relevant component paths, but their execution is pending.

## Recommendation

Treat this as **implementation present, release acceptance incomplete**. Before marking payment advisory complete: prove a real production Result caller supplies registered payees from the store; provide the keystore-backed salt/key lifecycle and restart/rotation behavior; resolve fixture/policy disagreements; then run the authorized unit/build and emulator accessibility gates and record their actual outputs. No implementation edits or test runs were made for this report.
