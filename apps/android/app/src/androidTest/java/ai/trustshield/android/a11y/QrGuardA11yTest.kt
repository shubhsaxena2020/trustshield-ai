package ai.trustshield.android.a11y

import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import ai.trustshield.android.input.qr.QrSimulationFlow
import ai.trustshield.android.input.qr.SimulatedQrFixtures
import ai.trustshield.android.ui.qr.CameraUiStatus
import ai.trustshield.android.ui.qr.ObservedQr
import ai.trustshield.android.ui.qr.Occlusion
import ai.trustshield.android.ui.qr.QrEvent
import ai.trustshield.android.ui.qr.QrGuardHostContent
import ai.trustshield.android.ui.qr.QrGuardScreen
import ai.trustshield.android.ui.qr.QrGuardSession
import ai.trustshield.android.ui.qr.QrLanguage
import ai.trustshield.android.ui.qr.QrPermissionAction
import ai.trustshield.android.ui.qr.QrPermissionState
import ai.trustshield.android.ui.qr.QrPermissionUi
import ai.trustshield.android.ui.qr.QrPhase
import ai.trustshield.android.ui.qr.QrPolicy
import ai.trustshield.android.ui.qr.QrReducer
import ai.trustshield.android.ui.qr.QrSignal
import ai.trustshield.android.ui.qr.QrSignalCopy
import ai.trustshield.android.ui.qr.QrStrings
import ai.trustshield.android.ui.qr.QrUiState
import ai.trustshield.android.ui.qr.RegisteredPayee
import ai.trustshield.android.ui.qr.maskPayeeId
import ai.trustshield.android.ui.theme.TrustShieldTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Instrumented accessibility contract for QR Guard — the Compose half of the a11y audit
 * (`docs/android/A11Y_AUDIT.md` §2.4, §4, §6.4).
 *
 * ## What this file is
 * Each test guards one numbered audit row and asserts the **target** semantics from the audit, not
 * the line numbers of the file under test (a sibling child is editing `QrGuardScreen.kt` at the same
 * time, so anything that pins a line number would rot within the hour). Where the audit gives a
 * decisive test in §6.4, the test here is that decisive test, mechanised:
 *
 *  - (a) a valid mismatch must announce itself with no swipe -> [validMismatchAnnouncesItselfWithMaskedHandles];
 *  - (b) a TalkBack double-tap on re-register must open the PIN gate -> [reRegisterControlIsActivatableAndReachesThePinGate].
 *
 * | test | row | target |
 * | --- | --- | --- |
 * | `validMismatchAnnouncesItselfWithMaskedHandles` | QR-1 | polite live region on the banner, naming both masked ids |
 * | `reRegisterControlIsActivatableAndReachesThePinGate` | QR-2 | `hasClickAction()` and the click opens the PIN gate |
 * | `languageChipsExposeSelectedRadioState` | QR-4 | two radio buttons, exactly one selected |
 * | `cameraAndSignalPanelsAreHeadings` | QR-8 | camera panel and signal panel are headings |
 * | `pinFieldKeepsItsLabelAndMaskedEntryFeedback` | QR-6 | label stays a label, masked entry still reported |
 * | `mandatoryConfirmationIsASingleNode` | QR-7 | the settlement sentence is exactly one node |
 * | `hinglishScreenAnnouncesNoBareVerdictLiteral` (x2) | QR-5 | no bare English "match"/"mismatch" literal |
 * | `occludedStateNeverAnnouncesTamper` | BEHAVIOR_SPEC §"QR and payment semantics" / UI_SPEC "no decode" | never "tamper" |
 *
 * ## No camera, no network, no real QR
 * Nothing here requests the CAMERA permission or opens a sensor. The two end-to-end tests render
 * [QrGuardHostContent] with `showPreview = false` (so no `PreviewView` is created) and drive the
 * *shipped* [QrGuardSession] with P3-15's [SimulatedQrFixtures] demo flows — synthetic, obviously
 * fake `upi://pay` payloads replayed through the real `QrWatcher`. The screen-level tests render
 * [QrGuardScreen] with state derived from the real [QrReducer], so the "valid mismatch" fixture is
 * produced by the shipped rule (three consecutive valid decoded mismatches), not hand-written.
 *
 * ## Expected failures before the wave-2 fix lands
 * Against `QrGuardScreen.kt` at `8c3d24b`: QR-1, QR-2, QR-4, QR-6, QR-7 and QR-8 fail (no live
 * region, no click action, no selected state, `contentDescription` replacing the PIN label, the
 * settlement sentence twice, no `heading()` on the two state panels); QR-5 fails because the
 * observed-id line ends in the bare literal `match`/`mismatch`. The occlusion test passes today
 * (the "not tamper" copy is already there) and exists to stop a future edit from regressing it.
 *
 * ## Privacy
 * Only masked ids are asserted and only masked ids appear in failure messages: the fixtures are
 * synthetic, and a failure message ends up in a CI log.
 */
