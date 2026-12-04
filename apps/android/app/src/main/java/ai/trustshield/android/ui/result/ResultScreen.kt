package ai.trustshield.android.ui.result

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import ai.trustshield.android.ui.theme.RiskTone
import ai.trustshield.android.ui.theme.ToneCopy
import ai.trustshield.android.ui.theme.TsTokens
import ai.trustshield.android.ui.theme.accent
import ai.trustshield.android.ui.theme.container
import ai.trustshield.android.ui.theme.onContainer
import ai.trustshield.android.ui.theme.onSurface

/**
 * C03 — Result / evidence screen, the only Compose file in this package.
 *
 * It is deliberately dumb: it renders an already-decided [ResultUiState] and raises events. Every
 * rule (quote verification, truncation, risk/confidence separation, absolute-safety scrubbing,
 * Unable-to-Verify degradation) lives in [ResultPresenter] so it can be unit-tested on a JVM — there
 * is no Compose UI-test dependency in this project.
 *
 * Layout follows `docs/android/UI_SPEC.md`: a scrollable panel with the risk header first, the
 * confidence badge as a separate element, evidence cards carrying exact highlighted quotes, then
 * actions, limitations and the offline/backend note. A critical band is never animated and never
 * pulses, and the score never animates, because a moving figure sells a precision the local rules do
 * not have.
 *
 * One honest statement about the score (RS-7 in `docs/android/A11Y_AUDIT.md`, issue #115): when the
 * band carries a deterministic score, [RiskHeader] **draws** it as one small "Score: N/100" line
 * inside the risk card, and the merged verdict stop **speaks** that same figure once. It is never a
 * bare line above the panel (that stray host `Text` is what #115 removed) and never a second
 * utterance: the drawn [Text] is a merged descendant of the block, so its own node is not a focus
 * stop. When the band carries no score, nothing is drawn and nothing is spoken.
 *
 * Accessibility (QUALITY_GATES section 6):
 *  - colour is never the only differentiator — every tone travels with a glyph, a label and a
 *    content description;
 *  - reading order is risk -> confidence -> evidence: the verdict block is one merged focus stop
 *    that speaks the risk band, the figure the card draws (when one is known) and the confidence
 *    band in a single utterance, so evidence can never be reached before both are heard;
 *  - the verdict block, the evidence section and the actions section are TalkBack headings, and
 *    every evidence card is one merged stop carrying its severity, its category, its detail and the
 *    exact quote — never a bare quote fragment with no context;
 *  - every control is at least [TsTokens.MinTouchTarget] square, and nothing has a fixed height, so
 *    200% font scale at 320 dp wraps instead of clipping.
 */
@Composable
fun ResultScreen(
    state: ResultUiState,
    language: UiLanguage = UiLanguage.Default,
    /**
     * The deterministic score behind the band, as the host knows it.
     *
     * Issue #115 removed the stray `Text("Risk score: N/100")` that the navigation host drew *above*
     * this panel. The figure itself was never removed from the screen: for a verified result
     * [RiskHeader] **draws** "Score: N/100" inside the risk card (that is [RiskBand.score]), and the
     * merged verdict stop speaks the same number once — the drawn `Text` is a merged descendant, so
     * its text never becomes a second utterance. One figure, one drawing, one announcement.
     *
     * This parameter only feeds the *spoken* summary, so a host that knows the engine figure can
     * supply it even when [RiskBand.score] is `null`; it takes precedence over the band's own value.
     * It is ignored for an Unable-to-Verify result, because that state refuses to state a figure at
     * all — announcing "0 out of 100" would read as a verdict it just declined to give.
     */
    riskScore: Int? = null,
    onToggleLanguage: () -> Unit = {},
    onAction: (String) -> Unit = {},
    onBack: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = TsTokens.SpacingLg, vertical = TsTokens.SpacingLg),
        verticalArrangement = Arrangement.spacedBy(TsTokens.SpacingMd)
    ) {
        ResultTopBar(
            language = language,
            onToggleLanguage = onToggleLanguage,
            onBack = onBack
        )

        if (state.status is ResultStatus.UnableToVerify) {
            UnableToVerifyBanner(status = state.status, language = language)
        }

        // The screen-level announcement lives on the verdict block, not on the bar title: risk first,
        // then the score when the engine gave one (the host's figure wins over the band's own), then
        // confidence — all before the first evidence card in the reading order. A figure is only ever
        // announced for a verified band: Unable to Verify shares this same block and must not be
        // handed a number it just refused to state.
        val spokenScore: Int? = if (state.unableToVerify) null else riskScore ?: state.risk.score
        RiskHeader(
            risk = state.risk,
            language = language,
            spokenSummary = state.screenDescription(language, spokenScore)
        )

        ConfidenceBadgeView(badge = state.confidence, language = language)

        EvidenceSection(state = state, language = language)

        if (state.actions.isNotEmpty()) {
            ActionsSection(actions = state.actions, language = language, onAction = onAction)
        }

        LimitationsSection(limitations = state.limitations, language = language)

        BackendNote(backend = state.backend, language = language)

        FooterNotes(state = state, language = language)
    }
}

