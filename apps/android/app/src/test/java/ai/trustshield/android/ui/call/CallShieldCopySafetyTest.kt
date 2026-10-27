package ai.trustshield.android.ui.call

import ai.trustshield.android.data.preferences.AppLanguage
import ai.trustshield.android.ui.theme.ToneCopy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * P4 / Lane A - copy-safety gate for the Call Shield strings.
 *
 * The detection tests prove *what* the engine decides; this file proves what the screen is allowed
 * to say about it, because the two can drift apart. Nothing here needs a device or Compose: the copy
 * object is plain Kotlin, so the shipped strings are read exactly as the screens read them.
 *
 * Asserted, in the order UI_SPEC "Copy and states" asks for it:
 *  - every `Unable to Verify` body states what failed *and* the safest next step;
 *  - a single weak stage (WATCH/NONE) no longer borrows the confirmed-pattern warning, so a claimed
 *    bank/police role alone cannot read like an accusation;
 *  - CAUTION/HIGH/CRITICAL still name ending the call, an official number and 1930;
 *  - no string claims absolute safety ("100% safe") or names the caller a criminal;
 *  - every string the alert surfaces has Devanagari Hindi copy, not an English fallback.
 *
 * Fixtures are the copy object itself - no model output, no new accuracy claim.
 */
class CallShieldCopySafetyTest {

    private fun hasDevanagari(text: String): Boolean = text.any { it in '\u0900'..'\u097F' }

    /** The reasons that mean "something was heard but it could not be confirmed". */
    private val heardButUnverified = listOf(
        UnableToVerifyReason.UNREADABLE_AUDIO,
        UnableToVerifyReason.UNSUPPORTED_LANGUAGE
    )

    private val allUnableToVerifyReasons = listOf(
        UnableToVerifyReason.UNREADABLE_AUDIO,
        UnableToVerifyReason.UNSUPPORTED_LANGUAGE,
        UnableToVerifyReason.MIC_UNAVAILABLE,
        UnableToVerifyReason.RECOGNIZER_UNAVAILABLE
    )

    private fun unableToVerifyCopy(): List<ToneCopy> =
        allUnableToVerifyReasons.map { CallShieldCopy.unableToVerifyBody(it) }

    /** Everything the warning banner or the degraded-state card can put in front of a user. */
    private fun surfacedCopy(): List<ToneCopy> = listOf(
        CallShieldCopy.subtitle,
        CallShieldCopy.honestyNote,
        CallShieldCopy.micNoSpeechYet,
        CallShieldCopy.consentBody(RecognitionDisclosure.NOT_CHECKED),
        CallShieldCopy.warningCaution,
        CallShieldCopy.warningHigh,
        CallShieldCopy.warningCritical,
        CallShieldCopy.warningWatch,
        CallShieldCopy.noAccusation,
        CallShieldCopy.lowConfidenceBody,
        CallShieldCopy.retry,
        CallShieldCopy.unableToVerifyTitle,
        CallShieldCopy.permissionDeniedBody,
        CallShieldCopy.recognizerUnavailableBody,
        CallShieldCopy.digitalArrestAlert,
        CallShieldCopy.clearTranscriptHint,
        CallShieldCopy.whyStages
    ) + unableToVerifyCopy()

    // ---- Unable to Verify: what failed + the safest next step -----------------------------------

    @Test
    fun `every unable to verify body says what failed and what to do next`() {
        val failureCues = listOf("could not", "cannot", "is not available")
        val nextStepCues = listOf(
            "official number", "verify", "transcript", "repeat", "grant permission", "staged demo"
        )
        allUnableToVerifyReasons.forEach { reason ->
            val copy = CallShieldCopy.unableToVerifyBody(reason)
            assertTrue("$reason needs Hinglish body", copy.hinglish.isNotBlank())
            assertTrue("$reason needs English body", copy.english.isNotBlank())

            val english = copy.english.lowercase()
            assertTrue(
                "$reason must state what failed, was: ${copy.english}",
                failureCues.any { english.contains(it) }
            )
            assertTrue(
                "$reason must state the safest next step, was: ${copy.english}",
                nextStepCues.any { english.contains(it) }
            )
            assertTrue(
                "$reason Hinglish must state what failed, was: ${copy.hinglish}",
                copy.hinglish.contains("nahi")
            )
        }
    }

