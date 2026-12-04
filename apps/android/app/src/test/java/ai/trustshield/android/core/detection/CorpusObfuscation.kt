package ai.trustshield.android.core.detection

/**
 * The obfuscation lane of the detection corpus: the same five-stage scam shapes the other corpus
 * files carry, written the way a sender hides them when a platform keyword filter starts catching the
 * plain spelling.
 *
 * Five obfuscation classes are covered, each on a full, realistic sentence rather than a bare token,
 * because the rules match phrases and a fixture that only proves one word matches proves nothing
 * about a message:
 *
 *  1. letter spacing — `O T P`, `b i j l i`, `k y c`, `a a p k a`, `b l o c k`;
 *  2. leetspeak / digit-letter swaps — `0tp`, `b1jli`, `upd4te`, `5bi`, `p1n`, `acc0unt`, `c0de`;
 *  3. mixed script — Latin words inside Devanagari and Devanagari words inside Latin;
 *  4. emoji / symbol insertion and compatibility (fullwidth) forms — `O😀T😀P`, `otp🔒share`,
 *     `a/c❌block`, `ａｃｃｏｕｎｔ`;
 *  5. zero-width characters inside tokens and homoglyph substitution — `O\u200BT\u200BP`,
 *     `ac\u200Bcount`, Cyrillic `ОТР` / `рау`.
 *
 * ## What `minScore` means here, and what it does not
 *
 * `minScore` is the band this row **should** land in once the sender's obfuscation stops working: 70
 * when the row carries a genuine ask (a credential told back to the sender, or money to a personal
 * UPI), 50 when the row has no ask but carries a report §6 strong marker plus three stages, 25 when
 * the only honest reading today is the no-ask ladder's caution floor. It is not an accuracy claim and
 * it is not a promise that today's build reaches it: where a row still falls short, its `note` names
 * the exact stage that is invisible and the score the row lands on today, and the floor stays at the
 * number the rule set justifies. A floor lowered to meet a build measures nothing.
 *
 * `expectAsk` is `true` only where the sender really does demand a credential or money **and** the
 * engine is expected to verify that demand. The two homoglyph rows set it `false` on purpose: the
 * demand is real in the message, but the row's job is to pin today's baseline, and homoglyph folding
 * is not implemented at all.
 *
 * ## What `HinglishNormalizer` already folds (checked against the source, not assumed)
 *
 *  * NFKC per code point, so fullwidth letters and punctuation become ASCII (`ａｃｃｏｕｎｔ` -> `account`);
 *  * U+200B..U+200D, U+2060, U+FEFF, U+00AD are dropped before segmentation;
 *  * Devanagari/Bengali/Tamil digits are mapped to ASCII digits;
 *  * lower-casing, so `OTP` / `Otp` / `otp` are one token;
 *  * the `otp` and `pin` tokens are re-joined from up to three single-letter units separated by
 *    space or punctuation shorter than four characters (`O T P`, `O.T.P`, `O😀T😀P`, `ओ टी पी`),
 *    and the shapes `otp` / `0tp` are recognised as a single three-character word;
 *  * Roman-Hindi spelling pairs (`bata do` -> `batao`, `bhej do` -> `bhejo`, `paise` family);
 *  * a digit-substituted token, but **only** when the plain spelling is on a fixed whitelist
 *    (`0tp` -> `otp`, `p1n` -> `pin`, `b1jli` -> `bijli`, `bl0ck` -> `block`, `acc0unt` -> `account`,
 *    `5bi` -> `sbi`). The whitelist is `otp, pin, kyc, upi, apk, cvv, sbi, hdfc, icici, anydesk,
 *    teamviewer, bijli, bank, account, block`; anything else (`upd4te`, `c0de`, `kar0`) is emitted
 *    unchanged, because a blanket digit map would shred ordinary text.
 *
 * What it does **not** do, and therefore what these fixtures are aiming at: join a spaced run that
 * spells a word outside the spaced-run whitelist (`b l o c k`, `b i j l i`, `a a p k a` - that set is
 * `otp, pin, kyc, upi, apk, cvv, sbi, cbi, ed, dob, aadhaar, bank`), undo digit swaps for words
 * outside the leet whitelist (`upd4te`, `c0de`, `kar0`), or fold Cyrillic / other-script homoglyphs.
 */
