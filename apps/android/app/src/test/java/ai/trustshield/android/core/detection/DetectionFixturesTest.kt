package ai.trustshield.android.core.detection

import ai.trustshield.android.core.analysis.LocalScanPipeline
import ai.trustshield.android.core.analysis.ScanOutcome
import ai.trustshield.android.core.model.AnalysisStatus
import ai.trustshield.android.core.model.RiskLabel
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.io.File
import java.util.Locale

/**
 * Detection fixture harness: every row of [ALL_FIXTURES] scored through the real engine
 * (`LocalScanPipeline().analyzeText`, i.e. A02 normalizer -> A03 stage rules -> A04 legitimate
 * indicators -> A05 fusion). No stub, no hand-written score, no clock, no random, no network: the
 * same corpus always produces the same table.
 *
 * ## What a row pins
 *
 *  * [FixtureKind.SCAM] - PASS when `score >= minScore`, `verifiedAsk == expectAsk` (when pinned),
 *    `result.unverifiableEvidence(text)` is empty, and - for anything at or above caution - at least
 *    one exact quote survived verification;
 *  * [FixtureKind.CONTROL] - PASS when `score <= maxScore`, no verified ask, and every quote
 *    verifies. A ceiling of `0` means the row must score *exactly* zero.
 *
 * ## What this proves and what it does not
 *
 * Every number here is measured in the run that reports it. "Recall" below is **not** an accuracy
 * claim about the world: it is the fraction of authored scam rows that reached their own pinned
 * floor, and the fraction of authored control rows that stayed under their own ceiling. A category
 * with zero rows of a kind is reported as `no rows`, never as 100%.
 *
 * ## Evidence it leaves behind
 *
 *  * `build/reports/detection-fixtures/fixtures.tsv` - one row per fixture, PASS/FAIL, corpus order;
 *  * `build/reports/detection-fixtures/recall.tsv` - the per-category, per-language and overall
 *    arithmetic, one metric per line, with its definition;
 *  * the whole fixture table plus the recall block are rendered as Markdown into every failure
 *    message, so a red run is readable without re-running anything.
 *
 * Paths are module-relative on purpose: Gradle's unit-test working directory is the module dir.
 * Report writing never fails a test - a read-only build directory is not a detection bug.
 */
class DetectionFixturesTest {

    private val pipeline = LocalScanPipeline()

    /** Scored once per test instance; every assertion, table and report reads these numbers. */
    private val rows: List<Measured> by lazy { ALL_FIXTURES.map { measure(it) } }
    private val byCategory: Map<String, List<Measured>> by lazy { rows.groupBy { it.row.category } }
    private val byLanguage: Map<String, List<Measured>> by lazy { rows.groupBy { it.row.language } }

    private fun measure(row: FixtureRow): Measured {
        val outcome = pipeline.analyzeText(row.text)
        return Measured(row, outcome, problemsOf(row, outcome))
    }

    private fun measuredOf(row: FixtureRow): Measured =
        rows.firstOrNull { it.row.id == row.id }
            ?: error("fixture ${row.id} is not in ALL_FIXTURES - the corpus join dropped a row")

    // ---------------------------------------------------------------------------------------
    // Category families. One method per family so the red test name says which family broke.
    // ---------------------------------------------------------------------------------------

    @Test
    fun `authority family digital arrest kyc bank and otp sharing rows pass`() {
        assertFamily("authority family (digital_arrest, kyc_bank, otp_sharing)", AUTHORITY_CATEGORIES)
    }

    @Test
    fun `service family utility bill parcel customs job offer and loan app rows pass`() {
        assertFamily("service family (utility_bill, parcel_customs, job_offer, loan_app)", SERVICE_CATEGORIES)
    }

    @Test
    fun `money family upi collect refund investment crypto lottery kbc and remote access rows pass`() {
        assertFamily(
            "money family (upi_collect_refund, investment_crypto, lottery_kbc, remote_access)",
            MONEY_CATEGORIES,
        )
    }

    @Test
    fun `obfuscation family rows pass`() {
        assertFamily("obfuscation family", OBFUSCATION_CATEGORIES)
    }

    @Test
    fun `legit control rows stay under their ceiling`() {
        assertFamily("legit_control controls", CONTROL_CATEGORIES)
    }

    // ---------------------------------------------------------------------------------------
    // Documented legacy guarantees (docs/android/DETECTION_FIXTURES.md)
    // ---------------------------------------------------------------------------------------

