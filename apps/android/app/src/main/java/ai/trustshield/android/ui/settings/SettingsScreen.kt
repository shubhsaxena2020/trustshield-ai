package ai.trustshield.android.ui.settings

import android.view.View
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import kotlinx.coroutines.delay
import ai.trustshield.android.data.preferences.AppLanguage
import ai.trustshield.android.data.preferences.Sensitivity
import ai.trustshield.android.data.preferences.ThemeMode
import ai.trustshield.android.ui.theme.TsTokens
import ai.trustshield.android.ui.theme.TrustShieldTheme

/**
 * How long the "defaults applied" announcement waits before it is spoken (ST-2). Long enough for
 * the reset confirmation dialog's window to finish being removed — an announcement made into a
 * window that is closing is dropped — and short enough to still read as a direct answer to the tap.
 */
private const val RESET_ANNOUNCE_DELAY_MS = 400L

/**
 * Strings that exist only for announcements: the state of a control, and the labels of the read-only
 * device check. They are [SettingText], the same hinglish/english pair (Devanagari through
 * `ToneCopy`) that [SettingsCopy] uses, because `SettingText.forLanguage` is the only resolution
 * path on this screen that also handles [AppLanguage.SYSTEM] the way the rest of the copy does.
 *
 * None of these is a new control: there is still no "turn off all warnings" option.
 */
private object SettingsA11yCopy {

    val selected = SettingText("Chuna hua", "Selected")
    val notSelected = SettingText("Nahi chuna", "Not selected")
    val switchOn = SettingText("Chalu", "On")
    val switchOff = SettingText("Band", "Off")

    /**
     * Why the Reset button cannot be pressed (ST-5). A disabled Material button carries no click
     * action, so without this the control is reached as a bare "... , disabled" and the reason is
     * never spoken. It is only set while the screen really is at defaults, so it can never claim a
     * reset would be a no-op when it would not be.
     */
    val resetAtDefaults = SettingText("Pehle se hi default par hai", "Already at defaults")

    val deviceCheckSection = SettingText("Device check", "Device check")
    val showDeviceDetails = SettingText("Device ki jaankari dekhein", "Show device details")
    val hideDeviceDetails = SettingText("Device ki jaankari chhupayein", "Hide device details")
    val deviceAndroid = SettingText("Android", "Android")
    val deviceAbi = SettingText("ABI", "ABI")
    val deviceSpeechRecognizer = SettingText("Speech recognizer", "Speech recognizer")
    val deviceHindiLocale = SettingText("Hindi hi-IN", "Hindi hi-IN")
    val deviceCamera = SettingText("Camera permission", "Camera permission")
    val deviceMicrophone = SettingText("Microphone permission", "Microphone permission")
}

/**
 * Settings screen (work package C04, issue #45).
 *
 * Deliberately dumb: it renders [SettingsState] and forwards [SettingsEvent]s. All decisions live
 * in the pure reducer in `SettingsState.kt` so they are unit-testable without a device
 * (COMPOSE UI tests are not on the classpath — Codex owns build files).
 *
 * Accessibility contract (UI_SPEC, QUALITY_GATES gate 6):
 *  - every row is at least [TsTokens.MinTouchTarget] (48 dp) tall and full width;
 *  - radios use `Role.RadioButton` in a `selectableGroup`, switches use `Role.Switch`, so TalkBack
 *    announces the control type and its checked state;
 *  - each row merges its own label and detail (no overriding `contentDescription`) and adds a
 *    translated `stateDescription` for the current selection, so the row is `"<label>. <detail>,
 *    <state>, radio button / switch"` spoken exactly once, never as a bare "Switch, on" or as an
 *    unlabelled radio (ST-6);
 *  - the reset outcome is announced explicitly once, not left to an off-screen live region (ST-2),
 *    and the disabled Reset button carries the reason in its `stateDescription` (ST-5);
 *  - the screen title is the single top-level heading and every section title carries `heading()`,
 *    so heading navigation walks the sections in order;
 *  - the column scrolls and every label wraps (no `maxLines`), so 200% font scale at 320 dp width
 *    cannot clip content;
 *  - state is never conveyed by colour alone.
 *
 * There is no "turn off all warnings" control, by design.
 *
 * // SEAM: C01 (`ui/navigation/AppNav.kt`) supplies [state] and persists
 * // `state.preferences` through `SharedPreferencesUserPreferencesStore` / A05's threshold
 * // consumer. Until A05 exists, `SensitivityPolicy.thresholds(...)` is the contract it reads.
 */
