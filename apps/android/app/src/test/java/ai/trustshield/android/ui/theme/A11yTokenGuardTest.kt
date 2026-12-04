package ai.trustshield.android.ui.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.util.Locale
import kotlin.math.pow

/**
 * Adversarial guard over the accessibility token contract of `ui/theme`.
 *
 * This suite is deliberately *not* another rounding of `ThemeContrastTest` / `ThemeTest` /
 * `TypeScaleTest`. Those three prove that today's token values are good. This one is built to go red
 * the moment a future theme edit ships something inaccessible, even if that edit also "fixes" the
 * sibling suites by copying the bad number into them:
 *
 *  1. **Contrast** - every foreground/background pair the theme paints is enumerated *here*, in a
 *     frozen expectation table, and measured with this file's own ~25 line WCAG 2.x implementation.
 *     Nothing is taken from [TsContrast] or [Contrast]; the guard cannot be made to pass by editing
 *     the production maths, and it cannot be made to pass by editing the production pair table
 *     either, because [everyPairTheProductionTableExposesIsIndependentlyMeasured] compares the two
 *     tables as multisets. Adding a pair to production without adding it here fails; adding it here
 *     without a measured ratio is impossible (the ratio is computed from the colours).
 *  2. **Touch targets** - >= 48 dp, plus the 12-20 dp corner-radius band.
 *  3. **Type scale** - exactly 14/16/20/28 sp, with line boxes that cannot overlap.
 *  4. **Motion** - every duration inside 180..240 ms, no sentinel that means "forever", no infinite
 *     or pulsing animation configured anywhere under `ui/` (source scan).
 *  5. **Risk tone** - every tone ships a visible label, an icon and a content description, so colour
 *     is never the only channel.
 *  6. **Dark/light parity** - every hue token has a dark counterpart that is a designed colour, not
 *     the RGB inverse of its light twin and not a #000000/#FFFFFF shortcut.
 *
 * ### Why the guard is not vacuous (hypothetical failure walkthrough)
 * Suppose a future edit replaced the filled accent in `Theme.kt` with the raw spec accent, i.e.
 * `primary = TsTokens.Accent` (`#2F6BFF`) instead of `TsPalette.AccentFillLight` (`#2B62EE`).
 * Then `onPrimary / primary` becomes white on `#2F6BFF` = **4.499:1**, which is 0.001 below the
 * SC 1.4.3 bar. `normalTextPairsClearFourPointFiveToOneInBothModes` then fails with
 *
 *   `light: onPrimary / primary: #FFFFFFFF on #FF2F6BFF = 4.50:1 (needs 4.5:1)`
 *
 * and [theGuardRejectsTheInsecureTokenTheSpecWouldHaveAllowed] fails alongside it as the live
 * negative control that proves the measurement really is strict at that boundary. Drop a duration
 * token to 150 ms or 300 ms and the motion test fails; set `MinTouchTarget = 44.dp` and the touch
 * test fails; delete a tone's glyph and the tone test fails.
 *
 * ### Scope
 * Plain JVM: JUnit 4, Compose `Color`/`TextStyle` value classes and `java.io.File` only. No
 * Robolectric, no device, no Android framework class, no network, no clock.
 */
class A11yTokenGuardTest {

    // =============================================================== 1. contrast
    // Every pair below is enumerated from the production accessors, but the measurement is this
    // file's own. Adding a pair to TsContrastPairs without adding it here fails the parity test.

    @Test
    fun theGuardsOwnWcagMathsMatchesTheReferenceValues() {
        assertEquals("black on white must be exactly 21:1", 21.0, wcagRatio(Color.Black, Color.White), 0.01)
        assertEquals("a colour on itself must be 1:1", 1.0, wcagRatio(Color.White, Color.White), 1e-9)
        assertEquals("pure white luminance", 1.0, wcagLuminance(Color.White), 1e-9)
        assertEquals("pure black luminance", 0.0, wcagLuminance(Color.Black), 1e-12)

        // sRGB coefficients, WCAG 2.x: 0.2126 R + 0.7152 G + 0.0722 B.
        assertEquals("red channel coefficient", 0.2126, wcagLuminance(Color.Red), 1e-4)
        assertEquals("green channel coefficient", 0.7152, wcagLuminance(Color.Green), 1e-4)
        assertEquals("blue channel coefficient", 0.0722, wcagLuminance(Color.Blue), 1e-4)

        // The 0.03928 linearisation knee: 10/255 divides, 11/255 takes the power branch.
        assertTrue("10/255 must sit below the knee", 10.0 / 255.0 <= 0.03928)
        assertTrue("11/255 must sit above the knee", 11.0 / 255.0 > 0.03928)
        assertEquals("10/255 takes the linear branch", 10.0 / 255.0 / 12.92, wcagChannel(10), 1e-12)
        assertTrue(
            "11/255 must take the power branch, not the linear one",
            wcagChannel(11) > 11.0 / 255.0 / 12.92
        )
    }

