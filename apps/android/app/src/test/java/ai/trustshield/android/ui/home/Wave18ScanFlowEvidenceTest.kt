package ai.trustshield.android.ui.home

import ai.trustshield.android.core.analysis.LocalScanPipeline
import ai.trustshield.android.core.analysis.ScanOutcome
import ai.trustshield.android.core.model.BackendStatus
import ai.trustshield.android.core.model.DataOrigin
import ai.trustshield.android.core.model.RiskLabel
import ai.trustshield.android.core.model.StageId
import ai.trustshield.android.ui.navigation.AnalysisToResult
import ai.trustshield.android.ui.result.ConfidenceLevel
import ai.trustshield.android.ui.result.EvidenceSeverity
import ai.trustshield.android.ui.result.ResultCopy
import ai.trustshield.android.ui.result.ResultStatus
import ai.trustshield.android.ui.result.ResultUiState
import ai.trustshield.android.ui.result.UnverifiedReason
import ai.trustshield.android.ui.theme.RiskTone
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Wave 18 — Lane A evidence surface, end to end through the **UI path**.
 *
 * Every case here walks the same route a user walks, in the same order the shipped app walks it:
 *
 *  1. `ScanScreen` decides what the field holds and whether a check may run —
 *     [reduce] / [ScanInputState.canCheck] / [ScanInputState.checkText] (ScanScreen.kt:242-412);
 *  2. the host hands **exactly** `checkText()` to [LocalScanPipeline.analyzeText] (AppScreens.kt:276);
 *  3. `AnalysisToResult.build` maps that outcome onto the Result surface's presentation model
 *     (AppScreens.kt:196-252) and [ResultPresenter] verifies every quote against the source;
 *  4. the assertions below are made on the resulting `ResultUiState` — the object `ResultScreen`
 *     renders — not on the engine alone.
 *
 * That distinction is the point of this file: `LocalScorerTest` and `ScanFlowTest` already prove the
 * *engine* can see an OTP ask in Hinglish. What is pinned here is that the **user-visible state**
 * still shows a non-green band, a separate confidence value, and a quote that is a literal substring
 * of what the user typed — for Devanagari too, which is the engine's weakest language.
 *
 * Pure JVM: no Compose, no Robolectric, no device. The module has no Compose UI-test dependency on the
 * unit-test classpath (build files are not ours), so where a guarantee lives only in a Composable the
 * state-level equivalent is asserted and the gap is written down against its file:line — see
 * [Journey.gapsForComposableOnlyRules] at the bottom of this file.
 *
 * Specs exercised:
 *  - UI_SPEC docs/android/UI_SPEC.md:3 (Result = risk panel + **separate** confidence badge +
 *    grouped evidence cards with exact highlighted quotes);
 *  - UI_SPEC:15 (empty/emoji-only ⇒ "Check karne layak text nahi mila", action disabled),
 *    :16 (offline ⇒ local rules stay, backend checks clearly unavailable), :22 (unsupported language
 *    ⇒ `Unable to Verify`, never a verdict);
 *  - BEHAVIOR_SPEC docs/android/BEHAVIOR_SPEC.md:3 (evidence contract, quote verified against a
 *    normalised source substring, **score and confidence have separate fields**, failed
 *    language/OCR coverage ⇒ `Unable to Verify`), :13 (an ask alone is at most caution; "Critical" is
 *    a UI escalation, not a new band), :23-24 (a credit notice stays informational).
 *
 * Privacy: every fixture is a short synthetic string written for this test. No real number, OTP,
 * account, UPI id or person appears, and nothing here logs, stores or transmits the text.
 */
class Wave18ScanFlowEvidenceTest {

    // ------------------------------------------------------------------------------------ fixtures

    /** The SBI KYC / OTP example the scan screen ships as a chip (ScanScreen.kt:435-440). */
    private val hinglishKycScam =
        "SBI: Aapka KYC 24 ghante mein band ho jayega. Turant is link se KYC update karein aur jo " +
            "OTP aaya hai woh batao."

