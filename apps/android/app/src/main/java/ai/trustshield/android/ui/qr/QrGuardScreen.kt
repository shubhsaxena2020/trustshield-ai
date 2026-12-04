package ai.trustshield.android.ui.qr

import android.os.SystemClock
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import ai.trustshield.android.ui.theme.RiskTone
import ai.trustshield.android.ui.theme.ToneCopy
import ai.trustshield.android.ui.theme.TrustShieldTheme
import ai.trustshield.android.ui.theme.TsTokens
import ai.trustshield.android.ui.theme.accent
import ai.trustshield.android.ui.theme.container
import ai.trustshield.android.ui.theme.onContainer
import ai.trustshield.android.ui.theme.onSurface

/**
 * QR Guard screen (work package C06, issue #47).
 *
 * THIN RENDERER ONLY: every rule lives in [QrUiState] / [QrReducer] (pure Kotlin, unit tested). This
 * file renders state and raises [QrEvent]s. The split exists because there is no Compose UI-test
 * dependency on the classpath (Codex-owned), so logic inside a composable could not be tested at all.
 *
 * What it always shows (UI_SPEC: "QR Guard presents setup/expected merchant, active camera, valid
 * mismatch count, unreadable/occluded state and PIN-gated re-register"):
 *  - expected merchant(s) with the UPI id MASKED, plus the "a printed name is spoofable" warning;
 *  - camera status as label + icon + text (never colour only);
 *  - the consecutive valid mismatch count and the occlusion timer as clearly different things —
 *    mismatch is evidence, "QR nahi dikh raha" is not;
 *  - the PIN-gated re-register flow;
 *  - guidance for permission-denied and no-camera;
 *  - the mandatory "pakka confirmation" line, verbatim.
 *
 * This screen still never opens a camera and never resolves a QR/URI destination: the camera, the
 * runtime CAMERA permission, B06's watcher and the simulate-scan demo live in `QrGuardHost.kt`, which
 * renders this screen with a [QrUiState] it derives from the watcher. Rendering stays a pure function
 * of state, which is why every rule below is still unit-testable on a bare JVM.
 */