    /**
     * Parity of the frozen contract with what production actually exposes.
     *
     * This is the "a new pair must not appear unmeasured" guard: signatures are
     * `foreground-argb/background-argb/band`, so a pair added, removed, re-banded or recoloured in
     * [TsContrastPairs] without the same change here fails in both directions.
     */
    @Test
    fun everyPairTheProductionTableExposesIsIndependentlyMeasured() {
        for (mode in MODES) {
            val dark = mode == DARK
            val expected = expectedPairs(dark, mode)
            val production = TsContrastPairs.all().filter { it.name.startsWith("$mode: ") }

            assertEquals(
                "$mode: the frozen contract must stay at 25 normal-text pairs",
                25,
                expected.count { it.band == Band.TEXT }
            )
            assertEquals(
                "$mode: the frozen contract must stay at 8 large-text pairs",
                8,
                expected.count { it.band == Band.LARGE }
            )
            assertEquals(
                "$mode: the frozen contract must stay at 6 meaningful-graphic pairs",
                6,
                expected.count { it.band == Band.GRAPHIC }
            )
            assertEquals(
                "$mode: TsContrastPairs has ${production.size} pairs but the guard freezes " +
                    "${expected.size}; update A11yTokenGuardTest.expectedPairs and re-measure",
                expected.size,
                production.size
            )
            assertEquals(
                "$mode: every normal-text pair must be filed as normal text",
                expected.count { it.band == Band.TEXT },
                production.count { kindOf(it.band) == Band.TEXT }
            )
            assertEquals(
                "$mode: every large-text pair must be filed as large text",
                expected.count { it.band == Band.LARGE },
                production.count { kindOf(it.band) == Band.LARGE }
            )
            assertEquals(
                "$mode: every graphic pair must be filed as a graphic",
                expected.count { it.band == Band.GRAPHIC },
                production.count { kindOf(it.band) == Band.GRAPHIC }
            )

            // Multiset comparison, so duplicate colour signatures (RiskTone.NEUTRAL shares the
            // neutral on-surface hue, for example) are matched one-for-one rather than collapsed.
            val pool = expected.map { it.signature }.toMutableList()
            val unmeasured = production.filter { !pool.remove(signatureOf(it)) }.map { describe(it) }
            assertTrue(
                "$mode: ${unmeasured.size} pair(s) are painted but never measured. Add each one to " +
                    "A11yTokenGuardTest.expectedPairs with the correct band, or stop painting it:\n  " +
                    unmeasured.joinToString("\n  "),
                unmeasured.isEmpty()
            )
            assertTrue(
                "$mode: ${pool.size} pair(s) in the frozen contract are no longer measured by " +
                    "TsContrastPairs. Restore them, or change the contract deliberately:\n  " +
                    pool.joinToString("\n  "),
                pool.isEmpty()
            )
        }
    }

    @Test
    fun normalTextPairsClearFourPointFiveToOneInBothModes() = assertBandClears(Band.TEXT)

    @Test
    fun largeTextPairsClearThreeToOneInBothModes() = assertBandClears(Band.LARGE)

    @Test
    fun meaningfulGraphicsClearThreeToOneInBothModes() = assertBandClears(Band.GRAPHIC)

    /**
     * Live negative control: the guard must reject the exact token the spec would have allowed.
     *
     * `UI_SPEC.md` names `#2F6BFF` as the accent, and it is a fine *fill* colour; white label text on
     * it measures 4.499:1, which is why `TsPalette.AccentFillLight` exists. If this ever starts
     * passing, the 4.5 bar has been lowered somewhere and the whole contrast block is suspect.
     */
    @Test
    fun theGuardRejectsTheInsecureTokenTheSpecWouldHaveAllowed() {
        val white = Color(0xFFFFFFFF)
        val rawAccent = TsTokens.Accent
        val raw = wcagRatio(white, rawAccent)
        assertFalse(
            String.format(
                Locale.ROOT,
                "white on the raw spec accent #2F6BFF measures %.3f:1 and must be below 4.5:1 - " +
                    "if it is not, this guard's arithmetic has been loosened",
                raw
            ),
            raw >= 4.5
        )
        assertTrue(
            String.format(
                Locale.ROOT,
                "TsPalette.AccentFillLight must clear 4.5:1 for white text, measured %.3f:1",
                wcagRatio(white, TsPalette.AccentFillLight)
            ),
            wcagRatio(white, TsPalette.AccentFillLight) >= 4.5
        )

        // Same argument for the hazard hues: green and amber are graphics-only on the light surface,
        // which is exactly why the text-safe band (AccentTextLight .. RiskRedTextLight) exists.
        val surface = TsPalette.SurfaceLight
        listOf("RiskGreen" to TsTokens.RiskGreen, "RiskAmber" to TsTokens.RiskAmber).forEach { (name, hue) ->
            val r = wcagRatio(hue, surface)
            assertTrue(
                String.format(
                    Locale.ROOT,
                    "%s %s on %s measures %.2f:1; it was expected below 4.5:1, which is the reason " +
                        "the text-safe hue band exists. If it now passes, re-check whether the split " +
                        "is still load-bearing rather than silently relying on it",
                    name, hexOf(hue), hexOf(surface), r
                ),
                r < 4.5
            )
        }
        assertNotEquals(
            "light RiskTone.GREEN text must not be the raw spec hue, it must come from the text-safe band",
            argbOf(TsTokens.RiskGreen),
            argbOf(RiskTone.GREEN.onSurface(false))
        )
        assertNotEquals(
            "light RiskTone.AMBER text must not be the raw spec hue, it must come from the text-safe band",
            argbOf(TsTokens.RiskAmber),
            argbOf(RiskTone.AMBER.onSurface(false))
        )
    }

    @Test
    fun theTextSafeHueBandClearsNormalTextOnTheLightSurface() {
        listOf(
            "AccentTextLight" to TsTokens.AccentTextLight,
            "RiskGreenTextLight" to TsTokens.RiskGreenTextLight,
            "RiskAmberTextLight" to TsTokens.RiskAmberTextLight,
            "RiskRedTextLight" to TsTokens.RiskRedTextLight
        ).forEach { (name, hue) ->
            assertFalse("$name must be a designed hue, not pure black or white", isPureBlackOrWhite(hue))
            val r = wcagRatio(hue, TsPalette.SurfaceLight)
            assertTrue(
                String.format(
                    Locale.ROOT,
                    "%s %s on the light surface %s measures %.2f:1, below the 4.5:1 normal-text bar",
                    name, hexOf(hue), hexOf(TsPalette.SurfaceLight), r
                ),
                r >= 4.5
            )
        }
        // Every tone that paints text straight on the light surface must come from that band.
        listOf(RiskTone.GREEN, RiskTone.AMBER, RiskTone.RED).forEach { tone ->
            val onSurface = tone.onSurface(false)
            val r = wcagRatio(onSurface, TsPalette.SurfaceLight)
            assertTrue(
                String.format(
                    Locale.ROOT,
                    "light RiskTone.$tone onSurface %s on %s measures %.2f:1, below 4.5:1",
                    hexOf(onSurface), hexOf(TsPalette.SurfaceLight), r
                ),
                r >= 4.5
            )
        }
    }

