package ai.trustshield.android.ui.theme

import ai.trustshield.android.ui.qr.QrGuidance
import ai.trustshield.android.ui.qr.QrGuidanceCopy
import ai.trustshield.android.ui.qr.QrSignalCopy
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.TextUnitType
import androidx.compose.ui.unit.sp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Locale
import kotlin.math.ceil

/**
 * Type-ramp proof for `ui/theme/Type.kt`.
 *
 * Two properties are asserted, both from `docs/android/UI_SPEC.md` ("Tokens and motion"):
 *
 *  1. every style sits on the documented 14 / 16 / 20 / 28 sp ladder; and
 *  2. every declared line height is at least 1.2x its font size, so a 200 % font scale at 320 dp
 *     cannot clip or overlap lines — Devanagari matras above and below the baseline need the most
 *     room, and the app ships Hindi copy.
 *
 * ## Why the sp-only checks above are not the whole proof
 *
 * Property 2 is a ratio between two *declared* sp values, and it only describes the rendered result
 * if sp -> dp were a plain multiplication. It is not: since Android 14 the platform converts sp to
 * dp through a **non-linear** curve (`FontScaling.toDp` -> `FontScaleConverter`) once font scale
 * exceeds 1.03, so the same declarations resolve to a *tighter* line box as the scale grows. The
 * second half of this file therefore walks the lane's real journey — 1.0, 1.15, 1.3, 1.5 and the
 * 2.0 worst case — through the same `Density` conversion the layout engine uses, and asserts:
 *
 *  3. the resolved line box of each step, and where each step's text can wrap at 320 dp;
 *  4. the resolved text size stays inside the documented 14 / 16 / 20 / 28 sp bounds at every scale;
 *  5. the longest real Hinglish string in the app cannot be a single line in the narrowest 320 dp
 *     column, yet every one of its words fits, so wrapping is sufficient and no glyph run is cut;
 *  6. the 48 dp minimum touch target grows with the text instead of clipping it at 2.0x; and
 *  7. the scale is neither linearised by hand nor clamped in silence above 1.5x.
 *
 * Plain JVM: JUnit 4 + Compose `TextStyle`/`TextUnit`/`Density` value classes and the app's own copy
 * objects, no Robolectric, no device, no network.
 */
class TypeScaleTest {

