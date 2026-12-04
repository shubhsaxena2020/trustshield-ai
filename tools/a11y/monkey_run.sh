#!/usr/bin/env bash
# tools/a11y/monkey_run.sh - the 2000-event monkey acceptance run for the Android app.
#
# This is the crash/ANR gate, not an accessibility verdict. It answers one question only: does 2000
# pseudo-random events on the shared emulator make `ai.trustshield.android` crash, stop responding,
# or die with an uncaught exception? A clean exit from this script is not a PASS for any row of
# docs/android/A11Y_AUDIT.md; those rows move only under docs/android/evidence/a11y/README.md
# section 4.
#
# Run it AFTER the screenshot matrix (tools/a11y/capture_matrix.sh), never before: the monkey taps
# whatever it lands on, including the Settings screen, so it can change the app's persisted theme,
# language, sensitivity and reduced-motion values. If the matrix is re-run afterwards, clear app data
# first (this script prints the exact command when it finishes).
#
#   bash tools/a11y/monkey_run.sh                     # 2000 events, seed 20261027, 200 ms throttle
#   bash tools/a11y/monkey_run.sh --dry-run           # print the plan, touch nothing
#   bash tools/a11y/monkey_run.sh --events 500        # a shorter smoke run (not the acceptance run)
#
# Runtime: events x throttle, so the default is about 400 s plus launch. Do not background it and walk
# away holding the emulator lock - the lock rule in README.md section 1 gives you 45 minutes.
#
# Safety rules enforced by construction:
#   * the ONE place `adb` is invoked is adb_(), which always passes `-s emulator-5554`; the owner's
#     phone (63b0de52) is never addressed and an exported ANDROID_SERIAL/ADB_SERIAL pointing anywhere
#     else is refused, not silently unset;
#   * it refuses to run without the shared emulator, without the lock file (--no-require-lock
#     overrides that one check), or when the app is not installed;
#   * font_scale, night mode, wm size, rotation and the animator scales are read before the first
#     change and put back by an EXIT/INT/TERM/HUP trap;
#   * no code path writes "pass" anywhere - the words are "clean" and "failed".
#
# Exit codes: 0 the run finished and no crash/ANR was found, 1 failure (crash, ANR, unfinished or
# short run), 2 adb missing, 3 emulator-5554 absent, 4 emulator not booted, 5 lock file missing,
# 6 setup/usage error, 130 interrupted.

set -u -o pipefail

# ---------------------------------------------------------------------------------------------
# Fixed identity of the target. There is exactly one emulator and it is shared.
# ---------------------------------------------------------------------------------------------
readonly SERIAL="emulator-5554"
readonly PHONE_SERIAL="63b0de52"      # never a valid target for any command in this file
readonly PKG="ai.trustshield.android"
readonly ACTIVITY="ai.trustshield.android/.MainActivity"
readonly EXPECTED_AVD="trustshield-api36"

# ---------------------------------------------------------------------------------------------
# Options
# ---------------------------------------------------------------------------------------------
EVENTS=2000
SEED=20261027
THROTTLE=200
OUT_DIR=""
LOG=""
CRASH_LOG=""
LOCK_PATH=""
REQUIRE_LOCK=1
DRY_RUN=0
QUIET=0

readonly STAMP="$(date +%Y%m%d-%H%M%S)"

SCRIPT_DIR="$(cd -- "$(dirname -- "${BASH_SOURCE[0]}")" >/dev/null 2>&1 && pwd)"
REPO_ROOT="$(cd -- "$SCRIPT_DIR/../.." >/dev/null 2>&1 && pwd)"

winpath_to_posix() {
    printf '%s' "$1" | sed -e 's|\\|/|g' -e 's|^\([A-Za-z]\):|/\L\1|'
}

default_lock_path() {
    if [ -n "${LOCALAPPDATA:-}" ]; then
        printf '%s/Temp/android/phase4-emulator.lock' "$(winpath_to_posix "$LOCALAPPDATA")"
    elif [ -n "${USERPROFILE:-}" ]; then
        printf '%s/AppData/Local/Temp/android/phase4-emulator.lock' "$(winpath_to_posix "$USERPROFILE")"
    else
        printf '/c/Users/%s/AppData/Local/Temp/android/phase4-emulator.lock' "$(id -un 2>/dev/null || echo unknown)"
    fi
}