    /**
     * Devanagari: "I am speaking from the CBI. Your account will be closed. Tell me the OTP that
     * came." Three playbook stages — authority, threat, ask — all in the script the rule set covers
     * least well (DevanagariRules.kt).
     */
    private val devanagariScam =
        "\u092E\u0948\u0902 CBI \u0938\u0947 \u092C\u094B\u0932 \u0930\u0939\u093E \u0939\u0942\u0901\u0964 " +
            "\u0906\u092A\u0915\u093E \u0916\u093E\u0924\u093E \u092C\u0902\u0926 \u0939\u094B \u091C\u093E\u090F\u0917\u093E\u0964 " +
            "\u091C\u094B \u0913\u091F\u0940\u092A\u0940 \u0906\u092F\u093E \u0939\u0948 \u0935\u094B \u092C\u0924\u093E \u0926\u094B\u0964"

    /** The same Devanagari ask, with nothing else — a single stage, so a lower band. */
    private val devanagariAskOnly =
        "\u091C\u094B \u0913\u091F\u0940\u092A\u0940 \u0906\u092F\u093E \u0939\u0948 \u0935\u094B \u092C\u0924\u093E \u0926\u094B"

    /** Spaced-out OTP, as it arrives when a sender tries to dodge word matching. */
    private val obfuscatedSpacedAsk = "Aapka acc0unt block ho gaya, O T P batao"

    /** Leeted OTP plus a threat. */
    private val obfuscatedLeetAsk = "0TP batao warna account band ho jayega"

    /** Mandarin: a language the local rules do not cover at all. */
    private val unsupportedMandarin =
        "\u60A8\u7684\u94F6\u884C\u8D26\u6237\u5C06\u88AB\u5173\u95ED\uFF0C\u8BF7\u63D0\u4F9B\u9A8C\u8BC1\u7801"

    /** Tamil, also outside the supported scripts. Carries an ASCII "OTP" so only the language is new. */
    private val unsupportedTamil =
        "\u0B89\u0B99\u0BCD\u0B95\u0BB3\u0BCD \u0B95\u0BA3\u0B95\u0BCD\u0B95\u0BC1 \u0BAE\u0BC2\u0B9F\u0BAA\u0BCD\u0BAA\u0B9F\u0BC1\u0BAE\u0BCD, OTP \u0B9A\u0BCA\u0BB2\u0BCD\u0BB2\u0BC1\u0B99\u0BCD\u0B95\u0BB3\u0BCD"

    /** Real words and letters, but nothing the rules or the evidence layer can hang a signal on. */
    private val unreadableButTypable = "zzzz qqqq xxxx"

    /** Module captions the Result adapter can produce for a local-only outcome (AppScreens.kt:217-222). */
    private val localModules = setOf("Pattern check", "Legitimate signal", "Local analysis", "Local check")

    // --------------------------------------------------------------------------- the UI path itself

    /** The four objects one scan produces, in the order the shipped app produces them. */
    private class Journey(val typed: String, val outcome: ScanOutcome, val ui: ResultUiState)

    /**
     * Type [raw] into the scan field, ask the screen whether a check may run, and only then hand its
     * `checkText()` to the pipeline — the exact host hand-off at AppScreens.kt:276.
     *
     * `null` means the screen refused: no result surface can exist for that input at all.
     */
    private fun typeAndCheck(raw: String): Journey? {
        val field = reduce(ScanInputState(), ScanInputEvent.TextChanged(raw))
        val submitted = field.checkText() ?: return null
        val outcome = LocalScanPipeline().analyzeText(submitted)
        return Journey(submitted, outcome, AnalysisToResult.build(outcome))
    }

    /** [typeAndCheck] for the cases where the screen must accept the input. */
    private fun scanned(raw: String): Journey =
        typeAndCheck(raw) ?: throw AssertionError("the scan screen refused text it must accept: «$raw»")

    private fun hasDevanagari(text: String): Boolean = text.any { it.code in 0x0900..0x097F }

    /**
     * The presenter may shorten a long quote to an exact prefix plus "…" (ResultUiState.kt:930-939),
     * so the guarantee is: after dropping that marker, the text is a literal substring of what the
     * user typed, and the recorded span slices to something starting with it.
     */
    private fun assertQuoteIsVerbatim(typing: String, item: ai.trustshield.android.ui.result.EvidenceItem) {
        val shown = item.quote.text.removeSuffix("\u2026")
        assertTrue(
            "evidence ${item.id} shows «$shown», which is not in the typed text",
            typing.contains(shown)
        )
        assertTrue("span ${item.quote.start}..${item.quote.endExclusive} is outside the typed text",
            item.quote.start >= 0 && item.quote.endExclusive <= typing.length)
        assertTrue(
            "evidence ${item.id} span does not slice to its own quote",
            typing.substring(item.quote.start, item.quote.endExclusive).startsWith(shown)
        )
    }

