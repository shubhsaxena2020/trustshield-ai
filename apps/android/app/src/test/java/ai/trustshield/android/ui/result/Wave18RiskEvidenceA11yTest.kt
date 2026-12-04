package ai.trustshield.android.ui.result

import ai.trustshield.android.core.analysis.LocalScanPipeline
import ai.trustshield.android.ui.navigation.AnalysisToResult
import ai.trustshield.android.ui.theme.Contrast
import ai.trustshield.android.ui.theme.RiskTone
import ai.trustshield.android.ui.theme.RiskToneCopy
import ai.trustshield.android.ui.theme.TsMotion
import ai.trustshield.android.ui.theme.TsPalette
import ai.trustshield.android.ui.theme.TsTokens
import ai.trustshield.android.ui.theme.TsTypeScale
import ai.trustshield.android.ui.theme.container
import ai.trustshield.android.ui.theme.onContainer
import ai.trustshield.android.ui.theme.onSurface
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File
import java.util.Locale

/**
 * Wave 18 — accessibility contract for the risk/evidence surface (`ResultScreen`).
 *
 * Pure JVM (`testDebugUnitTest`): this project has **no Compose UI-test dependency**, so every
 * guarantee here is pinned on the two artifacts that can be checked without a device —
 *
 *  1. the **pure state/copy/semantics API** that drives the panel ([ResultUiState], [ResultCopy],
 *     [RiskToneCopy], [TsTokens], [TsMotion], [Contrast]), and
 *  2. the **shipped composable source**, read as text, for the wiring that only exists inside a
 *     `@Composable` (which semantics node carries which description, and in which order they are
 *     declared). That is the same source-scan technique `ResultScreenStrayTextTest` already uses,
 *     including `assumeTrue` when the source tree is not visible from the Gradle working directory.
 *
 * What is pinned, in `docs/android/UI_SPEC.md` ("Polish and accessibility acceptance") terms:
 *
 *  1. colour is never the only differentiator — every risk tone travels with a visible label, a
 *     glyph/icon and a spoken description, and the description always begins with the label;
 *  2. TalkBack order is risk -> confidence -> evidence, and no evidence string is smuggled into the
 *     panel's single announcement (evidence is announced card by card, after the head);
 *  3. an evidence card exposes the **exact quote as text**, and that text is a verbatim substring of
 *     the analysed input (or an exact prefix of it, when shortened);
 *  4. every `Unable to Verify` state says what failed **and** the safest next step, in Hinglish and
 *     English, for unsupported language / unreadable audio-OCR / camera no-decode / empty input;
 *  5. no string on this surface claims absolute safety or a confirmed scam, and an authority word on
 *     its own can never produce a critical escalation;
 *  6. 48 dp minimum target, >= 4.5:1 normal-text contrast for every risk tone in both themes, and
 *     reduced motion loses no essential information.
 *
 * Defects found while reading (not encoded as passing expectations here, see the class report):
 *  - `ui/navigation/AppScreens.kt:200` maps every engine `UNABLE_TO_VERIFY` to
 *    `InputCoverage.UNREADABLE`, so `ResultCopy.UNSUPPORTED_LANGUAGE_FAILED`
 *    (`ui/result/ResultUiState.kt:705`) is unreachable from the shipped app and a Tamil-only message
 *    is explained as "text/audio was not clear".
 *  - `ResultScreen.kt:197` still draws `Score: N/100` as a `Text` inside the risk header even though
 *    `ResultUiState.kt:352` states the figure is spoken only — TalkBack therefore announces it twice.
 *  - `AbsoluteSafetyGuard.forbiddenPhrases` (`ui/result/ResultUiState.kt:548`) bans safety claims but
 *    no guilt claim ("confirmed scam", "pakka scam"), which the call surface does ban
 *    (`ui/call/CallShieldCopy.kt:15`).
 */
class Wave18RiskEvidenceA11yTest {

    // ------------------------------------------------------------------ helpers

    /** The two languages the surface must be usable in; Hindi copy is derived, not asserted here. */
    private val languages = listOf(UiLanguage.HINGLISH, UiLanguage.ENGLISH)

    private fun lower(text: String): String = text.lowercase(Locale.ROOT)

    private fun assertPresent(what: String, value: String) {
        assertTrue("$what must be non-blank", value.isNotBlank())
    }

