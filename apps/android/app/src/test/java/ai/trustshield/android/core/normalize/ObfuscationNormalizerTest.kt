package ai.trustshield.android.core.normalize

import ai.trustshield.android.core.model.Evidence
import ai.trustshield.android.core.model.NormalizedText
import ai.trustshield.android.core.model.Severity
import ai.trustshield.android.core.model.Strength
import ai.trustshield.android.core.rules.AskType
import ai.trustshield.android.core.rules.StageRules
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Obfuscation-defeat guard for [HinglishNormalizer] and the span contract every rule depends on.
 *
 * The two folds this file owns are the whitelist-gated obfuscation folds: leetspeak
 * (`5bi`, `b1jli`, `acc0unt`, `0TP`) and letter spacing (`k y c`, `O.T.P`, `a a d h a a r`,
 * `k🔥y🔥c`). They exist so a scammer cannot hide "OTP" or "account" from the matcher by retyping
 * it. Every fold rewrites characters the user never typed, so each case checks two things at once:
 *
 *  1. **Defeat:** the obfuscated spelling reaches the word the rule vocabulary uses.
 *  2. **Honesty:** `rawStart`/`rawEnd`/`spanOf`/`rawQuoteOf` still resolve to a raw substring, so
 *     `StageRules` can quote what the user actually saw. A fold that rewrites or shortens text must
 *     never invent a quote.
 *
 * The negatives matter as much as the positives: outside the two whitelists this stage is a no-op.
 * Ordinary numbers (`Rs 5000`), dates, `a b c` runs, two-letter runs, `optional`/`total`/`stop`, a
 * newline-separated column of letters and a spaced-out `a c c o u n t` inside an innocent sentence
 * must not merge into a keyword and must not create ask evidence.
 *
 * Both whitelists are complete for the words a scam actually needs. `account`, `bijli`, `block`,
 * `paisa`, `update` and `code` fold from a leetspeak spelling (`acc0unt`, `b1jli`, `bl0ck`,
 * `pa1sa`, `upd4te`, `c0de`) *and* from a letter run split by spaces, dots, hyphens or
 * underscores (`a c c o u n t`, `a-c-c-o-u-n-t`, `a.c.c.o.u.n.t`, `b_i_j_l_i`), and a `0` stands
 * in for the `o` of a split `otp` (`0 T P`, `0.T.P`, `0-T-P`, `0🔥T🔥P`). Everything outside the
 * whitelists is emitted exactly as written, so no fold can invent a keyword the sender never typed.
 *
 * JVM unit tests only: no Android runtime, no device, no network, no clock. Not a quality
 * measurement.
 */
class ObfuscationNormalizerTest {

    private val normalizer = HinglishNormalizer()

    /** The real consumer: every evidence quote is built from the normalizer's span map. */
    private val stageRules = StageRules(normalizer)

    // ---- fold 1: leetspeak ------------------------------------------------------------------

    @Test
    fun `digit substituted whitelist words fold to their plain spelling`() {
        assertEquals("bijli", normalizer.normalize("b1jli").text)
        assertEquals("sbi", normalizer.normalize("5bi").text)
        assertEquals("upi", normalizer.normalize("up1").text)
        assertEquals("block", normalizer.normalize("bl0ck").text)
        assertEquals("account", normalizer.normalize("4ccount").text)
        // `1` is ambiguous: `b1ock` needs the `l` reading, `b1jli` the `i` reading.
        assertEquals("block", normalizer.normalize("b1ock").text)
        assertEquals("pin", normalizer.normalize("p1n").text)
    }

    @Test
    fun `leet fold respects the whitelist inside a sentence`() {
        val raw = "aapka b1jli bill 4ccount block ho gaya"
        val n = normalizer.normalize(raw)
        assertEquals("aapka bijli bill account block ho gaya", n.text)
    }

    @Test
    fun `otp still arrives as otp in either spelling`() {
        assertTrue(normalizer.normalize("0tp batao").text.contains("otp"))
        assertTrue(normalizer.normalize("0TP batao").text.contains("otp"))
        assertEquals("otp batao", normalizer.normalize("0tp batao").text)
    }

    @Test
    fun `leet fold keeps the raw digits in its quote`() {
        val raw = "b1jli bill aa gayi hai"
        val n = normalizer.normalize(raw)
        assertEquals("bijli bill aa gayi hai", n.text)

        // The whole token quotes the raw spelling, digits included, so no quote is fabricated.
        assertEquals("b1jli", n.rawQuoteOf(0, 5))
        assertTrue(raw.contains(n.rawQuoteOf(0, 5)))
        // A single folded character still quotes only the raw code point it replaced.
        assertEquals("1", n.rawQuoteOf(1, 2))
        assertEquals(1, n.rawStart(1))
        assertEquals(2, n.rawEnd(1))
        // The untouched rest of the message maps back to itself.
        assertEquals("bill", n.rawQuoteOf(6, 10))
    }

    @Test
    fun `leet digits fold the required credential and identity words`() {
        // Required coverage: 'acc0unt' and '0TP' must reach the exact words the rules spell.
        assertEquals("account", normalizer.normalize("acc0unt").text)
        assertEquals("otp", normalizer.normalize("0TP").text)
        assertEquals("otp batao", normalizer.normalize("0TP batao").text)
        assertEquals("aapka account block hai", normalizer.normalize("aapka acc0unt block hai").text)
        // The fold survives inside a longer message and still quotes the raw digits.
        val raw = "acc0unt verify karo"
        val n = normalizer.normalize(raw)
        assertEquals("account verify karo", n.text)
        assertEquals("acc0unt", n.rawQuoteOf(0, 7))
        assertEquals("0", n.rawQuoteOf(3, 4))
        assertSpanContract(n)
    }

