package ai.trustshield.android.ui.a11y

import ai.trustshield.android.ui.result.ResultFixtures
import ai.trustshield.android.ui.result.UiLanguage
import ai.trustshield.android.ui.result.pick
import ai.trustshield.android.ui.theme.RiskToneCopy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.util.Locale

/**
 * WCAG 2.5.3 **Label in Name** contract over the accessible names this app really produces.
 *
 * The audit rows this file exists for:
 *  - `A11Y_AUDIT.md` **SC-4** — a `contentDescription` *replaces* the visible label on the Scan
 *    screen's Paste / Clear / Check / Screenshot / Settings controls, so a voice-control user who
 *    reads the button aloud cannot activate it;
 *  - `A11Y_AUDIT.md` **RS-6** — the Result screen's language toggle was announced as "Bhasha
 *    badlein", which never said which language was on the button, and **RS-5**, the U+2039 chevron
 *    that used to sit inside the "Peeche" label string.
 *
 * Provenance: the registry below was transcribed from this working tree on 2026-10-27. At that
 * point RS-5, RS-6, ST-6 and QR-4 were already fixed in `ResultScreen.kt`, `SettingsScreen.kt` and
 * `QrGuardScreen.kt`, and the Scan screen was still carrying SC-4 — hence the pinned Scan names are
 * still the defective shape, and the rest pin the fixed shape so it cannot regress.
 *
 * There is no Compose UI-test dependency in this project and no Robolectric, so the guarantee is
 * asserted on plain `(visibleLabel, accessibleName)` pairs: [LabelInName] is a pure checker, and
 * [LabelInNameRegistry] is the list of pairs the screens produce, transcribed from the source with
 * a `file:line` citation on every entry. Three adversarial self-tests pin the checker itself: a
 * checker that cannot fail is not a test.
 *
 * ### Readings of the rule used here
 *
 * 1. **Containment**, not equality: the normalised visible label must appear in the normalised
 *    accessible name, so "Clear. Message hata kar field khaali karein" satisfies the rule for the
 *    button drawn as "Clear".
 * 2. **Whole words only**: the label has to match on a word boundary, so "Clear" is *not* satisfied
 *    by "Unclear message field". WCAG is about what the user can say; a label buried inside a longer
 *    word is not addressable by voice control.
 * 3. **No decorative glyph at either edge**: a name may not begin or end with a typographic glyph
 *    that carries no spoken meaning (the U+2039 back arrow, a bullet, an arrow). Sentence-final
 *    `.`/`!`/`?` are ordinary orthography and are allowed; brackets are allowed too, because a
 *    visible label such as "Check karein (offline)" legitimately ends with one.
 *
 * ### Bindings
 *
 * Each stop says how it is bound:
 *  - [Binding.BOUND] — the name comes from a copy object this file imports (`RiskToneCopy`,
 *    `ResultUiState.screenDescription()`), so the pair cannot drift away from the source it tests;
 *  - [Binding.PINNED] — the name is built inline in a composable, so the pair is a transcription
 *    with a `file:line` citation. It is a **lead-verifiable expectation**: re-read the cited line
 *    when that screen changes. Nothing here is silently skipped — everything is asserted.
 *
 * ### Hindi
 *
 * The Result header fixtures are checked in Hinglish and English only. Hindi ToneCopy text is
 * resolved through the reviewed static table in `HindiCopy.kt`, so a Hindi label and its Hindi
 * description can legitimately be two independent translations of two different English keys; a
 * containment failure there would be an i18n review finding (`I18N_AUDIT.md`), not a 2.5.3 defect.
 * Tone-pair Hindi is still covered below, because `RiskToneCopy` translates label and description
 * as a matched pair.
 *
 * ### Keeping the registry honest after a screen changes
 *
 * [Binding.BOUND] stops follow the source on their own. [Binding.PINNED] stops are transcriptions, so
 * when a screen's spoken name changes, the pinned `name` for that control is one line to update; the
 * failure message prints the `file:line` and both strings to make that mechanical. That staleness is
 * deliberate: a registry that quietly accepted a new name would stop testing anything.
 *
 * No Android framework classes, no Robolectric, no network, no file or process access.
 */