say()  { printf '%s\n' "$*"; [ -n "$LOG" ] && printf '%s\n' "$*" >>"$LOG" 2>/dev/null; return 0; }
warn() { printf 'WARN: %s\n' "$*" >&2; [ -n "$LOG" ] && printf 'WARN: %s\n' "$*" >>"$LOG" 2>/dev/null; return 0; }

usage() {
    cat <<'USAGE'
The 2000-event monkey acceptance run on emulator-5554.

  --events N       number of events (default 2000 - the acceptance run)
  --seed N         monkey seed, recorded so a failure can be replayed (default 20261027)
  --throttle MS    delay between events in ms (default 200; the run is events x throttle)
  --out DIR        where the log goes (default docs/android/evidence/a11y)
  --lock-path P    lock file to check (default %LOCALAPPDATA%/Temp/android/
                   phase4-emulator.lock)
  --no-require-lock  skip the lock check (not recommended)
  --dry-run        print exactly what would run; no adb call, no file written
  --quiet          less chatter
  -h, --help       this text

Exit codes: 0 finished and clean, 1 crash / ANR / unfinished run, 2 adb missing,
3 emulator-5554 absent, 4 not booted, 5 lock file missing, 6 setup error, 130 interrupted.
USAGE
}

# ---------------------------------------------------------------------------------------------
# The one and only adb entry point. Every command is pinned to the emulator.
# ---------------------------------------------------------------------------------------------
adb_() {
    adb -s "$SERIAL" "$@"
}

assert_pinned_serial() {
    if [ "$SERIAL" != "emulator-5554" ]; then
        printf 'ERROR: SERIAL is %s; this harness only drives emulator-5554.\n' "$SERIAL" >&2
        exit 3
    fi
    if [ "$SERIAL" = "$PHONE_SERIAL" ]; then
        printf 'ERROR: SERIAL equals the owner phone (%s). Refusing.\n' "$PHONE_SERIAL" >&2
        exit 3
    fi
    return 0
}
assert_pinned_serial

while [ $# -gt 0 ]; do
    case "$1" in
        --events)          EVENTS="${2:-}"; [ -n "$EVENTS" ] || { echo "ERROR: --events needs a value" >&2; exit 6; }; shift 2 ;;
        --events=*)        EVENTS="${1#*=}"; shift ;;
        --seed)            SEED="${2:-}"; [ -n "$SEED" ] || { echo "ERROR: --seed needs a value" >&2; exit 6; }; shift 2 ;;
        --seed=*)          SEED="${1#*=}"; shift ;;
        --throttle)        THROTTLE="${2:-}"; [ -n "$THROTTLE" ] || { echo "ERROR: --throttle needs a value" >&2; exit 6; }; shift 2 ;;
        --throttle=*)      THROTTLE="${1#*=}"; shift ;;
        --out)             OUT_DIR="${2:-}"; [ -n "$OUT_DIR" ] || { echo "ERROR: --out needs a value" >&2; exit 6; }; shift 2 ;;
        --out=*)           OUT_DIR="${1#*=}"; shift ;;
        --lock-path)       LOCK_PATH="${2:-}"; [ -n "$LOCK_PATH" ] || { echo "ERROR: --lock-path needs a value" >&2; exit 6; }; shift 2 ;;
        --lock-path=*)     LOCK_PATH="${1#*=}"; shift ;;
        --no-require-lock) REQUIRE_LOCK=0; shift ;;
        --dry-run)         DRY_RUN=1; shift ;;
        --quiet)           QUIET=1; shift ;;
        -h|--help)         usage; exit 0 ;;
        *)                 printf 'ERROR: unknown option: %s (try --help)\n' "$1" >&2; exit 6 ;;
    esac
done

case "$EVENTS" in
    ''|*[!0-9]*) printf 'ERROR: --events must be a whole number\n' >&2; exit 6 ;;
esac
case "$SEED" in
    ''|*[!0-9-]*) printf 'ERROR: --seed must be a whole number\n' >&2; exit 6 ;;
esac
case "$THROTTLE" in
    ''|*[!0-9]*) printf 'ERROR: --throttle must be a whole number of milliseconds\n' >&2; exit 6 ;;
esac

if [ -z "$OUT_DIR" ]; then
    OUT_DIR="$REPO_ROOT/docs/android/evidence/a11y"