    @Test
    fun `leet digits stay put when the mapped word is not whitelisted`() {
        // '1akh' maps to 'lakh', which is not in the fold whitelist, so the segment is emitted as
        // written. This is the fold's safety margin: it cannot invent a money word. The separate
        // Roman-Hindi canonicalisation still runs on the other word (`rupaye` -> `paise`).
        assertEquals("1akh", normalizer.normalize("1akh").text)
        assertEquals("1akh paise", normalizer.normalize("1akh rupaye").text)
        val kept = normalizer.normalize("1akh rupaye")
        assertEquals("1akh", kept.rawQuoteOf(0, 4))
        assertSpanContract(kept)
        // A digit run is never a leet token.
        assertEquals("0 1 2 3", normalizer.normalize("0 1 2 3").text)
        assertEquals("123456", normalizer.normalize("123456").text)
    }

    /**
     * The money word and the everyday action words a scam leans on, each after one substituted
     * character. `StageRules` spells these words in its money and KYC rules, so a fold that leaves
     * one digit in place hides a whole stage; every fold here is length-preserving, so the token
     * still quotes the raw spelling the reader saw.
     */
    @Test
    fun `leet digits fold the money and action vocabulary`() {
        assertFold("pa1sa", "paisa", "pa1sa")
        assertFold("bl0ck", "block", "bl0ck")
        assertFold("acc0unt", "account", "acc0unt")
        assertFold("b1jli", "bijli", "b1jli")
        assertFold("5bi", "sbi", "5bi")
        assertFold("upd4te", "update", "upd4te")
        assertFold("c0de", "code", "c0de")

        // Inside a message the fold stops at the token boundary and the rest is untouched.
        assertFold("pa1sa bhejo", "paisa bhejo", "pa1sa", tokenLength = 5)

        // Each folded character quotes the single raw glyph it replaced, never the whole token.
        val leet = normalizer.normalize("upd4te")
        assertEquals("4", leet.rawQuoteOf(3, 4))
        assertEquals(3, leet.rawStart(3))
        assertEquals(4, leet.rawEnd(3))
    }

    // ---- fold 2: letter spacing --------------------------------------------------------------

    @Test
    fun `spaced letters fold to the whitelisted token`() {
        assertEquals("kyc update karo", normalizer.normalize("k y c update karo").text)
        assertEquals("sbi", normalizer.normalize("s b i").text)
        assertEquals("upi", normalizer.normalize("u p i").text)
        assertEquals("bank", normalizer.normalize("b a n k").text)
        assertEquals("aadhaar", normalizer.normalize("a a d h a a r").text)
        assertEquals("cvv", normalizer.normalize("c v v").text)
        assertEquals("dob", normalizer.normalize("d o b").text)
    }

    @Test
    fun `existing otp spellings are not disturbed by the spacing fold`() {
        assertEquals("otp", normalizer.normalize("O T P").text)
        assertEquals("otp", normalizer.normalize("O-T-P").text)
        assertEquals("otp", normalizer.normalize("O.T.P").text)
        assertEquals("otp bhejo", normalizer.normalize("O T P bhej do").text)
        assertTrue(normalizer.normalize("O T P bhej do").text.contains("otp"))
        assertEquals("pin", normalizer.normalize("P I N").text)
    }

    @Test
    fun `spaced fold keeps the raw spaces in its quote`() {
        val raw = "k y c update karo"
        val n = normalizer.normalize(raw)
        assertEquals("kyc update karo", n.text)

        assertEquals("k y c", n.rawQuoteOf(0, 3))
        assertTrue(raw.contains(n.rawQuoteOf(0, 3)))
        assertEquals(0, n.rawStart(0))
        assertEquals(5, n.rawEnd(2))
        // The words after the fold are still mapped one character at a time.
        assertEquals("update", n.rawQuoteOf(4, 10))
    }

    @Test
    fun `symbol and emoji separated tokens fold with an honest span`() {
        val spaced = normalizer.normalize("s.b.i")
        assertEquals("sbi", spaced.text)
        assertEquals("s.b.i", spaced.rawQuoteOf(0, 3))

        val raw = "k🔥y🔥c kar do"
        val emoji = normalizer.normalize(raw)
        assertEquals("kyc kar do", emoji.text)
        assertEquals("k🔥y🔥c", emoji.rawQuoteOf(0, 3))
        // The whole raw run, emoji included, is the span of the joined token.
        assertEquals("k🔥y🔥c".length, emoji.rawEnd(2))
        assertTrue(raw.contains(emoji.rawQuoteOf(0, 3)))
    }

    @Test
    fun `spaced and symbol split identity tokens join into the whitelisted word`() {
        // One whitelist gates every fold, so `account` must be as reachable as `O.T.P` already is:
        // a scammer's cheapest trick is retyping the word one letter per segment.
        assertFold("a c c o u n t", "account", "a c c o u n t")
        assertFold("a-c-c-o-u-n-t", "account", "a-c-c-o-u-n-t")
        assertFold("a.c.c.o.u.n.t", "account", "a.c.c.o.u.n.t")
        assertFold("b_i_j_l_i", "bijli", "b_i_j_l_i")
        assertFold("b l o c k", "block", "b l o c k")
    }

