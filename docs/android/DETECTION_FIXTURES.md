# Android detection fixtures — Lane A evidence report

Lane A (detection quality) · branch `android/P4-detq-laneA-20261027` · app `apps/android`.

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

`SCAM`/`CONTROL` are counts of rows that exist right now. The last two columns are blank on purpose:
the lead pastes them straight out of `recall.tsv` (`reached`/`total` for
`scam_rows_at_or_above_floor`, and `total − reached` for `control_rows_at_or_under_ceiling`).

| # | category | SCAM rows | CONTROL rows | floors pinned | target | measured recall | controls breached |
|---:|---|---:|---:|---|---|---|---|
| 1 | `digital_arrest` | 11 | 0 | 70×7, 50×2, 25×2 | 100% of rows, ≥ 90% aspiration on unseen text | *unmeasured* | — |
| 2 | `kyc_bank` | 8 | 0 | 70×6, 35×2 | same | *unmeasured* | — |
| 3 | `otp_sharing` | 6 | 0 | 70×3, 25×3 | same | *unmeasured* | — |
| 4 | `utility_bill` | 13 | 0 | 70×6, 60×6 (§1 doc rows), 22×1 | same | *unmeasured* | — |
| 5 | `parcel_customs` | 7 | 0 | 70×6, 50×1 | same | *unmeasured* | — |
| 6 | `job_offer` | 6 | 0 | 70×4, 35×2 | same | *unmeasured* | — |
| 7 | `loan_app` | 8 | 0 | 70×5, 50×1, 40×2 | same | *unmeasured* | — |
| 8 | `upi_collect_refund` | 8 | 0 | 70×7, 35×1 | same | *unmeasured* | — |
| 9 | `investment_crypto` | 6 | 0 | 70×5, 35×1 | same | *unmeasured* | — |
| 10 | `lottery_kbc` | 5 | 0 | 70×4, 35×1 | same | *unmeasured* | — |
| 11 | `remote_access` | 5 | 0 | 70×4, 35×1 | same | *unmeasured* | — |
| 12 | `obfuscation` | 24 | 0 | 70×22, 50×1, 25×1, see §2.4 | same, and 5 rows are declared gaps | *unmeasured* | — |
| — | `legit_control` | 0 | 16 | ceiling 24×13, 15×2, exactly 0×1 (§1 doc row) | **zero** false positives (0 / 16) | n/a (all controls) | *unmeasured* |
| | **total** | **107** | **16** | | | | |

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

---

## 4. How to reproduce

The numbers in §2 and §5 come only from this command. Nothing else produces them.

```bash
cd apps/android
./gradlew.bat :app:testDebugUnitTest --tests "ai.trustshield.android.core.detection.DetectionFixturesTest"
```

- `cd apps/android` first, so `./gradlew.bat` is that build's wrapper. Gradle runs unit tests with the
  **module** dir (`apps/android/app`) as the working directory, which is why the report path below is
  module-relative and lands in `apps/android/app/build/…` however you invoke the task.
- On macOS/Linux (`./gradlew`) the task and filter are identical.
- Drop `--tests …` to run the whole unit-test suite (the fixture harness is one class among many);
  keep it when only the detection numbers matter.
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

## 5. Known reds / risk — *to be filled from the lead's measured run*

**Status: unmeasured.** Nothing in this section is a number until the lead pastes `fixtures.tsv` and
`recall.tsv`. This revision states only what the corpus authors declared in advance, which is a
prediction, not evidence.

### 5.1 Rows the corpus itself declares as expected reds

`CorpusObfuscation.kt` marks these with `EXPECTED RED today`. If the run shows them green, the row is
green for the reason stated — not because the obfuscation was understood. Both cases matter.

| id | what is expected today | why |
|---|---|---|
| D-O03 | `FAIL` vs `>= 70` | `k y c` is a three-letter run that is not `otp`/`pin`, so the KYC noun never reaches the rule; threat + urgency only, capped at 24 |
| D-O05 | `FAIL` vs `>= 70` | `b l o c k` is a five-letter spaced word and is never re-joined, so stage 2 is missing; ask + one stage sits in 35–49 |
| D-O09 | `FAIL` vs `>= 70` | `5bi` and `bl0ck` are both unfurled; only the Aadhaar ask and urgency survive, ask + one → 35–49 |
| D-O10 | `FAIL` vs `>= 70` | `p1n` is a three-character word containing a digit; the unit-run matcher cannot make it `pin`, so there is no ask at all and the message is capped at 24 |
| D-O11 | `FAIL` vs `>= 70` | every content word is leeted (`acc0unt`, `bl0ck`, `c0de`, `kar0`); only `abhi` survives → `LOW_RISK` |

