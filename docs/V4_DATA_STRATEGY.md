# v4 data strategy

## Target population
Indian/English consumer cyber-fraud communications: SMS, WhatsApp-style text, banking alerts, UPI/payment requests, OTP, fake
KYC, digital arrest, fake customer support, investment fraud, fake jobs, delivery scams, account takeover, credential phishing,
prize/lottery, impersonation, and payment/refund fraud — set against legitimate bank communications, payment confirmations,
security alerts, promotional messages, delivery notices and recruitment messages. **Spam is not automatically fraud**: a
promotional message can be unwanted without being fraudulent, and TrustShield's job is the fraud/legitimate line, not a spam
filter. The v3/v4 label ontology (`V4_LABEL_ONTOLOGY.md`) keeps `legitimate` for spam-labelled-but-non-fraudulent rows, per the
audit methodology already documented in `docs/DATASET_SOURCES.md`.

## Where v4's new data comes from tonight
No new internet acquisition was performed this pass (see `V4_RESEARCH_PLAN.md` for why). Instead, `scripts/v4_dataset_build.py`
found that v3's train+validation used only 4,629 of the 7,560 rows in the already-licensed, already-audited public corpora
(`datasets/processed/public/india_spam_sms.jsonl`, `ucI_sms_spam.jsonl`) — **4,448 real-world rows with zero new licensing or
acquisition risk**. Combined with the v3 dev carryover, this is the v4 development dataset.

**Explicitly excluded, even though not literally inside `datasets/holdout/`:** the Mendeley financial-scams dataset and
`reportsmishing/Smishing-Dataset-IMC25`, which `docs/DATASET_SOURCES.md` reserves for the sealed v2 holdout. `v4_dataset_build.py`
refuses both by name.

## Future real acquisition (not done tonight)
Candidate sources for a later pass: further India-focused smishing corpora, public phishing-URL feeds usable for hard negatives,
and legitimate transactional-SMS corpora with clear redistribution rights. Each would need the same provenance record
(`source name, URL, license, redistribution rights, acquisition date, original label semantics, geography, language, size`)
before use, per `docs/DATASET_SOURCES.md`'s existing template.