class LabelInNameTest {

    // ---------------------------------------------------------------------------------------------
    // Adversarial self-tests: the checker must be able to fail.
    // ---------------------------------------------------------------------------------------------

    /**
     * The exact SC-4 shape: the description names the *action* and drops the visible word. Three of
     * the five `ScanScreen.kt` sites (Clear at :605, the offline check at :692, the screenshot button
     * at :749) drop the word outright, so the checker must reject them.
     */
    @Test
    fun sc4ShapeContentDescriptionReplacesTheVisibleLabelFails() {
        assertFalse(
            "a name that never says \"Clear\" must not satisfy Label in Name",
            LabelInName.contains("Clear", "Message hata kar field khaali karein")
        )
        assertFalse(
            "the offline check button drops \"Check karein (offline)\"",
            LabelInName.contains(
                "Check karein (offline)",
                "Message ko isi device par check karein, internet ke bina"
            )
        )
        assertFalse(
            "the same defect in the English copy",
            LabelInName.contains(
                "Check from a screenshot",
                "Pick a screenshot; OCR reads the text and the same local check runs"
            )
        )
        // Honest note on what this rule can and cannot catch: WCAG 2.5.3 is literal containment,
        // so copy that borrows the English word mid-sentence passes it. "Paste" and "Settings"
        // happen to appear inside their own Hinglish descriptions, which is why the audit's SC-4
        // list of five buttons is only partly a 2.5.3 failure. The rule still has to be applied as
        // written; the ordering complaint ("say the label first") is a separate UX finding.
        assertTrue(
            "literal containment is satisfied when the sentence reuses the word",
            LabelInName.contains("Paste", "Clipboard se message paste karein")
        )
        assertTrue(LabelInName.contains("Settings", "Bhasha aur sensitivity ki settings kholein"))
    }

    /** The shape SC-4 asks for: visible label first, then the extra sentence. Must pass. */
    @Test
    fun visibleLabelFirstThenTheExtraSentencePasses() {
        assertTrue(
            LabelInName.contains("Clear", "Clear. Message hata kar field khaali karein")
        )
        assertTrue(
            LabelInName.contains(
                "Check karein (offline)",
                "Check karein (offline). Verdict isi phone par banta hai"
            )
        )
        assertTrue(
            LabelInName.contains("Settings", "Settings. Bhasha aur sensitivity kholein")
        )
        assertTrue(
            "the sentence may also follow without a full stop",
            LabelInName.contains("Clear", "Clear — message field khaali karein")
        )
    }

    /**
     * The shape `ResultScreen.kt` had before RS-5 was fixed: a typographic back-arrow glyph glued to
     * the front of the drawn text, so the announced name started with U+2039. The label is still *in*
     * the name, which is exactly why containment alone is not enough.
     */
    @Test
    fun typographicGlyphPrefixFails() {
        val name = "\u2039 Peeche"
        assertTrue(
            "the visible word is still contained, so only the glyph rule can catch this",
            LabelInName.contains("Peeche", name)
        )
        assertEquals('\u2039', LabelInName.edgeGlyph(name))
        assertNotNull(LabelInName.edgeGlyph("Peeche \u203A"))
        assertNotNull(LabelInName.edgeGlyph("\u2022 Balanced"))
        assertNull("a sentence-final full stop is orthography, not a glyph", LabelInName.edgeGlyph("Peeche."))
        assertNull(
            "a visible label may legitimately end with a bracket",
            LabelInName.edgeGlyph("Check karein (offline)")
        )
        assertNull(LabelInName.edgeGlyph("Kam alerts \u2014 LOW"))
    }

    @Test
    fun caseWhitespaceAndNonBreakingSpaceAreNormalised() {
        assertTrue(LabelInName.contains("clear", "CLEAR. Message hata kar field khaali karein"))
        assertTrue(
            LabelInName.contains(
                "Check karein (offline)",
                "Check   karein\n(offline). Verdict isi phone par banta hai"
            )
        )
        assertTrue(
            LabelInName.contains(
                "Phone ki bhasha",
                "  Phone\u00A0ki\u202Fbhasha\u2009. Phone ki bhasha ko follow karega.  "
            )
        )
        assertEquals("clear. message", LabelInName.normalise("  CLEAR.\n\tMessage "))
        assertEquals("", LabelInName.normalise("   "))
    }

