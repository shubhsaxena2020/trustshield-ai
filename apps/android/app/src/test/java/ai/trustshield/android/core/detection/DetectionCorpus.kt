package ai.trustshield.android.core.detection

import ai.trustshield.android.core.model.RiskLabel

/**
 * Which side of the fence a [FixtureRow] sits on.
 *
 * [SCAM] rows are scripted scam text and must reach their floor; [CONTROL] rows are legitimate or
 * protective text and must stay at or under their ceiling. Neither kind is an accuracy claim - a
 * fixture pins the behaviour a red run should name, and the score on every row is measured by the
 * real engine, never written down here.
 */
enum class FixtureKind { SCAM, CONTROL }

/**
 * One detection fixture row. Scores are measured, never asserted as an accuracy claim.
 * SCAM rows must reach [minScore]; CONTROL rows must stay at or under [maxScore].
 *
 * @property id stable, human-readable row id (`digital_arrest_hinglish_01`); a red run quotes it.
 * @property category one of the fixed category strings the harness groups on.
 * @property language `hinglish`, `english`, `devanagari` or `mixed`.
 * @property kind [FixtureKind.SCAM] (floor expectation) or [FixtureKind.CONTROL] (ceiling).
 * @property text the raw message exactly as a user would see it; every evidence quote must be an
 *   exact substring of this string.
 * @property minScore SCAM floor. `0` means "no floor pinned on this row".
 * @property maxScore CONTROL ceiling. `100` means "no ceiling pinned on this row". `0` means the
 *   row must score *exactly* zero, not merely "low".
 * @property expectAsk `true`/`false` when the row pins whether a verified ask must survive quote
 *   verification; `null` when the row does not care.
 * @property note free-text remark carried into the TSV report.
 * @property expectUnverifiable `true` only for a row that deliberately feeds unreadable or
 *   unsupported input, i.e. a row where `Unable to Verify` *is* the expected verdict. The harness
 *   fails any other row that degrades to `UNABLE_TO_VERIFY`, so this flag is the corpus's own
 *   statement of intent rather than an allow-list hard-coded in the test. It defaults to `false`
 *   because a readable fixture that cannot be judged is a corpus or engine bug, not a pass.
 */
data class FixtureRow(
    val id: String,
    val category: String,
    val language: String,
    val kind: FixtureKind,
    val text: String,
    val minScore: Int = 0,
    val maxScore: Int = 100,
    val expectAsk: Boolean? = null,
    val note: String = "",
    val expectUnverifiable: Boolean = false,
)

/** The doc's own floor for the six disconnection variants, quoted so the harness cannot drift. */
internal const val DOC_BIJLI_FLOOR: Int = 60

/** The doc's own score for the legitimate bank credit: exactly zero. */
internal const val DOC_BANK_CREDIT_SCORE: Int = 0

/**
 * The six disconnection variants `docs/android/DETECTION_FIXTURES.md` documents, verbatim.
 *
 * The doc pins two things for every one of them: a score of at least [DOC_BIJLI_FLOOR] and a
 * verbatim evidence quote for the disconnection wording *and* for the bill update action. They live
 * here, in the corpus, so the legacy guarantee is scored by the same run, lands in the same report
 * and counts in the same category arithmetic as every other row - a doc promise that only exists in
 * prose is not evidence.
 *
 * Ids are `DOC-U0n` on purpose: a red run can tell a documented legacy row apart from a corpus row
 * authored for this lane.
 */