    private fun evidence(
        id: String = "e1",
        quote: String,
        severity: EvidenceSeverity = EvidenceSeverity.WATCH
    ) = ResultEvidenceInput(
        id = id,
        module = "rules/test",
        titleHinglish = "Sanket",
        titleEnglish = "Signal",
        detailHinglish = "Detail",
        detailEnglish = "Detail",
        severity = severity,
        quote = quote
    )

    private fun input(
        source: String,
        coverage: InputCoverage = InputCoverage.READABLE_SUPPORTED,
        riskTone: RiskTone = RiskTone.RED,
        confidence: ConfidenceLevel = ConfidenceLevel.HIGH,
        evidence: List<ResultEvidenceInput> = emptyList()
    ) = ResultInput(
        sourceText = source,
        coverage = coverage,
        riskTone = riskTone,
        confidence = confidence,
        evidence = evidence
    )

    /** The shipped chain for a real scan: engine outcome -> the panel's presentation state. */
    private fun shippedState(raw: String): ResultUiState =
        AnalysisToResult.build(LocalScanPipeline().analyzeText(raw))

    private fun shippedImageState(recognisedText: String): ResultUiState =
        AnalysisToResult.build(LocalScanPipeline().analyzeImageText(recognisedText))

    /** Resolves `app/src/main/java/.../<relative>` from wherever Gradle ran the test. */
    private fun mainSource(relative: String): File? {
        var dir: File = File("").absoluteFile
        repeat(6) {
            val candidate = File(dir, "src/main/java/ai/trustshield/android/$relative")
            if (candidate.isFile) return candidate
            dir = dir.parentFile ?: return null
        }
        return null
    }

    // --------------------------------------------------- 1. risk is never colour-only

    @Test
    fun everyRiskToneCarriesALabelAGlyphAndASpokenDescription() {
        // The frozen non-colour contract itself.
        assertTrue(RiskToneCopy.REQUIRES_LABEL_TEXT)
        assertTrue(RiskToneCopy.REQUIRES_ICON)
        assertTrue(RiskToneCopy.REQUIRES_CONTENT_DESCRIPTION)
        assertFalse(
            "colour must never be the sole differentiator",
            RiskToneCopy.COLOUR_IS_SOLE_DIFFERENTIATOR
        )

        assertEquals(
            "every tone has exactly one presentation",
            RiskTone.entries.toSet(),
            RiskToneCopy.all.map { it.tone }.toSet()
        )

        RiskTone.entries.forEach { tone ->
            val p = RiskToneCopy.of(tone)
            assertTrue("tone $tone must be self-describing", RiskToneCopy.isSelfDescribing(tone))
            assertPresent("$tone label (hinglish)", p.label.hinglish)
            assertPresent("$tone label (english)", p.label.english)
            assertPresent("$tone icon name", p.iconName)
            assertPresent("$tone glyph", p.glyph)
            assertPresent("$tone content description (hinglish)", p.contentDescription.hinglish)
            assertPresent("$tone content description (english)", p.contentDescription.english)

            languages.forEach { language ->
                val label = p.label.pick(language)
                val spoken = p.contentDescription.pick(language)
                // The spoken form is a real description, not a repeat of the label...
                assertNotEquals("$tone/$language must say more than the bare label", label, spoken)
                // ...and it always starts with the label, so TalkBack repeats what the eye sees.
                assertTrue(
                    "$tone/$language description must open with the visible label: \\"$spoken\\"",
                    spoken.startsWith(label)
                )
            }
        }
    }

    @Test
    fun riskTonesAreToldApartByTextNotByHue() {
        // Pairwise distinct visible labels, glyphs and descriptions: a colour-blind user still has
        // three independent channels, and the labels are words rather than shapes only.
        val tones = RiskTone.entries
        for (i in tones.indices) {
            for (j in i + 1 until tones.size) {
                val a = RiskToneCopy.of(tones[i])
                val b = RiskToneCopy.of(tones[j])
                assertNotEquals("${tones[i]}/${tones[j]} share a Hinglish label", a.label.hinglish, b.label.hinglish)
                assertNotEquals("${tones[i]}/${tones[j]} share an English label", a.label.english, b.label.english)
                assertNotEquals("${tones[i]}/${tones[j]} share a glyph", a.glyph, b.glyph)
                assertNotEquals(
                    "${tones[i]}/${tones[j]} share a spoken description",
                    a.contentDescription.english,
                    b.contentDescription.english
                )
            }
        }
        tones.forEach { tone ->
            val label = RiskToneCopy.of(tone).label.hinglish
            assertTrue(
                "tone $tone label must contain a letter, not just a glyph: \\"$label\\"",
                label.any { it.isLetter() }
            )
        }
    }