    @Test
    fun labelBuriedInsideALongerWordDoesNotCount() {
        assertFalse(
            "\"Clear\" inside \"Unclear\" is not a match a voice-control user could say",
            LabelInName.contains("Clear", "Unclear message field")
        )
        assertFalse(LabelInName.contains("Check", "Recheck karein"))
        assertTrue(LabelInName.contains("Check", "Check karein (offline)"))
        assertTrue(LabelInName.contains("Check", "Pehle Check dabayein"))
    }

    /** The two-consecutive-stops rule needs its own proof, or it is a comment, not a check. */
    @Test
    fun duplicateConsecutiveStopsAreDetected() {
        assertEquals(
            listOf(0),
            duplicateNeighbourIndexes(listOf("Kam khatra", "kam   khatra", "Dhyan dein"))
        )
        assertEquals(
            listOf(1),
            duplicateNeighbourIndexes(listOf("A", "Settings", "SETTINGS"))
        )
        assertEquals(
            emptyList<Int>(),
            duplicateNeighbourIndexes(listOf("Kam khatra", "Dhyan dein", "Kam khatra"))
        )
    }

    // ---------------------------------------------------------------------------------------------
    // The contract over the real registry.
    // ---------------------------------------------------------------------------------------------

    @Test
    fun everyRegistryPairSatisfiesLabelInName() {
        val violations = mutableListOf<String>()
        LabelInNameRegistry.surfaces.forEach { surface ->
            surface.stops.forEach { stop ->
                val label = stop.label ?: return@forEach
                if (!LabelInName.contains(label, stop.name)) {
                    violations += "${surface.screen} :: ${stop.describe()}"
                }
            }
        }
        if (violations.isNotEmpty()) {
            fail(
                "WCAG 2.5.3 Label in Name: the visible label is missing from the accessible name " +
                    "for ${violations.size} control(s). A voice-control user can see the label " +
                    "and cannot say it.\n" + violations.joinToString("\n") +
                    "\nIf one of these sites was fixed after this registry was transcribed, move " +
                    "the matching PINNED name to the new spoken text — the file:line above is the " +
                    "line to re-read."
            )
        }
    }

    @Test
    fun noAccessibleNameStartsOrEndsWithADecorativeGlyph() {
        val violations = mutableListOf<String>()
        LabelInNameRegistry.surfaces.forEach { surface ->
            surface.stops.forEach { stop ->
                val glyph = LabelInName.edgeGlyph(stop.name)
                if (glyph != null) {
                    violations += "${surface.screen} :: U+" + glyph.code.toString(16).uppercase(Locale.ROOT) +
                        " at the edge of the name :: " + stop.describe()
                }
            }
        }
        if (violations.isNotEmpty()) {
            fail(
                "TalkBack reads a decorative glyph out loud (\"less-than sign\"). Move the glyph " +
                    "into an icon or `clearAndSetSemantics`: \n" + violations.joinToString("\n")
            )
        }
    }

    /**
     * The two-consecutive-stops defect: when a screen produces two focus stops in a row that
     * announce the same words, a screen-reader user cannot tell them apart, and the second one
     * usually means a control was labelled twice (or a merged node leaked a sibling).
     *
     * Only surfaces that describe one real focus order are compared; the fixture-derived surface
     * lists *alternative states* of one screen, where a repeated name is not a duplicate stop.
     */
    @Test
    fun noTwoConsecutiveStopsShareTheSameAccessibleName() {
        val violations = mutableListOf<String>()
        LabelInNameRegistry.surfaces.filter { it.singleFocusOrder }.forEach { surface ->
            val duplicates = duplicateNeighbourIndexes(surface.stops.map { it.name })
            duplicates.forEach { index ->
                violations += "${surface.screen} :: " + surface.stops[index].where +
                    " and " + surface.stops[index + 1].where +
                    " both announce \"" + surface.stops[index].name + "\""
            }
        }
        if (violations.isNotEmpty()) {
            fail("duplicate consecutive focus stops:\n" + violations.joinToString("\n"))
        }
    }

