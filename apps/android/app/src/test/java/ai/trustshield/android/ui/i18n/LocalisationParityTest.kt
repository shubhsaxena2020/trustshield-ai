package ai.trustshield.android.ui.i18n

import ai.trustshield.android.data.preferences.AppLanguage
import ai.trustshield.android.data.preferences.resolveLanguage
import ai.trustshield.android.ui.call.AlertSeverity
import ai.trustshield.android.ui.call.CallShieldCopy
import ai.trustshield.android.ui.call.CallShieldScreenCopy
import ai.trustshield.android.ui.call.CallStage
import ai.trustshield.android.ui.call.ConfidenceLevel as CallConfidenceLevel
import ai.trustshield.android.ui.call.UnableToVerifyReason
import ai.trustshield.android.ui.home.ScanCopy
import ai.trustshield.android.ui.navigation.AppChromeCopy
import ai.trustshield.android.ui.navigation.DemoChromeCopy
import ai.trustshield.android.ui.qr.QrA11yCopy
import ai.trustshield.android.ui.qr.QrGuidance
import ai.trustshield.android.ui.qr.QrGuidanceCopy
import ai.trustshield.android.ui.qr.QrHostCopy
import ai.trustshield.android.ui.qr.QrLanguage
import ai.trustshield.android.ui.qr.QrSignalCopy
import ai.trustshield.android.ui.qr.QrStrings
import ai.trustshield.android.ui.result.ConfidenceLevel as ResultConfidenceLevel
import ai.trustshield.android.ui.result.ResultCopy
import ai.trustshield.android.ui.theme.RiskTone
import ai.trustshield.android.ui.theme.RiskToneCopy
import ai.trustshield.android.ui.theme.ToneCopy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Parity and leakage gate for the three-language copy layer (Hinglish / English / Hindi Devanagari).
 *
 * Sources this locks, in priority order:
 *  - `docs/android/UI_SPEC.md` "Copy and states" (default Hinglish, optional English, the quoted
 *    sample sentences) and `docs/android/BEHAVIOR_SPEC.md` section "QR and payment semantics"
 *    (the one sentence that must be shown verbatim);
 *  - `docs/android/I18N_AUDIT.md` (the copy-constructor inventory that this sweep mirrors);
 *  - `docs/android/A11Y_AUDIT.md` **QR-5** plus section 7 item 5 ("a bare English verdict literal
 *    announced inside the counter panel in Hinglish and Hindi modes").
 *
 * [ToneCopy] carries all three variants: `hindi` defaults to `HindiCopy.forEnglish(english)`, so a
 * missing table entry silently degrades Hindi to English. That silent degradation is the failure
 * class this file is built to catch, which is why the checks are about *behaviour of the objects*
 * rather than about the table itself.
 *
 * The corpus is collected reflectively from the real copy objects, so a copy entry added tomorrow is
 * inside the gate without editing this file. [corpusIsLargeEnoughToBeMeaningful] fails loudly if the
 * sweep ever stops finding entries, so a reflective break cannot turn every assertion below into a
 * vacuous pass.
 *
 * Scope note: [ToneCopy.hindi] falls back to the English text when the reviewed table has no entry,
 * and I18N_AUDIT documents that unmatched copy keeps its supplied wording. So the Devanagari/Hinglish
 * parity assertions apply in full to every entry that *does* carry a reviewed translation, the
 * fallback itself is pinned to "exactly the English text" (never a third string, never blank), and
 * the strict "must have Hindi" requirement is applied to the risk-tone / warning / QR-verdict subset
 * where the contract does not allow an English fallback at all.
 *
 * Expected state at the time of writing: **[hindiIsCompleteForTheRiskToneAndQrContract] is RED on
 * two pre-existing production gaps** (see that test's message). Everything else is green. The fix is
 * two `HindiCopy` entries, not a change to this file:
 *  - `HindiCopy.kt:55` keys the digital-arrest demo alert as
 *    `english = "..."` (source snippet) instead of the sentence itself, so
 *    `CallShieldCopy.digitalArrestAlert` (`CallShieldCopy.kt:212`) falls back to English in Hindi;
 *  - `HindiCopy` has no entry for `matches a registered ID` / `differs from a registered ID`, so
 *    `QrA11yCopy.verdict` (`QrGuardScreen.kt:272-277`) falls back to English in Hindi.
 */
class LocalisationParityTest {

    // ------------------------------------------------------------------------------------------
    // Corpus
    // ------------------------------------------------------------------------------------------

    private data class Entry(val owner: String, val name: String, val copy: ToneCopy) {
        val where: String get() = "${owner}.${name}"
    }

    /**
     * Every `ToneCopy` reachable from one copy object: Kotlin object properties compile to instance
     * fields, so this includes `private` and `internal` ones without listing them by hand.
     */
    private fun fieldsOf(owner: String, instance: Any): List<Entry> =
        instance.javaClass.declaredFields
            .filter { ToneCopy::class.java.isAssignableFrom(it.type) }
            .map { field ->
                field.setAccessible(true)
                Entry(owner, field.name, field.get(instance) as ToneCopy)
            }

    /**
     * The whole copy layer: object fields plus every value an enum-keyed copy function can return
     * (those are constructed per call and are therefore not fields).
     */
    private fun corpus(): List<Entry> {
        val out = ArrayList<Entry>()

        for (p in RiskToneCopy.all) {
            out += Entry("RiskToneCopy(${p.tone})", "label", p.label)
            out += Entry("RiskToneCopy(${p.tone})", "contentDescription", p.contentDescription)
        }
        for (p in QrSignalCopy.all) {
            out += Entry("QrSignalCopy(${p.signal})", "label", p.label)
            out += Entry("QrSignalCopy(${p.signal})", "detail", p.detail)
            out += Entry("QrSignalCopy(${p.signal})", "contentDescription", p.contentDescription)
        }
        for (g in QrGuidance.entries) {
            out += Entry("QrGuidanceCopy", "of(${g.name})", QrGuidanceCopy.of(g))
        }
        for (s in CallStage.entries) {
            out += Entry("CallShieldCopy", "stageLabel(${s.name})", CallShieldCopy.stageLabel(s))
            out += Entry("CallShieldCopy", "stageDetail(${s.name})", CallShieldCopy.stageDetail(s))
        }
        for (c in CallConfidenceLevel.entries) {
            out += Entry("CallShieldCopy", "confidenceLevel(${c.name})", CallShieldCopy.confidenceLevel(c))
        }
        for (s in AlertSeverity.entries) {
            out += Entry("CallShieldCopy", "warning(${s.name})", CallShieldCopy.warning(s))
        }
        for (r in UnableToVerifyReason.entries) {
            out += Entry(
                "CallShieldCopy",
                "unableToVerifyBody(${r.name})",
                CallShieldCopy.unableToVerifyBody(r)
            )
        }
        for (c in ResultConfidenceLevel.entries) {
            out += Entry("ResultCopy", "confidenceLabel(${c.name})", ResultCopy.confidenceLabel(c))
            out += Entry("ResultCopy", "confidenceReason(${c.name})", ResultCopy.confidenceReason(c))
        }
        for (t in RiskTone.entries) {
            out += Entry("ResultCopy", "bandSummary(${t.name})", ResultCopy.bandSummary(t))
        }

        val objects = listOf(
            "QrStrings" to QrStrings,
            "QrA11yCopy" to QrA11yCopy,
            "QrHostCopy" to QrHostCopy,
            "ScanCopy" to ScanCopy,
            "CallShieldCopy" to CallShieldCopy,
            "CallShieldScreenCopy" to CallShieldScreenCopy,
            "ResultCopy" to ResultCopy,
            "AppChromeCopy" to AppChromeCopy,
            "DemoChromeCopy" to DemoChromeCopy
        )
        for ((owner, instance) in objects) {
            out += fieldsOf(owner, instance)
        }

        // Two entry points can hand back the same string (a field and the function that returns it);
        // parity is a property of the text, so colliding triples are folded once.
        return out.distinctBy { Triple(it.copy.hinglish, it.copy.english, it.copy.hindi) }
    }

    // ------------------------------------------------------------------------------------------
    // Script helpers
    // ------------------------------------------------------------------------------------------

    private fun hasDevanagari(text: String): Boolean = text.any { it.code in 0x0900..0x097F }

    private val latinWord = Regex("[A-Za-z]+")

    private fun latinWords(text: String): List<String> =
        latinWord.findAll(text).map { it.value.lowercase() }.toList()

    /**
     * Latin tokens that may sit inside [ToneCopy.hindi] without being a Hinglish leak. Each group is
     * justified; nothing here is a Hinglish word, so the allowlist can never hide a real leak:
     *
     *  - product and screen names the app does not translate: TrustShield, Call Shield, QR Guard,
     *    Hinglish, English, Hindi, Settings, Back, Stop, Call, Shield, Guard, Demo;
     *  - payment/telecom/agency acronyms that are used verbatim in Hindi: UPI, OTP, PIN, QR, ID,
     *    SMS, APK, KYC, CBI, ED, OCR, ASR, SIM, SBI, Axis, Android, ABI, Mic, Camera, Microphone,
     *    LOW, HIGH;
     *  - a UPI handle from the sample copy (shop, okaxis) and unresolved `$placeholder` names that
     *    appear inside template-shaped copy (score, path, minutes) - these are data, not words.
     */
    private val allowedLatinTokens: Set<String> = setOf(
        "trustshield", "call", "shield", "guard", "hinglish", "english", "hindi", "settings",
        "back", "stop", "demo", "qr", "upi", "otp", "pin", "id", "sms", "apk", "kyc", "cbi", "ed",
        "ocr", "asr", "sim", "sbi", "axis", "android", "abi", "mic", "camera", "microphone",
        "low", "high", "shop", "okaxis", "score", "path", "minutes", "minute"
    )

    /**
     * Hinglish vocabulary derived from the corpus itself: a Latin token that appears in some
     * `hinglish` variant and in **no** `english` variant is Hinglish-only vocabulary. Deriving it
     * keeps the gate honest as copy is added - a new Hinglish word becomes banned automatically -
     * and guarantees the list can never disagree with the shipped copy.
     */
    private fun derivedHinglishOnlyTokens(all: List<Entry>): Set<String> {
        val hinglish = all.flatMap { latinWords(it.copy.hinglish) }.toSet()
        val english = all.flatMap { latinWords(it.copy.english) }.toSet()
        return (hinglish - english - allowedLatinTokens).filter { it.length >= 2 }.toSet()
    }

    /**
     * Hand-written Hinglish markers for the English side (UI_SPEC: English is the optional variant,
     * so it must read as English). Deliberately a separate, curated list rather than the derived one:
     * the derived list is a subset of the Hinglish half by construction, so using it here would make
     * this direction of the check tautological.
     */
    private val hinglishMarkers: Set<String> = setOf(
        "karein", "kare", "karna", "karne", "karke", "khatra", "khatre", "bharosa", "paise", "paisa",
        "mat", "nahi", "aap", "aapka", "aapke", "aapki", "hai", "hain", "hoon", "ke", "ki", "ka",
        "ko", "se", "mein", "par", "aur", "bhi", "sirf", "yeh", "woh", "abhi", "phir", "dobara",
        "turant", "chahiye", "sakte", "milega", "mila", "dein", "dijiye", "dabayein", "jaye",
        "jaayega", "raha", "rahi", "wala", "koi", "kya", "kyun", "hota", "ho", "kuch", "saaf",
        "zyada", "bhasha", "dhanyavad"
    )

    /** The exact literals QA saw announced in the QR counter panel (A11Y_AUDIT QR-5). */
    private val bareVerdictLiterals: Set<String> = setOf(
        "match", "mismatch", "matched", "mismatched", "no match", "no mismatch"
    )

    private fun isBareVerdictLiteral(text: String): Boolean {
        val normalised = text.trim().lowercase().trimEnd('.', '!', ':', ' ')
        return normalised in bareVerdictLiterals
    }

    private fun report(problems: List<String>, headline: String) {
        assertTrue(
            "$headline (${problems.size})\n" + problems.joinToString("\n"),
            problems.isEmpty()
        )
    }

    // ------------------------------------------------------------------------------------------
    // 0. the sweep itself
    // ------------------------------------------------------------------------------------------

    @Test
    fun corpusIsLargeEnoughToBeMeaningful() {
        val size = corpus().size
        assertTrue(
            "the reflective copy sweep found only $size ToneCopy entries; the parity gate below " +
                "would pass vacuously. Fix the sweep, not the assertion.",
            size >= 180
        )
    }

    // ------------------------------------------------------------------------------------------
    // 1. completeness: every entry is either fully populated or deliberately empty
    // ------------------------------------------------------------------------------------------

    /**
     * A copy entry is either an intentional "nothing to show" sentinel - `ToneCopy("", "")`, used by
     * `CallShieldCopy.unableToVerifyBody(NONE)` and `QrGuidanceCopy.of(NONE)` so a panel can render
     * no reason - or it must carry all three variants. An entry that is populated in one language and
     * blank in another is a half-translated string, which is the state this rules out.
     */
    @Test
    fun everyEntryIsCompleteOrAFullyEmptySentinel() {
        val problems = corpus().mapNotNull { e ->
            val h = e.copy.hinglish
            val en = e.copy.english
            val hi = e.copy.hindi
            val allBlank = h.isBlank() && en.isBlank() && hi.isBlank()
            if (allBlank || (h.isNotBlank() && en.isNotBlank() && hi.isNotBlank())) {
                null
            } else {
                "${e.where}: hinglish='$h' english='$en' hindi='$hi'"
            }
        }
        report(problems, "copy entry is populated in some languages and blank in others")
    }

    // ------------------------------------------------------------------------------------------
    // 2. Hindi: Devanagari, and free of the Hinglish vocabulary
    // ------------------------------------------------------------------------------------------

    @Test
    fun reviewedHindiCopyIsDevanagariAndCarriesNoHinglish() {
        val all = corpus()
        val banned = derivedHinglishOnlyTokens(all)

        assertTrue(
            "the derived Hinglish vocabulary collapsed to ${banned.size} tokens; the derivation is " +
                "broken and the leak check would be vacuous",
            banned.size >= 100
        )
        val mustBeCaught = listOf("karein", "khatra", "bharosa", "paise", "nahi", "mat", "aapke")
        assertTrue(
            "these UI_SPEC/I18N_AUDIT Hinglish markers must be derived as banned: $mustBeCaught, " +
                "derived set was $banned",
            banned.containsAll(mustBeCaught)
        )

        val problems = ArrayList<String>()
        for (e in all) {
            // hindi == english means no reviewed translation exists, handled by
            // hindiIsEitherDevanagariOrTheEnglishFallback and the contract test instead.
            if (e.copy.hindi == e.copy.english) continue
            if (!hasDevanagari(e.copy.hindi)) {
                problems += "${e.where}: hindi carries no Devanagari codepoint: '${e.copy.hindi}'"
            }
            if (e.copy.hindi == e.copy.hinglish) {
                problems += "${e.where}: hindi is the Hinglish string: '${e.copy.hindi}'"
            }
            val leaks = latinWords(e.copy.hindi).filter { it in banned }.distinct()
            if (leaks.isNotEmpty()) {
                problems += "${e.where}: Latin Hinglish $leaks inside hindi: '${e.copy.hindi}'"
            }
        }
        report(problems, "reviewed Hindi copy is not Devanagari-only")
    }

    @Test
    fun hindiIsEitherDevanagariOrTheEnglishFallback() {
        val problems = corpus()
            .filter { it.copy.hindi != it.copy.english && !hasDevanagari(it.copy.hindi) }
            .map { "${it.where}: hindi is neither Devanagari nor the English fallback: '${it.copy.hindi}'" }
        report(problems, "hindi resolved to a third, unexpected string")
    }

    // ------------------------------------------------------------------------------------------
    // 3. English and Hinglish stay in their own scripts
    // ------------------------------------------------------------------------------------------

    @Test
    fun englishCopyHasNoHinglishMarker() {
        val problems = ArrayList<String>()
        for (e in corpus()) {
            val markers = latinWords(e.copy.english).filter { it in hinglishMarkers }.distinct()
            if (markers.isNotEmpty()) {
                problems += "${e.where}: English carries Hinglish $markers: '${e.copy.english}'"
            }
        }
        report(problems, "English variant contains Hinglish vocabulary")
    }

    /**
     * Hinglish is Roman script by definition (I18N_AUDIT: "Roman-Hindi"). A Devanagari string in the
     * `hinglish` field would be announced as Hinglish to a user who picked Hinglish, and would also
     * make the Hinglish/Hindi pair indistinguishable in the parity check above.
     */
    @Test
    fun hinglishCopyIsRomanScript() {
        val problems = corpus()
            .filter { hasDevanagari(it.copy.hinglish) }
            .map { "${it.where}: hinglish contains Devanagari: '${it.copy.hinglish}'" }
        report(problems, "Hinglish variant is not Roman script")
    }

    // ------------------------------------------------------------------------------------------
    // 4. the risk-tone / warning / QR contract must be complete in Hindi
    // ------------------------------------------------------------------------------------------

    /**
     * The subset the product contract puts in front of the user at the moment of risk: the four
     * [RiskToneCopy] labels and descriptions, the Call Shield risk/confidence headings and
     * explainers, every stage label and detail, every warning sentence at every severity, the
     * no-accusation note, every QR signal label/detail/description, the mandatory QR confirmation
     * sentence, and the QR verdict word itself - the string QR-5 is about.
     *
     * These are static sentences, not user data, so "no Hindi translation" here is a defect and not
     * a documented fallback. See this file's class comment for the two known offenders.
     */
    @Test
    fun hindiIsCompleteForTheRiskToneAndQrContract() {
        val problems = ArrayList<String>()

        for (e in contractCopy()) {
            if (!hasDevanagari(e.copy.hindi)) {
                problems +=
                    "${e.where}: contract copy has no Hindi - Hindi mode shows '${e.copy.hindi}'"
            }
        }
        for (matched in booleanArrayOf(true, false)) {
            val verdict = QrA11yCopy.verdict(matched, QrLanguage.HINDI)
            if (!hasDevanagari(verdict)) {
                problems +=
                    "QrA11yCopy.verdict($matched, HINDI): QR-5 verdict word has no Hindi - " +
                        "Hindi mode announces '$verdict'"
            }
        }
        report(problems, "risk-tone / QR contract copy is missing its Hindi variant")
    }

    private fun contractCopy(): List<Entry> {
        val out = ArrayList<Entry>()
        for (p in RiskToneCopy.all) {
            out += Entry("RiskToneCopy(${p.tone})", "label", p.label)
            out += Entry("RiskToneCopy(${p.tone})", "contentDescription", p.contentDescription)
        }
        out += Entry("CallShieldCopy", "riskHeading", CallShieldCopy.riskHeading)
        out += Entry("CallShieldCopy", "riskExplainer", CallShieldCopy.riskExplainer)
        out += Entry("CallShieldCopy", "confidenceHeading", CallShieldCopy.confidenceHeading)
        out += Entry("CallShieldCopy", "confidenceExplainer", CallShieldCopy.confidenceExplainer)
        out += Entry("CallShieldCopy", "warningCaution", CallShieldCopy.warningCaution)
        out += Entry("CallShieldCopy", "warningHigh", CallShieldCopy.warningHigh)
        out += Entry("CallShieldCopy", "warningCritical", CallShieldCopy.warningCritical)
        out += Entry("CallShieldCopy", "digitalArrestAlert", CallShieldCopy.digitalArrestAlert)
        out += Entry("CallShieldCopy", "noAccusation", CallShieldCopy.noAccusation)
        for (s in CallStage.entries) {
            out += Entry("CallShieldCopy", "stageLabel(${s.name})", CallShieldCopy.stageLabel(s))
            out += Entry("CallShieldCopy", "stageDetail(${s.name})", CallShieldCopy.stageDetail(s))
        }
        for (c in CallConfidenceLevel.entries) {
            out += Entry(
                "CallShieldCopy",
                "confidenceLevel(${c.name})",
                CallShieldCopy.confidenceLevel(c)
            )
        }
        for (p in QrSignalCopy.all) {
            out += Entry("QrSignalCopy(${p.signal})", "label", p.label)
            out += Entry("QrSignalCopy(${p.signal})", "detail", p.detail)
            out += Entry("QrSignalCopy(${p.signal})", "contentDescription", p.contentDescription)
        }
        out += Entry("QrStrings", "mandatoryConfirmation", QrStrings.mandatoryConfirmation)
        return out
    }

    // ------------------------------------------------------------------------------------------
    // 5. QR-5 regression: no bare English verdict literal anywhere in the QR copy
    // ------------------------------------------------------------------------------------------

    /**
     * QR-5: `val verdict = if (observed.matched) "match" else "mismatch"` was announced verbatim
     * inside the QR counter panel while the UI was in Hinglish or Hindi. The fix has to be a sentence
     * in the current language, so the gate is "no copy function can return the bare literal" plus
     * "the verdict reads as a sentence".
     */
    @Test
    fun qrVerdictIsNeverABareEnglishLiteral() {
        val problems = ArrayList<String>()

        for (lang in QrLanguage.entries) {
            for (matched in booleanArrayOf(true, false)) {
                val verdict = QrA11yCopy.verdict(matched, lang)
                if (isBareVerdictLiteral(verdict)) {
                    problems += "QrA11yCopy.verdict($matched, $lang) is the bare literal '$verdict'"
                }
                val words = verdict.trim().split(Regex("\\s+")).filter { it.isNotBlank() }
                if (words.size < 3) {
                    problems +=
                        "QrA11yCopy.verdict($matched, $lang) is a fragment, not a sentence: '$verdict'"
                }
            }
        }

        for (e in corpus()) {
            if (!e.owner.startsWith("Qr")) continue
            val rendered = listOf(
                QrLanguage.HINGLISH to e.copy.hinglish,
                QrLanguage.ENGLISH to e.copy.english,
                QrLanguage.HINDI to e.copy.hindi
            )
            for ((lang, text) in rendered) {
                if (isBareVerdictLiteral(text)) {
                    problems += "${e.where} renders the bare verdict literal '$text' in $lang"
                }
            }
        }
        report(problems, "QR copy still emits a bare English verdict literal")
    }

    // ------------------------------------------------------------------------------------------
    // 6. default language and fallback
    // ------------------------------------------------------------------------------------------

    /**
     * UI_SPEC: "Default Hinglish, optional English." An unknown, absent or blank system language tag
     * must land on Hinglish - never on English, and never as an exception.
     */
    @Test
    fun defaultLanguageIsHinglishAndUnknownTagsFallBackToHinglish() {
        assertEquals(
            "no system tag must resolve to Hinglish",
            AppLanguage.HINGLISH,
            resolveLanguage(AppLanguage.SYSTEM, null)
        )
        for (tag in listOf("", "   ", "fr-FR", "zz", "und", "hi2", "en_US")) {
            assertEquals(
                "unknown/blank tag '$tag' must fall back to Hinglish",
                AppLanguage.HINGLISH,
                resolveLanguage(AppLanguage.SYSTEM, tag)
            )
        }
        assertEquals(AppLanguage.HINDI, resolveLanguage(AppLanguage.SYSTEM, "hi-IN"))
        assertEquals(AppLanguage.ENGLISH, resolveLanguage(AppLanguage.SYSTEM, "en-GB"))
        assertEquals(
            "an explicit choice must survive an unrelated system tag",
            AppLanguage.HINDI,
            resolveLanguage(AppLanguage.HINDI, "fr-FR")
        )

        val probe = ToneCopy("Hinglish default", "English variant")
        assertEquals("Hinglish default", probe.forLanguage(AppLanguage.SYSTEM))
        assertEquals("Hinglish default", probe.forLanguage(AppLanguage.HINGLISH))
        assertEquals("English variant", probe.forLanguage(AppLanguage.ENGLISH))

        val problems = ArrayList<String>()
        for (e in corpus()) {
            val sentinel = e.copy.hinglish.isBlank() && e.copy.english.isBlank()
            for (lang in AppLanguage.entries) {
                val rendered = e.copy.forLanguage(lang)
                if (!sentinel && rendered.isBlank()) {
                    problems += "${e.where}: renders blank for $lang"
                }
            }
            if (e.copy.forLanguage(AppLanguage.SYSTEM) != e.copy.hinglish) {
                problems += "${e.where}: SYSTEM did not resolve to Hinglish"
            }
            if (!sentinel && e.copy.forLanguage(AppLanguage.HINDI) != e.copy.hindi) {
                problems += "${e.where}: HINDI did not resolve to the hindi variant"
            }
        }
        report(problems, "language resolution is not total")
    }

    // ------------------------------------------------------------------------------------------
    // 7. the sentences the specs quote verbatim
    // ------------------------------------------------------------------------------------------

    /**
     * UI_SPEC "Copy and states" and BEHAVIOR_SPEC "QR and payment semantics" quote sample sentences.
     * Where a sentence is quoted it is a contract, not a suggestion, so it is compared byte for byte
     * (leading clause where the spec quotes a clause of a longer sentence).
     */
    @Test
    fun uiSpecQuotedCopyIsVerbatim() {
        // UI_SPEC: "Empty/emoji-only - 'Check karne layak text nahi mila'".
        assertTrue(
            "ScanCopy.emptyHint must open with the UI_SPEC empty-state sentence, was '${ScanCopy.emptyHint.hinglish}'",
            ScanCopy.emptyHint.hinglish.startsWith("Check karne layak text nahi mila")
        )

        // UI_SPEC: "Noisy/low ASR confidence - 'Awaaz saaf nahi'".
        assertEquals("Awaaz saaf nahi", CallShieldCopy.lowConfidenceTitle.hinglish)

        // UI_SPEC: "Unsupported language - 'Is bhasha ko abhi poori tarah check nahi kar sakte'".
        assertEquals(
            "Is bhasha ko abhi poori tarah check nahi kar sakte",
            ResultCopy.UNSUPPORTED_LANGUAGE_FAILED.hinglish
        )
        assertTrue(
            "Call Shield's unsupported-language body must use the same quoted sentence",
            CallShieldCopy.unableToVerifyBody(UnableToVerifyReason.UNSUPPORTED_LANGUAGE)
                .hinglish.startsWith("Is bhasha ko abhi poori tarah check nahi kar sakte")
        )

        // UI_SPEC: "High-risk warning: 'Digital arrest scam ka pattern mila. Call kaat kar official
        // number se verify karein; paise bheje hon to 1930 par call karein.'" Every clause of that
        // sample must exist verbatim in the shipped warnings, and the money branch must name 1930.
        val high = CallShieldCopy.warningHigh.hinglish
        val caution = CallShieldCopy.warningCaution.hinglish
        assertTrue(
            "warningHigh must open with the UI_SPEC clause, was '$high'",
            high.contains("Digital arrest scam ka pattern mila.")
        )
        assertTrue(
            "some warning must carry the UI_SPEC verify/1930 clause verbatim, warningCaution was '$caution'",
            caution.contains(
                "Call kaat kar official number se verify karein; paise bheje hon to 1930 par call karein."
            )
        )
        for ((severity, warning) in listOf(
            AlertSeverity.CAUTION to CallShieldCopy.warningCaution,
            AlertSeverity.HIGH to CallShieldCopy.warningHigh,
            AlertSeverity.CRITICAL to CallShieldCopy.warningCritical
        )) {
            assertTrue(
                "$severity warning must name the official-number route, was '${warning.hinglish}'",
                warning.hinglish.contains("official number")
            )
            assertTrue(
                "$severity warning must name 1930 for money already sent, was '${warning.hinglish}'",
                warning.hinglish.contains("1930")
            )
        }

        // BEHAVIOR_SPEC: "Always show: 'Pakka confirmation sirf aapke bank SMS ya UPI app ki
        // history mein milega.'"
        assertEquals(
            "Pakka confirmation sirf aapke bank SMS ya UPI app ki history mein milega.",
            QrStrings.mandatoryConfirmation.hinglish
        )
    }

    // ------------------------------------------------------------------------------------------
    // 8. translation debt ratchet
    // ------------------------------------------------------------------------------------------

    /**
     * Static copy with no reviewed Hindi exists today: the sweep measures about fifty entries whose
     * `hindi` is the English fallback (`Back. Returns to the previous screen.`, `QR Guard`,
     * `Backend checks are off`, the Result screen's band summaries, and so on). That debt is
     * documented in I18N_AUDIT, so it is not asserted away here - but it must not grow silently. The
     * ceiling is deliberately loose enough that *adding* translations never requires touching this
     * file, while a new English-only screen (which adds dozens at once) trips it.
     */
    @Test
    fun untranslatedCopyStaysWithinTheDocumentedCeiling() {
        val untranslated = corpus()
            .filter { it.copy.hindi == it.copy.english && it.copy.english.isNotBlank() }
        val ceiling = 70
        assertTrue(
            "static copy with no reviewed Hindi has grown to ${untranslated.size} entries " +
                "(ceiling $ceiling). Add HindiCopy entries rather than raising this ceiling.\n" +
                untranslated.joinToString("\n") { "- ${it.where}: '${it.copy.english}'" },
            untranslated.size <= ceiling
        )
    }
}
