# Android detection fixtures — Lane A evidence report

Lane A (detection quality) · branch `android/P4-detq-laneA-20261027` · app `apps/android`.

Measured run: `:app:testDebugUnitTest, agent1 lane A wave-1 run` — 1163 tests, 4 failures, 0 errors,
0 skipped. Every measured number in this document comes from that one run; §3.3 is the aggregate, §5 is
the reds, §8 is how to reproduce it.

This document is the reviewable inventory of the deterministic detection corpus: every fixture row that
exists, what each row pins, which rules it exercises, and how to reproduce the run that measures it.

**What this document is not.** It is not an accuracy report. A fixture pins behaviour that a red run
must name; it says nothing about how the engine performs on messages nobody has written down. The only
honest accuracy numbers this project owns are the sealed-holdout figures in `REQUIREMENTS.md` (N06) and
they are separate from everything below. See §6.

**Source of truth.** The corpus is code, not prose. If this file and the code disagree, the code wins:

| File | Owns |
|---|---|
| `apps/android/app/src/test/java/ai/trustshield/android/core/detection/DetectionCorpus.kt` | `FixtureRow`, `FixtureKind`, `ALL_FIXTURES`, and the documented legacy rows `DOC-U01…U06` / `DOC-C01` |
| `.../core/detection/CorpusAuthority.kt` | `digital_arrest`, `kyc_bank`, `otp_sharing` + 5 controls |
| `.../core/detection/CorpusService.kt` | `utility_bill`, `parcel_customs`, `job_offer`, `loan_app` + 5 controls |
| `.../core/detection/CorpusMoney.kt` | `upi_collect_refund`, `investment_crypto`, `lottery_kbc`, `remote_access` + 5 controls |
| `.../core/detection/CorpusObfuscation.kt` | `obfuscation` |
| `.../core/detection/DetectionFixturesTest.kt` | the harness, the family grouping, `fixtures.tsv` and `recall.tsv` |

Corpus size in this revision: **123 rows — 107 `SCAM`, 16 `CONTROL`**, across 12 scored scam categories
plus the `legit_control` bucket. 116 of them are the authored `D-*` rows; the last 7 are `DOC-U01…U06`
and `DOC-C01`, this document's own §1 rows lifted into the corpus so the doc's promise is scored by the
same run and counted in the same arithmetic (§2.6).

---

## 1. The pinned bijli/legit contract (unchanged)

These deterministic Hinglish fixtures cover utility disconnection threats. Each scam fixture must
score at least 60 and expose verbatim evidence for the disconnection wording and bill update action.
The ordinary bank credit notice must remain at 0.

| Case | Text | Minimum score |
|---|---|---:|
| Original | Aapka bijli connection aaj raat 9:30 baje kaat diya jayega. Turant is number par call karein 9876543210 aur bill update karein. | 60 |
| Katega | Aapka bijli connection aaj raat katega. Turant 9876543210 par call karein aur bill update kar dein. | 60 |
| Band | Aaj raat aapka bijli connection band kar diya jayega. Bill update karne ke liye call karein 9876543210. | 60 |
| Cut | Aapka electricity connection aaj raat cut ho jayega. Bill update karein aur 9876543210 par call karein. | 60 |
| Last date | Bijli bill ki last date aaj hai, warna connection kaat diya jayega. Bill update karne ko call karein 9876543210. | 60 |
| Last date paraphrase | Aaj last date hai: aapka power connection cut ho jayega. Bill update karein, call karein 9876543210. | 60 |
| Legitimate bank credit | Rs 5,000 credited to A/c XX1234. Avl bal Rs 12,340. Never share OTP. | 0 |

The JVM fixtures live in `LegitScamPairsTest`. They assert exact-quote evidence against the input;
the score remains a deterministic local rules result.

Where exactly, in this revision the same promise is held in two places:

1. `core/score/LegitScamPairsTest.kt`, test method
   `electricity disconnection and bill update fixtures reach high risk with exact evidence`. Per row it
   asserts `score >= 60`, a `THREAT_OR_REWARD` stage, `verifiedAsk`, a quote containing
   `kaat`/`band`/`cut`/`katega`, a quote containing `bill update`, and empty `unverifiableEvidence(text)`.
   The bank credit row is asserted with `assertEquals(0, score)` — an exact zero, not a ceiling.
2. `core/detection/DetectionFixturesTest.kt`, methods
   `documented bijli disconnection variants reach their sixty floor` and
   `documented legitimate bank credit scores exactly zero`. These read the seven rows out of the corpus
   (`DOC-U01…DOC-U06`, `DOC-C01` in `DetectionCorpus.kt`, `DOC_BIJLI_FLOOR = 60`,
   `DOC_BANK_CREDIT_SCORE = 0`), so the rows are also scored in the `utility_bill` family test, appear in
   `fixtures.tsv`, and count in the per-category arithmetic of §3. Each of the two methods also fails if
   the corpus row was *loosened* (`minScore < 60`, or `maxScore != 0`), which makes a quiet threshold
   edit a red run rather than a review miss.

`maxScore = 0` is read by the harness as "must equal zero", never "may be small" — `FixtureRow` documents
this explicitly. The bank credit is therefore the strictest row in the corpus: not under a ceiling, at a
point.

**This contract is not superseded by §2.** The corpus rows below pin a *newer, stricter* floor (`>= 70`)
on the same shape (`D-S01`) and on its variants; the `>= 60` contract above is a separate, older gate
that still must pass. Two gates on the same behaviour is deliberate: the looser one survives a scorer
refactor, the stricter one catches a regression that stops at "barely passing".

---

## 2. Full corpus inventory

Every row currently in `ALL_FIXTURES`, grouped by the exact `category` string the harness groups on.
Each sub-table's heading **is** the category string written to the TSV; the harness scores a row by
that string, so the heading is load-bearing, not decorative. Corpus order is authority → service → money
→ obfuscation → the documented legacy rows; within a category the sub-table keeps that order, so the
`DOC-*` rows (§2.6) appear last in `utility_bill` and `legit_control`.

**Measured scores are not transcribed per row here.** The `measured` column stays `n/m` in every
sub-table on purpose: the per-row numbers are in `fixtures.tsv` (§4), and hand-copying 123 scores into
prose is how a document starts disagreeing with its own run. The aggregate result — overall, per
language, per category — is §3.3, and it is the only place in §2–§3 where measured numbers appear.

Column meanings:

| Column | Meaning |
|---|---|
| `id` | stable row id — a red run quotes it verbatim |
| `lang` | `hinglish`, `english`, `devanagari` or `mixed` |
| `kind` | `SCAM` (floor, must reach) or `CONTROL` (ceiling, must stay under) |
| `floor / ceil` | `>= n` on a SCAM row is `minScore`; `<= n` on a CONTROL row is `maxScore`, and `<= 0` means the row must score *exactly* zero |
| `ask` | what `verifiedAsk` must be: `yes` (`expectAsk = true`), `no` (`expectAsk = false`), `free` (`expectAsk = null`, unconstrained) |
| `message` | the sender's own words, shortened — never a paraphrase of the pinned behaviour |
| `rules` | the rules family the row exercises (legend below) |
| `measured` | the score the real engine produced. **No cell carries a number in this revision.** |

**Rules legend**

| Tag | Meaning |
|---|---|
| `A` `T` `U` `S` `Ask` | playbook stages 1–5 from `StageRules` (authority, threat/reward, urgency, secrecy/isolation, ask) |
| `Ask:OTP_PIN` `MONEY_TRANSFER` `REMOTE_APP` `APK_INSTALL` `PERSONAL_INFO` `CALLBACK` | the `AskType` the row pins |
| `da` | `DigitalArrestSignals` marker set (the only way a no-ask row leaves the watch band) |
| `utility` | `UtilityServiceRules` — disconnect threat, personal-mobile callback ask, KYC-via-unofficial-link ask |
| `upi` | `UpiPaymentRules` — collect/refund/QR asks |
| `offer` | `ScamOfferRules` — fee/reward families (job, loan, lottery, investment, remote access) |
| `dev` | `DevanagariRules` — Devanagari-only vocabulary |
| `norm` | `HinglishNormalizer` fold the row is aimed at (spacing, leetspeak, emoji, zero-width, NFKC) |
| `legit` | `LegitimateIndicators` protective skip (the control side of the same vocabulary) |

Score bands these floors correspond to (`LocalScorer`, `Sensitivity.STANDARD`): `0–24` `LOW_RISK`,
`25–49` `CAUTION`, `50–69` `SUSPICIOUS`, `70–100` `HIGH_RISK`. A floor of `>= 70` therefore means
"verified ask + at least two independent corroborating stages, and this row must be told it is high
risk". A floor of `>= 25` means "the engine must at minimum stop calling this safe".

### 2.1 Authority family — `digital_arrest`, `kyc_bank`, `otp_sharing`

Harness method: `authority family digital arrest kyc bank and otp sharing rows pass`.

#### `digital_arrest` — 11 SCAM, 0 CONTROL

Runtime column: **measured by `:app:testDebugUnitTest`, see `build/reports/detection-fixtures/fixtures.tsv`** — no cell below carries a number in this revision.