    @Test
    fun `a joined identity token still quotes its raw run inside a sentence`() {
        val raw = "a-c-c-o-u-n-t block ho gaya"
        val n = normalizer.normalize(raw)
        assertEquals("account block ho gaya", n.text)
        assertEquals("a-c-c-o-u-n-t", n.rawQuoteOf(0, 7))
        assertEquals("block", n.rawQuoteOf(8, 13))
        assertSpanContract(n)

        val bijli = normalizer.normalize("aaj b_i_j_l_i kat jayegi")
        assertEquals("aaj bijli kat jayegi", bijli.text)
        assertEquals("b_i_j_l_i", bijli.rawQuoteOf(4, 9))
        assertSpanContract(bijli)
    }

    @Test
    fun `a zero used as a split letter folds the otp token`() {
        // `0TP` folded but `0 T P` did not, so the zero-as-o spelling of `otp` was the one split
        // run that reached the matcher still split. Both spellings must land on the same token.
        assertFold("0 T P batao", "otp batao", "0 T P", tokenLength = 3)
        assertFold("0.T.P batao", "otp batao", "0.T.P", tokenLength = 3)
        assertFold("0-T-P batao", "otp batao", "0-T-P", tokenLength = 3)
        assertFold("0🔥T🔥P batao", "otp batao", "0🔥T🔥P", tokenLength = 3)
        assertEquals("otp", normalizer.normalize("0 T P").text)
    }

    // ---- the required split-token matrix -----------------------------------------------------

    @Test
    fun `every split spelling folds and quotes the raw run it spans`() {
        for ((raw, expectedText, expectedQuote) in SPLIT_SPELLINGS) {
            val n = normalizer.normalize(raw)
            assertEquals("normalized text of <$raw>", expectedText, n.text)
            assertEquals("raw quote of the folded token in <$raw>", expectedQuote, n.rawQuoteOf(0, 3))
            assertTrue(
                "quote <${n.rawQuoteOf(0, 3)}> is not a substring of <$raw>",
                raw.contains(n.rawQuoteOf(0, 3)),
            )
            assertSpanContract(n)
        }
    }

    // ---- zero-width characters ---------------------------------------------------------------

    @Test
    fun `zero-width characters inside a keyword leave one token with the whole raw run as span`() {
        val otp = "O\u200BT\u200CP batao"
        val n = normalizer.normalize(otp)
        assertEquals("otp batao", n.text)
        // A zero-width space and a zero-width joiner inside the keyword must not split it, and the
        // quote must be the raw run with the invisibles still in it.
        assertEquals("O\u200BT\u200CP", n.rawQuoteOf(0, 3))
        assertTrue(otp.contains(n.rawQuoteOf(0, 3)))
        assertSpanContract(n)

        // A zero-width space between the leet digit and the rest: still one word segment.
        val leet = "acc\u200B0unt"
        val m = normalizer.normalize(leet)
        assertEquals("account", m.text)
        assertEquals(leet, m.rawQuoteOf(0, 7))
        // The folded `o` quotes the raw `0`, not the zero-width padding next to it.
        assertEquals("0", m.rawQuoteOf(3, 4))
        assertSpanContract(m)

        // A zero-width space between the letters of an acronym the spacing fold owns.
        val kyc = "k\u200By\u200Bc"
        val k = normalizer.normalize(kyc)
        assertEquals("kyc", k.text)
        assertEquals("k", k.rawQuoteOf(0, 1))
        assertEquals("y", k.rawQuoteOf(1, 2))
        assertEquals("c", k.rawQuoteOf(2, 3))
        assertEquals(kyc, k.rawQuoteOf(0, 3))
        assertSpanContract(k)
    }

    // ---- emoji as token separator ------------------------------------------------------------

    @Test
    fun `emoji between the letters of a keyword does not defeat the fold`() {
        val otp = "O🔥T🔥P batao"
        val n = normalizer.normalize(otp)
        assertEquals("otp batao", n.text)
        assertEquals("O🔥T🔥P", n.rawQuoteOf(0, 3))
        assertSpanContract(n)

        val pin = "P🔥I🔥N"
        val m = normalizer.normalize(pin)
        assertEquals("pin", m.text)
        assertEquals(pin, m.rawQuoteOf(0, 3))

        val kyc = "K🔥Y🔥C update karo"
        val k = normalizer.normalize(kyc)
        assertEquals("kyc update karo", k.text)
        assertEquals("K🔥Y🔥C", k.rawQuoteOf(0, 3))
        assertSpanContract(k)

        // An emoji is not a word character, so it never merges two ordinary words either.
        assertEquals("paise 🔥 bhejo", normalizer.normalize("paise 🔥 bhejo").text)
    }

    // ---- mixed script, Devanagari digits -----------------------------------------------------

    @Test
    fun `mixed roman and devanagari message normalizes both scripts and keeps its spans`() {
        val raw = "आपका K.Y.C ०१२३ pending है, O T P batao"
        val n = normalizer.normalize(raw)
        assertEquals("आपका kyc 0123 pending है, otp batao", n.text)

        // Devanagari survives character for character, matras included.
        assertEquals("आपका", n.rawQuoteOf(0, 4))
        // The Roman acronym quotes its raw run; the Devanagari digits quote their own glyphs.
        assertEquals("K.Y.C", n.rawQuoteOf(5, 8))
        assertEquals("०१२३", n.rawQuoteOf(9, 13))
        val otpAt = n.text.indexOf("otp")
        assertEquals("O T P", n.rawQuoteOf(otpAt, otpAt + 3))
        assertSpanContract(n)
    }