@RunWith(AndroidJUnit4::class)
class QrGuardA11yTest {

    @get:Rule
    val compose = createComposeRule()

    private val granted = QrPermissionUi(
        state = QrPermissionState.GRANTED,
        action = QrPermissionAction.NONE
    )

    // ----------------------------------------------------------------------------------- fixtures

    /**
     * A watching session on the merchant's own registered QR, in Hinglish, with a live camera state
     * but no camera: `QrUiState.camera` is the *reported* state, and the renderer only draws it.
     */
    private fun watchingState(): QrUiState = QrUiState(
        phase = QrPhase.WATCH,
        language = QrLanguage.HINGLISH,
        payees = listOf(
            RegisteredPayee(
                handle = SimulatedQrFixtures.MERCHANT_PAYEE,
                name = SimulatedQrFixtures.MERCHANT_DISPLAY_NAME
            )
        ),
        camera = CameraUiStatus.ACTIVE,
        mismatchThreshold = QrPolicy.DEFAULT_MISMATCH_THRESHOLD,
        occlusionBudgetMs = QrPolicy.DEFAULT_OCCLUSION_BUDGET_MS,
        maxPinAttempts = QrPolicy.DEFAULT_MAX_PIN_ATTEMPTS
    )

    /**
     * The valid-mismatch state, produced by the shipped reducer: three consecutive *valid decoded*
     * mismatches (BEHAVIOR_SPEC §"QR and payment semantics"). Two are not enough and a bad decode is
     * not evidence, so the fixture is the rule itself rather than a hand-built alert.
     */
    private fun mismatchState(): QrUiState {
        val policy = QrPolicy.withPin("1234")
        var state = watchingState()
        repeat(QrPolicy.DEFAULT_MISMATCH_THRESHOLD) { index ->
            state = QrReducer.reduce(
                state,
                QrEvent.ValidFrame(
                    payeeAddress = SimulatedQrFixtures.STICKER_PAYEE,
                    payeeName = SimulatedQrFixtures.MERCHANT_DISPLAY_NAME,
                    atMs = 1_000L * (index + 1)
                ),
                policy
            )
        }
        return state
    }

    // ------------------------------------------------------------------------------------ render

    /** Renders the audited renderer alone, capturing every event it raises. */
    private fun renderScreen(state: QrUiState, events: MutableList<QrEvent> = mutableListOf()): MutableList<QrEvent> {
        compose.setContent {
            TrustShieldTheme(darkTheme = false) {
                QrGuardScreen(state = state, onEvent = { event -> events += event })
            }
        }
        compose.waitForIdle()
        return events
    }

    /**
     * Renders the shipped host content with no preview surface: `showPreview = false` means the
     * `PreviewView` branch is never taken, so no camera is bound and no permission is requested.
     */
    private fun renderHost(
        session: QrGuardSession,
        permission: QrPermissionUi = granted
    ): QrGuardSession {
        compose.setContent {
            TrustShieldTheme(darkTheme = false) {
                QrGuardHostContent(
                    session = session,
                    permission = permission,
                    showPreview = false,
                    hapticsEnabled = false,
                    onRequestPermission = {},
                    onOpenSettings = {}
                )
            }
        }
        compose.waitForIdle()
        return session
    }

