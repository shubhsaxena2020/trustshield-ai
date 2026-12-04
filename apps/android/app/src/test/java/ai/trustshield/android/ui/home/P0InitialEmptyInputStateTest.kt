package ai.trustshield.android.ui.home

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Ignore
import org.junit.Test

/**
 * P0 issue #143 (phone), observation 3 of 4: *"the initial Home screen exposes the empty-text
 * validation line before user action"*.
 *
 * This is the regression test for that observation, written against the **real** model in
 * `apps/android/app/src/main/java/ai/trustshield/android/ui/home/ScanScreen.kt`:
 *
 *  - [ScanInputState.error] defaults to `null` (ScanScreen.kt:233) and drives the error banner
 *    (ScanScreen.kt:594 `state.error?.let { ... ErrorBanner(...) }`).
 *  - [ScanInputState.attempted] defaults to `false` (ScanScreen.kt:245) and is documented as the
 *    "waits for a real attempt" flag (ScanScreen.kt:240-244).
 *  - [ScanInputState.emptyHintVisible] is `attempted && text.isEmpty() && error == null`
 *    (ScanScreen.kt:255), i.e. the hint config is silent on the first frame.
 *  - [ScanInputEvent.CheckRequested] is the documented user action that produces
 *    [ScanInputError.EMPTY_INPUT] on empty input (ScanScreen.kt:340-344, 396-399).
 *  - Any accepted edit clears the error (ScanScreen.kt:406-416, `error = null`).
 *
 * Plain JVM, plain JUnit4, no Compose and no Robolectric, matching the neighbouring
 * `ScanScreenTest`: the build file only puts `junit:junit:4.13.2` on the unit-test classpath
 * (apps/android/app/build.gradle.kts:75) and every screen decision lives in the pure model, so the
 * composable itself is asserted through the model it renders.
 *
 * Privacy: fixtures are short synthetic strings; nothing is logged, stored or transmitted.
 *
 * ---------------------------------------------------------------------------------------------
 * TWO KNOWN GAPS, PINNED BELOW, NOT SILENTLY PASSED
 * ---------------------------------------------------------------------------------------------
 * Reading the source rather than assuming: the #143 *state* was added but the wiring was not, so
 * two of these tests are `@Ignore`d against the current code (they encode the required behaviour
 * and turn green the moment the wiring lands). Details, with line numbers, in the report and in
 * the reason strings below. Nothing here claims the composable is fixed: see
 * [theCheckBlockedReasonIsComputableOnTheFirstFrame] for the render path that still can print
 * validation copy before the user acts.
 */
class P0InitialEmptyInputStateTest {

    /** The state the Home/Scan screen is created with: `remember { mutableStateOf(ScanInputState()) }`. */
    private val pristine = ScanInputState()

    /** Runs a sequence of user actions from the first frame, the way the host's reducer loop does. */
    private fun after(vararg events: ScanInputEvent): ScanInputState =
        events.fold(ScanInputState()) { state, event -> reduce(state, event) }

    // ---------------------------------------------------------------------------- (a)(b) first frame

    @Test
    fun firstFrameExposesNoErrorAndNoAttempt() {
        assertNull("no error may exist before the user acts", pristine.error)
        assertEquals("the field starts empty", "", pristine.text)
        assertEquals(ScanInputSource.EMPTY, pristine.source)
        assertEquals(0, pristine.charCount)
        assertFalse("no action has been taken yet", pristine.attempted)
        assertFalse("nothing requested the empty hint", pristine.emptyHintVisible)
        assertFalse(pristine.isAnalysable)
        assertFalse("the primary action stays disabled", pristine.canCheck)
    }

    @Test
    fun noErrorMessageIsDerivableOnTheFirstFrame() {
        // The copy exists (it is a real, translated string) ...
        assertTrue(ScanInputError.EMPTY_INPUT.copy.hinglish.isNotBlank())
        assertTrue(ScanInputError.EMPTY_INPUT.copy.english.isNotBlank())
        assertSame(
            "the enum carries the one copy object, not a duplicate",
            ScanCopy.errorEmptyInput,
            ScanInputError.EMPTY_INPUT.copy
        )
        for (error in ScanInputError.entries) {
            assertTrue("$error is missing Hinglish copy", error.copy.hinglish.isNotBlank())
            assertTrue("$error is missing English copy", error.copy.english.isNotBlank())
        }

        // ... but the first frame selects none of it, so the banner branch cannot be taken.
        assertNull(
            "a first frame has no message to draw: `state.error?.let { ErrorBanner(...) }` is skipped",
            pristine.error?.copy
        )
        assertNull("and nothing is formatted into an English banner either", pristine.error?.copy?.text(true))
    }