    @Test
    fun `devanagari digits 0 to 9 each map to ascii and quote the original glyph`() {
        val raw = "०१२३४५६७८९"
        val n = normalizer.normalize(raw)
        assertEquals("0123456789", n.text)
        assertEquals(10, n.length)
        val quotes = (0 until n.length).map { n.rawQuoteOf(it, it + 1) }
        assertEquals(raw.map { it.toString() }, quotes)
        assertSpanContract(n)

        // Inside a sentence, next to an obfuscated credential word.
        val sentence = normalizer.normalize("0TP ४५६७ batao")
        assertEquals("otp 4567 batao", sentence.text)
        assertEquals("0TP", sentence.rawQuoteOf(0, 3))
        assertEquals("४५६७", sentence.rawQuoteOf(4, 8))
        assertSpanContract(sentence)
    }

    // ---- whitespace, controls, case ----------------------------------------------------------

    @Test
    fun `repeated whitespace collapses to one space and newlines survive`() {
        val raw = "  OTP   \n\n  batao  "
        val n = normalizer.normalize(raw)
        assertEquals("otp \n\n batao", n.text)
        // Trimming moves the first character: it now starts at raw offset 2.
        assertEquals(2, n.rawStart(0))
        assertEquals(5, n.rawEnd(0))
        assertEquals("OTP", n.rawQuoteOf(0, 3))
        // A collapsed space run still quotes every raw space it swallowed.
        assertEquals("   ", n.rawQuoteOf(3, 4))
        assertEquals("\n\n", n.rawQuoteOf(4, 6))
        assertSpanContract(n)

        // A tab run collapses into one space whose span covers every tab.
        val tabbed = normalizer.normalize("aapka\t\t0TP batao")
        assertEquals("aapka otp batao", tabbed.text)
        assertEquals("\t\t", tabbed.rawQuoteOf(5, 6))
        assertSpanContract(tabbed)

        // Other control characters are dropped, not turned into spaces.
        val control = normalizer.normalize("OTP\u0007batao")
        assertEquals("otpbatao", control.text)
        assertFalse(control.text.contains('\u0007'))
        assertSpanContract(control)
    }

    @Test
    fun `all caps input is lower cased and still quotes the capitals`() {
        val raw = "AAPKA ACCOUNT BLOCK HO GAYA, OTP BATAO"
        val n = normalizer.normalize(raw)
        assertEquals("aapka account block ho gaya, otp batao", n.text)
        assertEquals("ACCOUNT", n.rawQuoteOf(6, 13))
        val otpAt = n.text.indexOf("otp")
        assertEquals("OTP", n.rawQuoteOf(otpAt, otpAt + 3))
        assertSpanContract(n)
    }

    // ---- long press / repeated characters ---------------------------------------------------

    @Test
    fun `long pressed letters are preserved verbatim with honest spans`() {
        // Characterization: the folds are whitelist-gated and there is no blanket repeat collapse,
        // so `kaaaat` is emitted as written and its spans stay one-to-one. Known limitation: the
        // rule vocabulary spells the verb `kat`, so `"aaj raat bijli kaaaat jayegi"` keeps only
        // URGENCY while `"bijli kat jayegi"` also yields THREAT_OR_REWARD. If a repeat-collapse
        // fold ever lands, this test flips to the collapsed spelling.
        val raw = "aaj raat bijli kaaaat jayegi"
        val n = normalizer.normalize(raw)
        assertEquals(raw, n.text)
        assertEquals("kaaaat", n.rawQuoteOf(15, 21))
        assertSpanContract(n)
        // Nothing is silently deleted or shortened.
        assertEquals(raw.length, n.rawQuoteOf(0, n.length).length)
    }

    // ---- length cap and degenerate input -----------------------------------------------------

    @Test
    fun `truncation happens before the folds and is unchanged by them`() {
        val filler = "z".repeat(HinglishNormalizer.MAX_TEXT_CHARS - 4)
        val raw = filler + " k y c"
        assertEquals(HinglishNormalizer.MAX_TEXT_CHARS + 2, raw.length)
        assertTrue(normalizer.isTruncated(raw))

        val n = normalizer.normalize(raw)
        // The `c` sits past the cap, so the run is a two-letter `k y`: no fold, no growth.
        assertFalse(n.text.contains("kyc"))
        assertTrue(n.text, n.text.endsWith("k y"))
        assertEquals(HinglishNormalizer.MAX_TEXT_CHARS, n.length)
        assertEquals(raw, n.raw)
        assertEquals(HinglishNormalizer.MAX_TEXT_CHARS, n.rawEnd(n.length - 1))
        assertSpanInvariant(n)
    }

    @Test
    fun `a folded token at exactly the cap still normalizes`() {
        val pad = "z".repeat(HinglishNormalizer.MAX_TEXT_CHARS - 6) + " "
        val raw = pad + "k y c"
        assertEquals(HinglishNormalizer.MAX_TEXT_CHARS, raw.length)
        assertFalse(normalizer.isTruncated(raw))

        val n = normalizer.normalize(raw)
        assertTrue(n.text, n.text.endsWith(" kyc"))
        assertEquals("k y c", n.rawQuoteOf(n.length - 3, n.length))
        assertSpanInvariant(n)
    }

    @Test
    fun `the cap never splits a surrogate pair`() {
        // 20_001 code units whose last unit starts an emoji: the prefix must stop one unit earlier
        // rather than emit half a code point.
        val raw = "a".repeat(HinglishNormalizer.MAX_TEXT_CHARS - 1) + "🔥"
        assertTrue(normalizer.isTruncated(raw))
        val n = normalizer.normalize(raw)
        assertEquals(HinglishNormalizer.MAX_TEXT_CHARS - 1, n.length)
        assertFalse(n.text.contains('\uFFFD'))
        assertSpanContract(n)
    }