    /** A session on a frozen clock, so no test waits for the occlusion tick. */
    private fun newSession(): QrGuardSession = QrGuardSession(clock = { 0L })

    // ----------------------------------------------------------------------------- semantics read

    /** Every string a screen reader could announce for [node]: text, description and state. */
    private fun announcementParts(node: SemanticsNode): List<String> {
        val parts = mutableListOf<String>()
        node.config.getOrNull(SemanticsProperties.Text)?.forEach { parts += it.text }
        node.config.getOrNull(SemanticsProperties.ContentDescription)?.let { parts += it }
        node.config.getOrNull(SemanticsProperties.StateDescription)?.let { parts += it }
        return parts
    }

    private fun announcementOf(node: SemanticsNode): String = announcementParts(node).joinToString(" | ")

    /** Every semantics node, as an accessibility service would traverse it. */
    private fun semanticsNodes(unmerged: Boolean = true): List<SemanticsNode> = compose
        .onAllNodes(SemanticsMatcher("every node") { true }, useUnmergedTree = unmerged)
        .fetchSemanticsNodes()

    private fun allAnnouncements(): List<String> = semanticsNodes().map { announcementOf(it) }

    /** Nodes whose own announcement is exactly [sentence] (used for "said once, not twice"). */
    private fun countCarryingExactly(sentence: String, unmerged: Boolean): Int =
        semanticsNodes(unmerged).count { node ->
            announcementParts(node).any { it.trim() == sentence.trim() }
        }

    private fun countMentioning(text: String): Int =
        semanticsNodes().count { node -> announcementParts(node).any { it.contains(text) } }

    private fun liveRegionNodes(): List<SemanticsNode> = compose
        .onAllNodes(
            SemanticsMatcher.keyIsDefined(SemanticsProperties.LiveRegion),
            useUnmergedTree = false
        )
        .fetchSemanticsNodes()

    private fun headingNodes(): List<SemanticsNode> = compose
        .onAllNodes(
            SemanticsMatcher.keyIsDefined(SemanticsProperties.Heading),
            useUnmergedTree = false
        )
        .fetchSemanticsNodes()

    /** The text fields currently on screen (the PIN field is the only one while the gate is closed). */
    private fun editableFieldNodes(): List<SemanticsNode> = compose
        .onAllNodes(
            SemanticsMatcher.keyIsDefined(SemanticsProperties.EditableText),
            useUnmergedTree = false
        )
        .fetchSemanticsNodes()

    // =================================================================================================
    // QR-1 (HIGH) — a valid mismatch must make a sound, and the sound must name the masked handles
    // =================================================================================================