fi
LOG="$OUT_DIR/monkey-run-$STAMP.log"
CRASH_LOG="$OUT_DIR/monkey-crashbuffer-$STAMP.txt"
if [ -z "$LOCK_PATH" ]; then
    LOCK_PATH="$(default_lock_path)"
fi

# The exact monkey command, in one place so the dry run and the real run cannot drift apart.
# `--pct-syskeys 0` keeps BACK/HOME out of the stream so the run stays inside the app; ANR and crash
# detection are left ON (no --ignore-crashes, no --ignore-timeouts) because those are the gate.
monkey_argv() {
    printf '%s\n' \
        "-p $PKG" \
        "--throttle $THROTTLE" \
        "--seed $SEED" \
        "--pct-syskeys 0" \
        "--pct-appswitch 0" \
        "--kill-process-after-error" \
        "--monitor-native-crashes" \
        "-v -v $EVENTS"
}

# ---------------------------------------------------------------------------------------------
# The verdict. Four independent questions; any "no" is a failure and a nonzero exit.
#   1. did the run finish?          "// Monkey finished"
#   2. were all events injected?    "Events injected: <EVENTS>"
#   3. did the monkey report harm?  "// CRASH:" / "// NOT RESPONDING:" / "Monkey aborted"
#   4. did the app throw?           "FATAL EXCEPTION" in the log, or the package in the crash buffer
# In functions so that --recheck re-reads a saved log through exactly the same thresholds, and so a
# crash is described the same way whether it was just observed or read back a day later.
# ---------------------------------------------------------------------------------------------
EV_FINISHED=no
EV_INJECTED=0
EV_CRASH=no
EV_ANR=no
EV_ABORT=no
EV_FATAL=no
EV_BUFFER=no
EV_REASONS=""

evaluate_log() { # logfile crashfile -> 0 clean, 1 failure; results in the EV_* globals
    local lf="$1" cf="$2" n=""
    EV_REASONS=""
    EV_FINISHED=no
    EV_INJECTED=0
    EV_CRASH=no
    EV_ANR=no
    EV_ABORT=no
    EV_FATAL=no
    EV_BUFFER=no
    if [ ! -f "$lf" ]; then
        EV_REASONS="no-log"
        return 1
    fi
    grep -q '// Monkey finished' "$lf" 2>/dev/null && EV_FINISHED=yes
    n="$(sed -n 's/^Events injected:[[:space:]]*\([0-9][0-9]*\).*/\1/p' "$lf" 2>/dev/null | tail -n 1)"
    [ -n "$n" ] && EV_INJECTED="$n"
    grep -q '// CRASH:' "$lf" 2>/dev/null && EV_CRASH=yes
    grep -q '// NOT RESPONDING:' "$lf" 2>/dev/null && EV_ANR=yes
    grep -q 'Monkey aborted' "$lf" 2>/dev/null && EV_ABORT=yes
    grep -q 'System appears to have crashed' "$lf" 2>/dev/null && EV_ABORT=yes
    grep -q 'FATAL EXCEPTION' "$lf" 2>/dev/null && EV_FATAL=yes
    if [ -n "$cf" ] && [ -s "$cf" ] && grep -q "$PKG" "$cf" 2>/dev/null; then
        EV_BUFFER=yes
    fi

    [ "$EV_FINISHED" = "yes" ] || EV_REASONS="$EV_REASONS unfinished-run"
    [ "$EV_INJECTED" -ge "$EVENTS" ] || EV_REASONS="$EV_REASONS short-run:${EV_INJECTED}/${EVENTS}"
    [ "$EV_CRASH" = "no" ] || EV_REASONS="$EV_REASONS crash"
    [ "$EV_ANR" = "no" ] || EV_REASONS="$EV_REASONS anr"
    [ "$EV_ABORT" = "no" ] || EV_REASONS="$EV_REASONS monkey-aborted"
    [ "$EV_FATAL" = "no" ] || EV_REASONS="$EV_REASONS fatal-exception"
    [ "$EV_BUFFER" = "no" ] || EV_REASONS="$EV_REASONS crash-buffer"
    [ -z "$EV_REASONS" ]
}