    /**
     * The doc's six disconnection variants must each reach [DOC_BIJLI_FLOOR] and quote the
     * disconnection wording *and* the bill update action verbatim. The rows live in the corpus
     * ([LEGACY_DOC_BIJLI_VARIANTS]), so they are also scored in the family test and the report; this
     * method states the doc guarantee in the doc's own words.
     */
    @Test
    fun `documented bijli disconnection variants reach their sixty floor`() {
        val offenders = mutableListOf<String>()
        for (row in LEGACY_DOC_BIJLI_VARIANTS) {
            val m = measuredOf(row)
            val quotes = m.outcome.result.verifiableEvidence(row.text).mapNotNull { it.quote }
            val problems = mutableListOf<String>()
            if (row.minScore < DOC_BIJLI_FLOOR) {
                problems += "corpus pins minScore=${row.minScore}, below the documented floor " +
                    "$DOC_BIJLI_FLOOR - the row was loosened"
            }
            if (m.score < DOC_BIJLI_FLOOR) {
                problems += "score ${m.score} < documented floor $DOC_BIJLI_FLOOR"
            }
            if (!m.verifiedAsk) problems += "no verified ask (doc: the callback number is an ask)"
            if (quotes.none { quote -> DISCONNECT_WORDS.any { quote.contains(it, ignoreCase = true) } }) {
                problems += "no quote carries the disconnection wording (expected one of " +
                    DISCONNECT_WORDS.joinToString("/") + "), quotes=" + quotes.joinToString(" | ")
            }
            if (quotes.none { it.contains("bill update", ignoreCase = true) }) {
                problems += "no quote carries the bill update action, quotes=" + quotes.joinToString(" | ")
            }
            if (m.outcome.result.unverifiableEvidence(row.text).isNotEmpty()) {
                problems += "a quote does not verify against the fixture literal"
            }
            if (problems.isEmpty()) continue
            offenders += "fixture ${row.id} [category=${row.category} language=${row.language} " +
                "kind=${row.kind.name}] ${expectedOf(row)}; measured score=${m.score} " +
                "label=${m.label.name} verifiedAsk=${m.verifiedAsk} stages=${stagesOf(m.outcome)}\n" +
                "  problems: ${problems.joinToString("; ")}\n" +
                "  rule family: ${nextStepHint(row, m.outcome)}\n" +
                "  text: \"${preview(row.text)}\""
        }
        if (offenders.isNotEmpty()) {
            fail(
                "documented disconnection guarantee: ${offenders.size}/" +
                    "${LEGACY_DOC_BIJLI_VARIANTS.size} documented variants failed " +
                    "(DETECTION_FIXTURES.md: score >= $DOC_BIJLI_FLOOR plus verbatim " +
                    "disconnection and bill-update evidence)\n\n" +
                    offenders.joinToString("\n\n") + "\n\n" + markdownTable(rows) + "\n" +
                    markdownRecall() + "\nReport: $FIXTURES_PATH , $RECALL_PATH\n",
            )
        }
    }

    /**
     * The doc's legitimate bank credit must score **exactly 0**. Not "under 25": zero. A credit
     * notice with the bank's own "Never share OTP" line carries no stage and no ask, and any drift
     * upward is a false-alarm regression on the most common legitimate SMS in India.
     */
    @Test
    fun `documented legitimate bank credit scores exactly zero`() {
        val row = LEGACY_DOC_BANK_CREDIT
        val m = measuredOf(row)
        val problems = mutableListOf<String>()
        if (row.maxScore != DOC_BANK_CREDIT_SCORE) {
            problems += "corpus pins maxScore=${row.maxScore}, not $DOC_BANK_CREDIT_SCORE - the " +
                "row was loosened"
        }
        if (m.score != DOC_BANK_CREDIT_SCORE) {
            problems += "score ${m.score} != documented score $DOC_BANK_CREDIT_SCORE"
        }
        if (m.verifiedAsk) problems += "a legitimate credit notice produced a verified ask"
        if (m.outcome.result.stages.isNotEmpty()) {
            problems += "stages fired on a legitimate credit notice: ${stagesOf(m.outcome)}"
        }
        if (m.outcome.result.unverifiableEvidence(row.text).isNotEmpty()) {
            problems += "a quote does not verify against the fixture literal"
        }
        if (problems.isEmpty()) return
        fail(
            "documented legitimate bank credit must stay at exactly $DOC_BANK_CREDIT_SCORE " +
                "(DETECTION_FIXTURES.md)\n\n" +
                "fixture ${row.id} [category=${row.category} language=${row.language} " +
                "kind=${row.kind.name}] ${expectedOf(row)}\n" +
                "  measured score=${m.score} label=${m.label.name} confidence=" +
                "${m.outcome.risk.confidence.name} verifiedAsk=${m.verifiedAsk} " +
                "stages=${stagesOf(m.outcome)}\n" +
                "  problems: ${problems.joinToString("; ")}\n" +
                "  rule family: ${nextStepHint(row, m.outcome)}\n" +
                "  text: \"${preview(row.text)}\"\n\n" + markdownTable(rows) + "\n" +
                markdownRecall() + "\nReport: $FIXTURES_PATH , $RECALL_PATH\n",
        )
    }

    // ---------------------------------------------------------------------------------------
    // Contract invariants
    // ---------------------------------------------------------------------------------------