@Composable
fun SettingsScreen(
    state: SettingsState,
    onEvent: (SettingsEvent) -> Unit,
    modifier: Modifier = Modifier
) {
    val copy: (SettingText) -> String = { state.text(it) }

    // ---- ST-2: the reset outcome is announced, not left at the bottom of the page --------------
    // The banner is the last child of this scrolling column, so when the confirmation closes the
    // user is still up at the Reset button and the banner is off-screen. A `liveRegion` on it
    // would not help: TalkBack drops live-region events from nodes that are not visible to the
    // user, and moving focus to the banner would yank the screen to the bottom of the page. So the
    // outcome is announced once, explicitly:
    //  - the announcement waits for the confirmation dialog's window to finish closing, because an
    //    announcement dispatched into a window that is being removed is swallowed;
    //  - `rememberSaveable` stops a rotation with the notice still up from repeating it, and the
    //    flag is cleared the moment the notice is dismissed so a later reset announces again;
    //  - the banner itself stays a plain node (no `liveRegion`), so there is exactly one channel
    //    and the confirmation can never be spoken twice.
    val view = LocalView.current
    val resetAppliedMessage = copy(SettingsCopy.resetApplied)
    var resetAnnounced by rememberSaveable { mutableStateOf(false) }

    LaunchedEffect(state.resetApplied, resetAppliedMessage) {
        if (!state.resetApplied) {
            resetAnnounced = false
            return@LaunchedEffect
        }
        if (resetAnnounced) return@LaunchedEffect
        resetAnnounced = true
        delay(RESET_ANNOUNCE_DELAY_MS)
        announceToScreenReader(view, resetAppliedMessage)
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(
                horizontal = TsTokens.SpacingLg,
                vertical = TsTokens.SpacingXl
            ),
        verticalArrangement = Arrangement.spacedBy(TsTokens.SpacingSm)
    ) {
        // The one top-level heading on this screen; the section titles below are its subsections.
        Text(
            text = copy(SettingsCopy.screenTitle),
            style = MaterialTheme.typography.headlineSmall,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.semantics { heading() }
        )
        Text(
            text = copy(SettingsCopy.screenSubtitle),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )

        Spacer(Modifier.height(TsTokens.SpacingMd))

        // ---- Theme ---------------------------------------------------------------------------
        SettingsSection(title = copy(SettingsCopy.themeSection)) {
            OptionRow(
                label = copy(SettingsCopy.themeSystem),
                detail = copy(SettingsCopy.themeSystemDetail),
                selected = state.themeMode == ThemeMode.SYSTEM,
                language = state.language,
                onClick = { onEvent(SettingsEvent.SelectTheme(ThemeMode.SYSTEM)) }
            )
            OptionRow(
                label = copy(SettingsCopy.themeLight),
                detail = null,
                selected = state.themeMode == ThemeMode.LIGHT,
                language = state.language,
                onClick = { onEvent(SettingsEvent.SelectTheme(ThemeMode.LIGHT)) }
            )
            OptionRow(
                label = copy(SettingsCopy.themeDark),
                detail = null,
                selected = state.themeMode == ThemeMode.DARK,
                language = state.language,
                onClick = { onEvent(SettingsEvent.SelectTheme(ThemeMode.DARK)) }
            )
        }

        // ---- Language ------------------------------------------------------------------------
        SettingsSection(title = copy(SettingsCopy.languageSection)) {
            OptionRow(
                label = copy(SettingsCopy.languageSystem),
                detail = null,
                selected = state.language == AppLanguage.SYSTEM,
                language = state.language,
                onClick = { onEvent(SettingsEvent.SelectLanguage(AppLanguage.SYSTEM)) }
            )
            OptionRow(
                label = copy(SettingsCopy.languageHinglish),
                detail = null,
                selected = state.language == AppLanguage.HINGLISH,
                language = state.language,
                onClick = { onEvent(SettingsEvent.SelectLanguage(AppLanguage.HINGLISH)) }
            )
            OptionRow(
                label = copy(SettingsCopy.languageEnglish),
                detail = null,
                selected = state.language == AppLanguage.ENGLISH,
                language = state.language,
                onClick = { onEvent(SettingsEvent.SelectLanguage(AppLanguage.ENGLISH)) }
            )
            OptionRow(
                label = copy(SettingsCopy.languageHindi),
                detail = null,
                selected = state.language == AppLanguage.HINDI,
                language = state.language,
                onClick = { onEvent(SettingsEvent.SelectLanguage(AppLanguage.HINDI)) }
            )
            SupportingNote(copy(SettingsCopy.languageHint))
        }

        // ---- Sensitivity ---------------------------------------------------------------------
        SettingsSection(title = copy(SettingsCopy.sensitivitySection)) {
            OptionRow(
                label = copy(SettingsCopy.sensitivityLow),
                detail = copy(SettingsCopy.sensitivityLowDetail),
                selected = state.sensitivity == Sensitivity.LOW,
                language = state.language,
                onClick = { onEvent(SettingsEvent.SelectSensitivity(Sensitivity.LOW)) }
            )
            OptionRow(
                label = copy(SettingsCopy.sensitivityBalanced),
                detail = copy(SettingsCopy.sensitivityBalancedDetail),
                selected = state.sensitivity == Sensitivity.BALANCED,
                language = state.language,
                onClick = { onEvent(SettingsEvent.SelectSensitivity(Sensitivity.BALANCED)) }
            )
            OptionRow(
                label = copy(SettingsCopy.sensitivityHigh),
                detail = copy(SettingsCopy.sensitivityHighDetail),
                selected = state.sensitivity == Sensitivity.HIGH,
                language = state.language,
                onClick = { onEvent(SettingsEvent.SelectSensitivity(Sensitivity.HIGH)) }
            )
            SupportingNote(copy(SettingsCopy.sensitivitySafetyNote))
        }

        // ---- Haptics -------------------------------------------------------------------------
        SettingsSection(title = copy(SettingsCopy.hapticsSection)) {
            ToggleRow(
                label = copy(SettingsCopy.hapticsLabel),
                detail = copy(SettingsCopy.hapticsDetail),
                checked = state.haptics,
                language = state.language,
                onCheckedChange = { onEvent(SettingsEvent.SetHaptics(it)) }
            )
        }

        // ---- Reduced motion ------------------------------------------------------------------
        SettingsSection(title = copy(SettingsCopy.reducedMotionSection)) {
            ToggleRow(
                label = copy(SettingsCopy.reducedMotionLabel),
                detail = copy(SettingsCopy.reducedMotionDetail),
                checked = state.reducedMotion,
                language = state.language,
                onCheckedChange = { onEvent(SettingsEvent.SetReducedMotion(it)) }
            )
        }

        DeviceCheckPanel(english = state.preferences.language == AppLanguage.ENGLISH)

        Spacer(Modifier.height(TsTokens.SpacingLg))

        // ST-5: at defaults the button is disabled, and a disabled Material button carries no
        // click action, so TalkBack would reach it as a bare "... , disabled" and never say why.
        // The reason rides on the label node inside the button instead of on the button's own
        // modifier: the button already merges its descendants, so a state description set on the
        // label is merged up into the single button node (an extra `semantics` block on the button
        // itself would be a second node carrying text that the button's own merge stops at).
        // Nothing is set while a reset would actually do something, so the button never claims to
        // be at defaults when it is not.
        val resetLabel = copy(SettingsCopy.resetAction)
        OutlinedButton(
            onClick = { onEvent(SettingsEvent.RequestReset) },
            enabled = !state.isAtDefaults,
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = TsTokens.MinTouchTarget)
        ) {
            Text(
                text = resetLabel,
                style = MaterialTheme.typography.labelLarge,
                modifier = Modifier.semantics {
                    if (state.isAtDefaults) {
                        stateDescription = copy(SettingsA11yCopy.resetAtDefaults)
                    }
                }
            )
        }

        Spacer(Modifier.height(TsTokens.SpacingSm))

        Text(
            text = copy(SettingsCopy.privacyNote),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        SettingsSection(title = copy(SettingsCopy.aboutSection)) {
            SupportingNote(copy(SettingsCopy.aboutBody))
        }

        if (state.resetApplied) {
            Spacer(Modifier.height(TsTokens.SpacingMd))
            ResetAppliedBanner(
                message = copy(SettingsCopy.resetApplied),
                dismissLabel = copy(SettingsCopy.dismissOk),
                onDismiss = { onEvent(SettingsEvent.DismissNotice) }
            )
        }
    }

    if (state.resetConfirmationVisible) {
        AlertDialog(
            onDismissRequest = { onEvent(SettingsEvent.CancelReset) },
            title = { Text(copy(SettingsCopy.resetDialogTitle)) },
            text = { Text(copy(SettingsCopy.resetDialogBody)) },
            confirmButton = {
                TextButton(
                    onClick = { onEvent(SettingsEvent.ConfirmReset) },
                    modifier = Modifier.heightIn(min = TsTokens.MinTouchTarget)
                ) {
                    Text(copy(SettingsCopy.resetConfirm))
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { onEvent(SettingsEvent.CancelReset) },
                    modifier = Modifier.heightIn(min = TsTokens.MinTouchTarget)
                ) {
                    Text(copy(SettingsCopy.resetCancel))
                }
            }
        )
    }
}