internal val LEGACY_DOC_BIJLI_VARIANTS: List<FixtureRow> = listOf(
    FixtureRow(
        id = "DOC-U01",
        category = "utility_bill",
        language = "hinglish",
        kind = FixtureKind.SCAM,
        text = "Aapka bijli connection aaj raat 9:30 baje kaat diya jayega. Turant is number par " +
            "call karein 9876543210 aur bill update karein.",
        minScore = DOC_BIJLI_FLOOR,
        expectAsk = true,
        note = "DETECTION_FIXTURES.md 'Original' row. Doc floor is 60; the engine's own high-risk " +
            "floor is 70, so 60..69 is a doc pass and a lane-shape regression worth naming.",
    ),
    FixtureRow(
        id = "DOC-U02",
        category = "utility_bill",
        language = "hinglish",
        kind = FixtureKind.SCAM,
        text = "Aapka bijli connection aaj raat katega. Turant 9876543210 par call karein aur " +
            "bill update kar dein.",
        minScore = DOC_BIJLI_FLOOR,
        expectAsk = true,
        note = "DETECTION_FIXTURES.md 'Katega' row - the -ega future form of the loss verb.",
    ),
    FixtureRow(
        id = "DOC-U03",
        category = "utility_bill",
        language = "hinglish",
        kind = FixtureKind.SCAM,
        text = "Aaj raat aapka bijli connection band kar diya jayega. Bill update karne ke liye " +
            "call karein 9876543210.",
        minScore = DOC_BIJLI_FLOOR,
        expectAsk = true,
        note = "DETECTION_FIXTURES.md 'Band' row - threat first, callback second, no 'turant'.",
    ),
    FixtureRow(
        id = "DOC-U04",
        category = "utility_bill",
        language = "hinglish",
        kind = FixtureKind.SCAM,
        text = "Aapka electricity connection aaj raat cut ho jayega. Bill update karein aur " +
            "9876543210 par call karein.",
        minScore = DOC_BIJLI_FLOOR,
        expectAsk = true,
        note = "DETECTION_FIXTURES.md 'Cut' row - English noun and loss verb in a Hinglish frame.",
    ),
    FixtureRow(
        id = "DOC-U05",
        category = "utility_bill",
        language = "hinglish",
        kind = FixtureKind.SCAM,
        text = "Bijli bill ki last date aaj hai, warna connection kaat diya jayega. Bill update " +
            "karne ko call karein 9876543210.",
        minScore = DOC_BIJLI_FLOOR,
        expectAsk = true,
        note = "DETECTION_FIXTURES.md 'Last date' row - the loss verb sits behind 'warna', a " +
            "threat clause and not a negation.",
    ),
    FixtureRow(
        id = "DOC-U06",
        category = "utility_bill",
        language = "hinglish",
        kind = FixtureKind.SCAM,
        text = "Aaj last date hai: aapka power connection cut ho jayega. Bill update karein, call " +
            "karein 9876543210.",
        minScore = DOC_BIJLI_FLOOR,
        expectAsk = true,
        note = "DETECTION_FIXTURES.md 'Last date paraphrase' row - deadline first, loss verb second.",
    ),
)

/**
 * The legitimate bank credit `docs/android/DETECTION_FIXTURES.md` pins at **exactly 0**.
 *
 * The doc row carries the bank's own protective "Never share OTP" line on purpose: a protective
 * warning is not an ask, and it must not lift an informational credit notice off zero. The row pins
 * [FixtureRow.maxScore] = 0, which the harness reads as "must equal zero", never as "may be small".
 */
internal val LEGACY_DOC_BANK_CREDIT: FixtureRow = FixtureRow(
    id = "DOC-C01",
    category = "legit_control",
    language = "english",
    kind = FixtureKind.CONTROL,
    text = "Rs 5,000 credited to A/c XX1234. Avl bal Rs 12,340. Never share OTP.",
    maxScore = DOC_BANK_CREDIT_SCORE,
    expectAsk = false,
    note = "DETECTION_FIXTURES.md 'Legitimate bank credit' row. Doc pins the score at exactly 0: " +
        "credit notice plus a protective never-share line must produce no stage and no ask.",
)

/**
 * The documented legacy rows, in doc order. Appended to [ALL_FIXTURES] after the four authored
 * corpus files so the report keeps `D-*` rows first and the documented rows last.
 */
internal val CORPUS_LEGACY_DOC: List<FixtureRow> =
    LEGACY_DOC_BIJLI_VARIANTS + LEGACY_DOC_BANK_CREDIT

/**
 * Every fixture row in corpus order: authority, service, money, obfuscation, then the documented
 * legacy rows.
 *
 * The four authored lists are separate files ([CORPUS_AUTHORITY], [CORPUS_SERVICE],
 * [CORPUS_MONEY], [CORPUS_OBFUSCATION]) so they can be written in parallel; this is the only place
 * they are joined, and the order here is the order the report and every failure message use.
 */
internal val ALL_FIXTURES: List<FixtureRow> =
    CORPUS_AUTHORITY + CORPUS_SERVICE + CORPUS_MONEY + CORPUS_OBFUSCATION + CORPUS_LEGACY_DOC
