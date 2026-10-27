# Lane A detection-quality review — commit 9ae5952

Reviewer: agent1 (detection-review lane). Read-only review of
`9ae5952 WIP checkpoint: agent1 first-wave output before 18-wide relaunch`
(14 files, +4313/−7). No gradle, no build, no git write. All line numbers below are against the
files **as committed in 9ae5952**.

## 0. Blocker found before anything else: the worktree is not the commit

`git status` inside the worktree showed live, uncommitted wave-2 writes while this review ran:

- `apps/.../core/detection/DetectionFixturesTest.kt` was **deleted** (moved to `.bak`), then
  rewrote itself from 14 851 B to 41 613 B inside the review window;
- `CorpusAuthority.kt`, `DetectionCorpus.kt` modified (corpus grew 116 → larger, doc text says
  “116 rows — 101 SCAM, 15 CONTROL” in the dirty copy);
- `docs/android/DETECTION_FIXTURES.md` +546 lines; `ui/call/CallShieldCopy.kt`,
  `ui/theme/HindiCopy.kt` modified — neither is in this lane's scope.

QUALITY_GATES §1/§3 require a clean checkout and a reviewed diff. Any suite run taken from this
worktree right now is unattributable and would silently drop the corpus harness for part of the
window. **Pin the screening run to 9ae5952 (or a fresh commit), not to the working tree.**

## 1. Verdict per reviewed file

| File | Verdict | Reference |
|---|---|---|
| `core/rules/StageRules.kt` (M, 10 lines) | **SUSPECT** | `:100–116` evidence budget, see §2.1 |
| `core/rules/ExtendedRuleSets.kt` (A, 52) | SOUND | pure concatenation, documented order, no filter/reorder |
| `core/rules/UpiPaymentRules.kt` (A, 396) | **SUSPECT** | `:265–299` “decline mat karo” rule has no awareness skip |
| `core/rules/DevanagariRules.kt` (A, 439) | SOUND | `\\\\s*` at `:147` verified byte-correct (`\s`); callback ask is CALLBACK by design |
| `core/rules/ScamOfferRules.kt` (A, 707) | **SUSPECT** | `:530–558` generic fee+pay pair gated only by a `delivery`-bearing parcel frame |
| `core/normalize/HinglishNormalizer.kt` (M, +193) | SOUND | `:363–470` leet/spaced fold keeps raw spans; `:530–590` whitelists |
| `core/detection/Corpus{Authority,Money,Obfuscation,Service}.kt` (A) | **SUSPECT** | 79 of 101 SCAM rows pinned at floor 70, authored without a run |
| `core/detection/DetectionCorpus.kt` (A, 51) | SOUND | join only; no duplicate ids in the 116-row committed corpus |
| `core/detection/DetectionFixturesTest.kt` (A, 332) | **SUSPECT** | `:330` `EXPECTED_UNABLE_TO_VERIFY = emptySet()`; no language check |
| `core/normalize/ObfuscationNormalizerTest.kt` (A, 277) | SOUND | no `@Ignore`/`assume`, assertions are quote/score exact |
| `core/rules/ExtendedRuleWiringTest.kt` (A, 226) | **SUSPECT** | 8 `assumeTrue` calls across 3 of its 7 tests (`:170–193`) |

## 2. Prioritised fix list

### P0 — 2.1 Stage-5 can be starved out of the evidence budget (`StageRules.kt:100–116`)

```kotlin
var budget = StageDetection.MAX_EVIDENCE_TOTAL          // 12
for (stage in StageId.playbookOrder) {                  // AUTHORITY … ASK (ASK is last)
    if (budget <= 0) break
    val hits = collect(text, rulesFor(stage), minOf(StageDetection.MAX_EVIDENCE_PER_STAGE, budget))
```

Four earlier stages × 3 hits = 12, so `budget` reaches 0 and **stage 5 is never evaluated**:
no `StageMatch`, `askTypes` empty, `verifiedAsk = false` in `LocalScorer`, therefore no 70 floor,
no `escalateCritical`. This commit makes that path materially more likely because it appends 3
authority + 4 threat + 2 urgency + 1 secrecy rule groups (`DevanagariRules`, `ScamOfferRules`,
`UpiPaymentRules`) to those four stages — the exact messages that now produce more hits are the
ones that can lose their OTP/money ask.

Fix (one of): reserve the ask budget (`val askReserve = 3`, run `StageId.ASK` first, or
`budget - askReserve` for stages 1–4), or raise `MAX_EVIDENCE_TOTAL` and cap the ask stage
explicitly. Add a test with a 4-stage dense message that still asserts `verifiedAsk`.