@Composable
fun QrGuardScreen(
    state: QrUiState,
    onEvent: (QrEvent) -> Unit,
    modifier: Modifier = Modifier,
    emulatorCameraOff: Boolean = false,
) {
    val dark = isSystemInDarkTheme()
    val lang = state.language
    val signal = state.signal
    val signalCopy = QrSignalCopy.of(signal)

    Box(modifier = modifier.fillMaxWidth(), contentAlignment = Alignment.TopCenter) {
        Column(
            modifier = Modifier
                .widthIn(max = 480.dp)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(TsTokens.SpacingLg),
            verticalArrangement = Arrangement.spacedBy(TsTokens.SpacingMd)
        ) {
            Text(
                text = QrStrings.title.text(lang),
                style = MaterialTheme.typography.headlineSmall,
                modifier = Modifier.semantics { heading() }
            )
            Text(
                text = QrStrings.subtitle.text(lang),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            LanguageToggle(language = lang, onEvent = onEvent)

            CameraStatusPanel(state = state, dark = dark, lang = lang, emulatorCameraOff = emulatorCameraOff)

            SignalBanner(signal = signal, presentation = signalCopy, state = state, dark = dark, lang = lang)

            if (state.guidance != QrGuidance.NONE) {
                GuidancePanel(guidance = state.guidance, lang = lang, dark = dark)
            }

            ExpectedMerchantPanel(state = state, dark = dark, lang = lang, onEvent = onEvent)

            ActionRow(state = state, lang = lang, onEvent = onEvent)

            if (state.phase == QrPhase.RE_REGISTER) {
                ReRegisterPanel(state = state, lang = lang, dark = dark, onEvent = onEvent)
            }

            CounterPanel(state = state, lang = lang, dark = dark)

            MandatoryConfirmationBanner(lang = lang, dark = dark)

            Text(
                text = QrA11yCopy.demoNote.text(lang),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

// ----------------------------------------------------------------------------------- copy layer ----

/**
 * Semantic copy for this renderer: the sentences a screen reader hears, in the same
 * [ToneCopy] layer the visible strings use (UI_SPEC "Copy and states" — no bare English strings).
 *
 * Two rules drive every entry here:
 *  - a **decode failure is never worded as tampering** (BEHAVIOR_SPEC §"QR and payment semantics";
 *    UI_SPEC "Camera denied/no decode — never call no-decode 'tamper'"), so the unreadable wording
 *    only ever describes the QR as unreadable and names the safe next step;
 *  - the **registered id and the id read off the QR are never merged into one sentence**, because
 *    the printed name is spoofable and the trusted identity is not. When the panel's state sentence
 *    carries both (QR-1) they stay two sentences with two different openings, so "QR se mila" can
 *    never be heard as "register kiya".
 */
internal object QrA11yCopy {

    val demoNote = ToneCopy(
        "Demo scan nakli QR data use karta hai. Asli QR camera se scan hota hai.",
        "Demo scan uses sample QR data. Real QR codes are scanned with the camera."
    )

    private val cameraPrefix = ToneCopy("Camera panel — ", "Camera panel — ")

    /**
     * Accessible name of the re-register control (QR-2).
     *
     * It names the control, then both ways to reach the PIN gate: the TalkBack double-tap that the
     * semantics `onClick` provides and the 5-second hold that stays the sighted shortcut. The PIN —
     * not the hold — is the secret, so the announcement must not imply that only holding works.
     */
    val reRegisterAction = ToneCopy(
        "Naya QR register karein. Double-tap karein ya 5 second dabaye rakhein. PIN lagega.",
        "Register a new QR. Double-tap, or press and hold for 5 seconds. The PIN is required.",
        "नया QR रजिस्टर करें। डबल-टैप करें या 5 सेकंड दबाकर रखें। PIN लगेगा।"
    )

    /**
     * The camera state as one honest sentence, for the panel's `stateDescription`.
     *
     * "No QR decoded yet" is stated as a plain fact for [CameraUiStatus.ACTIVE]: an undecoded frame
     * says nothing about the QR being tampered with, only that nothing has been read yet.
     */
    fun cameraState(
        camera: CameraUiStatus,
        decodeSeen: Boolean,
        emulatorCameraOff: Boolean,
        lang: QrLanguage
    ): String {
        val state = when (camera) {
            CameraUiStatus.ACTIVE -> when {
                emulatorCameraOff -> ToneCopy(
                    "Emulator par live scan band hai",
                    "Live scanning is off on this emulator"
                )
                decodeSeen -> ToneCopy(
                    "Camera chalu hai, koi QR padha gaya hai",
                    "Camera is on, a QR has been read"
                )
                else -> ToneCopy(
                    "Camera chalu hai, abhi tak koi QR decode nahi hua",
                    "Camera is on, no QR decoded yet"
                )
            }
            CameraUiStatus.PERMISSION_DENIED -> ToneCopy(
                "Camera ki permission nahi mili, isliye QR padha nahi ja sakta",
                "Camera permission is missing, so the QR cannot be read"
            )
            CameraUiStatus.NO_CAMERA -> ToneCopy(
                "Is phone par camera nahi hai, isliye QR padha nahi ja sakta",
                "This phone has no camera, so the QR cannot be read"
            )
            CameraUiStatus.UNKNOWN -> ToneCopy("Camera check ho raha hai", "Checking the camera")
        }
        return cameraPrefix.text(lang) + state.text(lang)
    }

    /**
     * The mismatch counter as state, not as a coloured number: the count plus the standing rule that
     * an unreadable QR is not evidence of tampering.
     */
    fun mismatchState(progress: String, lang: QrLanguage): String =
        QrStrings.mismatchCounterLabel.text(lang) + ": " + progress + ". " +
            QrStrings.occlusionNotTamper.text(lang)

    /** Trusted identity first, the changeable printed name clearly second — never conflated. */
    fun expectedPayee(maskedHandle: String, shownName: String?, lang: QrLanguage): String {
        val id = ToneCopy(
            "Aapka register kiya UPI ID: $maskedHandle",
            "Your registered UPI ID: $maskedHandle"
        ).text(lang)
        if (shownName == null) return id
        return id + ". " + ToneCopy(
            "Dikhta naam: $shownName — yeh sirf label hai, badla ja sakta hai",
            "Name shown: $shownName — that is only a label and can be changed"
        ).text(lang)
    }

    /** What the camera actually read, with its printed name marked untrusted. */
    fun observedPayee(maskedHandle: String, shownName: String?, lang: QrLanguage): String {
        val id = ToneCopy(
            "QR se mila UPI ID: $maskedHandle",
            "UPI ID read from the QR: $maskedHandle"
        ).text(lang)
        if (shownName == null) return id
        return id + ". " + ToneCopy(
            "QR par chhapa naam: $shownName — sirf label hai, is par bharosa na karein",
            "Name printed on the QR: $shownName — a label only, do not trust it"
        ).text(lang)
    }

    fun expectedPayees(maskedHandles: List<String>, lang: QrLanguage): String =
        ToneCopy("Aapka register kiya UPI ID: ", "Your registered UPI ID: ").text(lang) +
            maskedHandles.joinToString(", ")

    /** Verdict word for the observed id, so "match" is not an untranslated fragment of English. */
    fun verdict(matched: Boolean, lang: QrLanguage): String = if (matched) {
        ToneCopy("register kiye ID se milta hai", "matches a registered ID").text(lang)
    } else {
        ToneCopy("register kiye ID se alag hai", "differs from a registered ID").text(lang)
    }

    /**
     * What the signal panel *says as state*, including the masked ids the banner already shows when
     * the alert is up (QR-1).
     *
     * The two ids are folded into this one sentence — and their visible `Text`s are removed from the
     * semantics tree — so the announcement a live region makes is self-contained: a screen-reader
     * user who never swipes still hears which id the QR produced and which ids this phone trusts.
     * The value only changes when the signal, the language or the frozen alert changes, never per
     * frame, so the polite live region fires once per changed signal.
     */
    fun signalState(
        presentation: QrSignalPresentation,
        alert: MismatchAlert?,
        lang: QrLanguage
    ): String {
        val head = presentation.contentDescription.text(lang)
        if (alert == null) return head
        return head + ". " +
            observedPayee(alert.observedMasked, alert.observedName, lang) + ". " +
            expectedPayees(alert.expectedMasked, lang)
    }

    /**
     * Selected/unselected wording for one language chip (QR-4).
     *
     * `selectable` already sets the `Selected` boolean, but the words TalkBack derives from it are
     * the platform's own and are not translated, so the chip states its selection in the app's
     * current language on top of it — the same contract `Settings` uses for its radio rows.
     */
    fun selectionState(selected: Boolean, lang: QrLanguage): String = if (selected) {
        ToneCopy("Chuna hua", "Selected", "चुना हुआ").text(lang)
    } else {
        ToneCopy("Nahi chuna", "Not selected", "नहीं चुना").text(lang)
    }
}

// ------------------------------------------------------------------------------- small components ----

private fun QrTone.toRiskTone(): RiskTone = when (this) {
    QrTone.NEUTRAL -> RiskTone.NEUTRAL
    QrTone.GREEN -> RiskTone.GREEN
    QrTone.AMBER -> RiskTone.AMBER
    QrTone.RED -> RiskTone.RED
}

/**
 * Colour + shaped glyph + visible label. The glyph is a real second channel, so the state stays
 * distinguishable with colour removed (QUALITY_GATES #6: alerts never colour-only; no Material icon
 * font is on the classpath — same fallback pattern as C02's `RiskTonePresentation.glyph`).
 *
 * Decorative for accessibility: the badge is not clickable, not toggleable and not part of the
 * touch target, and a screen reader reading "●", "✕" or "!!" would only be noise in front of the
 * label that carries the same state in words. [clearAndSetSemantics] removes the glyph (and its
 * shape/colour) from the semantics tree without hiding the neighbouring text, which stays the
 * announced channel (`IconBadge` never carries information the label omits).
 *
 * Sized with a **minimum**, not a fixed `.size(32.dp)` (QR-3): at 200 % font scale the 20 sp glyph
 * grew past 32 dp and was clipped. 48 dp is [TsTokens.MinTouchTarget], so the glyph box never ends up
 * smaller than the smallest thing the spec allows to be touched, and the inner padding keeps the
 * glyph off the circle's edge.
 */
@Composable
private fun IconBadge(glyph: String, tone: RiskTone, dark: Boolean) {
    Box(
        modifier = Modifier
            .sizeIn(minWidth = TsTokens.MinTouchTarget, minHeight = TsTokens.MinTouchTarget)
            .clearAndSetSemantics { }
            .background(tone.accent(dark), CircleShape)
            .padding(TsTokens.SpacingXs),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = glyph,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
            color = if (dark) Color(0xFF10141C) else Color.White,
            textAlign = TextAlign.Center
        )
    }
}

@Composable
private fun LanguageToggle(language: QrLanguage, onEvent: (QrEvent) -> Unit) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(TsTokens.SpacingSm),
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth()
    ) {
        Text(
            text = QrStrings.languageLabel.text(language),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        // A radio group around the two chips only (not the label), so TalkBack reports them as one
        // choice with one of them on (QR-4). Before this, each chip was an unrelated button whose
        // only difference was a fill colour, and no selected state was exposed at all.
        Row(
            horizontalArrangement = Arrangement.spacedBy(TsTokens.SpacingSm),
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.selectableGroup()
        ) {
            LanguageChip(
                label = QrStrings.hinglish,
                language = language,
                selected = language == QrLanguage.HINGLISH,
                onClick = { onEvent(QrEvent.SetLanguage(QrLanguage.HINGLISH)) }
            )
            LanguageChip(
                label = QrStrings.english,
                language = language,
                selected = language == QrLanguage.ENGLISH,
                onClick = { onEvent(QrEvent.SetLanguage(QrLanguage.ENGLISH)) }
            )
        }
    }
}

/**
 * One language option: filled when it is the current language, outlined when it is not — the same
 * look the filled/outlined `Button` pair had, but carrying radio semantics instead of button ones.
 *
 * Three things changed for TalkBack (QR-4): `selectable(role = Role.RadioButton)` inside the
 * [LanguageToggle] group, so the selection is part of the control rather than only a fill colour;
 * a translated `stateDescription`, because the words the platform derives from `Selected` are not
 * localised; and the label now resolves through the current language instead of always printing
 * [ToneCopy.hinglish].
 */
@Composable
private fun LanguageChip(
    label: ToneCopy,
    language: QrLanguage,
    selected: Boolean,
    onClick: () -> Unit
) {
    val colors = MaterialTheme.colorScheme
    Surface(
        color = if (selected) colors.primary else Color.Transparent,
        contentColor = if (selected) colors.onPrimary else colors.primary,
        shape = CircleShape,
        border = if (selected) null else BorderStroke(1.dp, colors.outline),
        modifier = Modifier
            .heightIn(min = TsTokens.MinTouchTarget)
            .selectable(selected = selected, role = Role.RadioButton, onClick = onClick)
            .semantics(mergeDescendants = true) {
                stateDescription = QrA11yCopy.selectionState(selected, language)
            }
    ) {
        Box(
            modifier = Modifier.padding(
                horizontal = TsTokens.SpacingLg,
                vertical = TsTokens.SpacingSm
            ),
            contentAlignment = Alignment.Center
        ) {
            Text(text = label.text(language), style = MaterialTheme.typography.labelMedium)
        }
    }
}

@Composable
private fun CameraStatusPanel(
    state: QrUiState,
    dark: Boolean,
    lang: QrLanguage,
    emulatorCameraOff: Boolean,
) {
    val tone = when (state.camera) {
        CameraUiStatus.ACTIVE -> if (emulatorCameraOff) RiskTone.AMBER else RiskTone.GREEN
        CameraUiStatus.PERMISSION_DENIED, CameraUiStatus.NO_CAMERA -> RiskTone.AMBER
        CameraUiStatus.UNKNOWN -> RiskTone.NEUTRAL
    }
    val label = when (state.camera) {
        CameraUiStatus.ACTIVE -> if (emulatorCameraOff) QrStrings.cameraEmulatorOff else QrStrings.cameraActive
        CameraUiStatus.PERMISSION_DENIED -> QrStrings.cameraDenied
        CameraUiStatus.NO_CAMERA -> QrStrings.cameraNone
        CameraUiStatus.UNKNOWN -> QrStrings.cameraUnknown
    }
    val glyph = when (state.camera) {
        CameraUiStatus.ACTIVE -> if (emulatorCameraOff) "\u2298" else "\u25CF"
        CameraUiStatus.PERMISSION_DENIED -> "\u2715"
        CameraUiStatus.NO_CAMERA -> "\u2715"
        CameraUiStatus.UNKNOWN -> "\u2026"
    }
    Panel(
        tone = tone,
        dark = dark,
        modifier = Modifier.semantics(mergeDescendants = true) {
            // A heading (QR-8): the live camera state is the first thing a user who navigates by
            // heading should be able to jump to, instead of swiping past setup copy.
            heading()
            // Said out loud, including "no QR decoded yet": a screen reader must never be told that
            // an undecoded camera means a tampered QR.
            stateDescription = QrA11yCopy.cameraState(
                camera = state.camera,
                decodeSeen = state.lastObserved != null,
                emulatorCameraOff = emulatorCameraOff,
                lang = lang
            )
        }
    ) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(TsTokens.SpacingSm),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconBadge(glyph = glyph, tone = tone, dark = dark)
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = QrStrings.cameraHeading.text(lang),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(text = label.text(lang), style = MaterialTheme.typography.bodyLarge)
            }
        }
    }
}