    // ------------------------------------------------------------------------------------ journey 1

    @Test
    fun typedHinglishScamReachesANonGreenWarningWithAVerbatimEvidenceQuote() {
        val j = scanned(hinglishKycScam)

        // 1. The band is a warning, and it is not green.
        assertTrue(
            "a KYC + OTP-ask message must not land in the calm band, was ${j.outcome.result.risk.label}",
            j.outcome.result.risk.label in setOf(RiskLabel.SUSPICIOUS, RiskLabel.HIGH_RISK)
        )
        assertNotEquals("the risk tone must not be the green band", RiskTone.GREEN, j.ui.risk.tone)
        assertTrue("expected amber or red, was ${j.ui.risk.tone}", j.ui.risk.tone in setOf(RiskTone.AMBER, RiskTone.RED))
        assertTrue("a band is only shown when evidence verifies", j.ui.status is ResultStatus.Verified)

        // 2. Confidence is its own value on its own axis (UI_SPEC:3, BEHAVIOR_SPEC:3).
        assertEquals(
            "the surface must carry the engine's confidence verbatim, not merge it into the band",
            j.outcome.result.risk.confidence.name,
            j.ui.confidence.level.name
        )
        assertTrue("the confidence badge needs its own label", j.ui.confidence.label.hinglish.isNotBlank())
        assertTrue("the confidence badge needs its own reason", j.ui.confidence.reason.hinglish.isNotBlank())
        assertNotEquals(
            "risk label and confidence label must not be the same string",
            j.ui.risk.label.hinglish,
            j.ui.confidence.label.hinglish
        )

        // 3. At least one card whose quote is a verbatim substring of the typed text.
        assertTrue("a verified warning must show evidence cards", j.ui.evidence.isNotEmpty())
        j.ui.evidence.forEach { assertQuoteIsVerbatim(j.typed, it) }
        assertTrue(
            "at least one card must carry the strong ask signal",
            j.ui.evidence.any { it.severity == EvidenceSeverity.STRONG }
        )
        assertEquals("the adapter must not drop evidence the engine verified", 0, j.ui.droppedEvidence.count)
        j.ui.evidence.forEach {
            assertTrue("unexpected module caption «${it.module}»", it.module in localModules)
        }

        // 4. TalkBack reads risk first, then confidence (UI_SPEC:25 / ResultScreen.kt:145).
        val spoken = j.ui.screenDescription()
        assertTrue(
            "risk must be announced before confidence: «$spoken»",
            spoken.indexOf(j.ui.risk.label.hinglish) < spoken.indexOf(j.ui.confidence.label.hinglish)
        )
    }

    // ------------------------------------------------------------------------------------ journey 2

    @Test
    fun typedDevanagariScamKeepsTheSameGuaranteeEndToEnd() {
        val j = scanned(devanagariScam)

        assertTrue(
            "Devanagari must reach a warning band too, was ${j.outcome.result.risk.label}",
            j.outcome.result.risk.label in setOf(RiskLabel.SUSPICIOUS, RiskLabel.HIGH_RISK)
        )
        assertTrue("expected amber or red, was ${j.ui.risk.tone}", j.ui.risk.tone in setOf(RiskTone.AMBER, RiskTone.RED))
        assertTrue("a band is only shown when evidence verifies", j.ui.status is ResultStatus.Verified)

        assertEquals(
            "Devanagari must keep the engine's confidence as a separate value",
            j.outcome.result.risk.confidence.name,
            j.ui.confidence.level.name
        )

        assertTrue("Devanagari warning must show evidence cards", j.ui.evidence.isNotEmpty())
        j.ui.evidence.forEach { assertQuoteIsVerbatim(j.typed, it) }

        // The decisive part: the quote is Devanagari source text, not a Latin transliteration the
        // normaliser produced. A quote built from normalised characters would be a fabricated quote
        // (BEHAVIOR_SPEC:3 "normalizer substitutions must not fabricate quotes").
        assertTrue(
            "no evidence quote is Devanagari — the surface is paraphrasing the normaliser, not the source",
            j.ui.evidence.any { hasDevanagari(it.quote.text) }
        )
        assertTrue(
            "the ask card must quote the Devanagari ask itself",
            j.ui.evidence.any { it.severity == EvidenceSeverity.STRONG && hasDevanagari(it.quote.text) }
        )
        assertEquals("no verified Devanagari quote may be dropped", 0, j.ui.droppedEvidence.count)
    }