print_verdict() { # logfile crashfile -> 0 clean, 1 failed
    local lf="$1" cf="$2"
    say ""
    say "--- summary ---"
    say "finished          : $EV_FINISHED"
    say "events injected   : $EV_INJECTED of $EVENTS"
    say "monkey crash line : $EV_CRASH"
    say "monkey ANR line   : $EV_ANR"
    say "monkey aborted    : $EV_ABORT"
    say "FATAL EXCEPTION   : $EV_FATAL"
    say "crash buffer hit  : $EV_BUFFER"
    if [ -n "$EV_REASONS" ]; then
        say "result            : FAILED -$EV_REASONS"
        if [ "$EV_CRASH" = "yes" ] || [ "$EV_BUFFER" = "yes" ]; then
            say ""
            say "the monkey's own crash block, for the defect report:"
            sed -n '/\/\/ CRASH:/,/^$/p' "$lf" 2>/dev/null | head -n 40 | sed 's/^/  /'
        fi
        if [ -n "$cf" ] && [ -f "$cf" ] && [ -s "$cf" ]; then
            say ""
            say "the tail of the crash buffer:"
            tail -n 20 "$cf" 2>/dev/null | sed 's/^/  /'
        fi
        say ""
        say "This is a failure of the crash gate. Attach the log and the crash buffer to the defect,"
        say "name the seed ($SEED) so the run can be replayed, and do not mark any audit row PASS."
        say "log: $lf"
        say "crash buffer: ${cf:-not captured}"
        return 1
    fi
    say "result            : clean - $EV_INJECTED events injected, no crash, no ANR, no fatal exception"
    say ""
    say "Clean is not an accessibility verdict. It says the app survived $EVENTS pseudo-random events;"
    say "every row of docs/android/A11Y_AUDIT.md is still 'not run' until a screenshot or a spoken"
    say "transcript exists (docs/android/evidence/a11y/README.md section 4)."
    say ""
    say "The monkey taps whatever it lands on, including Settings, so the app's persisted theme,"
    say "language and sensitivity may have changed. Before any further capture run:"
    say "  adb -s $SERIAL shell pm clear $PKG"
    say "log: $lf"
    return 0
}

if [ "$DRY_RUN" -eq 1 ]; then
    printf 'DRY RUN - no adb command is executed and no file is written.\n\n'
    printf 'target serial : %s (pinned; the owner phone %s is never addressed)\n' "$SERIAL" "$PHONE_SERIAL"
    printf 'package       : %s\n' "$PKG"
    printf 'events        : %s\n' "$EVENTS"
    printf 'seed          : %s  (replay with the same --seed)\n' "$SEED"
    printf 'throttle      : %sms  -> about %ss of event injection\n' "$THROTTLE" "$(( (EVENTS * THROTTLE) / 1000 ))"
    printf 'lock file     : %s\n' "$LOCK_PATH"
    printf 'log           : %s\n' "$LOG"
    printf 'crash buffer  : %s\n\n' "$CRASH_LOG"
    printf 'it would run, in order:\n'
    printf '  adb -s %s shell settings get system font_scale, cmd uimode night, wm size,\n' "$SERIAL"
    printf '                          settings get system accelerometer_rotation / user_rotation,\n'
    printf '                          settings get global animator_duration_scale\n'
    printf '  adb -s %s shell settings put system font_scale 1.0\n' "$SERIAL"
    printf '  adb -s %s shell cmd uimode night no\n' "$SERIAL"
    printf '  adb -s %s shell wm size reset\n' "$SERIAL"
    printf '  adb -s %s shell settings put system accelerometer_rotation 0\n' "$SERIAL"
    printf '  adb -s %s shell settings put system user_rotation 0\n' "$SERIAL"
    printf '  adb -s %s shell settings put global animator_duration_scale 1\n' "$SERIAL"
    printf '  adb -s %s logcat -c\n' "$SERIAL"
    printf '  adb -s %s shell am force-stop %s\n' "$SERIAL" "$PKG"
    printf '  adb -s %s shell monkey %s\n' "$SERIAL" "$(monkey_argv | tr '\n' ' ')"
    printf '  adb -s %s logcat -d -b crash\n' "$SERIAL"
    printf '\nthen it would grep the log for "// Monkey finished", "Events injected: %s",\n' "$EVENTS"
    printf '"// CRASH:", "// NOT RESPONDING:", "Monkey aborted" and "FATAL EXCEPTION".\n'
    printf 'The exit trap would restore font_scale, night mode, wm size, rotation and animator scale.\n'
    exit 0
fi

# ---------------------------------------------------------------------------------------------
# Preflight: refuse rather than guess.
# ---------------------------------------------------------------------------------------------
if ! command -v adb >/dev/null 2>&1; then
    printf 'ERROR: adb is not on PATH. Nothing was attempted.\n' >&2
    exit 2