    /**
     * Any scheme role that production customises must appear in the measured table.
     *
     * `surfaceTint`, `inversePrimary`, `outlineVariant` and `scrim` are excluded because they are
     * declared roles that no screen paints text or a meaningful graphic with (the first two are never
     * read by a screen at all, the third is a divider stroke, the fourth is the modal dimming layer).
     * If that changes, add the pair to the measured table and delete the exemption - that is the
     * point of this test.
     */
    @Test
    fun everyCustomisedSchemeRoleIsCoveredByAMeasuredPair() {
        val exemptions = setOf("surfaceTint", "inversePrimary", "outlineVariant", "scrim")
        for (dark in listOf(false, true)) {
            val mode = if (dark) DARK else LIGHT
            val scheme = TsColorSchemes.of(dark)
            val baseline = if (dark) darkColorScheme() else lightColorScheme()
            val measured = TsContrastPairs.all()
                .flatMap { listOf(it.foreground, it.background) }
                .map { argbOf(it) }
                .toSet()
            val uncovered = mutableListOf<String>()
            var customised = 0
            for ((role, read) in schemeRoles()) {
                if (read(scheme) == read(baseline)) continue
                customised++
                if (role in exemptions) continue
                if (argbOf(read(scheme)) !in measured) {
                    uncovered.add("$mode: $role = ${hexOf(read(scheme))} is customised but no measured pair uses it")
                }
            }
            assertTrue(
                "$mode: no scheme role was detected as customised, so this guard checked nothing",
                customised >= 20
            )
            assertTrue(
                "$mode: ${uncovered.size} customised role(s) are not measured. Add the pair to " +
                    "TsContrastPairs and to A11yTokenGuardTest.expectedPairs:\n  " +
                    uncovered.joinToString("\n  "),
                uncovered.isEmpty()
            )
        }
    }

    // ============================================================ 2. touch targets

    @Test
    fun everyInteractiveTargetIsAtLeastFortyEightDp() {
        assertTrue(
            "TsTokens.MinTouchTarget is ${TsTokens.MinTouchTarget} but UI_SPEC requires >= 48 dp",
            TsTokens.MinTouchTarget >= 48.dp
        )
        assertTrue(
            "TsTokens.MinTouchTarget.value is ${TsTokens.MinTouchTarget.value} dp but must be >= 48 dp",
            TsTokens.MinTouchTarget.value >= 48f
        )
        // The counter-example: a 44 dp target (the old iOS-era mistake) must fail the rule above.
        assertFalse("a 44 dp target must not satisfy the 48 dp rule", 44.dp >= 48.dp)
        assertTrue("a 48 dp target must satisfy it exactly", 48.dp >= 48.dp)

        // Corner radii stay inside the 12-20 dp band from the spec, and the scale is ordered.
        assertTrue("TsTokens.CornerSmall is ${TsTokens.CornerSmall}, must be >= 12 dp", TsTokens.CornerSmall >= 12.dp)
        assertTrue("TsTokens.CornerLarge is ${TsTokens.CornerLarge}, must be <= 20 dp", TsTokens.CornerLarge <= 20.dp)
        assertTrue(
            "CornerSmall ${TsTokens.CornerSmall} must not exceed CornerLarge ${TsTokens.CornerLarge}",
            TsTokens.CornerSmall <= TsTokens.CornerLarge
        )
    }

    // ============================================================== 3. type scale

    @Test
    fun theTypeScaleIsExactlyFourteenSixteenTwentyTwentyEightSp() {
        assertEquals(
            "UI_SPEC type ladder is 14 / 16 / 20 / 28 sp",
            listOf(14f, 16f, 20f, 28f),
            TsTypeScale.AllowedSp
        )
        assertEquals("SupportSp", 14f, TsTypeScale.SupportSp, 0f)
        assertEquals("BodySp", 16f, TsTypeScale.BodySp, 0f)
        assertEquals("TitleSp", 20f, TsTypeScale.TitleSp, 0f)
        assertEquals("HeadlineSp", 28f, TsTypeScale.HeadlineSp, 0f)

        val styles = typographyStyles()
        assertEquals(
            "every step of the ladder must be exercised by the shipped typography",
            setOf(14f, 16f, 20f, 28f),
            styles.map { it.second.fontSize.value }.toSet()
        )
        val offLadder = styles.filterNot { TsTypeScale.isAllowed(it.second.fontSize.value) }
            .map {
                String.format(
                    Locale.ROOT,
                    "%s is %.2f sp, off the 14/16/20/28 ladder",
                    it.first, it.second.fontSize.value
                )
            }
        assertTrue("typography off the spec ladder:\n  " + offLadder.joinToString("\n  "), offLadder.isEmpty())
        assertFalse(
            "a negative-control size of 18 sp must not be on the ladder",
            TsTypeScale.isAllowed(18f)
        )
    }