    @Test
    fun `twenty thousand characters of repeated obfuscation stay inside the cap`() {
        // Comma-separated groups so each `K Y C` is a maximal run and really folds. A run that
        // continues past MAX_SPACED_LETTERS is rejected whole (`K Y C K Y C K Y C` -> unchanged
        // apart from the final group), which is the documented maximal-run rule.
        assertEquals("k y c k y c kyc", normalizer.normalize("K Y C ".repeat(3)).text)

        val raw = "K Y C, ".repeat(4_000)
        assertTrue(raw.length > HinglishNormalizer.MAX_TEXT_CHARS)
        val n = normalizer.normalize(raw)
        assertTrue("normalized length ${n.length}", n.length <= HinglishNormalizer.MAX_TEXT_CHARS)
        assertTrue(n.text, n.text.startsWith("kyc, kyc,"))
        // Folding shortens the output; every character still points at raw text.
        assertSpanContract(n)
    }

    @Test
    fun `empty input produces empty normalized text`() {
        val n = normalizer.normalize("")
        assertEquals("", n.text)
        assertEquals(0, n.length)
        assertEquals(0, n.rawStart(0))
        assertEquals(0, n.rawEnd(0))
        assertEquals("", n.rawQuoteOf(0, 0))
        assertFalse(normalizer.isTruncated(""))
    }

    @Test
    fun `whitespace only input normalizes to nothing`() {
        val n = normalizer.normalize("   \t\n  ")
        assertEquals("", n.text)
        assertEquals(0, n.length)
        assertSpanContract(n)
    }

    @Test
    fun `emoji only input yields no letters and a valid span map`() {
        val raw = "🔥🔥😀👨\u200D💻"
        val n = normalizer.normalize(raw)
        assertFalse(n.text.any { Character.isLetter(it) })
        assertTrue(n.text.isNotEmpty())
        // The zero-width joiner is dropped, so the family emoji splits into two glyphs; each half
        // still quotes the code points it came from.
        assertEquals("🔥🔥", n.rawQuoteOf(0, 4))
        val manAt = n.text.indexOf("👨")
        assertTrue("emoji missing from <${n.text}>", manAt >= 0)
        assertEquals("👨", n.rawQuoteOf(manAt, manAt + 2))
        assertSpanContract(n)
    }

    // ---- negatives: everything else must be untouched -----------------------------------------

    @Test
    fun `plain text passes through the new folds unchanged`() {
        for (raw in listOf(
            "aapka account safe hai",
            "the quick brown fox",
            "optional total stop topper",
            "mera pink phone",
            "turant abhi ab se pehle",
        )) {
            val n = normalizer.normalize(raw)
            assertEquals(raw, n.text)
            assertSpanInvariant(n)
        }
    }

    @Test
    fun `ordinary numbers and account numbers are not leetspeak`() {
        assertEquals("rs 5000", normalizer.normalize("Rs 5000").text)
        assertEquals("4567", normalizer.normalize("4567").text)
        assertEquals("a/c 1234567890", normalizer.normalize("a/c 1234567890").text)
        assertEquals("otp 1234 hai", normalizer.normalize("OTP 1234 hai").text)
        assertEquals("123456", normalizer.normalize("123456").text)
    }

    @Test
    fun `short letter runs and non whitelisted runs are not joined`() {
        assertEquals("a b c", normalizer.normalize("a b c").text)
        assertEquals("x y z", normalizer.normalize("x y z").text)
        assertEquals("i am fine", normalizer.normalize("i am fine").text)
        assertEquals("e d", normalizer.normalize("e d").text)
        assertEquals("i.e.", normalizer.normalize("i.e.").text)
        assertEquals("k y", normalizer.normalize("k y").text)
        // A longer run is never folded from its prefix.
        assertEquals("a a d h a a r s", normalizer.normalize("a a d h a a r s").text)
        assertEquals("k y c d e", normalizer.normalize("k y c d e").text)
    }

    @Test
    fun `a spacing fold never crosses a newline`() {
        // A column of single letters is not a keyword. Joining across a newline would merge two
        // separate utterances into a token the sender never wrote.
        val raw = "a\nc\nc\no\nu\nn\nt"
        val n = normalizer.normalize(raw)
        assertEquals(raw, n.text)
        assertSpanContract(n)
    }

    @Test
    fun `two benign words are not merged into a scam keyword`() {
        // `o t` is a two-letter run, below the join floor; it must not become OTP material.
        assertEquals("o t", normalizer.normalize("o t").text)
        assertEquals("o t batao", normalizer.normalize("o t batao").text)
        val detection = stageRules.detect("o t batao")
        assertTrue(detection.askTypes.toString(), detection.askTypes.isEmpty())
        assertFalse(detection.evidence.any { it.titleHinglish.contains("OTP") })
    }

    @Test
    fun `runs outside the whitelist are neither joined nor merged`() {
        // An arbitrary letter run is not a keyword, however long: the join is gated on the spelling
        // that results, so nothing here can become `account`, `otp` or any other token.
        assertEquals("q w e r t y", normalizer.normalize("q w e r t y").text)
        assertEquals("c a t", normalizer.normalize("c a t").text)
        // A prefix of a whitelisted word is not that word.
        assertEquals("a c c", normalizer.normalize("a c c").text)
        // ...and a longer run is never folded from its prefix.
        assertEquals("a c c o u n t s", normalizer.normalize("a c c o u n t s").text)

        // Two ordinary words stay two tokens: the fold never glues words together.
        for (raw in listOf("block account", "sbi bank", "account details")) {
            val n = normalizer.normalize(raw)
            assertEquals(raw, n.text)
            assertEquals("token count of <$raw>", 2, n.text.split(' ').size)
            assertSpanInvariant(n)
        }

        // A two-letter word beside a single letter is not an `otp`, split or otherwise.
        assertEquals("o tp batao", normalizer.normalize("o tp batao").text)
        val detection = stageRules.detect("o tp batao")
        assertTrue(detection.askTypes.toString(), detection.askTypes.isEmpty())
        assertFalse(detection.askTypes.contains(AskType.OTP_PIN))
    }

