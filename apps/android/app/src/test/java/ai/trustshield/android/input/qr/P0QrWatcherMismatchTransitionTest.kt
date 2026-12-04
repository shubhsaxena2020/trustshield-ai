package ai.trustshield.android.input.qr

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * P0 / issue #144 — QR Guard **registration -> tamper** transition, and the evidence it surfaces.
 *
 * Issue #144: after the shopkeeper confirms a payee the watcher must actually watch, and a repeated
 * decode of a *different* `pa` must reach `Tampered` with evidence that names the destination that was
 * really seen. `docs/android/HEAD_DIRECTIVE_*.md` and `docs/android/BEHAVIOR_SPEC.md`
 * ("QR and payment semantics") fix the rules asserted here:
 *
 *  - **Three consecutive VALID decoded mismatches** cause the warning. One or two do not.
 *  - The evidence is the observed difference between the registered `pa` and the decoded `pa` — quoted
 *    in masked form (`du***@okaxis` vs `de***@ybl`), never a raw VPA.
 *  - `pn` is a **spoofable label** and is never evidence: the substituted sticker below copies the
 *    merchant's display name verbatim, and the alert still fires because only `pa` is compared.
 *  - No decode / glare **pauses** the counter; it neither increments nor clears it.
 *  - The warning must not invent anything: no amount taken from the payload, no payee history, no
 *    settlement/completion claim and no accusation against a person. Settlement can only be confirmed
 *    from the bank SMS / UPI app history, which is why [QrGuardCopy.SETTLEMENT_REMINDER] exists and why
 *    this file asserts the tamper text makes no such claim.
 *
 * Everything here is the shipped code: a real [SaltedPayeeRegistry] (HMAC-SHA256, synthetic salt), a
 * real [QrWatcher], and a [PayeeExtractor] bound to the real [UpiQrParser] exactly as
 * `SimulatedQrFixtures.payeeExtractor()` binds it at integration — so the `pa` the watcher compares is
 * the `pa` that was really decoded from the payload string.
 *
 * Pure JVM: no `android.*` type, no camera, no network, no wall clock, no randomness. All payees and
 * payloads are synthetic (`dukaan.demo@okaxis`, `demo.payee@ybl`, `refund.help@okicici`) — invented local
 * parts, no real shop, no phone number, no OTP, no PIN, and an amount that exists only inside the
 * payload to prove the alert does not quote it.
 */
class P0QrWatcherMismatchTransitionTest {

    // ------------------------------------------------------------------ synthetic fixtures

    /** The payee the shop registers: its own UPI id on the real QR. */
    private val merchantPa = "dukaan.demo@okaxis"

    /** The substituted sticker's payee: different local part **and** different handle. */
    private val stickerPa = "demo.payee@ybl"

    /** A second foreign payee, used to prove the evidence quotes the *latest* observed destination. */
    private val secondForeignPa = "refund.help@okicici"

    /** `pn` copied onto the sticker so the spoofed label cannot be what triggers the alert. */
    private val displayName = "Sharma Kirana Demo"

    /** Amounts that live only inside the payload strings; the alert must never quote them. */
    private val payloadAmount = "2500.00"
    private val payloadAmountGrouped = "2,500"

    /** Synthetic, fixed salt: repeatable, and obviously not a keystore secret. */
    private val salt = ByteArray(32) { index -> (0x21 + index).toByte() }

    private class TestClock(var now: Long = 0L) {
        fun read(): Long = now
    }

    /**
     * The integration binding from [PayeeExtractor]'s KDoc, reduced to `pa`.
     *
     * Missing or malformed `pa` yields `null` (the watcher's unreadable path), so a broken read can never
     * be turned into a false tamper alarm.
     */
    private val extractor = PayeeExtractor { payload ->
        val parsed = UpiQrParser.parse(payload)
        val pa = parsed.payeeVpa
        when {
            parsed.kind != QrPayloadKind.UPI -> null
            parsed.hasFlag(UpiFlag.MISSING_PAYEE) -> null
            parsed.hasFlag(UpiFlag.MALFORMED_PAYEE) -> null
            pa.isNullOrBlank() -> null
            else -> pa
        }
    }

    /** The merchant's own QR. No amount: a legitimate stand QR would not carry one. */
    private fun merchantPayload(): String =
        "upi://pay?pa=$merchantPa&pn=Sharma+Kirana+Demo&cu=INR&tn=QR+Guard+Demo"

