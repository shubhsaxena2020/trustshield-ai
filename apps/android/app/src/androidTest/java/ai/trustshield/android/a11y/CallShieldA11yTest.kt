package ai.trustshield.android.a11y

import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.performScrollTo
import androidx.test.ext.junit.runners.AndroidJUnit4
import ai.trustshield.android.ui.call.AlertSeverity
import ai.trustshield.android.ui.call.CallAlert
import ai.trustshield.android.ui.call.CallLanguage
import ai.trustshield.android.ui.call.CallShieldCopy
import ai.trustshield.android.ui.call.CallShieldScreen
import ai.trustshield.android.ui.call.CallStage
import ai.trustshield.android.ui.call.CallUiState
import ai.trustshield.android.ui.call.ConfidenceLevel
import ai.trustshield.android.ui.call.ConsentState
import ai.trustshield.android.ui.call.MicPermission
import ai.trustshield.android.ui.call.RecognitionDisclosure
import ai.trustshield.android.ui.call.RecognizerStatus
import ai.trustshield.android.ui.call.SessionPhase
import ai.trustshield.android.ui.call.StageChip
import ai.trustshield.android.ui.call.emptyStageChips
import ai.trustshield.android.ui.theme.RiskTone
import ai.trustshield.android.ui.theme.RiskToneCopy
import ai.trustshield.android.ui.theme.TrustShieldTheme
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Instrumented accessibility contract for Call Shield — the Compose half of the a11y audit
 * (`docs/android/A11Y_AUDIT.md` §2.3, §4, §6.3).
 *
 * ## What this file is
 *
 * Each test guards one numbered audit row and asserts the **target** semantics written in the audit,
 * never a line number of `CallShieldScreen.kt`: a sibling child is editing that file while this test
 * runs, so anything pinned to a line would rot within the hour. Every assertion is read off the
 * semantics tree — the tree an accessibility service actually traverses — and never off pixels.
 *
 * | test | audit row | target |
 * | --- | --- | --- |
 * | [releasedCriticalAlertAnnouncesItselfThroughALiveRegion] | CS-1 | the sticky warning is a live region when the tone is high risk |
 * | [anAlertThatAppearsWhileTheUserDoesNothingAnnouncesItself] | CS-1 / §6.3 | start, escalate to CRITICAL, do nothing for 10 s — it must be armed to announce itself |
 * | [aToneThatIsNotHighRiskArmsNoLiveRegion] | CS-1 (negative) | nothing arms a live region when no high-risk alert is released |
 * | [theWarningAnnouncementSpeaksTheRiskWordBeforeTheWarningBody] | CS-2 | "Zyada khatra. <warning> <no-accusation>" — the risk word first |
 * | [titleRiskAndStagesAreHeadings] | CS-3 | the title is a heading; Risk and Stages are sub-headings |
 * | [riskAndConfidenceAreTwoSeparateStopsAndBothExplainersAreSpoken] | CS-4 | two readings, two stops, both explainer sentences heard |
 * | [stopIsReachableWithoutScrollingAndSaysWhatItStops] | CS-8 | Stop outside the body scroll, `Role.Button`, label says what it stops |
 * | [noAnnouncementIsEmptyOrAGlyphOnly] | CS-7 | no `contentDescription` is blank or a lone glyph |
 *
 * ## No microphone, no session, no permission
 *
 * Every test renders [CallShieldScreen] directly with a **fixed [CallUiState]**. The screen is a
 * presentation layer (its own header says nothing in that package opens a microphone), so the
 * `onEvent` sink is `{}` and no speech session, recogniser, permission request, network call or
 * haptic fires. The state that the audited §6.3 scripted chunk produces is [criticalState]; the one
 * dynamic test reproduces the *timing* of that journey (the tone escalates with no user action) by
 * flipping the state, not by starting audio.
 *
 * ## Expected failures against `CallShieldScreen.kt` before the CS-1..CS-4 fix lands
 *
 * Today the sticky warning carries no `liveRegion` and its merged `contentDescription` is
 * `body + " " + noAccusation` (the tone label drawn inside it is dropped); there is no `heading()`
 * anywhere on the destination; and the risk meter merges risk **and** confidence into one
 * description that swallows both explainer sentences. So **five of the eight tests fail today**:
 * [releasedCriticalAlertAnnouncesItselfThroughALiveRegion],
 * [anAlertThatAppearsWhileTheUserDoesNothingAnnouncesItself],
 * [theWarningAnnouncementSpeaksTheRiskWordBeforeTheWarningBody],
 * [titleRiskAndStagesAreHeadings] and
 * [riskAndConfidenceAreTwoSeparateStopsAndBothExplainersAreSpoken].
 *
 * The other three — the CS-1 negative case, Stop-first (CS-8) and the glyph guard (CS-7) — pass
 * today, because wave 1 already moved Stop above the scroll and gave it an announced label. They
 * exist so the day an edit drifts back is a red build.
 *
 * ## What this cannot prove
 *
 * The semantics tree shows which announcement channel is *armed*; it cannot show that TalkBack
 * spoke. "Heard" in this file always means "reachable by an accessibility service as this node's
 * announcement". The recorded spoken pass (§4 session M4, §6.3 transcript) is still the only proof
 * of sound, and it needs the owner's device — `docs/android/A11Y_AUDIT.md` §7.
 *
 * ## Copy, not line numbers
 *
 * Every asserted string comes from the copy layer ([CallShieldCopy], [RiskToneCopy]) rather than a
 * literal in the screen, so a wording change in one place moves the test with it. The app ships no
 * `testTag`s (adding them would mean editing other packages' production files), so nodes are
 * located by their announcement; where that is the only handle, the failure message says so.
 *
 * Node properties are read through `contains`/`get`, both members of `SemanticsConfiguration`, so
 * this file needs no import that its sibling androidTest files do not already use.
 */
@RunWith(AndroidJUnit4::class)
class CallShieldA11yTest {

    @get:Rule
    val compose = createComposeRule()

    // ---------------------------------------------------------------------------------------- fixtures

    /**
     * The state the audited §6.3 journey reaches: consent given, session listening past one minute,
     * a released CRITICAL alert with a money/credential ask and three corroborating stages, Hinglish
     * (the shipping default). Built as plain data — no reducer, no session, no microphone.
     */
    private fun criticalState(): CallUiState = CallUiState(
        consent = ConsentState.GIVEN,
        phase = SessionPhase.LISTENING,
        language = CallLanguage.HINGLISH,
        permission = MicPermission.GRANTED,
        recognizer = RecognizerStatus.AVAILABLE,
        recognitionDisclosure = RecognitionDisclosure.ON_DEVICE_UNVERIFIED,
        elapsedSeconds = 64,
        stages = litStages(),
        tone = RiskTone.RED,
        confidence = ConfidenceLevel.HIGH,
        moneyOrCredentialAsk = true,
        alert = CallAlert(
            severity = AlertSeverity.CRITICAL,
            tone = RiskTone.RED,
            stages = listOf(CallStage.AUTHORITY, CallStage.SECRECY_ISOLATION, CallStage.ASK),
            moneyOrCredentialAsk = true
        )
    )

    /** The same session before anything was released: a tone that is not high risk, no alert. */
    private fun safeState(): CallUiState = criticalState().copy(
        stages = emptyStageChips(),
        tone = RiskTone.GREEN,
        confidence = ConfidenceLevel.MEDIUM,
        moneyOrCredentialAsk = false,
        alert = null
    )

    /** Three lit stages with a synthetic, obviously fake quote each (no real call content). */
    private fun litStages(): List<StageChip> {
        val quotes = mapOf(
            CallStage.AUTHORITY to "Main cyber crime branch se Inspector bol raha hoon",
            CallStage.SECRECY_ISOLATION to "Yeh confidential case hai, kisi ko mat batana",
            CallStage.ASK to "Case clear karne ke liye 50,000 bhejo"
        )
        return emptyStageChips().map { chip ->
            val quote = quotes[chip.stage]
            if (quote == null) chip else chip.copy(acceptedQuotes = 1, quote = quote)
        }
    }

    /** Renders the audited composable with fixed state and swallows every event it raises. */
    private fun renderScreen(state: CallUiState) {
        compose.setContent {
            TrustShieldTheme(darkTheme = false) {
                CallShieldScreen(state = state, onEvent = {})
            }
        }
        compose.waitForIdle()
    }

    // ------------------------------------------------------------------------------- semantics read

    /**
     * Every node an accessibility service can reach. The **merged** tree is the default on purpose:
     * `mergeDescendants` is exactly the mechanism that can swallow a sentence, and TalkBack reads the
     * merged result, so an assertion made only on the unmerged tree would pass while the user heard
     * nothing.
     */
    private fun allNodes(unmerged: Boolean = false): List<SemanticsNode> = compose
        .onAllNodes(SemanticsMatcher("every semantics node") { true }, useUnmergedTree = unmerged)
        .fetchSemanticsNodes()

    private fun descriptions(node: SemanticsNode): List<String> =
        if (node.config.contains(SemanticsProperties.ContentDescription)) {
            node.config[SemanticsProperties.ContentDescription]
        } else {
            emptyList()
        }

    private fun texts(node: SemanticsNode): List<String> =
        if (node.config.contains(SemanticsProperties.Text)) {
            node.config[SemanticsProperties.Text].map { it.text }
        } else {
            emptyList()
        }

    private fun liveRegionOf(node: SemanticsNode): LiveRegionMode? =
        if (node.config.contains(SemanticsProperties.LiveRegion)) {
            node.config[SemanticsProperties.LiveRegion]
        } else {
            null
        }

    private fun roleOf(node: SemanticsNode): Role? =
        if (node.config.contains(SemanticsProperties.Role)) {
            node.config[SemanticsProperties.Role]
        } else {
            null
        }

    /**
     * What is heard for [node]. A `contentDescription` *replaces* the merged child text in the
     * announcement — that precedence is the whole of CS-2 and CS-4 — and the text is the fallback for
     * a node that exposes no description.
     */
    private fun spoken(node: SemanticsNode): String {
        val description = descriptions(node).joinToString(" ").trim()
        if (description.isNotEmpty()) return description
        return texts(node).joinToString(" ").trim()
    }

    /**
     * Everything the node carries — announcement *and* merged child text — used only to **locate** a
     * section while the fix is still moving nodes around. Never used to decide what is heard.
     */
    private fun everythingSaid(node: SemanticsNode): String =
        (descriptions(node) + texts(node)).joinToString(" ").trim()

    /** Merged nodes whose announcement contains [fragment]. */
    private fun nodesSaying(fragment: String): List<SemanticsNode> =
        allNodes().filter { spoken(it).contains(fragment) }

    private fun liveRegionNodes(): List<SemanticsNode> = compose
        .onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.LiveRegion))
        .fetchSemanticsNodes()

    private fun headingNodes(): List<SemanticsNode> = compose
        .onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.Heading))
        .fetchSemanticsNodes()

    /** For failure messages: what the screen offers today, so a red build explains itself. */
    private fun announcements(): List<String> =
        allNodes().map { spoken(it) }.filter { it.isNotEmpty() }

    /**
     * The heading that introduces the section starting at [anchorTop]: the closest heading at or
     * above it. A heading may legitimately be a merged card (the pattern `ResultScreen.RiskHeader`
     * uses) whose own utterance does not repeat the section label, so matching on copy alone is not
     * enough.
     */
    private fun nearestHeadingAtOrAbove(
        headings: List<SemanticsNode>,
        anchorTop: Float,
        excludeIds: Set<Int>
    ): SemanticsNode? = headings
        .filter { it.id !in excludeIds && it.boundsInRoot.top <= anchorTop + 1f }
        .maxByOrNull { it.boundsInRoot.top }

    /** The sticky warning: the merged node that announces the warning body. */
    private fun warningNode(): SemanticsNode? = nodesSaying(WARNING_BODY_FRAGMENT)
        .firstOrNull { descriptions(it).isNotEmpty() }
        ?: nodesSaying(WARNING_BODY_FRAGMENT).firstOrNull()

    private fun <T> orFail(value: T?, message: String): T = value ?: throw AssertionError(message)

    // =================================================================================================
    // CS-1 (HIGH) — a CRITICAL alert must make a sound, with no swipe and no tap
    // =================================================================================================

    /**
     * Audit §2.3 CS-1: the sticky warning "has **no `liveRegion`** and is never focused. A
     * digital-arrest pattern that lights up mid-call changes the screen in silence".
     *
     * Target: the banner is a live region. `Polite` and `Assertive` are both accepted here — the
     * audit's target wording is "polite-then-assertive" and this row is about the alert being armed
     * at all; the mode is confirmed by ear in the recorded pass (§4 M4).
     *
     * Pre-fix expectation: **FAIL** — no `liveRegion` anywhere on the destination.
     */
    @Test
    fun releasedCriticalAlertAnnouncesItselfThroughALiveRegion() {
        renderScreen(criticalState())

        val armed = liveRegionNodes()
        assertTrue(
            "CS-1 (HIGH): the sticky warning is the one element that must interrupt, and no node on " +
                "this screen declares a live region, so a CRITICAL alert arrives in silence. " +
                "Announcements were: ${announcements()}",
            armed.isNotEmpty()
        )

        val banner = orFail(
            armed.firstOrNull { spoken(it).contains(WARNING_BODY_FRAGMENT) },
            "CS-1: a live region is armed, but not the one that announces the alert: the warning " +
                "banner must be the live region, not the ticking session summary (which must stay " +
                "polled, CS-6). Armed announcements were: ${armed.map { spoken(it) }}"
        )
        val mode = liveRegionOf(banner)
        assertTrue(
            "CS-1: the warning must be a polite or assertive live region, was: $mode",
            mode == LiveRegionMode.Polite || mode == LiveRegionMode.Assertive
        )
    }

    /**
     * Audit §6.3, "the decisive test on this screen": start a session, let the tone flip to CRITICAL,
     * then **do nothing for 10 seconds**. A listener must hear the warning announce itself.
     *
     * The "do nothing" is mechanical: after the state flip there is no `performClick`, no focus
     * request, no scroll and no swipe — only the main clock advancing the audited ten seconds. If the
     * announcement needs a user action, this fails.
     *
     * Pre-fix expectation: **FAIL** — nothing is a live region before or after the escalation.
     */
    @Test
    fun anAlertThatAppearsWhileTheUserDoesNothingAnnouncesItself() {
        val state = mutableStateOf(safeState())
        compose.setContent {
            TrustShieldTheme(darkTheme = false) {
                CallShieldScreen(state = state.value, onEvent = {})
            }
        }
        compose.waitForIdle()

        assertTrue(
            "fixture: no live region may be armed before an alert is released; armed: " +
                liveRegionNodes().map { spoken(it) },
            liveRegionNodes().isEmpty()
        )
        assertTrue(
            "fixture: the safe state must not show a warning banner; announcements were: " +
                announcements(),
            nodesSaying(WARNING_BODY_FRAGMENT).isEmpty()
        )

        // The session escalates on its own — the state a scripted scam chunk produces. From here on
        // the test only waits.
        state.value = criticalState()
        compose.waitForIdle()
        compose.mainClock.advanceTimeBy(10_000)
        compose.waitForIdle()

        val armed = liveRegionNodes()
        assertTrue(
            "CS-1 (decisive test, A11Y_AUDIT §6.3): a digital-arrest pattern that lights up mid-call " +
                "must announce itself with no user action; 10 s after the escalation the screen had " +
                "no live region at all, so the room stays silent. Announcements were: " +
                announcements(),
            armed.isNotEmpty()
        )
        orFail(
            armed.firstOrNull { spoken(it).contains(WARNING_BODY_FRAGMENT) },
            "CS-1: a live region is armed, but not the warning banner — the announcement must carry " +
                "the warning itself. Armed announcements were: ${armed.map { spoken(it) }}"
        )
    }

    /**
     * The other half of the CS-1 contract: the live region is armed by a **high-risk** tone, not
     * unconditionally. The session summary is re-described every whole minute and must never be
     * pushed at TalkBack, so a state with nothing released must contain no live region at all.
     *
     * Pre-fix expectation: **PASS** (nothing is a live region yet) — the regression guard against a
     * fix that arms the banner unconditionally, or arms the timer.
     */
    @Test
    fun aToneThatIsNotHighRiskArmsNoLiveRegion() {
        renderScreen(safeState())

        assertTrue(
            "fixture: the safe tone must actually be on screen; announcements were: " +
                announcements(),
            nodesSaying(RiskToneCopy.of(RiskTone.GREEN).label.hinglish).isNotEmpty()
        )

        val armed = liveRegionNodes()
        assertTrue(
            "CS-1 (negative): with no released high-risk alert nothing on this screen may be a live " +
                "region — the once-a-minute session summary in particular must stay a polled node; " +
                "armed: ${armed.map { spoken(it) }}",
            armed.isEmpty()
        )
    }

    // =================================================================================================
    // CS-2 (HIGH) — the merged announcement must open with the risk word
    // =================================================================================================

    /**
     * Audit §2.3 CS-2: the banner's merged `contentDescription = body + " " + noAccusation` **drops
     * the tone label** drawn inside it, so the alert is heard without its risk word.
     *
     * Target, verbatim from the audit: `"Zyada khatra. <warning> <no-accusation>"` — risk first,
     * exactly as `RiskToneSemantics.kt` requires of every composite.
     *
     * The node is located by the warning body, so the assertion still works if the fix reorders or
     * re-splits the description; what is asserted is the order.
     *
     * Pre-fix expectation: **FAIL** — the description starts with "Digital arrest scam ka pattern…".
     */
    @Test
    fun theWarningAnnouncementSpeaksTheRiskWordBeforeTheWarningBody() {
        renderScreen(criticalState())

        val toneLabel = RiskToneCopy.of(RiskTone.RED).label.hinglish
        val warning = orFail(
            warningNode(),
            "CS-2: no node announces the warning body at all, so the alert has no announcement to " +
                "order. Announcements were: ${announcements()}"
        )
        val announcement = spoken(warning)

        val toneAt = announcement.indexOf(toneLabel)
        val bodyAt = announcement.indexOf(WARNING_BODY_FRAGMENT)
        assertTrue(
            "CS-2: the alert is heard without its risk word '$toneLabel'; heard: $announcement",
            toneAt >= 0
        )
        assertTrue(
            "CS-2: the risk word must come before the warning body, not after it — a listener must " +
                "know how bad it is before the paragraph starts; heard: $announcement",
            toneAt < bodyAt
        )
    }

    // =================================================================================================
    // CS-3 (MEDIUM) — the destination has heading navigation at all
    // =================================================================================================

    /**
     * Audit §2.3 CS-3: `heading()` has **0 occurrences** on Call Shield, so heading navigation does
     * nothing and the title is an ordinary text stop.
     *
     * Target: "title is a heading; Risk, Stages, Degraded state are sub-headings, so a user can jump
     * straight to the stage list". Only the sections this fixture renders are asserted — the degraded
     * state card is conditional and is not on screen in [criticalState].
     *
     * The Risk and Stages headings are located geometrically as well as by copy: the audit does not
     * fix the wording of a new stage-list heading, and a heading is allowed to be a merged card whose
     * announcement does not repeat its own label (the `ResultScreen.RiskHeader` pattern).
     *
     * Pre-fix expectation: **FAIL** — `headingNodes()` is empty.
     */
    @Test
    fun titleRiskAndStagesAreHeadings() {
        renderScreen(criticalState())

        val headings = headingNodes()
        val said = headings.map { everythingSaid(it) }
        assertTrue(
            "CS-3: heading() has 0 occurrences on this destination, so heading navigation does " +
                "nothing and the title is an ordinary text stop; headings were: $said",
            headings.isNotEmpty()
        )

        val title = orFail(
            headings.firstOrNull { everythingSaid(it).contains(CallShieldCopy.title.hinglish) },
            "CS-3: the screen title '${CallShieldCopy.title.hinglish}' must be a heading; " +
                "headings were: $said"
        )

        // The risk section label as it is really drawn (own node, unmerged tree).
        val riskAnchorTop = orFail(
            allNodes(unmerged = true)
                .filter { node -> texts(node).any { it.contains(CallShieldCopy.riskHeading.hinglish) } }
                .minOfOrNull { it.boundsInRoot.top },
            "fixture: the risk section label '${CallShieldCopy.riskHeading.hinglish}' is not on screen"
        )
        val risk = orFail(
            nearestHeadingAtOrAbove(headings, riskAnchorTop, excludeIds = setOf(title.id)),
            "CS-3: the risk section must be a sub-heading so a user can jump to it; headings " +
                "were: $said"
        )

        val firstStageTop = orFail(
            nodesSaying(CallShieldCopy.stageLabel(CallStage.AUTHORITY).hinglish)
                .minOfOrNull { it.boundsInRoot.top },
            "fixture: the first stage chip must be on screen"
        )
        val stages = orFail(
            nearestHeadingAtOrAbove(headings, firstStageTop, excludeIds = setOf(title.id, risk.id)),
            "CS-3: the stage list must open with its own heading, so a user can jump from risk to " +
                "the five stages instead of swiping through them; headings were: $said"
        )
        assertTrue(
            "CS-3: the stage heading must come after the risk section (risk top " +
                "${risk.boundsInRoot.top}, stages top ${stages.boundsInRoot.top})",
            stages.boundsInRoot.top >= risk.boundsInRoot.top
        )
    }

    // =================================================================================================
    // CS-4 (MEDIUM) — risk and confidence are two readings, and both explainers are heard
    // =================================================================================================

    /**
     * Audit §2.3 CS-4: the risk meter merges risk **and** confidence into one `contentDescription`
     * and thereby swallows both explainer lines — "the two sentences that say what the band means are
     * never spoken by any node". The screen's own contract says "two separate readings, never
     * merged".
     *
     * Four assertions, in the order the defect bites:
     *  1. both explainer sentences are still rendered (a fix must not delete them);
     *  2. each sentence reaches a node's **spoken** form — text or description, whichever is
     *     announced — so a merged parent whose `contentDescription` omits the sentence does not count
     *     as "reachable";
     *  3. the two sentences are never carried by the same node;
     *  4. risk and confidence are two stops: some node announces the tone without the confidence
     *     level, and some node announces the level without the tone. Only "some node" is required
     *     because the polled session summary deliberately carries both (CS-6, §6.3 utterance 9).
     *
     * Pre-fix expectation: **FAIL** — one merged node carries both readings and neither sentence.
     */
    @Test
    fun riskAndConfidenceAreTwoSeparateStopsAndBothExplainersAreSpoken() {
        renderScreen(criticalState())

        val riskExplainer = CallShieldCopy.riskExplainer.hinglish
        val confidenceExplainer = CallShieldCopy.confidenceExplainer.hinglish
        val toneLabel = RiskToneCopy.of(RiskTone.RED).label.hinglish
        val confidenceLevel = CallShieldCopy.confidenceLevel(ConfidenceLevel.HIGH).hinglish

        // 1. The copy is still on the screen (own nodes, before any merge is considered).
        for (explainer in listOf(riskExplainer, confidenceExplainer)) {
            assertTrue(
                "CS-4: the explainer sentence must still be rendered: $explainer",
                compose.onAllNodes(hasText(explainer, substring = true), useUnmergedTree = true)
                    .fetchSemanticsNodes()
                    .isNotEmpty()
            )
        }

        // 2. Each sentence reaches a spoken node.
        val riskOwners = nodesSaying(riskExplainer)
        val confidenceOwners = nodesSaying(confidenceExplainer)
        assertTrue(
            "CS-4: the risk explainer is never announced — a merged parent description swallows it; " +
                "announcements were: ${announcements()}",
            riskOwners.isNotEmpty()
        )
        assertTrue(
            "CS-4: the confidence explainer is never announced — a merged parent description " +
                "swallows it; announcements were: ${announcements()}",
            confidenceOwners.isNotEmpty()
        )

        // 3. The two sentences are two stops.
        assertTrue(
            "CS-4: risk and confidence must be two readings, never merged into one; a single node " +
                "carries both explainers",
            riskOwners.map { it.id }.intersect(confidenceOwners.map { it.id }.toSet()).isEmpty()
        )

        // 4. The two readings are two stops.
        val toneWithoutConfidence = allNodes().filter {
            spoken(it).contains(toneLabel) && !spoken(it).contains(confidenceLevel)
        }
        val confidenceWithoutTone = allNodes().filter {
            spoken(it).contains(confidenceLevel) && !spoken(it).contains(toneLabel)
        }
        assertTrue(
            "CS-4: the risk reading is only ever announced together with the confidence reading, so " +
                "one stop still carries both readings. Announcements were: ${announcements()}",
            toneWithoutConfidence.isNotEmpty()
        )
        assertTrue(
            "CS-4: the confidence reading is only ever announced together with the risk reading, so " +
                "one stop still carries both readings. Announcements were: ${announcements()}",
            confidenceWithoutTone.isNotEmpty()
        )
    }

    // =================================================================================================
    // CS-8 (MEDIUM) — Stop is the first control outside the body scroll, and says what it stops
    // =================================================================================================

    /**
     * Audit §2.3 CS-8 and §6.3 stop 4: "Stop is the first control after the title chrome, outside the
     * scroll, with an announced label that says what stops".
     *
     * Three mechanical assertions:
     *  - `Role.Button`, so double-tap is offered;
     *  - the announced label names the **microphone**, not just "Stop" — the §6.3 target utterance is
     *    "Stop — sunna band karein, mic band ho jata hai";
     *  - no scrollable ancestor, and a position above every control in the body list. "Outside the
     *    scroll" is asserted with `performScrollTo`, which throws "Semantic Node has no parent layout
     *    with a Scroll SemanticsAction" when there is no scrollable ancestor: a *passing* scroll would
     *    mean the fastest way out of a live call is behind a swipe.
     *
     * Pre-fix expectation: **PASS** (wave 1 moved Stop above the warning and gave it the label) — the
     * test exists so the day Stop drifts back below the stages is a red build.
     */
    @Test
    fun stopIsReachableWithoutScrollingAndSaysWhatItStops() {
        renderScreen(criticalState())

        val stops = compose
            .onAllNodes(hasContentDescription(STOP_LABEL_FRAGMENT, substring = true))
            .fetchSemanticsNodes()
        assertTrue(
            "CS-8: exactly one Stop control must be exposed, found ${stops.size}: " +
                stops.map { spoken(it) },
            stops.size == 1
        )
        val stop = stops[0]

        assertTrue(
            "CS-8: Stop must be announced as a button, role was: ${roleOf(stop)}",
            roleOf(stop) == Role.Button
        )
        assertTrue(
            "CS-8: the announced label must say what stops (the microphone), not just 'Stop'; " +
                "heard: ${spoken(stop)}",
            spoken(stop).lowercase().contains(STOP_MIC_WORD)
        )

        val scrolled = runCatching {
            compose.onAllNodes(hasContentDescription(STOP_LABEL_FRAGMENT, substring = true))[0]
                .performScrollTo()
        }
        assertTrue(
            "CS-8: Stop must live outside the scrolling body so it is reachable without swiping " +
                "through the stages; performScrollTo found a scrollable ancestor instead of failing " +
                "with 'no parent layout with a Scroll SemanticsAction'",
            scrolled.isFailure
        )

        // Above every control in the body list: the risk section and the pause control.
        val bodyTops = listOfNotNull(
            nodesSaying(CallShieldCopy.riskHeading.hinglish).minOfOrNull { it.boundsInRoot.top },
            nodesSaying(CallShieldCopy.pause.hinglish).minOfOrNull { it.boundsInRoot.top }
        )
        val bodyTop = orFail(bodyTops.minOrNull(), "fixture: the body list must be on screen")
        assertTrue(
            "CS-8: Stop is the first control after the title chrome, so it must sit above the body " +
                "list (stop top ${stop.boundsInRoot.top}, body top $bodyTop)",
            stop.boundsInRoot.top < bodyTop
        )
    }

    // =================================================================================================
    // CS-7 (MEDIUM) — nothing is announced as nothing, or as a lone glyph
    // =================================================================================================

    /**
     * Audit §2.3 CS-7 (the same defect as QR-3 on the QR screen): the glyph badge is the icon
     * channel, and a badge that leaks into the tree as its own stop reads "!!", "1" or a check mark —
     * a stop that says nothing.
     *
     * Target: every `contentDescription` on the screen is something a person can act on: not blank,
     * not a single character, and containing at least one letter or digit. The glyph is still drawn;
     * it just is not the announcement. Checked on the merged tree, i.e. exactly the nodes an
     * accessibility service presents.
     *
     * Pre-fix expectation: **PASS** (the glyphs are merged inside labelled composites today) — a
     * regression guard.
     */
    @Test
    fun noAnnouncementIsEmptyOrAGlyphOnly() {
        renderScreen(criticalState())

        val offenders = mutableListOf<String>()
        allNodes().forEach { node ->
            descriptions(node).forEach { description ->
                val trimmed = description.trim()
                when {
                    trimmed.isEmpty() -> offenders += "<blank contentDescription>"
                    trimmed.length < 2 -> offenders += "'$trimmed' (single character)"
                    trimmed.none { it.isLetterOrDigit() } -> offenders += "'$description' (glyph only)"
                }
            }
        }
        assertTrue(
            "CS-7: a node must never be announced as nothing or as a lone glyph — the glyph belongs " +
                "inside the labelled composite; offenders: $offenders",
            offenders.isEmpty()
        )
    }

    private companion object {
        /**
         * Enough of the CRITICAL warning body to locate the banner without pinning the whole
         * paragraph; both `warningHigh` and `warningCritical` open with "Digital arrest scam ka
         * pattern", so a copy trim inside the sentence does not break the locator.
         */
        const val WARNING_BODY_FRAGMENT = "Digital arrest scam ka pattern"

        /** The Stop control's announced label starts with "Stop — …". */
        const val STOP_LABEL_FRAGMENT = "Stop"

        /** The smallest word that proves the label names what goes off. */
        const val STOP_MIC_WORD = "mic"
    }
}