@Composable
private fun ResultTopBar(
    language: UiLanguage,
    onToggleLanguage: () -> Unit,
    onBack: (() -> Unit)?
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (onBack != null) {
            TextButton(
                onClick = onBack,
                modifier = Modifier
                    .widthIn(min = TsTokens.MinTouchTarget)
                    .heightIn(min = TsTokens.MinTouchTarget)
            ) {
                // RS-5: the chevron is decoration, not part of the name. It used to be glued into the
                // label string ("\u2039 Peeche"), so TalkBack read a single-left-angle-quote glyph --
                // or nothing at all -- before the word. Clearing its semantics keeps the glyph on
                // screen and drops it from the tree, so the button's merged name is the word alone:
                // "Peeche, button".
                Text(
                    text = "\u2039",
                    modifier = Modifier.clearAndSetSemantics {}
                )
                Text(ToneCopy("Peeche", "Back").pick(language))
            }
            Spacer(Modifier.width(TsTokens.SpacingSm))
        }
        Text(
            text = ToneCopy(ResultCopy.TITLE_HINGLISH, ResultCopy.TITLE_ENGLISH).pick(language),
            style = MaterialTheme.typography.headlineSmall,
            // The bar title is decoration. The one spoken summary of this screen belongs to the
            // merged verdict block below, so it is not announced twice here; the score figure the
            // header card draws is spoken there too, exactly once (RS-7).
            modifier = Modifier.weight(1f)
        )
        TextButton(
            onClick = onToggleLanguage,
            modifier = Modifier
                .widthIn(min = TsTokens.MinTouchTarget)
                .heightIn(min = TsTokens.MinTouchTarget)
                .semantics {
                    // RS-6: the name has to start with what is on screen, or voice control cannot say
                    // "English" and match the control; it then names the language the tap lands on and
                    // the one showing now, because the visible label alone never said where it goes.
                    contentDescription = languageToggleDescription(language)
                }
        ) {
            Text(languageToggleLabel(language).pick(language))
        }
    }
}

/**
 * The visible label of the language toggle: the language a tap switches **to**.
 *
 * This is the design's own wording ("the language toggle shows the *next* language") and it is kept
 * byte for byte, so the drawn label and the spoken name can never disagree about the target.
 */
private fun languageToggleLabel(language: UiLanguage): ToneCopy = when (language) {
    UiLanguage.ENGLISH -> ToneCopy("Hinglish", "Hinglish", "हिंग्लिश")
    UiLanguage.HINGLISH -> ToneCopy("English", "English", "अंग्रेज़ी")
    UiLanguage.HINDI -> ToneCopy("Hinglish", "Hinglish", "हिंग्लिश")
}

/** The spoken name of [language], used to say which language is showing and which a tap gives. */
private fun languageName(language: UiLanguage): ToneCopy = when (language) {
    UiLanguage.HINGLISH -> ToneCopy("Hinglish", "Hinglish", "हिंग्लिश")
    UiLanguage.ENGLISH -> ToneCopy("English", "English", "अंग्रेज़ी")
    UiLanguage.HINDI -> ToneCopy("Hindi", "Hindi", "हिंदी")
}

/**
 * The accessible name of the language toggle (RS-6).
 *
 * Shape: `<visible label>. <what a tap does>: <current> -> <target>`. The visible label comes first
 * so a voice-control user can say the word they can see; the second clause says which language is
 * showing and which one the tap gives, which the bare "Bhasha badlein" description never did. No
 * glyph, and the label is produced by the same [languageToggleLabel] the button draws, so the name
 * always contains the visible text.
 */
private fun languageToggleDescription(language: UiLanguage): String {
    val label = languageToggleLabel(language).pick(language)
    val current = languageName(language).pick(language)
    return when (language) {
        UiLanguage.HINGLISH -> "$label. Bhasha badlein: $current se $label mein badlein."
        UiLanguage.ENGLISH -> "$label. Switch language: from $current to $label."
        UiLanguage.HINDI -> "$label. भाषा बदलें: $current से $label में बदलें।"
    }
}