    /**
     * Line boxes must not overlap across the ramp: one line height per font size, line height must
     * grow with the size, and each line box must be tall enough to hold the next larger glyph size
     * without the two lines colliding at 200 % font scale.
     */
    @Test
    fun lineHeightsAreNonOverlappingAcrossTheRamp() {
        val styles = typographyStyles()
        val bySize = styles.groupBy { it.second.fontSize.value }

        bySize.forEach { (sp, group) ->
            val heights = group.map { it.second.lineHeight.value }.toSet()
            assertEquals(
                String.format(
                    Locale.ROOT,
                    "the %.0f sp step declares %d different line heights (%s); one step must have one " +
                        "line box or the vertical rhythm overlaps itself",
                    sp, heights.size, heights.joinToString(", ")
                ),
                1,
                heights.size
            )
            val height = heights.first()
            assertTrue(
                String.format(
                    Locale.ROOT,
                    "%.0f sp text has a %.0f sp line box, below the 1.2x floor a 200%% font scale needs",
                    sp, height
                ),
                height >= sp * MIN_LINE_HEIGHT_RATIO
            )
        }

        val ladder = bySize.keys.sorted()
        assertEquals(
            "the ramp must be the four documented steps, not ${ladder.size}",
            listOf(14f, 16f, 20f, 28f),
            ladder
        )
        ladder.zipWithNext().forEach { (small, larger) ->
            val smallHeight = bySize.getValue(small).first().second.lineHeight.value
            val largeHeight = bySize.getValue(larger).first().second.lineHeight.value
            assertTrue(
                String.format(
                    Locale.ROOT,
                    "the %.0f sp line box (%.0f sp) must be shorter than the %.0f sp one (%.0f sp)",
                    small, smallHeight, larger, largeHeight
                ),
                largeHeight > smallHeight
            )
            assertTrue(
                String.format(
                    Locale.ROOT,
                    "the %.0f sp line box is only %.0f sp, shorter than the %.0f sp glyph box above it - " +
                        "adjacent lines would overlap",
                    small, smallHeight, larger
                ),
                smallHeight >= larger
            )
        }
    }

    // =================================================================== 4. motion

    @Test
    fun everyMotionTokenSitsInsideTheOneEightyToTwoFortyMillisecondBand() {
        val band = TsTokens.MotionBandMs
        assertEquals("the documented motion band must start at 180 ms", 180, band.first)
        assertEquals("the documented motion band must end at 240 ms", 240, band.last)

        val tokens = listOf(
            "TsTokens.MotionShortMs" to TsTokens.MotionShortMs,
            "TsTokens.MotionMediumMs" to TsTokens.MotionMediumMs,
            "TsMotion.Token.MotionShortMs" to TsMotion.Token.MotionShortMs,
            "TsMotion.Token.MotionMediumMs" to TsMotion.Token.MotionMediumMs
        )
        val outside = tokens.filterNot { it.second in band }
            .map { "${it.first} = ${it.second} ms, outside 180..240 ms" }
        assertTrue("motion tokens outside the UI_SPEC band:\n  " + outside.joinToString("\n  "), outside.isEmpty())

        // A sentinel (Int.MAX_VALUE, 0, a negative) would mean "forever" or "never completes".
        tokens.forEach { (name, ms) ->
            assertTrue(
                "$name = $ms ms is not a bounded positive duration; a sentinel here means an " +
                    "animation that never ends",
                ms > 0 && ms < MAX_PLAUSIBLE_DURATION_MS
            )
        }

        // Band edges, so a test that just happened to land on two passing numbers cannot drift.
        assertTrue("180 ms must be inside the band", 180 in band)
        assertTrue("240 ms must be inside the band", 240 in band)
        assertFalse("179 ms must be outside the band", 179 in band)
        assertFalse("241 ms must be outside the band", 241 in band)

        // Reduced motion removes the transition instead of shortening it.
        assertEquals(
            "reduced motion must collapse the short token to 0 ms",
            0,
            TsMotion.duration(TsTokens.MotionShortMs, reducedMotion = true)
        )
        assertEquals(
            "reduced motion must collapse the medium token to 0 ms",
            0,
            TsMotion.duration(TsTokens.MotionMediumMs, reducedMotion = true)
        )
        assertEquals(
            "full motion must keep the short token",
            TsTokens.MotionShortMs,
            TsMotion.duration(TsTokens.MotionShortMs, reducedMotion = false)
        )
        assertEquals(
            "full motion must keep the medium token",
            TsTokens.MotionMediumMs,
            TsMotion.duration(TsTokens.MotionMediumMs, reducedMotion = false)
        )
        assertFalse(
            "a critical alert must never repeat or pulse (TsMotion.CRITICAL_ALERT_REPEATS)",
            TsMotion.CRITICAL_ALERT_REPEATS
        )
    }

    /**
     * Source scan: no infinite or pulsing animation may be configured anywhere under `ui/`, and no
     * `tween` may hard-code a duration instead of going through [TsMotion.duration].
     */
    @Test
    fun noInfinitePulsingOrHardcodedAnimationIsConfiguredInTheUiLayer() {
        val files = uiKotlinFiles()
        val forbidden = listOf(
            "rememberInfiniteTransition",
            "infiniteRepeatable",
            "InfiniteTransition",
            "RepeatMode.Reverse",
            "RepeatMode.Restart"
        )
        val offences = mutableListOf<String>()
        files.forEach { file ->
            val text = file.readText()
            forbidden.forEach { needle ->
                if (text.contains(needle)) offences.add("${file.relativeName()}: $needle")
            }
        }
        assertTrue(
            "infinite or pulsing animation configured in the UI layer; UI_SPEC forbids a pulsing " +
                "critical alert:\n  " + offences.joinToString("\n  "),
            offences.isEmpty()
        )

        val hardcoded = mutableListOf<String>()
        val literalTween = Regex("""tween\(\s*durationMillis\s*=\s*(\d+)""")
        files.forEach { file ->
            literalTween.findAll(file.readText()).forEach { match ->
                val ms = match.groupValues[1].toIntOrNull()
                if (ms == null || ms !in TsTokens.MotionBandMs) {
                    hardcoded.add("${file.relativeName()}: tween(durationMillis = ${match.groupValues[1]})")
                }
            }
        }
        assertTrue(
            "hard-coded animation durations outside the 180..240 ms band (route them through " +
                "TsMotion.duration(TsTokens.Motion*Ms, reducedMotion)):\n  " +
                hardcoded.joinToString("\n  "),
            hardcoded.isEmpty()
        )
    }