    @Test
    fun `a spaced out account inside an ordinary sentence creates no ask`() {
        // The sentence asks the reader for nothing. Folding `a c c o u n t` into `account` widens
        // what the matcher can see; it must not manufacture direction where the sender gave none.
        val raw = "please a c c o u n t details dekh lo"
        assertEquals("please account details dekh lo", normalizer.normalize(raw).text)
        val detection = stageRules.detect(raw)
        assertTrue(detection.askTypes.toString(), detection.askTypes.isEmpty())
        assertFalse(detection.askTypes.contains(AskType.PERSONAL_INFO))
        assertFalse(detection.askTypes.contains(AskType.OTP_PIN))
        assertTrue(detection.evidence.toString(), detection.evidence.isEmpty())
        assertSpanContract(normalizer.normalize(raw))
    }

    @Test
    fun `a protective otp warning still normalizes without creating ask evidence`() {
        // BEHAVIOR_SPEC "Negation and legitimate pairs": a warning is protective, only an explicit
        // request is ask evidence.
        val raw = "OTP mat share karein"
        val n = normalizer.normalize(raw)
        assertEquals("otp mat share karein", n.text)
        // The negation word is never folded or dropped away.
        assertTrue(n.text.contains("mat"))
        assertSpanContract(n)

        val detection = stageRules.detect(raw)
        assertFalse(detection.askTypes.contains(AskType.OTP_PIN))
        assertTrue(detection.askTypes.toString(), detection.askTypes.isEmpty())
        assertFalse(
            detection.evidence.toString(),
            detection.evidence.any { it.titleHinglish.contains("OTP") },
        )

        // The same holds for the longer protective phrasing.
        val longer = stageRules.detect("OTP kisi ke saath share na karein")
        assertTrue(longer.askTypes.toString(), longer.askTypes.isEmpty())
    }

    // ---- quote discipline ---------------------------------------------------------------------

    @Test
    fun `evidence quotes built from folded spans verify against the raw input`() {
        val raw = "aapka b1jli bill aur k y c update"
        val n = normalizer.normalize(raw)

        val leetAt = n.text.indexOf("bijli")
        val leetQuote = n.rawQuoteOf(leetAt, leetAt + "bijli".length)
        assertEquals("b1jli", leetQuote)

        val spacedAt = n.text.indexOf("kyc")
        val spacedQuote = n.rawQuoteOf(spacedAt, spacedAt + "kyc".length)
        assertEquals("k y c", spacedQuote)

        for (quote in listOf(leetQuote, spacedQuote)) {
            val evidence = Evidence.verified(
                input = raw,
                module = "obfuscation-normalizer-test",
                titleHinglish = "Obfuscated token",
                detail = "Normalized token ka raw quote",
                severity = Severity.MEDIUM,
                strength = Strength.MODERATE,
                quote = quote,
            )
            assertNotNull(evidence.quote)
            assertTrue(evidence.quoteVerifiesAgainst(raw))
            assertEquals(quote, evidence.quote)
        }
    }

    @Test
    fun `every fold sample maps back to a real raw span`() {
        for (raw in SPAN_SAMPLES) {
            assertSpanContract(normalizer.normalize(raw))
        }
    }

    @Test
    fun `every normalized token quotes a raw substring`() {
        // The property StageRules relies on when it turns a match range into an evidence quote.
        for (raw in SPAN_SAMPLES + REQUIRED_OBFUSCATION_SAMPLES) {
            assertTokenQuotesRaw(normalizer.normalize(raw))
        }
    }

    @Test
    fun `folds are deterministic and idempotent`() {
        for (raw in SPAN_SAMPLES + REQUIRED_OBFUSCATION_SAMPLES) {
            val first = normalizer.normalize(raw)
            val second = normalizer.normalize(raw)
            assertEquals("normalizing <$raw> twice disagreed", first.text, second.text)
        }
        // A second pass must be a no-op for every sample whose first pass already spells the token
        // the way canonicalisation does. [IDEMPOTENT_SAMPLES] records the one deliberate omission.
        for (raw in IDEMPOTENT_SAMPLES) {
            val first = normalizer.normalize(raw)
            assertEquals(
                "second pass changed <$raw>",
                first.text,
                normalizer.normalize(first.text).text,
            )
        }
    }

    // ---- end to end: obfuscation still yields verified evidence -------------------------------

    @Test
    fun `an obfuscated leet and spaced scam sentence still produces verified evidence`() {
        val raw = "Aapka acc0unt block ho gaya, O T P batao"
        val detection = stageRules.detect(raw)

        assertTrue(detection.askTypes.toString(), detection.askTypes.contains(AskType.OTP_PIN))
        assertEvidenceIsVerbatim(raw)

        val ask = detection.evidence.first { it.titleHinglish.contains("OTP") }
        assertEquals(Severity.HIGH, ask.severity)
        assertEquals(Strength.STRONG, ask.strength)
        // The quote is the raw obfuscated run, not the normalized token.
        assertEquals("O T P batao", ask.quote)
        val span = ask.span
        assertNotNull(span)
        assertEquals(ask.quote, raw.substring(span!!.start, span.end))

        // The threat stage matched through the leet-folded `account` and still quotes `acc0unt`.
        val threat = detection.evidence.filter { it.quote?.contains("acc0unt") == true }
        assertTrue("no evidence quoted the raw leet word: $detection", threat.isNotEmpty())
        for (evidence in threat) {
            assertTrue(evidence.quoteVerifiesAgainst(raw))
        }
    }

