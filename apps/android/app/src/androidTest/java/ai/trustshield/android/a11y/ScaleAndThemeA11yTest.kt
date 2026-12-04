package ai.trustshield.android.a11y

import android.content.res.Configuration
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import ai.trustshield.android.data.preferences.AppLanguage
import ai.trustshield.android.data.preferences.UserPreferences
import ai.trustshield.android.ui.call.AlertSeverity
import ai.trustshield.android.ui.call.CallAlert
import ai.trustshield.android.ui.call.CallShieldCopy
import ai.trustshield.android.ui.call.CallShieldScreen
import ai.trustshield.android.ui.call.CallStage
import ai.trustshield.android.ui.call.CallUiState
import ai.trustshield.android.ui.call.ConfidenceLevel
import ai.trustshield.android.ui.call.ConsentState
import ai.trustshield.android.ui.call.MicPermission
import ai.trustshield.android.ui.call.RecognizerStatus
import ai.trustshield.android.ui.call.SessionPhase
import ai.trustshield.android.ui.home.ScanInputState
import ai.trustshield.android.ui.home.ScanScreen
import ai.trustshield.android.ui.result.ActionPriority
import ai.trustshield.android.ui.result.ResultCopy
import ai.trustshield.android.ui.result.ResultFixtures
import ai.trustshield.android.ui.result.ResultScreen
import ai.trustshield.android.ui.result.UiLanguage
import ai.trustshield.android.ui.settings.SettingsCopy
import ai.trustshield.android.ui.settings.SettingsScreen
import ai.trustshield.android.ui.settings.SettingsState
import ai.trustshield.android.ui.theme.RiskTone
import ai.trustshield.android.ui.theme.TrustShieldTheme
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Layout-survival matrix for the 320 dp / 200 % cell nobody has captured
 * (`docs/android/A11Y_AUDIT.md` section 4.5: forty cells, zero captured; section 7 item 2 says no
 * screenshot exists, and item 3 says nothing has been compiled or run).
 *
 * ## What this file does
 *
 * It renders the **pure** screen composables of Home/Scan, Result, Settings and Call Shield (both
 * the consent gate and a released CRITICAL alert) inside a `Box` pinned to 320 dp of width, at font
 * scales 1.0, 1.3, 1.5 and 2.0, in the light and the dark theme wrapper. That is 8 portrait cells
 * per screen, plus one landscape cell per screen (see [buildCells] for how landscape is faked). For
 * every cell it asserts three things:
 *
 * 1. **The primary action stays reachable.** The node carrying the action's own label is scrolled
 *    into view with `performScrollTo()` where the screen is scrollable and is then asserted
 *    `assertIsDisplayed()`; on the one screen whose primary control deliberately sits outside the
 *    scroll region (Call Shield's Stop, by design: "the fastest way out of a live call must never be
 *    behind a scroll area") no scroll is performed and the control has to be on screen as drawn. It
 *    must additionally lie fully inside the root bounds, so a control that is merely *partly*
 *    visible cannot pass.
 * 2. **Nothing collapses.** No semantic text node may report a zero-width or negative-width
 *    `boundsInRoot`, and no non-blank text may be laid out at no width at all.
 * 3. **An essential label is complete.** One or two labels per screen are asserted to exist as a
 *    node whose full text equals the shared string the production copy object returns, so a
 *    `maxLines` cap or a shortened copy string fails the cell instead of passing quietly.
 *
 * ## What these tests do NOT prove (read before promoting an audit row to PASS)
 *
 * - **Semantics is not pixels.** Compose keeps the full string in the semantics tree even when the
 *   renderer ellipsises it, so assertion 3 proves the copy is complete and laid out, not that every
 *   glyph is visible. Visual clipping, overlap and stray `...` still require the screenshots of
 *   section 4.5; this file can only shrink that job, never finish it.
 * - **No permission, camera, microphone, service, network or wearable is touched.** Every screen is
 *   rendered from constructor arguments or the repo's own fixtures, so this file proves a *layout*
 *   fact and nothing about hardware states.
 * - **TalkBack is not exercised.** The spoken order of section 6 needs a listener on the emulator.
 * - **Not captured:** the tablet centred column (wider than 600 dp), rotation as a real
 *   configuration change (an activity recreate is #122's job), RTL, and font scales beyond 2.0.
 * - **QR Guard is out of scope here.** Its content composable is renderable without a camera
 *   (`QrGuardHostTest` already does it with `showPreview = false`), but it needs `QrGuardSession` /
 *   `QrPermissionUi` wiring rather than a plain screen state, and a sibling file in this same package
 *   (`QrGuardA11yTest.kt`, another lane's) targets it. The QR Guard rows of the 4.5 matrix (setup and
 *   mismatch, at 1.3/1.5/2.0 and in landscape) are therefore not this file's claim either way, and
 *   they remain uncaptured as screenshots.
 *
 * ## Reporting shape
 *
 * One test per screen, not one per cell: a screen runs all nine cells in one composition and
 * collects every failing cell into a single assertion message, so one emulator run reports the whole
 * row instead of stopping at the first bad cell.
 */
@RunWith(AndroidJUnit4::class)
class ScaleAndThemeA11yTest {

    @get:Rule
    val compose = createComposeRule()

    // ---------------------------------------------------------------- the four matrix rows

    @Test
    fun homeScanSurvives320dpAtEveryFontScaleAndTheme() {
        runMatrix(
            Screen(
                name = "Home / Scan",
                primaryAction = SCAN_CHECK_ACTION,
                primaryIsScrollable = true,
                essentialLabels = listOf(SCAN_TITLE, SCAN_SUBTITLE),
                content = {
                    ScanScreen(
                        state = ScanInputState(text = SCAN_SAMPLE),
                        onEvent = {},
                        onCheck = {},
                        onPickImage = {},
                        onOpenSettings = {}
                    )
                }
            )
        )
    }

    @Test
    fun resultSurvives320dpAtEveryFontScaleAndTheme() {
        // The hand-written fixture is rendered through the real presenter, so this is the shipped
        // panel and not a preview-only stub. The primary action's label is read back out of the
        // state instead of being typed here, so a copy change cannot silently weaken the test.
        val state = ResultFixtures.digitalArrest
        val primary = state.actions
            .firstOrNull { it.priority == ActionPriority.PRIMARY }
            ?: error("ResultFixtures.digitalArrest has no PRIMARY action to pin")

        runMatrix(
            Screen(
                name = "Result (scam = HIGH)",
                primaryAction = primary.label.hinglish,
                primaryIsScrollable = true,
                essentialLabels = listOf(
                    ResultCopy.EVIDENCE_SECTION.hinglish,
                    ResultCopy.ACTIONS_SECTION.hinglish
                ),
                content = {
                    ResultScreen(
                        state = state,
                        language = UiLanguage.HINGLISH,
                        onBack = {}
                    )
                }
            )
        )
    }

    @Test
    fun settingsSurvives320dpAtEveryFontScaleAndTheme() {
        // Pinned to HINGLISH rather than the SYSTEM default, because `SettingsState.text` resolves
        // SYSTEM through the device locale: an en-US emulator would render English and the expected
        // Hinglish strings below would never match (and the failure would look like a layout bug).
        val state = SettingsState(
            preferences = UserPreferences.defaults().copy(language = AppLanguage.HINGLISH)
        )

        runMatrix(
            Screen(
                name = "Settings",
                primaryAction = SettingsCopy.resetAction.hinglish,
                primaryIsScrollable = true,
                essentialLabels = listOf(
                    SettingsCopy.screenTitle.hinglish,
                    // The longest unbroken paragraph on the screen and the one that carries the
                    // product rule, so it is the honest truncation probe.
                    SettingsCopy.sensitivitySafetyNote.hinglish
                ),
                content = { SettingsScreen(state = state, onEvent = {}) }
            )
        )
    }

    @Test
    fun callShieldConsentGateSurvives320dpAtEveryFontScaleAndTheme() {
        runMatrix(
            Screen(
                name = "Call Shield (consent gate)",
                primaryAction = CallShieldCopy.stop.hinglish,
                // Stop is rendered above the scroll region on purpose, so it is asserted where it
                // is drawn: scrolling it into view would hide a genuinely unreachable control.
                primaryIsScrollable = false,
                essentialLabels = listOf(CallShieldCopy.title.hinglish),
                content = { CallShieldScreen(state = CallUiState(), onEvent = {}) }
            )
        )
    }

    @Test
    fun callShieldCriticalAlertSurvives320dpAtEveryFontScaleAndTheme() {
        // A released CRITICAL alert, built from the shipped state type: this is the cell where the
        // pinned warning banner (capped at 240 dp, internally scrollable) competes with Stop and the
        // stage chips for a 320 dp tall landscape window.
        val state = CallUiState(
            consent = ConsentState.GIVEN,
            phase = SessionPhase.LISTENING,
            permission = MicPermission.GRANTED,
            recognizer = RecognizerStatus.AVAILABLE,
            elapsedSeconds = 75,
            tone = RiskTone.RED,
            confidence = ConfidenceLevel.MEDIUM,
            moneyOrCredentialAsk = true,
            alert = CallAlert(
                severity = AlertSeverity.CRITICAL,
                tone = RiskTone.RED,
                stages = listOf(CallStage.AUTHORITY, CallStage.THREAT_REWARD, CallStage.ASK),
                moneyOrCredentialAsk = true
            )
        )

        runMatrix(
            Screen(
                name = "Call Shield (CRITICAL)",
                primaryAction = CallShieldCopy.stop.hinglish,
                primaryIsScrollable = false,
                essentialLabels = listOf(
                    CallShieldCopy.title.hinglish,
                    // The pinned banner's own sentence. The banner caps its height and scrolls
                    // internally by design, so this asserts the copy is complete and laid out, not
                    // that all of it is visible at once.
                    CallShieldCopy.warning(AlertSeverity.CRITICAL).hinglish
                ),
                content = { CallShieldScreen(state = state, onEvent = {}) }
            )
        )
    }

    // ---------------------------------------------------------------- the matrix itself

    /** One cell of the matrix: how wide, how tall, how large the text, which theme. */
    private data class Cell(
        val id: String,
        val fontScale: Float,
        val dark: Boolean,
        val widthDp: Dp,
        val heightDp: Dp?,
        val landscape: Boolean = false
    ) {
        /** The 320 dp (or 640 dp) viewport the screen is squeezed into. */
        val box: Modifier =
            if (heightDp == null) {
                Modifier.width(widthDp).fillMaxHeight()
            } else {
                Modifier.width(widthDp).height(heightDp)
            }
    }

    /** What a screen needs to be checked by the matrix. */
    private class Screen(
        val name: String,
        /** Exact text of the control the user must be able to reach. */
        val primaryAction: String,
        /** True when the control lives inside the screen's scroll region. */
        val primaryIsScrollable: Boolean,
        /** Exact texts that must exist in full, with a real width. */
        val essentialLabels: List<String>,
        val content: @Composable () -> Unit
    )

    /**
     * Nine cells: eight portrait (four font scales times light/dark) at 320 dp, plus one landscape
     * cell at the harshest scale (2.0) because that is the cell the audit calls out and the one a
     * portrait-only pass would miss.
     *
     * **Landscape is faked, and here is why.** The instrumented host window cannot be resized from
     * inside a test, and no sibling test rotates an activity for layout purposes (#122 owns
     * recreation). So the cell does two things and says both plainly: it provides
     * [LocalConfiguration] with `orientation = ORIENTATION_LANDSCAPE`, so any screen that reads the
     * orientation sees landscape, and it constrains the content `Box` to 640 dp x 320 dp, which is
     * the geometry the layout assertions actually run against. On a window narrower than 640 dp at
     * the test density the framework caps the box to the window, which can only make the viewport
     * narrower, so a pass here is still a pass at the full 640 dp.
     */
    private fun buildCells(): List<Cell> {
        val cells = mutableListOf<Cell>()
        for (dark in listOf(false, true)) {
            for (fontScale in FONT_SCALES) {
                cells += Cell(
                    id = "${if (dark) "dark" else "light"}/${fontScale}x/320dp/portrait",
                    fontScale = fontScale,
                    dark = dark,
                    widthDp = 320.dp,
                    heightDp = null
                )
            }
        }
        cells += Cell(
            id = "light/${LANDSCAPE_FONT_SCALE}x/640x320dp/landscape",
            fontScale = LANDSCAPE_FONT_SCALE,
            dark = false,
            widthDp = 640.dp,
            heightDp = 320.dp,
            landscape = true
        )
        return cells
    }

    /**
     * Renders [screen] once, then walks every cell by swapping the state the composition reads. The
     * matrix is driven this way rather than by calling `setContent` once per cell (one composition
     * per test, disposed cell by cell) or by a JUnit `Parameterized` runner, which would replace
     * `AndroidJUnit4`'s instrumentation setup with a plain runner.
     *
     * Every cell is wrapped in `key(cell.id)` so the whole subtree (and its remembered scroll
     * offsets) is discarded between cells; a retained `rememberScrollState` from the previous cell
     * could otherwise hide the very content a later cell is meant to judge.
     */
    private fun runMatrix(screen: Screen) {
        val cells = buildCells()
        val current = mutableStateOf(0)

        compose.setContent {
            val cell = cells[current.value]
            key(cell.id) {
                CellContent(cell = cell, content = screen.content)
            }
        }

        val failures = mutableListOf<String>()
        cells.forEachIndexed { index, cell ->
            compose.runOnUiThread { current.value = index }
            compose.waitForIdle()
            try {
                assertCell(screen, cell)
            } catch (failure: Throwable) {
                // A composition exception and a failed assertion are both a failed cell; neither
                // may stop the remaining cells from being reported.
                val message = failure.message ?: failure.toString()
                failures += "${cell.id}: ${message.lineSequence().first()}"
                if (failure !is AssertionError) {
                    failures += "    (thrown as ${failure.javaClass.simpleName}; layout or composition, not an assertion)"
                }
            }
        }

        assertTrue(
            "${screen.name}: ${failures.size} failure(s) across ${cells.size} cells " +
                "at 320 dp / 1.3x-2.0x / light and dark / landscape\n" +
                failures.joinToString("\n"),
            failures.isEmpty()
        )
    }

    /** The theme, the density/font scale and the viewport a single cell is judged in. */
    @Composable
    private fun CellContent(cell: Cell, content: @Composable () -> Unit) {
        val configuration = LocalConfiguration.current
        val provided = remember(configuration, cell.landscape) {
            if (cell.landscape) {
                Configuration(configuration).apply {
                    orientation = Configuration.ORIENTATION_LANDSCAPE
                }
            } else {
                configuration
            }
        }

        CompositionLocalProvider(
            LocalDensity provides Density(density = TEST_DENSITY, fontScale = cell.fontScale),
            LocalConfiguration provides provided
        ) {
            TrustShieldTheme(darkTheme = cell.dark) {
                Surface(
                    modifier = Modifier.fillMaxHeight(),
                    color = MaterialTheme.colorScheme.background
                ) {
                    Box(modifier = cell.box) { content() }
                }
            }
        }
    }

    // ---------------------------------------------------------------- the three assertions

    private fun assertCell(screen: Screen, cell: Cell) {
        // 1. No text node may be laid out at no width. This runs on the whole unmerged tree, so it
        //    also covers labels, section headings and the small print nobody remembers to check.
        assertNoCollapsedText(cell)

        // 2. Every essential label must exist in full (no shortened copy, no maxLines truncation of
        //    the semantics string) and must be laid out with real width.
        screen.essentialLabels.forEach { label ->
            val node = nodeWithExactText(cell, label, what = "essential label of ${screen.name}")
            val bounds = node.fetchSemanticsNode().boundsInRoot
            assertTrue(
                "${cell.id}: ${screen.name} essential label '$label' was laid out at " +
                    "${bounds.width} px wide",
                bounds.width > 0f
            )
        }

        // 3. The primary action must be reachable and fully on screen.
        val action = nodeWithExactText(
            cell = cell,
            text = screen.primaryAction,
            what = "primary action of ${screen.name}"
        )
        if (screen.primaryIsScrollable) {
            action.performScrollTo()
        }
        action.assertIsDisplayed()
        assertInsideRoot(cell, "${screen.name} primary action '${screen.primaryAction}'", action)
    }

    /**
     * Every semantic text node must occupy a positive width. Offscreen nodes inside a
     * `verticalScroll` column are still laid out, so a zero width here means a collapsed or
     * zero-constraint layout, not something that merely scrolled away.
     */
    private fun assertNoCollapsedText(cell: Cell) {
        val nodes = compose
            .onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.Text), useUnmergedTree = true)
            .fetchSemanticsNodes()

        val collapsed = nodes.filter { node ->
            textOf(node).isNotBlank() && node.boundsInRoot.width <= 0f
        }

        assertTrue(
            "${cell.id}: ${collapsed.size} text node(s) with zero or negative width, e.g. " +
                collapsed.take(3).joinToString(" | ") {
                    "'${textOf(it).take(40)}' (${it.boundsInRoot.width} px)"
                },
            collapsed.isEmpty()
        )
    }

    /**
     * The single node whose full text is exactly [text]. Exact rather than `substring = true` on
     * purpose: a substring match would still pass when the screen renders a shortened or padded
     * variant of the same sentence, which is the failure mode this test exists to catch.
     */
    private fun nodeWithExactText(cell: Cell, text: String, what: String): SemanticsNodeInteraction {
        val matches = compose.onAllNodes(hasText(text), useUnmergedTree = true)
        val found = matches.fetchSemanticsNodes()
        if (found.isEmpty()) {
            val nearMisses = compose
                .onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.Text), useUnmergedTree = true)
                .fetchSemanticsNodes()
                .map { textOf(it) }
                .filter { it.take(24).equals(text.take(24), ignoreCase = true) }
                .take(2)
            throw AssertionError(
                "${cell.id}: no node carries the full $what text '$text'" +
                    if (nearMisses.isEmpty()) "" else
                        "; a near-miss was rendered as $nearMisses (looks like truncation or stale copy)"
            )
        }
        return matches[0]
    }

    /**
     * The node must sit entirely inside the **cell's own viewport**, not merely inside the window.
     * `assertIsDisplayed()` accepts a node that is only partially visible, and comparing against the
     * window alone would miss a control that overflows the 320 dp box while staying inside a 1080 px
     * screen. The viewport is the cell's dp size at [TEST_DENSITY], capped by the window when the
     * host is narrower than the box (only possible in the landscape cell).
     */
    private fun assertInsideRoot(cell: Cell, what: String, node: SemanticsNodeInteraction) {
        val bounds = node.fetchSemanticsNode().boundsInRoot
        val root = compose.onRoot().fetchSemanticsNode().boundsInRoot
        val tolerance = 1f

        val viewportWidth = minOf(cell.widthDp.value * TEST_DENSITY, root.width)
        val viewportHeight = cell.heightDp
            ?.let { minOf(it.value * TEST_DENSITY, root.height) }
            ?: root.height

        val outside = bounds.left < -tolerance ||
            bounds.top < -tolerance ||
            bounds.right > viewportWidth + tolerance ||
            bounds.bottom > viewportHeight + tolerance

        assertTrue(
            "${cell.id}: $what is clipped by the ${cell.widthDp} dp viewport " +
                "(${viewportWidth} x ${viewportHeight} px): node $bounds",
            !outside
        )
    }

    // ---------------------------------------------------------------- helpers

    private fun textOf(node: SemanticsNode): String =
        node.config.get(SemanticsProperties.Text).joinToString(" ") { it.text }

    private companion object {

        /**
         * 420 dpi over 160 dpi is 2.625 on the reference AVD; 2.0 is used here because it is a
         * rounder, stricter viewport-to-pixel ratio and it matches the density the matrix brief
         * names. At 320 dp that is 640 px of content inside a 1080 px window.
         */
        const val TEST_DENSITY: Float = 2.0f

        val FONT_SCALES: List<Float> = listOf(1.0f, 1.3f, 1.5f, 2.0f)

        /** The audit's hardest landscape cell (section 4.5: `2.0/320/landscape`). */
        const val LANDSCAPE_FONT_SCALE: Float = 2.0f

        /**
         * Home / Scan copy, duplicated as literals because `ScanCopy` is `internal` to the `main`
         * source set (`ui/home/ScanScreen.kt`) and androidTest is not a friend module here. Keep
         * these byte-identical to `ScanCopy.title`, `.subtitle` and `.checkAction`.
         */
        const val SCAN_TITLE: String = "Scan karein"
        const val SCAN_SUBTITLE: String =
            "Koi bhi suspicious message, link ya SMS text yahan paste karein. Verdict device par hi banta hai."
        const val SCAN_CHECK_ACTION: String = "Check karein (offline)"

        /** Synthetic sample text, the same fixture family the journey tests type. No real data. */
        const val SCAN_SAMPLE: String =
            "SBI: Aapka KYC 24 ghante mein band ho jaayega. Link par KYC update karo aur OTP batao."
    }
}
