package ai.trustshield.android.input.qr

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * P0-144 / issue #144 — QR Guard "live registration, then match" transition.
 *
 * Scope: the **match** half of the flow the issue describes. A payee is registered live through the
 * production SETUP gate ([QrWatcher.registerPayee], the only public path that installs a payee), then
 * decoded frames whose verified `pa` equals that identity are fed in. Every such frame must produce
 * `Watching` / [QrAlertLevel.None] / `consecutiveMismatches == 0` and must emit **no** tamper or
 * "watch" evidence: no `lastMismatchMasked`, no [QrGuardCopy.TAMPERED] copy, no [QrGuardCopy.WATCH_MISMATCH]
 * copy, no `Expected …` detail. The mismatch -> `Tampered` half is owned by `QrWatcherTest` and by the
 * adversarial mismatch tests; this file does not re-assert it, it only proves a match never drifts there.
 *
 * Rules under test come from `docs/android/BEHAVIOR_SPEC.md` ("QR and payment semantics"):
 *  - the comparison is `pa` against the locally registered payees, so a matching `pa` is the match state;
 *  - `pn` is a **potentially spoofable label**, never the thing that decides the verdict;
 *  - only a *valid decoded* frame counts, and a match resets the counter to zero;
 *  - three consecutive valid mismatches are what raise a warning, so matching frames must never
 *    accumulate toward that limit no matter how many arrive.
 *
 * The extractor here is the shipped integration binding ([SimulatedQrFixtures.payeeExtractor], the same
 * object `QrGuardHost` binds), which runs the real [UpiQrParser] and maps a missing / malformed / non-UPI
 * `pa` to `null`. No hand-rolled parsing, so the test exercises the production decode-to-`pa` path.
 *
 * Pure JVM, JUnit4, no `android.*`, no network, no wall clock: time comes only from the injected
 * [TestClock] and every payload is a synthetic `upi://pay` string. Deterministic by construction.
 */
class P0QrWatcherMatchTransitionTest {

    /** Synthetic registered identity: an invented local part, no real shop, no phone number. */
    private val merchant: String = SimulatedQrFixtures.MERCHANT_PAYEE

    /** Fixed demo salt, 32 bytes. Test-only; the shipped app must use a keystore-backed salt. */
    private fun newRegistry(): PayeeRegistry =
        SaltedPayeeRegistry(ByteArray(32) { index -> (0x21 + index).toByte() })

    /** Test clock: the watcher reads this and nothing else, so every offset below is exact. */
    private class TestClock(var now: Long = 0L) {
        fun read(): Long = now
    }

    /** The production binding, not a stub: real `UpiQrParser` under the watcher's extractor seam. */
    private val extractor: PayeeExtractor = SimulatedQrFixtures.payeeExtractor()

    private fun watcher(
        clock: TestClock,
        policy: QrWatcherPolicy = QrWatcherPolicy(),
    ): QrWatcher = QrWatcher(extractor, newRegistry(), clock::read, policy)

    private fun payloadFor(pa: String, pn: String?): String {
        val name = if (pn == null) "" else "&pn=$pn"
        return "upi://pay?pa=$pa$name&cu=INR&tn=QR+Guard+Test"
    }

    /**
     * The whole acceptance criterion for a matching frame, asserted on the projected status only —
     * [QrWatcherStatus] is the evidence object this layer emits, so "no evidence emitted" means every
     * field of it is the neutral/match value.
     */
    private fun assertMatchEvidence(status: QrWatcherStatus) {
        assertEquals(QrGuardState.Watching, status.state)
        assertEquals(QrAlertLevel.None, status.alertLevel)
        assertEquals(0, status.consecutiveMismatches)
        assertNull(status.lastMismatchMasked)
        assertEquals(QrGuardCopy.WATCHING, status.message)
        // No tamper and no "watch" copy — including the `Expected …, mila …` tamper detail.
        assertFalse(status.message.contains(QrGuardCopy.TAMPERED))
        assertFalse(status.message.contains(QrGuardCopy.WATCH_MISMATCH))
        assertFalse(status.message.contains(QrGuardCopy.OCCLUDED))
        assertFalse(status.message.contains("Expected"))
        assertFalse(status.toString().contains(QrGuardCopy.TAMPERED))
        assertFalse(status.toString().contains(QrGuardCopy.WATCH_MISMATCH))
    }

    // ------------------------------------------------------- live registration, then match