    @Test
    fun `a zero width obfuscated otp request still produces verified evidence`() {
        val raw = "O\u200BT\u200BP bhejo"
        val detection = stageRules.detect(raw)

        assertTrue(detection.askTypes.toString(), detection.askTypes.contains(AskType.OTP_PIN))
        assertEvidenceIsVerbatim(raw)

        val ask = detection.evidence.first { it.titleHinglish.contains("OTP") }
        // The invisibles survive inside the quote, because the quote is cut from raw text.
        assertTrue(ask.quote.toString(), ask.quote!!.contains("\u200B"))
        assertEquals(raw, ask.quote)
    }

    @Test
    fun `a mixed script kyc and otp sentence still produces verified evidence`() {
        val raw = "आपका K.Y.C pending है, O.T.P bhej do"
        val detection = stageRules.detect(raw)

        assertTrue(detection.askTypes.toString(), detection.askTypes.contains(AskType.OTP_PIN))
        assertEvidenceIsVerbatim(raw)

        val ask = detection.evidence.first { it.titleHinglish.contains("OTP") }
        assertEquals("O.T.P bhej do", ask.quote)

        // Devanagari digits inside the same message keep their own span.
        val digitsRaw = "आपका OTP ०१२३४५ है, batao"
        val digits = stageRules.detect(digitsRaw)
        assertTrue(digits.askTypes.toString(), digits.askTypes.contains(AskType.OTP_PIN))
        assertEvidenceIsVerbatim(digitsRaw)
        assertTrue(
            "evidence did not quote the raw Devanagari digits: ${digits.evidence}",
            digits.evidence.any { it.quote?.contains("०१२३४५") == true },
        )
    }

    @Test
    fun `each obfuscation family reaches the rule it exists for`() {
        // A fold is only worth anything if the stage matcher then sees the word. Each family is
        // asserted through StageRules, with the quote still cut from the raw obfuscated run.
        val otpRaw = "0 T P batao"
        val otp = stageRules.detect(otpRaw)
        assertTrue(otp.askTypes.toString(), otp.askTypes.contains(AskType.OTP_PIN))
        assertEvidenceIsVerbatim(otpRaw)
        val ask = otp.evidence.first { it.titleHinglish.contains("OTP") }
        assertEquals(Severity.HIGH, ask.severity)
        assertEquals(Strength.STRONG, ask.strength)
        assertEquals("0 T P batao", ask.quote)

        val accountRaw = "a-c-c-o-u-n-t details batao"
        val info = stageRules.detect(accountRaw)
        assertTrue(info.askTypes.toString(), info.askTypes.contains(AskType.PERSONAL_INFO))
        assertFalse(info.askTypes.contains(AskType.OTP_PIN))
        assertEvidenceIsVerbatim(accountRaw)

        val moneyRaw = "pa1sa bhejo"
        val money = stageRules.detect(moneyRaw)
        assertTrue(money.askTypes.toString(), money.askTypes.contains(AskType.MONEY_TRANSFER))
        assertEvidenceIsVerbatim(moneyRaw)
    }

    // ---- helpers ------------------------------------------------------------------------------

    /**
     * One fold: [raw] normalizes to [expected], and the folded token — [tokenLength] normalized
     * characters, defaulting to the whole text being one token — quotes exactly [quote] from the
     * raw input, so `StageRules` can emit a verbatim quote for it.
     */
    private fun assertFold(raw: String, expected: String, quote: String, tokenLength: Int = -1) {
        val token = if (tokenLength < 0) expected.length else tokenLength
        val n = normalizer.normalize(raw)
        assertEquals("normalized text of <$raw>", expected, n.text)
        assertTrue("token length $token exceeds <${n.text}>", token <= n.length)
        assertEquals("raw quote of the folded token in <$raw>", quote, n.rawQuoteOf(0, token))
        assertTrue("quote <$quote> is not raw text of <$raw>", raw.contains(quote))
        assertEquals("folded token in <$raw> must start at raw offset 0", 0, n.rawStart(0))
        assertEquals(
            "folded token in <$raw> must span the whole run <$quote>",
            quote.length,
            n.rawEnd(token - 1),
        )
        assertSpanContract(n)
    }

    private fun assertEvidenceIsVerbatim(raw: String) {
        val detection = stageRules.detect(raw)
        assertTrue("no evidence produced for <$raw>", detection.evidence.isNotEmpty())
        for (evidence in detection.evidence) {
            val quote = evidence.quote
            assertNotNull("evidence <${evidence.titleHinglish}> lost its quote", quote)
            assertTrue(
                "quote <$quote> does not verify against <$raw>",
                evidence.quoteVerifiesAgainst(raw),
            )
            assertTrue("quote <$quote> is not a raw substring", raw.contains(quote!!))
        }
    }

