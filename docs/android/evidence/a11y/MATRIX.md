# Accessibility capture matrix - 40 gate cells (+ 24 phase 2)

Checklist for the screenshot half of issue #97. Produced by lane C on branch
`android/P4-laneC-quality-20261027-1930`. **Nothing in this file is a measurement.** Every cell starts
at `not run` and this file alone can never mark an audit row PASS.

Protocol: `docs/android/evidence/a11y/README.md` (filenames, lock file, restore block, PASS rule) and
`docs/android/A11Y_AUDIT.md` §4.5 (required cells), §4.6 (per-cell pass criteria), §7 (limitations),
§8 (what may become PASS). Read both before touching a cell.

## 1. Status vocabulary

| status | meaning |
|---|---|
| `not run` | default. No file exists. |
| `captured` | `tools/a11y/capture_matrix.sh` wrote the file, verified the PNG header and a non-trivial byte count, and appended a row with its SHA-256 to `capture-manifest-<session>.tsv`. **A stored image, not a judgement.** |
| `skipped-manual` | an `operator` cell whose in-app state never got reached (no demo tap, or the operator declined). No file exists. |
| `failed` | the script attempted the cell and the capture did not verify (0 bytes, no PNG magic, adb error). Investigate before retrying. |

`PASS` is deliberately **not** a status here. A cell becomes evidence only when a human has looked at
the image against `A11Y_AUDIT.md` §4.6 - nothing clipped, every primary action visible or one obvious
scroll away with a hint, touch targets >= 48 dp in both axes, risk distinguishable without colour,
nothing pulsing - and then the *audit row* is what moves, in a commit that cites the filename.
`capture_matrix.sh` asserts no verdict: it can only observe that bytes arrived.

## 2. Filename convention

Exactly `a11y-<screen>-<fontscale>-<theme>-<width>-<orientation>.png`, written into
`docs/android/evidence/a11y/`, per `README.md` §2. No other spelling is accepted evidence.

| token | values used here |
|---|---|
| `<screen>` | `home`, `result-high`, `result-low`, `call-consent`, `call-critical`, `qr-setup`, `qr-mismatch`, `settings` |
| `<fontscale>` | `1.0`, `1.3`, `1.5`, `2.0` |
| `<theme>` | `light`, `dark` |
| `<width>` | `320dp` (`wm size 840x2400`), `360dp` (`wm size 945x2400`) |
| `<orientation>` | `portrait`, `landscape` |

The `demo` token the README allows is not used by this matrix: `A11Y_AUDIT.md` §4.5 does not require
it, and the staged demo is reached inside the `call-critical` cell rather than as a destination.

## 3. Why 40 cells and 64 rows

`A11Y_AUDIT.md` §4.5 headlines "40 cells" over a table with **eight** config columns and eight screen
rows - which is 64, not 40. The arithmetic in the audit is inconsistent and this lane cannot fix the
audit (not its file), so the count is made explicit here instead of quietly picking a number:

- **Gate block, C01-C40** - the eight screens x the five portrait columns of §4.5 (1.0/360 light,
  1.0/360 dark, 1.3/320 light, 1.5/320 light, 2.0/320 light). This is the set the "40" in the audit
  can only mean, and it is the set `capture_matrix.sh --phase gate` runs by default.
- **Phase 2, C41-C64** - the same eight screens x the three remaining §4.5 columns (2.0/320 dark,
  1.0/360 landscape, 2.0/320 landscape), run with `--phase p2` or `--phase all`. Not part of the 40,
  not silently dropped.

40 + 24 = 64 = §4.5's eight columns x eight screens. §4.5 does not pin a theme for either landscape
column; this file fixes 1.0 landscape to `light` and 2.0 landscape to `dark`, so dark-and-landscape is
covered too. Dark at 1.3 and 1.5 is still untouched by any column of §4.5 - that gap belongs to the
audit, not to this harness (see §6 below).

## 4. Landscape is a height test, not a 320 dp width test