/**
 * The verdict block: [RiskBand] label + summary, the band strip, and the screen's single spoken
 * summary — one merged TalkBack stop, and the first heading on the screen.
 *
 * [spokenSummary] is [ResultUiState.screenDescription], i.e. the risk band first, then the score when
 * one is known, then the confidence band: a screen reader hears risk **and** confidence before it can
 * reach any evidence card (UI_SPEC "Polish and accessibility acceptance").
 *
 * `heading()` sits on this merged node rather than on the label [Text] because a merged descendant is
 * never presented on its own and its heading flag is swallowed by the merge — the heading has to be
 * declared where TalkBack actually lands. The visible label, glyph and strip stay exactly as they
 * were: colour is the third channel, never the only one.
 *
 * The score line is drawn here **and** spoken here (RS-7): the drawn `Text` is one of the merged
 * descendants, and this block's `contentDescription` is the block's single utterance, so the figure is
 * heard once, inside that utterance, and never as a stop of its own.
 */
@Composable
private fun RiskHeader(risk: RiskBand, language: UiLanguage, spokenSummary: String) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .semantics(mergeDescendants = true) {
                heading()
                contentDescription = spokenSummary
            },
        color = risk.tone.container(),
        shape = RoundedCornerShape(TsTokens.CornerLarge)
    ) {
        Column(
            modifier = Modifier.padding(TsTokens.SpacingLg),
            verticalArrangement = Arrangement.spacedBy(TsTokens.SpacingSm)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = risk.glyph,
                    style = MaterialTheme.typography.headlineMedium,
                    color = risk.tone.onContainer()
                )
                Spacer(Modifier.width(TsTokens.SpacingSm))
                Text(
                    text = risk.label.pick(language),
                    style = MaterialTheme.typography.headlineMedium,
                    color = risk.tone.onContainer()
                )
            }
            Text(
                text = risk.summary.pick(language),
                style = MaterialTheme.typography.bodyLarge,
                color = risk.tone.onContainer()
            )
            risk.score?.let { score ->
                // Drawn, not decoration-hidden: this is the band's own figure. It is also a merged
                // descendant of the block above, so TalkBack speaks it as part of the verdict
                // utterance and never as a second stop (RS-7 — "drawn once, heard once").
                Text(
                    text = ToneCopy("Score: $score/100", "Score: $score/100", "स्कोर: $score/100").pick(language),
                    style = MaterialTheme.typography.titleMedium,
                    color = risk.tone.onContainer()
                )
            }
            // Coarse four-step band, static: no number, no animation, no implied precision.
            RiskBandStrip(tone = risk.tone)
        }
    }
}

@Composable
private fun RiskBandStrip(tone: RiskTone) {
    val filled = tone.ordinal
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(TsTokens.SpacingXs)
    ) {
        RiskTone.entries.forEach { step ->
            val isOn = step.ordinal <= filled
            Box(
                modifier = Modifier
                    .weight(1f)
                    .height(TsTokens.SpacingXs)
                    .background(
                        color = if (isOn) step.accent() else MaterialTheme.colorScheme.outlineVariant,
                        shape = RoundedCornerShape(TsTokens.SpacingXs)
                    )
            )
        }
    }
}

/**
 * The separate confidence badge, on its own axis from the risk band.
 *
 * The level is carried three ways so it never depends on the filled/half/empty glyph colour: visible
 * label text, a spoken `contentDescription` with the reason, and `stateDescription` — TalkBack can
 * read the chip as a *state* (", low confidence") when the user lands on it directly, and the glyph
 * itself is never announced as an empty shape.
 */
