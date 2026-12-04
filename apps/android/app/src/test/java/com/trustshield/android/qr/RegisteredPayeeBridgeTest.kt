package com.trustshield.android.qr

import ai.trustshield.android.core.payment.PaymentAdvisoryEngine
import ai.trustshield.android.core.payment.PaymentAdvisoryVerdict
import ai.trustshield.android.core.payment.PaymentFields
import ai.trustshield.android.core.payment.PaymentHintKind
import ai.trustshield.android.ui.qr.QrPayeePaymentBridge
import ai.trustshield.android.ui.qr.RegisteredPayee
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Regression coverage for supplying QR Guard's local payee context to payment advice. */
class RegisteredPayeeBridgeTest {
    private val engine = PaymentAdvisoryEngine()

    private fun fields(id: String) = PaymentFields(
        amountMinor = 500_000L,
        amountRaw = "₹5,000",
        payeeUpi = id,
        payeeName = "Trusted Shop"
    )

    @Test
    fun exactRegisteredIdMatchesButPrintedNameDoesNotOverrideMismatch() {
        val registered = RegisteredPayee(handle = "shop@okaxis", name = "Trusted Shop")
        val matching = QrPayeePaymentBridge.toAdvisoryInput(
            "Payment successful\nUPI ID: shop@okaxis\nAmount: ₹5,000",
            fields("shop@okaxis"), listOf(registered), 1_800_000_000_000L
        )
        val spoofed = QrPayeePaymentBridge.toAdvisoryInput(
            "Payment successful\nUPI ID: attacker@ybl\nAmount: ₹5,000",
            fields("attacker@ybl"),
            listOf(RegisteredPayee(handle = "shop@okaxis", name = "attacker@ybl")),
            1_800_000_000_000L
        )

        assertEquals(1, matching.registeredPayeeCount)
        assertTrue(matching.payeeMatchesRegistered)
        assertTrue(engine.evaluate(matching).hints.any { it.kind == PaymentHintKind.PAYEE_MATCHES_REGISTERED })
        assertEquals(1, spoofed.registeredPayeeCount)
        assertFalse(spoofed.payeeMatchesRegistered)
        assertTrue(engine.evaluate(spoofed).hints.any { it.kind == PaymentHintKind.PAYEE_NOT_REGISTERED })
    }

    @Test
    fun emptyRegistryIsUnknownContextNotAnUnregisteredMismatch() {
        val input = QrPayeePaymentBridge.toAdvisoryInput(
            "UPI ID: stranger@ybl\nAmount: ₹5,000", fields("stranger@ybl"), emptyList(), 10L
        )
        val result = engine.evaluate(input)

        assertEquals(0, input.registeredPayeeCount)
        assertFalse(input.payeeMatchesRegistered)
        assertTrue(result.hints.any { it.kind == PaymentHintKind.NO_REGISTERED_PAYEES })
        assertFalse(result.hints.any { it.kind == PaymentHintKind.PAYEE_NOT_REGISTERED })
    }

    @Test
    fun maskedPayeeCannotBecomeMatchOrMismatchEvenWithRegisteredContext() {
        val input = QrPayeePaymentBridge.toAdvisoryInput(
            "UPI ID: sho***@okaxis\nAmount: ₹5,000",
            fields("sho***@okaxis"),
            listOf(RegisteredPayee(handle = "shop@okaxis", name = "Trusted Shop")),
            10L
        )
        val result = engine.evaluate(input)

        assertEquals(1, input.registeredPayeeCount)
        assertFalse(input.payeeMatchesRegistered)
        assertTrue(result.hints.any { it.kind == PaymentHintKind.PAYEE_MISSING })
        assertFalse(result.hints.any { it.kind == PaymentHintKind.PAYEE_NOT_REGISTERED })
        assertFalse(result.hints.any { it.kind == PaymentHintKind.PAYEE_MATCHES_REGISTERED })
    }

    @Test
    fun mismatchContextDoesNotAssertPaymentSettlement() {
        val input = QrPayeePaymentBridge.toAdvisoryInput(
            "Successful payment\nUPI ID: different@ybl\nAmount: ₹5,000",
            fields("different@ybl"),
            listOf(RegisteredPayee(handle = "shop@okaxis", name = "Trusted Shop")),
            10L
        )
        val result = engine.evaluate(input)

        assertEquals(PaymentAdvisoryVerdict.CHECK, result.verdict)
        assertTrue(result.confirmationRequired)
    }
}