    /**
     * QR-1, audit §2.4 / decisive test §6.4(a): "with Simulate scan producing a valid mismatch, the
     * banner must announce itself with no swipe".
     *
     * The mechanism for "with no swipe" is a `liveRegion` on the banner node; the content that makes
     * the announcement useful is the pair of masked ids already in the banner (the id the QR produced
     * and the id this phone trusts). Both are asserted, because a live region that announces only
     * "QR looks changed" leaves the shopkeeper unable to check which side is which.
     *
     * Pre-fix expectation: FAIL — `SignalBanner` carries no `liveRegion` at `8c3d24b`.
     */
    @Test
    fun validMismatchAnnouncesItselfWithMaskedHandles() {
        // Synthetic QR payloads replayed through the real watcher: no camera, no permission request.
        val session = renderHost(newSession())
        session.simulate(QrSimulationFlow.Mismatch)
        compose.waitForIdle()

        assertEquals(
            "the demo must land in the tamper signal before the announcement is judged",
            QrSignal.MISMATCH,
            session.snapshot().state.signal
        )

        val live = liveRegionNodes()
        assertTrue(
            "QR-1: a valid mismatch must arm a live region, otherwise it arrives in silence",
            live.isNotEmpty()
        )

        // The banner is the live region whose announcement carries the mismatch wording. Both the
        // label and the reviewed content description are accepted, so a copy rewrite does not break
        // the locator.
        val mismatchCopy = QrSignalCopy.of(QrSignal.MISMATCH)
        val markers = listOf(mismatchCopy.label.hinglish, mismatchCopy.contentDescription.hinglish)
        val banner = live.firstOrNull { node ->
            val spoken = announcementOf(node)
            markers.any { spoken.contains(it) }
        }
        assertNotNull(
            "QR-1: no live region belongs to the mismatch banner; live announcements were: " +
                live.map { announcementOf(it) },
            banner
        )
        val bannerNode = banner!!

        assertEquals(
            "QR-1: the mismatch live region must be polite, not assertive",
            LiveRegionMode.Polite,
            bannerNode.config.getOrNull(SemanticsProperties.LiveRegion)
        )

        val announcement = announcementOf(bannerNode)
        val seenMasked = maskPayeeId(SimulatedQrFixtures.STICKER_PAYEE)
        val expectedMasked = maskPayeeId(SimulatedQrFixtures.MERCHANT_PAYEE)

        assertTrue(
            "QR-1: the announcement must name the id read off the QR ($seenMasked); heard: $announcement",
            announcement.contains(seenMasked)
        )
        assertTrue(
            "QR-1: the announcement must name the registered id ($expectedMasked); heard: $announcement",
            announcement.contains(expectedMasked)
        )
        assertFalse(
            "QR-1: an announcement that TalkBack reads out must never carry a full payee id",
            announcement.contains(SimulatedQrFixtures.STICKER_PAYEE)
        )
    }

    // =================================================================================================
    // QR-2 (HIGH) — re-register must be a real click, and the click must open the PIN gate
    // =================================================================================================

    /**
     * QR-2, audit §2.4 / decisive test §6.4(b): "with TalkBack on, a double-tap on re-register must
     * open the PIN gate".
     *
     * TalkBack's double-tap dispatches the `OnClick` accessibility action, not a raw touch, so this
     * test invokes the semantics action — that is the exact path a screen-reader user takes. The
     * complementary rule (a plain *touch* must NOT open the gate, because the hold is the sighted
     * shortcut) is asserted by the sibling `QrGuardHostTest.tappingReRegisterWithoutHoldingDoesNotOpenTheGate`
     * and is deliberately not duplicated here.
     *
     * Pre-fix expectation: FAIL — `role = Role.Button` with only a `pointerInput` hold, so
     * `hasClickAction()` is false and the semantics action does not exist.
     */
    @Test
    fun reRegisterControlIsActivatableAndReachesThePinGate() {
        val session = renderHost(newSession())
        session.simulate(QrSimulationFlow.Match)
        compose.waitForIdle()
        assertEquals(
            "the control under test only exists while watching",
            QrPhase.WATCH,
            session.snapshot().state.phase
        )

        val control = compose.onAllNodes(
            hasContentDescription(QrStrings.reRegister.hinglish, substring = true),
            useUnmergedTree = false
        )
        val controls = control.fetchSemanticsNodes()
        assertEquals(
            "QR-2: exactly one re-register control must be exposed",
            1,
            controls.size
        )

        control[0].assert(hasClickAction()) {
            "QR-2: re-register is announced as a button, so it must carry a click action; " +
                "TalkBack otherwise says 'button' and double-tap does nothing"
        }

        // What TalkBack's double-tap does.
        control[0].performSemanticsAction(SemanticsActions.OnClick)
        compose.waitForIdle()

        assertEquals(
            "QR-2: the click must reach the PIN gate (phase RE_REGISTER)",
            QrPhase.RE_REGISTER,
            session.snapshot().state.phase
        )
        assertTrue(
            "QR-2: the PIN entry field must be on screen once the gate opens",
            editableFieldNodes().isNotEmpty()
        )
    }

    // =================================================================================================
    // QR-4 — the two language chips must expose a selected radio state
    // =================================================================================================