    /** The duplicate-stop comparison, shared by the contract test and its self-test. */
    private fun duplicateNeighbourIndexes(names: List<String>): List<Int> {
        val normalised = names.map { LabelInName.normalise(it) }
        return normalised.zipWithNext()
            .mapIndexedNotNull { index, (first, second) -> if (first == second) index else null }
    }

    /**
     * Guards the guard: an empty or trimmed registry would make every other test in this file pass
     * for the wrong reason. Everything the audit names must be present, by name.
     */
    @Test
    fun registryCoversTheControlsNamedInTheAudit() {
        val surfaces = LabelInNameRegistry.surfaces
        val labels = surfaces.flatMap { it.stops }.mapNotNull { it.label }
        listOf(
            "Clear",
            "Check karein (offline)",
            "Settings",
            "Peeche",
            "English",
            "Screenshot se check karein"
        ).forEach { required ->
            assertTrue("the registry lost the \"$required\" control", labels.contains(required))
        }
        val screens = surfaces.map { it.screen.lowercase(Locale.ROOT) }
        listOf("theme", "language", "sensitivity").forEach { group ->
            assertTrue(
                "the registry lost the Settings $group radio group",
                screens.any { it.contains(group) }
            )
        }
        assertTrue("the QR language chips must stay covered", screens.any { it.contains("qr") })
        val stops = surfaces.sumOf { it.stops.size }
        assertTrue("registry shrank to $stops stops; it had at least 40", stops >= 40)
    }

    @Test
    fun everyStopCitesItsSourceAndCarriesAName() {
        val lineCitation = Regex("""\.kt:\d+""")
        LabelInNameRegistry.surfaces.forEach { surface ->
            assertTrue("surface with no stops: ${surface.screen}", surface.stops.isNotEmpty())
            surface.stops.forEach { stop ->
                assertTrue(
                    "${surface.screen} has a stop with a blank accessible name",
                    stop.name.isNotBlank()
                )
                // A transcription is only trustworthy with a line number behind it; a bound pair is
                // anchored by the compiler, so naming the copy object is enough.
                if (stop.binding == Binding.PINNED) {
                    assertTrue(
                        "${surface.screen} has a transcribed stop with no file:line: ${stop.name}",
                        lineCitation.containsMatchIn(stop.where)
                    )
                } else {
                    assertTrue(
                        "${surface.screen} has a bound stop with no copy-object citation: ${stop.name}",
                        stop.where.contains(".kt") || stop.where.contains("screenDescription")
                    )
                }
                if (stop.label != null) {
                    assertTrue(
                        "blank visible label at ${stop.where}; use null when there is no label",
                        stop.label.isNotBlank()
                    )
                }
            }
        }
    }
}

// -------------------------------------------------------------------------------------------------
// The checker
// -------------------------------------------------------------------------------------------------

/**
 * Pure WCAG 2.5.3 (Label in Name) comparison over strings. No Android, no Compose, no I/O: every
 * rule below is a property of the pair, so the same checker runs on a transcribed name today and on
 * an imported one after the screens are fixed.
 */
internal object LabelInName {

    /**
     * Characters that are decoration rather than speech. Deliberately narrow: `.`/`!`/`?` end a
     * sentence, and brackets appear in visible labels such as "Check karein (offline)", so none of
     * them belongs here. A name may not begin or end with a member.
     */
    val EDGE_GLYPHS: Set<Char> = setOf(
        '\u2039', '\u203A', // ‹ ›  single guillemets, the back arrow used by ResultScreen
        '\u00AB', '\u00BB', // « »
        '\u27E8', '\u27E9', // ⟨ ⟩
        '\u2022', '\u00B7', '\u2219', // • · ∙
        '\u2192', '\u2190', '\u2191', '\u2193', '\u21D2', // arrows
        '|', '\u00A6', '~', '^', '`', '\u00AC', '\u2020', '\u2021',
        '\u200B', '\uFEFF' // zero-width space / BOM smuggled in by a resource pipeline
    )