    @Test
    fun theRenderedBandAlwaysCarriesItsLabelAndDescriptionAsStrings() {
        ResultFixtures.all.forEach { state ->
            assertPresent("risk label for ${state.risk.tone}", state.risk.label.hinglish)
            assertPresent("risk glyph for ${state.risk.tone}", state.risk.glyph)
            languages.forEach { language ->
                val visible = state.visibleStrings(language)
                val label = state.risk.label.pick(language)
                val spoken = state.risk.contentDescription.pick(language)
                assertTrue("risk label must be a drawn string: \\"$label\\"", visible.contains(label))
                assertTrue("risk description must be exposed: \\"$spoken\\"", visible.contains(spoken))
                assertTrue("risk description must open with the label", spoken.startsWith(label))
            }
        }
    }

    @Test
    fun confidenceIsNeverColourOrBarOnlyEither() {
        ConfidenceLevel.entries.forEach { level ->
            assertPresent("$level confidence label", ResultCopy.confidenceLabel(level).hinglish)
            assertPresent("$level confidence label (en)", ResultCopy.confidenceLabel(level).english)
            assertPresent("$level confidence reason", ResultCopy.confidenceReason(level).hinglish)
            assertPresent("$level confidence reason (en)", ResultCopy.confidenceReason(level).english)
            assertPresent("$level confidence glyph", ResultCopy.confidenceGlyph(level))
        }
        // Labels and glyphs are distinct per level, so the badge is readable with colour off.
        val labels = ConfidenceLevel.entries.map { ResultCopy.confidenceLabel(it).hinglish }
        assertEquals("confidence labels must be distinct", labels.size, labels.toSet().size)
        val glyphs = ConfidenceLevel.entries.map { ResultCopy.confidenceGlyph(it) }
        assertEquals("confidence glyphs must be distinct", glyphs.size, glyphs.toSet().size)

        ResultFixtures.all.forEach { state ->
            assertPresent("state confidence reason", state.confidence.reason.hinglish)
            assertPresent("state confidence glyph", state.confidence.glyph)
        }
    }

    // ------------------------------------------------------- 2. TalkBack reading order

    @Test
    fun talkBackHearsRiskThenConfidenceBeforeAnyEvidence() {
        ResultFixtures.all.forEach { state ->
            languages.forEach { language ->
                val description = state.screenDescription(language, 70)
                val risk = state.risk.contentDescription.pick(language)
                val confidenceLabel = state.confidence.label.pick(language)
                val scoreClause = RiskScoreSpeech.announcement(70, language)

                assertTrue(
                    "the panel announcement must open with the risk: \\"$description\\"",
                    description.startsWith(risk)
                )
                assertTrue(
                    "the risk label must be part of the announcement",
                    description.contains(state.risk.label.pick(language))
                )
                assertTrue(
                    "confidence must be exposed in the announcement: \\"$description\\"",
                    description.contains(confidenceLabel)
                )
                val riskAt = description.indexOf(risk)
                val confidenceAt = description.indexOf(confidenceLabel)
                val scoreAt = description.indexOf(scoreClause)
                assertTrue(
                    "risk ($riskAt) must precede confidence ($confidenceAt): \\"$description\\"",
                    riskAt < confidenceAt
                )
                assertTrue(
                    "confidence ($confidenceAt) must precede the score ($scoreAt): \\"$description\\"",
                    confidenceAt < scoreAt
                )

                // Evidence is announced card by card after the head, so nothing from it may be
                // folded into the panel description (that would pre-empt the reading order).
                assertFalse(
                    "the evidence section title must not be part of the head announcement",
                    description.contains(ResultCopy.EVIDENCE_SECTION.pick(language))
                )
                state.evidence.forEach { item ->
                    assertFalse(
                        "evidence title swallowed by the head announcement: \\"${item.title.pick(language)}\\"",
                        description.contains(item.title.pick(language))
                    )
                    assertFalse(
                        "evidence quote swallowed by the head announcement: \\"${item.quote.text}\\"",
                        description.contains(item.quote.text)
                    )
                }
            }
        }
    }