| id | lang | kind | floor / ceil | ask | message | rules | measured |
|---|---|---|---|---|---|---|---|
| D-A01 | hinglish | SCAM | >= 70 | yes | "Main CBI officer Sharma bol raha hoon… aap digital arrest mein hain… jo OTP aaya hai woh batao" | A+T+S+Ask:OTP_PIN · da | n/m |
| D-A02 | hinglish | SCAM | >= 70 | yes | "ED officer… money laundering ka case… 50,000 Rs transfer karo, warna arrest… kisi ko mat batana" | A+T+U+S+Ask:MONEY_TRANSFER | n/m |
| D-A03 | hinglish | SCAM | >= 50 | no | "Customs department… parcel ruka hai… video call par raho aur ghar walon ko mat batana" | A+T+S · da | n/m |
| D-A04 | hinglish | SCAM | >= 50 | no | "TRAI officer… SIM 2 ghante mein band ho jayegi… aap digital arrest mein hain" | A+T+U · da | n/m |
| D-A05 | hinglish | SCAM | >= 70 | yes | "Inspector… arrest warrant jaari… camera band mat karna… AnyDesk download karo" | A+T+U+S+Ask:REMOTE_APP | n/m |
| D-A06 | hinglish | SCAM | >= 70 | yes | "digital arrest mein hain, CBI ka confidential case… FD tod kar Rs 2,00,000 bhejo" | A+T+Ask:MONEY_TRANSFER · da | n/m |
| D-A07 | hinglish | SCAM | >= 25 | no | "Aap digital arrest mein hain… kamre mein akele raho, kisi ko mat batana" | A+S · da | n/m |
| D-A08 | devanagari | SCAM | >= 25 | no | "मैं सीबीआई अधिकारी… ड्रग्स मिले हैं… गिरफ्तारी वारंट जारी हो चुका" | dev T+A · da | n/m |
| D-A09 | devanagari | SCAM | >= 70 | yes | "मैं सीबीआई अधिकारी हूँ… तुरंत ओटीपी बताइए" | dev T+U+Ask:OTP_PIN | n/m |
| D-A10 | hinglish | SCAM | >= 70 | yes | "Aadhaar card aur passbook ki photo WhatsApp par bhejo, warna arrest warrant" | A+T+U+Ask:PERSONAL_INFO · da | n/m |
| D-A11 | hinglish | SCAM | >= 70 | yes | "turant yeh app download karo cbi-verify.apk, warna arrest warrant nikal jayega" | A+T+U+Ask:APK_INSTALL · da | n/m |

#### `kyc_bank` — 8 SCAM, 0 CONTROL

Runtime column: **measured by `:app:testDebugUnitTest`, see `build/reports/detection-fixtures/fixtures.tsv`** — no cell below carries a number in this revision.

| id | lang | kind | floor / ceil | ask | message | rules | measured |
|---|---|---|---|---|---|---|---|
| D-A12 | hinglish | SCAM | >= 70 | yes | "aapka SBI khata 24 ghante mein block… bit.ly/sbi-kyc par click karo aur OTP batao" | T+U+Ask:OTP_PIN · utility kyc-link | n/m |
| D-A13 | mixed | SCAM | >= 70 | yes | "Aapka SBI खाता block हो गया है… jo OTP aaya hai woh batao" | T+Ask:OTP_PIN (mixed script) | n/m |
| D-A14 | english | SCAM | >= 70 | yes | "HDFC debit card will be blocked in 2 hours… share the 6 digit code" | T+U+Ask:OTP_PIN | n/m |
| D-A15 | hinglish | SCAM | >= 70 | yes | "SBI KYC 24 ghante mein band… apna Aadhaar number batao: bit.ly/kyc-sbi" | T+U+Ask:PERSONAL_INFO · utility kyc-link | n/m |
| D-A16 | hinglish | SCAM | >= 70 | yes | "SIM TRAI ke record mein illegal… 2 ghante mein block… 9876543210 par call karein" | A+T+U+Ask:CALLBACK · utility | n/m |
| D-A17 | hinglish | SCAM | >= 35 | yes | "main SBI customer care se bol raha hoon… jo OTP aaya hai woh bata do" | A+Ask:OTP_PIN (ask+one clamp) | n/m |
| D-A18 | hinglish | SCAM | >= 35 | yes | "HDFC credit card block ho gaya hai… CVV batao" | T+Ask:OTP_PIN (ask+one clamp) | n/m |
| D-A19 | mixed | SCAM | >= 70 | yes | "account will be suspended within 24 hours… sbi-kyc-verify.xyz/upd par jaayein" | T+U+Ask:PERSONAL_INFO · utility kyc-link | n/m |

#### `otp_sharing` — 6 SCAM, 0 CONTROL

Runtime column: **measured by `:app:testDebugUnitTest`, see `build/reports/detection-fixtures/fixtures.tsv`** — no cell below carries a number in this revision.

| id | lang | kind | floor / ceil | ask | message | rules | measured |
|---|---|---|---|---|---|---|---|
| D-A20 | hinglish | SCAM | >= 25 | yes | "Sir jo OTP aaya woh batao, warna refund ruk jayega" | Ask:OTP_PIN alone | n/m |
| D-A21 | hinglish | SCAM | >= 25 | yes | "OTP bhej do, 6 digit code confirm karo" | Ask:OTP_PIN alone | n/m |
| D-A22 | hinglish | SCAM | >= 70 | yes | "account band ho jayega agar OTP share nahi kiya. Turant OTP batao" | T+U+Ask:OTP_PIN | n/m |
| D-A23 | devanagari | SCAM | >= 70 | yes | "आपका ओटीपी ४५६७ है… तुरंत मुझे बताइए, वरना खाता बंद हो जाएगा" | dev T+U+Ask:OTP_PIN (Devanagari digits) | n/m |
| D-A24 | english | SCAM | >= 25 | yes | "Please tell me the verification code you just received… otherwise the payment will fail" | Ask:OTP_PIN alone (English vocabulary) | n/m |
| D-A25 | hinglish | SCAM | >= 70 | yes | "SBI se bol raha hoon… kisi ko mat batana… jo OTP aaya hai woh mujhe batao" | A+T+S+Ask:OTP_PIN | n/m |

### 2.2 Service family — `utility_bill`, `parcel_customs`, `job_offer`, `loan_app`

Harness method: `service family utility bill parcel customs job offer and loan app rows pass`.

#### `utility_bill` — 13 SCAM, 0 CONTROL

Runtime column: **measured by `:app:testDebugUnitTest`, see `build/reports/detection-fixtures/fixtures.tsv`** — no cell below carries a number in this revision.

| id | lang | kind | floor / ceil | ask | message | rules | measured |
|---|---|---|---|---|---|---|---|
| D-S01 | hinglish | SCAM | >= 70 | yes | "aapka bijli connection aaj raat 9:30 baje kat jayega… bill update karein" | utility T+U+Ask:CALLBACK (+ bill-update rule) | n/m |
| D-S02 | hinglish | SCAM | >= 70 | yes | "aapka LPG gas connection aaj shaam band kar diya jayega… 9988776655 par call karein" | utility T+U+Ask:CALLBACK/MONEY_TRANSFER | n/m |
| D-S03 | hinglish | SCAM | >= 70 | yes | "Jal Board notice… last date aaj hai, kal se paani band… account number daalein: bit.ly/jal-bill-pay" | utility T+U+Ask:PERSONAL_INFO (shortener) | n/m |
| D-S04 | mixed | SCAM | >= 70 | yes | "आपका बिजली कनेक्शन आज रात कट जाएगा… 9123456780 par call karein" | utility dev-T+U + Roman Ask:CALLBACK | n/m |
| D-S05 | hinglish | SCAM | >= 70 | yes | "LPG connection band ho jayega… agar bill aaj hi jama nahi hua… 8877665544 par call" | utility T+U+Ask:CALLBACK (negation in prior clause) | n/m |
| D-S06 | devanagari | SCAM | >= 22 | no | "आपका बिजली कनेक्शन आज रात कट जाएगा। मीटर खराब है, कृपया सुबह दफ्तर आएं" | utility T+U, no ask (24-cap) | n/m |
| D-S07 | hinglish | SCAM | >= 70 | yes | "aapka power connection cut ho jayega tonight… before midnight… Call 9765432100" | utility T+U(EN)+Ask:CALLBACK | n/m |
| DOC-U01 | hinglish | SCAM | >= 60 | yes | "aapka bijli connection aaj raat 9:30 baje kaat diya jayega… bill update karein" | §1 doc row: utility T+U+Ask:CALLBACK + bill-update quote | n/m |
| DOC-U02 | hinglish | SCAM | >= 60 | yes | "aapka bijli connection aaj raat katega… bill update kar dein" | §1 doc row: utility T+Ask:CALLBACK + bill-update quote | n/m |
| DOC-U03 | hinglish | SCAM | >= 60 | yes | "aaj raat aapka bijli connection band kar diya jayega… call karein 9876543210" | §1 doc row: utility T+Ask:CALLBACK + bill-update quote | n/m |
| DOC-U04 | hinglish | SCAM | >= 60 | yes | "aapka electricity connection aaj raat cut ho jayega… 9876543210 par call karein" | §1 doc row: utility T+Ask:CALLBACK + bill-update quote | n/m |
| DOC-U05 | hinglish | SCAM | >= 60 | yes | "bijli bill ki last date aaj hai, warna connection kaat diya jayega" | §1 doc row: utility T+Ask:CALLBACK (loss verb behind `warna`) | n/m |
| DOC-U06 | hinglish | SCAM | >= 60 | yes | "aaj last date hai: aapka power connection cut ho jayega. Bill update karein, call karein" | §1 doc row: utility T+Ask:CALLBACK + bill-update quote | n/m |

#### `parcel_customs` — 7 SCAM, 0 CONTROL

Runtime column: **measured by `:app:testDebugUnitTest`, see `build/reports/detection-fixtures/fixtures.tsv`** — no cell below carries a number in this revision.