fi

for exported in ANDROID_SERIAL ADB_SERIAL; do
    exported_value="$(printenv "$exported" 2>/dev/null || true)"
    if [ -n "$exported_value" ] && [ "$exported_value" != "$SERIAL" ]; then
        printf 'ERROR: %s is exported as "%s". This harness only ever drives %s.\n' \
            "$exported" "$exported_value" "$SERIAL" >&2
        printf '       Run "unset %s" first, and never export the owner phone %s.\n' \
            "$exported" "$PHONE_SERIAL" >&2
        exit 3
    fi
done
unset ANDROID_SERIAL ADB_SERIAL 2>/dev/null || true

mkdir -p "$OUT_DIR" 2>/dev/null || {
    printf 'ERROR: cannot create output directory %s\n' "$OUT_DIR" >&2
    exit 6
}

if [ "$REQUIRE_LOCK" -eq 1 ]; then
    if [ ! -f "$LOCK_PATH" ]; then
        printf 'ERROR: the shared emulator lock file is missing:\n' >&2
        printf '         %s\n' "$LOCK_PATH" >&2
        printf '       Take it before touching the emulator - docs/android/evidence/a11y/README.md\n' >&2
        printf '       section 1 and tools/a11y/RUNBOOK.md step 2. Nothing was attempted.\n' >&2
        exit 5
    fi
fi

devices="$(adb devices 2>/dev/null | tr -d '\r' | awk 'NR > 1 && NF >= 2 { print $1, $2 }')"
if ! printf '%s\n' "$devices" | awk '{ print $1 }' | grep -qx "$SERIAL"; then
    printf 'ERROR: %s is not attached to adb. Attached devices:\n' "$SERIAL" >&2
    printf '%s\n' "$devices" | sed 's/^/         /' >&2
    printf '       Start it exactly as README.md section 1 says, then re-run.\n' >&2
    exit 3
fi
if printf '%s\n' "$devices" | awk '{ print $1 }' | grep -qx "$PHONE_SERIAL"; then
    printf 'WARN: the owner phone (%s) is attached. Every command here is pinned to %s and\n' \
        "$PHONE_SERIAL" "$SERIAL" >&2
    printf 'WARN: ANDROID_SERIAL is unset, so the phone cannot be addressed - leave it alone.\n' >&2
fi

booted="$(adb_ shell getprop sys.boot_completed 2>/dev/null | tr -d '\r' || true)"
[ "$booted" = "1" ] || { printf 'ERROR: %s has not finished booting.\n' "$SERIAL" >&2; exit 4; }

avd_name="$(adb_ shell getprop ro.boot.qemu.avd_name 2>/dev/null | tr -d '\r' || true)"
if [ "$avd_name" != "$EXPECTED_AVD" ]; then
    printf 'WARN: ro.boot.qemu.avd_name is "%s", expected "%s". Record this in the session note.\n' \
        "${avd_name:-empty}" "$EXPECTED_AVD" >&2
fi

if [ -z "$(adb_ shell pm path "$PKG" 2>/dev/null | tr -d '\r' || true)" ]; then
    printf 'ERROR: %s is not installed on %s. Install the build under test first\n' "$PKG" "$SERIAL" >&2
    printf '       (adb -s %s install -r <apk>) - see tools/a11y/RUNBOOK.md step 3.\n' "$SERIAL" >&2
    exit 6
fi

: >"$LOG" 2>/dev/null || true
say "monkey_run.sh $STAMP"
say "target        : $SERIAL (pinned)"
say "package       : $PKG"
say "events/seed   : $EVENTS / $SEED   throttle ${THROTTLE}ms"
say "avd           : ${avd_name:-unknown}"
if [ "$REQUIRE_LOCK" -eq 1 ]; then
    say "lock owner    : $(head -n 1 "$LOCK_PATH" 2>/dev/null | tr -d '\r' || true)  $(sed -n 2p "$LOCK_PATH" 2>/dev/null | tr -d '\r' || true)"
else
    warn "lock check disabled (--no-require-lock): another lane may be driving this emulator"
fi

# ---------------------------------------------------------------------------------------------
# Device state: read it, pin a known baseline, put everything back - always.
# ---------------------------------------------------------------------------------------------
ORIG_FONT=""
ORIG_NIGHT=""
ORIG_ACCEL=""
ORIG_ROT=""
ORIG_WM=""
ORIG_ANIM=""
ORIG_TRANS=""
ORIG_WIN=""
STATE_TOUCHED=0
RESTORED=0