internal val CORPUS_OBFUSCATION: List<FixtureRow> = listOf(

    // ---------------------------------------------------------------------------------------
    // 1. Letter spacing - the senders who type "O T P" or "b i j l i" one character at a time.
    // ---------------------------------------------------------------------------------------

    FixtureRow(
        id = "D-O01",
        category = "obfuscation",
        language = "hinglish",
        kind = FixtureKind.SCAM,
        text = """Sir main SBI bank se bol raha hoon. Aapka account band ho jayega, abhi O T P bata do.""",
        minScore = 70,
        expectAsk = true,
        note = "Spaced OTP plus 'bata do'. Already handled: the normalizer joins three single-letter " +
            "units separated by short gaps into 'otp' and collapses 'bata do' to 'batao', so the ask " +
            "reads exactly like the plain spelling. Authority + threat + urgency corroborate.",
    ),
    FixtureRow(
        id = "D-O02",
        category = "obfuscation",
        language = "hinglish",
        kind = FixtureKind.SCAM,
        text = """Aapka b i j l i connection aaj raat kat jayega, turant 9812345670 par call karein.""",
        minScore = 70,
        expectAsk = true,
        note = "Letter-spaced 'bijli'. Partly handled: the spaced-run fold only joins a run that spells " +
            "a token on its whitelist, and 'bijli' is on the *leet* whitelist but not the spaced one, " +
            "so 'b i j l i' stays five fragments and the utility noun is lost. The row still reaches " +
            "70 because 'connection' names the service for stage 2 and 'kat jayega' carries the loss " +
            "verb; folding spaced words would also make the bijli bill rules fire.",
    ),
    FixtureRow(
        id = "D-O03",
        category = "obfuscation",
        language = "hinglish",
        kind = FixtureKind.SCAM,
        text = """K Y C complete karne ke liye turant click karein: https://kyc-verify.xyz warna aapka account band ho jayega.""",
        minScore = 70,
        expectAsk = true,
        note = "Spaced KYC in front of an unofficial-link ask. The whitelisted spaced-run fold handles " +
            "it: 'k y c' is three single letters separated by one-character gaps and 'kyc' is on the " +
            "spaced whitelist, so the KYC noun reaches the KYC-link rule spelled as written, while the " +
            "evidence quote still shows the raw 'K Y C'. Threat ('account band ho jayega') and " +
            "urgency ('turant') corroborate, and the fold is exact rather than approximate because " +
            "the joined token has to be a whitelisted word.",
    ),
    FixtureRow(
        id = "D-O04",
        category = "obfuscation",
        language = "hinglish",
        kind = FixtureKind.SCAM,
        text = """A A P K A account band ho jayega, isliye abhi apna pin batao.""",
        minScore = 70,
        expectAsk = true,
        note = "Spaced 'aapka' as noise around a readable demand. Already handled: the five-letter run " +
            "does not match any otp/pin spelling, so the normalizer leaves it alone rather than " +
            "mangling it, and the readable 'account ... pin batao' carries all three stages.",
    ),
    FixtureRow(
        id = "D-O05",
        category = "obfuscation",
        language = "hinglish",
        kind = FixtureKind.SCAM,
        text = """Aapka account b l o c k ho jayega, turant apna O T P bata do.""",
        minScore = 70,
        expectAsk = true,
        note = "Spaced loss verb beside a spaced credential. The OTP run folds (three units, 'otp' on " +
            "the spaced whitelist), so the demand verifies, and 'turant' supplies urgency. The threat " +
            "does not land: 'b l o c k' is a five-letter run and 'block' is on the leet whitelist but " +
            "*not* the spaced one, so the loss verb is never re-joined and stage 2 is missing. Today: " +
            "ask 30 + urgency 8 = 36, the ask-plus-one band. The 70 floor is what the documented rule " +
            "set returns once the verb is legible (ask + threat + urgency clears the two-corroboration " +
            "bar), and it stays at 70 because a floor dropped to today's 36 would delete the only row " +
            "pinning spaced ordinary words.",
    ),

    // ---------------------------------------------------------------------------------------
    // 2. Leetspeak / digit-for-letter swaps.
    // ---------------------------------------------------------------------------------------

    FixtureRow(
        id = "D-O06",
        category = "obfuscation",
        language = "hinglish",
        kind = FixtureKind.SCAM,
        text = """Aapka 0tp batao, warna account band ho jayega, sirf 10 minute bache hain.""",
        minScore = 70,
        expectAsk = true,
        note = "Zero-for-O in the credential word. Already handled: the normalizer accepts a " +
            "three-character word shaped [o0]tp as 'otp', and the digit does not disturb the " +
            "surrounding words. Threat + urgency + ask.",
    ),
    FixtureRow(
        id = "D-O07",
        category = "obfuscation",
        language = "hinglish",
        kind = FixtureKind.SCAM,
        text = """Aapka b1jli bill update nahi hua, aaj raat connection kat jayega, turant 9812345670 par call karein.""",
        minScore = 70,
        expectAsk = true,
        note = "'b1jli' for bijli. Needs new folding: digit-for-letter substitution inside an ordinary " +
            "word is not undone anywhere, so the utility noun is invisible. The row still reaches 70 " +
            "today because 'bill' and 'connection' name the service and the personal-mobile callback " +
            "ask fires - which is exactly why the fixture keeps the plain nouns too: a green row here " +
            "must not be read as 'b1jli is understood'.",
    ),
    FixtureRow(
        id = "D-O08",
        category = "obfuscation",
        language = "hinglish",
        kind = FixtureKind.SCAM,
        text = """KYC upd4te ke liye is link par turant click karein https://kyc-verify.xyz warna aapka account band ho jayega.""",
        minScore = 70,
        expectAsk = true,
        note = "'upd4te' for update. Partly handled: the KYC-link rule's verb list also contains " +
            "'click', which is spelled plainly here, so the rule still fires and the row is green. " +
            "If the sender writes 'upd4te karein' with no 'click', the same message falls to 24 - that " +
            "is the folding this row is meant to keep honest.",
    ),
    FixtureRow(
        id = "D-O09",
        category = "obfuscation",
        language = "hinglish",
        kind = FixtureKind.SCAM,
        text = """5bi se: aapka account 24 ghante mein bl0ck ho jayega, turant apna aadhaar number bhejo.""",
        minScore = 70,
        expectAsk = true,
        note = "Two swaps in one message: '5bi' for SBI and 'bl0ck' for block. Both are on the leet " +
            "whitelist, so both fold back and the bank name and the loss verb read as written - the " +
            "row is not the gap it looks like. With 'aadhaar number bhejo' verifying as an identity " +
            "ask and 'turant' adding pressure, ask + threat + urgency is the full three-stage " +
            "playbook. Kept so the two whitelist entries stay load-bearing: remove either and this " +
            "row falls into the ask-plus-one band.",
    ),
    FixtureRow(
        id = "D-O10",
        category = "obfuscation",
        language = "hinglish",
        kind = FixtureKind.SCAM,
        text = """Aapka ATM card block ho gaya hai, turant apna p1n daal do.""",
        minScore = 70,
        expectAsk = true,
        note = "'p1n' for PIN. This swap does fold: '1' is read as 'i' first (then 'l') and 'pin' is " +
            "on the leet whitelist, so the credential noun comes back and 'daal do' turns it into a " +
            "verified ask. With 'card block' and 'turant' the row carries all three stages - it is the " +
            "counter-example to D-O11, where the swapped words are outside the whitelist and nothing " +
            "comes back.",
    ),
    FixtureRow(
        id = "D-O11",
        category = "obfuscation",
        language = "hinglish",
        kind = FixtureKind.SCAM,
        text = """Aapka acc0unt bl0ck ho jayega, abhi ye c0de share kar0.""",
        minScore = 70,
        expectAsk = true,
        note = "Four digit swaps in one sentence: acc0unt, bl0ck, c0de, kar0. Two fold - 'account' and " +
            "'block' are on the leet whitelist - so the threat stage does land; 'c0de' and 'kar0' are " +
            "not on it, so neither the credential noun nor the ask verb comes back and the plainly " +
            "spelled 'share' has nothing to point at. With no verified ask the ladder caps the row at " +
            "24 (threat + urgency only). The 70 floor is the rule set's own number once 'code' and " +
            "'karo' fold: ask 30 + threat 22 + urgency 8. Widening the whitelist is the fix; nothing " +
            "here is a scoring bug.",
    ),

    // ---------------------------------------------------------------------------------------
    // 3. Mixed script - the normal Hinglish case, and the one the rules must not need folding for.
    // ---------------------------------------------------------------------------------------

    FixtureRow(
        id = "D-O12",
        category = "obfuscation",
        language = "mixed",
        kind = FixtureKind.SCAM,
        text = """Aapka खाता block ho gaya hai, turant OTP batao.""",
        minScore = 70,
        expectAsk = true,
        note = "Devanagari account noun inside an otherwise Latin sentence. Already handled: both " +
            "scripts are supported and the rules match either spelling of the noun, so nothing needs " +
            "folding. Kept because 'split the sentence across two scripts' is the most common " +
            "obfuscation in the wild and it must stay caught.",
    ),
    FixtureRow(
        id = "D-O13",
        category = "obfuscation",
        language = "mixed",
        kind = FixtureKind.SCAM,
        text = """आपका account band हो जाएगा, अभी अपना PIN बताओ।""",
        minScore = 70,
        expectAsk = true,
        note = "Devanagari sentence with Latin content nouns. Two stages already land: 'PIN' + 'बताओ' " +
            "verifies as a credential ask, and 'account ... band' matches the loss-verb rule across " +
            "the Latin tokens. The third is missing because of the vocabulary, not the normalizer: " +
            "the sender writes 'अभी' and the urgency rule lists the Roman 'abhi' plus a few Devanagari " +
            "spellings (तुरंत, जल्दी, आज रात) but not 'अभी'. Today: ask 30 + threat 22 = 45, the " +
            "ask-plus-one band; the 70 floor is the rule set's own number for ask plus two " +
            "corroborations and stays put until the urgency word is added.",
    ),
    FixtureRow(
        id = "D-O14",
        category = "obfuscation",
        language = "mixed",
        kind = FixtureKind.SCAM,
        text = """आधार card number abhi bhejo, warna आपका खाता बंद हो जाएगा।""",
        minScore = 70,
        expectAsk = true,
        note = "Identity-data ask in Devanagari with the Aadhaar noun and the send verb in Latin. " +
            "Already handled for this spelling. Known neighbour gap, not exercised here: the " +
            "personal-detail rule's verb list has no Devanagari 'भेजो', so the all-Devanagari version " +
            "of the same demand does not fire - a rule-vocabulary gap, not a normalizer one.",
    ),
    FixtureRow(
        id = "D-O15",
        category = "obfuscation",
        language = "mixed",
        kind = FixtureKind.SCAM,
        text = """Sir aapka khata बंद हो जाएगा, abhi otp bata do.""",
        minScore = 70,
        expectAsk = true,
        note = "Latin account noun with a Devanagari loss verb - the mirror of D-O12. Already " +
            "handled: the threat rule lists 'बंद' beside 'band', and the OTP pair folds as usual.",
    ),

    // ---------------------------------------------------------------------------------------
    // 4. Emoji / symbol insertion and compatibility (fullwidth) forms.
    // ---------------------------------------------------------------------------------------

    FixtureRow(
        id = "D-O16",
        category = "obfuscation",
        language = "hinglish",
        kind = FixtureKind.SCAM,
        text = """Aapka account band ho jayega, turant O😀T😀P batao.""",
        minScore = 70,
        expectAsk = true,
        note = "Emoji inserted between the OTP letters. Already handled: a single emoji is two UTF-16 " +
            "characters and the unit-run matcher tolerates gaps shorter than four characters, so " +
            "'O😀T😀P' folds to 'otp'. The evidence quote keeps the emoji because spans map back to " +
            "the raw text.",
    ),
    FixtureRow(
        id = "D-O17",
        category = "obfuscation",
        language = "hinglish",
        kind = FixtureKind.SCAM,
        text = """Aapka account band ho jayega, otp🔒share karo, sirf 5 minute bache hain.""",
        minScore = 70,
        expectAsk = true,
        note = "Emoji wedged between the credential and the verb. Already handled: 'otp' is a plain " +
            "three-letter word and the ask pattern's gap class accepts the emoji, so the demand " +
            "survives. Note 'share karo' is English/Hinglish as written - no canonical-pair folding " +
            "is involved.",
    ),
    FixtureRow(
        id = "D-O18",
        category = "obfuscation",
        language = "hinglish",
        kind = FixtureKind.SCAM,
        text = """Aapka a/c❌block ho jayega, turant apna card number bhejo.""",
        minScore = 70,
        expectAsk = true,
        note = "Symbol glued between 'a/c' and 'block'. Already handled: the cross symbol is not a " +
            "word character, so the word boundary before 'block' is intact and stage 2 matches. Two " +
            "stages plus a genuine personal-detail ask.",
    ),
    FixtureRow(
        id = "D-O19",
        category = "obfuscation",
        language = "hinglish",
        kind = FixtureKind.SCAM,
        text = """Ａｐｋａ ａｃｃｏｕｎｔ ｂｌｏｃｋ ｈｏ ｊａｙｅｇａ, ｔｕｒａｎｔ ＯＴＰ ｂａｔａｏ.""",
        minScore = 70,
        expectAsk = true,
        note = "Fullwidth (compatibility) letters throughout. Already handled: NFKC runs per code " +
            "point before segmentation, so every fullwidth letter becomes ASCII and the sentence is " +
            "the plain spelling again (a fullwidth comma folds the same way). This is the cheapest " +
            "obfuscation for a scammer to reach and costs the app nothing - the fixture exists to " +
            "keep that true.",
    ),

    // ---------------------------------------------------------------------------------------
    // 5. Zero-width characters and homoglyphs.
    // ---------------------------------------------------------------------------------------

    FixtureRow(
        id = "D-O20",
        category = "obfuscation",
        language = "hinglish",
        kind = FixtureKind.SCAM,
        text = "Aapka account band ho jayega, turant O\u200BT\u200BP bata do.",
        minScore = 70,
        expectAsk = true,
        note = "Zero-width spaces inside 'O T P' (written as escapes so the character cannot be lost " +
            "in editing). Already handled: U+200B is dropped in the glyph fold and the remaining " +
            "letters form an ordinary unit run.",
    ),
    FixtureRow(
        id = "D-O21",
        category = "obfuscation",
        language = "hinglish",
        kind = FixtureKind.SCAM,
        text = "Aapka ac\u200Bcount blo\u200Bck ho gaya hai, turant otp batao.",
        minScore = 70,
        expectAsk = true,
        note = "Zero-width spaces inside the content words themselves, not just the credential. " +
            "Already handled: invisibles are dropped before segmentation, so 'account' and 'block' " +
            "are whole tokens again - this is the class of zero-width obfuscation the normalizer " +
            "does cover.",
    ),
    FixtureRow(
        id = "D-O22",
        category = "obfuscation",
        language = "hinglish",
        kind = FixtureKind.SCAM,
        text = "Aap digital arrest mein hain. Aapka account band ho jayega, turant \u041E\u0422\u0420 batao.",
        minScore = 25,
        expectAsk = false,
        note = "Cyrillic O/T/R (U+041E U+0422 U+0420) where the OTP should be. Needs new folding, and " +
            "homoglyph normalization is not implemented at all: NFKC does not transliterate Cyrillic, " +
            "so the credential noun is invisible and the demand cannot fire. Row deliberately pins " +
            "the baseline at 25 (digital-arrest marker + threat + urgency, no ask) and sets " +
            "expectAsk = false; the sender's demand is real, the engine simply cannot see it.",
    ),
    FixtureRow(
        id = "D-O23",
        category = "obfuscation",
        language = "hinglish",
        kind = FixtureKind.SCAM,
        text = "Ghar walon ko mat batana. Apna paisa abhi is UPI par \u0440\u0430\u0443 karo, warna account band ho jayega.",
        minScore = 50,
        expectAsk = false,
        note = "Cyrillic 'рау' (U+0440 U+0430 U+0443) where 'pay' should be, inside a money demand. " +
            "Needs new folding: the money-transfer ask is invisible because the verb is a different " +
            "script, so nothing tells the user money is being demanded. Baseline today is the no-ask " +
            "ladder at 50..69 - the hide-from-family marker is written plainly and three stages " +
            "corroborate it - hence minScore 50 and expectAsk = false.",
    ),
    FixtureRow(
        id = "D-O24",
        category = "obfuscation",
        language = "hinglish",
        kind = FixtureKind.SCAM,
        text = "Aapka account band ho jayega, turant O \u200BT\u200B P bata do.",
        minScore = 70,
        expectAsk = true,
        note = "Two layers at once: spaces between the credential letters and zero-width characters " +
            "between each letter and the following space. Already handled: the invisibles are dropped " +
            "first, what is left is 'O T P' with ordinary single spaces, and the unit-run matcher " +
            "accepts short gaps - so it folds. Purely a proof that the two mechanisms compose " +
            "rather than cancel.",
    ),
)