    @Test
    fun `unverified speech tells the user to withhold OTP and money until it is confirmed`() {
        heardButUnverified.forEach { reason ->
            val copy = CallShieldCopy.unableToVerifyBody(reason)
            val english = copy.english.lowercase()
            assertTrue("$reason must warn about OTP: ${copy.english}", english.contains("otp"))
            assertTrue(
                "$reason must warn about money: ${copy.english}",
                english.contains("money") || english.contains("send")
            )
            assertTrue(
                "$reason Hinglish must warn about OTP: ${copy.hinglish}",
                copy.hinglish.contains("OTP")
            )
        }
    }

    // ---- one weak stage is not a pattern --------------------------------------------------------

    @Test
    fun `a single weak stage does not borrow the confirmed pattern warning`() {
        val watch = CallShieldCopy.warning(AlertSeverity.WATCH)
        val none = CallShieldCopy.warning(AlertSeverity.NONE)
        val caution = CallShieldCopy.warning(AlertSeverity.CAUTION)

        assertEquals("NONE and WATCH share the weakest copy", watch, none)
        assertNotEquals(
            "WATCH must not reuse the CAUTION text - one claimed role is not a scam pattern",
            caution.english, watch.english
        )
        assertNotEquals(caution.hinglish, watch.hinglish)

        val watchText = (watch.hinglish + " " + watch.english).lowercase()
        assertFalse(
            "WATCH must not say a scam pattern was matched: $watchText",
            watchText.contains("pattern mila") || watchText.contains("matches a digital-arrest")
        )
        assertFalse(
            "WATCH must not call the other side a scammer: $watchText",
            watchText.contains("scammer") || watchText.contains("thief")
        )
        assertTrue(
            "WATCH still gives the safe step (official number): $watchText",
            watchText.contains("official number")
        )
        assertTrue(
            "WATCH still warns about OTP and money: $watchText",
            watchText.contains("otp") && watchText.contains("paise")
        )
    }

    @Test
    fun `strong warnings keep ending the call, the official number and 1930`() {
        listOf(AlertSeverity.CAUTION, AlertSeverity.HIGH, AlertSeverity.CRITICAL).forEach { severity ->
            val copy = CallShieldCopy.warning(severity)
            listOf(copy.hinglish, copy.english).forEach { text ->
                val t = text.lowercase()
                assertTrue("$severity must name 1930: $text", t.contains("1930"))
                assertTrue("$severity must say official: $text", t.contains("official"))
                assertTrue(
                    "$severity must say end the call: $text",
                    t.contains("kaat") || t.contains("end the call")
                )
            }
        }
    }

    // ---- no absolute claim, no accusation --------------------------------------------------------

    @Test
    fun `no surfaced string claims absolute safety or names a criminal`() {
        val forbidden = listOf(
            "100% safe", "100% surakshit", "completely safe", "bilkul safe",
            "confirmed scam", "pakka scam", "chor hai", "thief", "criminal hai"
        )
        surfacedCopy().forEach { copy ->
            listOf(copy.hinglish, copy.english, copy.hindi).forEach { text ->
                val lower = text.lowercase()
                forbidden.forEach { bad ->
                    assertFalse("copy must not contain '$bad': $text", lower.contains(bad))
                }
            }
        }
    }

    @Test
    fun `the alert still says it is about words, not about a person`() {
        assertTrue(
            "the alert must state it does not accuse anyone",
            CallShieldCopy.noAccusation.hinglish.contains("ilzaam") ||
                CallShieldCopy.noAccusation.english.contains("does not accuse")
        )
    }

    // ---- Hindi is real Hindi, not an English fallback --------------------------------------------

    @Test
    fun `every surfaced string has Devanagari Hindi copy`() {
        surfacedCopy().forEach { copy ->
            assertTrue(
                "missing Hindi (English fallback) for: ${copy.english}",
                hasDevanagari(copy.hindi)
            )
        }
    }

    @Test
    fun `Hindi selection returns the Devanagari variant`() {
        val copy = CallShieldCopy.warning(AlertSeverity.WATCH)
        assertEquals(copy.hindi, copy.forLanguage(AppLanguage.HINDI))
        assertTrue(hasDevanagari(copy.forLanguage(AppLanguage.HINDI)))
        assertEquals(copy.hinglish, copy.forLanguage(AppLanguage.HINGLISH))
        assertEquals(copy.english, copy.forLanguage(AppLanguage.ENGLISH))
    }

    // ---- labels ----------------------------------------------------------------------------------

    @Test
    fun `the retry label is spelled correctly`() {
        assertEquals("Dobara sunein", CallShieldCopy.retry.hinglish)
        assertFalse(
            "the old typo 'sunnein' must not come back",
            CallShieldCopy.retry.hinglish.contains("sunnein")
        )
    }
}