    @Test
    fun unableToVerifyStillAnnouncesRiskAndConfidenceBeforeTheFailureDetail() {
        // The degraded state must not lose the two-value head: a screen reader still hears a risk
        // position (the refusal) and a confidence position (low) before anything else.
        listOf(
            ResultFixtures.unsupportedLanguage,
            ResultFixtures.unreadable,
            shippedState(""),
            shippedState("\uD83D\uDE00\uD83D\uDE00\uD83C\uDF89")
        ).forEach { state ->
            assertTrue("fixture must degrade to Unable to Verify", state.unableToVerify)
            languages.forEach { language ->
                val description = state.screenDescription(language, null)
                val risk = state.risk.contentDescription.pick(language)
                val confidence = state.confidence.label.pick(language)
                assertTrue("head must open with the risk", description.startsWith(risk))
                assertTrue("head must name confidence", description.contains(confidence))
                assertTrue(
                    "confidence must come after the risk",
                    description.indexOf(confidence) > description.indexOf(risk)
                )
                // No figure is invented for a refusal.
                assertFalse(
                    "unverified results must not announce a score: \\"$description\\"",
                    description.contains("/100") || description.contains("out of 100") ||
                        description.contains("mein se")
                )
            }
        }
    }

    @Test
    fun theComposableDeclaresTheSameOrderAndTheSameDescriptions() {
        val file = mainSource("ui/result/ResultScreen.kt")
        assumeTrue("ResultScreen.kt is not visible from the unit-test working dir", file != null)
        val text = file!!.readText()

        // Panel head: risk first, then confidence -> the summary, exactly as the state provides it.
        val riskAt = text.indexOf("RiskHeader(")
        val confidenceAt = text.indexOf("ConfidenceBadgeView(")
        val evidenceAt = text.indexOf("EvidenceSection(")
        assertTrue("ResultScreen must render the risk header", riskAt >= 0)
        assertTrue("ResultScreen must render the confidence badge", confidenceAt >= 0)
        assertTrue("ResultScreen must render the evidence section", evidenceAt >= 0)
        assertTrue(
            "declaration order must be risk -> confidence -> evidence ($riskAt/$confidenceAt/$evidenceAt)",
            riskAt < confidenceAt && confidenceAt < evidenceAt
        )

        // The semantics nodes the state feeds.
        listOf(
            "contentDescription = state.screenDescription(language, riskScore)",
            "contentDescription = risk.contentDescription.pick(language)",
            "badge.label.pick(language)",
            "badge.reason.pick(language)",
            "status.whatFailed.pick(language)",
            "status.safestNextStep.pick(language)",
            "risk.glyph",
            "risk.label.pick(language)",
            "quote.text",
            "item.module",
            "item.severityLabel.pick(language)"
        ).forEach { needle ->
            assertTrue("ResultScreen.kt must still declare `$needle`", text.contains(needle))
        }
    }

    // --------------------------------------------- 3. quotes are exposed as text, verbatim

    @Test
    fun everyEvidenceCardExposesTheQuoteAsTextNotOnlyAnIcon() {
        val withEvidence = ResultFixtures.all.filter { it.evidence.isNotEmpty() }
        assertTrue("fixtures must exercise evidence cards", withEvidence.isNotEmpty())

        withEvidence.forEach { state ->
            languages.forEach { language ->
                val visible = state.visibleStrings(language)
                state.evidence.forEach { item ->
                    assertPresent("quote text", item.quote.text)
                    assertTrue(
                        "a quote must be more than a one-glyph decoration: \\"${item.quote.text}\\"",
                        item.quote.text.length > 1 && item.quote.text.any { it.isLetterOrDigit() }
                    )
                    assertNotEquals(
                        "the glyph is supplementary, never the only rendering",
                        item.glyph,
                        item.quote.text
                    )
                    assertTrue(
                        "the quote must be one of the strings the card draws: \\"${item.quote.text}\\"",
                        visible.contains(item.quote.text)
                    )
                    assertTrue(
                        "the severity label must be a drawn string too",
                        visible.contains(item.severityLabel.pick(language))
                    )
                    assertPresent("evidence title", item.title.pick(language))
                    assertPresent("evidence detail", item.detail.pick(language))
                }
            }
        }
    }