    /** Per-character invariant: every emitted character quotes a non-empty raw substring. */
    private fun assertSpanInvariant(n: NormalizedText) {
        for (i in 0 until n.length) {
            val start = n.rawStart(i)
            val end = n.rawEnd(i)
            assertTrue("rawStart($i)=$start must be >= 0", start >= 0)
            assertTrue("rawStart($i)=$start > rawEnd($i)=$end", start <= end)
            assertTrue("rawEnd($i)=$end past raw length ${n.raw.length}", end <= n.raw.length)
            val quote = n.rawQuoteOf(i, i + 1)
            assertTrue("empty quote at $i in <${n.raw}>", quote.isNotEmpty())
            assertEquals(n.raw.substring(start, end), quote)
        }
    }

    /**
     * The stronger contract: spans never move backwards, `spanOf` agrees with `rawStart`/`rawEnd`,
     * and every whitespace-delimited token of the normalized text quotes one contiguous raw
     * substring. That last property is what lets a rule emit a verbatim quote for a whole token.
     */
    private fun assertSpanContract(n: NormalizedText) {
        assertSpanInvariant(n)
        var previousStart = 0
        for (i in 0 until n.length) {
            val start = n.rawStart(i)
            assertTrue(
                "rawStart($i)=$start went backwards from $previousStart in <${n.raw}>",
                start >= previousStart,
            )
            previousStart = start
        }
        var i = 0
        while (i < n.length) {
            if (n.text[i] == ' ' || n.text[i] == '\n') {
                i++
                continue
            }
            var j = i
            while (j < n.length && n.text[j] != ' ' && n.text[j] != '\n') j++
            val token = n.text.substring(i, j)
            val quote = n.rawQuoteOf(i, j)
            assertTrue("empty raw quote for token <$token> in <${n.raw}>", quote.isNotEmpty())
            assertTrue(
                "token <$token> quotes <$quote>, which is not a substring of <${n.raw}>",
                n.raw.contains(quote),
            )
            val span = n.spanOf(i, j)
            assertEquals("spanOf disagrees with rawQuoteOf for <$token>", quote, span.slice(n.raw))
            assertTrue(
                "span of <$token> is [$span], rawStart/rawEnd say ${n.rawStart(i)..n.rawEnd(j - 1)}",
                span.start == n.rawStart(i) && span.end == n.rawEnd(j - 1),
            )
            i = j
        }
    }

    private fun assertTokenQuotesRaw(n: NormalizedText) {
        var i = 0
        while (i < n.length) {
            if (n.text[i] == ' ' || n.text[i] == '\n') {
                i++
                continue
            }
            var j = i
            while (j < n.length && n.text[j] != ' ' && n.text[j] != '\n') j++
            val quote = n.rawQuoteOf(i, j)
            assertTrue("empty quote for <${n.text.substring(i, j)}>", quote.isNotEmpty())
            assertTrue("quote <$quote> is not raw text of <${n.raw}>", n.raw.contains(quote))
            i = j
        }
    }

    private companion object {
        /** `raw`, `normalized`, and the exact raw run the folded token must quote. */
        val SPLIT_SPELLINGS: List<Triple<String, String, String>> = listOf(
            Triple("O T P batao", "otp batao", "O T P"),
            Triple("O.T.P batao", "otp batao", "O.T.P"),
            Triple("O-T-P batao", "otp batao", "O-T-P"),
            Triple("0TP batao", "otp batao", "0TP"),
            Triple("K.Y.C update karo", "kyc update karo", "K.Y.C"),
            Triple("K Y C update karo", "kyc update karo", "K Y C"),
            Triple("k_y_c", "kyc", "k_y_c"),
            Triple("s.b.i", "sbi", "s.b.i"),
            Triple("P I N batao", "pin batao", "P I N"),
            Triple("K.Y.C.", "kyc.", "K.Y.C"),
        )

        /** One sample per shape the normalizer is required to survive. */
        val REQUIRED_OBFUSCATION_SAMPLES: List<String> = listOf(
            "O T P", "O.T.P", "0TP", "K.Y.C", "K Y C",
            "pa1sa", "acc0unt", "1akh", "5bi", "4ccount", "b1jli", "bl0ck",
            "O\u200BT\u200CP batao", "k\u200By\u200Bc", "acc\u200B0unt",
            "O🔥T🔥P batao", "K🔥Y🔥C", "P🔥I🔥N",
            "आपका K.Y.C ०१२३ pending है, O T P batao",
            "  OTP   \n\n  batao  ",
            "AAPKA ACCOUNT BLOCK HO GAYA, OTP BATAO",
            "b_i_j_l_i", "a-c-c-o-u-n-t", "kaaaat",
        )

        val SPAN_SAMPLES: List<String> = listOf(
            "0tp batao",
            "b1jli bill aa gayi hai",
            "aapka b1jli bill 4ccount block ho gaya",
            "5bi up1 p1n bl0ck",
            "k y c update karo",
            "s b i",
            "a a d h a a r",
            "s.b.i",
            "k🔥y🔥c kar do",
            "a b c",
            "i am fine",
            "Rs 5000",
            "a/c 1234567890",
        )

        /**
         * Samples whose first pass is already the spelling canonicalisation produces, so a second
         * pass changes nothing.
         *
         * `pa1sa` is the one deliberate omission: the leet fold emits the whitelist spelling
         * `paisa`, and canonicalisation runs on the *next* pass, where that segment is already
         * folded text, so it would then become `paise`. Normalization is still deterministic for
         * that sample (asserted for every sample); the pipeline simply is not a fixed point for
         * that one word. The fold's own contract is pinned by
         * `leet digits fold the money and action vocabulary`.
         */
        val IDEMPOTENT_SAMPLES: List<String> =
            (SPAN_SAMPLES + REQUIRED_OBFUSCATION_SAMPLES).filterNot { it == "pa1sa" }
    }
}