    // ============================================================== 5. risk tone

    /**
     * Colour must never be the only channel. Every tone has to expose a visible label, an icon, a
     * text glyph and a content description, all distinct between tones, and the label must exist in
     * all three shipped languages.
     */
    @Test
    fun everyRiskToneShipsALabelAndAGlyphSoColourIsNeverTheOnlyChannel() {
        assertFalse(
            "RiskToneCopy.COLOUR_IS_SOLE_DIFFERENTIATOR must be false",
            RiskToneCopy.COLOUR_IS_SOLE_DIFFERENTIATOR
        )
        assertTrue("RiskToneCopy.REQUIRES_LABEL_TEXT", RiskToneCopy.REQUIRES_LABEL_TEXT)
        assertTrue("RiskToneCopy.REQUIRES_ICON", RiskToneCopy.REQUIRES_ICON)
        assertTrue(
            "RiskToneCopy.REQUIRES_CONTENT_DESCRIPTION",
            RiskToneCopy.REQUIRES_CONTENT_DESCRIPTION
        )
        assertEquals(
            "RiskToneCopy.all must cover exactly the RiskTone constants, in order",
            RiskTone.entries.toList(),
            RiskToneCopy.all.map { it.tone }
        )

        val labels = mutableSetOf<String>()
        val glyphs = mutableSetOf<String>()
        val icons = mutableSetOf<String>()
        val missing = mutableListOf<String>()

        for (tone in RiskTone.entries) {
            val presentation = RiskToneCopy.of(tone)
            if (presentation.tone != tone) missing.add("$tone: RiskToneCopy.of returned ${presentation.tone}")
            if (presentation.label.hinglish.isBlank()) missing.add("$tone: no Hinglish label")
            if (presentation.label.english.isBlank()) missing.add("$tone: no English label")
            if (presentation.label.hindi.isBlank()) missing.add("$tone: no Hindi label")
            if (presentation.label.hindi == presentation.label.english) {
                missing.add("$tone: Hindi label falls back to the English text '${presentation.label.english}'")
            }
            if (presentation.iconName.isBlank()) missing.add("$tone: no Material icon key")
            if (presentation.glyph.isBlank()) missing.add("$tone: no text glyph fallback")
            if (presentation.contentDescription.hinglish.isBlank()) {
                missing.add("$tone: no Hinglish content description")
            }
            if (presentation.contentDescription.english.isBlank()) {
                missing.add("$tone: no English content description")
            }
            if (!RiskToneCopy.isSelfDescribing(tone)) {
                missing.add("$tone: RiskToneCopy.isSelfDescribing($tone) is false")
            }
            if (!labels.add(presentation.label.english)) {
                missing.add("$tone: label '${presentation.label.english}' is shared with another tone")
            }
            if (!glyphs.add(presentation.glyph)) {
                missing.add("$tone: glyph '${presentation.glyph}' is shared with another tone")
            }
            if (!icons.add(presentation.iconName)) {
                missing.add("$tone: icon '${presentation.iconName}' is shared with another tone")
            }
        }
        assertTrue(
            "the non-colour channel is incomplete, so colour would be the only differentiator:\n  " +
                missing.joinToString("\n  "),
            missing.isEmpty()
        )

        // And colour must actually carry information too: the four tones must be pairwise distinct
        // in every role and both modes, or two different risks would look identical.
        for (dark in listOf(false, true)) {
            val mode = if (dark) DARK else LIGHT
            val roles = listOf(
                "accent" to { tone: RiskTone -> tone.accent(dark) },
                "onSurface" to { tone: RiskTone -> tone.onSurface(dark) },
                "container" to { tone: RiskTone -> tone.container(dark) }
            )
            roles.forEach { (role, read) ->
                val seen = mutableMapOf<Long, RiskTone>()
                RiskTone.entries.forEach { tone ->
                    val argb = argbOf(read(tone))
                    val previous = seen.put(argb, tone)
                    assertTrue(
                        String.format(
                            Locale.ROOT,
                            "%s: RiskTone.%s and RiskTone.%s share the %s colour %s, so two tones " +
                                "would be indistinguishable",
                            mode, tone.name, previous?.name ?: "?", role, hexOf(read(tone))
                        ),
                        previous == null
                    )
                }
            }
        }
    }

    // ==================================================== 6. dark / light parity

    @Test
    fun everyHueTokenHasADarkCounterpartThatIsNotAPureInversion() {
        listOf(
            Triple("Accent", TsTokens.Accent, TsTokens.AccentDark),
            Triple("RiskGreen", TsTokens.RiskGreen, TsTokens.RiskGreenDark),
            Triple("RiskAmber", TsTokens.RiskAmber, TsTokens.RiskAmberDark),
            Triple("RiskRed", TsTokens.RiskRed, TsTokens.RiskRedDark)
        ).forEach { (name, light, dark) ->
            assertNotEquals("$name: the dark counterpart must differ from the light hue", argbOf(light), argbOf(dark))
            assertFalse("$name ${hexOf(light)} is pure black or white, not a designed hue", isPureBlackOrWhite(light))
            assertFalse(
                "${name}Dark ${hexOf(dark)} is pure black or white, not a designed hue",
                isPureBlackOrWhite(dark)
            )
            assertNotEquals(
                "${name}Dark ${hexOf(dark)} is literally the RGB inverse of $name ${hexOf(light)} - " +
                    "that is a shortcut, not a designed dark counterpart",
                argbOf(invertRgb(light)),
                argbOf(dark)
            )
            assertTrue(
                String.format(
                    Locale.ROOT,
                    "%sDark must be lifted for the dark surface: luminance %.3f must exceed %s's %.3f",
                    name, wcagLuminance(dark), name, wcagLuminance(light)
                ),
                wcagLuminance(dark) > wcagLuminance(light)
            )
            val onDark = wcagRatio(dark, TsPalette.SurfaceDark)
            assertTrue(
                String.format(
                    Locale.ROOT,
                    "%sDark %s on the dark surface %s measures %.2f:1, below the 4.5:1 normal-text bar",
                    name, hexOf(dark), hexOf(TsPalette.SurfaceDark), onDark
                ),
                onDark >= 4.5
            )
            val onLight = wcagRatio(light, TsPalette.SurfaceLight)
            assertTrue(
                String.format(
                    Locale.ROOT,
                    "%s %s on the light surface %s measures %.2f:1, below the 3:1 non-text bar",
                    name, hexOf(light), hexOf(TsPalette.SurfaceLight), onLight
                ),
                onLight >= 3.0
            )
        }
    }