    /**
     * The sticker: a structurally perfect `upi://pay` that copies the merchant's `pn`, asks for a
     * prefilled amount, and points `pa` somewhere else. The tamper is in `pa` only.
     */
    private fun stickerPayload(pa: String = stickerPa): String =
        "upi://pay?pa=$pa&pn=Sharma+Kirana+Demo&am=$payloadAmount&cu=INR&tn=Bill+payment"

    private fun newWatcher(clock: TestClock, vararg registered: String): QrWatcher {
        val registry = SaltedPayeeRegistry(salt.copyOf())
        registered.forEach { registry.register(it) }
        return QrWatcher(extractor, registry, clock::read)
    }

    /** REGISTERED -> WATCH through the production gate, then three sticker frames: returns each status. */
    private fun registrationThenThreeMismatches(clock: TestClock): List<QrWatcherStatus> {
        val watcher = newWatcher(clock)
        clock.now = 1_000
        watcher.registerPayee(merchantPa)
        return (1..3).map { iteration ->
            clock.now = 1_000L + iteration * 1_000L
            watcher.observeDecoded(stickerPayload())
        }
    }

    // ---------------------------------------------------------- the three-consecutive rule

    @Test
    fun registrationThenTamperFlowWarnsOnTheThirdConsecutiveMismatchOnly() {
        val clock = TestClock()
        val watcher = newWatcher(clock)

        // A fresh stand: nothing registered yet.
        assertEquals(QrGuardState.Setup, watcher.currentState)

        // Registration through the shipped gate (the #144 "confirm the payee, then watch" step).
        clock.now = 1_000
        val registered = watcher.registerPayee(merchantPa)
        assertEquals(QrGuardState.Watching, registered.state)
        assertEquals(QrAlertLevel.None, registered.alertLevel)
        assertEquals(1, registered.registeredCount)
        assertEquals(0, registered.consecutiveMismatches)

        // The merchant's own QR keeps the watcher green and adds no evidence.
        clock.now = 2_000
        val matching = watcher.observeDecoded(merchantPayload())
        assertEquals(QrGuardState.Watching, matching.state)
        assertEquals(0, matching.consecutiveMismatches)
        assertEquals(QrGuardCopy.WATCHING, matching.message)
        assertNull(matching.lastMismatchMasked)

        // Mismatch 1 of 3: a soft watch only — not a tamper warning, and no destination evidence yet.
        clock.now = 3_000
        val first = watcher.observeDecoded(stickerPayload())
        assertEquals(1, first.consecutiveMismatches)
        assertEquals(QrGuardState.Watching, first.state)
        assertEquals(QrAlertLevel.Watch, first.alertLevel)
        assertNotEquals(QrGuardState.Tampered, first.state)
        assertNotEquals(QrAlertLevel.Tamper, first.alertLevel)
        assertEquals(QrGuardCopy.WATCH_MISMATCH, first.message)

        // Mismatch 2 of 3: still below the limit, still no tamper warning.
        clock.now = 4_000
        val second = watcher.observeDecoded(stickerPayload())
        assertEquals(2, second.consecutiveMismatches)
        assertEquals(QrGuardState.Watching, second.state)
        assertEquals(QrAlertLevel.Watch, second.alertLevel)
        assertNotEquals(QrGuardState.Tampered, second.state)
        assertEquals(QrGuardCopy.WATCH_MISMATCH, second.message)

        // Mismatch 3 of 3: the warning, and the evidence line.
        clock.now = 5_000
        val third = watcher.observeDecoded(stickerPayload())
        assertEquals(3, third.consecutiveMismatches)
        assertEquals(QrGuardState.Tampered, third.state)
        assertEquals(QrAlertLevel.Tamper, third.alertLevel)
        assertNotEquals(QrGuardCopy.WATCH_MISMATCH, third.message)
    }

    @Test
    fun aValidMatchAfterTwoMismatchesClearsTheCountAndNeverWarns() {
        val clock = TestClock()
        val watcher = newWatcher(clock)
        clock.now = 1_000
        watcher.registerPayee(merchantPa)

        clock.now = 2_000
        watcher.observeDecoded(stickerPayload())
        clock.now = 3_000
        assertEquals(2, watcher.observeDecoded(stickerPayload()).consecutiveMismatches)

        // The real QR comes back into view: the streak is broken, so nothing accumulated is "evidence".
        clock.now = 4_000
        val matched = watcher.observeDecoded(merchantPayload())
        assertEquals(QrGuardState.Watching, matched.state)
        assertEquals(0, matched.consecutiveMismatches)
        assertEquals(QrAlertLevel.None, matched.alertLevel)
        assertNull(matched.lastMismatchMasked)
        assertEquals(QrGuardCopy.WATCHING, matched.message)

        // Two fresh mismatches are still below the limit: the streak really restarted.
        clock.now = 5_000
        watcher.observeDecoded(stickerPayload())
        clock.now = 6_000
        val stillWatching = watcher.observeDecoded(stickerPayload())
        assertEquals(2, stillWatching.consecutiveMismatches)
        assertEquals(QrGuardState.Watching, stillWatching.state)
        assertNotEquals(QrAlertLevel.Tamper, stillWatching.alertLevel)
    }