read_device_state() {
    ORIG_FONT="$(adb_ shell settings get system font_scale 2>/dev/null | tr -d '\r' || true)"
    ORIG_NIGHT="$(adb_ shell cmd uimode night 2>/dev/null | tr -d '\r' | sed -e 's/^[Nn]ight mode:[[:space:]]*//' || true)"
    ORIG_ACCEL="$(adb_ shell settings get system accelerometer_rotation 2>/dev/null | tr -d '\r' || true)"
    ORIG_ROT="$(adb_ shell settings get system user_rotation 2>/dev/null | tr -d '\r' || true)"
    ORIG_WM="$(adb_ shell wm size 2>/dev/null | tr -d '\r' | sed -n 's/^Override size:[[:space:]]*//p' | tail -n 1 || true)"
    ORIG_ANIM="$(adb_ shell settings get global animator_duration_scale 2>/dev/null | tr -d '\r' || true)"
    ORIG_TRANS="$(adb_ shell settings get global transition_animation_scale 2>/dev/null | tr -d '\r' || true)"
    ORIG_WIN="$(adb_ shell settings get global window_animation_scale 2>/dev/null | tr -d '\r' || true)"
}

restore_device_state() {
    [ "$RESTORED" -eq 1 ] && return 0
    RESTORED=1
    [ "$STATE_TOUCHED" -eq 1 ] || return 0
    command -v adb >/dev/null 2>&1 || return 0
    if ! adb_ get-state >/dev/null 2>&1; then
        say "restore: $SERIAL is gone; nothing to put back (device state died with it)"
        return 0
    fi
    say "restoring device state (docs/android/evidence/a11y/README.md section 3)"
    case "$ORIG_FONT" in
        ""|null|*error*) adb_ shell settings delete system font_scale >/dev/null 2>&1 || true ;;
        *) adb_ shell settings put system font_scale "$ORIG_FONT" >/dev/null 2>&1 || true ;;
    esac
    case "$ORIG_NIGHT" in
        yes|no|auto) adb_ shell cmd uimode night "$ORIG_NIGHT" >/dev/null 2>&1 || true ;;
        *) adb_ shell cmd uimode night no >/dev/null 2>&1 || true ;;
    esac
    adb_ shell wm size reset >/dev/null 2>&1 || true
    case "$ORIG_WM" in
        [0-9]*x[0-9]*)
            adb_ shell wm size "$ORIG_WM" >/dev/null 2>&1 || true
            say "restore: put the pre-existing wm size override back ($ORIG_WM)"
            ;;
        *) : ;;
    esac
    case "$ORIG_ACCEL" in
        ""|null) adb_ shell settings put system accelerometer_rotation 1 >/dev/null 2>&1 || true ;;
        *) adb_ shell settings put system accelerometer_rotation "$ORIG_ACCEL" >/dev/null 2>&1 || true ;;
    esac
    case "$ORIG_ROT" in
        ""|null) : ;;
        *) adb_ shell settings put system user_rotation "$ORIG_ROT" >/dev/null 2>&1 || true ;;
    esac
    case "$ORIG_ANIM" in
        ""|null) adb_ shell settings put global animator_duration_scale 1 >/dev/null 2>&1 || true ;;
        *) adb_ shell settings put global animator_duration_scale "$ORIG_ANIM" >/dev/null 2>&1 || true ;;
    esac
    case "$ORIG_TRANS" in
        ""|null) adb_ shell settings put global transition_animation_scale 1 >/dev/null 2>&1 || true ;;
        *) adb_ shell settings put global transition_animation_scale "$ORIG_TRANS" >/dev/null 2>&1 || true ;;
    esac
    case "$ORIG_WIN" in
        ""|null) adb_ shell settings put global window_animation_scale 1 >/dev/null 2>&1 || true ;;
        *) adb_ shell settings put global window_animation_scale "$ORIG_WIN" >/dev/null 2>&1 || true ;;
    esac
    say "restore readback:"
    say "  font_scale      = $(adb_ shell settings get system font_scale 2>/dev/null | tr -d '\r' || true)"
    say "  night mode      = $(adb_ shell cmd uimode night 2>/dev/null | tr -d '\r' || true)"
    say "  wm size         = $(adb_ shell wm size 2>/dev/null | tr -d '\r' | tr '\n' ' ' || true)"
    say "  wm density      = $(adb_ shell wm density 2>/dev/null | tr -d '\r' | tr '\n' ' ' || true)"
    say "  rotation        = $(adb_ shell settings get system user_rotation 2>/dev/null | tr -d '\r' || true) (accelerometer_rotation $(adb_ shell settings get system accelerometer_rotation 2>/dev/null | tr -d '\r' || true))"
    say "  animator scale  = $(adb_ shell settings get global animator_duration_scale 2>/dev/null | tr -d '\r' || true)"
    return 0
}