    // ------------------------------------------------------------------------------------ journey 2b

    @Test
    fun confidenceIsItsOwnAxisNotADerivativeOfTheRiskBand() {
        val withThreat = scanned(obfuscatedLeetAsk)   // threat + ask
        val askOnly = scanned(devanagariAskOnly)      // ask alone

        assertEquals(
            "both inputs land in the same band, so the band cannot explain the difference below",
            withThreat.ui.risk.tone,
            askOnly.ui.risk.tone
        )
        assertEquals(RiskTone.AMBER, withThreat.ui.risk.tone)
        assertNotEquals(
            "confidence must vary independently of the band",
            withThreat.ui.confidence.level,
            askOnly.ui.confidence.level
        )

        // Each surface still reports its own engine confidence, one for one.
        assertEquals(withThreat.outcome.result.risk.confidence.name, withThreat.ui.confidence.level.name)
        assertEquals(askOnly.outcome.result.risk.confidence.name, askOnly.ui.confidence.level.name)
        assertTrue(
            "a medium-confidence band must still say why it is not high",
            askOnly.ui.confidence.reason.hinglish.isNotBlank()
        )
    }

    // ------------------------------------------------------------------------------------ journey 3

    @Test
    fun legitimateBankCreditStaysAtTheLowestBandAndClaimsNoAsk() {
        // The example chip the scan screen ships for exactly this case (ScanScreen.kt:447-452).
        val credit = ScanExamples().entries.first { it.id == "bank_credit" }.text
        val j = scanned(credit)

        // 1. Lowest risk band, and a real band — not the "we could not judge" refusal.
        assertEquals(RiskLabel.LOW_RISK, j.outcome.result.risk.label)
        assertEquals("the green band is the lowest risk band", RiskTone.GREEN, j.ui.risk.tone)
        assertEquals(0, j.ui.risk.score)
        assertTrue("a credit notice is a band, not an Unable to Verify", j.ui.status is ResultStatus.Verified)
        assertNotEquals(ResultCopy.UNABLE_LABEL.hinglish, j.ui.risk.label.hinglish)

        // 2. No Critical escalation and no ask anywhere in the outcome.
        assertFalse("ESCALATION: a credit notice must never escalate", j.outcome.escalateCritical)
        assertFalse("no ask survived verification", j.outcome.verifiedAsk)
        assertFalse("no ASK stage may be detected", j.outcome.result.stages.contains(StageId.ASK))
        assertNotEquals("no red band for a credit alert", RiskTone.RED, j.ui.risk.tone)

        // 3. No evidence card claiming the sender asked for anything.
        assertFalse(
            "no card may carry an ask-grade signal",
            j.ui.evidence.any { it.severity == EvidenceSeverity.STRONG }
        )
        assertTrue("the protective/credit lines are still shown", j.ui.evidence.isNotEmpty())
        j.ui.evidence.forEach {
            assertQuoteIsVerbatim(j.typed, it)
            assertEquals("only legitimate-indicator cards belong here", "Legitimate signal", it.module)
        }

        // 4. The lowest band is still not a safety guarantee (UI_SPEC:11 "never 100% safe").
        assertTrue("limitations must be shown even on the calm band", j.ui.limitations.isNotEmpty())
        assertTrue(
            "the band summary must not promise safety",
            j.ui.risk.summary.hinglish.contains("guarantee") || j.ui.risk.summary.hinglish.contains("nahi")
        )
    }

    // ------------------------------------------------------------------------------------ journey 4