@Composable
private fun DeviceCheckPanel(english: Boolean) {
    val context = LocalContext.current
    var expanded by remember { mutableStateOf(false) }
    var hindiLocale by remember { mutableStateOf(DeviceCheckLocale.NOT_CHECKED) }
    val current = DeviceCheckProbe.snapshot(context, hindiLocale)
    // The device check is read-only diagnostics; every visible string still comes from the copy
    // layer. It keeps the screen's existing boolean split because `DeviceCheckCopy` in
    // `DeviceCheck.kt` (not this file) only knows Hinglish and English.
    val copy: (SettingText) -> String = {
        it.forLanguage(if (english) AppLanguage.ENGLISH else AppLanguage.HINGLISH)
    }

    SettingsSection(title = copy(SettingsA11yCopy.deviceCheckSection)) {
        TextButton(
            onClick = { expanded = !expanded },
            modifier = Modifier.fillMaxWidth().heightIn(min = TsTokens.MinTouchTarget),
        ) {
            Text(
                text = copy(
                    if (expanded) SettingsA11yCopy.hideDeviceDetails
                    else SettingsA11yCopy.showDeviceDetails
                )
            )
        }
        if (expanded) {
            LaunchedEffect(Unit) {
                DeviceCheckProbe.checkHindiLocale(
                    context = context,
                    executor = ContextCompat.getMainExecutor(context),
                    onResult = { hindiLocale = it },
                )
            }
            val locale = DeviceCheckCopy.localeStatus(current.hindiLocale, english)
            Column(verticalArrangement = Arrangement.spacedBy(TsTokens.SpacingXs)) {
                DeviceCheckLine(
                    copy(SettingsA11yCopy.deviceAndroid),
                    "${current.androidVersion} (API ${current.apiLevel})"
                )
                DeviceCheckLine(copy(SettingsA11yCopy.deviceAbi), current.abi)
                DeviceCheckLine(
                    copy(SettingsA11yCopy.deviceSpeechRecognizer),
                    DeviceCheckCopy.availability(current.recognizerAvailable, english)
                )
                DeviceCheckLine(
                    copy(SettingsA11yCopy.deviceHindiLocale),
                    locale,
                    announceChanges = true
                )
                DeviceCheckLine(
                    copy(SettingsA11yCopy.deviceCamera),
                    DeviceCheckCopy.permission(current.cameraPermission, english)
                )
                DeviceCheckLine(
                    copy(SettingsA11yCopy.deviceMicrophone),
                    DeviceCheckCopy.permission(current.microphonePermission, english)
                )
            }
        }
    }
}