    /**
     * Collapses every run of whitespace (including NBSP, thin space, zero-width space) to one
     * space, trims, and lower-cases with [Locale.ROOT] so Turkish dotless i cannot bite.
     */
    fun normalise(raw: String): String {
        val out = StringBuilder(raw.length)
        var pendingSpace = false
        for (ch in raw) {
            if (ch.isWhitespace() || ch == '\u00A0' || ch == '\u2007' || ch == '\u202F' ||
                ch == '\u2009' || ch == '\u200B' || ch == '\uFEFF'
            ) {
                if (out.isNotEmpty()) pendingSpace = true
            } else {
                if (pendingSpace) {
                    out.append(' ')
                    pendingSpace = false
                }
                out.append(ch)
            }
        }
        return out.toString().lowercase(Locale.ROOT)
    }

    /**
     * True when [accessibleName] contains [visibleLabel] as whole words, ignoring case and
     * whitespace. An empty label is trivially satisfied — a stop with no visible text has nothing to
     * say aloud, and [A11yStop.label] is `null` for those anyway.
     */
    fun contains(visibleLabel: String, accessibleName: String): Boolean {
        val needle = normalise(visibleLabel)
        if (needle.isEmpty()) return true
        val haystack = normalise(accessibleName)
        var from = 0
        while (from <= haystack.length - needle.length) {
            val at = haystack.indexOf(needle, from)
            if (at < 0) return false
            val before = if (at == 0) null else haystack[at - 1]
            val afterIndex = at + needle.length
            val after = if (afterIndex >= haystack.length) null else haystack[afterIndex]
            if (!continuesWord(before) && !continuesWord(after)) return true
            from = at + 1
        }
        return false
    }

    /** The decorative glyph at the start or end of [name], or `null` when both edges are clean. */
    fun edgeGlyph(name: String): Char? {
        val trimmed = name.trim()
        if (trimmed.isEmpty()) return null
        if (trimmed.first() in EDGE_GLYPHS) return trimmed.first()
        if (trimmed.last() in EDGE_GLYPHS) return trimmed.last()
        return null
    }

    /**
     * True when [ch] would glue the match to a surrounding word. Devanagari vowel signs and other
     * combining marks count as word characters even though [Character.isLetterOrDigit] says no, so
     * "जोखिम" is never matched in the middle of "जोखिमभरा".
     */
    private fun continuesWord(ch: Char?): Boolean {
        if (ch == null) return false
        if (Character.isLetterOrDigit(ch)) return true
        val type = Character.getType(ch)
        return type == Character.NON_SPACING_MARK.toInt() ||
            type == Character.COMBINING_SPACING_MARK.toInt() ||
            type == Character.ENCLOSING_MARK.toInt()
    }
}

// -------------------------------------------------------------------------------------------------
// The registry model
// -------------------------------------------------------------------------------------------------

/** How a [A11yStop]'s name is tied to the source it tests. */
internal enum class Binding {
    /** Imported from a production copy object, so it cannot drift silently. */
    BOUND,

    /** Transcribed from an inline composition; the [A11yStop.where] citation is the proof. */
    PINNED
}

/**
 * One focus stop as TalkBack meets it.
 *
 * @param label the text drawn on screen that a voice-control user would read aloud, or `null` when
 *   the stop has no visible label of its own (a heading, a decorative title, a merged note).
 * @param name the full accessible name — `contentDescription` when the node sets one, otherwise the
 *   text content Android derives the name from.
 * @param where `file:line` (or the production function) that produces this pair.
 */
internal data class A11yStop(
    val label: String?,
    val name: String,
    val binding: Binding,
    val where: String
) {
    fun describe(): String = "[" + binding + "] " + where +
        " | visible=" + (label?.let { "\"" + it + "\"" } ?: "<none>") +
        " | name=\"" + name + "\""
}

/**
 * @param singleFocusOrder true when the stops are the order TalkBack actually walks on one screen,
 *   which is the only case where two consecutive identical names are a defect.
 */