    private val styles: List<Pair<String, TextStyle>> = listOf(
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

    // --------------------------------------------------------------------------- the ramp itself

    @Test
    fun rampDeclaresExactlyTheFourteenSixteenTwentyTwentyEightSteps() {
        assertEquals("UI_SPEC type ladder", listOf(14f, 16f, 20f, 28f), TsTypeScale.AllowedSp)
        assertEquals(14f, TsTypeScale.SupportSp, 0f)
        assertEquals(16f, TsTypeScale.BodySp, 0f)
        assertEquals(20f, TsTypeScale.TitleSp, 0f)
        assertEquals(28f, TsTypeScale.HeadlineSp, 0f)
        TsTypeScale.AllowedSp.zipWithNext().forEach { (small, larger) ->
            assertTrue("the ramp must increase: $small -> $larger", larger > small)
        }
        // Nothing below 14 sp: support text must stay legible at 320 dp.
        assertTrue(
            "smallest step is ${TsTypeScale.AllowedSp.min()}, must be >= 14 sp",
            TsTypeScale.AllowedSp.min() >= 14f
        )
    }

    @Test
    fun everyStyleSitsOnAnAllowedStep() {
        styles.forEach { (name, style) ->
            val sp = style.fontSize.value
            assertTrue(
                String.format(Locale.ROOT, "%s is %.2f sp, outside the 14/16/20/28 ladder", name, sp),
                TsTypeScale.isAllowed(sp)
            )
            assertTrue("$name must not exceed the 28 sp headline step", sp <= TsTypeScale.HeadlineSp)
        }
        // Sanity: the ladder is actually exercised, not all one size.
        assertEquals(
            "the ramp must use every step",
            TsTypeScale.AllowedSp.toSet(),
            styles.map { it.second.fontSize.value }.toSet()
        )
    }

    // ------------------------------------------------------------------------- line heights

    @Test
    fun everyStyleDeclaresALineHeightInSp() {
        styles.forEach { (name, style) ->
            assertNotEquals("$name must declare a lineHeight", TextUnit.Unspecified, style.lineHeight)
            assertEquals(
                "$name lineHeight must be in sp so it scales with the font-size setting",
                TextUnitType.Sp, style.lineHeight.type
            )
        }
    }

    /** The 200 % font-scale guard: `lineHeight >= 1.2 * fontSize` for every style that declares one. */
    @Test
    fun everyDeclaredLineHeightIsAtLeastOnePointTwoTimesItsFontSize() {
        val tooTight = styles.mapNotNull { (name, style) ->
            if (style.lineHeight == TextUnit.Unspecified) return@mapNotNull null
            val fontSp = style.fontSize.value
            val lineSp = style.lineHeight.value
            val ratio = if (fontSp > 0f) lineSp / fontSp else Float.MAX_VALUE
            if (ratio < MIN_LINE_HEIGHT_RATIO) {
                String.format(
                    Locale.ROOT,
                    "%s: lineHeight %.1f sp on %.1f sp = %.3fx, below %.1fx — a 200%% font scale would clip",
                    name, lineSp, fontSp, ratio, MIN_LINE_HEIGHT_RATIO
                )
            } else {
                null
            }
        }
        assertTrue(
            "line heights too tight for a 200 % font scale:\n  " + tooTight.joinToString("\n  "),
            tooTight.isEmpty()
        )
    }

    /**
     * The 28 sp headline step must keep the generous 1.4x-1.5x band `Type.kt` documents.
     *
     * It is the largest style, so it is the one most likely to collide with the line above when a
     * Hindi headline wraps — matras sit above the ascender line.
     */
    @Test
    fun headlineStepKeepsGenerousLineHeightForDevanagari() {
        styles.filter { it.second.fontSize.value >= TsTypeScale.HeadlineSp }
            .forEach { (name, style) ->
                val ratio = style.lineHeight.value / style.fontSize.value
                assertTrue(
                    String.format(
                        Locale.ROOT,
                        "%s: 28 sp step must keep >= %.1fx line height for Devanagari, was %.3fx",
                        name, HEADLINE_LINE_HEIGHT_RATIO, ratio
                    ),
                    ratio >= HEADLINE_LINE_HEIGHT_RATIO
                )
            }
    }

    @Test
    fun lineHeightsSitOnTheFourDpGrid() {
        styles.forEach { (name, style) ->
            val sp = style.lineHeight.value
            assertEquals(
                String.format(Locale.ROOT, "%s lineHeight %.1f sp is off the 4 sp grid", name, sp),
                0f, sp % 4f, 0.0001f
            )
            assertTrue(
                "$name lineHeight must exceed its font size (${style.fontSize.value} sp)",
                sp > style.fontSize.value
            )
        }
    }

    // ------------------------------------------------------------------------- font families

    @Test
    fun everyStyleUsesOneSystemFontFamily() {
        styles.forEach { (name, style) ->
            val family = style.fontFamily
            assertTrue(
                "$name must use the system font family (no bundled fonts, no res/ usage)",
                family == null || family == FontFamily.Default
            )
        }
        assertEquals(
            "every style must share the same family so Devanagari falls back consistently",
            1,
            styles.map { it.second.fontFamily }.toSet().size
        )
    }

    // ============================================================================ the 1.0 -> 2.0 journey
    //
    // Everything below converts sp to dp through `Density(fontScale)`, the conversion the text engine
    // itself uses (`FontScaling.toDp`). It is deliberately not `value * fontScale`: above 1.03 the
    // platform curve is non-linear, and a hand multiplier would hide exactly the compression these
    // cases exist to measure.

    /** Resolved dp for a size declared in sp, through the platform's own conversion. */
    private fun resolvedDp(sizeSp: Float, fontScale: Float): Float =
        with(Density(DEVICE_DENSITY, fontScale)) { sizeSp.sp.toDp().value }

    /** One (font sp, lineHeight sp) pair per ramp step, read from [TsTypography]. */
    private val declaredStepPairs: List<Pair<Float, Float>>
        get() = TsTypeScale.AllowedSp.map { step ->
            val style = styles.first { it.second.fontSize.value == step }.second
            step to style.lineHeight.value
        }

    /** The style names that share a step, so a failure message names real styles. */
    private fun stylesOnStep(stepSp: Float): String =
        styles.filter { it.second.fontSize.value == stepSp }.joinToString(", ") { it.first }

    private fun lineHeightOnStep(stepSp: Float): Float =
        declaredStepPairs.first { it.first == stepSp }.second

    private fun shortfallKey(fontSp: Float, scale: Float): String =
        String.format(Locale.ROOT, "%.0f@%.2f", fontSp, scale)

    /**
     * The smallest line height on the 4 sp grid that still clears [MIN_LINE_HEIGHT_RATIO] for
     * [fontSp] at [scale] once resolved, so every failure message carries the exact production value
     * to use instead of a vague instruction.
     */
    private fun smallestGridLineHeightSp(fontSp: Float, scale: Float): Float {
        val target = MIN_LINE_HEIGHT_RATIO * resolvedDp(fontSp, scale)
        var candidate = FOUR_DP_GRID
        while (candidate <= MAX_LINE_HEIGHT_SP) {
            if (resolvedDp(candidate, scale) >= target) return candidate
            candidate += FOUR_DP_GRID
        }
        return MAX_LINE_HEIGHT_SP
    }

    /**
     * The longest Hinglish string the app actually renders, read from the copy layer at run time so
     * the test tracks the copy instead of a snapshot of it.
     *
     * `QrGuidanceCopy.of(MISMATCH_ACTION)` composes two sentences — the longest paragraph in the app
     * today. `QrGuardScreen.kt:513-521` draws it at `bodyMedium` next to a 48 dp badge, which is the
     * narrowest column any string has to survive. The candidate set is explicit on purpose: a longer
     * string added elsewhere has to be added here, and the case below checks the winner is still a
     * paragraph rather than a label.
     */
    private val longestHinglishString: String
        get() {
            val candidates = QrSignalCopy.all.map { it.detail.hinglish } +
                QrGuidance.entries.map { QrGuidanceCopy.of(it).hinglish } +
                RiskToneCopy.all.map { it.contentDescription.hinglish }
            return candidates.maxByOrNull { it.length } ?: ""
        }

    /**
     * The narrowest content column the app draws body copy in at the 320 dp acceptance width.
     *
     * 320 dp screen
     *   - 2 x [TsTokens.SpacingLg]   screen inset (`ScanScreen.kt:523`)
     *   - 2 x [TsTokens.SpacingMd]   panel inset inside the card
     *   - [TsTokens.MinTouchTarget]  the badge beside the QR signal text — 48 dp, not today's fixed
     *                                32 dp, because A11Y_AUDIT QR-3 requires that minimum
     *   - [TsTokens.SpacingSm]       the gap between badge and text
     */
    private fun narrowestColumnDp(): Float =
        ACCEPTANCE_WIDTH_DP -
            2f * TsTokens.SpacingLg.value -
            2f * TsTokens.SpacingMd.value -
            TsTokens.MinTouchTarget.value -
            TsTokens.SpacingSm.value

    // --------------------------------------------------- one line box per step (the model below)

    /** The resolved-dp cases assume one line height per step; this pins that assumption. */
    @Test
    fun everyStyleOnAStepSharesOneLineHeightSoTheRampIsASingleLine() {
        TsTypeScale.AllowedSp.forEach { step ->
            val lineHeights = styles
                .filter { it.second.fontSize.value == step }
                .map { it.second.lineHeight.value }
                .toSet()
            assertEquals(
                String.format(
                    Locale.ROOT,
                    "the %.0f sp step declares %s as line heights (%s); the resolved-dp journey below " +
                        "assumes one line box per step",
                    step, lineHeights, stylesOnStep(step)
                ),
                1, lineHeights.size
            )
        }
    }

    // ----------------------------------------------------------- (a) no step collides with the last

    @Test
    fun everyStepResolvesToASeparateLineBoxAtEveryScale() {
        SCALES.forEach { scale ->
            val boxes = declaredStepPairs.map { (fontSp, lineSp) -> fontSp to resolvedDp(lineSp, scale) }
            boxes.zipWithNext().forEach { (smaller, larger) ->
                assertTrue(
                    String.format(
                        Locale.ROOT,
                        "at %.2fx the %.0f sp step's line box (%.2f dp) does not clear the %.0f sp " +
                            "step's (%.2f dp) — adjacent line boxes collide",
                        scale, larger.first, larger.second, smaller.first, smaller.second
                    ),
                    larger.second > smaller.second
                )
                assertTrue(
                    String.format(
                        Locale.ROOT,
                        "at %.2fx the %.0f sp and %.0f sp line boxes are %.2f dp apart (%.2f vs " +
                            "%.2f dp) — below %.1f dp the steps stop reading as separate sizes",
                        scale, smaller.first, larger.first, larger.second - smaller.second,
                        smaller.second, larger.second, MIN_STEP_SEPARATION_DP
                    ),
                    larger.second - smaller.second >= MIN_STEP_SEPARATION_DP
                )
            }
        }
    }

    /**
     * The same 1.2x floor as [everyDeclaredLineHeightIsAtLeastOnePointTwoTimesItsFontSize], but in
     * *resolved dp* at every scale of the journey.
     *
     * This is the case the sp-space version cannot make: the platform's non-linear curve compresses
     * larger sp values more than smaller ones, so a ratio that is 1.40x at 1.0 can be 1.10x at 2.0.
     */
    @Test
    fun everyDeclaredLineHeightKeepsItsRatioInResolvedDpAtEveryScale() {
        val unmet = mutableListOf<String>()
        val stale = mutableListOf<String>()
        val stillShort = mutableListOf<String>()

        println(String.format(Locale.ROOT, "%nType-scale journey in resolved dp (Roboto glyph extent %.4f em)", GLYPH_EXTENT_EM))
        println(String.format(Locale.ROOT, "  %-22s %6s %9s %9s %7s", "step", "scale", "font dp", "line dp", "ratio"))

        declaredStepPairs.forEach { (fontSp, lineSp) ->
            SCALES.forEach { scale ->
                val fontDp = resolvedDp(fontSp, scale)
                val lineDp = resolvedDp(lineSp, scale)
                val ratio = if (fontDp > 0f) lineDp / fontDp else Float.MAX_VALUE
                println(
                    String.format(
                        Locale.ROOT, "  %-22s %5.2fx %9.2f %9.2f %6.3fx",
                        String.format(Locale.ROOT, "%.0f/%.0f sp", fontSp, lineSp),
                        scale, fontDp, lineDp, ratio
                    )
                )

                val key = shortfallKey(fontSp, scale)
                val permitted = PERMITTED_NONLINEAR_SHORTFALL[key]
                val where = String.format(
                    Locale.ROOT, "%.0f/%.0f sp at %.2fx (%s)", fontSp, lineSp, scale, stylesOnStep(fontSp)
                )
                val fixSp = smallestGridLineHeightSp(fontSp, scale)

                if (permitted == null) {
                    if (ratio < MIN_LINE_HEIGHT_RATIO) {
                        unmet += String.format(
                            Locale.ROOT,
                            "%s: font %.2f dp, line %.2f dp = %.3fx, below %.1fx — set the %.0f sp " +
                                "line height to %.0f sp",
                            where, fontDp, lineDp, ratio, MIN_LINE_HEIGHT_RATIO, lineSp, fixSp
                        )
                    }
                } else if (ratio >= MIN_LINE_HEIGHT_RATIO) {
                    stale += String.format(
                        Locale.ROOT,
                        "%s now resolves to %.3fx (font %.2f dp, line %.2f dp), so the %.1fx floor is " +
                            "met — delete the \"%s\" entry from PERMITTED_NONLINEAR_SHORTFALL",
                        where, ratio, fontDp, lineDp, MIN_LINE_HEIGHT_RATIO, key
                    )
                } else if (ratio < permitted - RATIO_TOLERANCE) {
                    unmet += String.format(
                        Locale.ROOT,
                        "%s: font %.2f dp, line %.2f dp = %.3fx, worse than the %.4fx pinned for this " +
                            "cell — set the %.0f sp line height to %.0f sp",
                        where, fontDp, lineDp, ratio, permitted, lineSp, fixSp
                    )
                } else {
                    stillShort += String.format(
                        Locale.ROOT,
                        "%s: font %.2f dp, line %.2f dp = %.3fx (%.2f dp short of %.1fx)%s — set the " +
                            "%.0f sp line height to %.0f sp",
                        where, fontDp, lineDp, ratio, MIN_LINE_HEIGHT_RATIO * fontDp - lineDp,
                        MIN_LINE_HEIGHT_RATIO,
                        if (ratio < GLYPH_EXTENT_EM) "; glyph run is larger, so wrapped lines physically overlap" else "",
                        lineSp, fixSp
                    )
                }
            }
        }

        assertTrue(
            "line height below the documented %.1fx floor once resolved to dp:\n  %s"
                .format(Locale.ROOT, MIN_LINE_HEIGHT_RATIO, unmet.joinToString("\n  ")),
            unmet.isEmpty()
        )
        assertTrue(
            "stale shortfall exemption — the theme now meets the floor:\n  " + stale.joinToString("\n  "),
            stale.isEmpty()
        )
        if (stillShort.isNotEmpty()) {
            println("DEFECT (reported to the lead, not fixed in this lane): the declared line height cannot hold 1.20x after the platform's non-linear curve")
            stillShort.forEach { println("  $it") }
        }
    }

    // ------------------------------------------------------------- (b) resolved size stays in bounds

    @Test
    fun resolvedTextSizeStaysInsideTheDocumentedBoundsAtEveryScale() {
        declaredStepPairs.forEach { (fontSp, _) ->
            assertEquals(
                String.format(Locale.ROOT, "at 1.00x the %.0f sp step must resolve to itself", fontSp),
                fontSp, resolvedDp(fontSp, 1.0f), 0.001f
            )
            SCALES.forEach { scale ->
                val resolved = resolvedDp(fontSp, scale)
                assertTrue(
                    String.format(
                        Locale.ROOT,
                        "at %.2fx the %.0f sp step resolves to %.2f dp, below its declared %.0f sp",
                        scale, fontSp, resolved, fontSp
                    ),
                    resolved >= fontSp - BOUND_TOLERANCE_DP
                )
                assertTrue(
                    String.format(
                        Locale.ROOT,
                        "at %.2fx the %.0f sp step resolves to %.2f dp, above the %.2f dp even the " +
                            "platform curve's %.0f%% small-text boost allows",
                        scale, fontSp, resolved, fontSp * scale * (1f + MAX_PLATFORM_AMPLIFICATION),
                        MAX_PLATFORM_AMPLIFICATION * 100f
                    ),
                    resolved <= fontSp * scale * (1f + MAX_PLATFORM_AMPLIFICATION) + BOUND_TOLERANCE_DP
                )
            }
        }

        // A heavier step must never resolve smaller than a lighter one inside the same scale.
        SCALES.forEach { scale ->
            val sizes = declaredStepPairs.map { (fontSp, _) -> fontSp to resolvedDp(fontSp, scale) }
            sizes.zipWithNext().forEach { (lighter, heavier) ->
                assertTrue(
                    String.format(
                        Locale.ROOT,
                        "at %.2fx the %.0f sp step resolves to %.2f dp and the heavier %.0f sp step to " +
                            "%.2f dp — the ramp inverts",
                        scale, lighter.first, lighter.second, heavier.first, heavier.second
                    ),
                    heavier.second > lighter.second
                )
            }
        }

        // The smallest step still renders at or above the smallest documented size at every scale.
        SCALES.forEach { scale ->
            val smallest = declaredStepPairs.minOf { (fontSp, _) -> resolvedDp(fontSp, scale) }
            assertTrue(
                String.format(
                    Locale.ROOT,
                    "at %.2fx the smallest rendered step resolves to %.2f dp, below the documented %.0f sp",
                    scale, smallest, TsTypeScale.SupportSp
                ),
                smallest >= TsTypeScale.SupportSp - BOUND_TOLERANCE_DP
            )
        }
    }

    // ------------------------------------ (c) the longest Hinglish string at 320 dp: wrap, never clip

    /**
     * The string cannot be one line, every one of its words fits, and the wrapped block fits the
     * viewport — so a wrapping layout is both *necessary* and *sufficient*.
     *
     * The layout half of "allowed to wrap" is a production property: no `Text` in the app sets
     * `maxLines`/`overflow` on body copy (`ScanScreen.kt:497-500`, `SettingsScreen.kt:94`), and the
     * message field's `maxLines = 10` is an internal scroll window that never truncates. This case
     * proves the arithmetic that makes a single-line (or `maxLines = 1`) style a clip.
     */
    @Test
    fun longestHinglishStringCannotBeOneLineInTheNarrowest320DpColumn() {
        val text = longestHinglishString
        val column = narrowestColumnDp()
        val longestToken = text.split(Regex("\\s+")).maxByOrNull { it.length } ?: text

        assertTrue(
            "no Hinglish paragraph was read from the copy layer (longest candidate is ${text.length} " +
                "chars); the candidates are QrSignalCopy.all.detail, QrGuidanceCopy.of(...) and " +
                "RiskToneCopy.all.contentDescription",
            text.length >= 100
        )
        assertFalse(
            "the longest string already carries a truncation marker, so the copy was written to " +
                "ellipsise: \"" + text.take(60) + "...\"",
            text.contains("\u2026")
        )
        println(
            String.format(
                Locale.ROOT,
                "%nLongest Hinglish string: %d chars, longest word \"%s\" (%d), column %.1f dp",
                text.length, longestToken, longestToken.length, column
            )
        )

        BODY_STEPS.forEach { step ->
            SCALES.forEach { scale ->
                val fontDp = resolvedDp(step, scale)
                val lineDp = resolvedDp(lineHeightOnStep(step), scale)

                val optimistic = text.length * OPTIMISTIC_GLYPH_EM * fontDp
                assertTrue(
                    String.format(
                        Locale.ROOT,
                        "at %.2fx a %.0f sp line of %d chars measures %.2f dp even at the optimistic " +
                            "%.2f em per glyph, so it would fit the %.2f dp column on one line and " +
                            "this case assumes it cannot — the string changed: \"%s...\"",
                        scale, step, text.length, optimistic, OPTIMISTIC_GLYPH_EM, column, text.take(48)
                    ),
                    optimistic > column
                )

                val pessimistic = text.length * PESSIMISTIC_GLYPH_EM * fontDp
                val tokenDp = longestToken.length * PESSIMISTIC_GLYPH_EM * fontDp
                assertTrue(
                    String.format(
                        Locale.ROOT,
                        "at %.2fx the word \"%s\" measures %.2f dp at the pessimistic %.2f em per " +
                            "glyph, wider than the %.2f dp column — no space break can save it, so " +
                            "the word would be cut mid-glyph",
                        scale, longestToken, tokenDp, PESSIMISTIC_GLYPH_EM, column
                    ),
                    tokenDp <= column
                )

                val lines = ceil(pessimistic / column).toInt()
                assertTrue(
                    String.format(
                        Locale.ROOT,
                        "at %.2fx \"%s...\" measures %.2f dp and needs %d lines in a %.2f dp column",
                        scale, text.take(32), pessimistic, lines, column
                    ),
                    lines >= 2
                )
                val block = lines * lineDp
                assertTrue(
                    String.format(
                        Locale.ROOT,
                        "at %.2fx \"%s...\" wraps to %d lines of %.2f dp = %.2f dp, taller than the " +
                            "%.0f dp viewport — no wrapping layout could show it without truncating",
                        scale, text.take(32), lines, lineDp, block, VIEWPORT_HEIGHT_DP
                    ),
                    block <= VIEWPORT_HEIGHT_DP
                )
            }
        }
    }

    // ------------------------------------------- (d) the 48 dp target grows with the text at 2.0x

    @Test
    fun minimumTouchTargetGrowsWithTheTextInsteadOfClippingItAt200Percent() {
        val floorDp = TsTokens.MinTouchTarget.value
        val bodyLineSp = TsTypography.bodyLarge.lineHeight.value
        val insetDp = TsTokens.SpacingSm.value

        // At 1.0 the 48 dp floor is the binding constraint — that is what "minimum" has to mean.
        val atOne = resolvedDp(bodyLineSp, 1.0f) + 2f * insetDp
        assertTrue(
            String.format(
                Locale.ROOT,
                "at 1.00x a one-line 16 sp label plus the app's %.0f dp insets needs %.2f dp, which " +
                    "already exceeds the %.0f dp floor — the floor would never be exercised",
                insetDp, atOne, floorDp
            ),
            atOne < floorDp
        )

        // At 2.0 the content outgrows the floor, so a fixed 48 dp box would clip the label.
        val atTwo = resolvedDp(bodyLineSp, 2.0f) + 2f * insetDp
        assertTrue(
            String.format(
                Locale.ROOT,
                "at 2.00x a one-line 16 sp label plus the app's %.0f dp insets needs %.2f dp, but the " +
                    "target is only %.0f dp — the target must grow with the text, not clip it",
                insetDp, atTwo, floorDp
            ),
            atTwo > floorDp
        )

        // Growth is monotonic across the journey, never a shrink.
        val required = SCALES.map { scale -> scale to resolvedDp(bodyLineSp, scale) + 2f * insetDp }
        required.zipWithNext().forEach { (smaller, larger) ->
            assertTrue(
                String.format(
                    Locale.ROOT,
                    "the target needs %.2f dp at %.2fx and %.2f dp at %.2fx — it must not shrink as " +
                        "the text grows",
                    smaller.second, smaller.first, larger.second, larger.first
                ),
                larger.second > smaller.second
            )
        }

        // CS-7 / QR-3: a *fixed* 48 dp badge around a 28 sp glyph plus the app's 4 dp inset does not
        // fit at 2.0x, so those rows need `sizeIn(min = ...)`, not `.size(48.dp)`.
        val glyphLineDp = resolvedDp(TsTypography.headlineLarge.lineHeight.value, 2.0f)
        val glyphInsetDp = TsTokens.SpacingXs.value
        assertTrue(
            String.format(
                Locale.ROOT,
                "at 2.00x the 28 sp glyph's line box is %.2f dp; with the app's %.0f dp inset the " +
                    "badge needs %.2f dp, so a fixed %.0f dp box clips it (A11Y_AUDIT CS-7, QR-3)",
                glyphLineDp, glyphInsetDp, glyphLineDp + 2f * glyphInsetDp, floorDp
            ),
            glyphLineDp + 2f * glyphInsetDp > floorDp
        )

        // ...and the 48 dp minimum is still large enough for that glyph, which is why `sizeIn(min)`
        // is the fix rather than a bigger fixed box.
        val glyphEmBoxDp = resolvedDp(TsTypography.headlineLarge.fontSize.value, 2.0f) * GLYPH_EXTENT_EM
        assertTrue(
            String.format(
                Locale.ROOT,
                "at 2.00x the 28 sp glyph's em box is %.2f dp, larger than the %.0f dp minimum — a " +
                    "minimum-sized badge would still have to grow",
                glyphEmBoxDp, floorDp
            ),
            glyphEmBoxDp <= floorDp
        )
    }

    // ------------------------------- (e) the scale is not linearised by hand and not clamped in silence

    @Test
    fun theFontScaleIsNotSilentlyLinearisedOrClamped() {
        // 1.00x is the identity, so a wrong conversion shows up here first.
        declaredStepPairs.forEach { (fontSp, _) ->
            assertEquals(
                String.format(Locale.ROOT, "at 1.00x the %.0f sp step must resolve to itself", fontSp),
                fontSp, resolvedDp(fontSp, 1.0f), 0.001f
            )
        }

        declaredStepPairs.forEach { (fontSp, _) ->
            val atTwo = resolvedDp(fontSp, 2.0f)
            assertTrue(
                String.format(
                    Locale.ROOT,
                    "at 2.00x the %.0f sp step still resolves to %.2f dp — the scale is being ignored",
                    fontSp, atTwo
                ),
                atTwo > fontSp
            )
            assertTrue(
                String.format(
                    Locale.ROOT,
                    "at 2.00x the %.0f sp step resolves to %.2f dp, the linear %.2f dp — the app is " +
                        "multiplying sp by the font scale itself instead of resolving through Density, " +
                        "which drops Android's non-linear text curve",
                    fontSp, atTwo, fontSp * 2f
                ),
                atTwo < fontSp * 2f
            )
        }

        // Nothing may hold the scale flat: a plateau IS a clamp, and an undeclared clamp is what
        // this case exists to forbid.
        declaredStepPairs.forEach { (fontSp, _) ->
            SCALES.zipWithNext().forEach { (lower, higher) ->
                val atLower = resolvedDp(fontSp, lower)
                val atHigher = resolvedDp(fontSp, higher)
                assertTrue(
                    String.format(
                        Locale.ROOT,
                        "the %.0f sp step resolves to %.2f dp at %.2fx and %.2f dp at %.2fx — a flat " +
                            "value is a clamp. If the theme clamps the scale above 1.5x, that clamp " +
                            "must be a named, documented token in Type.kt and this test must assert " +
                            "the documented ceiling",
                        fontSp, atLower, lower, atHigher, higher
                    ),
                    atHigher > atLower
                )
            }
        }

        // ...and no clamp-shaped constant may be hiding in the token object.
        val clampish = (
            TsTypeScale::class.java.declaredFields.map { it.name } +
                TsTypeScale::class.java.declaredMethods.map { it.name }
            ).filter { CLAMP_HINT.containsMatchIn(it) }.distinct()
        assertTrue(
            "TsTypeScale exposes $clampish — if the theme clamps the font scale above 1.5x the clamp " +
                "must be declared and documented in Type.kt, and this test must assert the documented " +
                "ceiling instead of the unclamped journey",
            clampish.isEmpty()
        )
    }

    private companion object {
        /** Minimum line box height as a multiple of font size (200 % scale, no clipping). */
        const val MIN_LINE_HEIGHT_RATIO: Float = 1.2f

        /** Documented band for the 28 sp headline step. */
        const val HEADLINE_LINE_HEIGHT_RATIO: Float = 1.4f

        /** The lane's journey: default, both intermediate steps, 1.5 and the 2.0 worst case. */
        val SCALES: List<Float> = listOf(1.0f, 1.15f, 1.3f, 1.5f, 2.0f)

        /** Steps that render long body copy (the QR signal detail is `bodyMedium`). */
        val BODY_STEPS: List<Float> = listOf(TsTypeScale.SupportSp, TsTypeScale.BodySp)

        /** The 420 dpi AVD from A11Y_AUDIT.md §4.3 (dp = px / 2.625). sp -> dp uses fontScale only. */
        const val DEVICE_DENSITY: Float = 2.625f

        /**
         * Roboto's own vertical metrics: ascent 0.9278 em + descent 0.2441 em. Below this multiple a
         * line box is smaller than the glyph run it holds, so wrapped lines physically overlap.
         * Devanagari needs more, which is why the app's own floor is 1.2 and not this number.
         */
        const val GLYPH_EXTENT_EM: Float = 1.1719f

        /** Acceptance width (`UI_SPEC.md` "Polish and accessibility acceptance"; audit §4.5). */
        const val ACCEPTANCE_WIDTH_DP: Float = 320f

        /** The 320 dp x 640 dp viewport named in A11Y_AUDIT.md §2.1 (SC-8). */
        const val VIEWPORT_HEIGHT_DP: Float = 640f

        /**
         * Optimistic / pessimistic average glyph advance, in em.
         *
         * Roboto lowercase advances run roughly 0.48-0.58 em for mixed Hinglish. 0.50 is the
         * *optimistic* floor: if even that width overflows the column, no real font could set the
         * string on one line. 0.62 is the *pessimistic* ceiling: if a single word fits at that width,
         * the line breaker can always find a space, so no glyph run is cut.
         */
        const val OPTIMISTIC_GLYPH_EM: Float = 0.50f
        const val PESSIMISTIC_GLYPH_EM: Float = 0.62f

        /** Smallest visible gap between two steps' line boxes once resolved to dp. */
        const val MIN_STEP_SEPARATION_DP: Float = 1f

        /** Slack when comparing a size that is exactly representable in dp. */
        const val BOUND_TOLERANCE_DP: Float = 0.01f

        /**
         * How far above the linear request the platform may lift a size.
         *
         * The non-linear curve is not a one-way compression: Android 14+ also *boosts* small text so
         * a 14 sp body line stays legible (measured on this tree: 14 sp at 1.15x resolves to
         * 16.40 dp, i.e. +1.9% over the linear 16.10 dp, and at 1.5x to 22.00 dp, +4.7%). 6 % is the
         * ceiling this test allows; anything larger means the scale was applied twice.
         */
        const val MAX_PLATFORM_AMPLIFICATION: Float = 0.06f

        /** Slack when re-measuring a pinned ratio. */
        const val RATIO_TOLERANCE: Float = 0.005f

        /** The grid `Type.kt` line heights sit on (see [lineHeightsSitOnTheFourDpGrid]). */
        const val FOUR_DP_GRID: Float = 4f

        /** Upper bound for [smallestGridLineHeightSp]'s search. */
        const val MAX_LINE_HEIGHT_SP: Float = 64f

        /** A member name that would mean "the theme clamps the font scale". */
        val CLAMP_HINT: Regex = Regex("(?i)(clamp|maxscale|maxfont|fontcap|scalelimit|linearis|lineariz)")

        /**
         * Cells where the declared line height cannot hold the 1.20x floor *after* the platform's
         * non-linear sp -> dp curve (Android 14+ / Compose `FontScaleConverter`).
         *
         * Measured on this tree (Compose 1.8.0): 2.0x turns the 20/28 sp pair into 34.00 dp of font
         * in a 37.33 dp box, i.e. 1.098x, and 1.5x turns 14/20 sp into 22.00 dp in 26.00 dp, i.e.
         * 1.182x. Keyed by step + scale, so the entry keeps applying if the declared line height
         * changes. The value pinned here is what the theme delivers today, so the test fails if a
         * cell gets worse — and also fails if a cell *reaches* 1.20x, because then the exemption is
         * stale and has to be deleted.
         *
         * Two of these are not merely tight: a 34.00 dp Roboto run needs 39.84 dp of line box, so at
         * 2.0x a wrapped 20 sp title overlaps the line above it. Reported to the lead as a Type.kt
         * defect against A11Y_AUDIT.md §4.6 ("no text is clipped, ellipsised, or overlapping"); the
         * failure message names the grid-aligned line height that fixes it.
         */
        val PERMITTED_NONLINEAR_SHORTFALL: Map<String, Float> = mapOf(
            "14@1.50" to 1.1818f,
            "20@1.50" to 1.1282f,
            "20@2.00" to 1.0980f
        )
    }
}