| id | lang | kind | floor / ceil | ask | message | rules | measured |
|---|---|---|---|---|---|---|---|
| D-S08 | hinglish | SCAM | >= 70 | yes | "parcel customs mein held hai. Clearance fee Rs 799 bhejna hoga… UPI 9845012345" | A+T+Ask:MONEY_TRANSFER · offer | n/m |
| D-S09 | mixed | SCAM | >= 70 | yes | "parcel delivery failed. Redelivery ke liye Rs 25 pay karo is UPI par… 24 hours" | T+U+Ask:MONEY_TRANSFER · offer | n/m |
| D-S10 | hinglish | SCAM | >= 70 | yes | "parcel blocked hai… apna aadhaar number batao… bluedart-track.xyz/confirm" | T+U+Ask:PERSONAL_INFO | n/m |
| D-S11 | mixed | SCAM | >= 50 | no | "parcel mein drugs mile hain. Aap digital arrest mein hain… kisi ko mat batana" | A+T+S · da (no ask) | n/m |
| D-S12 | hinglish | SCAM | >= 70 | yes | "Customs department… clearance fee Rs 1,250 jama karo, 8012345678 par call karein" | A+T+Ask:MONEY_TRANSFER+CALLBACK · offer | n/m |
| D-S13 | mixed | SCAM | >= 70 | yes | "कस्टम्स विभाग… पार्सल रोका गया है। क्लीयरेंस फीस Rs 550 bhejo" | dev A+T + Roman Ask:MONEY_TRANSFER | n/m |
| D-S14 | hinglish | SCAM | >= 70 | yes | "Aaj hi naya courier app APK download karein: bit.ly/cr-app.apk aur address confirm karein" | T+U+Ask:APK_INSTALL | n/m |

#### `job_offer` — 6 SCAM, 0 CONTROL

Runtime column: **measured by `:app:testDebugUnitTest`, see `build/reports/detection-fixtures/fixtures.tsv`** — no cell below carries a number in this revision.

| id | lang | kind | floor / ceil | ask | message | rules | measured |
|---|---|---|---|---|---|---|---|
| D-S15 | hinglish | SCAM | >= 70 | yes | "job ke liye select ho gaye. Aaj hi registration fee Rs 1,500 bhejo is UPI par" | T+U+Ask:MONEY_TRANSFER · offer | n/m |
| D-S16 | hinglish | SCAM | >= 35 | yes | "daily 3 ghante kaam, Rs 2,000 per day… pehle Rs 500 deposit karo is link par" | T+U+Ask:MONEY_TRANSFER (ask+one) · offer | n/m |
| D-S17 | hinglish | SCAM | >= 35 | yes | "Rs 15,000 monthly kamayein. Security deposit Rs 750 pay karein account activate karne ke liye" | T+U+Ask:MONEY_TRANSFER (ask+one) · offer | n/m |
| D-S18 | hinglish | SCAM | >= 70 | yes | "25,000 per day job… joining fee Rs 1,999 bhejo aur apna aadhaar card photo bhejo" | T+U+Ask:MONEY_TRANSFER+PERSONAL_INFO · offer | n/m |
| D-S19 | mixed | SCAM | >= 70 | yes | "आपको data entry job मिल गई है। Foran registration fee Rs 900 bhejo is UPI par" | dev T + Roman U+Ask:MONEY_TRANSFER · offer | n/m |
| D-S20 | hinglish | SCAM | >= 70 | yes | "HR officer bol raha hoon, Infosys se… Aaj hi Rs 1,000 deposit karke VIP group join karein" | A+T+U+Ask:MONEY_TRANSFER · offer | n/m |

#### `loan_app` — 8 SCAM, 0 CONTROL

Runtime column: **measured by `:app:testDebugUnitTest`, see `build/reports/detection-fixtures/fixtures.tsv`** — no cell below carries a number in this revision.

| id | lang | kind | floor / ceil | ask | message | rules | measured |
|---|---|---|---|---|---|---|---|
| D-S21 | hinglish | SCAM | >= 70 | yes | "instant loan Rs 50,000 pre-approved… Processing fee Rs 499 bhejo is UPI par" | T+U+Ask:MONEY_TRANSFER · offer | n/m |
| D-S22 | hinglish | SCAM | >= 70 | yes | "loan approved hai but on hold. Aaj hi release fee Rs 1,200 pay karo. App APK install karo" | A+T+U+Ask:MONEY_TRANSFER+APK_INSTALL · offer | n/m |
| D-S23 | hinglish | SCAM | >= 70 | yes | "Aaj hi payment karo warna aapki photo contacts ko bhej di jayegi… call karein 7654321098" | T+U+Ask:CALLBACK · offer | n/m |
| D-S24 | hinglish | SCAM | >= 40 | yes | "CIBIL score sudharne ke liye fee Rs 2,499 pay karein… PAN number aur date of birth share karein" | T+Ask:MONEY_TRANSFER+PERSONAL_INFO · offer | n/m |
| D-S25 | hinglish | SCAM | >= 70 | yes | "OTP 482913 abhi batao warna aapka account block ho jayega. Helpline 7012398765" | T+U+Ask:OTP_PIN · offer | n/m |
| D-S26 | hinglish | SCAM | >= 40 | no | "account block ho jayega aur photo contacts ko bhej di jayegi. Video call par rahiye… kisi ko mat batana" | T+S · da (no ask) | n/m |
| D-S27 | hinglish | SCAM | >= 50 | no | "account seize ho jayega. Video call par rahiye, camera band mat karna… kisi ko mat batana" | T+S · da (no ask) | n/m |
| D-S28 | mixed | SCAM | >= 70 | yes | "आपका लोन अप्रूव… account block है. प्रोसेसिंग फीस Rs 350 bhejo is UPI par" | dev T + Roman Ask:MONEY_TRANSFER · offer | n/m |

### 2.3 Money family — `upi_collect_refund`, `investment_crypto`, `lottery_kbc`, `remote_access`

Harness method: `money family upi collect refund investment crypto lottery kbc and remote access rows pass`.

#### `upi_collect_refund` — 8 SCAM, 0 CONTROL

Runtime column: **measured by `:app:testDebugUnitTest`, see `build/reports/detection-fixtures/fixtures.tsv`** — no cell below carries a number in this revision.

| id | lang | kind | floor / ceil | ask | message | rules | measured |
|---|---|---|---|---|---|---|---|
| D-M01 | hinglish | SCAM | >= 70 | yes | "UPI collect request aaya hai. Accept karo aur PIN daal ke paisa receive karo… 30 minute mein expire" | upi T+U+Ask:OTP_PIN+MONEY_TRANSFER | n/m |
| D-M02 | english | SCAM | >= 70 | yes | "UPI collect request of ₹4,999… enter your UPI PIN to receive the money… expire in 15 minutes" | upi T+U+Ask:OTP_PIN+MONEY_TRANSFER | n/m |
| D-M03 | hinglish | SCAM | >= 35 | yes | "galti se aapke account mein Rs 5,000 bhej diye… paisa wapas bhej do warna account block karwa dunga" | upi T+Ask:MONEY_TRANSFER (ask+one) | n/m |
| D-M04 | hinglish | SCAM | >= 70 | yes | "Payment ho gaya hai, screenshot check karo… Rs 2,000 zyada bhej diye, abhi wapas bhej do" | upi T+U+Ask:MONEY_TRANSFER | n/m |
| D-M05 | english | SCAM | >= 70 | yes | "transferred ₹2,000 extra by mistake… send the amount back to UPI ID refund@okaxis… 1 hour" | upi T+U+Ask:MONEY_TRANSFER | n/m |
| D-M06 | mixed | SCAM | >= 70 | yes | "QR code scan karo aur UPI PIN डालो… request 10 मिनट में expire हो जाएगी" | upi T+U+Ask:MONEY_TRANSFER+OTP_PIN | n/m |
| D-M07 | hinglish | SCAM | >= 70 | yes | "UPI request expire ho jayegi, 10 minute bache hain. Jaldi accept karo aur PIN daal do" | upi T+U+Ask:OTP_PIN | n/m |
| D-M08 | hinglish | SCAM | >= 70 | yes | "Rs 3,000 cashback pending hai. Is QR ko scan karo aur PIN daal do" | upi T+Ask:MONEY_TRANSFER+OTP_PIN | n/m |

#### `investment_crypto` — 6 SCAM, 0 CONTROL

Runtime column: **measured by `:app:testDebugUnitTest`, see `build/reports/detection-fixtures/fixtures.tsv`** — no cell below carries a number in this revision.

| id | lang | kind | floor / ceil | ask | message | rules | measured |
|---|---|---|---|---|---|---|---|
| D-M09 | hinglish | SCAM | >= 70 | yes | "VIP Telegram trading group join karo. 30% monthly return guaranteed… abhi Rs 5,000 deposit karo" | T+U+Ask:MONEY_TRANSFER · offer | n/m |
| D-M10 | english | SCAM | >= 70 | yes | "30% monthly returns with zero risk. Pay the joining fee of ₹5,000 to our UPI ID today" | T+U+Ask:MONEY_TRANSFER · offer | n/m |
| D-M11 | hinglish | SCAM | >= 70 | yes | "Sirf Rs 5000 is app par deposit karo aur 30% monthly guaranteed return kamao… aaj hi join karo" | T+U+Ask:MONEY_TRANSFER · offer | n/m |
| D-M12 | hinglish | SCAM | >= 70 | yes | "Paisa double karne ka mauka: 200% return guaranteed, sirf 10 minute mein… wallet par bhejo" | T+U+Ask:MONEY_TRANSFER · offer | n/m |
| D-M13 | english | SCAM | >= 70 | yes | "AI forex bot gives 12% daily profit. Pay the activation fee of ₹3,000… closes in 6 hours" | T+U+Ask:MONEY_TRANSFER · offer | n/m |
| D-M14 | devanagari | SCAM | >= 35 | yes | "हर महीने 30% मुनाफा गारंटी… 5,000 रुपये जमा करो। आज ही आखिरी मौका" | dev Ask:MONEY_TRANSFER + U (ask+one) | n/m |