@Composable
private fun SignalBanner(
    signal: QrSignal,
    presentation: QrSignalPresentation,
    state: QrUiState,
    dark: Boolean,
    lang: QrLanguage
) {
    val tone = presentation.tone.toRiskTone()
    val alert = state.mismatchAlert
    Panel(
        tone = tone,
        dark = dark,
        modifier = Modifier.semantics(mergeDescendants = true) {
            // A heading (QR-8), so heading navigation lands on the live signal instead of stopping
            // at the setup copy above it.
            heading()
            // The presentation's own reviewed sentence, plus the two masked ids when the alert is up
            // (QR-1): MISMATCH says the ids differ, and UNREADABLE_TIMEOUT says in so many words that
            // it is NOT proof of tampering.
            stateDescription = QrA11yCopy.signalState(presentation = presentation, alert = alert, lang = lang)
            // Polite live region on the panel itself (QR-1). This is what makes a valid mismatch
            // audible with the phone still held up at the QR: the value above changes only when the
            // signal, the language or the frozen alert changes, never per decoded frame, so TalkBack
            // speaks once per changed signal rather than on every recomposition.
            liveRegion = LiveRegionMode.Polite
        }
    ) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(TsTokens.SpacingSm),
            verticalAlignment = Alignment.Top
        ) {
            IconBadge(glyph = presentation.glyph, tone = tone, dark = dark)
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = presentation.label.text(lang),
                    style = MaterialTheme.typography.titleMedium
                )
                Text(
                    text = presentation.detail.text(lang),
                    style = MaterialTheme.typography.bodyMedium
                )
                if (signal == QrSignal.MISMATCH) {
                    Text(
                        text = QrStrings.stopPaymentNow.text(lang),
                        style = MaterialTheme.typography.bodyLarge,
                        fontWeight = FontWeight.SemiBold
                    )
                    if (alert != null) {
                        // Masked ids only — an alert can be read by TalkBack or screenshotted.
                        //
                        // Two separate *lines* on purpose: the id the QR produced (with its
                        // spoofable printed name) and the ids this phone trusts. They are worded as
                        // two sentences so a TalkBack user cannot mistake the sticker's name for the
                        // registered identity, and both are folded into this panel's
                        // `stateDescription` by [QrA11yCopy.signalState] (QR-1). Their own text is
                        // cleared from the semantics tree so the ids are not read out twice inside
                        // the same announcement.
                        Text(
                            text = QrA11yCopy.observedPayee(alert.observedMasked, alert.observedName, lang),
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.clearAndSetSemantics { }
                        )
                        Text(
                            text = QrA11yCopy.expectedPayees(alert.expectedMasked, lang),
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.clearAndSetSemantics { }
                        )
                    }
                }
                if (signal == QrSignal.UNREADABLE_TIMEOUT) {
                    Text(
                        text = QrStrings.occlusionNotTamper.text(lang),
                        style = MaterialTheme.typography.bodySmall,
                        fontWeight = FontWeight.Medium
                    )
                }
            }
        }
    }
}