`wm size` overrides the *natural* display size; rotation then swaps the window. With
`wm size 840x2400` + `user_rotation 1` the app window is 2400x840 px = **914 x 320 dp** at the AVD's
420 dpi. So a landscape cell's `<width>` token records the override in force (`320dp`), while the
number that actually constrains the layout in landscape is the 320 dp *height* at 2.0x text. Judge
landscape cells on the height squeeze, and do not "fix" the mismatch by touching `wm density` - that
would change the dp width `A11Y_AUDIT.md` §4.3 forbids changing.

## 5. How each cell is driven

| entry | mechanism | cells |
|---|---|---|
| `auto` | `am start -n ai.trustshield.android/.MainActivity --es ai.trustshield.android.extra.ROUTE <home\|call_shield\|qr_guard\|settings>` | home, call-consent, qr-setup, settings |
| `auto` | `am start -a android.intent.action.SEND -t text/plain --es android.intent.extra.TEXT <fixture>`; the app analyses locally and lands on Result (`MainActivity.sharedText` -> `requestedEntry = RESULT`) | result-high, result-low |
| `operator` | same route launch, then the operator reaches the state in-app and confirms on screen before the capture | call-critical, qr-mismatch |

Fixtures are the two `ResultFixtures` sources, both pure ASCII, so they survive `adb shell` quoting:
`ResultFixtures.DIGITAL_ARREST_SOURCE` (RED) and `ResultFixtures.BANK_CREDIT_SOURCE` (GREEN). They are
hand-written fixtures, not model output - say so in the session note, exactly as
`ResultFixtures.FIXTURE_LABEL` does.

There is no intent extra, shortcut or debug flag for a *pre-scored* CRITICAL Call Shield session or
for a *pre-armed* QR mismatch: `AppRoute.EXTRA_ROUTE` is the only extra `MainActivity` reads, and both
of those states are reached by tapping inside the app (staged demo, `Simulate scan (demo)`). Those are
the two cells a script cannot drive unattended - see §7.

## 6. Gate block - C01 to C40