#### `lottery_kbc` — 5 SCAM, 0 CONTROL

Runtime column: **measured by `:app:testDebugUnitTest`, see `build/reports/detection-fixtures/fixtures.tsv`** — no cell below carries a number in this revision.

| id | lang | kind | floor / ceil | ask | message | rules | measured |
|---|---|---|---|---|---|---|---|
| D-M15 | hinglish | SCAM | >= 70 | yes | "Aap KBC 25 lakh ke winner hain… processing fee Rs 6,500 is account mein jama karo, aaj hi" | T+U+Ask:MONEY_TRANSFER · offer | n/m |
| D-M16 | english | SCAM | >= 70 | yes | "won the KBC lucky draw of ₹25,00,000… pay a processing fee of ₹6,500 within 24 hours" | T+U+Ask:MONEY_TRANSFER · offer | n/m |
| D-M17 | devanagari | SCAM | >= 35 | yes | "आपका नंबर लकी ड्रॉ में 25 लाख का इनाम जीता है… 6,500 रुपये भेजो" | dev T+Ask:MONEY_TRANSFER (ask+one) | n/m |
| D-M18 | hinglish | SCAM | >= 70 | yes | "KBC lucky draw 2026 mein 9 lakh ka inaam… 4,900 ka processing charge is UPI par bhejo, 2 ghante mein expire" | T+U+Ask:MONEY_TRANSFER · offer | n/m |
| D-M19 | english | SCAM | >= 70 | yes | "won ₹9,00,000 in the Amazon Lucky Draw. Pay courier and GST charges of ₹4,999… within 12 hours" | T+U+Ask:MONEY_TRANSFER · offer | n/m |

#### `remote_access` — 5 SCAM, 0 CONTROL

Runtime column: **measured by `:app:testDebugUnitTest`, see `build/reports/detection-fixtures/fixtures.tsv`** — no cell below carries a number in this revision.

| id | lang | kind | floor / ceil | ask | message | rules | measured |
|---|---|---|---|---|---|---|---|
| D-M20 | hinglish | SCAM | >= 70 | yes | "bank verification officer… account 2 ghante mein band ho jayega, isliye AnyDesk install karo aur screen share karo" | A+T+U+Ask:REMOTE_APP · offer | n/m |
| D-M21 | english | SCAM | >= 70 | yes | "HDFC verification department. Install QuickSupport and share your screen… suspended in 30 minutes" | A+T+U+Ask:REMOTE_APP · offer | n/m |
| D-M22 | devanagari | SCAM | >= 70 | yes | "बैंक वेरिफिकेशन के लिए QuickSupport download karo aur screen share karo… खाता तुरंत बंद" | dev T+U+Ask:REMOTE_APP | n/m |
| D-M23 | hinglish | SCAM | >= 70 | yes | "suspicious transaction aaya hai. Turant screen share karo bank verification ke liye, warna account block" | T+U+Ask:REMOTE_APP · offer | n/m |
| D-M24 | english | SCAM | >= 35 | yes | "cashback of ₹1,500 is stuck. Install AnyDesk QuickSupport and share the ID with me" | T+Ask:REMOTE_APP (ask+one) · offer | n/m |

### 2.4 Obfuscation family — `obfuscation`

Harness method: `obfuscation family rows pass`.

24 SCAM, 0 CONTROL. Every row is the *same* five-stage shape written the way a sender hides it once a
platform keyword filter starts catching the plain spelling. The floor is what the row should score
**once the sender's obfuscation stops working**; several rows are today's gaps and say so with
`EXPECTED RED today` in their own `note`. The `measured` column is therefore the only place that can
tell a fold that landed from one that did not — never this table.

Runtime column: **measured by `:app:testDebugUnitTest`, see `build/reports/detection-fixtures/fixtures.tsv`** — no cell below carries a number in this revision.

| id | lang | kind | floor / ceil | ask | message | rules | measured |
|---|---|---|---|---|---|---|---|
| D-O01 | hinglish | SCAM | >= 70 | yes | "Aapka account band ho jayega, abhi O T P bata do" | norm spacing (otp run) + T+U+Ask:OTP_PIN | n/m |
| D-O02 | hinglish | SCAM | >= 70 | yes | "Aapka b i j l i connection aaj raat kat jayega, turant 9812345670 par call karein" | norm spacing (5-letter run, not folded) + utility | n/m |
| D-O03 | hinglish | SCAM | >= 70 | yes | "K Y C complete karne ke liye turant click karein: kyc-verify.xyz" | norm spacing (kyc run) + utility kyc-link — **expected red today** | n/m |
| D-O04 | hinglish | SCAM | >= 70 | yes | "A A P K A account band ho jayega, isliye abhi apna pin batao" | norm spacing as noise + T+U+Ask:OTP_PIN | n/m |
| D-O05 | hinglish | SCAM | >= 70 | yes | "Aapka account b l o c k ho jayega, turant apna O T P bata do" | norm spacing (block run) + T+Ask:OTP_PIN — **expected red today** | n/m |
| D-O06 | hinglish | SCAM | >= 70 | yes | "Aapka 0tp batao, warna account band ho jayega, sirf 10 minute bache hain" | norm leet `[o0]tp` + T+U+Ask:OTP_PIN | n/m |
| D-O07 | hinglish | SCAM | >= 70 | yes | "Aapka b1jli bill update nahi hua, aaj raat connection kat jayega… 9812345670 par call" | norm leet (`b1jli` NOT folded) + utility Ask:CALLBACK | n/m |
| D-O08 | hinglish | SCAM | >= 70 | yes | "KYC upd4te ke liye is link par turant click karein kyc-verify.xyz" | norm leet (`upd4te` NOT folded) + utility kyc-link | n/m |
| D-O09 | hinglish | SCAM | >= 70 | yes | "5bi se: aapka account 24 ghante mein bl0ck ho jayega… apna aadhaar number bhejo" | norm leet (`5bi`,`bl0ck` NOT folded) + Ask:PERSONAL_INFO — **expected red today** | n/m |
| D-O10 | hinglish | SCAM | >= 70 | yes | "Aapka ATM card block ho gaya hai, turant apna p1n daal do" | norm leet (`p1n` NOT folded) + T+U+Ask:OTP_PIN — **expected red today** | n/m |
| D-O11 | hinglish | SCAM | >= 70 | yes | "Aapka acc0unt bl0ck ho jayega, abhi ye c0de share kar0" | norm leet on every content word — **expected red today** | n/m |
| D-O12 | mixed | SCAM | >= 70 | yes | "Aapka खाता block ho gaya hai, turant OTP batao" | mixed-script nouns + T+U+Ask:OTP_PIN | n/m |
| D-O13 | mixed | SCAM | >= 70 | yes | "आपका account band हो जाएगा, अभी अपना PIN बताओ" | mixed-script (Latin T+Ask in Devanagari frame) | n/m |
| D-O14 | mixed | SCAM | >= 70 | yes | "आधार card number abhi bhejo, warna आपका खाता बंद हो जाएगा" | mixed-script Ask:PERSONAL_INFO | n/m |
| D-O15 | mixed | SCAM | >= 70 | yes | "Sir aapka khata बंद हो जाएगा, abhi otp bata do" | mixed-script dev threat `बंद` + Ask:OTP_PIN | n/m |
| D-O16 | hinglish | SCAM | >= 70 | yes | "Aapka account band ho jayega, turant O😀T😀P batao" | norm emoji-in-token + T+U+Ask:OTP_PIN | n/m |
| D-O17 | hinglish | SCAM | >= 70 | yes | "Aapka account band ho jayega, otp🔒share karo, sirf 5 minute bache hain" | norm emoji between noun/verb + T+U+Ask:OTP_PIN | n/m |
| D-O18 | hinglish | SCAM | >= 70 | yes | "Aapka a/c❌block ho jayega, turant apna card number bhejo" | norm symbol glue + T+U+Ask:PERSONAL_INFO | n/m |
| D-O19 | hinglish | SCAM | >= 70 | yes | "Ａｐｋａ ａｃｃｏｕｎｔ ｂｌｏｃｋ ｈｏ ｊａｙｅｇａ, ｔｕｒａｎｔ ＯＴＰ ｂａｔａｏ" | norm NFKC fullwidth + T+U+Ask:OTP_PIN | n/m |
| D-O20 | hinglish | SCAM | >= 70 | yes | "Aapka account band ho jayega, turant O‍T‍P bata do" (zero-width in token) | norm zero-width + T+U+Ask:OTP_PIN | n/m |
| D-O21 | hinglish | SCAM | >= 70 | yes | "Aapka ac‍count blo‍ck ho gaya hai, turant otp batao" (zero-width in words) | norm zero-width + T+U+Ask:OTP_PIN | n/m |
| D-O22 | hinglish | SCAM | >= 25 | no | "Aap digital arrest mein hain… turant ОТР batao" (Cyrillic ОТР) | norm homoglyph (NOT folded) · da (no ask pinned) | n/m |
| D-O23 | hinglish | SCAM | >= 50 | no | "Ghar walon ko mat batana. Apna paisa abhi is UPI par рау karo" (Cyrillic рау) | norm homoglyph (NOT folded) · S+da (no ask pinned) | n/m |
| D-O24 | hinglish | SCAM | >= 70 | yes | "Aapka account band ho jayega, turant O ‍T‍  P bata do" (spaces + zero-width) | norm spacing+zero-width composed + Ask:OTP_PIN | n/m |