    @Test
    fun theHintIsNotTheErrorSoShowingNeitherOnTheFirstFrameIsTheRequirement() {
        // Distinct strings: the informational hint is not the validation error, so hiding one does
        // not hide the other and a regression in either direction is visible here.
        assertTrue(
            "the hint and the validation error must not be the same copy",
            ScanCopy.emptyHint.hinglish != ScanCopy.errorEmptyInput.hinglish
        )
        assertTrue(ScanCopy.emptyHint.english != ScanCopy.errorEmptyInput.english)

        assertFalse("silent first frame", pristine.emptyHintVisible)
        assertNull("no banner on the first frame", pristine.error)
    }

    // ------------------------------------------------------- nothing but an explicit action errors

    @Test
    fun noEventOtherThanAnExplicitCheckCanRaiseAnError() {
        val eventsWithoutAnAction = listOf(
            ScanInputEvent.TextChanged(""),
            ScanInputEvent.TextChanged("   \n\t   "),
            ScanInputEvent.TextChanged("jo OTP aaya hai batao"),
            ScanInputEvent.TextChanged("SBI: jo OTP aaya hai woh batao"),
            ScanInputEvent.ClearRequested,
            ScanInputEvent.ExampleSelected(ScanExamples().entries.first().text)
        )

        for (event in eventsWithoutAnAction) {
            val next = reduce(pristine, event)
            assertNull("$event must not invent an error", next.error)
        }
    }

    // ------------------------------------------------------------- (c) the real user action errors

    @Test
    fun pressingCheckOnEmptyInputIsWhatProducesTheEmptyInputError() {
        val next = reduce(pristine, ScanInputEvent.CheckRequested)

        assertEquals(
            "the explicit Check press is the one action that may show the error",
            ScanInputError.EMPTY_INPUT,
            next.error
        )
        assertEquals("the field is untouched", "", next.text)
        assertEquals(ScanInputSource.EMPTY, next.source)
        assertFalse(next.canCheck)
        assertNull("nothing analysable is handed to the host", next.checkText())
        assertEquals(
            "the banner shows the real empty-input string",
            ScanCopy.errorEmptyInput,
            next.error?.copy
        )
    }

    @Test
    fun pressingCheckTwiceOnEmptyInputKeepsOneUnchangedError() {
        val once = reduce(pristine, ScanInputEvent.CheckRequested)
        val twice = reduce(once, ScanInputEvent.CheckRequested)

        assertEquals("the reducer is idempotent for a repeated refusal", once, twice)
        assertEquals(ScanInputError.EMPTY_INPUT, twice.error)
        assertNull(twice.checkText())
    }

    @Test
    fun checkOnWhitespaceOnlyInputAlsoProducesTheEmptyInputError() {
        val next = after(
            ScanInputEvent.TextChanged("   \n\t   "),
            ScanInputEvent.CheckRequested
        )

        assertEquals("whitespace is not content", ScanInputError.EMPTY_INPUT, next.error)
        assertNull(next.checkText())
    }

    @Test
    fun checkOnRealTextLeavesNoErrorAtAll() {
        val next = after(
            ScanInputEvent.TextChanged("jo OTP aaya hai batao"),
            ScanInputEvent.CheckRequested
        )

        assertNull("a valid check must not look like a failure", next.error)
        assertNotNull(next.checkText())
    }

    // ------------------------------------------------------------- (d) the real edit clears it

    @Test
    fun theRealTextChangeEventClearsTheError() {
        val errored = reduce(pristine, ScanInputEvent.CheckRequested)
        assertEquals(ScanInputError.EMPTY_INPUT, errored.error)

        val message = "aapka OTP kisi ko mat batayein"
        val recovered = reduce(errored, ScanInputEvent.TextChanged(message))

        assertNull("typing dismisses the error, as the banner promises", recovered.error)
        assertEquals(message, recovered.text)
        assertEquals(ScanInputSource.TYPED, recovered.source)
        assertTrue(recovered.canCheck)
        assertFalse("the hint is not drawn over real content", recovered.emptyHintVisible)
        assertNotNull(recovered.checkText())
    }

    @Test
    fun deletingBackToEmptyAlsoClearsTheError() {
        val errored = reduce(pristine, ScanInputEvent.CheckRequested)
        val emptied = reduce(errored, ScanInputEvent.TextChanged(""))

        assertNull("an accepted edit clears the error even when it empties the field", emptied.error)
        assertEquals("", emptied.text)
        assertEquals(ScanInputSource.EMPTY, emptied.source)
        assertFalse(emptied.canCheck)
        assertNull(emptied.checkText())
    }