@Composable
private fun ConfidenceBadgeView(badge: ConfidenceBadge, language: UiLanguage) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .semantics(mergeDescendants = true) {
                contentDescription = ResultCopy.CONFIDENCE_TITLE.pick(language) + ": " +
                    badge.label.pick(language) + ". " + badge.reason.pick(language)
                stateDescription = badge.label.pick(language)
            },
        color = MaterialTheme.colorScheme.surfaceVariant,
        shape = RoundedCornerShape(TsTokens.CornerSmall),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
    ) {
        Column(
            modifier = Modifier.padding(TsTokens.SpacingMd),
            verticalArrangement = Arrangement.spacedBy(TsTokens.SpacingXs)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = badge.glyph,
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.width(TsTokens.SpacingSm))
                Text(
                    text = ResultCopy.CONFIDENCE_TITLE.pick(language) + ": " + badge.label.pick(language),
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Text(
                text = badge.reason.pick(language),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun UnableToVerifyBanner(status: ResultStatus.UnableToVerify, language: UiLanguage) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .semantics(mergeDescendants = true) {
                contentDescription = ResultCopy.UNABLE_LABEL.pick(language) + ". " +
                    status.whatFailed.pick(language) + ". " + status.safestNextStep.pick(language)
            },
        color = MaterialTheme.colorScheme.secondaryContainer,
        shape = RoundedCornerShape(TsTokens.CornerSmall),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
    ) {
        Column(
            modifier = Modifier.padding(TsTokens.SpacingMd),
            verticalArrangement = Arrangement.spacedBy(TsTokens.SpacingXs)
        ) {
            Text(
                text = ResultCopy.UNABLE_LABEL.pick(language),
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSecondaryContainer
            )
            Text(
                text = status.whatFailed.pick(language),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSecondaryContainer
            )
            Text(
                text = status.safestNextStep.pick(language),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSecondaryContainer
            )
        }
    }
}

@Composable
private fun EvidenceSection(state: ResultUiState, language: UiLanguage) {
    SectionTitle(ResultCopy.EVIDENCE_SECTION.pick(language))
    if (state.evidence.isEmpty()) {
        Text(
            text = state.droppedEvidence.reason.pick(language),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        return
    }
    state.evidence.forEach { item -> EvidenceCard(item = item, language = language) }
    if (!state.droppedEvidence.isClean) {
        Text(
            text = state.droppedEvidence.reason.pick(language),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

/**
 * One evidence card, exposed to TalkBack as a **single** focus stop.
 *
 * Before the merge, a swipe landed on the severity label, the module caption, the title, the detail
 * and then the quote as five unrelated fragments — the quote arriving with no statement of which
 * signal it supports or how strong that signal is. Now the card is one utterance built by
 * [evidenceCardDescription]: severity -> category -> detail -> the quote, labelled as the exact
 * wording from the input (and as shortened when it is). The quote stays *inside* this description
 * instead of owning a node, so it can never be read out of context.
 */
@Composable
private fun EvidenceCard(item: EvidenceItem, language: UiLanguage) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .semantics(mergeDescendants = true) {
                contentDescription = evidenceCardDescription(item, language)
            },
        color = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(TsTokens.CornerSmall),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column(
            modifier = Modifier.padding(TsTokens.SpacingMd),
            verticalArrangement = Arrangement.spacedBy(TsTokens.SpacingXs)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = item.glyph,
                    style = MaterialTheme.typography.titleMedium,
                    color = item.severityTone.onSurface()
                )
                Spacer(Modifier.width(TsTokens.SpacingXs))
                Text(
                    text = item.severityLabel.pick(language),
                    style = MaterialTheme.typography.labelLarge,
                    color = item.severityTone.onSurface()
                )
                Spacer(Modifier.weight(1f))
                Text(
                    text = ToneCopy(item.module, item.module).pick(language),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Text(
                text = item.title.pick(language),
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = item.detail.pick(language),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            ExactQuoteBlock(quote = item.quote, tone = item.severityTone, language = language)
        }
    }
}

/**
 * The single TalkBack sentence for one evidence card.
 *
 * Severity first, so how strong the signal is never depends on colour or on a glyph; then the
 * category — the signal's own title plus the rule module that raised it, exactly as the card draws
 * them; then the detail; then the quote, announced with the same caption the card shows. The caption
 * comes from [quoteCaption], so the spoken and the drawn wording can never drift apart: "exact quote"
 * is the verbatim claim (the text is sliced out of the input by the presenter), and a shortened span
 * says so instead of letting the ellipsis pass for the user's own punctuation.
 *
 * Pure string building from existing copy — no new strings, no colour, no layout.
 */
private fun evidenceCardDescription(item: EvidenceItem, language: UiLanguage): String =
    item.severityLabel.pick(language) + ". " +
        item.title.pick(language) + ". " +
        ToneCopy(item.module, item.module).pick(language) + ". " +
        item.detail.pick(language) + ". " +
        quoteCaption(item.quote, language) + ": " + item.quote.text

/** "Exact quote", with the shortened marker appended when the rendered span is a prefix. */
private fun quoteCaption(quote: ExactQuote, language: UiLanguage): String =
    if (quote.truncated) {
        ResultCopy.QUOTE_LABEL.pick(language) + " \u00B7 " + ResultCopy.QUOTE_TRUNCATED.pick(language)
    } else {
        ResultCopy.QUOTE_LABEL.pick(language)
    }

/**
 * The exact quote, visually highlighted and never paraphrased.
 *
 * [ExactQuote.text] is sliced out of the analysed source by the presenter, so what is drawn here is
 * literally what the user typed/shared. When it is a shortened span the caption says so — the
 * ellipsis is never passed off as the user's own punctuation.
 *
 * This block owns no semantics of its own: it is merged into its [EvidenceCard], which announces the
 * quote together with the severity and the category it belongs to.
 */
@Composable
private fun ExactQuoteBlock(quote: ExactQuote, tone: RiskTone, language: UiLanguage) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        color = tone.container(),
        shape = RoundedCornerShape(TsTokens.CornerSmall)
    ) {
        Column(
            modifier = Modifier.padding(TsTokens.SpacingSm),
            verticalArrangement = Arrangement.spacedBy(TsTokens.SpacingXs)
        ) {
            Text(
                text = quoteCaption(quote, language),
                style = MaterialTheme.typography.labelMedium,
                color = tone.onContainer()
            )
            Text(
                text = quote.text,
                style = MaterialTheme.typography.bodyLarge,
                color = tone.onContainer()
            )
        }
    }
}

@Composable
private fun ActionsSection(
    actions: List<ResultAction>,
    language: UiLanguage,
    onAction: (String) -> Unit
) {
    SectionTitle(ResultCopy.ACTIONS_SECTION.pick(language))
    actions.forEach { action ->
        val modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = TsTokens.MinTouchTarget)
        val content: @Composable () -> Unit = {
            Column(
                modifier = Modifier.padding(vertical = TsTokens.SpacingSm),
                verticalArrangement = Arrangement.spacedBy(TsTokens.SpacingXs)
            ) {
                Text(text = action.label.pick(language), style = MaterialTheme.typography.titleMedium)
                if (action.detail.hinglish.isNotBlank()) {
                    Text(
                        text = action.detail.pick(language),
                        style = MaterialTheme.typography.bodyMedium,
                        textAlign = TextAlign.Start
                    )
                }
            }
        }
        if (action.priority == ActionPriority.PRIMARY) {
            Button(
                onClick = { onAction(action.id) },
                modifier = modifier,
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary
                )
            ) { content() }
        } else {
            OutlinedButton(onClick = { onAction(action.id) }, modifier = modifier) { content() }
        }
    }
}