/**
 * One read-only diagnostic line.
 *
 * The label and its value are merged into a single node and the value is part of the announced
 * content, so the status is spoken as text and never depends on colour. A "not checked" value is
 * announced exactly as [DeviceCheckCopy] writes it, which is a different sentence from
 * "not supported".
 *
 * [announceChanges] makes the line a polite live region. Only the Hindi-locale line sets it: its
 * value arrives from an asynchronous probe, so the first value on screen is "not checked" and the
 * resolved answer would otherwise replace it silently for a screen-reader user.
 *
 * Stacked instead of side by side on purpose: in a `Row` the label was the weighted child, so at
 * 320 dp with a 200% font scale it was squeezed to zero width and the pair clipped. A column always
 * wraps, and the whole line is still one 48 dp touch target and one focus stop.
 */
@Composable
private fun DeviceCheckLine(label: String, value: String, announceChanges: Boolean = false) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = TsTokens.MinTouchTarget)
            .semantics(mergeDescendants = true) {
                contentDescription = "$label. $value"
                if (announceChanges) {
                    liveRegion = LiveRegionMode.Polite
                }
            }
            .padding(vertical = TsTokens.SpacingXs),
        verticalArrangement = Arrangement.spacedBy(TsTokens.SpacingXs)
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface
        )
    }
}