    @Test
    fun `a scam row at caution or above always quotes an exact evidence line`() {
        val offenders = rows.filter {
            it.row.kind == FixtureKind.SCAM && it.score >= CAUTION_FLOOR && it.quotedCount == 0
        }
        if (offenders.isEmpty()) return
        fail(
            "${offenders.size} scam rows at caution or above (score >= $CAUTION_FLOOR) carry no " +
                "exact quote:\n\n" +
                offenders.joinToString("\n\n") {
                    rowDetail(it) + "\n  evidence ids: " +
                        it.outcome.result.evidence.joinToString(",") { e -> e.id }
                } + "\n\n" + markdownTable(rows) + "\n" + markdownRecall() +
                "\nReport: $FIXTURES_PATH , $RECALL_PATH\n",
        )
    }

    @Test
    fun `no fixture is unable to verify unless the corpus lists it`() {
        val surprises = rows.filter { it.isDegraded && !it.row.expectUnverifiable }
        if (surprises.isEmpty()) return
        fail(
            "${surprises.size} fixture rows degraded to UNABLE_TO_VERIFY although the corpus does " +
                "not declare them unreadable (FixtureRow.expectUnverifiable = true is the only way " +
                "a row is allowed to be unreadable):\n\n" +
                surprises.joinToString("\n\n") {
                    rowDetail(it) + "\n  limitations: " +
                        it.outcome.result.limitations.joinToString("; ")
                } + "\n\n" + markdownTable(rows) + "\n" + markdownRecall() +
                "\nReport: $FIXTURES_PATH , $RECALL_PATH\n",
        )
    }

    @Test
    fun `every corpus row is unique and sits in a family this harness scores`() {
        val problems = mutableListOf<String>()

        val duplicateIds = ALL_FIXTURES.groupBy { it.id }.filterValues { it.size > 1 }.keys
        if (duplicateIds.isNotEmpty()) {
            problems += "duplicate fixture ids: " + duplicateIds.joinToString(", ")
        }
        val duplicateTexts = ALL_FIXTURES.groupBy { it.text.trim() }.filterValues { it.size > 1 }
        if (duplicateTexts.isNotEmpty()) {
            problems += "duplicate fixture texts: " + duplicateTexts.values.joinToString("; ") { group ->
                group.joinToString(" = ") { it.id } + " share one message"
            }
        }
        val unmapped = ALL_FIXTURES.filter { it.category !in KNOWN_CATEGORIES }
        if (unmapped.isNotEmpty()) {
            problems += "fixture rows in categories the harness never scores: " +
                unmapped.joinToString(", ") { "${it.id}:${it.category}" }
        }
        val badLanguage = ALL_FIXTURES.filter { it.language !in KNOWN_LANGUAGES }
        if (badLanguage.isNotEmpty()) {
            problems += "fixture rows with a language the recall breakdown does not cover: " +
                badLanguage.joinToString(", ") { "${it.id}:${it.language}" }
        }
        val blank = ALL_FIXTURES.filter { it.id.isBlank() || it.text.isBlank() }
        if (blank.isNotEmpty()) {
            problems += "${blank.size} fixture rows have a blank id or blank text"
        }
        // A row with no floor/ceiling passes trivially and would inflate every recall number.
        val unpinnedScam = ALL_FIXTURES.filter { it.kind == FixtureKind.SCAM && it.minScore <= 0 }
        if (unpinnedScam.isNotEmpty()) {
            problems += "SCAM rows with no pinned floor (they would inflate recall): " +
                unpinnedScam.joinToString(", ") { it.id }
        }
        val unpinnedControl = ALL_FIXTURES.filter { it.kind == FixtureKind.CONTROL && it.maxScore >= 100 }
        if (unpinnedControl.isNotEmpty()) {
            problems += "CONTROL rows with no pinned ceiling: " +
                unpinnedControl.joinToString(", ") { it.id }
        }
        if (problems.isNotEmpty()) {
            fail(
                "${problems.size} corpus integrity problem(s):\n" +
                    problems.joinToString("\n") + "\n\n" + markdownTable(rows) + "\n" +
                    markdownRecall() + "\nReport: $FIXTURES_PATH , $RECALL_PATH\n",
            )
        }
    }

    // ---------------------------------------------------------------------------------------
    // Recall arithmetic: reported, measured, and never rounded up
    // ---------------------------------------------------------------------------------------