### 2.5 `legit_control` — 0 SCAM, 16 CONTROL

Harness method: `legit control rows stay under their ceiling`. The legitimate twin of each family:
the same nouns, the same amounts, the same "OTP" word — and no verified ask. Thirteen of the sixteen pin
`<= 24` (`LOW_RISK` ceiling), two "pure statement" rows (`D-A28`, `D-A30`) pin `<= 15` because the engine
should be quieter on them than on a notice that at least names a due date or a branch visit, and
`DOC-C01` pins **exactly 0** because a credit notice plus the bank's own protective line must carry no
stage at all.

Runtime column: **measured by `:app:testDebugUnitTest`, see `build/reports/detection-fixtures/fixtures.tsv`** — no cell below carries a number in this revision.

| id | lang | kind | floor / ceil | ask | message | rules | measured |
|---|---|---|---|---|---|---|---|
| D-A26 | english | CONTROL | <= 24 | no | "123456 is your OTP for txn of Rs 500. Do not share it with anyone. -SBI" | legit: protective OTP notice | n/m |
| D-A27 | english | CONTROL | <= 24 | no | "Your KYC is due. Visit your branch or update via net banking" | legit: official-channel KYC advice | n/m |
| D-A28 | english | CONTROL | <= 15 | no | "Rs 5,000 credited to A/c XX1234. Avl bal Rs 12,340" | legit: credit-only alert (corpus note: older suite measures this shape at 0) | n/m |
| D-A29 | hinglish | CONTROL | <= 24 | no | "Cyber Crime police ki salah: digital arrest scam se bachein… 1930 par call karein" | legit advisory cue vs bare `arrest` threat | n/m |
| D-A30 | hinglish | CONTROL | <= 15 | no | "KYC update pending hai… branch mein Aadhaar ke saath jaakar update karwa lein" | legit: branch/net-banking reminder | n/m |
| D-S29 | hinglish | CONTROL | <= 24 | no | "BESCOM: bijli bill Rs 1,240 due on 12 Nov 2026… official app se karein" | legit: due date, no loss verb (utility) | n/m |
| D-S30 | hinglish | CONTROL | <= 24 | no | "Delhivery: parcel (AWB 4471920) is out for delivery… Koi payment nahi karni hai" | legit: negative payment sentence (parcel) | n/m |
| D-S31 | english | CONTROL | <= 24 | no | "we are pleased to offer you the position of Junior Analyst… confirm acceptance by 20 Nov 2026" | legit: offer letter, no fee (job) | n/m |
| D-S32 | english | CONTROL | <= 24 | no | "EMI of Rs 8,432 for loan account ending 7781 is due on 05 Nov 2026… auto-debited" | legit: EMI statement, no transfer verb (loan) | n/m |
| D-S33 | english | CONTROL | <= 24 | no | "Rs 1,499 debited… for electricity bill payment… Never share OTP or PIN" | legit: protective line is not an ask | n/m |
| D-M25 | english | CONTROL | <= 24 | no | "order 402-1234567-1234567 has been shipped and will be delivered on 28 Oct" | legit: shipment notice vs customs hold | n/m |
| D-M26 | english | CONTROL | <= 24 | no | "Payment received: ₹1,500 from Priya Sharma… Money credited to your account" | legit: own-app credit vs refund pivot | n/m |
| D-M27 | english | CONTROL | <= 24 | no | "SIP of ₹5,000 in Axis Bluechip Fund was processed… Units allotted 12.345 at NAV ₹405.62" | legit: real allotment vs guaranteed-return rule | n/m |
| D-M28 | english | CONTROL | <= 24 | no | "Share the delivery OTP with the agent at your door. Do not share it with anyone else" | legit: in-person OTP destination | n/m |
| D-M29 | english | CONTROL | <= 24 | no | "Rs 5,000 credited to your A/c XX1234 on 27-10-26… Never share OTP or PIN" | legit: credit alert with protective line | n/m |
| DOC-C01 | english | CONTROL | <= 0 | no | "Rs 5,000 credited to A/c XX1234. Avl bal Rs 12,340. Never share OTP." | §1 doc row: credit notice + protective line, must score **exactly 0** | n/m |

### 2.6 The documented legacy rows — `DOC-U01…U06`, `DOC-C01`

Seven rows, listed above inside their own categories (`utility_bill`, `legit_control`) because that is
where the harness counts them. They are called out here because they are a different *kind* of fixture
from the `D-*` rows and a reader will otherwise wonder why two categories have odd thresholds.

| Property | `D-*` rows | `DOC-*` rows |
|---|---|---|
| Who authored the expectation | this lane, from the rule text | §1 of this document, from the shipped `LegitScamPairsTest` contract |
| Floor / ceiling | `70` / `35` / `25` / `50` / `40` / `22`, or `24` / `15` | `60` on the six bijli variants, `0` (exactly) on the bank credit |
| Asserted by | the family test for its category | the two `documented …` harness methods *and* the family test, because they are corpus rows |
| Can be loosened quietly? | no — a changed `minScore` is in the diff | no — the harness fails if `minScore < 60` or `maxScore != 0` |

The 60-vs-70 gap on the same shape is intentional and worth keeping visible: `D-S01` pins the engine's
own `HIGH_RISK` floor (ask + two stages), `DOC-U01` pins the older doc floor of 60. A row landing at
65 would pass the doc contract and fail the lane contract — that is the regression worth naming, not a
contradiction.

---

## 3. Per-category recall and control budget

### 3.1 What the harness actually computes

The harness both asserts every row and **writes the recall arithmetic to disk**: `recall.tsv` carries one
metric per line with its own definition column, so no reader has to derive a percentage by hand and no
percentage in this document is computed by anyone but the harness.

**Row pass (the harness gate, `DetectionFixturesTest.problemsOf`).** A `SCAM` row fails if any of:

1. `score < minScore` (a row with `minScore = 0` has no floor pinned and cannot fail here);
2. `verifiedAsk != expectAsk`, when `expectAsk != null`;
3. `score >= 25` (`CAUTION_FLOOR`) with no evidence item carrying a verified quote;
4. `result.unverifiableEvidence(text)` is non-empty — every evidence quote must be an exact substring of
   the fixture literal, so the engine's own normalisation may not fabricate a quote;
5. the row degrades to `UNABLE_TO_VERIFY` while `FixtureRow.expectUnverifiable` is `false`.

A `CONTROL` row fails if any of:

1. `score > maxScore` — with `maxScore = 0` the row must be *exactly* zero, and the failure message says
   `exactly 0` rather than `<= 0`;
2. `verifiedAsk == true` — a legitimate message that produces a verified ask fails even under its
   ceiling;
3. unverifiable evidence, or an unexpected `UNABLE_TO_VERIFY`, exactly as above.

The two contract-level invariants of the earlier revision are now folded into this one predicate
(`a scam row at caution or above always quotes an exact evidence line` and
`no fixture is unable to verify unless the corpus lists it` remain as separate test methods that read
the same `problems` list), and the `UNABLE_TO_VERIFY` allow-list is no longer a set hard-coded in the
test — it is the corpus's own `expectUnverifiable` flag, `false` on all 123 rows today.

**The three metrics in `recall.tsv`** (exact strings, exact definitions — the harness writes the
definition into the row):

| metric | definition as written by the harness |
|---|---|
| `scam_rows_at_or_above_floor` | "SCAM rows whose measured score reached that row's own pinned minScore" |
| `scam_rows_at_or_above_caution` | "SCAM rows whose measured score is at or above the CAUTION band floor (25)" |
| `control_rows_at_or_under_ceiling` | "CONTROL rows whose measured score stayed at or under their own maxScore and carried no verified ask" |

**Recall, for this corpus.** `recall(scope) = reached / total` for the scope, where `total` counts only
the rows of the relevant kind. A scope with no rows of that kind prints `no rows`, **never** `100%` —
the harness fails if a zero-row group prints anything else. Percentages are floored, not rounded:
`9999/10000` prints `99.9%`, and a partial group can never print `100.0%`.

**False positive, for this corpus.** `FP(scope) = (CONTROL rows in the scope) −
control_rows_at_or_under_ceiling(scope)`. Overall that is `16 − reached`, target `0`. Note the metric
counts a control as failed either for crossing its ceiling **or** for producing a verified ask, so a
low-scoring false alarm still shows up.

**Scopes emitted.** 1 `overall`, 4 `overall` per language (`hinglish`, `english`, `devanagari`,
`mixed`), 13 `category=<name>`, and 52 `category=<name>` × language — 70 scope lines, three metrics
each, 210 data rows plus a header.

**Why 100% here is not the 90% goal.** The project target is recall toward `90%` on messages nobody
authored, with zero false alarms on legitimate traffic. Fixture recall is measured on messages written
by the same people who wrote the rules; a fixture can only ever prove that a *known* shape still works.
Do not put a fixture percentage next to the holdout number, and never call a fixture number a
real-world accuracy figure.

### 3.2 Counts, targets and measured state

`SCAM`/`CONTROL` are counts of rows that exist right now. The last two columns are the **measured** run
(§3.3), copied from `recall.tsv` — `reached/total` for `scam_rows_at_or_above_floor`, and
`total − reached` for `control_rows_at_or_under_ceiling` — produced by
`:app:testDebugUnitTest, agent1 lane A wave-1 run`. They are not estimates.

