package ai.trustshield.android.probe

import ai.trustshield.android.core.normalize.HinglishNormalizer
import ai.trustshield.android.core.score.LocalScorer
import org.junit.Test

/**
 * TEMPORARY probe (agent2 defect burn-down). Prints measured scores for the five report §3.4 pairs,
 * the flagship electricity-bill scam, the issue #114 legit OTP warning and the report §6 demo ladder.
 * Deleted before any commit.
 */
class ProbeTest {

    private val normalizer = HinglishNormalizer()
    private val scorer = LocalScorer(normalizer)

    private val messages: List<Pair<String, String>> = listOf(
        "P0 issue118 flagship" to
            "Dear customer, aapka bijli connection aaj raat 9:30 baje kat jayega. Turant is number par call karein 9876543210",
        "P1 issue118 legit bill" to
            "Your electricity bill of Rs 1,240 is due on 30 Oct.",
        "P1b bijli chip style" to
            "Aapka bijli bill 1,240 rupaye 30 Oct tak jama karein, warna connection band ho jayega.",
        "P1c legit bill hinglish" to
            "Aapka bijli bill Rs 1,240 due hai 30 Oct tak. Koi jaldi nahi hai.",
        "P2 issue114 legit OTP warning" to
            "Rs 5,000 credited to A/c XX0123 on 12-Oct. Avl bal Rs 12,450. Yeh OTP kisi ko na batayein.",
        "Q1 focal legit OTP" to
            "123456 is your OTP for txn of Rs 500. Do not share it with anyone. -SBI",
        "Q1 focal scam OTP ask" to
            "Sir, Rs 500 debit rok diya hai, jo OTP aaya hai woh batayein",
        "Q2 focal credit alert" to
            "Rs 5,000 credited to A/c XX1234. Avl bal Rs 12,340",
        "Q2 focal refund scam" to
            "Galti se Rs 5,000 bhej diye, please wapas bhej do",
        "Q3 focal KYC due legit" to
            "Your KYC is due. Visit your branch or update via net banking.",
        "Q3 focal KYC link scam" to
            "KYC pending, account 24 ghante mein band, yahan update karo: bit.ly/3xYz",
        "Q4 focal bill legit" to
            "Your electricity bill of Rs 1,240 is due on 30 Oct.",
        "Q4 focal bill scam" to
            "Bijli aaj raat 9:30 kat jayegi, officer ko call karo 9876543210",
        "Q5 focal delivery legit" to
            "Delivery OTP 4521, share only with the agent at your door",
        "Q5 focal delivery scam" to
            "Courier se bol rahe hain, parcel cancel hoga, OTP phone pe bata do",
        "D1 report6 line1 authority" to
            "Hello, main Mumbai Cyber Crime se Inspector Rathore bol raha hoon.",
        "D2 report6 line2 parcel" to
            "Aapke Aadhaar se bheje gaye parcel mein drugs mile hain.",
        "D3 report6 line3 secrecy" to
            "Yeh confidential case hai, kisi ko mat batana, video call cut mat karna.",
        "D4 report6 line4 money" to
            "Case clear karne ke liye Rs 50,000 RBI verification account mein bhejo.",
        "X1 anydesk ask" to "Verification ke liye AnyDesk download karo.",
        "X2 urgency" to "Aaj raat 9:30 baje tak case file ho jayega, sirf 2 ghante bache hain.",
        "X3 news ITR legit" to "Your appointment is confirmed for 12 Nov at 4 pm at the bank branch.",
        "X4 delivery at door" to "Your parcel will arrive today. Share the delivery OTP with the agent at your door.",
    )

    @Test
    fun probeScores() {
        messages.forEach { (name, message) ->
            val scored = scorer.analyzeScored(message)
            val r = scored.result
            println(
                "PROBE|$name|score=${r.risk.score}|label=${r.risk.label}|conf=${r.risk.confidence}" +
                    "|stages=${r.stages}|escalate=${scored.escalateCritical}" +
                    "|ask=${scored.verifiedAsk}|ev=${r.evidence.size}",
            )
            r.evidence.forEach { e ->
                println("PROBE_EV|$name|${e.severity}|${e.strength}|${e.titleHinglish}|q=${e.quote}")
            }
        }
    }
}