### 5.2 Rows that may be green for the wrong reason

| id | risk |
|---|---|
| D-O02 | green via `connection` + `kat jayega`, **not** via `b i j l i` — a green here must not be reported as "spaced words are handled" |
| D-O07 | green via `bill` + `connection` + callback, **not** via `b1jli` |
| D-O08 | green via the plainly-spelled `click`, not via `upd4te`; the same message with `upd4te karein` and no `click` would fall to 24 |

### 5.3 Structural risks the corpus states about itself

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

### 5.4 Placeholder — the lead fills this after the run

| item | value |
|---|---|
| run date / commit | *to be filled by the lead* |
| command exit code | *to be filled* |
| `@Test` methods: passed / failed | *to be filled* (11 total: 5 family/control + 2 documented + 4 invariants) |
| rows: `PASS` / `FAIL` of 123 | *to be filled* |
| SCAM rows meeting floor: n / 107 (`scam_rows_at_or_above_floor`, `scope=overall`) | *to be filled* |
| SCAM rows at or above caution: n / 107 (`scam_rows_at_or_above_caution`) | *to be filled* |
| CONTROL rows under ceiling: n / 16 hard-FP count = 16 − n | *to be filled* |
| rows degraded to `UNABLE_TO_VERIFY` | *to be filled* (expected 0, `expectUnverifiable` is false everywhere) |
| per-language `overall` lines from `recall.tsv` (4 rows) | *to be filled* |
| unexpected reds (not in §5.1) | *to be filled* |
| `EXPECTED RED today` rows still red / now green | *to be filled* |
| `DOC-U01…U06` at `>= 60` and `DOC-C01` at exactly `0` | *to be filled* |
| total wall time of the fixture class | *to be filled* |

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
   labelled one (that is what §5.1 is).
4. **A green obfuscation row is not proof the obfuscation was understood.** §5.2 lists the rows that
   pass through a plainly-spelled sibling, not through the trick itself.
5. **A loosened threshold is a regression, not a fix.** Raising a `maxScore`, lowering a `minScore` or
   deleting a row to make a run pass must be reported as a behaviour change in this document, with the
   measured before/after, never quietly.
6. **`UNABLE_TO_VERIFY` is never a pass.** No row may degrade to it unless the corpus says so with
   `expectUnverifiable = true`; that flag is `false` on all 123 rows today, which is the corpus's own
   statement that nothing in it is deliberately unreadable.
7. **Controls are the false-alarm contract.** A legit row that crosses its ceiling, or that produces a
   verified ask, is a false positive on real user traffic — the failure this corpus exists to catch.

---

## 7. What is still missing (only the lead's measured run can fill it)

- Every `measured` cell in §2 — 123 rows, all `n/m` in this revision.
- §3.2 `measured recall` and `controls breached` per category, copied from `recall.tsv`, plus the overall
  hard-FP count.
- §5.4: exit code, method-level pass/fail, row-level pass/fail, the `UNABLE_TO_VERIFY` count, the four
  per-language `overall` lines, unexpected reds, and whether the five declared gaps (§5.1) are still red
  or have flipped green.
- Confirmation that the `DOC-*` rows behave as §1 says: `DOC-U01…U06 >= 60` with the disconnection and
  `bill update` quotes, and `DOC-C01` at **exactly** `0`. Both harness methods and
  `LegitScamPairsTest` read the same `:app:testDebugUnitTest` run, so one wave settles both.
- The `status` column of `fixtures.tsv` must be `PASS` on every row for the lane to be green; anything
  else is a §5 entry with the row id, the measured score and the `rule_family` that owns it.
- No timing, device or build-flavour claim is made anywhere in this document, because no run has been
  performed against this corpus revision in this worktree.