| id | screen | state | font | theme | width | orientation | file | entry | status |
|---|---|---|---|---|---|---|---|---|---|
| C01 | Home / Scan | empty field, Hinglish, nothing pasted | 1.0 | light | 360dp | portrait | `a11y-home-1.0-light-360dp-portrait.png` | auto | not run |
| C02 | Home / Scan | empty field, Hinglish, nothing pasted | 1.0 | dark | 360dp | portrait | `a11y-home-1.0-dark-360dp-portrait.png` | auto | not run |
| C03 | Home / Scan | empty field, Hinglish, nothing pasted | 1.3 | light | 320dp | portrait | `a11y-home-1.3-light-320dp-portrait.png` | auto | not run |
| C04 | Home / Scan | empty field, Hinglish, nothing pasted | 1.5 | light | 320dp | portrait | `a11y-home-1.5-light-320dp-portrait.png` | auto | not run |
| C05 | Home / Scan | empty field, Hinglish, nothing pasted | 2.0 | light | 320dp | portrait | `a11y-home-2.0-light-320dp-portrait.png` | auto | not run |
| C06 | Result (scam = HIGH) | digital-arrest fixture, RED verdict | 1.0 | light | 360dp | portrait | `a11y-result-high-1.0-light-360dp-portrait.png` | auto | not run |
| C07 | Result (scam = HIGH) | digital-arrest fixture, RED verdict | 1.0 | dark | 360dp | portrait | `a11y-result-high-1.0-dark-360dp-portrait.png` | auto | not run |
| C08 | Result (scam = HIGH) | digital-arrest fixture, RED verdict | 1.3 | light | 320dp | portrait | `a11y-result-high-1.3-light-320dp-portrait.png` | auto | not run |
| C09 | Result (scam = HIGH) | digital-arrest fixture, RED verdict | 1.5 | light | 320dp | portrait | `a11y-result-high-1.5-light-320dp-portrait.png` | auto | not run |
| C10 | Result (scam = HIGH) | digital-arrest fixture, RED verdict | 2.0 | light | 320dp | portrait | `a11y-result-high-2.0-light-320dp-portrait.png` | auto | not run |
| C11 | Result (legit = LOW) | bank-credit fixture, GREEN verdict | 1.0 | light | 360dp | portrait | `a11y-result-low-1.0-light-360dp-portrait.png` | auto | not run |
| C12 | Result (legit = LOW) | bank-credit fixture, GREEN verdict | 1.0 | dark | 360dp | portrait | `a11y-result-low-1.0-dark-360dp-portrait.png` | auto | not run |
| C13 | Result (legit = LOW) | bank-credit fixture, GREEN verdict | 1.3 | light | 320dp | portrait | `a11y-result-low-1.3-light-320dp-portrait.png` | auto | not run |
| C14 | Result (legit = LOW) | bank-credit fixture, GREEN verdict | 1.5 | light | 320dp | portrait | `a11y-result-low-1.5-light-320dp-portrait.png` | auto | not run |
| C15 | Result (legit = LOW) | bank-credit fixture, GREEN verdict | 2.0 | light | 320dp | portrait | `a11y-result-low-2.0-light-320dp-portrait.png` | auto | not run |
| C16 | Call Shield (consent gate) | fresh launch, consent NOT_GIVEN | 1.0 | light | 360dp | portrait | `a11y-call-consent-1.0-light-360dp-portrait.png` | auto | not run |
| C17 | Call Shield (consent gate) | fresh launch, consent NOT_GIVEN | 1.0 | dark | 360dp | portrait | `a11y-call-consent-1.0-dark-360dp-portrait.png` | auto | not run |
| C18 | Call Shield (consent gate) | fresh launch, consent NOT_GIVEN | 1.3 | light | 320dp | portrait | `a11y-call-consent-1.3-light-320dp-portrait.png` | auto | not run |
| C19 | Call Shield (consent gate) | fresh launch, consent NOT_GIVEN | 1.5 | light | 320dp | portrait | `a11y-call-consent-1.5-light-320dp-portrait.png` | auto | not run |
| C20 | Call Shield (consent gate) | fresh launch, consent NOT_GIVEN | 2.0 | light | 320dp | portrait | `a11y-call-consent-2.0-light-320dp-portrait.png` | auto | not run |
| C21 | Call Shield (CRITICAL) | staged demo, step 4 / 4 | 1.0 | light | 360dp | portrait | `a11y-call-critical-1.0-light-360dp-portrait.png` | operator | not run |
| C22 | Call Shield (CRITICAL) | staged demo, step 4 / 4 | 1.0 | dark | 360dp | portrait | `a11y-call-critical-1.0-dark-360dp-portrait.png` | operator | not run |
| C23 | Call Shield (CRITICAL) | staged demo, step 4 / 4 | 1.3 | light | 320dp | portrait | `a11y-call-critical-1.3-light-320dp-portrait.png` | operator | not run |
| C24 | Call Shield (CRITICAL) | staged demo, step 4 / 4 | 1.5 | light | 320dp | portrait | `a11y-call-critical-1.5-light-320dp-portrait.png` | operator | not run |
| C25 | Call Shield (CRITICAL) | staged demo, step 4 / 4 | 2.0 | light | 320dp | portrait | `a11y-call-critical-2.0-light-320dp-portrait.png` | operator | not run |
| C26 | QR Guard (setup) | nothing registered yet | 1.0 | light | 360dp | portrait | `a11y-qr-setup-1.0-light-360dp-portrait.png` | auto | not run |
| C27 | QR Guard (setup) | nothing registered yet | 1.0 | dark | 360dp | portrait | `a11y-qr-setup-1.0-dark-360dp-portrait.png` | auto | not run |
| C28 | QR Guard (setup) | nothing registered yet | 1.3 | light | 320dp | portrait | `a11y-qr-setup-1.3-light-320dp-portrait.png` | auto | not run |
| C29 | QR Guard (setup) | nothing registered yet | 1.5 | light | 320dp | portrait | `a11y-qr-setup-1.5-light-320dp-portrait.png` | auto | not run |
| C30 | QR Guard (setup) | nothing registered yet | 2.0 | light | 320dp | portrait | `a11y-qr-setup-2.0-light-320dp-portrait.png` | auto | not run |
| C31 | QR Guard (mismatch) | after 'Demo: sticker tamper' | 1.0 | light | 360dp | portrait | `a11y-qr-mismatch-1.0-light-360dp-portrait.png` | operator | not run |
| C32 | QR Guard (mismatch) | after 'Demo: sticker tamper' | 1.0 | dark | 360dp | portrait | `a11y-qr-mismatch-1.0-dark-360dp-portrait.png` | operator | not run |
| C33 | QR Guard (mismatch) | after 'Demo: sticker tamper' | 1.3 | light | 320dp | portrait | `a11y-qr-mismatch-1.3-light-320dp-portrait.png` | operator | not run |
| C34 | QR Guard (mismatch) | after 'Demo: sticker tamper' | 1.5 | light | 320dp | portrait | `a11y-qr-mismatch-1.5-light-320dp-portrait.png` | operator | not run |
| C35 | QR Guard (mismatch) | after 'Demo: sticker tamper' | 2.0 | light | 320dp | portrait | `a11y-qr-mismatch-2.0-light-320dp-portrait.png` | operator | not run |
| C36 | Settings | top of screen, Hinglish | 1.0 | light | 360dp | portrait | `a11y-settings-1.0-light-360dp-portrait.png` | auto | not run |
| C37 | Settings | top of screen, Hinglish | 1.0 | dark | 360dp | portrait | `a11y-settings-1.0-dark-360dp-portrait.png` | auto | not run |
| C38 | Settings | top of screen, Hinglish | 1.3 | light | 320dp | portrait | `a11y-settings-1.3-light-320dp-portrait.png` | auto | not run |
| C39 | Settings | top of screen, Hinglish | 1.5 | light | 320dp | portrait | `a11y-settings-1.5-light-320dp-portrait.png` | auto | not run |
| C40 | Settings | top of screen, Hinglish | 2.0 | light | 320dp | portrait | `a11y-settings-2.0-light-320dp-portrait.png` | auto | not run |