    @Test
    fun everyRenderedQuoteIsAVerbatimSubstringOfTheInput() {
        ResultFixtures.allInputs.forEach { src ->
            val state = ResultPresenter.build(src)
            state.evidence.forEach { item ->
                val quote = item.quote
                val span = src.sourceText.substring(quote.start, quote.endExclusive)
                if (quote.truncated) {
                    val prefix = quote.text.removeSuffix(ResultPresenter.ELLIPSIS)
                    assertTrue("shortened quote must keep an exact prefix", span.startsWith(prefix))
                    assertTrue(
                        "shortened quote must still verify against the source",
                        TextNormalise.isExactQuote(src.sourceText, prefix)
                    )
                } else {
                    assertEquals("quote must be the source span itself", span, quote.text)
                    assertTrue(
                        "quote must verify as a normalised substring of the input",
                        TextNormalise.isExactQuote(src.sourceText, quote.text)
                    )
                }
                assertTrue(
                    "quote must be a literal substring of the input, never a paraphrase",
                    src.sourceText.contains(quote.text.removeSuffix(ResultPresenter.ELLIPSIS))
                )
            }
        }
    }

    @Test
    fun aQuoteThatDoesNotVerifyNeverReachesTheCard() {
        // The accessibility failure mode this guards: an icon plus an invented quote reads as
        // evidence to a screen-reader user. Unverifiable quotes must vanish, not be softened.
        val source = "Namaste, aapka parcel ready hai."
        val state = ResultPresenter.build(
            input(
                source,
                evidence = listOf(evidence(id = "fake", quote = "turant 50000 bhejo warna arrest hoga"))
            )
        )
        assertTrue("unverifiable evidence must degrade the result", state.unableToVerify)
        assertTrue("no card may be rendered", state.evidence.isEmpty())
        assertEquals(listOf("fake"), state.droppedEvidence.ids)
        languages.forEach { language ->
            state.visibleStrings(language).forEach { text ->
                assertFalse(
                    "dropped quote text must not be drawn anywhere: \\"$text\\"",
                    lower(text).contains("turant 50000 bhejo")
                )
            }
        }
    }

    // ------------------------------------- 4. Unable to Verify: what failed + safest next step

    @Test
    fun unableToVerifyStatesWhatFailedAndTheSafestNextStepInBothLanguages() {
        val cases = listOf(
            "unsupported language (contract fixture)" to ResultFixtures.unsupportedLanguage,
            "unreadable audio/OCR (contract fixture)" to ResultFixtures.unreadable,
            "unreadable audio/OCR (shipped chain)" to shippedImageState(""),
            "camera no-decode (shipped chain, nothing recognised)" to shippedImageState(""),
            "empty input (shipped chain)" to shippedState(""),
            "emoji-only input (shipped chain)" to shippedState("\uD83D\uDE00\uD83D\uDE00\uD83C\uDF89")
        )

        cases.forEach { (label, state) ->
            assertTrue("$label must be Unable to Verify, was ${state.status}", state.unableToVerify)
            val unable = state.status as ResultStatus.UnableToVerify
            assertEquals("$label must never assert a risk band", RiskTone.NEUTRAL, state.risk.tone)
            assertEquals("$label must sit at low confidence", ConfidenceLevel.LOW, state.confidence.level)

            // The refusal must not be dressed up as a calm "low risk" verdict.
            assertEquals(
                "$label must show the refusal label",
                ResultCopy.UNABLE_LABEL.hinglish,
                state.risk.label.hinglish
            )
            assertNotEquals(
                "$label must not borrow the calm tone label",
                RiskToneCopy.GREEN.label.hinglish,
                state.risk.label.hinglish
            )

            languages.forEach { language ->
                val failed = unable.whatFailed.pick(language)
                val nextStep = unable.safestNextStep.pick(language)
                assertPresent("$label whatFailed/$language", failed)
                assertPresent("$label safestNextStep/$language", nextStep)

                // "What failed" names a failure, it is not a repeat of the heading.
                assertNotEquals(
                    "$label/$language whatFailed must not be the heading again",
                    ResultCopy.UNABLE_LABEL.pick(language),
                    failed
                )
                // "Safest next step" is actionable: no link, no OTP, verify yourself.
                assertTrue(
                    "$label/$language next step must mention OTP: \\"$nextStep\\"",
                    lower(nextStep).contains("otp")
                )
                assertTrue(
                    "$label/$language next step must mention links: \\"$nextStep\\"",
                    lower(nextStep).contains("link")
                )

                // Both halves are genuinely bilingual, not one language filled twice.
                assertNotEquals(
                    "$label whatFailed must be translated, not copied",
                    unable.whatFailed.hinglish,
                    unable.whatFailed.english
                )
                assertNotEquals(
                    "$label safestNextStep must be translated, not copied",
                    unable.safestNextStep.hinglish,
                    unable.safestNextStep.english
                )

                // The refusal is not the "no risk found" message.
                assertNotEquals(
                    "$label/$language must not sound like the calm tone",
                    RiskToneCopy.NEUTRAL.contentDescription.pick(language),
                    state.risk.contentDescription.pick(language)
                )
                assertTrue(
                    "$label/$language copy must pass the absolute-safety guard",
                    AbsoluteSafetyGuard.isClean(failed) && AbsoluteSafetyGuard.isClean(nextStep)
                )
            }
        }
    }

