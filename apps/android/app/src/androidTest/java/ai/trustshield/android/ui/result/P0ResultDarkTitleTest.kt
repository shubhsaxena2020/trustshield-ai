package ai.trustshield.android.ui.result

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.test.ext.junit.runners.AndroidJUnit4
import ai.trustshield.android.ui.theme.Contrast
import ai.trustshield.android.ui.theme.LocalTsDarkTheme
import ai.trustshield.android.ui.theme.TsPalette
import ai.trustshield.android.ui.theme.TrustShieldTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.util.Locale
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow

/**
 * Instrumented Compose proof for phone issue #143, Result half: **in dark theme the Result title is
 * readable**, i.e. its ink clears the WCAG 2.1 SC 1.4.3 normal-text minimum of 4.5:1 against the
 * surface actually painted behind it.
 *
 * ## The reported defect and the code path behind it
 * The owner filed #143 after a real-phone run: "Home/Result titles are black on a dark background"
 * (`docs/android/ORCHESTRATOR-LOG.md:402`). Source triage named the cause: "the Home and Result
 * title `Text` call sites have no explicit color argument"
 * (`docs/android/ORCHESTRATOR-LOG.md:396`). In `ResultScreen` the panel title is
 * `Text(... style = MaterialTheme.typography.headlineSmall ...)` with **no `color` argument**
 * (`ResultScreen.kt:138-146`), inside a plain `Column` (`ResultScreen.kt:82-88`) that provides no
 * content colour of its own. The screen's host paints the dark surface with
 * `.background(MaterialTheme.colorScheme.background)` (`AppNav.kt:126-133`) and the app root is
 * `TrustShieldTheme(darkTheme = dark)` with no surrounding `Surface` (`MainActivity.kt:127`), so the
 * title inherits Material 3's default `LocalContentColor` (`Color.Black`). Black on
 * `TsPalette.BackgroundDark` (`Color.kt:124`) is roughly 1.1:1 — invisible.
 *
 * ## How the test measures it (no production change, no invented tokens)
 * The composition below mirrors the shipped host exactly — `TrustShieldTheme(darkTheme = true)`
 * wrapping a full-size `Box` painted with `MaterialTheme.colorScheme.background`, which is what
 * `AppNavHost` does — and renders the **real** screen with the **real** fixture state
 * (`ResultFixtures.digitalArrest`, built through `ResultPresenter`; `ResultFixtures.kt:204`).
 *
 * Contrast is then read from the pixels Compose actually rasterised for the title node, not from a
 * constant: the floor of the capture is the background surface, the ink is the pixel that deviates
 * from it most, and the ratio comes from [Wcag]. That makes the assertion independent of *how* the
 * fix is written (an explicit `color = MaterialTheme.colorScheme.onSurface` on the title, or a
 * content-colour-providing host `Surface` both satisfy it, and neither is hard-coded here).
 *
 * ## What this test cannot prove (reported as a gap)
 *  - which `TextStyle`/`color` argument the title composable *declares*: neither is exposed through
 *    semantics, so the test asserts the same-node identity through the top bar's content
 *    description (`ResultScreen.kt:145`) plus the rendered pixels;
 *  - the Home title, which #143 also reports — different file, different owner;
 *  - the API 28 splash status-icon half of #143;
 *  - that the fix looks right on the owner's physical phone. Pixel capture here is the emulator's
 *    rendering; the head owns serial `63b0de52` and the phone verdict.
 */
@RunWith(AndroidJUnit4::class)
class P0ResultDarkTitleTest {

    @get:Rule
    val compose = createComposeRule()

    /** Values read out of the live composition, so the assertions use the real theme, not a copy. */
    private class ThemeProbe {
        var dark: Boolean? = null
        var background: Color? = null
        var surface: Color? = null
        var onSurface: Color? = null
    }

    /** The state under test: the hand-written digital-arrest fixture, built by the real presenter. */
    private val state: ResultUiState get() = ResultFixtures.digitalArrest

    /**
     * Renders [ResultScreen] the way the app does in dark theme and records the live theme colours.
     *
     * The `Box` + `.background(colorScheme.background)` is a deliberate copy of `AppNav.kt:129`: the
     * background the title is judged against is the one the host really paints, and a `Box`
     * background (unlike a `Surface`) does not supply a content colour — which is exactly the
     * condition that produced #143.
     */
    private fun renderResultInDarkTheme(probe: ThemeProbe = ThemeProbe()) {
        compose.setContent {
            TrustShieldTheme(darkTheme = true) {
                val dark = LocalTsDarkTheme.current
                val scheme = MaterialTheme.colorScheme
                SideEffect {
                    probe.dark = dark
                    probe.background = scheme.background
                    probe.surface = scheme.surface
                    probe.onSurface = scheme.onSurface
                }
                Box(modifier = Modifier.fillMaxSize().background(scheme.background)) {
                    ResultScreen(state = state, language = UiLanguage.Default)
                }
            }
        }
        compose.waitForIdle()
    }