    @Test
    fun noDecodeFramesPauseTheCounterAndNeverProduceEvidence() {
        val clock = TestClock()
        val watcher = newWatcher(clock)
        clock.now = 1_000
        watcher.registerPayee(merchantPa)

        clock.now = 2_000
        watcher.observeDecoded(stickerPayload()) // 1
        clock.now = 3_000
        assertEquals(1, watcher.observeUnreadable().consecutiveMismatches) // glare: paused, not counted
        clock.now = 4_000
        assertEquals(2, watcher.observeDecoded(stickerPayload()).consecutiveMismatches) // 2

        // A frame that decoded but carries no trustworthy payee is unreadable for the watcher.
        clock.now = 5_000
        val noPayee = watcher.observeDecoded("upi://pay?pn=Sharma+Kirana+Demo&cu=INR&am=$payloadAmount")
        assertEquals(2, noPayee.consecutiveMismatches)
        assertEquals(QrGuardState.Watching, noPayee.state)
        assertNotEquals(QrAlertLevel.Tamper, noPayee.alertLevel)
        assertFalse(noPayee.message.contains(PayeeMasking.mask(merchantPa)))
        assertFalse(noPayee.message.contains(PayeeMasking.mask(stickerPa)))

        // Only the third VALID mismatch, after the pause, raises the warning.
        clock.now = 6_000
        val tampered = watcher.observeDecoded(stickerPayload())
        assertEquals(QrGuardState.Tampered, tampered.state)
        assertEquals(3, tampered.consecutiveMismatches)
    }

    // ------------------------------------------------ the evidence is the real changed destination

    @Test
    fun warningQuotesTheRegisteredAndTheActuallyDecodedDestinationAndNothingElse() {
        val clock = TestClock()
        val watcher = newWatcher(clock)
        clock.now = 1_000
        watcher.registerPayee(merchantPa)

        // Ground the evidence in the real parse: the `pa` the watcher compares is the one in the string.
        val parsed = UpiQrParser.parse(stickerPayload())
        assertEquals(QrPayloadKind.UPI, parsed.kind)
        assertEquals(stickerPa, parsed.payeeVpa)
        assertEquals(displayName, parsed.payeeName) // spoofed label: identical to the merchant's
        assertEquals(payloadAmount, parsed.amount) // the payload really does ask for money
        assertTrue(parsed.hasFlag(UpiFlag.PREFILLED_AMOUNT))

        // The decoded destination genuinely differs from the registered one, and the masks differ too,
        // so the two quoted strings cannot be the same mask printed twice.
        assertNotEquals(merchantPa, parsed.payeeVpa)
        assertFalse(SaltedPayeeRegistry(salt.copyOf()).let { it.register(merchantPa); it.matches(stickerPa) })
        val expectedMask = PayeeMasking.mask(merchantPa)
        val observedMask = PayeeMasking.mask(stickerPa!!)
        assertEquals("du***@okaxis", expectedMask)
        assertEquals("de***@ybl", observedMask)
        assertNotEquals(expectedMask, observedMask)

        // Two mismatches: no destination is quoted yet.
        clock.now = 2_000
        val early = watcher.observeDecoded(stickerPayload())
        assertFalse(early.message.contains(expectedMask))
        assertFalse(early.message.contains(observedMask))

        // Third: the warning names both sides, in the shipped wording, and adds nothing of its own.
        clock.now = 3_000
        watcher.observeDecoded(stickerPayload())
        clock.now = 4_000
        val tampered = watcher.observeDecoded(stickerPayload())
        assertEquals(QrGuardState.Tampered, tampered.state)
        assertEquals(observedMask, tampered.lastMismatchMasked)

        assertEquals(
            QrGuardCopy.TAMPERED + " " +
                QrGuardCopy.tamperDetail(listOf(expectedMask), observedMask),
            tampered.message,
        )
        assertTrue(tampered.message.contains("Expected $expectedMask"))
        assertTrue(tampered.message.contains("mila $observedMask"))
        assertEquals(QrGuardCopy.TAMPERED, QrGuardCopy.TAMPERED)
        assertTrue(tampered.message.startsWith(QrGuardCopy.TAMPERED))

        // Masked evidence only: neither the raw registered nor the raw observed VPA is echoed, and the
        // spoofed `pn` is never quoted (it is a label, not evidence).
        assertFalse(tampered.message.contains(merchantPa))
        assertFalse(tampered.message.contains(stickerPa))
        assertFalse(tampered.message.contains("dukaan.demo"))
        assertFalse(tampered.message.contains("demo.payee"))
        assertFalse(tampered.message.contains(displayName))
        assertFalse(tampered.toString().contains(stickerPa))
    }

