package com.trustshield.android.payment

import ai.trustshield.android.core.payment.PaymentAdvisoryEngine
import ai.trustshield.android.core.payment.PaymentAdvisoryInput
import ai.trustshield.android.core.payment.PaymentAdvisoryVerdict
import ai.trustshield.android.core.payment.PaymentFields
import ai.trustshield.android.core.payment.PaymentHintKind
import ai.trustshield.android.core.payment.PaymentHintSeverity
import ai.trustshield.android.core.payment.PaymentStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Deterministic adversarial properties for the pure JVM advisory engine. */
class PaymentAdvisoryPropertyTest {
    private val engine = PaymentAdvisoryEngine()

    @Test
    fun `bounded arbitrary fields never throw and preserve output invariants`() {
        val texts = listOf("", "abhi", "x".repeat(4_100), "💸@".repeat(100), "Rs -999999999999999999")
        val amounts = listOf(null, Long.MIN_VALUE, -1L, 0L, 1L, 199_999L, 200_000L, 500_000L, Long.MAX_VALUE)
        val timestamps = listOf(null, Long.MIN_VALUE, -1L, 0L, 1L, 10L * 60_000L, Long.MAX_VALUE)
        val ids = listOf("", "x@y", "user@example", "a".repeat(500) + "@okaxis", "💸@x")
        for ((index, text) in texts.withIndex()) {
            for (amount in amounts) for (timestamp in timestamps) for (upi in ids) {
                val fields = PaymentFields(
                    amountMinor = amount, payeeUpi = upi, payeeName = if (index % 2 == 0) "Merchant" else "",
                    utr = if (index % 3 == 0) "1234-5678-9012" else "", status = PaymentStatus.values()[index % PaymentStatus.values().size],
                    timestampEpochMs = timestamp
                )
                val input = PaymentAdvisoryInput(text, fields, registeredPayeeCount = index - 1,
                    payeeMatchesRegistered = index % 2 == 0, nowEpochMs = if (index == 0) Long.MAX_VALUE else 0L,
                    ocrUsed = index % 2 == 1)
                val result = engine.evaluate(input)
                assertEquals(result, engine.evaluate(input))
                assertTrue(result.confirmationRequired)
                assertEquals(result.hints.size, result.hints.map { it.kind }.distinct().size)
                assertEquals(result.hints.sortedBy { when (it.severity) {
                    PaymentHintSeverity.WARNING -> 0
                    PaymentHintSeverity.CAUTION -> 1
                    PaymentHintSeverity.INFO -> 2
                } }, result.hints)
                assertTrue(result.hints.all { it.maskedPayee.isBlank() || it.maskedPayee != upi })
                if (!fields.looksLikeReceipt && !input.ocrUsed) {
                    assertFalse(result.isPaymentScreenshot)
                    assertTrue(result.hints.isEmpty())
                    assertEquals(PaymentAdvisoryVerdict.CLEAR, result.verdict)
                }
            }
        }
    }

    @Test
    fun `urgency cues require token boundaries and obey scan limit`() {
        val fields = PaymentFields(amountMinor = 100L, payeeUpi = "seller@okaxis", status = PaymentStatus.SUCCESS)
        fun kinds(text: String) = engine.evaluate(PaymentAdvisoryInput(text, fields)).hints.map { it.kind }
        for (cue in listOf("jaldi", "turant", "abhi", "aaj hi", "10 minute", "10 minutes", "5 minute", "5 minutes", "last chance", "warna", "now only", "immediately", "jldi")) {
            assertTrue("cue $cue", PaymentHintKind.URGENCY_PRESSURE in kinds("$cue please"))
            assertFalse("glued cue $cue", PaymentHintKind.URGENCY_PRESSURE in kinds("x${cue.replace(" ", "")}z"))
        }
        assertFalse(PaymentHintKind.URGENCY_PRESSURE in kinds("Abhishek"))
        assertFalse(PaymentHintKind.URGENCY_PRESSURE in kinds("x".repeat(4_000) + " abhi"))
        assertTrue(PaymentHintKind.URGENCY_PRESSURE in kinds("x".repeat(3_990) + " abhi"))
    }

    @Test
    fun `payee match context cannot turn malformed or absent UPI into a match`() {
        val malformed = PaymentFields(amountMinor = 300_000L, payeeUpi = "not an id", status = PaymentStatus.PENDING)
        val result = engine.evaluate(PaymentAdvisoryInput("", malformed, registeredPayeeCount = 4, payeeMatchesRegistered = true))
        assertFalse(PaymentHintKind.PAYEE_MATCHES_REGISTERED in result.hints.map { it.kind })
        assertFalse(PaymentHintKind.PAYEE_NOT_REGISTERED in result.hints.map { it.kind })
        assertTrue(PaymentHintKind.PAYEE_MISSING in result.hints.map { it.kind })
    }
}