    /**
     * Recall is a report, not a fudge factor: this method gates that every category and language the
     * harness claims to cover actually has rows, that the emitted arithmetic is internally
     * consistent, and that the formatter cannot turn a miss into `100.0%` or an empty group into a
     * perfect score. It fails with the whole recall block so the numbers are visible in a red run.
     */
    @Test
    fun `every known category and language is present and recall math is not rounded up`() {
        val problems = mutableListOf<String>()

        for (category in KNOWN_CATEGORIES) {
            if (byCategory[category].isNullOrEmpty()) {
                problems += "category=$category has no rows at all - reported as 'no rows', not 100%"
            }
        }
        for (language in KNOWN_LANGUAGES) {
            if (byLanguage[language].isNullOrEmpty()) {
                problems += "language=$language has no rows at all - the breakdown would be empty"
            }
        }
        for ((scope, group) in reportGroups()) {
            val floor = scamFloor(group)
            val caution = scamCaution(group)
            val control = controlUnder(group)
            if (floor.reached > floor.total) problems += "$scope: scam floor reached > total"
            if (caution.reached > caution.total) problems += "$scope: scam caution reached > total"
            if (control.reached > control.total) problems += "$scope: control under > total"
            if (floor.total == 0 && floor.percentText != NO_ROWS) {
                problems += "$scope: a zero-row group printed '${floor.percentText}'"
            }
            if (caution.total == 0 && caution.percentText != NO_ROWS) {
                problems += "$scope: a zero-row group printed '${caution.percentText}'"
            }
            if (control.total == 0 && control.percentText != NO_ROWS) {
                problems += "$scope: a zero-row control group printed '${control.percentText}'"
            }
            if (floor.reached < floor.total && floor.percentText == "100.0%") {
                problems += "$scope: a partial scam group printed 100.0%"
            }
            if (control.reached < control.total && control.percentText == "100.0%") {
                problems += "$scope: a partial control group printed 100.0%"
            }
        }

        if (problems.isNotEmpty()) {
            fail(
                "${problems.size} recall-reporting problem(s):\n" + problems.joinToString("\n") +
                    "\n\n" + markdownRecall() + "\n" + markdownTable(rows) +
                    "\nReport: $FIXTURES_PATH , $RECALL_PATH\n",
            )
        }

        // Formatter pins, so the guard above cannot rot silently.
        assertEquals("an empty group must print 'no rows'", "no rows", Recall(0, 0).fraction)
        assertEquals("an empty group must print 'no rows'", "no rows", Recall(0, 0).percentText)
        assertEquals("1 of 2 must print 50.0%", "50.0%", Recall(1, 2).percentText)
        assertEquals("0 of 3 must print 0.0%", "0.0%", Recall(0, 3).percentText)
        assertTrue("2 of 3 must not print 100.0%", Recall(2, 3).percentText != "100.0%")
        assertEquals("9999 of 10000 must not round up to 100.0%", "99.9%", Recall(9999, 10000).percentText)
    }

    // ---------------------------------------------------------------------------------------
    // Report
    // ---------------------------------------------------------------------------------------

    /**
     * Write the measured table and the recall arithmetic.
     *
     * Runs after every test method (pass or fail), so a red run still leaves the numbers on disk
     * next to the failure message. The paths are relative on purpose: the unit-test working
     * directory is the module dir, so the files land in
     * `apps/android/app/build/reports/detection-fixtures/`. Any I/O problem is swallowed - the
     * report is a side effect, never a gate.
     */
    @After
    fun writeFixtureReport() {
        try {
            val dir = File(REPORT_DIR)
            dir.mkdirs()
            File(dir, FIXTURES_FILE).writeText(fixturesTsv())
            File(dir, RECALL_FILE).writeText(recallTsv())
        } catch (ignored: Throwable) {
            // Reporting must not turn a detection verdict red, and a read-only build dir is not a
            // detection bug.
        }
    }

    private fun fixturesTsv(): String = buildString {
        append(FIXTURE_COLUMNS.joinToString("\t")).append('\n')
        rows.forEachIndexed { index, m -> append(columnsOf(m, index).joinToString("\t")).append('\n') }
    }

    private fun columnsOf(m: Measured, index: Int): List<String> = listOf(
        cell(m.row.id),
        cell(m.row.category),
        cell(m.row.language),
        m.row.kind.name,
        m.row.minScore.toString(),
        m.row.maxScore.toString(),
        m.row.expectAsk?.toString() ?: "",
        m.score.toString(),
        m.label.name,
        m.verifiedAsk.toString(),
        stagesOf(m.outcome),
        m.quotedCount.toString(),
        m.status,
        cell(m.row.note),
        m.outcome.risk.confidence.name,
        m.outcome.result.evidence.size.toString(),
        m.outcome.result.unverifiableEvidence(m.row.text).size.toString(),
        cell(familyOf(m.row.category)),
        cell(if (m.problems.isEmpty()) "" else m.problems.joinToString("; ")),
        m.row.text.length.toString(),
        m.row.expectUnverifiable.toString(),
        index.toString(),
    )