    @Test
    fun emptyAndEmojiOnlyInputCannotReachAVerdict() {
        val notText = listOf("", "   \n\t ", "\uD83D\uDE00\uD83D\uDE00", "!!! ... ?")

        for (raw in notText) {
            val field = reduce(ScanInputState(), ScanInputEvent.TextChanged(raw))

            assertFalse("«$raw» must not be analysable", field.isAnalysable)
            assertFalse("UI_SPEC:15 — the scan action stays disabled for «$raw»", field.canCheck)
            assertNull("nothing may be handed to the engine for «$raw»", field.checkText())

            val pressed = reduce(field, ScanInputEvent.CheckRequested)
            assertEquals(
                "pressing Check on «$raw» must report empty input",
                ScanInputError.EMPTY_INPUT,
                pressed.error
            )
            assertNull("still nothing to analyse", pressed.checkText())

            // And if a caller bypasses the disabled action, the surface still refuses to state a
            // verdict: no band, no score, no green.
            val bypass = AnalysisToResult.build(LocalScanPipeline().analyzeText(raw))
            assertEquals(
                "«$raw» must come back UNABLE_TO_VERIFY from the engine",
                RiskLabel.UNABLE_TO_VERIFY,
                LocalScanPipeline().analyzeText(raw).result.risk.label
            )
            assertTrue("no result surface may show a band for «$raw»", bypass.status is ResultStatus.UnableToVerify)
            assertNull("no score may be shown for «$raw»", bypass.risk.score)
            assertEquals(RiskTone.NEUTRAL, bypass.risk.tone)
            assertTrue("nothing may be presented as evidence", bypass.evidence.isEmpty())
            assertFalse(
                "«$raw» must never read as low risk",
                bypass.visibleStrings().any { it.contains("Kam khatra") }
            )
        }

        // The exact UI_SPEC:15 copy the user is meant to see while the action is disabled.
        assertTrue(
            "the empty-state copy is missing: «${ScanCopy.emptyHint.hinglish}»",
            ScanCopy.emptyHint.hinglish.contains("Check karne layak text nahi mila")
        )
        assertTrue(
            "the English empty-state copy is missing",
            ScanCopy.emptyHint.english.isNotBlank()
        )
        assertTrue(
            "the empty result must also explain what was missing",
            AnalysisToResult.build(LocalScanPipeline().analyzeText("")).limitations
                .any { it.hinglish.contains("Check karne layak text nahi mila") }
        )

        // Known divergence, pinned so it cannot drift silently: the *screen* is stricter than the
        // pipeline for emoji-only input. ScanInputRules.isAnalysable (ScanScreen.kt:333) requires a
        // letter or digit; LocalScanPipeline.isAnalysable (LocalScanPipeline.kt:151) only requires a
        // non-blank string. The shipped path is the screen's, so no user sees the difference, and the
        // pipeline still answers UNABLE_TO_VERIFY rather than "safe".
        assertFalse(ScanInputRules.isAnalysable("\uD83D\uDE00\uD83D\uDE00"))
        assertTrue(LocalScanPipeline().isAnalysable("\uD83D\uDE00\uD83D\uDE00"))
    }

    // ------------------------------------------------------------------------------------ journey 5

    @Test
    fun offlineScanKeepsTheLocalWarningAndMarksBackendChecksUnavailable() {
        val text = "SBI: Aapka KYC 24 ghante mein band ho jayega. Jo OTP aaya hai woh batao."
        val j = scanned(text)

        // 1. This is a local, backend-disabled result, produced with nothing else attached.
        assertEquals(DataOrigin.LOCAL, j.outcome.result.origin)
        assertEquals(BackendStatus.DISABLED, j.outcome.result.backend)

        // 2. Backend unavailability is marked explicitly (UI_SPEC:16), not hidden.
        assertFalse("backend enrichment must be off by default", j.ui.backend.available)
        assertEquals(ResultCopy.BACKEND_OFF_LABEL.hinglish, j.ui.backend.label.hinglish)
        assertTrue(
            "the offline limitation must be stated",
            j.ui.limitations.any { it.hinglish == ResultCopy.DEFAULT_LIMITATION_OFFLINE.hinglish }
        )

        // 3. The local warning is *not* downgraded: same band, same score, same strong card.
        assertEquals(RiskTone.RED, j.ui.risk.tone)
        assertTrue("the engine's score must survive to the surface", j.ui.risk.score != null)
        assertEquals(
            "the local score must not be replaced or re-scaled by the missing backend",
            j.outcome.risk.score,
            j.ui.risk.score
        )
        assertEquals(
            "confidence must not be silently rewritten by the offline path",
            j.outcome.result.risk.confidence.name,
            j.ui.confidence.level.name
        )
        assertTrue(
            "the strong ask card must still be on screen",
            j.ui.evidence.any { it.severity == EvidenceSeverity.STRONG }
        )
        j.ui.evidence.forEach {
            assertTrue("no backend-origin card may appear when the backend is off", it.module in localModules)
            assertQuoteIsVerbatim(j.typed, it)
        }

        // 4. Offline is also reproducible: a second pipeline yields an equal surface.
        val again = scanned(text)
        assertEquals(j.ui, again.ui)
        assertEquals(j.outcome.result.risk, again.outcome.result.risk)
    }