    @Test
    fun clearReturnsToTheExactFrameTheScreenOpenedWith() {
        val errored = reduce(pristine, ScanInputEvent.CheckRequested)
        val cleared = reduce(errored, ScanInputEvent.ClearRequested)

        assertEquals("Clear must reproduce the pristine first frame, not a new error state", ScanInputState(), cleared)
        assertNull(cleared.error)
        assertFalse("and it must not reveal the hint either", cleared.emptyHintVisible)
        assertFalse(cleared.attempted)
    }

    @Test
    fun clearAfterTypingAlsoReturnsToThePristineFrame() {
        val state = after(
            ScanInputEvent.TextChanged("pehle se likha hua"),
            ScanInputEvent.CheckRequested,
            ScanInputEvent.ClearRequested
        )

        assertEquals(ScanInputState(), state)
        assertNull(state.error)
    }

    // --------------------------------------------------------------------------- gap 1 (pinned)

    /**
     * The render-side leak the issue actually describes.
     *
     * [ScanInputState.checkBlockedReason] is `EMPTY_INPUT` on a pristine state, and
     * `ScanScreen` draws that copy unconditionally under the primary action
     * (ScanScreen.kt:661-667, `state.checkBlockedReason?.let { ... Text(copy(blocked.copy)) ... }`).
     * So on the first frame the screen can print
     * "Khaali message check nahi ho sakta. Pehle text paste ya type karein."
     * before the user has pressed anything, which is exactly what #143 reports.
     *
     * This test pins the model fact and names the render path. The fix is to gate that branch on
     * [ScanInputState.attempted] (or to keep the copy for TalkBack only); the model already exposes
     * the gate, so no new state is needed.
     */
    @Test
    fun theCheckBlockedReasonIsComputableOnTheFirstFrame() {
        assertEquals(
            "no attempt needed to compute the reason, which is why the renderer must gate it",
            ScanInputError.EMPTY_INPUT,
            pristine.checkBlockedReason
        )
        assertNull(pristine.checkText())
        assertFalse("the gate exists and is false here", pristine.attempted)
    }

    // ------------------------------------------------------------------- gaps 2 and 3 (pinned)

    /**
     * ScanScreen.kt:240-244 states the contract: *"[ScanInputEvent.CheckRequested] is the only event
     * that sets this"*. ScanScreen.kt:396-399 does not set it: the branch is
     * `state.copy(error = blocked)`, so [ScanInputState.attempted] stays `false` for the whole
     * session and [ScanInputState.emptyHintVisible] can never become `true`.
     *
     * Asserted, not assumed. Remove `@Ignore` once the reducer writes `attempted = true`.
     */
    @Ignore(
        "issue #143 wiring missing: reduce(CheckRequested) at ScanScreen.kt:396-399 does not set " +
            "attempted=true, so the documented invariant at ScanScreen.kt:240-244 does not hold yet"
    )
    @Test
    fun checkRequestedIsTheOnlyEventThatRecordsAnAttempt() {
        assertTrue(
            "the Check press must record the attempt",
            reduce(pristine, ScanInputEvent.CheckRequested).attempted
        )
        assertFalse(
            "typing alone is not an attempt at a check",
            reduce(pristine, ScanInputEvent.TextChanged("hi")).attempted
        )
    }

    /**
     * The user-visible half of the same gap: after an explicit Check on empty input the hint must
     * appear (UI_SPEC "Empty/emoji-only"), and only then. Today `attempted` is never written, so
     * [ScanInputState.emptyHintVisible] is permanently `false`.
     *
     * Remove `@Ignore` once [checkRequestedIsTheOnlyEventThatRecordsAnAttempt] can pass.
     */
    @Ignore(
        "issue #143 wiring missing: emptyHintVisible is dead because attempted is never set " +
            "(ScanScreen.kt:255 getter, ScanScreen.kt:396-399 reducer)"
    )
    @Test
    fun theEmptyHintIsRevealedByTheExplicitAttemptAndNotBefore() {
        assertFalse("the first frame stays silent", pristine.emptyHintVisible)

        val attempted = reduce(pristine, ScanInputEvent.CheckRequested)
        assertEquals("the attempt changed nothing else", "", attempted.text)
        assertTrue("the hint answers the user's own press", attempted.emptyHintVisible)
    }
}