    /**
     * QR-4, audit §2.4: the chips differ only by filled vs outlined `Button`, so TalkBack hears
     * "Hinglish, button" and "English, button" with no way to know which one is active.
     *
     * Target: `selectable(role = Role.RadioButton)`, with exactly one of the two selected.
     *
     * Pre-fix expectation: FAIL — no `Role.RadioButton` and no `Selected` state at `8c3d24b`.
     */
    @Test
    fun languageChipsExposeSelectedRadioState() {
        renderScreen(watchingState())

        val chips = compose.onAllNodes(
            SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.RadioButton),
            useUnmergedTree = false
        ).fetchSemanticsNodes()

        assertEquals(
            "QR-4: both language chips must be exposed as radio buttons",
            2,
            chips.size
        )

        val selected = chips.filter { chip ->
            chip.config.getOrNull(SemanticsProperties.Selected) == true
        }
        assertEquals(
            "QR-4: exactly one language chip must be selected; states were: " +
                chips.map { announcementOf(it) + " selected=" + it.config.getOrNull(SemanticsProperties.Selected) },
            1,
            selected.size
        )
        assertTrue(
            "QR-4: the selected chip must be the active language (Hinglish); heard: " +
                announcementOf(selected[0]),
            announcementOf(selected[0]).contains(QrStrings.hinglish.hinglish)
        )
    }

    // =================================================================================================
    // QR-8 — the camera panel and the signal panel are the two panels that matter; both are headings
    // =================================================================================================

    /**
     * QR-8, audit §2.4: heading navigation on QR Guard is title -> expected merchant -> re-register,
     * so a screen-reader user cannot jump to the live state.
     *
     * Target: the camera panel and the signal panel are `heading()`, so heading navigation reaches
     * the state instead of the setup copy.
     *
     * Pre-fix expectation: FAIL — neither panel is a heading at `8c3d24b`.
     */
    @Test
    fun cameraAndSignalPanelsAreHeadings() {
        renderScreen(mismatchState())

        val headings = headingNodes().map { announcementOf(it) }
        assertTrue(
            "QR-8: the camera panel must be a heading; headings were: $headings",
            headings.any { it.contains(QrStrings.cameraHeading.hinglish) }
        )
        assertTrue(
            "QR-8: the signal panel must be a heading; headings were: $headings",
            headings.any { it.contains(QrSignalCopy.of(QrSignal.MISMATCH).label.hinglish) }
        )
    }

    // =================================================================================================
    // QR-6 — the PIN field announces a label; its masked entry state stays reachable
    // =================================================================================================

    /**
     * QR-6, audit §2.4: the PIN field sets `contentDescription` on the `OutlinedTextField`, which
     * *replaces* the field's own semantics — the label stops being a label and the masked-entry
     * feedback ("4 characters entered") is likely lost.
     *
     * Target: the label stays a `label`; a `contentDescription` may add information but must not be
     * a bare restatement of the label; the field keeps reporting its editable (masked) content.
     *
     * Pre-fix expectation: FAIL — `contentDescription = QrStrings.pinLabel.text(lang)` at
     * `QrGuardScreen.kt:607-610` is exactly the bare restatement this rejects.
     */
    @Test
    fun pinFieldKeepsItsLabelAndMaskedEntryFeedback() {
        val gate = QrReducer.reduce(
            watchingState(),
            QrEvent.RequestReRegister,
            QrPolicy.withPin("1234")
        )
        assertEquals("fixture: the gate must be open before the PIN field renders", QrPhase.RE_REGISTER, gate.phase)
        renderScreen(gate)

        val fields = editableFieldNodes()
        assertEquals(
            "QR-6: exactly one editable field is on screen while the gate is closed",
            1,
            fields.size
        )
        val field = fields[0]

        // 1. The label is a label: either it is part of the field's merged announcement, or a Text
        //    node carrying it sits inside the field's own bounds (a decoration-box label).
        val mergedText = field.config.getOrNull(SemanticsProperties.Text)
            ?.joinToString(" ") { it.text }
            .orEmpty()
        val labelNodes = compose.onAllNodes(
            hasText(QrStrings.pinLabel.hinglish),
            useUnmergedTree = true
        ).fetchSemanticsNodes()
        val labelInsideField = labelNodes.any { label ->
            field.boundsInRoot.contains(label.boundsInRoot.center)
        }
        assertTrue(
            "QR-6: the PIN field must expose its label as a label, not only as a contentDescription; " +
                "field announcement was: ${announcementOf(field)}",
            mergedText.contains(QrStrings.pinLabel.hinglish) || labelInsideField
        )

        // 2. Nothing replaces it: a contentDescription that is just the label again is the defect.
        val description = field.config.getOrNull(SemanticsProperties.ContentDescription)
            ?.joinToString(" ")
            ?.trim()
        assertFalse(
            "QR-6: a contentDescription must not replace the field's own label; " +
                "got a bare contentDescription equal to the label",
            description == QrStrings.pinLabel.hinglish
        )

        // 3. The masked-entry feedback is still reachable: after typing, the field still reports an
        //    editable value (that is what carries "N characters entered" to TalkBack).
        compose.onAllNodes(
            SemanticsMatcher.keyIsDefined(SemanticsProperties.EditableText),
            useUnmergedTree = false
        )[0]
            .performScrollTo()
            .performClick()
            .performTextInput("1234")
        compose.waitForIdle()

        val afterTyping = editableFieldNodes()
        assertEquals("QR-6: the PIN field must still be one field after typing", 1, afterTyping.size)
        assertNotNull(
            "QR-6: the field must keep reporting its masked entry state after input",
            afterTyping[0].config.getOrNull(SemanticsProperties.EditableText)
        )
    }

    // =================================================================================================
    // QR-7 — the mandatory settlement sentence is one node, not two
    // =================================================================================================

    /**
     * QR-7, audit §2.4: `MandatoryConfirmationBanner` puts the sentence in a `contentDescription` on
     * the `Surface` *and* in a child `Text`, so the same sentence is two consecutive stops.
     *
     * Target: exactly one node carries the sentence. The sentence itself is mandatory and verbatim
     * (BEHAVIOR_SPEC), so this test asserts the count, never the wording.
     *
     * Pre-fix expectation: FAIL — two nodes (Surface description + child text).
     */
    @Test
    fun mandatoryConfirmationIsASingleNode() {
        renderScreen(watchingState())
        val sentence = QrStrings.mandatoryConfirmation.hinglish

        val unmerged = countCarryingExactly(sentence, unmerged = true)
        assertEquals(
            "QR-7: the mandatory confirmation must be one node in the unmerged tree; " +
                "a Surface contentDescription plus an identical child Text is two stops",
            1,
            unmerged
        )

        val merged = countCarryingExactly(sentence, unmerged = false)
        assertEquals(
            "QR-7: the mandatory confirmation must be one stop in the merged tree",
            1,
            merged
        )
    }

    // =================================================================================================
    // QR-5 — no bare English verdict literal inside a Hinglish screen
    // =================================================================================================

    /**
     * A bare verdict literal is the *trailing* English token: `"<masked id> — mismatch"`, or a node
     * that is nothing but `match`/`mismatch`. It deliberately does not ban the word inside reviewed
     * copy such as "Lagatar valid mismatch" (a Hinglish sentence from the copy layer, preceded only
     * by a space), which is why the separator class below is punctuation, not whitespace.
     */
    private val bareVerdictLiteral = Regex(
        pattern = "^(match|mismatch)$|[—–:·,;|/\\-]\\s*(match|mismatch)$",
        option = RegexOption.IGNORE_CASE
    )

    private fun assertNoBareVerdictLiteral(row: String) {
        val offenders = allAnnouncements().filter { bareVerdictLiteral.containsMatchIn(it.trim()) }
        assertTrue(
            "$row: a Hinglish screen must not announce a bare English 'match'/'mismatch' literal; " +
                "offenders were: $offenders",
            offenders.isEmpty()
        )
    }

    /**
     * QR-5, audit §2.4: `val verdict = if (observed.matched) "match" else "mismatch"` is announced
     * inside the counter panel, in Hinglish and Hindi modes alike.
     *
     * Target: a `ToneCopy` pair from the copy layer. This guards the mismatch direction, which is the
     * one that must also avoid reading like "tampered".
     *
     * Pre-fix expectation: FAIL — the observed-id line ends in "— mismatch".
     */
    @Test
    fun hinglishScreenAnnouncesNoBareVerdictLiteralForADifferingId() {
        renderScreen(
            watchingState().copy(
                consecutiveMismatches = 1,
                lastObserved = ObservedQr(
                    handle = SimulatedQrFixtures.STICKER_PAYEE,
                    name = SimulatedQrFixtures.MERCHANT_DISPLAY_NAME,
                    matched = false,
                    atMs = 1_000L
                )
            )
        )
        assertNoBareVerdictLiteral("QR-5")
    }

    /**
     * QR-5, second direction: a *matching* decode must not announce the bare literal either, and the
     * registered-id line must still be reachable (the fix must translate the word, not drop the line).
     *
     * Pre-fix expectation: FAIL — the observed-id line ends in "— match".
     */
    @Test
    fun hinglishScreenAnnouncesNoBareVerdictLiteralForAMatchingId() {
        renderScreen(
            watchingState().copy(
                lastObserved = ObservedQr(
                    handle = SimulatedQrFixtures.MERCHANT_PAYEE,
                    name = SimulatedQrFixtures.MERCHANT_DISPLAY_NAME,
                    matched = true,
                    atMs = 1_000L
                )
            )
        )
        assertNoBareVerdictLiteral("QR-5")
    }

    // =================================================================================================
    // Occlusion / no-decode is never tamper
    // =================================================================================================

    /**
     * BEHAVIOR_SPEC §"QR and payment semantics" and UI_SPEC "Camera denied/no decode — never call
     * no-decode 'tamper'"; audit §6.4 stop 21.
     *
     * The occlusion state must not be announced as a tamper verdict. The negation copy itself
     * legitimately contains the word ("Yeh tamper ka saboot nahi hai", "not proof of tampering"), so
     * the assertion strips the reviewed negation sentences and then rejects any remaining claim.
     *
     * Pre-fix expectation: PASS (this row is a regression guard, not a known defect).
     */
    @Test
    fun occludedStateNeverAnnouncesTamper() {
        renderScreen(
            watchingState().copy(
                occlusion = Occlusion(
                    startedAtMs = 0L,
                    elapsedMs = QrPolicy.DEFAULT_OCCLUSION_BUDGET_MS,
                    timedOut = true
                )
            )
        )

        val occlusionCopy = QrSignalCopy.of(QrSignal.UNREADABLE_TIMEOUT)
        assertTrue(
            "fixture: the occlusion state must actually be on screen",
            countMentioning(occlusionCopy.label.hinglish) > 0
        )

        // The tamper verdict must not appear at all in this state.
        val mismatchCopy = QrSignalCopy.of(QrSignal.MISMATCH)
        assertEquals(
            "an occluded QR must never render the tamper banner label",
            0,
            countMentioning(mismatchCopy.label.hinglish)
        )
        assertEquals(
            "an occluded QR must never render the tamper content description",
            0,
            countMentioning(mismatchCopy.contentDescription.hinglish)
        )

        // And no node may claim tampering, once the reviewed negations are set aside.
        val negations = listOf(
            QrStrings.occlusionNotTamper.hinglish,
            QrStrings.occlusionNotTamper.english,
            occlusionCopy.detail.hinglish,
            occlusionCopy.detail.english,
            occlusionCopy.contentDescription.hinglish,
            occlusionCopy.contentDescription.english
        )
        val tamperClaim = Regex("\\btamper(ed|ing)?\\b", RegexOption.IGNORE_CASE)
        val offenders = allAnnouncements()
            .map { spoken -> negations.fold(spoken) { acc, sentence -> acc.replace(sentence, " ") } }
            .filter { tamperClaim.containsMatchIn(it) }
        assertTrue(
            "a QR that cannot be read must never be announced as tamper; offenders were: $offenders",
            offenders.isEmpty()
        )
    }
}