internal data class ScreenSurface(
    val screen: String,
    val singleFocusOrder: Boolean,
    val stops: List<A11yStop>
)

// -------------------------------------------------------------------------------------------------
// The registry
// -------------------------------------------------------------------------------------------------

/**
 * Every pair this app produces today, transcribed from the cited lines.
 *
 * Ordering is TalkBack order, because [LabelInNameTest.noTwoConsecutiveStopsShareTheSameAccessibleName]
 * uses adjacency. Adding a control to one of these screens means adding a stop here.
 */
internal object LabelInNameRegistry {

    private fun pinned(label: String?, name: String, where: String): A11yStop =
        A11yStop(label, name, Binding.PINNED, where)

    val surfaces: List<ScreenSurface>
        get() = listOf(
            scanHinglish,
            scanEnglish,
            resultScreen,
            resultScreenOtherLanguages,
            settingsThemeGroup,
            settingsLanguageGroup,
            settingsSensitivityGroup,
            settingsToggleRows,
            qrLanguageChips
        ) + AppCopyBindings.surfaces

    /**
     * Scan screen, Hinglish (the default language). Three of these are the SC-4 defects: the name
     * is the action sentence and the visible word is gone. Paste and the Settings entry pass only
     * because their Hinglish sentences happen to reuse the English word.
     */
    private val scanHinglish = ScreenSurface(
        "ScanScreen (Hinglish)",
        true,
        listOf(
            pinned(null, "TrustShield AI", "ScanScreen.kt:528 — logo contentDescription, no visible text"),
            pinned("Paste", "Clipboard se message paste karein", "ScanScreen.kt:594 name, :596 label"),
            pinned("Clear", "Message hata kar field khaali karein", "ScanScreen.kt:605 name, :607 label"),
            pinned(
                "SBI KYC",
                "Example bharein: SBI KYC",
                "ScanScreen.kt:664-665 — name = exampleChipDescription + space + chip label"
            ),
            pinned(
                "Check karein (offline)",
                "Message ko isi device par check karein, internet ke bina",
                "ScanScreen.kt:692 name, :706 label"
            ),
            pinned(
                null,
                "Verdict isi phone par banta hai \u2014 internet ki zarurat nahi.",
                "ScanScreen.kt:715-723 — merged note, its own text is what it announces"
            ),
            pinned(
                "Screenshot se check karein",
                "Screenshot chunein; OCR text padh kar wahi local check chalega",
                "ScanScreen.kt:749 name, :751 label"
            ),
            pinned(
                "Settings",
                "Bhasha aur sensitivity ki settings kholein",
                "ScanScreen.kt:778 name, :780 label"
            ),
            pinned(
                "Dhyan dein",
                "Dhyan dein. Khaali message check nahi ho sakta. Pehle text paste ya type karein. " +
                    "Type karte hi yeh error hat jayega.",
                "ScanScreen.kt:832 — label + \". \" + message + \" \" + dismissHint"
            )
        )
    )

    /** Same screen in English. The offline-check and screenshot controls miss their label here too. */
    private val scanEnglish = ScreenSurface(
        "ScanScreen (English)",
        true,
        listOf(
            pinned(null, "TrustShield AI", "ScanScreen.kt:528"),
            pinned("Paste", "Paste a message from the clipboard", "ScanScreen.kt:594 name, :596 label"),
            pinned("Clear", "Clear the message field", "ScanScreen.kt:605 name, :607 label"),
            pinned("SBI KYC", "Fill in the example: SBI KYC", "ScanScreen.kt:664-665"),
            pinned(
                "Check (offline)",
                "Check the message on this device, without internet",
                "ScanScreen.kt:692 name, :706 label"
            ),
            pinned(
                null,
                "The verdict is computed on this phone \u2014 no internet needed.",
                "ScanScreen.kt:715-723"
            ),
            pinned(
                "Check from a screenshot",
                "Pick a screenshot; OCR reads the text and the same local check runs",
                "ScanScreen.kt:749 name, :751 label"
            ),
            pinned(
                "Settings",
                "Open the language and sensitivity settings",
                "ScanScreen.kt:778 name, :780 label"
            ),
            pinned(
                "Error",
                "Error. An empty message cannot be checked. Paste or type some text first. " +
                    "Typing clears this error.",
                "ScanScreen.kt:832"
            )
        )
    )