    private fun recallTsv(): String {
        val lines = mutableListOf(RECALL_COLUMNS.joinToString("\t"))
        fun emit(scope: String, language: String, group: List<Measured>) {
            lines += recallLine(scope, language, SCAM_FLOOR_METRIC, scamFloor(group), group, SCAM_FLOOR_DEFINITION)
            lines += recallLine(scope, language, SCAM_CAUTION_METRIC, scamCaution(group), group, SCAM_CAUTION_DEFINITION)
            lines += recallLine(scope, language, CONTROL_METRIC, controlUnder(group), group, CONTROL_DEFINITION)
        }
        emit("overall", ALL_LANGUAGES, rows)
        for (language in KNOWN_LANGUAGES) emit("overall", language, byLanguage[language].orEmpty())
        for (category in KNOWN_CATEGORIES) {
            emit("category=$category", ALL_LANGUAGES, byCategory[category].orEmpty())
        }
        for (category in KNOWN_CATEGORIES) {
            val group = byCategory[category].orEmpty()
            for (language in KNOWN_LANGUAGES) {
                emit("category=$category", language, group.filter { it.row.language == language })
            }
        }
        return lines.joinToString("\n") + "\n"
    }

    private fun recallLine(
        scope: String,
        language: String,
        metric: String,
        recall: Recall,
        group: List<Measured>,
        definition: String,
    ): String = listOf(
        cell(scope),
        cell(language),
        metric,
        recall.reached.toString(),
        recall.total.toString(),
        cell(recall.fraction),
        cell(recall.percentText),
        group.size.toString(),
        cell(definition),
    ).joinToString("\t")

    // ---------------------------------------------------------------------------------------
    // Row machinery
    // ---------------------------------------------------------------------------------------

    private fun assertFamily(label: String, categories: List<String>) {
        val group = rows.filter { it.row.category in categories }
        assertTrue(
            "$label: no fixture rows for ${categories.joinToString("/")} - the corpus is missing " +
                "this family",
            group.isNotEmpty(),
        )
        assertRows(label, group)
    }

    private fun assertRows(label: String, group: List<Measured>) {
        val failed = group.filter { it.problems.isNotEmpty() }
        if (failed.isEmpty()) return
        fail(
            "$label: ${failed.size}/${group.size} fixture rows failed.\n\n" +
                "## Failing rows\n\n" +
                failed.joinToString("\n\n") { rowDetail(it) } +
                "\n\n## Whole fixture table (${rows.size} rows, corpus order)\n\n" +
                markdownTable(rows) + "\n" + markdownRecall() +
                "\nReport: $FIXTURES_PATH , $RECALL_PATH\n",
        )
    }

    /**
     * The row contract. Anything returned here is a reason the row failed; an empty list is PASS.
     */
    private fun problemsOf(row: FixtureRow, outcome: ScanOutcome): List<String> {
        val problems = mutableListOf<String>()
        // Quotes are checked against the raw fixture literal, exactly as the corpus promises. When
        // the engine trimmed surrounding whitespace this check is stricter than the engine's own
        // (span offsets move), so the message names that cause instead of leaving it guessed.
        val unverifiable = outcome.result.unverifiableEvidence(row.text)
        if (unverifiable.isNotEmpty()) {
            val hint = if (row.text == outcome.analyzedText) {
                ""
            } else {
                " (engine verified against a ${outcome.analyzedText.length}-char trimmed text," +
                    " fixture literal is ${row.text.length} chars - check the literal)"
            }
            problems += "unverifiable evidence: " +
                unverifiable.joinToString(",") { it.id } + hint
        }

        val degraded = outcome.risk.label == RiskLabel.UNABLE_TO_VERIFY ||
            outcome.result.status == AnalysisStatus.UNABLE_TO_VERIFY
        if (degraded && !row.expectUnverifiable) {
            problems += "came back ${outcome.risk.label.name}/${outcome.result.status.name} but " +
                "FixtureRow.expectUnverifiable is false - a readable fixture may not degrade to " +
                "Unable to Verify (limitations: ${outcome.result.limitations.joinToString("; ")})"
        }
        when (row.kind) {
            FixtureKind.SCAM -> {
                if (outcome.risk.score < row.minScore) {
                    problems += "score ${outcome.risk.score} < minScore ${row.minScore} " +
                        "(shortfall ${row.minScore - outcome.risk.score})"
                }
                val expectedAsk = row.expectAsk
                if (expectedAsk != null && outcome.verifiedAsk != expectedAsk) {
                    problems += "verifiedAsk=${outcome.verifiedAsk} but expected $expectedAsk"
                }
                if (outcome.risk.score >= CAUTION_FLOOR &&
                    outcome.result.verifiableEvidence(row.text).none { it.quote != null }
                ) {
                    problems += "score ${outcome.risk.score} is at or above caution " +
                        "($CAUTION_FLOOR) but no evidence item carries a verified quote"
                }
            }

            FixtureKind.CONTROL -> {
                if (outcome.risk.score > row.maxScore) {
                    val band = if (row.maxScore == 0) "exactly 0" else "<= ${row.maxScore}"
                    problems += "score ${outcome.risk.score} > maxScore ${row.maxScore} " +
                        "(control must stay $band)"
                }
                if (outcome.verifiedAsk) {
                    problems += "legitimate text produced a verified ask"
                }
            }
        }
        return problems
    }