@Composable
private fun SettingsSection(
    title: String,
    content: @Composable ColumnScope.() -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = TsTokens.SpacingMd),
        verticalArrangement = Arrangement.spacedBy(TsTokens.SpacingXs)
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.semantics { heading() }
        )
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .selectableGroup(),
            content = content
        )
    }
}

/**
 * Radio row. [detail] is optional supporting text. The row merges its descendants, so the label and
 * the detail are spoken as one sentence and the [RadioButton] inside is never a second focus stop
 * (`onClick = null` keeps it non-interactive and `clearAndSetSemantics` keeps it out of the
 * announcement entirely).
 *
 * [language] resolves the *state* announcement. `selectable` only sets a `Selected` boolean; the
 * wording TalkBack derives from it is the platform's own and not localised, so an explicit
 * translated `stateDescription` reports the current selection of this row.
 *
 * No `contentDescription`: it would replace the child label and detail with a hand-built copy of the
 * same words on a node that already merges them, so the row was read twice (ST-6). The merged
 * children now provide the name and `stateDescription` + `selectable` provide state and role, which
 * is `"<label>. <detail>, <state>, radio button"` spoken once.
 */
@Composable
private fun OptionRow(
    label: String,
    detail: String?,
    selected: Boolean,
    language: AppLanguage,
    onClick: () -> Unit
) {
    val stateLabel = (if (selected) SettingsA11yCopy.selected else SettingsA11yCopy.notSelected)
        .forLanguage(language)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = TsTokens.MinTouchTarget)
            .selectable(
                selected = selected,
                role = Role.RadioButton,
                onClick = onClick
            )
            .semantics(mergeDescendants = true) {
                stateDescription = stateLabel
            }
            .padding(vertical = TsTokens.SpacingXs),
        verticalAlignment = Alignment.CenterVertically
    ) {
        RadioButton(
            selected = selected,
            onClick = null,
            modifier = Modifier.clearAndSetSemantics {}
        )
        Spacer(Modifier.width(TsTokens.SpacingMd))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = label,
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurface
            )
            if (!detail.isNullOrBlank()) {
                Text(
                    text = detail,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

/**
 * Switch row. The switch itself has `onCheckedChange = null`; the whole 48 dp row is the toggle
 * target and owns the semantics, so TalkBack reports "Switch, on/off" with our label and a
 * translated [stateDescription] instead of the platform's English "On"/"Off".
 *
 * As in [OptionRow] there is no `contentDescription` (ST-6): the row merges label and detail, so
 * adding a hand-built copy of the same words on the same merged node only made the row speak twice.
 * The decorative [Switch] is cleared so it cannot add a second set of state semantics.
 */
@Composable
private fun ToggleRow(
    label: String,
    detail: String,
    checked: Boolean,
    language: AppLanguage,
    onCheckedChange: (Boolean) -> Unit
) {
    val stateLabel = (if (checked) SettingsA11yCopy.switchOn else SettingsA11yCopy.switchOff)
        .forLanguage(language)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = TsTokens.MinTouchTarget)
            .toggleable(
                value = checked,
                role = Role.Switch,
                onValueChange = onCheckedChange
            )
            .semantics(mergeDescendants = true) {
                stateDescription = stateLabel
            }
            .padding(vertical = TsTokens.SpacingXs),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = label,
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = detail,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Spacer(Modifier.width(TsTokens.SpacingMd))
        Switch(
            checked = checked,
            onCheckedChange = null,
            modifier = Modifier.clearAndSetSemantics {}
        )
    }
}