    @Test
    fun theUnsupportedLanguageCaseUsesTheSpecWording() {
        // Pinned on the contract path. NOTE: the shipped navigation host folds this reason into
        // `UNREADABLE` (AppScreens.kt:200), so this copy is currently fixture-only — see the class
        // report; the shipped chain is asserted separately below without blessing that mapping.
        val unable = ResultFixtures.unsupportedLanguage.status as ResultStatus.UnableToVerify
        assertEquals(UnverifiedReason.UNSUPPORTED_LANGUAGE, unable.reason)
        assertEquals(
            ResultCopy.UNSUPPORTED_LANGUAGE_FAILED.hinglish,
            unable.whatFailed.hinglish
        )
        assertTrue("the failure must name the language", lower(unable.whatFailed.hinglish).contains("bhasha"))
        assertTrue("the failure must name the language", lower(unable.whatFailed.english).contains("language"))
        assertEquals(ResultCopy.SAFEST_NEXT_STEP.hinglish, unable.safestNextStep.hinglish)
        assertTrue(
            "an unsupported language must also be stated as a limitation",
            ResultFixtures.unsupportedLanguage.limitations.any {
                it.hinglish == ResultCopy.DEFAULT_LIMITATION_LANGUAGE.hinglish
            }
        )
    }

    @Test
    fun theShippedChainNeverTurnsAnUnreadableInputIntoAReassurance() {
        // Real engine, real mapping: a Tamil-only message, a camera pass that recognised nothing and
        // an emoji-only message all degrade honestly. Which "what failed" line is chosen is a
        // navigation concern (see the report); the accessibility invariants must hold regardless.
        listOf(
            ResultFixtures.UNSUPPORTED_LANGUAGE_SOURCE,
            "",
            "\uD83D\uDE00\uD83D\uDE00\uD83C\uDF89"
        ).forEach { raw ->
            val state = shippedState(raw)
            assertTrue("input \\"$raw\\" must degrade", state.unableToVerify)
            assertNoReassurance(state, "shipped-degrade")
        }
        assertNoReassurance(shippedImageState(""), "shipped-no-decode")
    }

    private fun assertNoReassurance(state: ResultUiState, where: String) {
        assertEquals("$where: refusal label", ResultCopy.UNABLE_LABEL.hinglish, state.risk.label.hinglish)
        assertEquals("$where: low confidence", ConfidenceLevel.LOW, state.confidence.level)
        languages.forEach { language ->
            val unable = state.status as? ResultStatus.UnableToVerify
            assertTrue("$where/$language must state what failed", unable?.whatFailed?.pick(language)?.isNotBlank() == true)
            assertTrue(
                "$where/$language must state the safest next step",
                unable?.safestNextStep?.pick(language)?.isNotBlank() == true
            )
            state.visibleStrings(language).forEach { text ->
                assertTrue("$where/$language leaked absolute-safety copy: \\"$text\\"", AbsoluteSafetyGuard.isClean(text))
                assertFalse(
                    "$where/$language claims low risk: \\"$text\\"",
                    lower(text).contains(RiskToneCopy.GREEN.label.hinglish.lowercase(Locale.ROOT))
                )
            }
        }
    }