    /** The single node whose text is the panel title; fails loudly if the screen drew none or many. */
    private fun titleNode() = compose
        .onNodeWithText(ResultCopy.TITLE_HINGLISH, useUnmergedTree = true)

    // ------------------------------------------------------------------ 1. the title is on screen --

    /**
     * The title exists once, is displayed, and is the *Result top bar* title — not an incidental
     * "Result" string somewhere else. The top bar is the only place that copies the whole-panel
     * announcement into the title's own content description (`ResultScreen.kt:143-146`), so matching
     * that description pins the node to the real composable.
     */
    @Test
    fun darkThemeShowsTheResultTitleOnceAndItIsTheTopBarTitle() {
        renderResultInDarkTheme()

        val title = titleNode()
        title.assertIsDisplayed()

        val nodes = compose
            .onAllNodesWithText(ResultCopy.TITLE_HINGLISH, useUnmergedTree = true)
            .fetchSemanticsNodes()
        assertEquals("expected exactly one Result title node, found ${nodes.size}", 1, nodes.size)

        val description = title.fetchSemanticsNode()
            .config
            .getOrNull(SemanticsProperties.ContentDescription)
            ?.singleOrNull()
        assertNotNull("the Result top bar title must carry its panel announcement", description)
        assertEquals(
            "the title node must carry the panel announcement built by ResultUiState.screenDescription",
            state.screenDescription(UiLanguage.Default),
            description
        )
    }

    // ------------------------------------------- 2. rendered ink clears 4.5:1 on the dark surface --

    /**
     * The issue-143 acceptance check: the pixels the title is drawn with reach **>= 4.5:1** against
     * the pixels behind them.
     *
     * The capture covers the title node's own bounds, so the most frequent colour in it is the
     * surface the host painted (the glyph coverage of six characters is a small minority of the
     * area) and the most-deviating colour is the ink. Antialiasing can only *lower* a sample's
     * contrast, so taking the maximum is the most generous reading of the render — a fix that only
     * clears 4.5:1 in the glyph cores still passes, and a black-on-dark title cannot.
     */
    @Test
    fun darkThemeTitleInkClearsWcagNormalTextContrast() {
        renderResultInDarkTheme()

        val image = titleNode().captureToImage()
        val sample = sampleInk(image)

        // Guard against a capture that missed the text box (zero-size or clipped node): without a
        // dominant background colour the contrast figure below would be meaningless.
        assertTrue(
            "capture of the title node was ${sample.width}x${sample.height}px and is not dominated " +
                "by a background colour (${percent(sample.backgroundShare)} of pixels); the node was " +
                "probably not laid out",
            sample.width > 0 && sample.height > 0 && sample.backgroundShare >= 0.30
        )
        assertTrue(
            "the surface behind the title is not dark (relative luminance " +
                "${round(sample.backgroundLuminance)} for ${hex(sample.background)}); this test " +
                "only proves the dark-theme rendering",
            sample.backgroundLuminance <= 0.2
        )

        assertTrue(
            "issue #143: the Result title ink ${hex(sample.ink)} on the dark background " +
                "${hex(sample.background)} is only ${round(sample.ratio)}:1, below the WCAG " +
                "normal-text minimum of ${Wcag.NORMAL_TEXT_MIN}:1. The title Text at " +
                "ResultScreen.kt:138-146 passes no color argument, so it inherits " +
                "LocalContentColor (Material 3 default black) over the host background painted at " +
                "AppNav.kt:129.",
            sample.ratio >= Wcag.NORMAL_TEXT_MIN
        )
    }

    // ---------------------------------------- 3. the dark tokens behind that pixel pair are sane ----