@Composable
private fun LimitationsSection(limitations: List<ToneCopy>, language: UiLanguage) {
    if (limitations.isEmpty()) return
    SectionTitle(ResultCopy.LIMITS_SECTION.pick(language))
    Column(verticalArrangement = Arrangement.spacedBy(TsTokens.SpacingXs)) {
        limitations.forEach { line ->
            Row {
                // RS-4: the bullet is decoration. As a plain `Text` it was its own TalkBack stop, so
                // every limitation was heard as a bare "\u2022" and then the sentence, and the count
                // of stops doubled. Clearing its semantics keeps the dot on screen and removes it
                // from the tree: one limitation is one utterance, and the sentence is not altered.
                Text(
                    text = "\u2022",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.clearAndSetSemantics {}
                )
                Spacer(Modifier.width(TsTokens.SpacingSm))
                Text(
                    text = line.pick(language),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun BackendNote(backend: BackendEnrichment, language: UiLanguage) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        color = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(TsTokens.CornerSmall),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column(
            modifier = Modifier.padding(TsTokens.SpacingMd),
            verticalArrangement = Arrangement.spacedBy(TsTokens.SpacingXs)
        ) {
            Text(
                text = (if (backend.available) "\u25CF " else "\u25CB ") + backend.label.pick(language),
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = backend.detail.pick(language),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun FooterNotes(state: ResultUiState, language: UiLanguage) {
    Column(verticalArrangement = Arrangement.spacedBy(TsTokens.SpacingXs)) {
        Text(
            text = ResultCopy.ANALYSED_CHARS.pick(language) + state.analysedCharacters.toString(),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text(
            text = ResultCopy.VERDICT_NOTE.pick(language),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text(
            text = ResultCopy.NOT_PROOF.pick(language),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

/**
 * A section heading — evidence, actions and limits all use it.
 *
 * `heading()` is what makes TalkBack's heading gesture work: it jumps verdict -> what we found ->
 * what you can do, instead of swiping through every evidence card to reach the actions. The verdict
 * heading is declared on its own merged block (see [RiskHeader]) because a heading inside a merged
 * subtree is dropped by the merge.
 */
@Composable
private fun SectionTitle(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.titleLarge,
        color = MaterialTheme.colorScheme.onSurface,
        modifier = Modifier.semantics { heading() }
    )
}