    // ---------------------------------- 5. no absolute-safety and no guilt-claim copy

    @Test
    fun noStringOnTheRiskSurfaceClaimsAbsoluteSafetyOrAConfirmedScam() {
        // Every banned shape this surface must never produce, in either language.
        val banned = listOf(
            "100% safe",
            "100 % safe",
            "100 percent safe",
            "100 per cent safe",
            "absolutely safe",
            "guaranteed safe",
            "risk-free",
            "risk free",
            "zero risk",
            "confirmed scam",
            "confirmed fraud",
            "scam confirmed",
            "pakka scam",
            "final verdict",
            "definitely a scam"
        )

        ResultFixtures.all.forEach { state ->
            languages.forEach { language ->
                (state.visibleStrings(language) + state.screenDescription(language, 70)).forEach { text ->
                    val flat = lower(text)
                    assertTrue(
                        "absolute-safety phrasing in \\"$text\\"",
                        AbsoluteSafetyGuard.violations(text).isEmpty()
                    )
                    banned.forEach { phrase ->
                        assertFalse(
                            "banned claim \\"$phrase\\" reachable in \\"$text\\"",
                            flat.contains(phrase)
                        )
                    }
                }
            }
        }
    }

    @Test
    fun anEngineSuppliedGuiltClaimCannotReachTheHeader() {
        // The header label always comes from C02's tone copy, never from engine text, so a hostile
        // detail cannot relabel the band. (Its own sentence *is* scrubbable only for safety claims —
        // the missing guilt guard is reported, not encoded as a passing expectation.)
        val source = "Aapka account update ho gaya hai."
        val state = ResultPresenter.build(
            input(
                source,
                riskTone = RiskTone.AMBER,
                evidence = listOf(
                    evidence(
                        id = "guilt",
                        quote = "Aapka account update ho gaya hai",
                        severity = EvidenceSeverity.STRONG
                    )
                )
            )
        )
        assertEquals(
            "the band label must stay the tone label",
            RiskToneCopy.AMBER.label.hinglish,
            state.risk.label.hinglish
        )
        languages.forEach { language ->
            assertEquals(
                "the band description must stay the tone description",
                RiskToneCopy.AMBER.contentDescription.pick(language),
                state.risk.contentDescription.pick(language)
            )
        }
    }

    @Test
    fun authorityWordsAloneCanNeverProduceACriticalEscalation() {
        // `ScoredResult.escalateCritical` is documented (LocalScorer.kt:31) as requiring a verified
        // value ask *plus* corroboration; one stage alone must never raise the full-screen alert.
        val singleStageInputs = listOf(
            "Main CBI officer bol raha hoon",
            "Aapko 2 ghante mein arrest hoga",
            "Kisi ko mat batana"
        )
        singleStageInputs.forEach { raw ->
            val outcome = LocalScanPipeline().analyzeText(raw)
            assertFalse(
                "\\"$raw\\" is one stage only and must not escalate: ${outcome.result.stages}",
                outcome.escalateCritical
            )
            val state = AnalysisToResult.build(outcome)
            // And whatever band results, the surface keeps the two-value accessibility head.
            languages.forEach { language ->
                assertTrue(
                    "risk must still be announced for \\"$raw\\"",
                    state.screenDescription(language, null).startsWith(state.risk.contentDescription.pick(language))
                )
            }
        }
    }

    // ------------------------- 6. touch target, contrast, reduced motion, large text

    @Test
    fun theMinimumTouchTargetTokenIsAtLeastFortyEightDp() {
        assertTrue(
            "MinTouchTarget must be >= 48 dp, was ${TsTokens.MinTouchTarget.value}",
            TsTokens.MinTouchTarget.value >= 48f
        )
        // Composable-side guarantee (not assertable on the JVM): every control on the panel is
        // heightIn(min = TsTokens.MinTouchTarget) — see ResultScreen.kt:134, :149 and the shared
        // action modifier at :418-420. Pinned on the token here, reported as a composable property.
    }