    // ------------------------------------------------------------------------------------ journey 6

    @Test
    fun obfuscatedAskStillWarnsAndTheQuoteKeepsTheObfuscatedSpelling() {
        // (input, the fragment the strong card must show verbatim)
        val cases = listOf(
            obfuscatedSpacedAsk to "O T P batao",
            obfuscatedLeetAsk to "0TP batao"
        )

        for ((raw, expectedQuote) in cases) {
            val j = scanned(raw)

            assertTrue("«$raw» must reach a warning, was ${j.ui.risk.tone}", j.ui.risk.tone in setOf(RiskTone.AMBER, RiskTone.RED))
            assertNotEquals(RiskTone.GREEN, j.ui.risk.tone)
            assertTrue("«$raw» must show a band backed by a verified quote", j.ui.status is ResultStatus.Verified)
            assertTrue("the ask must be marked strong for «$raw»", j.outcome.verifiedAsk)
            assertEquals("the adapter must not drop the obfuscated quote", 0, j.ui.droppedEvidence.count)

            val strong = j.ui.evidence.filter { it.severity == EvidenceSeverity.STRONG }
            assertTrue("no strong card for «$raw»", strong.isNotEmpty())

            // The card quotes the *obfuscated* source span, not the normalised "otp" the rules
            // matched on: what the user reads is what the sender wrote.
            assertEquals(
                "the strong card must quote the obfuscated source span for «$raw»",
                expectedQuote,
                strong.first().quote.text
            )
            j.ui.evidence.forEach { assertQuoteIsVerbatim(j.typed, it) }
        }
    }

    // ------------------------------------------------------------------------------------ journey 7

    @Test
    fun unsupportedLanguageSurfacesUnableToVerifyInsteadOfAVerdict() {
        for ((name, raw) in listOf("Mandarin" to unsupportedMandarin, "Tamil" to unsupportedTamil)) {
            val j = scanned(raw)

            assertEquals(
                "$name must not be guessed at",
                RiskLabel.UNABLE_TO_VERIFY,
                j.outcome.result.risk.label
            )
            assertTrue(
                "the engine must say which language it could not read",
                j.outcome.result.limitations.any {
                    it.contains("Is bhasha ko abhi poori tarah check nahi kar sakte")
                }
            )

            assertTrue("$name must become an Unable to Verify surface", j.ui.status is ResultStatus.UnableToVerify)
            assertNull("no score may be shown for $name", j.ui.risk.score)
            assertEquals("no band may be coloured for $name", RiskTone.NEUTRAL, j.ui.risk.tone)
            assertEquals(ResultCopy.UNABLE_LABEL.hinglish, j.ui.risk.label.hinglish)
            assertEquals("an unverifiable input is always low confidence", ConfidenceLevel.LOW, j.ui.confidence.level)
            assertTrue("no evidence may be invented for $name", j.ui.evidence.isEmpty())
            assertFalse(
                "$name must never read as low risk",
                j.ui.visibleStrings().any { it.contains("Kam khatra") }
            )

            // The reason is a first-class value, and the user still learns the language was the
            // problem — through the surface's limitation list.
            val status = j.ui.status as ResultStatus.UnableToVerify
            assertTrue(
                "the failure must be one of the declared coverage reasons, was ${status.reason}",
                status.reason in setOf(UnverifiedReason.UNSUPPORTED_LANGUAGE, UnverifiedReason.UNREADABLE_INPUT)
            )
            assertTrue("what failed must be stated", status.whatFailed.hinglish.isNotBlank())
            assertTrue("the safest next step must be stated", status.safestNextStep.hinglish.isNotBlank())
            assertTrue(
                "the language explanation must reach the user through the limitations",
                j.ui.visibleStrings().any {
                    it.contains("Is bhasha ko abhi poori tarah check nahi kar sakte")
                }
            )
        }
    }

