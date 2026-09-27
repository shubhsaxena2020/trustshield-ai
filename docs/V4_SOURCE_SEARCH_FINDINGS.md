# v4 source-diversity search findings

Live web search + direct verification (dataset-card fetch, and where possible a real download of the actual data files and
license text — not just a search summary, which can misstate size/license/composition). One candidate was integrated;
the rest are documented for a future pass with an explicit legally-usable assessment, per the standing "no fabricated
sources, no automatic trust of source labels" instruction.

## Integrated this pass

### `redasers/difraud`, SMS subset — **INTEGRATED**
- **Source:** Hugging Face `redasers/difraud` (DIFrauD benchmark, University of Houston), `sms/{train,validation,test}.jsonl`.
- **License:** MIT — verified by downloading and reading `LICENSE.txt` directly (not inferred).
- **Redistribution rights:** explicit (MIT).
- **Geography/collection:** real messages from a private UK-based wireless operator.
- **Collection method:** the DIFrauD authors merged the UCI SMS Spam Collection with a second, independent academic corpus
  ("SMS Phishing Dataset for Machine Learning and Pattern Recognition") and de-duplicated the union to 6,574 rows.
- **Label semantics:** binary ham/phishing; not trusted blindly — mapped mechanically (0→legitimate, 1→malicious_or_fraudulent)
  and reported as `source-label-unreviewed`, matching the honesty standard already used for `ucI_sms_spam`'s ham rows.
- **Size:** 6,573 rows after our own exact-text dedup; **1,649 are genuinely new** (not already present in any TrustShield
  corpus) — the rest overlap with the already-used UCI corpus and add no new information but no leakage risk either.
- **Independence:** partial but real — the 1,649 new rows come from a corpus TrustShield had never seen.
- **Full record:** `datasets/raw/difraud_sms/SOURCE.md`.

## Found, NOT integrated this pass (legally-usable status and reason for deferral)

| Candidate | Real/synthetic | Size | License | Legally usable now? | Why deferred |
|---|---|---|---|---|---|
| Smishtank.com dataset (Timko & Rahman, CODASPY '24, arXiv 2402.18430) | Real, community-submitted | 1,062 smishing (US-focused) | **Not stated** in the paper or search results | **Unclear** | Per `docs/DATASET_SOURCES.md`'s own policy, unclear-rights sources may be processed locally but excluded from public sync — deferred pending a direct check of smishtank.com's own terms page, which needs a follow-up fetch this pass didn't complete |
| `MOZNLP/MOZ-Smishing` | Real, crowd-sourced | 552 smishing / 2,009 legitimate | CC (`creativeml-openrail-m`, unusual for a text dataset — worth re-verifying) | Likely, pending license re-check | Portuguese (Mozambique); out of TrustShield's current English/Hinglish scope — a future multilingual pass, not this one |
| `shariul-islam/bengali-sms-smishing-dataset` | Real | 7,005 | Not verified this pass | Unclear | Bengali/Banglish; adjacent to but not the target population; not checked in depth given time |
| `Ridham115/indian-scam-sms-synthetic-audited` | **Explicitly synthetic** (dataset card: "do not use to estimate real-world accuracy") | 1,580 | CC BY 4.0 | Usable, but not for the current goal | Does not solve source-diversity for the real-data robustness problem this pass is chasing; its own "audit" is 1,350/1,580 rows unreviewed by a human — the same over-claimed-audit pattern this project has been burned by before (`docs/DATASET_SOURCES.md`'s correction note); excluded on principle, not just relevance |
| `sidzzz07/scamshield-dataset` | Mixed | 85,680 (claimed) | MIT (claimed) | Not independent | Its own card states it is built FROM "Smishing_Dataset," "UCI_SMS_Spam," and "Kaggle_Hindi_Merged" — i.e. it re-packages sources TrustShield may already have (UCI_SMS_Spam explicitly) plus heavy synthetic augmentation; does not add genuine independent diversity and risks disguised duplication under a new source name |
| `Indian_Cyber_Scam_PhoneCall_Hinglish_Dataset` | Unclear (voice-call scripts, not SMS) | ~10,000 (claimed) | Not verified | Unclear | Different modality (phone-call transcripts vs SMS text); would need its own review of whether call-script register transfers to SMS-style fraud detection — not attempted this pass |

## What this means for the robustness question
The one candidate actually integrated (1,649 genuinely new rows) was enough to produce a real, statistically meaningful
leave-one-source-out result (see `docs/V4_MODEL_CARD.md`): **recall 0.60 when that source is withheld, n=124 positives**.
That is real evidence, not a 1-example coin-flip. It also changed the `ucI_sms_spam`-held-out result to recall 1.00 — because
DIFrauD's corpus shares vocabulary with UCI, withholding UCI alone no longer hides that style from the model once DIFrauD is
present. **This is itself informative**: two "different-named" sources can still teach the model near-identical vocabulary,
so source *count* is not the same as source *diversity*, and the deferred candidates above (a different country, language, or
collection process) matter more than another same-style corpus would.

## Recommendation
Before building or evaluating any sealed holdout: resolve the licensing questions on Smishtank (a genuinely different,
US-collected, independently-run community source) and MOZ-Smishing/Bengali-smishing (genuinely different countries/languages,
useful even if out of immediate scope, for testing whether the model over-fits to Indian/UK phrasing specifically). Do not
integrate `sidzzz07/scamshield-dataset` or the synthetic Ridham115 set as if they added real diversity — they do not.