## 7. Phase 2 block - C41 to C64

| id | screen | state | font | theme | width | orientation | file | entry | status |
|---|---|---|---|---|---|---|---|---|---|
| C41 | Home / Scan | empty field, Hinglish, nothing pasted | 2.0 | dark | 320dp | portrait | `a11y-home-2.0-dark-320dp-portrait.png` | auto | not run |
| C42 | Home / Scan | empty field, Hinglish, nothing pasted | 1.0 | light | 360dp | landscape | `a11y-home-1.0-light-360dp-landscape.png` | auto | not run |
| C43 | Home / Scan | empty field, Hinglish, nothing pasted | 2.0 | dark | 320dp | landscape | `a11y-home-2.0-dark-320dp-landscape.png` | auto | not run |
| C44 | Result (scam = HIGH) | digital-arrest fixture, RED verdict | 2.0 | dark | 320dp | portrait | `a11y-result-high-2.0-dark-320dp-portrait.png` | auto | not run |
| C45 | Result (scam = HIGH) | digital-arrest fixture, RED verdict | 1.0 | light | 360dp | landscape | `a11y-result-high-1.0-light-360dp-landscape.png` | auto | not run |
| C46 | Result (scam = HIGH) | digital-arrest fixture, RED verdict | 2.0 | dark | 320dp | landscape | `a11y-result-high-2.0-dark-320dp-landscape.png` | auto | not run |
| C47 | Result (legit = LOW) | bank-credit fixture, GREEN verdict | 2.0 | dark | 320dp | portrait | `a11y-result-low-2.0-dark-320dp-portrait.png` | auto | not run |
| C48 | Result (legit = LOW) | bank-credit fixture, GREEN verdict | 1.0 | light | 360dp | landscape | `a11y-result-low-1.0-light-360dp-landscape.png` | auto | not run |
| C49 | Result (legit = LOW) | bank-credit fixture, GREEN verdict | 2.0 | dark | 320dp | landscape | `a11y-result-low-2.0-dark-320dp-landscape.png` | auto | not run |
| C50 | Call Shield (consent gate) | fresh launch, consent NOT_GIVEN | 2.0 | dark | 320dp | portrait | `a11y-call-consent-2.0-dark-320dp-portrait.png` | auto | not run |
| C51 | Call Shield (consent gate) | fresh launch, consent NOT_GIVEN | 1.0 | light | 360dp | landscape | `a11y-call-consent-1.0-light-360dp-landscape.png` | auto | not run |
| C52 | Call Shield (consent gate) | fresh launch, consent NOT_GIVEN | 2.0 | dark | 320dp | landscape | `a11y-call-consent-2.0-dark-320dp-landscape.png` | auto | not run |
| C53 | Call Shield (CRITICAL) | staged demo, step 4 / 4 | 2.0 | dark | 320dp | portrait | `a11y-call-critical-2.0-dark-320dp-portrait.png` | operator | not run |
| C54 | Call Shield (CRITICAL) | staged demo, step 4 / 4 | 1.0 | light | 360dp | landscape | `a11y-call-critical-1.0-light-360dp-landscape.png` | operator | not run |
| C55 | Call Shield (CRITICAL) | staged demo, step 4 / 4 | 2.0 | dark | 320dp | landscape | `a11y-call-critical-2.0-dark-320dp-landscape.png` | operator | not run |
| C56 | QR Guard (setup) | nothing registered yet | 2.0 | dark | 320dp | portrait | `a11y-qr-setup-2.0-dark-320dp-portrait.png` | auto | not run |
| C57 | QR Guard (setup) | nothing registered yet | 1.0 | light | 360dp | landscape | `a11y-qr-setup-1.0-light-360dp-landscape.png` | auto | not run |
| C58 | QR Guard (setup) | nothing registered yet | 2.0 | dark | 320dp | landscape | `a11y-qr-setup-2.0-dark-320dp-landscape.png` | auto | not run |
| C59 | QR Guard (mismatch) | after 'Demo: sticker tamper' | 2.0 | dark | 320dp | portrait | `a11y-qr-mismatch-2.0-dark-320dp-portrait.png` | operator | not run |
| C60 | QR Guard (mismatch) | after 'Demo: sticker tamper' | 1.0 | light | 360dp | landscape | `a11y-qr-mismatch-1.0-light-360dp-landscape.png` | operator | not run |
| C61 | QR Guard (mismatch) | after 'Demo: sticker tamper' | 2.0 | dark | 320dp | landscape | `a11y-qr-mismatch-2.0-dark-320dp-landscape.png` | operator | not run |
| C62 | Settings | top of screen, Hinglish | 2.0 | dark | 320dp | portrait | `a11y-settings-2.0-dark-320dp-portrait.png` | auto | not run |
| C63 | Settings | top of screen, Hinglish | 1.0 | light | 360dp | landscape | `a11y-settings-1.0-light-360dp-landscape.png` | auto | not run |
| C64 | Settings | top of screen, Hinglish | 2.0 | dark | 320dp | landscape | `a11y-settings-2.0-dark-320dp-landscape.png` | auto | not run |