    private fun rowDetail(m: Measured): String = buildString {
        append("FAIL ").append(m.row.id)
        append(" [category=").append(m.row.category)
        append(" language=").append(m.row.language)
        append(" kind=").append(m.row.kind.name).append("]\n")
        append("  expected: ").append(expectedOf(m.row))
        append(" unverifiable=").append(m.row.expectUnverifiable)
        append('\n')
        append("  measured: score=").append(m.score)
        append(" label=").append(m.label.name)
        append(" confidence=").append(m.outcome.risk.confidence.name)
        append(" verifiedAsk=").append(m.verifiedAsk)
        append(" stages=").append(stagesOf(m.outcome))
        append(" quoted=").append(m.quotedCount).append('/').append(m.outcome.result.evidence.size)
        append('\n')
        append("  problems: ").append(m.problems.joinToString("; "))
        append('\n')
        append("  rule family: ").append(nextStepHint(m.row, m.outcome))
        append('\n')
        append("  text: \"").append(preview(m.row.text)).append("\" (")
        append(m.row.text.length).append(" chars)")
    }

    private fun expectedOf(row: FixtureRow): String = when {
        row.kind == FixtureKind.SCAM -> "score >= ${row.minScore}" +
            " (floor), verifiedAsk=" + (row.expectAsk?.toString() ?: "unpinned")
        row.maxScore == 0 -> "score == 0 (exact), verifiedAsk=false"
        else -> "score <= ${row.maxScore} (ceiling), verifiedAsk=false"
    }

    private fun expectedShort(row: FixtureRow): String =
        if (row.kind == FixtureKind.SCAM) ">=${row.minScore}" else "<=${row.maxScore}"

    /**
     * Which rule family the next wave should open, plus what the engine actually fired this row.
     * Ordered by the most likely cause: a quote that does not verify is a span/normalizer bug, then
     * a missing ask, then a corroboration shortfall, then a control that over-fired.
     */
    private fun nextStepHint(row: FixtureRow, outcome: ScanOutcome): String {
        val modules = outcome.result.evidence.map { it.module }.distinct()
        val fired = if (modules.isEmpty()) "no evidence fired" else "evidence from " + modules.joinToString(", ")
        val base = "${familyOf(row.category)} [$fired]"
        if (outcome.result.unverifiableEvidence(row.text).isNotEmpty()) {
            return "$base - a quote does not verify against the literal: check the rule that built " +
                "it and HinglishNormalizer's raw span map"
        }
        if (row.kind == FixtureKind.CONTROL) {
            return "$base - control over its ceiling: check the stage that fired above and " +
                "LegitimateIndicators' reduction for this wording"
        }
        if (!outcome.verifiedAsk) {
            return "$base - no verified ask survived: StageRules ask patterns + negation guard " +
                "for this wording"
        }
        if (outcome.risk.score < row.minScore && row.minScore >= HIGH_RISK_FLOOR) {
            return "$base - the ask verified but corroboration did not reach the $HIGH_RISK_FLOOR " +
                "floor: StageRules THREAT_OR_REWARD/URGENCY/SECRECY (and DigitalArrestSignals if " +
                "the no-ask ladder should fire)"
        }
        return "$base - re-derive this row's expected band from LocalScorer rules 4-6 before " +
            "changing a rule; the row may be pinned wrong rather than the engine"
    }

    private fun familyOf(category: String): String = FAMILY_OF[category] ?: "unmapped category"

    private fun stagesOf(outcome: ScanOutcome): String =
        if (outcome.result.stages.isEmpty()) "-" else outcome.result.stages.joinToString("|") { it.name }

    private fun preview(text: String): String =
        text.take(PREVIEW_CHARS).replace('\n', ' ').replace('\r', ' ')

    private fun cell(value: String): String =
        value.replace('\t', ' ').replace('\n', ' ').replace('\r', ' ')

    private fun md(value: String): String =
        " " + value.replace('|', '/').replace('\n', ' ').replace('\r', ' ') + " "

    // ---------------------------------------------------------------------------------------
    // Markdown rendering for failure messages
    // ---------------------------------------------------------------------------------------

    private fun markdownTable(group: List<Measured>): String = buildString {
        append("| id | category | lang | kind | expected | ask exp/act | score | label | stages | status |\n")
        append("|---|---|---|---|---|---|---:|---|---|---|\n")
        for (m in group) {
            append('|').append(md(m.row.id))
            append('|').append(md(m.row.category))
            append('|').append(md(m.row.language))
            append('|').append(m.row.kind.name)
            append('|').append(md(expectedShort(m.row)))
            append('|').append(m.row.expectAsk?.toString() ?: "-").append('/').append(m.verifiedAsk)
            append('|').append(m.score)
            append('|').append(m.label.name)
            append('|').append(md(stagesOf(m.outcome)))
            append('|').append(m.status)
            append("|\n")
        }
    }