    @Test
    fun liveRegistrationThenMatchingFramesProduceTheMatchStateAndNoWarningEvidence() {
        val clock = TestClock()
        val watcher = watcher(clock)

        // SETUP: nothing registered yet, so nothing can match.
        assertEquals(QrGuardState.Setup, watcher.currentState)

        clock.now = 1_000
        val registered = watcher.registerPayee(merchant)
        assertEquals(QrGuardState.Watching, registered.state)
        assertEquals(1, registered.registeredCount)
        assertEquals(1_000L, registered.lastValidDecodeAt)
        assertEquals(0, registered.consecutiveMismatches)
        assertNull(registered.lastMismatchMasked)
        assertEquals(QrAlertLevel.None, registered.alertLevel)
        assertEquals(QrGuardCopy.WATCHING, registered.message)

        // Three clean decodes of the shop's own QR: frame-count is already at the mismatch limit,
        // which is exactly why they must never count.
        val frames = listOf(
            SimulatedQrFixtures.merchantQr(),
            payloadFor(merchant, pn = "Sharma+Kirana+Demo"),
            payloadFor(merchant, pn = null),
        )
        frames.forEachIndexed { index, frame ->
            clock.now = 1_000L + (index + 1) * FRAME_INTERVAL_MS
            val status = watcher.observeDecoded(frame)

            // Full-value equality: state, alert, counter, registry size, decode time, mask, message.
            assertEquals(
                QrWatcherStatus(
                    state = QrGuardState.Watching,
                    alertLevel = QrAlertLevel.None,
                    consecutiveMismatches = 0,
                    registeredCount = 1,
                    lastValidDecodeAt = clock.now,
                    lastMismatchMasked = null,
                    message = QrGuardCopy.WATCHING,
                ),
                status,
            )
            assertMatchEvidence(status)
        }

        assertEquals(QrGuardState.Watching, watcher.currentState)
        assertEquals(QrGuardState.Watching, watcher.status().state)
        assertEquals(0, watcher.status().consecutiveMismatches)
    }

    @Test
    fun manyMatchingFramesWithGlareBetweenThemNeverAccumulateTowardTheLimit() {
        val clock = TestClock()
        val watcher = watcher(clock) // default policy: three consecutive valid mismatches raise Tampered

        clock.now = 1_000
        watcher.registerPayee(merchant)
        val qr = SimulatedQrFixtures.merchantQr()

        var at = 1_000L
        repeat(ROUNDS) {
            at += FRAME_INTERVAL_MS
            clock.now = at
            assertMatchEvidence(watcher.observeDecoded(qr))

            // A glare / covered frame: pauses the counter, never increments it, never resets the
            // match verdict either. (BEHAVIOR_SPEC: no decode never means tampered.)
            at += FRAME_INTERVAL_MS
            clock.now = at
            val glare = watcher.observeUnreadable()
            assertEquals(QrGuardState.Watching, glare.state)
            assertEquals(QrAlertLevel.None, glare.alertLevel)
            assertEquals(0, glare.consecutiveMismatches)
            assertNull(glare.lastMismatchMasked)
        }

        // 6 matches + 6 glare frames: well past mismatchLimit, still not a single counted mismatch.
        assertEquals(QrGuardState.Watching, watcher.currentState)
        val final = watcher.status()
        assertMatchEvidence(final)
        assertEquals(1, final.registeredCount)
    }

    @Test
    fun theSpoofablePnLabelIsNotComparedSoTheMatchVerdictSurvivesALabelChange() {
        val clock = TestClock()
        val watcher = watcher(clock)

        clock.now = 1_000
        watcher.registerPayee(merchant)

        // Same `pa`, three different `pn` labels — including one that is not the shop's name at all.
        val labels = listOf(
            "Sharma+Kirana+Demo",
            "Aapka+Bank+Adhikari",
            "",
        )
        labels.forEachIndexed { index, label ->
            clock.now = 2_000L + (index + 1) * FRAME_INTERVAL_MS
            val status = watcher.observeDecoded(payloadFor(merchant, pn = label.ifEmpty { null }))
            assertMatchEvidence(status)
        }

        // Only `pa` decides: a foreign label on the registered payee is still a match, and a frame
        // carrying the shop's label under another `pa` is the mismatch path (owned by other tests).
        assertEquals(QrGuardState.Watching, watcher.currentState)
    }

    @Test
    fun anEquivalentlyEncodedPaStillResolvesToTheRegisteredIdentity() {
        val clock = TestClock()
        val watcher = watcher(clock)

        // Percent-encoded `@` and an upper-case scheme decode to the same identity the shop registered.
        val encoded = "UPI://pay?pa=dukaan.demo%40okaxis&pn=Sharma+Kirana+Demo&cu=INR"
        assertEquals(merchant, extractor.extract(encoded))

        clock.now = 1_000
        watcher.registerPayee(merchant)

        clock.now = 2_000
        assertMatchEvidence(watcher.observeDecoded(encoded))
        clock.now = 3_000
        assertMatchEvidence(watcher.observeDecoded(SimulatedQrFixtures.merchantQr()))
    }

    private companion object {
        /** Deterministic frame spacing; keeps every run inside the five-minute occlusion budget. */
        const val FRAME_INTERVAL_MS = 500L

        /** Enough alternating frames to pass `mismatchLimit` several times over. */
        const val ROUNDS = 6
    }
}