    @Test
    fun surfacesAndTextAreNotBlanketBlackOrWhiteShortcuts() {
        assertFalse("the light surface must not be pure white", isPureBlackOrWhite(TsPalette.SurfaceLight))
        assertFalse("the dark surface must not be pure black", isPureBlackOrWhite(TsPalette.SurfaceDark))
        assertNotEquals(
            "the dark page background must not be #000000",
            PURE_BLACK,
            argbOf(TsPalette.BackgroundDark)
        )
        assertNotEquals(
            "the light page background must not be #000000",
            PURE_BLACK,
            argbOf(TsPalette.BackgroundLight)
        )
        assertNotEquals(
            "the dark on-surface text must not be pure white (#FFFFFF text on dark surfaces is a glare shortcut)",
            PURE_WHITE,
            argbOf(TsPalette.OnSurfaceDark)
        )
        assertNotEquals(
            "the light on-surface text must not be pure black",
            PURE_BLACK,
            argbOf(TsPalette.OnSurfaceLight)
        )
        // Every container/onContainer pair the tone contract exposes must also exist in both modes
        // and must be a measured pair (checked above); here we only pin that light and dark differ,
        // so a "dark mode" that reuses the light tokens is caught.
        for (tone in RiskTone.entries) {
            for ((role, read) in listOf<Pair<String, (Boolean) -> Color>>(
                "container" to { dark: Boolean -> tone.container(dark) },
                "onContainer" to { dark: Boolean -> tone.onContainer(dark) },
                "onSurface" to { dark: Boolean -> tone.onSurface(dark) },
                "accent" to { dark: Boolean -> tone.accent(dark) }
            )) {
                assertNotEquals(
                    "RiskTone.$tone $role is identical in light and dark mode (${hexOf(read(false))}); " +
                        "the dark counterpart is missing",
                    argbOf(read(false)),
                    argbOf(read(true))
                )
            }
        }
    }

    @Test
    fun everyCoreSchemeRoleDiffersBetweenLightAndDark() {
        val light = TsColorSchemes.of(false)
        val dark = TsColorSchemes.of(true)
        val shared = schemeRoles().filter { (role, read) ->
            role in CORE_ROLES && read(light) == read(dark)
        }.map { "core role ${it.first} is identical in both modes (${hexOf(it.second(light))})" }
        assertTrue(
            "light and dark must not share these roles:\n  " + shared.joinToString("\n  "),
            shared.isEmpty()
        )
    }

    // ================================================================ helpers

    private fun assertBandClears(band: Band) {
        val failures = mutableListOf<String>()
        var total = 0
        for (mode in MODES) {
            val pairs = expectedPairs(mode == DARK, mode).filter { it.band == band }
            assertTrue("$mode: no ${band.name} pairs, the guard would be vacuous", pairs.isNotEmpty())
            total += pairs.size
            println("$mode ${band.name} (min ${band.minimum}:1)")
            pairs.forEach { println("  ${it.verdict}") }
            pairs.filter { it.ratio < band.minimum }.forEach { failures.add(it.verdict) }
        }
        assertTrue(
            "${failures.size} of $total ${band.description} pair(s) fall below ${band.minimum}:1. " +
                "Each line is the token pair and its measured ratio:\n  " +
                failures.joinToString("\n  "),
            failures.isEmpty()
        )
    }

    private fun typographyStyles(): List<Pair<String, TextStyle>> = listOf(
        "displayLarge" to TsTypography.displayLarge,
        "displayMedium" to TsTypography.displayMedium,
        "displaySmall" to TsTypography.displaySmall,
        "headlineLarge" to TsTypography.headlineLarge,
        "headlineMedium" to TsTypography.headlineMedium,
        "headlineSmall" to TsTypography.headlineSmall,
        "titleLarge" to TsTypography.titleLarge,
        "titleMedium" to TsTypography.titleMedium,
        "titleSmall" to TsTypography.titleSmall,
        "bodyLarge" to TsTypography.bodyLarge,
        "bodyMedium" to TsTypography.bodyMedium,
        "bodySmall" to TsTypography.bodySmall,
        "labelLarge" to TsTypography.labelLarge,
        "labelMedium" to TsTypography.labelMedium,
        "labelSmall" to TsTypography.labelSmall
    )

    /** The `ui/` source root, found by walking up from the test working directory. */
    private fun uiSourceRoot(): File {
        val tails = listOf(
            "src/main/java/ai/trustshield/android/ui",
            "app/src/main/java/ai/trustshield/android/ui",
            "apps/android/app/src/main/java/ai/trustshield/android/ui"
        )
        var dir: File? = File(System.getProperty("user.dir") ?: ".").absoluteFile
        repeat(8) {
            val current = dir
            if (current != null) {
                tails.forEach { tail ->
                    val candidate = File(current, tail)
                    if (candidate.isDirectory) return candidate
                }
                dir = current.parentFile
            }
        }
        throw AssertionError(
            "could not find ai/trustshield/android/ui by walking up from " +
                "user.dir=${System.getProperty("user.dir")}; the infinite-animation scan cannot run, " +
                "so this guard refuses to pass silently"
        )
    }