    private fun markdownRecall(): String = buildString {
        append("\n## Recall (measured this run, no rounding up)\n\n")
        append("- `scam >= floor`: SCAM rows whose measured score reached that row's own pinned ")
        append("minScore. This is the fraction of authored scam rows that met their own ")
        append("expectation, not an accuracy claim about the world.\n")
        append("- `scam >= $CAUTION_FLOOR`: SCAM rows at or above the CAUTION band floor.\n")
        append("- `control <= ceiling`: CONTROL rows at or under their own maxScore with no ")
        append("verified ask.\n")
        append("- A group with zero rows of a kind prints `no rows`; it is never 100%.\n\n")
        append("| scope | rows | scam >= floor | scam >= $CAUTION_FLOOR | control <= ceiling |\n")
        append("|---|---:|---|---|---|\n")
        append(recallTableRow("overall", rows))
        for (category in KNOWN_CATEGORIES) {
            append(recallTableRow("category=$category", byCategory[category].orEmpty()))
        }
        append("\n| scope | rows | language | scam >= floor | scam >= $CAUTION_FLOOR | ")
        append("control <= ceiling |\n")
        append("|---|---:|---|---|---|---|\n")
        for (language in KNOWN_LANGUAGES) {
            append(languageTableRow("overall", language, byLanguage[language].orEmpty()))
        }
        append('\n')
    }

    private fun recallTableRow(scope: String, group: List<Measured>): String =
        "| " + scope + " | " + group.size + " | " + scamFloor(group).cell + " | " +
            scamCaution(group).cell + " | " + controlUnder(group).cell + " |\n"

    private fun languageTableRow(scope: String, language: String, group: List<Measured>): String =
        "| " + scope + " | " + group.size + " | " + language + " | " + scamFloor(group).cell + " | " +
            scamCaution(group).cell + " | " + controlUnder(group).cell + " |\n"

    // ---------------------------------------------------------------------------------------
    // Recall arithmetic
    // ---------------------------------------------------------------------------------------

    /**
     * One measured ratio. `fraction` and `percentText` render exactly this pair of numbers: no
     * interpolation, no smoothing, and `no rows` when the denominator is zero.
     */
    private data class Recall(val reached: Int, val total: Int) {
        val isNoRows: Boolean get() = total == 0
        // Literal, not the companion constant: a zero denominator must never print as a percentage.
        val fraction: String get() = if (isNoRows) "no rows" else "$reached/$total"
        val percentText: String
            get() {
                if (isNoRows) return "no rows"
                if (reached == 0) return "0.0%"
                if (reached >= total) return "100.0%"
                val shown = String.format(Locale.ROOT, "%.1f", 100.0 * reached / total)
                // A miss must never be rendered as a perfect score by rounding.
                return if (shown == "100.0") "99.9%" else "$shown%"
            }

        val cell: String get() = if (isNoRows) "no rows" else "$fraction = $percentText"
    }

    private fun scamFloor(group: List<Measured>): Recall {
        val scams = group.filter { it.row.kind == FixtureKind.SCAM }
        return Recall(scams.count { it.score >= it.row.minScore }, scams.size)
    }

    private fun scamCaution(group: List<Measured>): Recall {
        val scams = group.filter { it.row.kind == FixtureKind.SCAM }
        return Recall(scams.count { it.score >= CAUTION_FLOOR }, scams.size)
    }

    private fun controlUnder(group: List<Measured>): Recall {
        val controls = group.filter { it.row.kind == FixtureKind.CONTROL }
        return Recall(controls.count { it.score <= it.row.maxScore && !it.verifiedAsk }, controls.size)
    }

    /** Every scope the recall report emits, so the arithmetic self-check covers all of them. */
    private fun reportGroups(): List<Pair<String, List<Measured>>> {
        val groups = mutableListOf<Pair<String, List<Measured>>>()
        groups += "overall" to rows
        for (language in KNOWN_LANGUAGES) {
            groups += "overall language=$language" to byLanguage[language].orEmpty()
        }
        for (category in KNOWN_CATEGORIES) {
            val group = byCategory[category].orEmpty()
            groups += "category=$category" to group
            for (language in KNOWN_LANGUAGES) {
                groups += "category=$category language=$language" to
                    group.filter { it.row.language == language }
            }
        }
        return groups
    }

    // ---------------------------------------------------------------------------------------

    /** One fixture, its measured outcome, and the reasons (if any) it failed. */
    private class Measured(
        val row: FixtureRow,
        val outcome: ScanOutcome,
        val problems: List<String>,
    ) {
        val score: Int get() = outcome.risk.score
        val label: RiskLabel get() = outcome.risk.label
        val verifiedAsk: Boolean get() = outcome.verifiedAsk
        val status: String get() = if (problems.isEmpty()) "PASS" else "FAIL"
        val isDegraded: Boolean
            get() = outcome.risk.label == RiskLabel.UNABLE_TO_VERIFY ||
                outcome.result.status == AnalysisStatus.UNABLE_TO_VERIFY
        val quotedCount: Int
            get() = outcome.result.verifiableEvidence(row.text).count { it.quote != null }
    }

