# Issue #143 — cold-start measurement protocol and record

- Status: **PROTOCOL ONLY. NO RUN HAS BEEN PERFORMED.** No timing value in this document was measured; see the results table and `Gaps`.
- Issue: #143 (label `phone`) — the owner asked for release cold-start timing after reporting a `+7.485 s` debug cold start on the physical phone (`docs/android/ORCHESTRATOR-LOG.md:395`, `docs/android/ORCHESTRATOR-LOG.md:402`, `docs/android/STATE.md:337`). That `7.485 s` figure is the **owner's phone observation, not a lane measurement**, and it is debug-only.
- Lane: C (#143 + #147), branch `android/P0-143-147-relaunch-20261027` at `7726419`.
- Executor of everything below: **the lane lead**, who alone owns Gradle and the single API 36 emulator (`docs/android/HEAD_DIRECTIVE_HERMES_SWARM.md:15`, `docs/android/HEAD_DIRECTIVE_PHONE_HOLD.md:20`).
- Out of scope, never to be done by this lane: serial `63b0de52` (Redmi Note 5 Pro, API 28). The head owns that phone (`docs/android/HEAD_DIRECTIVE_PHONE_HOLD.md:26-27`).

## 1. Component and variant confirmation (static)

| Item | Value | Source |
|---|---|---|
| Launch component | `ai.trustshield.android/ai.trustshield.android.MainActivity` | `apps/android/app/src/main/AndroidManifest.xml:14` declares `android:name=".MainActivity"`; the leading dot resolves against the module package, which is `namespace = "ai.trustshield.android"` at `apps/android/app/build.gradle.kts:15` |
| Installed package | `ai.trustshield.android` | `applicationId = "ai.trustshield.android"` at `apps/android/app/build.gradle.kts:19` (identical to the namespace, so the component string above is correct as written) |
| Activity count | exactly one activity, `.MainActivity` | `apps/android/app/src/main/AndroidManifest.xml:13-33` — single `<activity>` element in the manifest |
| Launchability | `android:exported="true"` plus `MAIN`/`LAUNCHER` intent filter | `apps/android/app/src/main/AndroidManifest.xml:15` and `:17-20` |
| Launch mode | `singleTop` — a second `am start` on a live task re-enters the existing instance instead of creating one | `apps/android/app/src/main/AndroidManifest.xml:16` (this is why the warm run must leave the activity, not just the process, in a defined state — see §5) |
| Build types | `release` and `debug` | `apps/android/app/build.gradle.kts:45-50` defines **only** `release` (`signingConfig` `:47`, `isMinifyEnabled = false` `:48`). `debug` has no explicit block, so it is the AGP default debug build type; its artifacts are real and recorded as `app-x86_64-debug.apk` in `docs/android/STATE.md:81` |
| ABI splits | `armeabi-v7a`, `arm64-v8a`, `x86`, `x86_64` plus a universal APK | `apps/android/app/build.gradle.kts:27-34`; `x86_64` is included at `:31`, so the emulator run must install the **x86_64 split**, not `arm64-v8a` and not the universal APK |
| Release signing precondition | release needs `keystore/release.properties` | `apps/android/app/build.gradle.kts:9-12` and `:36-43`; if that file is absent the release variant cannot be produced and the release row stays unmeasured |
| Splash | `Theme.TrustShield` parent `Theme.SplashScreen`; `postSplashScreenTheme = @style/Theme.TrustShield.App`; `installSplashScreen()` called first in `onCreate`; **no** `setKeepOnScreenCondition` anywhere in `apps/android/app/src/main` | `apps/android/app/src/main/res/values/styles.xml:2-6`, `apps/android/app/src/main/java/ai/trustshield/android/MainActivity.kt:63` |
| Fully-drawn reporting | not used — no `reportFullyDrawn` call exists in `apps/android/app/src` | grep over `apps/android/app/src`, 0 matches |

## 2. Preconditions (run in this order, before any timing)

1. **Take the shared emulator lock.** The lane records its owner in the shared `phase4-emulator.lock` owner marker before touching the device; the same lock carries an `owner.txt` naming the holder and device (`docs/android/STATE.md:374`). Do not proceed if the marker names another lane — release/hand-over only by the owner (`docs/android/STATE.md:374`, `docs/android/ORCHESTRATOR-LOG.md:458`).
2. **One emulator, one Gradle build.** `docs/android/HEAD_DIRECTIVE_PHONE_HOLD.md:20`. The named AVD for this program is `trustshield-api36` (API 36, x86_64, `emulator-5554`) — `docs/android/evidence/p4-device-check-connected.md:4-5`, started with `-memory 2048 -no-snapshot -no-boot-anim` (`:5`).
3. **Install the exact artifact and identify it.** The build type under test must be recorded on every row. Build it under the Gradle lock (`--no-daemon`, `-Xmx2g` — `docs/android/HEAD_DIRECTIVE_HERMES_SWARM.md:15`), install it, and capture the identity strings below before timing, so a row can never be attributed to the wrong APK.
4. **Quiet the device.** Wait until `sys.boot_completed=1` and let the emulator idle at least 60 s after boot; no Monkey run, screenshot loop, or second adb-heavy process may run during timing. Record whether the APK was freshly installed (first launch after install includes dexopt/JIT warm-up) — that is a row variable, not a re-run.
5. **Record the environment once per session:** AVD name, API level, ABI, `ro.build.fingerprint`, emulator start flags, host free RAM.

Identity capture (paste into the results file, not invented):

```bash
export ANDROID_SERIAL=emulator-5554
PKG=ai.trustshield.android
CMP=$PKG/$PKG.MainActivity

adb -s "$ANDROID_SERIAL" shell pm path "$PKG"
adb -s "$ANDROID_SERIAL" shell dumpsys package "$PKG" | grep -E "versionName|versionCode|firstInstallTime|lastUpdateTime"
adb -s "$ANDROID_SERIAL" shell getprop ro.build.version.sdk
adb -s "$ANDROID_SERIAL" shell getprop ro.product.cpu.abi
adb -s "$ANDROID_SERIAL" shell getprop ro.build.fingerprint
adb -s "$ANDROID_SERIAL" shell cmd package resolve-activity --brief -c android.intent.category.LAUNCHER "$PKG"
```

The last command must print `ai.trustshield.android/ai.trustshield.android.MainActivity`; if it prints anything else, stop and re-check §1 before timing.

## 3. Cold run — exact command set (three consecutive runs)

Run this block three times. `Run N` below means the N-th execution of the same block with no rebuild, no reinstall and no other adb traffic in between.

```bash
export ANDROID_SERIAL=emulator-5554
PKG=ai.trustshield.android
CMP=$PKG/$PKG.MainActivity
N=1   # 1, 2, 3

# 3a. Establish a true cold state: no process for the package.
adb -s "$ANDROID_SERIAL" shell am force-stop "$PKG"
adb -s "$ANDROID_SERIAL" shell pidof "$PKG"            # MUST print nothing; if it prints a PID, the state is not cold
adb -s "$ANDROID_SERIAL" shell ps -A | grep -c "$PKG"  # MUST print 0

# 3b. Clear both log buffers so the captured Displayed line belongs to this run only.
adb -s "$ANDROID_SERIAL" logcat -b events -c
adb -s "$ANDROID_SERIAL" logcat -c

# 3c. Timed launch. Copy the printed Status/LaunchState/TotalTime/WaitTime verbatim.
adb -s "$ANDROID_SERIAL" shell am start -W -n "$CMP" | tee "p0-143-cold-run${N}-amstart.txt"

# 3d. Displayed, channel 1 — events buffer (per-launch event record).
adb -s "$ANDROID_SERIAL" logcat -b events -d -s am_displayed > "p0-143-cold-run${N}-events.txt"

# 3e. Displayed, channel 2 — the human-readable ActivityTaskManager "Displayed ... +Nms" line.
adb -s "$ANDROID_SERIAL" logcat -d -s ActivityTaskManager > "p0-143-cold-run${N}-atm.txt"
grep -F "Displayed $PKG/" "p0-143-cold-run${N}-atm.txt"
```

Notes that change how the numbers are read:

- `am start -W` must print `LaunchState: COLD`. A `LaunchState: WARM` or `HOT` line means step 3a failed — void that run and repeat the block.
- `TotalTime` and `WaitTime` are printed in **milliseconds**. `WaitTime` covers the whole request including the wait before the launch was scheduled, so `WaitTime >= TotalTime` on a healthy run; if the observed relation differs, record both verbatim and fix this sentence rather than "correcting" the output.
- **`Displayed` has two captures on purpose.** Paste both. If the `am_displayed` events payload on API 36 carries an absolute uptime stamp rather than a duration, the `ActivityTaskManager` `Displayed ...: +Nms` figure is the recorded duration and the absolute stamp is kept as the raw anchor — do not convert one into the other by estimate.
- `am start -W` reports time to the activity's **first frame**, not fully-drawn; the app never calls `reportFullyDrawn` (§1), so no fully-drawn number can be produced for this build.
- Cross-check option, same cold semantics in one command, use only to confirm step 3a is unnecessary or that results are stable: `adb -s "$ANDROID_SERIAL" shell am start -W -S -n "$CMP"` (`-S` force-stops first). Record it as a separate row if used.

## 4. What the cold-start measurement includes and excludes

**Excludes**

- **No app process exists** at `t0`: `am force-stop` plus an empty `pidof`/`ps` (§3a) is the precondition for a row to count as cold. A run where the package still had a PID is warm/hot, not cold, and must be relabelled or discarded.
- No cached activity instance or cached task state for `MainActivity` (contrast: `singleTop` at `AndroidManifest.xml:16` means a live instance is re-entered, never re-created — that is the warm/`HOT` case, not measured by the cold row).
- No prior logcat/events line from an earlier run is attributed to the row (buffers cleared in §3b).
- It excludes anything after first frame: Compose settling, any recomposition, QR Guard camera bind, ML Kit model load, speech engine init. None of these are in `TotalTime`.
- It excludes fully-drawn time — the metric does not exist in this build (§1).
- It excludes device boot, install time, and dexopt of the freshly installed APK (recorded as a row variable, not added to the number).

**Includes**

- Process fork/start, `Application`/`MainActivity.onCreate`, `installSplashScreen()` (`MainActivity.kt:63`), preference store open, first composition, and the first frame.
- **The splash window is counted, not subtracted.** The launch theme is `Theme.SplashScreen` with `postSplashScreenTheme = Theme.TrustShield.App` (`res/values/styles.xml:2-6`) and `installSplashScreen()` has no `setKeepOnScreenCondition` (§1), so on API 36 the platform splash is the starting window and ends at first draw. Its cost is therefore inside `TotalTime`/`Displayed` and cannot be separated out by these commands; separating splash-to-first-frame from content-first-frame requires a Perfetto/`--start-profiler` trace and is listed as owed in `Gaps`.
- Whatever the app does before its first frame on the Home route, including preference load and the initial route decision (`MainActivity.kt:62-95`).

**Comparison budget.** `cold start <= 2.5 s` on a named mid-range device, explicitly a provisional acceptance budget and not a measured fact (`docs/android/QUALITY_GATES.md:7`; restated in `docs/android/TEST_SUITE.md:11`). A row above budget is recorded as-is and explained; it is never rounded or omitted.

## 5. Warm run — one run for contrast

Warm here means: process alive, activity no longer resumed. After cold run 3, with the app still running:

```bash
export ANDROID_SERIAL=emulator-5554
PKG=ai.trustshield.android
CMP=$PKG/$PKG.MainActivity

# 5a. Leave the activity so it is not in the RESUMED state, but keep the process.
adb -s "$ANDROID_SERIAL" shell input keyevent KEYCODE_BACK
adb -s "$ANDROID_SERIAL" shell pidof "$PKG"     # MUST print a PID; empty means the process died and this is a cold start again

# 5b. Capture, same channels as §3.
adb -s "$ANDROID_SERIAL" logcat -b events -c
adb -s "$ANDROID_SERIAL" logcat -c
adb -s "$ANDROID_SERIAL" shell am start -W -n "$CMP" | tee p0-143-warm-run4-amstart.txt
adb -s "$ANDROID_SERIAL" logcat -b events -d -s am_displayed > p0-143-warm-run4-events.txt
adb -s "$ANDROID_SERIAL" logcat -d -s ActivityTaskManager > p0-143-warm-run4-atm.txt
grep -F "Displayed $PKG/" p0-143-warm-run4-atm.txt
```

The warm row is recorded in the same table with `Cold/Warm = WARM`, and tagged with the launch state `am start -W` printed (`WARM` vs `HOT`), because `singleTop` (`AndroidManifest.xml:16`) makes `HOT` the outcome when the activity was never left. If `KEYCODE_BACK` finished the activity rather than backgrounding it and `pidof` is empty, record that as a failed warm attempt and note it; do not relabel a cold run as warm.

Release the emulator lock, shut the AVD down, and record both facts in the results file (precedent: `docs/android/evidence/p4-device-check-connected.md:9`).

## 6. Results table

Every value cell is left as the literal marker below. Nothing here has been run. `Not measured yet - owner: lane lead` means exactly that — replace it only with a value copied from a captured file, never with an estimate.

| Run | Cold/Warm | TotalTime | WaitTime | Displayed | Device/AVD | Build type | Date |
|---|---|---|---|---|---|---|---|
| 1 | Not measured yet - owner: lane lead | Not measured yet - owner: lane lead | Not measured yet - owner: lane lead | Not measured yet - owner: lane lead | Not measured yet - owner: lane lead | Not measured yet - owner: lane lead | Not measured yet - owner: lane lead |
| 2 | Not measured yet - owner: lane lead | Not measured yet - owner: lane lead | Not measured yet - owner: lane lead | Not measured yet - owner: lane lead | Not measured yet - owner: lane lead | Not measured yet - owner: lane lead | Not measured yet - owner: lane lead |
| 3 | Not measured yet - owner: lane lead | Not measured yet - owner: lane lead | Not measured yet - owner: lane lead | Not measured yet - owner: lane lead | Not measured yet - owner: lane lead | Not measured yet - owner: lane lead | Not measured yet - owner: lane lead |
| 4 | Not measured yet - owner: lane lead | Not measured yet - owner: lane lead | Not measured yet - owner: lane lead | Not measured yet - owner: lane lead | Not measured yet - owner: lane lead | Not measured yet - owner: lane lead | Not measured yet - owner: lane lead |

Row legend fixed by this protocol (conditions are prescribed; the numbers are not):

- Row 1-3 — `COLD`, `am force-stop` then `am start -W`, three consecutive runs, one build type.
- Row 4 — `WARM`/`HOT` contrast run per §5, same build type as rows 1-3.
- `Device/AVD` cell must name the AVD, API level and ABI, e.g. the recorded `trustshield-api36` / API 36 / x86_64 pair (`docs/android/evidence/p4-device-check-connected.md:4`), plus `emulator-5554`.
- `Build type` cell must say `debug` or `release` and must match `pm path`/`dumpsys package` output in §2.
- Repeat the whole table once per build type. **The release table is the deliverable #143 actually asked for** (`docs/android/ORCHESTRATOR-LOG.md:402`); the debug table exists only as a like-for-like contrast with the owner's `7.485 s` debug observation.
- `Displayed` cell records the duration form, with the capture channel named (`events` or `ActivityTaskManager`).

## 7. Acceptance checks

**pass-static** — verified against source in this worktree, no execution:

- Launch component `ai.trustshield.android/ai.trustshield.android.MainActivity` resolves: `AndroidManifest.xml:14` (`.MainActivity`), `build.gradle.kts:15` (namespace), `build.gradle.kts:19` (applicationId, identical string), `AndroidManifest.xml:17-20` (MAIN/LAUNCHER).
- The component is launchable by adb without extra permissions: `android:exported="true"` at `AndroidManifest.xml:15`.
- Exactly one activity exists, so a timing row cannot silently land on a different screen: `AndroidManifest.xml:13-33`.
- Variant names are `debug` and `release`; only `release` is declared explicitly and it has `isMinifyEnabled = false` (`build.gradle.kts:45-50`), so R8/minification is not a confounder between variants.
- The emulator artifact must be the `x86_64` split (`build.gradle.kts:27-34`, `:31`).
- Splash cannot be artificially extended by the app: `styles.xml:2-6` plus `MainActivity.kt:63` and zero `setKeepOnScreenCondition` matches in `apps/android/app/src/main`.
- No fully-drawn metric exists to report: zero `reportFullyDrawn` matches in `apps/android/app/src`.
- A comparison budget exists and is labelled provisional: `docs/android/QUALITY_GATES.md:7`, `docs/android/TEST_SUITE.md:11`.

**fail-found** — real gaps found in the existing record while writing this protocol:

- **No release cold-start number exists anywhere under `docs/android/`.** The only cold-start figure in the tree is the owner's debug `+7.485 s` phone observation (`docs/android/ORCHESTRATOR-LOG.md:395`, `:402`, `docs/android/STATE.md:337`). Issue #143's release request is therefore still open on evidence, not just on execution.
- **The existing phone procedure is insufficient for #143.** `docs/android/phone-kit/PHONE_TEST_PLAN.md:17` records `am start -W` `TotalTime` only — no `WaitTime`, no `Displayed`, no events-buffer capture, no warm contrast, and it uses the `/.MainActivity` shorthand rather than the full component. The emulator record in this file supersedes it for #143; the phone procedure itself remains the head's to amend.
- **The `debug` build type has no explicit configuration block** (`build.gradle.kts:45-50` declares only `release`), so "debug" is an AGP default rather than a reviewed choice. Harmless for timing, but it means any future change to debug defaults is invisible in this file.
- **The release variant cannot be built from source alone**: it requires `keystore/release.properties` (`build.gradle.kts:9-12`, `:36-43`), whose presence in this worktree is unverified here. If absent, the release table cannot be produced at all.

## 8. Gaps

Measurements and determinations still owed to the lane lead. None of these has a number in this document, and none may be filled in from memory:

1. Three cold `TotalTime` / `WaitTime` / `Displayed` values on `trustshield-api36` (API 36, x86_64) for the **debug** x86_64 split — the number itself.
2. The same three cold values for the **release** x86_64 split — the number #143 requests. Blocked until a release APK exists for this commit and `keystore/release.properties` is confirmed present.
3. One warm/`HOT` contrast row per build type (§5).
4. Whether the first run after install is materially slower than runs 2 and 3 (dexopt/JIT effect) — needs the three runs to be read side by side, which cannot be done before they exist.
5. Splash-attributable share of the cold start: `TotalTime` minus a trace-measured post-splash first frame. Requires `--start-profiler`/Perfetto or a frame-timestamped screen recording; not derivable from the commands in §3.
6. Peak PSS and APK byte size on the same device/build, which `docs/android/QUALITY_GATES.md:7` budgets alongside cold start — measured by a different procedure (`dumpsys meminfo`, `pm path`) and out of scope for this file.
7. Physical-phone (API 28, Redmi Note 5 Pro, serial `63b0de52`) confirmation of the owner's `7.485 s` and of the emulator-vs-phone delta — head-owned, never run by this lane (`docs/android/HEAD_DIRECTIVE_PHONE_HOLD.md:26-27`).
8. Whether the `am_displayed` events payload is a duration or an absolute uptime stamp on API 36 — resolvable only from the first captured line; §3 says how to record either without converting.
9. Any deviation from the `<= 2.5 s` provisional budget must be recorded with an explanation, or the release exception is unexplained (`docs/android/QUALITY_GATES.md:7`).
10. AVD cold-boot variables actually in force for the run (snapshot state, `-no-boot-anim`, free host RAM) — the precedent flags are `-memory 2048 -no-snapshot -no-boot-anim` (`docs/android/evidence/p4-device-check-connected.md:5`), but the flags used for this run must be captured, not assumed.

Expected companion captures, to be written by the lane lead next to this file when the run happens (none exist yet): `p0-143-cold-run{1,2,3}-amstart.txt`, `p0-143-cold-run{1,2,3}-events.txt`, `p0-143-cold-run{1,2,3}-atm.txt`, and the `warm-run4` equivalents.