    /**
     * Pins the two things the fix must land on: the composition really is the dark scheme
     * (`LocalTsDarkTheme`, `Theme.kt:91`/`:117`; `TsPalette.SurfaceDark`/`BackgroundDark`,
     * `Color.kt:123-124`), and the theme's own `onSurface`-on-`background` pair is a safe ink for
     * text, so a title that adopts `MaterialTheme.colorScheme.onSurface` cannot regress.
     *
     * Also cross-checks [Wcag] against the production [`Contrast`] object (`Color.kt:228-262`): the
     * helper in this file must be the same WCAG 2.1 maths, not a second opinion. If the two ever
     * disagree the numbers in test 2 are not trustworthy.
     */
    @Test
    fun darkThemeTokensAndContrastHelperMatchTheProductionSpec() {
        val probe = ThemeProbe()
        renderResultInDarkTheme(probe)

        assertEquals("the composition must report dark theme", true, probe.dark)
        assertEquals("dark surface token", TsPalette.SurfaceDark, probe.surface)
        assertEquals("dark background token", TsPalette.BackgroundDark, probe.background)
        assertEquals("dark onSurface token", TsPalette.OnSurfaceDark, probe.onSurface)

        val background = requireNotNull(probe.background)
        val onSurface = requireNotNull(probe.onSurface)

        val ratio = Wcag.ratio(onSurface, background)
        assertTrue(
            "the dark onSurface/background pair must clear ${Wcag.NORMAL_TEXT_MIN}:1, was " +
                "${round(ratio)}:1",
            ratio >= Wcag.NORMAL_TEXT_MIN
        )

        // Same pair through the shipped helper: agreement proves this file's maths is WCAG 2.1.
        assertEquals(
            "the in-test contrast helper must agree with ai.trustshield.android.ui.theme.Contrast",
            Contrast.ratio(onSurface, background),
            ratio,
            1e-9
        )
        assertEquals(Contrast.NORMAL_TEXT_MIN, Wcag.NORMAL_TEXT_MIN, 0.0)

        // The dark background is darker than the dark surface, so a title judged against the wrong
        // one is never accidentally lenient: both are far below the ink.
        assertTrue(
            "dark background must be no lighter than the dark surface",
            Wcag.relativeLuminance(background.toArgb()) <= Wcag.relativeLuminance(probe.surface!!.toArgb())
        )
    }

    // ------------------------------------------------------------------ helpers: pixel sampling ----

    /** What one capture of the title node says about ink, plate and the ratio between them. */
    private class InkSample(
        val ink: Int,
        val background: Int,
        val ratio: Double,
        val backgroundLuminance: Double,
        val backgroundShare: Double,
        val width: Int,
        val height: Int
    )

    /**
     * Reads [image] the way a sighted user's eye would: the modal colour is the plate the text sits
     * on, the pixel furthest from it is the ink, and the ratio comes from [Wcag].
     */
    private fun sampleInk(image: ImageBitmap): InkSample {
        val pixels = image.toPixelMap()
        val counts = HashMap<Int, Int>(pixels.width * pixels.height / 4)
        for (y in 0 until pixels.height) {
            for (x in 0 until pixels.width) {
                val argb = pixels[x, y].toArgb()
                counts[argb] = (counts[argb] ?: 0) + 1
            }
        }

        val total = pixels.width * pixels.height
        if (total == 0) {
            return InkSample(0, 0, 0.0, 0.0, 0.0, pixels.width, pixels.height)
        }

        val background = counts.maxByOrNull { it.value }?.key ?: 0
        val backgroundShare = (counts[background] ?: 0).toDouble() / total

        var ink = background
        var best = 1.0
        for (argb in counts.keys) {
            val ratio = Wcag.ratioArgb(argb, background)
            if (ratio > best) {
                best = ratio
                ink = argb
            }
        }

        return InkSample(
            ink = ink,
            background = background,
            ratio = best,
            backgroundLuminance = Wcag.relativeLuminance(background),
            backgroundShare = backgroundShare,
            width = pixels.width,
            height = pixels.height
        )
    }

    private fun hex(argb: Int): String = String.format(Locale.US, "#%08X", argb)

    private fun round(value: Double): String = String.format(Locale.US, "%.2f", value)

    private fun percent(value: Double): String = String.format(Locale.US, "%.1f%%", value * 100.0)

    /**
     * WCAG 2.1 relative luminance and contrast ratio, implemented here so the whole check is
     * self-contained and readable in one file (test 3 proves it matches the production
     * `ai.trustshield.android.ui.theme.Contrast`, `Color.kt:228-262`).
     *
     * Alpha is ignored: every surface and ink in the app's palette is opaque (`Color.kt:105-153`).
     */
    private object Wcag {

        /** WCAG 2.1 SC 1.4.3, normal text. */
        const val NORMAL_TEXT_MIN: Double = 4.5

        fun ratio(foreground: Color, background: Color): Double =
            ratioArgb(foreground.toArgb(), background.toArgb())

        fun ratioArgb(foreground: Int, background: Int): Double {
            val a = relativeLuminance(foreground)
            val b = relativeLuminance(background)
            return (max(a, b) + 0.05) / (min(a, b) + 0.05)
        }

        /** WCAG 2.1 relative luminance of a packed 0xAARRGGBB colour, in 0.0..1.0. */
        fun relativeLuminance(argb: Int): Double {
            val r = linearChannel(argb shr 16 and 0xFF)
            val g = linearChannel(argb shr 8 and 0xFF)
            val b = linearChannel(argb and 0xFF)
            return 0.2126 * r + 0.7152 * g + 0.0722 * b
        }

        /** sRGB 8-bit channel to linear light, per WCAG 2.1. */
        fun linearChannel(channel8: Int): Double {
            val c = channel8 / 255.0
            return if (c <= 0.03928) c / 12.92 else ((c + 0.055) / 1.055).pow(2.4)
        }
    }
}