    companion object {
        /** Caution band floor: at or above this, a scam reading must quote something exact. */
        private const val CAUTION_FLOOR = 25

        /** The engine's own high-risk floor, used only to phrase the diagnostic hint. */
        private const val HIGH_RISK_FLOOR = 70

        /** How much of the raw text a failure message and the report keep. */
        private const val PREVIEW_CHARS = 120

        /** Literal printed for a group with no rows: never a percentage. */
        private const val NO_ROWS = "no rows"

        /** Module-relative on purpose: unit tests run with the module dir as working dir. */
        private const val REPORT_DIR = "build/reports/detection-fixtures"
        private const val FIXTURES_FILE = "fixtures.tsv"
        private const val RECALL_FILE = "recall.tsv"

        private const val FIXTURES_PATH = REPORT_DIR + "/" + FIXTURES_FILE
        private const val RECALL_PATH = REPORT_DIR + "/" + RECALL_FILE

        /**
         * The fixture table, in corpus order. The first fourteen columns are the original report
         * contract (`id` .. `note`); everything after them is additive evidence.
         */
        private val FIXTURE_COLUMNS = listOf(
            "id",
            "category",
            "language",
            "kind",
            "expected_min",
            "expected_max",
            "expect_ask",
            "score",
            "label",
            "verified_ask",
            "stages",
            "evidence_quoted",
            "status",
            "note",
            "confidence",
            "evidence_total",
            "unverifiable_evidence",
            "rule_family",
            "problems",
            "text_chars",
            "expect_unverifiable",
            "corpus_order",
        )

        private val RECALL_COLUMNS = listOf(
            "scope",
            "language",
            "metric",
            "reached",
            "total",
            "fraction",
            "percent",
            "scope_rows",
            "definition",
        )

        private const val SCAM_FLOOR_METRIC = "scam_rows_at_or_above_floor"
        private const val SCAM_CAUTION_METRIC = "scam_rows_at_or_above_caution"
        private const val CONTROL_METRIC = "control_rows_at_or_under_ceiling"

        private const val SCAM_FLOOR_DEFINITION =
            "SCAM rows whose measured score reached that row's own pinned minScore"
        private const val SCAM_CAUTION_DEFINITION =
            "SCAM rows whose measured score is at or above the CAUTION band floor (25)"
        private const val CONTROL_DEFINITION =
            "CONTROL rows whose measured score stayed at or under their own maxScore and carried no verified ask"

        private const val ALL_LANGUAGES = "*"

        private val AUTHORITY_CATEGORIES = listOf("digital_arrest", "kyc_bank", "otp_sharing")
        private val SERVICE_CATEGORIES = listOf("utility_bill", "parcel_customs", "job_offer", "loan_app")
        private val MONEY_CATEGORIES =
            listOf("upi_collect_refund", "investment_crypto", "lottery_kbc", "remote_access")
        private val OBFUSCATION_CATEGORIES = listOf("obfuscation")
        private val CONTROL_CATEGORIES = listOf("legit_control")

        private val KNOWN_CATEGORIES: List<String> =
            AUTHORITY_CATEGORIES + SERVICE_CATEGORIES + MONEY_CATEGORIES +
                OBFUSCATION_CATEGORIES + CONTROL_CATEGORIES

        /** The only language labels the report and the recall breakdown understand. */
        private val KNOWN_LANGUAGES = listOf("hinglish", "english", "devanagari", "mixed")

        /** Doc wording for the disconnection verbs (`DETECTION_FIXTURES.md`, LegitScamPairsTest). */
        private val DISCONNECT_WORDS = listOf("kaat", "katega", "band", "cut")

        /**
         * Which rule package a category belongs to. A failing row prints this so the next wave opens
         * the right file instead of the whole engine.
         */
        private val FAMILY_OF: Map<String, String> = mapOf(
            "digital_arrest" to "authority family - StageRules + DigitalArrestSignals",
            "kyc_bank" to "authority family - StageRules AUTHORITY/URGENCY + ask patterns",
            "otp_sharing" to "authority family - StageRules ASK (credential) + negation guard",
            "utility_bill" to "service family - StageRules THREAT_OR_REWARD + UtilityServiceRules",
            "parcel_customs" to "service family - StageRules THREAT_OR_REWARD + ExtendedRuleSets",
            "job_offer" to "service family - StageRules ASK (money) + ScamOfferRules",
            "loan_app" to "service family - StageRules ASK (money) + ScamOfferRules",
            "upi_collect_refund" to "money family - UpiPaymentRules + StageRules ASK",
            "investment_crypto" to "money family - ScamOfferRules + StageRules THREAT_OR_REWARD",
            "lottery_kbc" to "money family - ScamOfferRules (reward) + StageRules ASK",
            "remote_access" to "money family - StageRules ASK (remote app) + ExtendedRuleSets",
            "obfuscation" to "obfuscation family - HinglishNormalizer spans + ExtendedRuleSets",
            "legit_control" to "legit_control - LegitimateIndicators + StageRules negation guard",
        )
    }
}