    /**
     * Result screen top bar. RS-5 (the U+2039 chevron used to sit inside the label string) and RS-6
     * (the toggle was named "Bhasha badlein") are already fixed in this tree; these stops pin the
     * fixed shapes so a later edit cannot quietly undo them.
     */
    private val resultScreen = ScreenSurface(
        "ResultScreen top bar",
        true,
        listOf(
            pinned(
                "Peeche",
                "Peeche",
                "ResultScreen.kt:160-175 — the chevron is a separate Text with " +
                    "clearAndSetSemantics, so the merged name is the word alone"
            ),
            pinned(null, "Result", "ResultScreen.kt:178-186 — bar title, decoration only"),
            pinned(
                "English",
                "English. Bhasha badlein: English se English mein badlein.",
                "ResultScreen.kt:190-197 name = languageToggleDescription(HINGLISH), drawn label " +
                    "at :204"
            )
        )
    )

    /**
     * The same bar in the other two languages: alternative states of one screen, so two identical
     * names here are not duplicate focus stops.
     */
    private val resultScreenOtherLanguages = ScreenSurface(
        "ResultScreen top bar (English and Hindi)",
        false,
        listOf(
            pinned("Back", "Back", "ResultScreen.kt:173 label, UiLanguage.ENGLISH branch"),
            pinned(
                "Hinglish",
                "Hinglish. Switch language: from Hinglish to Hinglish.",
                "ResultScreen.kt:190-197 name, UiLanguage.ENGLISH branch"
            ),
            pinned(
                "\u0939\u093F\u0902\u0917\u094D\u0932\u093F\u0936",
                "\u0939\u093F\u0902\u0917\u094D\u0932\u093F\u0936. \u092D\u093E\u0937\u093E " +
                    "\u092C\u0926\u0932\u0947\u0902: \u0939\u093F\u0902\u0926\u0940 " +
                    "\u0938\u0947 \u0939\u093F\u0902\u0917\u094D\u0932\u093F\u0936 " +
                    "\u092E\u0947\u0902 \u092C\u0926\u0932\u0947\u0902\u0964",
                "ResultScreen.kt:190-197 name, UiLanguage.HINDI branch"
            )
        )
    )

    /**
     * Settings theme radio group. Since ST-6 the row sets no `contentDescription`: it merges its
     * children, so the name is the label followed by the detail (the separator is the platform's,
     * and irrelevant to containment).
     */
    private val settingsThemeGroup = ScreenSurface(
        "Settings theme radio group",
        true,
        listOf(
            pinned(
                "Phone jaisa (system)",
                "Phone jaisa (system) Phone ke light/dark mode ko follow karega.",
                "SettingsScreen.kt:190-191 label + detail, merged in OptionRow at :518"
            ),
            pinned("Hamesha light", "Hamesha light", "SettingsScreen.kt:197 — no detail"),
            pinned("Hamesha dark", "Hamesha dark", "SettingsScreen.kt:204 — no detail")
        )
    )

    /** Settings language radio group. */
    private val settingsLanguageGroup = ScreenSurface(
        "Settings language radio group",
        true,
        listOf(
            pinned("Phone ki bhasha", "Phone ki bhasha", "SettingsScreen.kt:215"),
            pinned("Hinglish", "Hinglish", "SettingsScreen.kt:222"),
            pinned("English", "English", "SettingsScreen.kt:229"),
            pinned("Hindi", "Hindi", "SettingsScreen.kt:236")
        )
    )