    @Test
    fun evidenceNamesTheLatestObservedDestinationNotAnEarlierForeignOne() {
        val clock = TestClock()
        val watcher = newWatcher(clock)
        clock.now = 1_000
        watcher.registerPayee(merchantPa)

        clock.now = 2_000
        watcher.observeDecoded(stickerPayload(stickerPa))
        clock.now = 3_000
        watcher.observeDecoded(stickerPayload(stickerPa))
        clock.now = 4_000
        val tampered = watcher.observeDecoded(stickerPayload(secondForeignPa))

        assertEquals(QrGuardState.Tampered, tampered.state)
        assertEquals(3, tampered.consecutiveMismatches)

        val expectedMask = PayeeMasking.mask(merchantPa)
        val latestMask = PayeeMasking.mask(secondForeignPa)
        assertEquals("re***@okicici", latestMask)
        assertEquals(latestMask, tampered.lastMismatchMasked)
        assertTrue(tampered.message.contains("mila $latestMask"))

        // The evidence is the frame that crossed the limit, not a stale earlier sighting.
        assertFalse(tampered.message.contains(PayeeMasking.mask(stickerPa)))
        assertEquals(
            QrGuardCopy.TAMPERED + " " + QrGuardCopy.tamperDetail(listOf(expectedMask), latestMask),
            tampered.message,
        )
    }

    @Test
    fun warningInventsNoAmountNoSettlementAndNoAccusation() {
        val clock = TestClock()
        val tampered = registrationThenThreeMismatches(clock).last()
        assertEquals(QrGuardState.Tampered, tampered.state)

        val evidence = tampered.message
        assertTrue(evidence.isNotEmpty())

        // --- no amount: the payload asked for money, the alert must not repeat it -------------------
        assertFalse(evidence.contains(payloadAmount))
        assertFalse(evidence.contains(payloadAmountGrouped))
        assertFalse(evidence.contains("2500"))
        for (marker in listOf("₹", "Rs", "rs.", "INR", "rupees", "rupaye")) {
            assertFalse("alert must not quote an amount marker <$marker>: $evidence", evidence.contains(marker))
        }
        assertFalse(Regex("""\d""").containsMatchIn(evidence))
        assertFalse(evidence.contains("Bill+payment"))
        assertFalse(evidence.contains("Bill payment"))

        // --- no settlement or completion claim ------------------------------------------------------
        for (marker in listOf(
            "settle",
            "settled",
            "success",
            "successful",
            "credited",
            "confirmed",
            "confirmation",
            "ho gaya",
            "aa gaya",
            "paisa bhej",
            "transfer ho",
            "ho chuka",
        )) {
            assertFalse("alert must not claim settlement <$marker>: $evidence", evidence.contains(marker))
        }

        // It states the honest limit instead: do not pay, go and verify with the shopkeeper.
        assertTrue(evidence.contains("Payment mat karein"))

        // --- no accusation against a person ---------------------------------------------------------
        for (marker in listOf(
            "chor",
            "fraud",
            "scam",
            "thief",
            "hacker",
            "criminal",
            "dhokha",
            "galat aadmi",
            "attacker",
            "cyber",
            "police",
        )) {
            assertFalse("alert must not accuse <$marker>: $evidence", evidence.contains(marker))
        }

        // --- the confirmation line the UI must show, unchanged -------------------------------------
        assertEquals(
            "Pakka confirmation sirf aapke bank SMS ya UPI app ki history mein milega.",
            QrGuardCopy.SETTLEMENT_REMINDER,
        )
        assertTrue(QrGuardCopy.SETTLEMENT_REMINDER.contains("bank SMS"))
        assertTrue(QrGuardCopy.SETTLEMENT_REMINDER.contains("history"))
        assertFalse(QrGuardCopy.SETTLEMENT_REMINDER.contains("payment ho gaya"))
    }
}