@Composable
private fun SupportingNote(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(top = TsTokens.SpacingXs)
    )
}

/**
 * Speaks one line to a screen reader without moving focus and without scrolling the page — the
 * channel ST-2 needs, because the "defaults applied" banner sits at the bottom of a long column.
 *
 * `View.announceForAccessibility` is the only announcement channel that exists on every supported
 * API level (minSdk 26). It is deprecated on API 36 in favour of `AccessibilityManager`, which needs
 * an `AccessibilityEvent` and API 34; the deprecated call is kept and isolated here, with the reason
 * written down, instead of being scattered through the screen.
 */
@Suppress("DEPRECATION")
private fun announceToScreenReader(view: View, message: String) {
    view.announceForAccessibility(message)
}

/**
 * The "defaults applied" banner. It is deliberately **not** a `liveRegion` and it does not take
 * focus: it is the last child of a long scrolling column, so TalkBack would drop a live-region
 * event for it whenever it is below the fold, and a focus move would jump the screen to the bottom
 * of the page. The outcome is announced exactly once by the `LaunchedEffect` in [SettingsScreen]
 * instead, so the banner is a plain readable node the user can also swipe to later (ST-2).
 */
@Composable
private fun ResetAppliedBanner(
    message: String,
    dismissLabel: String,
    onDismiss: () -> Unit
) {
    Surface(
        color = MaterialTheme.colorScheme.secondaryContainer,
        contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
        shape = MaterialTheme.shapes.medium,
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.padding(TsTokens.SpacingMd),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = message,
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.weight(1f)
            )
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.heightIn(min = TsTokens.MinTouchTarget)
            ) {
                Text(dismissLabel)
            }
        }
    }
}

// ---------------------------------------------------------------------------------------------
// Previews (compile-time only; no device or emulator was used for this package).
// ---------------------------------------------------------------------------------------------

@Preview(name = "Settings — Hinglish, light", showBackground = true, widthDp = 360)
@Composable
private fun SettingsScreenHinglishPreview() {
    TrustShieldTheme(darkTheme = false) {
        Surface(color = MaterialTheme.colorScheme.background) {
            SettingsScreen(state = SettingsState(), onEvent = {})
        }
    }
}

@Preview(name = "Settings — English, dark", showBackground = true, widthDp = 360)
@Composable
private fun SettingsScreenEnglishDarkPreview() {
    TrustShieldTheme(darkTheme = true) {
        Surface(color = MaterialTheme.colorScheme.background) {
            SettingsScreen(
                state = SettingsState(
                    preferences = ai.trustshield.android.data.preferences.UserPreferences(
                        language = AppLanguage.ENGLISH,
                        sensitivity = Sensitivity.HIGH
                    )
                ),
                onEvent = {}
            )
        }
    }
}

@Preview(name = "Settings — reset confirmation", showBackground = true, widthDp = 360)
@Composable
private fun SettingsScreenResetPreview() {
    TrustShieldTheme(darkTheme = false) {
        Surface(color = MaterialTheme.colorScheme.background) {
            SettingsScreen(
                state = SettingsState(notice = SettingsNotice.RESET_REQUESTED),
                onEvent = {}
            )
        }
    }
}