    /** Settings sensitivity radio group. */
    private val settingsSensitivityGroup = ScreenSurface(
        "Settings sensitivity radio group",
        true,
        listOf(
            pinned(
                "Kam alerts \u2014 LOW",
                "Kam alerts \u2014 LOW Sirf saaf, strong pattern par alert. Kuch mild cases miss " +
                    "ho sakte hain.",
                "SettingsScreen.kt:248-249 label + detail, merged in OptionRow at :518"
            ),
            pinned(
                "Balanced \u2014 default",
                "Balanced \u2014 default Recommended. Strong pattern par alert, bina panic ke.",
                "SettingsScreen.kt:255-256"
            ),
            pinned(
                "Zyada alerts \u2014 HIGH",
                "Zyada alerts \u2014 HIGH Zyada cheezein alert karengi, isliye kuch extra warnings " +
                    "aa sakti hain.",
                "SettingsScreen.kt:262-263"
            )
        )
    )

    /** Settings switch rows, merged the same way (ToggleRow at SettingsScreen.kt:575). */
    private val settingsToggleRows = ScreenSurface(
        "Settings switch rows",
        true,
        listOf(
            pinned(
                "High risk par halka vibrate",
                "High risk par halka vibrate Sirf ek baar, jab risk naya high ho \u2014 har line " +
                    "par nahi.",
                "SettingsScreen.kt:274-275 label + detail, merged in ToggleRow at :575"
            ),
            pinned(
                "Animations kam karein",
                "Animations kam karein Transitions turant honge. Koi pulsing ya flashing alert nahi.",
                "SettingsScreen.kt:285-286"
            )
        )
    )

    /**
     * QR language radio group (QR-4): two chips in a `selectableGroup`, each a radio whose name is
     * the drawn label resolved in the current language.
     */
    private val qrLanguageChips = ScreenSurface(
        "QrGuardScreen language radio group",
        true,
        listOf(
            pinned(
                "Hinglish",
                "Hinglish",
                "QrGuardScreen.kt:379-384 chip in the selectableGroup at :377, drawn at :404-418"
            ),
            pinned("English", "English", "QrGuardScreen.kt:385-390")
        )
    )
}

// ---- APP-COPY BINDINGS: the only part of this file that touches production copy objects ----

/**
 * Pairs whose names are already values in production code, so they are imported rather than
 * transcribed. Both surfaces list *alternative states* of one screen, not one focus order, which is
 * why [ScreenSurface.singleFocusOrder] is false for them.
 */
internal object AppCopyBindings {

    val surfaces: List<ScreenSurface>
        get() = listOf(riskTonePairs(), resultHeaderSummaries())

    /**
     * `RiskToneCopy` pairs: the tone label is drawn (ResultScreen.kt:216) and the tone description is
     * the first clause of the merged header's spoken name (ResultUiState.kt:305, :340).
     */
    private fun riskTonePairs(): ScreenSurface = ScreenSurface(
        "RiskToneCopy tone pairs",
        false,
        RiskToneCopy.all.flatMap { presentation ->
            listOf(
                A11yStop(
                    presentation.label.hinglish,
                    presentation.contentDescription.hinglish,
                    Binding.BOUND,
                    "RiskToneSemantics.kt tone " + presentation.tone + " (hinglish)"
                ),
                A11yStop(
                    presentation.label.english,
                    presentation.contentDescription.english,
                    Binding.BOUND,
                    "RiskToneSemantics.kt tone " + presentation.tone + " (english)"
                ),
                A11yStop(
                    presentation.label.hindi,
                    presentation.contentDescription.hindi,
                    Binding.BOUND,
                    "RiskToneSemantics.kt tone " + presentation.tone + " (hindi)"
                )
            )
        }
    )

    /**
     * The real Result screen header: the drawn band label ([ResultUiState.risk] label) against the
     * merged header's spoken name ([ResultUiState.screenDescription]). Hinglish and English only —
     * see the class KDoc for why Hindi is not asserted here.
     */
    private fun resultHeaderSummaries(): ScreenSurface = ScreenSurface(
        "Result header fixtures",
        false,
        ResultFixtures.all.flatMap { state ->
            listOf(UiLanguage.HINGLISH, UiLanguage.ENGLISH).map { language ->
                A11yStop(
                    state.risk.label.pick(language),
                    state.screenDescription(language),
                    Binding.BOUND,
                    "ResultUiState.kt:340 screenDescription() over ResultFixtures, " + language
                )
            }
        }
    )
}