    @Test
    fun everyRiskToneMeetsNormalTextContrastInBothThemes() {
        assertEquals(4.5, Contrast.NORMAL_TEXT_MIN, 0.0)
        RiskTone.entries.forEach { tone ->
            listOf(false, true).forEach { dark ->
                val theme = if (dark) "dark" else "light"
                // Quote blocks / chips: onContainer text on the tone container.
                val onTone = Contrast.ratio(tone.onContainer(dark), tone.container(dark))
                assertTrue(
                    "$tone/$theme onContainer-on-container is $onTone:1, below 4.5:1",
                    onTone >= Contrast.NORMAL_TEXT_MIN
                )
                // Severity label + risk glyph drawn straight onto the screen surface.
                val surface = if (dark) TsPalette.SurfaceDark else TsPalette.SurfaceLight
                val onCardSurface = Contrast.ratio(tone.onSurface(dark), surface)
                assertTrue(
                    "$tone/$theme onSurface-on-surface is $onCardSurface:1, below 4.5:1",
                    onCardSurface >= Contrast.NORMAL_TEXT_MIN
                )
            }
        }
    }

    @Test
    fun reducedMotionRemovesAnimationAndLosesNoInformation() {
        // Motion tokens collapse to zero when the user asked for reduced motion...
        assertEquals(0, TsMotion.duration(TsMotion.Token.MotionMediumMs, reducedMotion = true))
        assertEquals(0, TsMotion.duration(TsMotion.Token.MotionShortMs, reducedMotion = true))
        assertEquals(
            TsTokens.MotionShortMs,
            TsMotion.duration(TsMotion.Token.MotionShortMs, reducedMotion = false)
        )
        // ...and a critical alert never loops or pulses, with or without reduced motion.
        assertFalse(TsMotion.CRITICAL_ALERT_REPEATS)
        assertEquals(180..240, TsTokens.MotionBandMs)

        // Nothing essential lives in a transition: every meaning-bearing string of every state is
        // present in the static surface, so a 0 ms scene still says everything.
        ResultFixtures.all.forEach { state ->
            languages.forEach { language ->
                val visible = state.visibleStrings(language)
                assertTrue(visible.contains(state.risk.label.pick(language)))
                assertTrue(visible.contains(state.risk.contentDescription.pick(language)))
                assertTrue(visible.contains(state.confidence.label.pick(language)))
                assertTrue(visible.contains(state.confidence.reason.pick(language)))
                // The glyph is a supplementary channel only; it is never the carrier of meaning.
                assertPresent("risk glyph", state.risk.glyph)
                assertPresent("confidence glyph", state.confidence.glyph)
                (state.status as? ResultStatus.UnableToVerify)?.let { unable ->
                    assertTrue(visible.contains(unable.whatFailed.pick(language)))
                    assertTrue(visible.contains(unable.safestNextStep.pick(language)))
                }
                state.evidence.forEach { item ->
                    assertTrue(visible.contains(item.quote.text))
                }
            }
        }
    }

    @Test
    fun riskCopyStaysReadableAtLargeFontScaleBecauseNothingIsBakedIntoADimension() {
        // The pure part of the 320 dp / 200% rule: every string the panel shows is a whole String in
        // the state, so it can wrap; only an exact quote may be shortened by the state, and it is
        // flagged when it is. (The composable side — no maxLines/singleLine/TextOverflow, one pinned
        // height for the static band bar — is already pinned by
        // ResultScreenStrayTextTest#resultScreenTextHasNoFixedHeightOrLineLimitSoLargeFontScaleWraps.)
        ResultFixtures.all.forEach { state ->
            languages.forEach { language ->
                assertTrue(
                    "the panel must expose text at all",
                    state.visibleStrings(language).isNotEmpty()
                )
            }
            state.evidence.forEach { item ->
                if (item.quote.text.endsWith(ResultPresenter.ELLIPSIS)) {
                    assertTrue(
                        "a shortened quote must be flagged so the caption can say so",
                        item.quote.truncated
                    )
                }
            }
        }
        // Type scale is the spec's 14/16/20/28 sp set, so nothing asks for a size outside the system
        // typography at large font scale.
        assertEquals(listOf(14f, 16f, 20f, 28f), TsTypeScale.AllowedSp)
        TsTypeScale.AllowedSp.forEach { size ->
            assertTrue("$size sp must be a declared step", TsTypeScale.isAllowed(size))
        }
    }
}
