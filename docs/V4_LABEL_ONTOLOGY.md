# v4 label ontology

Primary binary target (unchanged from v3): `FRAUD` (`malicious_or_fraudulent`) vs `LEGITIMATE`.

## Fraud categories
`phishing`, `credential_theft`, `impersonation`, `fake_kyc`, `payment_fraud`, `upi_fraud`, `investment_scam`, `fake_job`,
`digital_arrest`, `prize_lottery`, `delivery_scam`, `tech_support`, `account_takeover`, `other_fraud`.

## Legitimate categories
`financial_transaction`, `otp`, `account_security`, `service_notification`, `delivery`, `recruitment`, `promotional`,
`personal`, `informational`, `other_legitimate`.

## EXCLUDE
For corrupted, ambiguous, unsupported-language, incomplete or non-message rows. Ambiguous rows are never forced into
fraud/legitimate to inflate counts.

## Status
This is the canonical ontology going forward. The current v4 development dataset carries only the existing v3 `category_label`
values (a subset of the above; see `datasets/processed/trustshield-text-v3/*.jsonl`) — it has not been re-labelled against the
fuller ontology tonight. Re-labelling development data against the full ontology is future work, not required before the
baseline/candidate benchmarking done in this pass, which only needs the binary target.
