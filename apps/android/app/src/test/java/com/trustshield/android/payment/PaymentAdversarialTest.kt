package com.trustshield.android.payment

import ai.trustshield.android.core.payment.PaymentAdvisoryEngine
import ai.trustshield.android.core.payment.PaymentAdvisoryInput
import ai.trustshield.android.core.payment.PaymentAdvisoryVerdict
import ai.trustshield.android.core.payment.PaymentFieldsParser
import ai.trustshield.android.core.payment.PaymentHintKind
import ai.trustshield.android.core.payment.PaymentStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Adversarial payment parsing and advisory checks; values are synthetic. */
class PaymentAdversarialTest {
    private val engine = PaymentAdvisoryEngine()

    private fun evaluate(text: String, registered: List<String> = emptyList()) =
        PaymentFieldsParser.parse(text).let { fields ->
            engine.evaluate(PaymentAdvisoryInput(
                sourceText = text,
                fields = fields,
                registeredPayeeCount = registered.size,
                payeeMatchesRegistered = fields.payeeUpi.isNotBlank() && registered.any {
                    it.equals(fields.payeeUpi, ignoreCase = true)
                },
            ))
        }

    @Test
    fun `lookalike and mismatched payees never inherit registered identity`() {
        listOf(
            "demo.shop.evil@okaxis" to "demo.shop@okaxis",
            "dem0.shop@okaxis" to "demo.shop@okaxis",
            "demo.shop@okaxis.attacker" to "demo.shop@okaxis",
        ).forEach { (candidate, trusted) ->
            val result = evaluate("Payment successful Rs 250 to $candidate", listOf(trusted))
            assertEquals(candidate, result.fields.payeeUpi)
            assertTrue(result.hints.any { it.kind == PaymentHintKind.PAYEE_NOT_REGISTERED })
            assertFalse(result.hints.any { it.kind == PaymentHintKind.PAYEE_MATCHES_REGISTERED })
        }
    }

    @Test
    fun `malformed or partial UPI identifiers are not repaired into payees`() {
        listOf(
            "a@okaxis", "demo..shop@okaxis", "demo_shop@okaxis", "demo@-okaxis",
            "demo@okaxis-", "demo@okaxis.", "demo@@okaxis", "demo.shop@okaxis!",
            "demo.shop@okaxis.evil", "sho***@okaxis", "demo.shop@okaxisXYZ",
        ).forEach { candidate ->
            val fields = PaymentFieldsParser.parse("Payment successful Rs 20 to $candidate")
            assertFalse("accepted malformed or partial: $candidate", fields.hasPayeeUpi)
            assertEquals("", fields.payeeUpi)
        }
    }

    @Test
    fun `amount parsing rejects zero and malformed precision but preserves valid paise`() {
        assertNull(PaymentFieldsParser.parse("Payment successful Rs 0 to demo@okaxis").amountMinor)
        assertNull(PaymentFieldsParser.parse("Payment successful Rs 2.999 to demo@okaxis").amountMinor)
        assertNull(PaymentFieldsParser.parse("Payment successful Rs 9999999999999999 to demo@okaxis").amountMinor)
        assertEquals(123450L, PaymentFieldsParser.parse("Payment successful Rs 1,234.50 to demo@okaxis").amountMinor)
    }

    @Test
    fun `negative zero and extreme amounts do not trigger positive amount hints`() {
        listOf(-1L, 0L, Long.MIN_VALUE).forEach { amount ->
            val advisory = engine.evaluate(PaymentAdvisoryInput(
                sourceText = "Payment successful now",
                fields = ai.trustshield.android.core.payment.PaymentFields(amountMinor = amount, payeeUpi = "demo@okaxis", status = PaymentStatus.SUCCESS),
                registeredPayeeCount = 1,
                payeeMatchesRegistered = false,
            ))
            assertFalse(advisory.hints.any { it.kind == PaymentHintKind.AMOUNT_LARGE || it.kind == PaymentHintKind.AMOUNT_ROUND_LARGE })
        }
    }

    @Test
    fun `urgency alone checks without accusing and protective negation is not urgency`() {
        val standalone = evaluate("Payment successful Rs 25 to demo@okaxis. Pay now only")
        assertEquals(PaymentAdvisoryVerdict.CHECK, standalone.verdict)
        assertTrue(standalone.hints.any { it.kind == PaymentHintKind.URGENCY_PRESSURE })
        val protective = evaluate("Payment successful Rs 25 to demo@okaxis. Do not pay now")
        assertFalse(protective.hints.any { it.kind == PaymentHintKind.URGENCY_PRESSURE })
        assertNotNull(protective)
    }

    @Test
    fun `unregistered payee plus pressure escalates while registered payee suppresses escalation`() {
        val text = "Payment successful Rs 25 to demo@okaxis. Pay immediately"
        assertEquals(PaymentAdvisoryVerdict.STOP, evaluate(text, listOf("other@okaxis")).verdict)
        assertEquals(PaymentAdvisoryVerdict.CHECK, evaluate(text, listOf("demo@okaxis")).verdict)
    }
}