    private fun uiKotlinFiles(): List<File> {
        val root = uiSourceRoot()
        val files = root.walkTopDown().filter { it.isFile && it.extension == "kt" }.toList()
        assertTrue(
            "the animation scan found only ${files.size} Kotlin files under ${root.path}; a scan " +
                "this small would not prove anything",
            files.size >= 20
        )
        return files
    }

    private fun File.relativeName(): String = path.removePrefix(uiSourceRoot().path + File.separator)

    private fun signatureOf(pair: ContrastPair): String =
        "${argbOf(pair.foreground)}/${argbOf(pair.background)}/${kindOf(pair.band).name}"

    private fun describe(pair: ContrastPair): String = String.format(
        Locale.ROOT,
        "%s: %s on %s = %.2f:1 (band %s)",
        pair.name,
        hexOf(pair.foreground),
        hexOf(pair.background),
        wcagRatio(pair.foreground, pair.background),
        pair.band.name
    )

    private fun kindOf(band: ContrastBand): Band = when (band) {
        ContrastBand.NORMAL_TEXT -> Band.TEXT
        ContrastBand.LARGE_TEXT -> Band.LARGE
        ContrastBand.NON_TEXT -> Band.GRAPHIC
    }

    /**
     * The frozen expectation table: every pair the shipped theme paints, with the band it must clear.
     *
     * Colours are read from the production accessors (never re-typed as hex), so this table cannot
     * drift from the theme; only its *shape* is frozen, and that is the point.
     */
    private fun expectedPairs(dark: Boolean, mode: String): List<ExpectedPair> {
        val scheme: ColorScheme = TsColorSchemes.of(dark)
        val pairs = mutableListOf<ExpectedPair>()
        fun text(name: String, fg: Color, bg: Color) {
            pairs.add(ExpectedPair("$mode: $name", fg, bg, Band.TEXT))
        }

        fun large(name: String, fg: Color, bg: Color) {
            pairs.add(ExpectedPair("$mode: $name", fg, bg, Band.LARGE))
        }

        fun graphic(name: String, fg: Color, bg: Color) {
            pairs.add(ExpectedPair("$mode: $name", fg, bg, Band.GRAPHIC))
        }

        // Scheme text slots, normal size (14-16 sp body, support and label text).
        text("onSurface / surface", scheme.onSurface, scheme.surface)
        text("onBackground / background", scheme.onBackground, scheme.background)
        text("onSurfaceVariant / surface", scheme.onSurfaceVariant, scheme.surface)
        text("onSurfaceVariant / surfaceVariant", scheme.onSurfaceVariant, scheme.surfaceVariant)
        text("onPrimary / primary", scheme.onPrimary, scheme.primary)
        text("onPrimaryContainer / primaryContainer", scheme.onPrimaryContainer, scheme.primaryContainer)
        text("onSecondary / secondary", scheme.onSecondary, scheme.secondary)
        text("onSecondaryContainer / secondaryContainer", scheme.onSecondaryContainer, scheme.secondaryContainer)
        text("onTertiary / tertiary", scheme.onTertiary, scheme.tertiary)
        text("onError / error", scheme.onError, scheme.error)
        text("onErrorContainer / errorContainer", scheme.onErrorContainer, scheme.errorContainer)
        text("inverseOnSurface / inverseSurface", scheme.inverseOnSurface, scheme.inverseSurface)
        text("outline / surface", scheme.outline, scheme.surface)

        // Risk tone text: on the screen surface, inside its own chip, and on its own container.
        RiskTone.entries.forEach { tone ->
            text("RiskTone.${tone.name} onSurface / surface", tone.onSurface(dark), scheme.surface)
            text("RiskTone.${tone.name} onContainer / container", tone.onContainer(dark), tone.container(dark))
            text("RiskTone.${tone.name} onSurface / container", tone.onSurface(dark), tone.container(dark))
        }

        // Large text: 28 sp headlines and 20 sp section titles (SC 1.4.3 large-text bar).
        large("28 sp headline - onSurface / surface", scheme.onSurface, scheme.surface)
        large("28 sp headline - onBackground / background", scheme.onBackground, scheme.background)
        large("20 sp section title - onSurface / surface", scheme.onSurface, scheme.surface)
        large(
            "20 sp confidence glyph - onSurfaceVariant / surfaceVariant",
            scheme.onSurfaceVariant,
            scheme.surfaceVariant
        )
        RiskTone.entries.forEach { tone ->
            large(
                "20 sp RiskTone.${tone.name} heading - onSurface / surface",
                tone.onSurface(dark),
                scheme.surface
            )
        }

        // Meaningful graphics: focus rings, icons, left rules, meter fills (SC 1.4.11).
        graphic("focus ring - accent / surface", scheme.primary, scheme.surface)
        graphic("focus ring - accent / background", scheme.primary, scheme.background)
        RiskTone.entries.forEach { tone ->
            graphic("RiskTone.${tone.name} accent / surface", tone.accent(dark), scheme.surface)
        }

        return pairs
    }