    // ----------------------------------------------------------------------------------- journey 7b

    @Test
    fun unreadableInputWithoutAVerifiedQuoteIsNeverRenderedAsGreen() {
        val j = scanned(unreadableButTypable)

        // The engine's own answer here is a low band with no signal behind it…
        assertEquals(RiskLabel.LOW_RISK, j.outcome.result.risk.label)
        assertTrue("…and it carries a limitation rather than a clean bill", j.outcome.result.limitations.isNotEmpty())

        // …but the surface refuses to draw a green band without a single verified quote.
        assertTrue(
            "a band with no verified evidence must degrade to Unable to Verify",
            j.ui.status is ResultStatus.UnableToVerify
        )
        assertEquals(UnverifiedReason.NO_VERIFIED_EVIDENCE, (j.ui.status as ResultStatus.UnableToVerify).reason)
        assertEquals(RiskTone.NEUTRAL, j.ui.risk.tone)
        assertNull(j.ui.risk.score)
        assertTrue(j.ui.evidence.isEmpty())
        assertEquals(ConfidenceLevel.LOW, j.ui.confidence.level)

        // The engine's "…iska matlab 100% safe nahi hai" sentence must be scrubbed, not shown:
        // BEHAVIOR_SPEC:11 / UI_SPEC:11 forbid any absolute-safety phrasing on screen.
        assertFalse(
            "the absolute-safety phrase reached the surface",
            j.ui.limitations.any { it.hinglish.contains("100% safe") }
        )
        assertTrue(
            "the scrubbed sentence must be replaced by neutral copy",
            j.ui.limitations.any { it.hinglish == ResultCopy.ABSOLUTE_CLAIM_REPLACEMENT.hinglish }
        )
    }

    // ------------------------------------------------------------------- composable-only guarantees

    /**
     * Guarantees from the specs that live **only** in a Composable and therefore cannot be asserted
     * on a pure JVM. Each one is covered above by its state-level equivalent; this list exists so the
     * gap is owned by whoever can add a Compose UI-test dependency, not silently forgotten.
     *
     *  - *No Result surface for a refused input.* `ResultRouteHost` returns before composing
     *    anything when the outcome is null (AppScreens.kt:153). State-level equivalent asserted in
     *    [emptyAndEmojiOnlyInputCannotReachAVerdict]: the screen refuses (`canCheck == false`,
     *    `checkText() == null`) and the pipeline answer for those inputs is UNABLE_TO_VERIFY.
     *  - *The disabled Check button.* The `enabled` attribute is on the Composable
     *    (ScanScreen.kt:651); asserted instead through `ScanInputState.canCheck` and
     *    `ScanInputRules.checkBlockingError`.
     *  - *Quote highlighting.* `ExactQuoteBlock` paints the span recorded on `ExactQuote`
     *    (ResultScreen.kt:382); asserted instead that `start..endExclusive` slices the typed text to
     *    the shown quote, so the highlight cannot drift from the source.
     *  - *The Unable banner and the badge being drawn as separate elements.* `ResultScreen` draws
     *    `UnableToVerifyBanner` only for an unverified state and always renders `ConfidenceBadgeView`
     *    beside—not inside—`RiskHeader` (ResultScreen.kt:97-103). Asserted instead on the state:
     *    `status`, `risk` and `confidence` are three separate fields and the risk/confidence labels
     *    differ.
     *  - *TalkBack announcement order.* The merged semantics node is on the top bar
     *    (ResultScreen.kt:145); asserted instead that `ResultUiState.screenDescription()` puts the
     *    risk content description before the confidence label.
     *  - *320 dp / 200 % font-scale clipping.* Layout-only (UI_SPEC:25); no state equivalent exists.
     */
    private fun gapsForComposableOnlyRules() = Unit
}
