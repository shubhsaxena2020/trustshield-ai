package com.trustshield.android.payment

import ai.trustshield.android.core.payment.PaymentAdvisoryEngine
import ai.trustshield.android.core.payment.PaymentAdvisoryInput
import ai.trustshield.android.core.payment.PaymentAdvisoryVerdict
import ai.trustshield.android.core.payment.PaymentFieldsParser
import ai.trustshield.android.core.payment.PaymentHintKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Focused parser-to-advisory fixtures. All receipt content and identifiers are synthetic. */
class PaymentAdvisoryFixtureTest {
    private val engine = PaymentAdvisoryEngine()

    private fun evaluate(text: String, registeredPayee: String? = null) = run {
        val fields = PaymentFieldsParser.parse(text)
        PaymentAdvisoryInput(
            sourceText = text,
            fields = fields,
            registeredPayeeCount = if (registeredPayee == null) 0 else 1,
            payeeMatchesRegistered = registeredPayee?.equals(fields.payeeUpi, ignoreCase = true) == true,
        ).let(engine::evaluate)
    }

    @Test
    fun `synthetic registered receipt is informational not settlement proof`() {
        val text = "Payment successful Rs 125.00 paid to violet-demo@okaxis UTR 123456789012"
        val advisory = evaluate(text, registeredPayee = "violet-demo@okaxis")

        assertEquals(PaymentAdvisoryVerdict.CLEAR, advisory.verdict)
        assertTrue(advisory.confirmationRequired)
        assertTrue(advisory.hints.any { it.kind == PaymentHintKind.PAYEE_MATCHES_REGISTERED })
        assertTrue(advisory.hints.any { it.kind == PaymentHintKind.UTR_PRESENT })
        assertFalse(advisory.hints.any { it.kind == PaymentHintKind.PAYEE_NOT_REGISTERED })
    }

    @Test
    fun `synthetic receipt without local payee context remains ambiguous`() {
        val text = "Payment successful Rs 125.00 paid to violet-demo@okaxis UTR 123456789012"
        val advisory = evaluate(text)

        assertEquals(PaymentAdvisoryVerdict.CLEAR, advisory.verdict)
        assertTrue(advisory.confirmationRequired)
        assertTrue(advisory.hints.any { it.kind == PaymentHintKind.NO_REGISTERED_PAYEES })
        assertFalse(advisory.hints.any { it.kind == PaymentHintKind.PAYEE_MATCHES_REGISTERED })
        assertFalse(advisory.hints.any { it.kind == PaymentHintKind.PAYEE_NOT_REGISTERED })
    }

    @Test
    fun `synthetic mismatched payee and round amount advises stop`() {
        val text = "Payment successful Rs 2000.00 paid to amber-demo@okaxis UTR 123456789013"
        val advisory = evaluate(text, registeredPayee = "violet-demo@okaxis")

        assertEquals("amber-demo@okaxis", advisory.fields.payeeUpi)
        assertEquals(PaymentAdvisoryVerdict.STOP, advisory.verdict)
        assertTrue(advisory.confirmationRequired)
        assertTrue(advisory.hints.any { it.kind == PaymentHintKind.PAYEE_NOT_REGISTERED })
        assertTrue(advisory.hints.any { it.kind == PaymentHintKind.AMOUNT_ROUND_LARGE })
        assertFalse(advisory.hints.any { it.kind == PaymentHintKind.PAYEE_MATCHES_REGISTERED })
    }
}