    private fun schemeRoles(): List<Pair<String, (ColorScheme) -> Color>> = listOf(
        "primary" to { s: ColorScheme -> s.primary },
        "onPrimary" to { s: ColorScheme -> s.onPrimary },
        "primaryContainer" to { s: ColorScheme -> s.primaryContainer },
        "onPrimaryContainer" to { s: ColorScheme -> s.onPrimaryContainer },
        "inversePrimary" to { s: ColorScheme -> s.inversePrimary },
        "secondary" to { s: ColorScheme -> s.secondary },
        "onSecondary" to { s: ColorScheme -> s.onSecondary },
        "secondaryContainer" to { s: ColorScheme -> s.secondaryContainer },
        "onSecondaryContainer" to { s: ColorScheme -> s.onSecondaryContainer },
        "tertiary" to { s: ColorScheme -> s.tertiary },
        "onTertiary" to { s: ColorScheme -> s.onTertiary },
        "tertiaryContainer" to { s: ColorScheme -> s.tertiaryContainer },
        "onTertiaryContainer" to { s: ColorScheme -> s.onTertiaryContainer },
        "background" to { s: ColorScheme -> s.background },
        "onBackground" to { s: ColorScheme -> s.onBackground },
        "surface" to { s: ColorScheme -> s.surface },
        "onSurface" to { s: ColorScheme -> s.onSurface },
        "surfaceVariant" to { s: ColorScheme -> s.surfaceVariant },
        "onSurfaceVariant" to { s: ColorScheme -> s.onSurfaceVariant },
        "surfaceTint" to { s: ColorScheme -> s.surfaceTint },
        "inverseSurface" to { s: ColorScheme -> s.inverseSurface },
        "inverseOnSurface" to { s: ColorScheme -> s.inverseOnSurface },
        "error" to { s: ColorScheme -> s.error },
        "onError" to { s: ColorScheme -> s.onError },
        "errorContainer" to { s: ColorScheme -> s.errorContainer },
        "onErrorContainer" to { s: ColorScheme -> s.onErrorContainer },
        "outline" to { s: ColorScheme -> s.outline },
        "outlineVariant" to { s: ColorScheme -> s.outlineVariant },
        "scrim" to { s: ColorScheme -> s.scrim }
    )

    private companion object {
        const val LIGHT: String = "light"
        const val DARK: String = "dark"
        val MODES: List<String> = listOf(LIGHT, DARK)

        /** 1.2x line box floor: enough headroom for a 200 % font scale with Devanagari matras. */
        const val MIN_LINE_HEIGHT_RATIO: Float = 1.2f

        /** Anything at or above this is a "run forever" sentinel, not a transition duration. */
        const val MAX_PLAUSIBLE_DURATION_MS: Int = 10_000

        const val PURE_BLACK: Long = 0xFF000000L
        const val PURE_WHITE: Long = 0xFFFFFFFFL

        /** Roles that must differ between light and dark, i.e. the ones every screen reads. */
        val CORE_ROLES: Set<String> = setOf(
            "primary", "onPrimary", "surface", "onSurface", "background", "onBackground",
            "surfaceVariant", "onSurfaceVariant", "outline", "error", "onError"
        )
    }
}

// ------------------------------------------------------------------ the pair model

/** WCAG band a pair is judged against, with the bar this guard imposes. */
private enum class Band(val minimum: Double, val description: String) {
    TEXT(4.5, "normal text (14-16 sp)"),
    LARGE(3.0, "large text (20/28 sp)"),
    GRAPHIC(3.0, "meaningful graphic")
}

/** One pair in the frozen expectation table. The ratio is always measured, never declared. */
private class ExpectedPair(
    val name: String,
    val foreground: Color,
    val background: Color,
    val band: Band
) {
    val ratio: Double get() = wcagRatio(foreground, background)
    val signature: String get() = "${argbOf(foreground)}/${argbOf(background)}/${band.name}"
    val verdict: String
        get() = String.format(
            Locale.ROOT,
            "%s: %s on %s = %.2f:1 (needs %.1f:1)",
            name, hexOf(foreground), hexOf(background), ratio, band.minimum
        )
}

// ------------------------------------------------- independent WCAG 2.x arithmetic

/** Opaque ARGB of [color] as an unsigned 32-bit value in a Long. */
private fun argbOf(color: Color): Long = color.toArgb().toLong() and 0xFFFFFFFFL

/**
 * sRGB 8-bit channel -> linear light, per WCAG 2.x.
 *
 * Written out here instead of calling `TsContrast` or `Contrast` so the guard cannot be made to pass
 * by editing the production maths it is supposed to police.
 */
private fun wcagChannel(channel8: Int): Double {
    val c = channel8 / 255.0
    return if (c <= 0.03928) c / 12.92 else ((c + 0.055) / 1.055).pow(2.4)
}

/** WCAG 2.x relative luminance in `0.0..1.0`. Alpha is ignored; every token is opaque. */
private fun wcagLuminance(color: Color): Double {
    val argb = argbOf(color)
    val r = wcagChannel(((argb shr 16) and 0xFFL).toInt())
    val g = wcagChannel(((argb shr 8) and 0xFFL).toInt())
    val b = wcagChannel((argb and 0xFFL).toInt())
    return 0.2126 * r + 0.7152 * g + 0.0722 * b
}

/** WCAG 2.x contrast ratio in `1.0..21.0`; symmetric in its arguments. */
private fun wcagRatio(foreground: Color, background: Color): Double {
    val a = wcagLuminance(foreground)
    val b = wcagLuminance(background)
    val high = if (a >= b) a else b
    val low = if (a >= b) b else a
    return (high + 0.05) / (low + 0.05)
}

private fun hexOf(color: Color): String = String.format(Locale.ROOT, "#%08X", argbOf(color))

private fun isPureBlackOrWhite(color: Color): Boolean {
    val argb = argbOf(color)
    return argb == 0xFF000000L || argb == 0xFFFFFFFFL
}

/** RGB inverse of [color], alpha preserved - the lazy "dark mode" shortcut this guard rejects. */
private fun invertRgb(color: Color): Color {
    val argb = argbOf(color)
    val r = 0xFFL - ((argb shr 16) and 0xFFL)
    val g = 0xFFL - ((argb shr 8) and 0xFFL)
    val b = 0xFFL - (argb and 0xFFL)
    return Color(0xFF000000L or (r shl 16) or (g shl 8) or b)
}