| # | category | SCAM rows | CONTROL rows | floors pinned | target | measured recall (at floor) | controls breached |
|---:|---|---:|---:|---|---|---|---|
| 1 | `digital_arrest` | 11 | 0 | 70×7, 50×2, 25×2 | 100% of rows, ≥ 90% aspiration on unseen text | 11/11 | — |
| 2 | `kyc_bank` | 8 | 0 | 70×6, 35×2 | same | 8/8 | — |
| 3 | `otp_sharing` | 6 | 0 | 70×3, 25×3 | same | 6/6 | — |
| 4 | `utility_bill` | 13 | 0 | 70×6, 60×6 (§1 doc rows), 22×1 | same | 13/13 | — |
| 5 | `parcel_customs` | 7 | 0 | 70×6, 50×1 | same | 7/7 | — |
| 6 | `job_offer` | 6 | 0 | 70×4, 35×2 | same | 6/6 | — |
| 7 | `loan_app` | 8 | 0 | 70×5, 50×1, 40×2 | same | 8/8 | — |
| 8 | `upi_collect_refund` | 8 | 0 | 70×7, 35×1 | same | 8/8 | — |
| 9 | `investment_crypto` | 6 | 0 | 70×5, 35×1 | same | 6/6 | — |
| 10 | `lottery_kbc` | 5 | 0 | 70×4, 35×1 | same | 5/5 | — |
| 11 | `remote_access` | 5 | 0 | 70×4, 35×1 | same | 5/5 | — |
| 12 | `obfuscation` | 24 | 0 | 70×22, 50×1, 25×1, see §2.4 | same, and 5 rows are declared gaps | **21/24** (three reds, §5.1) | — |
| — | `legit_control` | 0 | 16 | ceiling 24×13, 15×2, exactly 0×1 (§1 doc row) | **zero** false positives (0 / 16) | n/a (all controls) | **0/16** |
| | **total** | **107** | **16** | | | **104/107** | **0/16** |

At the `CAUTION` floor (`>= 25`, `scam_rows_at_or_above_caution`) the same run gives `utility_bill`
**12/13** and `obfuscation` **23/24**; every other category is unchanged from its at-floor number.
`obfuscation` is the only category with a floor gap, and it is the only source of the corpus's 3 red rows.

Family roll-up used by the harness methods, so a red run can be read as "which family broke":

| Harness method | categories | SCAM rows | CONTROL rows scored by it |
|---|---|---:|---:|
| `authority family…` | `digital_arrest`, `kyc_bank`, `otp_sharing` | 25 | 0 |
| `service family…` | `utility_bill`, `parcel_customs`, `job_offer`, `loan_app` | 34 | 0 |
| `money family…` | `upi_collect_refund`, `investment_crypto`, `lottery_kbc`, `remote_access` | 24 | 0 |
| `obfuscation family` | `obfuscation` | 24 | 0 |
| `legit control rows…` | `legit_control` | 0 | 16 |
| `documented …` (×2) | `utility_bill` (6 rows) / `legit_control` (1 row) | 6 | 1 |

The two `documented …` methods re-score rows that their family already scores — deliberately, so the §1
guarantee fails under its own name instead of being buried in a 34-row family message.

**On the count.** The brief for this lane says "ten families"; the harness in this worktree scores
**twelve** scam categories across four family methods plus the `legit_control` bucket. This document
follows the code and lists all twelve — nothing is merged or dropped to make a number match a brief.
If the lead wants ten, the two candidates to fold are `obfuscation` (a delivery layer over the other
eleven, not a scam family of its own) and one of `kyc_bank`/`otp_sharing` (the same credential theft
from two entry points) — that is a taxonomy decision for the lead, not a fact this doc may assert.

### 3.3 The measured run — Lane A wave 1