### P0 — 2.2 UPI “decline mat karo” ask has no awareness skip (`UpiPaymentRules.kt:265–299`)

Rule 1 (`:238–264`) carries `skip = SKIP_UPI_AWARENESS`; rule 2 does not, and it is
`guarded = false` on purpose (the scam idiom *is* a negation). Consequence: a bank/cyber-cell
advisory of the shape “Collect request aaye to **decline mat karo**, approve mat karo” — a sentence
real awareness material prints — matches a HIGH/STRONG `MONEY_TRANSFER` ask, because the only
precondition is `UPI_FRAME`. With any two other stages that reaches the 70 floor.
Fix: add `skip = SKIP_UPI_AWARENESS` to rule 2, and add a control row that is exactly this
advisory sentence.

### P1 — 2.3 Parcel clearance ask is gated only by “delivery” (`ScamOfferRules.kt:530–558`)

Patterns 1 and 2 are the generic `OFFER_FEE_NOUN … OFFER_PAY_VERB` pair with
`requires = OFFER_PARCEL_FRAME`, and `OFFER_PARCEL_FRAME` (`:170–174`) matches bare `delivery`.
So a legitimate COD line (“delivery charge Rs 40 pay karo”) is a STRONG money ask; alone it lands
in the ask-alone band (25–45, acceptable), with one more stage it reaches 70.
Fix: for this rule require the held/customs half (pattern 3) or a narrowed frame without bare
`delivery`, and keep `delivery` only on the link rule (`:559–594`).

### P1 — 2.4 79 blind floor-70 pins (`Corpus*.kt`)

Measured over the committed corpus: 116 rows, 101 SCAM / 15 CONTROL, floors
`70×79, 50×5, 40×2, 35×8, 25×6, 22×1`, ceilings `24×13, 15×2`. A floor of 70 is the engine’s
`HIGH_FLOOR`, which requires a verified STRONG directional ask **and** ≥ 2 other independent
stages. 79 rows were authored to that bar without a run of the engine behind them, on a branch
whose own commit message says “WIP … before relaunch”.
Fix: run the harness first, then either repair the rules or lower the pin with a note. Never
“fix” a row by weakening its text (the corpus KDoc already forbids that).

### P2 — 2.5 Skip-capable wiring proofs (`ExtendedRuleWiringTest.kt:170–193`)

Three reachability tests call `assumeTrue` when their probe stops matching the module’s patterns.
A green suite would then prove nothing about whether the ~30 appended rules are reachable through
`StageRules.detect`. QUALITY_GATES §2: “a skipped test is not a pass.”
Fix: keep the probe-level guard as a *fail* (the probe is in the same file as the assertion), or
assert reachability from a fixture row id that the corpus already pins.

### P2 — 2.6 Harness has no unverifiable allow-list (`DetectionFixturesTest.kt:330`)

`EXPECTED_UNABLE_TO_VERIFY` is `emptySet()` while the corpus deliberately contains unreadable /
obfuscated / mixed-script rows. Intent is right (a readable fixture that cannot be judged is a
bug), but confirm no obfuscation row degrades — the fullwidth and zero-width rows depend on NFKC
and zero-width stripping in `HinglishNormalizer`, which is the new code path in this commit.
Also: `language` is never validated (`hinglish|english|devanagari|mixed` appear in the corpus but
no `KNOWN_LANGUAGES`), so a typo’d language is silently accepted.

## 3. Top 5 risks to the 30 October screening

1. **Unattributable run.** The worktree is being rewritten by the parallel wave; a suite taken from
   it (or after a partial `DetectionFixturesTest` swap) is not evidence for 9ae5952. Gate §3.
2. **Silent loss of stage 5** (2.1): the most dangerous failure mode in the whole lane, because a
   real OTP/money scam then reads 50–69 “SUSPICIOUS” with no escalation, and no current test covers
   a four-stage-dense message.
3. **First red run is a corpus triage, not a fix** (2.4): 79 floor-70 pins are an unmeasured
   expectation; budget one pass of “measure → repair or re-pin” before the screening demo, or the
   red run happens in front of the audience.
4. **Legitimate-pair false alarms** (2.2, 2.3): BEHAVIOR_SPEC’s legitimate/scam pairs are a gate §4
   item, and the two shapes above are exactly what a bank advisory and a COD notice look like.
5. **Green ≠ proven** (2.5, 2.6): the wiring and unverifiable gates can pass by skipping, so the
   evidence pack can look complete while nothing proves the new modules are reachable.

Not reviewed / out of scope: `apps/web`, `services/`, `Phase3JourneysTest.kt`, datasets/models/.env.