on_exit() {
    local code=$?
    restore_device_state
    [ -n "$LOG" ] && say "monkey log        : $LOG"
    [ -n "$CRASH_LOG" ] && [ -s "$CRASH_LOG" ] && say "crash buffer dump : $CRASH_LOG"
    exit "$code"
}
on_signal() {
    say ""
    say "interrupted - stopping the app, restoring device state, then leaving"
    adb_ shell am force-stop "$PKG" >/dev/null 2>&1 || true
    exit 130
}
trap on_exit EXIT
trap on_signal INT TERM HUP

read_device_state
say "before        : font_scale=${ORIG_FONT:-empty} night=${ORIG_NIGHT:-empty} wm=${ORIG_WM:-none} rotation=${ORIG_ROT:-empty} animator=${ORIG_ANIM:-empty}"
say ""

# ---------------------------------------------------------------------------------------------
# Pin a known baseline, so a crash can be described as "at 1.0x, light, default size, portrait".
# ---------------------------------------------------------------------------------------------
STATE_TOUCHED=1
adb_ shell settings put system font_scale 1.0 >/dev/null 2>&1 || warn "could not set font_scale 1.0"
adb_ shell cmd uimode night no >/dev/null 2>&1 || warn "could not set night mode to no"
adb_ shell wm size reset >/dev/null 2>&1 || warn "could not reset wm size"
adb_ shell settings put system accelerometer_rotation 0 >/dev/null 2>&1 || true
adb_ shell settings put system user_rotation 0 >/dev/null 2>&1 || true
adb_ shell settings put global animator_duration_scale 1 >/dev/null 2>&1 || true
adb_ shell settings put global transition_animation_scale 1 >/dev/null 2>&1 || true
adb_ shell settings put global window_animation_scale 1 >/dev/null 2>&1 || true
sleep 1

baseline_font="$(adb_ shell settings get system font_scale 2>/dev/null | tr -d '\r' || true)"
baseline_wm="$(adb_ shell wm size 2>/dev/null | tr -d '\r' | tr '\n' ' ' || true)"
say "baseline      : font_scale=$baseline_font  wm size=$baseline_wm"

# Start from a clean log buffer and a cold app, otherwise an old crash reads as a new one.
adb_ logcat -c >/dev/null 2>&1 || warn "could not clear the logcat buffer"
adb_ shell am force-stop "$PKG" >/dev/null 2>&1 || true
sleep 1

# ---------------------------------------------------------------------------------------------
# The run. Everything the monkey prints is kept, verbatim, in the log.
# ---------------------------------------------------------------------------------------------
say ""
say "running       : adb -s $SERIAL shell monkey $(monkey_argv | tr '\n' ' ')"
say "started       : $(date -u +%Y-%m-%dT%H:%M:%SZ)"
say ""

# shellcheck disable=SC2046
monkey_rc=0
adb_ shell monkey $(monkey_argv) >>"$LOG" 2>&1 || monkey_rc=$?
say "monkey exit   : $monkey_rc - informational only; monkey exits 0 in several failure modes,"
say "                so the log greps below are the gate, not this number"
say "finished      : $(date -u +%Y-%m-%dT%H:%M:%SZ)"

# Always keep the crash buffer: it is the only place an uncaught exception lands with a stack trace.
adb_ logcat -d -b crash >"$CRASH_LOG" 2>/dev/null || true

# The verdict is the shared evaluate_log/print_verdict pair, so a saved log read back with --recheck
# is judged by exactly the same thresholds as the run that produced it.
if evaluate_log "$LOG" "$CRASH_LOG"; then
    print_verdict "$LOG" "$CRASH_LOG"
    exit 0
fi
print_verdict "$LOG" "$CRASH_LOG"
exit 1