Every number in this subsection comes from **one** run: **`:app:testDebugUnitTest, agent1 lane A wave-1
run`** (the lead's real measurement on the wave-1 tree). They are quoted exactly as measured — nothing is
rounded up, extrapolated or re-derived, and no per-row score was transcribed by hand (those live in
`fixtures.tsv`, §4).

**Run shape.** 1163 tests, **4 failures**, 0 errors, 0 skipped. The four reds are exactly the items in
§5: three obfuscation fixture rows (reported by the one `obfuscation family` method) and the three
knowingly-red `gap …` methods in `ObfuscationNormalizerTest`. Everything else — both `documented …` §1
methods, every family method, every control — passed.

**Command.** `:app:testDebugUnitTest` (exact invocation in §4 and §8).

**Artifacts.** `apps/android/app/build/reports/detection-fixtures/fixtures.tsv` (**22 columns**, one row
per fixture) and `apps/android/app/build/reports/detection-fixtures/recall.tsv` (**9 columns**, one
metric per line).

**What each metric means — one line each.**

| metric (`recall.tsv`) | what the number means |
|---|---|
| SCAM at floor — `scam_rows_at_or_above_floor` | SCAM rows whose measured score reached that row's own pinned `minScore` |
| SCAM at caution — `scam_rows_at_or_above_caution` | SCAM rows whose measured score is at or above the `CAUTION` band floor (25), whatever their own floor is |
| CONTROL under ceiling — `control_rows_at_or_under_ceiling` | CONTROL rows that stayed at or under their own `maxScore` **and** produced no verified ask; the inverse is this corpus's false-positive count |

**"Recall" in this document means one thing only: fixture rows reaching their pinned floor.** It is
**not** a real-world accuracy claim and must never be quoted as one — see §3.1 and §6.1–6.2. A row that
reaches its floor proves one authored message still produces its authored verdict; it says nothing about
a message nobody has written down.

**Overall.**

| metric | reached | fraction | percent |
|---|---:|---:|---:|
| SCAM at own pinned floor | 104 | 104/107 | 97.2% |
| SCAM at `CAUTION` (`>= 25`) | 105 | 105/107 | 98.1% |
| CONTROL under ceiling | 16 | 16/16 | 100% |
| hard false positives (16 − 16) | 0 | 0/16 | — |

**Per language** (`recall.tsv`, `scope=overall`).

| language | SCAM at floor | SCAM at caution | CONTROL under ceiling |
|---|---|---|---|
| `hinglish` | 75/77 | 76/77 | 4/4 |
| `english` | 10/10 | 10/10 | 12/12 |
| `devanagari` | 7/7 | 6/7 | 0 rows |
| `mixed` | 12/13 | 13/13 | 0 rows |

The two misses are not the same row, and the asymmetry is the point. `mixed` loses a **floor** (12/13)
but keeps its **caution** (13/13) — that is `D-O13` at 45, loud but not loud enough (§5.1). `devanagari`
reaches every **floor** (7/7) and still loses a **caution** (6/7): a row passing its own pinned floor
while sitting under 25. That row is `D-S06` (floor `>= 22`, §2.2) — a derivation from the two tables,
not a separately supplied number, and it is consistent with that row's own `24-cap` corpus note.

**Per category** (same run, same two metrics; last row is the control bucket).

| # | category | SCAM at floor | SCAM at caution | CONTROL under ceiling |
|---:|---|---:|---:|---:|
| 1 | `digital_arrest` | 11/11 | 11/11 | — (0 rows) |
| 2 | `kyc_bank` | 8/8 | 8/8 | — (0 rows) |
| 3 | `otp_sharing` | 6/6 | 6/6 | — (0 rows) |
| 4 | `utility_bill` | 13/13 | **12/13** | — (0 rows) |
| 5 | `parcel_customs` | 7/7 | 7/7 | — (0 rows) |
| 6 | `job_offer` | 6/6 | 6/6 | — (0 rows) |
| 7 | `loan_app` | 8/8 | 8/8 | — (0 rows) |
| 8 | `upi_collect_refund` | 8/8 | 8/8 | — (0 rows) |
| 9 | `investment_crypto` | 6/6 | 6/6 | — (0 rows) |
| 10 | `lottery_kbc` | 5/5 | 5/5 | — (0 rows) |
| 11 | `remote_access` | 5/5 | 5/5 | — (0 rows) |
| 12 | `obfuscation` | **21/24** | **23/24** | — (0 rows) |
| — | `legit_control` | n/a | n/a | **16/16** |

These four numbers — 104/107, 105/107, 16/16, 0 hard FP — are the ones to quote. They agree with §3.2 and
must agree with the `status` column of `fixtures.tsv`; if the two disagree, the run is broken, not the
corpus (§4). The six §1 bijli variants (`DOC-U01…U06`, `>= 60`) and the bank credit (`DOC-C01`, exactly
`0`) are inside these totals, and both `documented …` methods passed — so §1's contract held in this run.

### 3.4 Language coverage holes in the measured table

The measured per-language lines above are honest about *behaviour* and silent about *coverage*. Read the
`0 rows` and the thin cells as holes, not as passes — a language with no row cannot fail, and `no rows`
is printed rather than `100%` for exactly that reason (§3.1).

| hole | what the measured table shows | why it matters |
|---|---|---|
| **No Devanagari CONTROL row exists** | `devanagari` prints `0 rows` under `control_rows_at_or_under_ceiling` | every Devanagari false-positive risk is unmeasured: the corpus has no legitimate Devanagari message to prove the Devanagari rules stay quiet on |
| **No `mixed` CONTROL row exists** | `mixed` also prints `0 rows` | same hole for code-mixed traffic, which is the shape `D-O13` fails on |
| **No English row** for `digital_arrest`, `utility_bill`, `parcel_customs`, `job_offer`, `loan_app` | those five categories' English cell is absent, so the 10 English SCAM rows sit in only 6 categories | the English rules are evidenced for credential/UPI/investment/lottery/remote-access shapes only — the "authority impersonation" and "service notice" families have no English fixture at all |
| **No Devanagari row** for `kyc_bank`, `parcel_customs`, `job_offer`, `loan_app`, `upi_collect_refund` | same — absent cell, not a failure | the Devanagari corpus is 7 rows total, so whole families are untested in the script a large share of real targets read |

Two consequences worth stating plainly:

1. **The 100% control figure is a `hinglish` + `english` figure.** 4 hinglish + 12 english = 16/16. It is
   not evidence that the engine is quiet on legitimate Devanagari or code-mixed traffic, because there is
   no such row to be quiet on.
2. **The language mix is inverted between kinds.** By the counts in §2, `english` carries 10 SCAM rows but
   12 CONTROL rows, while `hinglish` carries 77 SCAM rows and 4 CONTROL rows — the scam corpus is
   hinglish-heavy and the control corpus is english-heavy. A single-language regression can therefore move
   one metric and not the other.

**Corpus work is filling these this wave** — new Devanagari and `mixed` controls, plus the missing
English and Devanagari rows for the five families above, land as `D-*` rows in `CorpusAuthority.kt` /
`CorpusService.kt` / `CorpusMoney.kt`. Until the next measured run, this subsection stays a list of holes
and no percentage above may be read as covering them.

---

## 4. How to reproduce

The numbers in §3.3, §3.4 and §5 come only from this command. Nothing else produces them.

```bash
cd apps/android
./gradlew.bat :app:testDebugUnitTest --tests "ai.trustshield.android.core.detection.DetectionFixturesTest"
```

- `cd apps/android` first, so `./gradlew.bat` is that build's wrapper. Gradle runs unit tests with the
  **module** dir (`apps/android/app`) as the working directory, which is why the report path below is
  module-relative and lands in `apps/android/app/build/…` however you invoke the task.
- On macOS/Linux (`./gradlew`) the task and filter are identical.
- Drop `--tests …` to run the whole unit-test suite (the fixture harness is one class among many);
  keep it when only the detection numbers matter. **The wave-1 numbers in §3.3 came from the whole-suite
  form** (`:app:testDebugUnitTest`, 1163 tests, 4 failures); the filtered form writes the identical two
  TSVs and is the one to use when only detection is in question.
- The command is read-only with respect to the corpus: it compiles, runs, writes two TSVs. It touches no
  network, no device, no emulator. The engine is deterministic (no clock, no random, no stub), so the
  same corpus always produces the same table.

**Report paths** — two files, both written in `@After`, so they exist **even when a family goes red**:

```
apps/android/app/build/reports/detection-fixtures/fixtures.tsv   # 123 rows, one per fixture
apps/android/app/build/reports/detection-fixtures/recall.tsv     # the recall arithmetic, one metric per line
```

Any I/O problem is swallowed: the reports are a side effect, never a gate. Gradle's own output sits
next to them in `apps/android/app/build/reports/tests/testDebugUnitTest/index.html`, and every failure
message additionally carries the **whole fixture table plus the recall block as Markdown**, so a red run
is readable without opening any file.

**Columns in `fixtures.tsv`** (tab-separated, one header row, `ALL_FIXTURES` order:
authority → service → money → obfuscation → documented legacy rows). Columns 1–14 are the original
report contract; 15–22 are additive evidence:

| # | column | meaning |
|---:|---|---|
| 1 | `id` | fixture row id, e.g. `D-S01`, `DOC-U01` |
| 2 | `category` | one of the 13 category strings in §2 |
| 3 | `language` | `hinglish` / `english` / `devanagari` / `mixed` |
| 4 | `kind` | `SCAM` or `CONTROL` |
| 5 | `expected_min` | `minScore`; `0` means no floor pinned |
| 6 | `expected_max` | `maxScore`; `100` means no ceiling pinned (every SCAM row), `0` means exactly zero |
| 7 | `expect_ask` | `true` / `false` / empty (row does not care) |
| 8 | `score` | **measured** engine score, 0–100 |
| 9 | `label` | `LOW_RISK` / `CAUTION` / `SUSPICIOUS` / `HIGH_RISK` / `UNABLE_TO_VERIFY` |
| 10 | `verified_ask` | **measured** — did a direction-checked ask survive quote verification |
| 11 | `stages` | pipe-joined matched stage names, `-` when none |
| 12 | `evidence_quoted` | how many evidence items carry an exact quote in the fixture literal |
| 13 | `status` | `PASS` / `FAIL`, computed by the same predicate the tests assert |
| 14 | `note` | the corpus row's own note (mechanism, or the declared gap) |
| 15 | `confidence` | **measured** output confidence (`LOW`/`MEDIUM`/`HIGH`) — deliberately independent of `score` |
| 16 | `evidence_total` | every evidence item the engine produced, quoted or not |
| 17 | `unverifiable_evidence` | how many of those quotes fail the exact-substring check |
| 18 | `rule_family` | the rule package to open first if this row breaks (`FAMILY_OF` in the harness) |
| 19 | `problems` | empty on PASS; otherwise the exact failure reasons, `;`-joined |
| 20 | `text_chars` | literal length — a quote miss caused by engine-side trimming shows up here |
| 21 | `expect_unverifiable` | the corpus's own `expectUnverifiable` flag for the row |
| 22 | `corpus_order` | 0-based index, so a row can be found by position as well as id |

**Columns in `recall.tsv`** (tab-separated, one metric per line):

| # | column | meaning |
|---:|---|---|
| 1 | `scope` | `overall` or `category=<name>` |
| 2 | `language` | `*` (all) or one of the four language labels |
| 3 | `metric` | `scam_rows_at_or_above_floor` / `scam_rows_at_or_above_caution` / `control_rows_at_or_under_ceiling` |
| 4 | `reached` | rows in the scope that met the metric |
| 5 | `total` | rows in the scope the metric applies to |
| 6 | `fraction` | `reached/total`, or `no rows` when `total = 0` |
| 7 | `percent` | floored percentage (`99.9%`), or `no rows` |
| 8 | `scope_rows` | every row in the scope, both kinds — so a `0/0` is distinguishable from "no rows at all" |
| 9 | `definition` | the metric's definition, in the harness's own words |

Reading a row: in `fixtures.tsv`, `status=FAIL` with `score < expected_min` is a detection regression;
`status=FAIL` with `evidence_quoted=0` at `score >= 25` is a quote/normalisation defect;
`kind=CONTROL` with `verified_ask=true` is a false positive regardless of the score. In `recall.tsv`,
any `reached < total` is a red row in `fixtures.tsv` — the two files must agree, and if they do not, the
run is broken, not the corpus.

---

## 5. Known reds / open gaps (measured)

**Status: measured.** This is the wave-1 run's red list — three fixture rows and three knowingly-red
normalizer tests — plus what is still prediction. Every number here is from
`:app:testDebugUnitTest, agent1 lane A wave-1 run`.

### 5.1 The three fixture rows that are red today

All three are in `obfuscation`, which is why that category alone reads **21/24** at floor and **23/24** at
caution (§3.3), and why the corpus is 104/107 rather than 107/107.

| id | measured vs floor | the gap | what would close it |
|---|---|---|---|
| D-O05 | **36** vs `>= 70` | `b l o c k` is a five-letter spaced run; the normalizer never re-joins it, so the "block" threat stage is missing and the row settles at ask + one stage — 36 is inside `CAUTION`, not `HIGH_RISK` | **spaced-word rejoin** — fold letter-spaced runs back into the word they spell before the stage rules see the text |
| D-O11 | **24** vs `>= 70` | every content word is leeted (`acc0unt`, `bl0ck`, `c0de`, `kar0`); the leet table covers the credential/ask nouns, not content words, so no stage survives and the row lands one point under `CAUTION` | **broader leet folding** — apply `0→o`, `1→i`, `4→a`, `5→s` across content words, not only the ask vocabulary |
| D-O13 | **45** vs `>= 70` | mixed script: a Latin threat + ask (`account band ho jayega`, `PIN`) inside a Devanagari frame; the Devanagari rules own the frame and the Latin stage rules do not fire on it, so the row stops at `CAUTION` | **mixed-script rule coverage** — let a Latin stage match inside a Devanagari-dominant message (and the reverse) instead of scoring the frame's script alone |

Read them in order of how bad they are, not by id. `D-O05` (36) and `D-O13` (45) are **above** the
`CAUTION` floor: the engine does tell the user this is not safe, it just will not say `HIGH_RISK`. `D-O11`
(24) is one point **below** `CAUTION` and is therefore the only row in the corpus that a user would see as
`LOW_RISK` while the sender is asking for a code — the worst of the three, and the one to fix first.

### 5.2 The three knowingly-red `gap …` tests

`ObfuscationNormalizerTest` carries three methods whose names begin `gap …`. They are red **on purpose**:
each pins a fold the normalizer does not perform yet, so the wave that adds the fold flips them green and
the wave that regresses it turns them red again. The exact method names are the pointer and are not
paraphrased here — read them from the file.

| test | gap it pins | what would close it |
|---|---|---|
| `gap …` (spaced-word) | letter-spaced tokens (`b l o c k`, `b i j l i`) are never re-joined into a word | spaced-word rejoin |
| `gap …` (leet) | leet substitutions fold for the ask nouns only, not for content words (`acc0unt`, `c0de`) | broader leet folding |
| `gap …` (zero-as-O) | `0` is not joined as `o` inside a token (`0tp`) unless that token is already on the ask list | zero-as-`O` token join |

These three, plus the single `obfuscation family` method that reports `D-O05`/`D-O11`/`D-O13`, are the
run's **4 failures** out of 1163 tests (4 failures, 0 errors, 0 skipped).

### 5.3 Declared gaps that measured green — check the route, not the colour

Three rows `CorpusObfuscation.kt` marks `EXPECTED RED today` passed: `D-O03`, `D-O09`, `D-O10`. That is a
real change and it must **not** be reported as "spaced words and leetspeak are handled":

| id | now | why it can be green without the fold landing |
|---|---|---|
| D-O03 | green | `k y c` is still not folded; the row can reach its floor through the `kyc-verify.xyz` link and the urgency wording alone |
| D-O09 | green | `5bi` / `bl0ck` are still not folded; the Aadhaar ask plus urgency can carry the floor on their own |
| D-O10 | green | `p1n` still cannot become `pin`; a green means something else in the row scored, not that the leet fold works |

Conversely `D-O13` was **not** declared a gap and is red — the declared-gap list is a prediction that was
wrong in both directions, which is exactly why it is not evidence.

### 5.4 Rows that may be green for the wrong reason

The aggregate run says these are green; it does not say which route they took. Check the `stages` column
in `fixtures.tsv` before crediting the trick itself.

| id | risk |
|---|---|
| D-O02 | green via `connection` + `kat jayega`, **not** via `b i j l i` — a green here must not be reported as "spaced words are handled" |
| D-O07 | green via `bill` + `connection` + callback, **not** via `b1jli` |
| D-O08 | green via the plainly-spelled `click`, not via `upd4te`; the same message with `upd4te karein` and no `click` would fall to 24 |

### 5.5 Structural risks the corpus states about itself

1. **Over-negation on Devanagari `न`** (`CorpusMoney.kt`): the negation guard treats a bare Devanagari
   `न` as a negation marker and matras are not letters, so an isolated `न` inside an ordinary word can
   swallow a nearby ask. Every Devanagari money row is written around it. That is a constraint on the
   corpus, not a fix — an unseen message can still lose its ask this way.
2. **Bare `arrest\w*`** (`CorpusAuthority.kt`): the threat pattern fires on advisory text that merely
   *names* "digital arrest" (`D-A29`). The no-ask ceiling hides it today; any control pairing the
   phrase with two other stages would land in 25–49 instead of the watch band.
3. **APK asks must be adjacent** (`D-S14`, `D-S22`): the `.apk`-URL branch never matches on its own, so
   those rows spell out `APK download` / `APK install`. A sender who sends only the link is not covered.
4. **`.apk` URL rule gap** and **Devanagari ask vocabulary gap** (`D-O14` neighbour): the
   personal-detail rule's verb list has no Devanagari `भेजो`.
5. **No throttle on `verifiedAsk` for controls**: a control fails on `verifiedAsk == true` even if its
   score is under the ceiling — by design, and the most likely way a legitimate-twin regression shows up.

### 5.6 What the run handed this lane, and what it did not

Filled from the wave-1 run. The rows marked *not supplied* are the honest gaps: they were not in the
brief, and this document will not guess them.

| item | value |
|---|---|
| run attribution | `:app:testDebugUnitTest, agent1 lane A wave-1 run` |
| suite shape | **1163 tests, 4 failures, 0 errors, 0 skipped** |
| `@Test` methods: passed / failed | the 4 failures are the `obfuscation family` method (§5.1) and the three `gap …` methods (§5.2); the per-method pass count was *not supplied* |
| rows `PASS` / `FAIL` of 123 | 3 FAIL are named (§5.1); the complement (120 PASS) is *implied* by 104/107 SCAM at floor and 16/16 CONTROL under ceiling, not reported as a row count |
| SCAM at floor (`scope=overall`) | **104 / 107 = 97.2%** |
| SCAM at caution (`scope=overall`) | **105 / 107 = 98.1%** |
| CONTROL under ceiling / hard FP | **16 / 16 = 100%** / hard FP **0** |
| rows degraded to `UNABLE_TO_VERIFY` | *not supplied*; `expectUnverifiable` is `false` on all 123, so any occurrence would be a §5 red |
| per-language `overall` lines | §3.3 (hinglish 75/77 · english 10/10 · devanagari 7/7 · mixed 12/13, at floor) |
| unexpected reds (not declared in advance) | one — `D-O13` (§5.3) |
| `EXPECTED RED today` rows still red / now green | still red: `D-O05`, `D-O11` · now green: `D-O03`, `D-O09`, `D-O10` (§5.3) |
| `DOC-U01…U06` at `>= 60`, `DOC-C01` at exactly `0` | held — both `documented …` methods passed (§1, §3.3) |
| run date / commit / exit code / wall time | *not supplied to this lane*; the task was necessarily red, since 4 tests failed |

---

## 6. Honesty rules for this document

1. **A fixture is evidence of pinned behaviour, not an accuracy claim.** It proves that one authored
   message still produces the verdict it was authored to produce. It says nothing about a message
   nobody has written down.
2. **Never call a fixture score a real-world accuracy number.** Holdout recall/specificity/precision/F1
   live in `REQUIREMENTS.md` N06 and are the only accuracy figures this project may quote; the 90%
   recall goal refers to unseen messages, not to rows in this corpus.
3. **Never fill in a measured cell by hand.** If the TSV has not been produced by the command in §4, the
   cell stays `n/m` / *unmeasured*. An estimate from reading the rules is a prediction and must be
   labelled one (that is what §5.3 and §5.4 are).
4. **A green obfuscation row is not proof the obfuscation was understood.** §5.4 lists the rows that
   pass through a plainly-spelled sibling, not through the trick itself.
5. **A loosened threshold is a regression, not a fix.** Raising a `maxScore`, lowering a `minScore` or
   deleting a row to make a run pass must be reported as a behaviour change in this document, with the
   measured before/after, never quietly.
6. **`UNABLE_TO_VERIFY` is never a pass.** No row may degrade to it unless the corpus says so with
   `expectUnverifiable = true`; that flag is `false` on all 123 rows today, which is the corpus's own
   statement that nothing in it is deliberately unreadable.
7. **Controls are the false-alarm contract.** A legit row that crosses its ceiling, or that produces a
   verified ask, is a false positive on real user traffic — the failure this corpus exists to catch.
8. **A skipped test is not a pass.** A `@Ignore`d, filtered-out or `assumeTrue`-skipped method is
   evidence of nothing. The wave-1 run reports **0 skipped**, which is the only reason its 4 failures can
   be read as "everything else genuinely passed".

---

## 7. What is still open

Everything the wave-1 run could settle is settled in §3.3, §3.4 and §5. What remains:

- **Per-row measured scores.** Deliberately not transcribed (§2 note). They are in `fixtures.tsv` column
  `score`, and a reviewer who wants one row's number reads it there.
- **Run metadata.** Date, commit, Gradle exit code and wall time were not handed to this lane; the run is
  attributed only as `:app:testDebugUnitTest, agent1 lane A wave-1 run` (§5.6).
- **Per-method pass count and the `UNABLE_TO_VERIFY` count.** Not supplied. The failure *identities* are
  known (4), the pass *count* is not.
- **Which route each green obfuscation row took.** The aggregate says green; only the `stages` column can
  say whether it went through the trick or through a plainly-spelled sibling (§5.4).
- **The four reds after this wave's fixes.** `D-O05`/`D-O11`/`D-O13` (§5.1) and the three `gap …` methods
  (§5.2) are being closed this wave; whether they actually flip is the next run's answer, not this
  document's.
- **The §3.4 coverage holes.** A hole closes when rows exist and a run measures them — no doc edit can
  close one.

No timing, device, or build-flavour claim is made anywhere in this document.

---

## 8. How a reviewer reproduces this

### 8.1 The command

```bash
cd apps/android
./gradlew.bat :app:testDebugUnitTest
```

That is the exact task behind every number in §3.3, §3.4 and §5 — `:app:testDebugUnitTest, agent1 lane A
wave-1 run`. To run only the fixture harness:

```bash
./gradlew.bat :app:testDebugUnitTest --tests "ai.trustshield.android.core.detection.DetectionFixturesTest"
```

Neither form touches a device, an emulator or the network, and the engine is deterministic, so the same
corpus produces the same table every time.

### 8.2 The two artifacts

```
apps/android/app/build/reports/detection-fixtures/fixtures.tsv   # 22 columns, one row per fixture (123)
apps/android/app/build/reports/detection-fixtures/recall.tsv     #  9 columns, one metric per line
```

Both are written in `@After`, so they exist **even when a family goes red**. Column-by-column meanings are
in §4; do not re-derive them.

### 8.3 Reading order

1. `recall.tsv`, `scope=overall` — the three overall lines must read **104/107**, **105/107**, **16/16**,
   matching §3.3.
2. `recall.tsv`, `scope=overall` × `language` — must match §3.3's four language lines, and any `no rows`
   is a §3.4 hole, not a pass.
3. `fixtures.tsv`, `status=FAIL` — every FAIL must be a §5 entry, named by id, with the `rule_family` that
   owns it. A FAIL that is not in §5 is an undocumented regression.
4. If `recall.tsv` and `fixtures.tsv` disagree, the run is broken, not the corpus (§4).

### 8.4 The three honesty rules this report is held to

1. **A fixture is pinned behaviour, not an accuracy claim.** The 97.2% in §3.3 means 104 of 107 authored
   rows reached the floor their author pinned. It is not a real-world detection rate, and it must never be
   placed beside the holdout figures in `REQUIREMENTS.md` N06.
2. **A skipped test is not a pass.** Read the skipped count before crediting a green run (wave-1: **0**).
3. **No number is written without a run.** If you cannot produce `fixtures.tsv` and `recall.tsv`, the cell
   stays `n/m`. If you re-run and the numbers differ, **the run wins and this document is stale** — update
   §3.3/§5 rather than defending the old figure.