## 8. Cells this harness cannot automate, and why

| cell(s) | blocker | what the operator does |
|---|---|---|
| call-critical (C21, C22, C23, C24, C25 gate, C53, C54, C55 phase 2) | `A11Y_AUDIT.md` §4.5's CRITICAL state is reached only through the in-app staged demo: Call Shield -> "Staged demo" -> "Agli line" x4 until the meter reads `CRITICAL` / "Zyada khatra". There is no intent extra or deep link for it, and guessing pixel coordinates for a four-tap flow at 1.0x, 2.0x and in landscape is not something this lane can verify by inspection. | the script launches Call Shield, prints the tap sequence and the resolved screen size, waits for the operator, then captures. Recorded as `captured (operator)`. |
| qr-mismatch (C31, C32, C33, C34, C35 gate, C59, C60, C61 phase 2) | same reason: the valid mismatch comes from `Simulate scan (demo)` -> "Demo: sticker tamper", reached after scrolling the QR Guard screen. | as above. |

Everything else - 6 of 8 screens x 5 configs = 30 of the 40 gate cells - is fully unattended.

Not automatable at all, and not attempted: TalkBack speech (needs a human listener; `README.md` §2
and `A11Y_AUDIT.md` §6), haptics, contrast measurement, and anything on the owner's phone.