@Composable
private fun GuidancePanel(guidance: QrGuidance, lang: QrLanguage, dark: Boolean) {
    val tone = when (guidance) {
        QrGuidance.MISMATCH_ACTION -> RiskTone.RED
        QrGuidance.REGISTER_PAYEE, QrGuidance.NONE -> RiskTone.NEUTRAL
        else -> RiskTone.AMBER
    }
    val text = QrGuidanceCopy.of(guidance).text(lang)
    if (text.isBlank()) return
    Panel(tone = tone, dark = dark) {
        Text(text = text, style = MaterialTheme.typography.bodyMedium)
    }
}

@Composable
private fun ExpectedMerchantPanel(
    state: QrUiState,
    dark: Boolean,
    lang: QrLanguage,
    onEvent: (QrEvent) -> Unit
) {
    val editable = state.phase == QrPhase.SETUP ||
        (state.phase == QrPhase.RE_REGISTER && state.pinGate.open)
    var address by remember { mutableStateOf("") }
    var name by remember { mutableStateOf("") }

    Panel(tone = RiskTone.NEUTRAL, dark = dark) {
        Text(
            text = QrStrings.expectedHeading.text(lang),
            style = MaterialTheme.typography.titleMedium,
            modifier = Modifier.semantics { heading() }
        )
        if (state.payees.isEmpty()) {
            Text(
                text = QrStrings.expectedEmpty.text(lang),
                style = MaterialTheme.typography.bodyMedium
            )
        }
        state.payees.forEach { payee ->
            Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                // One focus stop for the trusted identity, described as the registered id *and*
                // separately as a name that can be changed. The Remove button stays outside this
                // merged group so it keeps its own focus stop and its 48 dp target.
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .semantics(mergeDescendants = true) {
                            contentDescription = QrA11yCopy.expectedPayee(
                                maskedHandle = payee.maskedHandle,
                                shownName = payee.displayName,
                                lang = lang
                            )
                        }
                ) {
                    // Masked only: the full UPI id never reaches the screen.
                    Text(
                        text = payee.maskedHandle,
                        style = MaterialTheme.typography.bodyLarge,
                        fontWeight = FontWeight.Medium
                    )
                    val displayName = payee.displayName
                    if (displayName != null) {
                        Text(text = displayName, style = MaterialTheme.typography.bodySmall)
                    }
                }
                if (editable) {
                    OutlinedButton(
                        onClick = { onEvent(QrEvent.RemovePayee(payee.handle)) },
                        modifier = Modifier.heightIn(min = TsTokens.MinTouchTarget)
                    ) {
                        Text(QrStrings.removePayee.text(lang), style = MaterialTheme.typography.labelMedium)
                    }
                }
            }
        }
        Text(
            text = QrStrings.payeeNameWarning.text(lang),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text(
            text = QrStrings.maskedNote.text(lang),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        if (editable) {
            // Manual entry: the honest fallback when the camera is refused or absent, or when the
            // shopkeeper would rather type the id. Scanning feeds the same event through the host.
            OutlinedTextField(
                value = address,
                onValueChange = { address = it },
                label = { Text(QrStrings.addPayeeHint.text(lang)) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            OutlinedTextField(
                value = name,
                onValueChange = { name = it },
                label = { Text(QrStrings.addPayeeName.text(lang)) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            Button(
                onClick = {
                    onEvent(QrEvent.RegisterPayee(payeeAddress = address, payeeName = name))
                    address = ""
                    name = ""
                },
                modifier = Modifier.heightIn(min = TsTokens.MinTouchTarget)
            ) { Text(QrStrings.addPayee.text(lang)) }
        }
    }
}

@Composable
private fun ActionRow(state: QrUiState, lang: QrLanguage, onEvent: (QrEvent) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(TsTokens.SpacingSm)) {
        when (state.phase) {
            QrPhase.SETUP, QrPhase.STOPPED -> {
                Button(
                    onClick = { onEvent(QrEvent.StartWatch()) },
                    enabled = state.canStartWatch,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = TsTokens.MinTouchTarget)
                ) { Text(QrStrings.startWatch.text(lang)) }
                if (!state.canStartWatch) {
                    Text(
                        text = if (state.payees.isEmpty()) {
                            QrStrings.setupNeedsPayee.text(lang)
                        } else {
                            QrStrings.setupNeedsCamera.text(lang)
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                if (state.phase == QrPhase.STOPPED) {
                    Text(
                        text = QrStrings.stoppedNote.text(lang),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            QrPhase.WATCH -> {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(TsTokens.SpacingSm)
                ) {
                    OutlinedButton(
                        onClick = { onEvent(QrEvent.Stop) },
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = TsTokens.MinTouchTarget)
                    ) { Text(QrStrings.stopWatch.text(lang)) }
                    HoldToReRegister(
                        label = QrStrings.reRegister,
                        lang = lang,
                        onHeld = { onEvent(QrEvent.RequestReRegister) },
                        modifier = Modifier.weight(1f)
                    )
                }
                if (state.mismatchAlert != null) {
                    Button(
                        onClick = { onEvent(QrEvent.AcknowledgeMismatch) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = TsTokens.MinTouchTarget)
                    ) { Text(QrStrings.acknowledge.text(lang)) }
                }
            }

            QrPhase.RE_REGISTER -> {
                TextButton(
                    onClick = { onEvent(QrEvent.CloseReRegister) },
                    modifier = Modifier.heightIn(min = TsTokens.MinTouchTarget)
                ) { Text(QrStrings.pinCancel.text(lang)) }
            }
        }
    }
}

/**
 * Re-register trigger: **press and hold for five seconds** — or, with a screen reader on, a plain
 * double-tap on the control.
 *
 * B06 (`QrWatcherPolicy.reRegisterLongPressMs`) owns the rule; a plain sighted tap must never open
 * the gate, which is why the hold is timed here and a tap produces no event. The **PIN** is the
 * secret part of the gate, not the hold, so any activation may open the gate and ask for it.
 *
 * That is why the control carries a semantics `onClick` (QR-2) as well as the pointer gesture. It
 * used to have `role = Role.Button` and nothing else to activate it, and the comment here claimed
 * TalkBack's double-tap-and-hold performed the same gesture — it does not: TalkBack consumes the
 * gesture and never delivers the raw down/up pair that `awaitEachGesture` waits for, so the gate was
 * unreachable with a screen reader on. The semantics action is now the announced way in and the hold
 * stays the sighted shortcut.
 *
 * The hold is also why the trigger is a plain bordered box rather than a Material `Button`: a
 * `Button`'s own click detector consumes the gesture before a parent could time it. The press is
 * measured on the monotonic clock instead of a timer coroutine, because the gesture scope is a
 * *restricted* suspension scope (no `delay`, no `launch` from another dispatcher).
 *
 * The whole control is one focus stop: the visible label and the hold hint are already spoken as
 * part of [QrA11yCopy.reRegisterAction], so their own semantics are cleared rather than repeated.
 */
@Composable
private fun HoldToReRegister(
    label: ToneCopy,
    lang: QrLanguage,
    onHeld: () -> Unit,
    modifier: Modifier = Modifier
) {
    var holding by remember { mutableStateOf(false) }
    val currentOnHeld by rememberUpdatedState(onHeld)
    val shape = RoundedCornerShape(TsTokens.CornerSmall)

    Column(
        modifier = modifier.semantics(mergeDescendants = true) {
            role = Role.Button
            contentDescription = QrA11yCopy.reRegisterAction.text(lang)
            // What TalkBack activates: the same event the completed hold raises. It opens the PIN
            // gate only — nothing is re-registered without the PIN.
            onClick {
                currentOnHeld()
                true
            }
        },
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(TsTokens.SpacingXs)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = TsTokens.MinTouchTarget)
                .clip(shape)
                .border(1.dp, MaterialTheme.colorScheme.outline, shape)
                .pointerInput(Unit) {
                    awaitEachGesture {
                        awaitFirstDown(requireUnconsumed = false)
                        val downAt = SystemClock.uptimeMillis()
                        holding = true
                        val up = waitForUpOrCancellation()
                        holding = false
                        if (up != null && SystemClock.uptimeMillis() - downAt >= RE_REGISTER_HOLD_MS) {
                            currentOnHeld()
                        }
                    }
                }
                .padding(horizontal = TsTokens.SpacingSm, vertical = TsTokens.SpacingSm),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = if (holding) QrStrings.reRegisterHolding.text(lang) else label.text(lang),
                style = MaterialTheme.typography.labelMedium,
                textAlign = TextAlign.Center,
                modifier = Modifier.clearAndSetSemantics { }
            )
        }
        Text(
            text = QrStrings.reRegisterHold.text(lang),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            modifier = Modifier.clearAndSetSemantics { }
        )
    }
}

@Composable
private fun ReRegisterPanel(
    state: QrUiState,
    lang: QrLanguage,
    dark: Boolean,
    onEvent: (QrEvent) -> Unit
) {
    var pin by remember { mutableStateOf("") }
    Panel(tone = RiskTone.NEUTRAL, dark = dark) {
        Text(
            text = QrStrings.reRegister.text(lang),
            style = MaterialTheme.typography.titleMedium,
            modifier = Modifier.semantics { heading() }
        )
        Text(text = QrStrings.reRegisterHint.text(lang), style = MaterialTheme.typography.bodySmall)

        if (state.pinGate.open) {
            Text(
                text = QrStrings.pinUnlocked.text(lang),
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium
            )
        } else {
            OutlinedTextField(
                value = pin,
                onValueChange = { pin = it },
                label = { Text(QrStrings.pinLabel.text(lang)) },
                singleLine = true,
                enabled = !state.pinGate.lockedOut,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                visualTransformation = PasswordVisualTransformation(),
                // `label`, not `contentDescription` (QR-6): overriding the field's description
                // replaced the `TextField`'s own semantics — the label, the edit actions and the
                // "N characters entered" feedback a masked field gives — with one flat sentence.
                modifier = Modifier.fillMaxWidth()
            )
            Button(
                onClick = {
                    onEvent(QrEvent.SubmitPin(pin))
                    pin = ""
                },
                enabled = !state.pinGate.lockedOut,
                modifier = Modifier.heightIn(min = TsTokens.MinTouchTarget)
            ) { Text(QrStrings.pinSubmit.text(lang)) }

            when (state.pinGate.lastError) {
                QrPinError.WRONG_PIN -> Text(
                    text = QrStrings.pinWrong.text(lang),
                    style = MaterialTheme.typography.bodyMedium,
                    color = RiskTone.RED.onSurface(dark)
                )
                QrPinError.LOCKED_OUT -> Text(
                    text = QrStrings.pinLockedOut.text(lang),
                    style = MaterialTheme.typography.bodyMedium,
                    color = RiskTone.AMBER.onSurface(dark)
                )
                QrPinError.NOT_CONFIGURED -> Text(
                    text = QrStrings.pinNotConfigured.text(lang),
                    style = MaterialTheme.typography.bodyMedium,
                    color = RiskTone.AMBER.onSurface(dark)
                )
                QrPinError.NONE -> Unit
            }
        }
    }
}

@Composable
private fun CounterPanel(state: QrUiState, lang: QrLanguage, dark: Boolean) {
    val observed = state.lastObserved
    Panel(
        tone = RiskTone.NEUTRAL,
        dark = dark,
        modifier = Modifier.semantics(mergeDescendants = true) {
            // The count is a *state*, announced as one: "2 / 3" alone reads as decoration, and the
            // panel must also repeat that a QR that cannot be read is not evidence of tampering.
            stateDescription = QrA11yCopy.mismatchState(state.mismatchProgress, lang)
        }
    ) {
        Text(
            text = QrStrings.mismatchCounterLabel.text(lang) + ": " + state.mismatchProgress,
            style = MaterialTheme.typography.bodyLarge
        )
        val occludedFor = state.occlusion
        Text(
            text = QrStrings.occlusionTimerLabel.text(lang) + ": " +
                (if (occludedFor != null) (occludedFor.elapsedMs / 1000L).toString() + "s" else "-"),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text(
            text = QrStrings.occlusionNotTamper.text(lang),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        if (observed != null) {
            // Words, not a bare "match"/"mismatch": the verdict has to survive translation and a
            // screen reader, and "differs" must not read like "tampered".
            Text(
                text = observed.maskedHandle + " — " + QrA11yCopy.verdict(observed.matched, lang),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

/**
 * The mandatory "pakka confirmation" line, verbatim.
 *
 * One node, one sentence (QR-7): the `Surface` used to carry the sentence as a `contentDescription`
 * *and* render it as a child `Text`, so TalkBack stopped on the same sentence twice. Merging the
 * descendants keeps the visible `Text` as the single source of the words.
 */
@Composable
private fun MandatoryConfirmationBanner(lang: QrLanguage, dark: Boolean) {
    Surface(
        color = RiskTone.NEUTRAL.container(dark),
        contentColor = RiskTone.NEUTRAL.onContainer(dark),
        shape = RoundedCornerShape(TsTokens.CornerSmall),
        border = BorderStroke(1.dp, RiskTone.NEUTRAL.accent(dark)),
        modifier = Modifier
            .fillMaxWidth()
            .semantics(mergeDescendants = true) { }
    ) {
        Text(
            text = QrStrings.mandatoryConfirmation.text(lang),
            style = MaterialTheme.typography.bodyLarge,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(TsTokens.SpacingMd)
        )
    }
}

@Composable
private fun Panel(
    tone: RiskTone,
    dark: Boolean,
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit
) {
    Surface(
        color = tone.container(dark),
        contentColor = tone.onContainer(dark),
        shape = RoundedCornerShape(TsTokens.CornerLarge),
        border = BorderStroke(1.dp, tone.accent(dark)),
        modifier = modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(TsTokens.SpacingMd),
            verticalArrangement = Arrangement.spacedBy(TsTokens.SpacingXs),
            content = content
        )
    }
}

// -------------------------------------------------------------------------------------- previews ----

@Preview(showBackground = true, heightDp = 900)
@Composable
private fun QrGuardPreviewWatching() {
    TrustShieldTheme {
        QrGuardScreen(
            state = QrUiState(
                phase = QrPhase.WATCH,
                camera = CameraUiStatus.ACTIVE,
                payees = listOf(
                    RegisteredPayee("dukaan.ravi@okaxis", "Sharma Kirana"),
                    RegisteredPayee("sharmakirana@ybl", "Sharma Kirana")
                ),
                consecutiveMismatches = 1,
                lastObserved = ObservedQr("9876543210@ybl", "Sharma Kirana", matched = false, atMs = 1_000L)
            ),
            onEvent = {}
        )
    }
}
