#!/usr/bin/env bash
# tools/a11y/capture_matrix.sh - screenshot harness for the #97 accessibility matrix.
#
# Writes one PNG per matrix cell into docs/android/evidence/a11y/ using the filename convention of
# docs/android/evidence/a11y/README.md section 2, and records what it actually produced. It never
# decides that a cell passed: bytes on disk are not a judgement, and README.md section 4 plus
# docs/android/A11Y_AUDIT.md section 4.6 are what turn an image into evidence.
#
# Matrix definition and cell ids live in docs/android/evidence/a11y/MATRIX.md and in cell_table()
# below; the two are generated from the same list and must stay identical.
#
#   bash tools/a11y/capture_matrix.sh --dry-run          # print the plan, touch nothing
#   bash tools/a11y/capture_matrix.sh --selftest         # check the table itself, no device
#   bash tools/a11y/capture_matrix.sh --phase gate       # C01-C40, the 40 required cells
#   bash tools/a11y/capture_matrix.sh --only C03,C04     # a subset, for a retry
#   bash tools/a11y/capture_matrix.sh --phase all --yes  # 64 cells, operator cells recorded as
#                                                        # skipped-manual instead of blocking
#
# Safety rules enforced by construction, not by discipline:
#   * the ONE place `adb` is invoked is adb_(), which always passes `-s emulator-5554`;
#     the owner's phone (63b0de52) is never addressed, and ANDROID_SERIAL is unset at start so a
#     stale export cannot retarget anything;
#   * it refuses to run when emulator-5554 is absent, not booted, or when the shared emulator lock
#     file is missing (--no-require-lock overrides the lock check only);
#   * font_scale, night mode, wm size and rotation are read before the first change and put back by
#     an EXIT/INT/TERM/HUP trap, including on failure and on Ctrl-C;
#   * no code path writes "pass" anywhere, and MATRIX.md is only touched with --update-matrix, which
#     writes the word "captured" and the filename and nothing else.

set -u -o pipefail

# ---------------------------------------------------------------------------------------------
# Fixed identity of the target. There is exactly one emulator and it is shared.
# ---------------------------------------------------------------------------------------------
readonly SERIAL="emulator-5554"
readonly PHONE_SERIAL="63b0de52"      # never a valid target for any command in this file
readonly PKG="ai.trustshield.android"
readonly ACTIVITY="ai.trustshield.android/.MainActivity"
readonly ROUTE_EXTRA="ai.trustshield.android.extra.ROUTE"
readonly EXPECTED_AVD="trustshield-api36"

# ---------------------------------------------------------------------------------------------
# Options
# ---------------------------------------------------------------------------------------------
PHASE="gate"
ONLY=""
ONLY_SCREENS=""
OUT_DIR=""
LOG=""
MANIFEST=""
SETTLE=4
ASSUME_YES=0
DRY_RUN=0
REQUIRE_LOCK=1
LOCK_PATH=""
UPDATE_MATRIX=0
TAP_FRAC=""
WITH_APK_SHA=1
QUIET=0
SELFTEST=0

readonly STAMP="$(date +%Y%m%d-%H%M%S)"

# ---------------------------------------------------------------------------------------------
# Paths
# ---------------------------------------------------------------------------------------------
SCRIPT_DIR="$(cd -- "$(dirname -- "${BASH_SOURCE[0]}")" >/dev/null 2>&1 && pwd)"
REPO_ROOT="$(cd -- "$SCRIPT_DIR/../.." >/dev/null 2>&1 && pwd)"

winpath_to_posix() {
    # C:\Users\x\AppData\Local  ->  /c/Users/x/AppData/Local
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

# ---------------------------------------------------------------------------------------------
# Output helpers. Everything also lands in the run log so a failed cell can be read afterwards.
# ---------------------------------------------------------------------------------------------
say()  { printf '%s\n' "$*"; [ -n "$LOG" ] && printf '%s\n' "$*" >>"$LOG" 2>/dev/null; return 0; }
note() { [ "$QUIET" -eq 1 ] && return 0; printf '  %s\n' "$*"; [ -n "$LOG" ] && printf '  %s\n' "$*" >>"$LOG" 2>/dev/null; return 0; }
warn() { printf 'WARN: %s\n' "$*" >&2; [ -n "$LOG" ] && printf 'WARN: %s\n' "$*" >>"$LOG" 2>/dev/null; return 0; }
die()  { local code="$1"; shift; printf 'ERROR: %s\n' "$*" >&2; [ -n "$LOG" ] && printf 'ERROR: %s\n' "$*" >>"$LOG" 2>/dev/null; exit "$code"; }

usage() {
    cat <<'USAGE'
Capture the #97 accessibility screenshot matrix on emulator-5554.

  --phase gate|p2|all     gate (C01-C40, default), p2 (C41-C64) or all 64 cells
  --only C03,C04          capture/complain only about these cell ids
  --screens home,settings restrict to these <screen> tokens
  --out DIR               output directory (default docs/android/evidence/a11y)
  --settle N              seconds to wait after launching a screen (default 4)
  --yes                   non-interactive: operator cells are recorded skipped-manual
  --tap-frac TX,TY        opt-in: offer a tap at this fraction of the display for operator cells,
                          e.g. 0.5,0.86  (the resolved pixel coordinate is printed and confirmed
                          before anything is tapped)
  --update-matrix         also rewrite the matching MATRIX.md row's status to "captured"
                          (never "pass"; the file is the only thing this script edits)
  --no-apk-sha            skip hashing the installed APK for the session-note block
  --no-require-lock       run without the shared emulator lock file (not recommended)
  --lock-path PATH        lock file to check (default %LOCALAPPDATA%/Temp/android/
                          phase4-emulator.lock)
  --dry-run               print exactly what would run; no adb call, no file written
  --selftest              check the cell table itself (64 rows, ids, filenames, tokens) and exit;
                          needs no device and proves nothing about a screenshot
  --quiet                 less per-cell chatter
  -h, --help              this text

Exit codes: 0 all selected cells captured, 1 at least one cell failed, 2 adb missing,
3 emulator-5554 absent, 4 emulator not booted, 5 lock file missing, 6 usage error,
130 interrupted.
USAGE
}

# ---------------------------------------------------------------------------------------------
# The one and only adb entry point. Every command is pinned to the emulator.
# ---------------------------------------------------------------------------------------------
adb_() {
    adb -s "$SERIAL" "$@"
}

# Belt and braces: the constants themselves are checked before anything runs, so a careless edit to
# SERIAL above fails here instead of silently aiming the harness at a phone.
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

# ---------------------------------------------------------------------------------------------
# Cell table: id|screen|font|theme|width|orientation|wm-size|entry|phase
# Generated together with docs/android/evidence/a11y/MATRIX.md from one list; keep them equal.
# ---------------------------------------------------------------------------------------------
cell_table() {
    cat <<'CELLS'
C01|home|1.0|light|360dp|portrait|945x2400|auto|gate
C02|home|1.0|dark|360dp|portrait|945x2400|auto|gate
C03|home|1.3|light|320dp|portrait|840x2400|auto|gate
C04|home|1.5|light|320dp|portrait|840x2400|auto|gate
C05|home|2.0|light|320dp|portrait|840x2400|auto|gate
C06|result-high|1.0|light|360dp|portrait|945x2400|auto|gate
C07|result-high|1.0|dark|360dp|portrait|945x2400|auto|gate
C08|result-high|1.3|light|320dp|portrait|840x2400|auto|gate
C09|result-high|1.5|light|320dp|portrait|840x2400|auto|gate
C10|result-high|2.0|light|320dp|portrait|840x2400|auto|gate
C11|result-low|1.0|light|360dp|portrait|945x2400|auto|gate
C12|result-low|1.0|dark|360dp|portrait|945x2400|auto|gate
C13|result-low|1.3|light|320dp|portrait|840x2400|auto|gate
C14|result-low|1.5|light|320dp|portrait|840x2400|auto|gate
C15|result-low|2.0|light|320dp|portrait|840x2400|auto|gate
C16|call-consent|1.0|light|360dp|portrait|945x2400|auto|gate
C17|call-consent|1.0|dark|360dp|portrait|945x2400|auto|gate
C18|call-consent|1.3|light|320dp|portrait|840x2400|auto|gate
C19|call-consent|1.5|light|320dp|portrait|840x2400|auto|gate
C20|call-consent|2.0|light|320dp|portrait|840x2400|auto|gate
C21|call-critical|1.0|light|360dp|portrait|945x2400|operator|gate
C22|call-critical|1.0|dark|360dp|portrait|945x2400|operator|gate
C23|call-critical|1.3|light|320dp|portrait|840x2400|operator|gate
C24|call-critical|1.5|light|320dp|portrait|840x2400|operator|gate
C25|call-critical|2.0|light|320dp|portrait|840x2400|operator|gate
C26|qr-setup|1.0|light|360dp|portrait|945x2400|auto|gate
C27|qr-setup|1.0|dark|360dp|portrait|945x2400|auto|gate
C28|qr-setup|1.3|light|320dp|portrait|840x2400|auto|gate
C29|qr-setup|1.5|light|320dp|portrait|840x2400|auto|gate
C30|qr-setup|2.0|light|320dp|portrait|840x2400|auto|gate
C31|qr-mismatch|1.0|light|360dp|portrait|945x2400|operator|gate
C32|qr-mismatch|1.0|dark|360dp|portrait|945x2400|operator|gate
C33|qr-mismatch|1.3|light|320dp|portrait|840x2400|operator|gate
C34|qr-mismatch|1.5|light|320dp|portrait|840x2400|operator|gate
C35|qr-mismatch|2.0|light|320dp|portrait|840x2400|operator|gate
C36|settings|1.0|light|360dp|portrait|945x2400|auto|gate
C37|settings|1.0|dark|360dp|portrait|945x2400|auto|gate
C38|settings|1.3|light|320dp|portrait|840x2400|auto|gate
C39|settings|1.5|light|320dp|portrait|840x2400|auto|gate
C40|settings|2.0|light|320dp|portrait|840x2400|auto|gate
C41|home|2.0|dark|320dp|portrait|840x2400|auto|p2
C42|home|1.0|light|360dp|landscape|945x2400|auto|p2
C43|home|2.0|dark|320dp|landscape|840x2400|auto|p2
C44|result-high|2.0|dark|320dp|portrait|840x2400|auto|p2
C45|result-high|1.0|light|360dp|landscape|945x2400|auto|p2
C46|result-high|2.0|dark|320dp|landscape|840x2400|auto|p2
C47|result-low|2.0|dark|320dp|portrait|840x2400|auto|p2
C48|result-low|1.0|light|360dp|landscape|945x2400|auto|p2
C49|result-low|2.0|dark|320dp|landscape|840x2400|auto|p2
C50|call-consent|2.0|dark|320dp|portrait|840x2400|auto|p2
C51|call-consent|1.0|light|360dp|landscape|945x2400|auto|p2
C52|call-consent|2.0|dark|320dp|landscape|840x2400|auto|p2
C53|call-critical|2.0|dark|320dp|portrait|840x2400|operator|p2
C54|call-critical|1.0|light|360dp|landscape|945x2400|operator|p2
C55|call-critical|2.0|dark|320dp|landscape|840x2400|operator|p2
C56|qr-setup|2.0|dark|320dp|portrait|840x2400|auto|p2
C57|qr-setup|1.0|light|360dp|landscape|945x2400|auto|p2
C58|qr-setup|2.0|dark|320dp|landscape|840x2400|auto|p2
C59|qr-mismatch|2.0|dark|320dp|portrait|840x2400|operator|p2
C60|qr-mismatch|1.0|light|360dp|landscape|945x2400|operator|p2
C61|qr-mismatch|2.0|dark|320dp|landscape|840x2400|operator|p2
C62|settings|2.0|dark|320dp|portrait|840x2400|auto|p2
C63|settings|1.0|light|360dp|landscape|945x2400|auto|p2
C64|settings|2.0|dark|320dp|landscape|840x2400|auto|p2
CELLS
}

# ---------------------------------------------------------------------------------------------
# Option parsing
# ---------------------------------------------------------------------------------------------
while [ $# -gt 0 ]; do
    case "$1" in
        --phase)           PHASE="${2:-}"; [ -n "$PHASE" ] || die 6 "--phase needs a value"; shift 2 ;;
        --phase=*)         PHASE="${1#*=}"; shift ;;
        --only)            ONLY="${2:-}"; [ -n "$ONLY" ] || die 6 "--only needs a value"; shift 2 ;;
        --only=*)          ONLY="${1#*=}"; shift ;;
        --screens)         ONLY_SCREENS="${2:-}"; [ -n "$ONLY_SCREENS" ] || die 6 "--screens needs a value"; shift 2 ;;
        --screens=*)       ONLY_SCREENS="${1#*=}"; shift ;;
        --out)             OUT_DIR="${2:-}"; [ -n "$OUT_DIR" ] || die 6 "--out needs a value"; shift 2 ;;
        --out=*)           OUT_DIR="${1#*=}"; shift ;;
        --settle)          SETTLE="${2:-}"; [ -n "$SETTLE" ] || die 6 "--settle needs a value"; shift 2 ;;
        --settle=*)        SETTLE="${1#*=}"; shift ;;
        --tap-frac)        TAP_FRAC="${2:-}"; [ -n "$TAP_FRAC" ] || die 6 "--tap-frac needs a value"; shift 2 ;;
        --tap-frac=*)      TAP_FRAC="${1#*=}"; shift ;;
        --lock-path)       LOCK_PATH="${2:-}"; [ -n "$LOCK_PATH" ] || die 6 "--lock-path needs a value"; shift 2 ;;
        --lock-path=*)     LOCK_PATH="${1#*=}"; shift ;;
        --yes|-y)          ASSUME_YES=1; shift ;;
        --dry-run)         DRY_RUN=1; shift ;;
        --selftest)        SELFTEST=1; shift ;;
        --update-matrix)   UPDATE_MATRIX=1; shift ;;
        --no-apk-sha)      WITH_APK_SHA=0; shift ;;
        --no-require-lock) REQUIRE_LOCK=0; shift ;;
        --quiet)           QUIET=1; shift ;;
        -h|--help)         usage; exit 0 ;;
        *)                 printf 'ERROR: unknown option: %s (try --help)\n' "$1" >&2; exit 6 ;;
    esac
done

case "$PHASE" in
    gate|p2|all) ;;
    *) printf 'ERROR: --phase must be gate, p2 or all\n' >&2; exit 6 ;;
esac
case "$SETTLE" in
    ''|*[!0-9]*) printf 'ERROR: --settle must be a whole number of seconds\n' >&2; exit 6 ;;
esac
if [ -n "$TAP_FRAC" ]; then
    case "$TAP_FRAC" in
        *[!0-9.,]*) printf 'ERROR: --tap-frac must look like 0.5,0.86\n' >&2; exit 6 ;;
        *,*) ;;
        *) printf 'ERROR: --tap-frac must be TX,TY\n' >&2; exit 6 ;;
    esac
fi

# ---------------------------------------------------------------------------------------------
# Paths, after options so --out can move them
# ---------------------------------------------------------------------------------------------
if [ -z "$OUT_DIR" ]; then
    OUT_DIR="$REPO_ROOT/docs/android/evidence/a11y"
fi
LOG="$OUT_DIR/capture-run-$STAMP.log"
MANIFEST="$OUT_DIR/capture-manifest-$STAMP.tsv"
if [ -z "$LOCK_PATH" ]; then
    LOCK_PATH="$(default_lock_path)"
fi

# ---------------------------------------------------------------------------------------------
# Cell selection (shared by --dry-run and the real run)
# ---------------------------------------------------------------------------------------------
cells_selected() {
    local cid="$1" phase="$2" screen="$3"
    if [ "$PHASE" != "all" ] && [ "$phase" != "$PHASE" ]; then return 1; fi
    if [ -n "$ONLY" ]; then
        case ",$ONLY," in
            *",$cid,"*) ;;
            *) return 1 ;;
        esac
    fi
    if [ -n "$ONLY_SCREENS" ]; then
        case ",$ONLY_SCREENS," in
            *",$screen,"*) ;;
            *) return 1 ;;
        esac
    fi
    return 0
}

# ---------------------------------------------------------------------------------------------
# Dry run: print the plan and the exact commands, touch nothing.
# ---------------------------------------------------------------------------------------------
if [ "$DRY_RUN" -eq 1 ]; then
    printf 'DRY RUN - no adb command is executed and no file is written.\n\n'
    printf 'target serial : %s (pinned; the owner phone %s is never addressed)\n' "$SERIAL" "$PHONE_SERIAL"
    printf 'output dir    : %s\n' "$OUT_DIR"
    printf 'lock file     : %s\n' "$LOCK_PATH"
    printf 'settle        : %ss\n' "$SETTLE"
    printf 'phase         : %s\n\n' "$PHASE"
    planned=0
    while IFS='|' read -r cid screen font theme width orient wm mode phase; do
        [ -n "$cid" ] || continue
        cells_selected "$cid" "$phase" "$screen" || continue
        planned=$((planned + 1))
        night=no
        [ "$theme" = "dark" ] && night=yes
        printf '%s %-14s %s/%-5s/%-7s/%-9s %-8s -> a11y-%s-%s-%s-%s-%s.png\n' \
            "$cid" "$screen" "$font" "$theme" "$width" "$orient" "$mode" \
            "$screen" "$font" "$theme" "$width" "$orient"
        printf '        adb -s %s shell settings put system font_scale %s\n' "$SERIAL" "$font"
        printf '        adb -s %s shell cmd uimode night %s\n' "$SERIAL" "$night"
        printf '        adb -s %s shell wm size %s   # then user_rotation %s\n' "$SERIAL" "$wm" \
            "$([ "$orient" = "landscape" ] && echo 1 || echo 0)"
        case "$screen" in
            result-high|result-low) printf '        adb -s %s shell "am start -W -a android.intent.action.SEND -t text/plain --es android.intent.extra.TEXT <fixture> -n %s"\n' "$SERIAL" "$ACTIVITY" ;;
            call-consent|call-critical) printf '        adb -s %s shell "am start -W -n %s --es %s call_shield"\n' "$SERIAL" "$ACTIVITY" "$ROUTE_EXTRA" ;;
            qr-setup|qr-mismatch) printf '        adb -s %s shell "am start -W -n %s --es %s qr_guard"\n' "$SERIAL" "$ACTIVITY" "$ROUTE_EXTRA" ;;
            home) printf '        adb -s %s shell "am start -W -n %s --es %s home"\n' "$SERIAL" "$ACTIVITY" "$ROUTE_EXTRA" ;;
            settings) printf '        adb -s %s shell "am start -W -n %s --es %s settings"\n' "$SERIAL" "$ACTIVITY" "$ROUTE_EXTRA" ;;
        esac
        [ "$mode" = "operator" ] && printf '        (operator reaches the in-app state, then confirms)\n'
        printf '        adb -s %s exec-out screencap -p > %s\n' "$SERIAL" \
            "$OUT_DIR/a11y-$screen-$font-$theme-$width-$orient.png"
    done < <(cell_table)
    printf '\nplanned cells: %s\n' "$planned"
    printf '\nthe exit trap would then restore font_scale, night mode, wm size and rotation.\n'
    exit 0
fi

# ---------------------------------------------------------------------------------------------
# Self test: the cell table against docs/android/evidence/a11y/README.md section 2 and MATRIX.md.
# Pure text, no adb, no device - so the lead can prove the harness is well-formed before touching the
# shared emulator, and so a later edit to cell_table() cannot quietly produce an unusable filename.
# ---------------------------------------------------------------------------------------------
if [ "$SELFTEST" -eq 1 ]; then
    printf 'SELF TEST - cell table only. No adb call, no device, no file written.\n'
    printf 'Assumes the AVD density of 420 dpi, so 1 dp = 2.625 px (README section 3).\n\n'
    st_problems=0
    ST_TABLE="${TMPDIR:-/tmp}/celltable.$$"
    if ! cell_table >"$ST_TABLE" 2>/dev/null; then
        printf 'FAIL  could not write the scratch table %s\n' "$ST_TABLE"
        exit 6
    fi

    st_total="$(awk -F'|' 'NF >= 9 { n++ } END { print n + 0 }' "$ST_TABLE")"
    if [ "$st_total" -eq 64 ]; then
        printf 'ok    row count: %s (40 gate + 24 phase 2)\n' "$st_total"
    else
        printf 'FAIL  row count: %s, expected 64\n' "$st_total"
        st_problems=$((st_problems + 1))
    fi

    st_gate="$(awk -F'|' '$9 == "gate" { n++ } END { print n + 0 }' "$ST_TABLE")"
    st_p2="$(awk -F'|' '$9 == "p2" { n++ } END { print n + 0 }' "$ST_TABLE")"
    if [ "$st_gate" -eq 40 ] && [ "$st_p2" -eq 24 ]; then
        printf 'ok    phases: gate=%s p2=%s\n' "$st_gate" "$st_p2"
    else
        printf 'FAIL  phases: gate=%s (want 40) p2=%s (want 24)\n' "$st_gate" "$st_p2"
        st_problems=$((st_problems + 1))
    fi

    st_ids="$(awk -F'|' 'NF >= 9 { printf "C%02d\n", NR }' "$ST_TABLE" | tr '\n' ' ')"
    st_ids_actual="$(awk -F'|' 'NF >= 9 { printf "%s ", $1 }' "$ST_TABLE")"
    if [ "$st_ids" = "$st_ids_actual" ]; then
        printf 'ok    cell ids: C01..C64, sequential, no gaps\n'
    else
        printf 'FAIL  cell ids are not C01..C64 in order\n'
        printf '        expected: %s\n        actual  : %s\n' "$st_ids" "$st_ids_actual"
        st_problems=$((st_problems + 1))
    fi

    st_bad="$(awk -F'|' '
        NF < 9 { printf "  line %d: only %d fields\n", NR, NF; next }
        {
            bad = ""
            if ($2 !~ /^(home|result-high|result-low|call-consent|call-critical|qr-setup|qr-mismatch|settings)$/) bad = bad " screen=\"" $2 "\""
            if ($3 !~ /^(1\.0|1\.3|1\.5|2\.0)$/) bad = bad " font=\"" $3 "\""
            if ($4 !~ /^(light|dark)$/) bad = bad " theme=\"" $4 "\""
            if ($5 !~ /^(320dp|360dp)$/) bad = bad " width=\"" $5 "\""
            if ($6 !~ /^(portrait|landscape)$/) bad = bad " orient=\"" $6 "\""
            if ($7 !~ /^(840x2400|945x2400)$/) bad = bad " wm=\"" $7 "\""
            if ($8 !~ /^(auto|operator)$/) bad = bad " entry=\"" $8 "\""
            if ($9 !~ /^(gate|p2)$/) bad = bad " phase=\"" $9 "\""
            if ($5 == "320dp" && $7 != "840x2400") bad = bad " 320dp needs wm 840x2400, got " $7
            if ($5 == "360dp" && $7 != "945x2400") bad = bad " 360dp needs wm 945x2400, got " $7
            if (bad != "") printf "  %s:%s\n", $1, bad
        }' "$ST_TABLE")"
    if [ -z "$st_bad" ]; then
        printf 'ok    tokens: screen, font, theme, width, orient, wm, entry, phase all valid; width agrees with wm size\n'
    else
        printf 'FAIL  invalid cells:\n%s\n' "$st_bad"
        st_problems=$((st_problems + 1))
    fi

    st_dup="$(awk -F'|' 'NF >= 9 { print "a11y-" $2 "-" $3 "-" $4 "-" $5 "-" $6 ".png" }' "$ST_TABLE" \
        | sort | uniq -d)"
    if [ -z "$st_dup" ]; then
        printf 'ok    filenames: 64 distinct names in the README section 2 convention, none overwrite another\n'
    else
        printf 'FAIL  two cells resolve to the same filename (they would overwrite each other):\n'
        printf '%s\n' "$st_dup" | sed 's/^/        /'
        st_problems=$((st_problems + 1))
    fi

    st_ops="$(awk -F'|' '$8 == "operator" { printf "%s ", $1 }' "$ST_TABLE" | tr -s ' ' ' ' | sed 's/ $//')"
    st_ops_want="C21 C22 C23 C24 C25 C31 C32 C33 C34 C35 C53 C54 C55 C59 C60 C61"
    if [ "$st_ops" = "$st_ops_want" ]; then
        printf 'ok    operator cells: 16, exactly the Call Shield CRITICAL and QR mismatch cells\n'
    else
        printf 'FAIL  operator cells changed (MATRIX.md section 8 documents them as 16):\n'
        printf '        expected: %s\n        actual  : %s\n' "$st_ops_want" "$st_ops"
        st_problems=$((st_problems + 1))
    fi

    st_screens="$(awk -F'|' 'NF >= 9 { print $2 }' "$ST_TABLE" | sort -u | wc -l | tr -d ' ')"
    if [ "$st_screens" -eq 8 ]; then
        printf 'ok    destinations: 8 distinct <screen> tokens\n'
    else
        printf 'FAIL  destinations: %s distinct, expected 8\n' "$st_screens"
        st_problems=$((st_problems + 1))
    fi

    rm -f "$ST_TABLE" 2>/dev/null || true
    printf '\n'
    if [ "$st_problems" -eq 0 ]; then
        printf 'SELF TEST OK. This says nothing about a screenshot or an audit row: it only proves the\n'
        printf 'table is well formed. Every cell is still "not run".\n'
        exit 0
    fi
    printf 'SELF TEST FAILED: %s problem(s). Do not run the matrix until the table is fixed.\n' "$st_problems"
    exit 6
fi

# ---------------------------------------------------------------------------------------------
# Preflight: refuse rather than guess.
# ---------------------------------------------------------------------------------------------
if ! command -v adb >/dev/null 2>&1; then
    printf 'ERROR: adb is not on PATH. Nothing was attempted.\n' >&2
    exit 2
fi

# A stale export is the one way this script could be aimed at the owner's phone. Refuse rather than
# quietly correct: an exported serial means the operator expected a different target, and guessing
# which one they meant is not this script's business.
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
: >"$LOG" 2>/dev/null || true

say "capture_matrix.sh $STAMP  phase=$PHASE"
say "target=$SERIAL (pinned)  out=$OUT_DIR"

if [ "$REQUIRE_LOCK" -eq 1 ]; then
    if [ ! -f "$LOCK_PATH" ]; then
        say "ERROR: the shared emulator lock file is missing:"
        say "         $LOCK_PATH"
        say "       docs/android/evidence/a11y/README.md section 1: create it exclusively, write your"
        say "       lane name plus an ISO-8601 timestamp with IST offset, and delete it only after"
        say "       'adb -s $SERIAL emu kill'. See tools/a11y/RUNBOOK.md step 2."
        exit 5
    fi
    say "lock file    : present ($LOCK_PATH)"
    lock_owner="$(head -n 1 "$LOCK_PATH" 2>/dev/null | tr -d '\r' || true)"
    lock_time="$(sed -n 2p "$LOCK_PATH" 2>/dev/null | tr -d '\r' || true)"
    say "lock owner   : ${lock_owner:-<unreadable>}  ${lock_time:-}"
else
    warn "lock check disabled (--no-require-lock): another lane may be driving this emulator"
fi

# `adb devices` targets nothing; it only lists. Nothing else in this file is unpinned.
devices="$(adb devices 2>/dev/null | tr -d '\r' | awk 'NR > 1 && NF >= 2 { print $1, $2 }')"
if ! printf '%s\n' "$devices" | awk '{ print $1 }' | grep -qx "$SERIAL"; then
    say "ERROR: $SERIAL is not attached to adb. Attached devices:"
    printf '%s\n' "$devices" | sed 's/^/         /'
    say "       This script refuses to run without the shared emulator. Start it exactly as"
    say "       docs/android/evidence/a11y/README.md section 1 says (emulator -avd $EXPECTED_AVD"
    say "       -memory 2048 -no-snapshot -no-boot-anim), then re-run."
    exit 3
fi
if printf '%s\n' "$devices" | awk '{ print $1 }' | grep -qx "$PHONE_SERIAL"; then
    warn "the owner's phone ($PHONE_SERIAL) is attached. Every command in this script is pinned to"
    warn "$SERIAL and ANDROID_SERIAL is unset, so the phone cannot be addressed - leave it alone."
fi

booted="$(adb_ shell getprop sys.boot_completed 2>/dev/null | tr -d '\r' || true)"
[ "$booted" = "1" ] || { say "ERROR: $SERIAL has not finished booting (sys.boot_completed=${booted:-empty})"; exit 4; }

avd_name="$(adb_ shell getprop ro.boot.qemu.avd_name 2>/dev/null | tr -d '\r' || true)"
if [ "$avd_name" != "$EXPECTED_AVD" ]; then
    warn "ro.boot.qemu.avd_name is '${avd_name:-empty}', expected '$EXPECTED_AVD'."
    warn "A snapshot-restored or different AVD makes the 'cold start' claim false - say so in the"
    warn "session note. Continuing, because the serial and the boot state are what matter most."
fi

# Is the app even installed? A capture of the launcher would be a fake cell.
installed_path="$(adb_ shell pm path "$PKG" 2>/dev/null | tr -d '\r' || true)"
if [ -z "$installed_path" ]; then
    say "ERROR: $PKG is not installed on $SERIAL. Install the build under test first"
    say "       (adb -s $SERIAL install -r <apk>) - see tools/a11y/RUNBOOK.md step 3."
    exit 6
fi

# The app owns its theme (`ThemeMode`), and this matrix drives light/dark through the *system* night
# setting, which only moves the app while the app is set to follow the system. If a previous session -
# or the monkey run - persisted ThemeMode=LIGHT/DARK, every dark cell would capture a light screen and
# this harness would file false evidence. Read the persisted value when the build is debuggable.
check_app_theme_mode() {
    local prefs="shared_prefs/trustshield_user_preferences.xml" mode=""
    mode="$(adb_ shell run-as "$PKG" cat "$prefs" 2>/dev/null | tr -d '\r' \
        | sed -n 's/.*name="settings\.theme_mode"[^>]*value="\([A-Z]*\)".*/\1/p' | head -n 1 || true)"
    if [ -z "$mode" ]; then
        warn "could not read the app's persisted theme mode (run-as unavailable - non-debuggable build?)."
        warn "Light/dark cells assume the in-app theme is 'System'. Reset app data first:"
        warn "  adb -s $SERIAL shell pm clear $PKG      (tools/a11y/RUNBOOK.md step 5)"
        return 0
    fi
    case "$mode" in
        SYSTEM)
            say "app theme mode: SYSTEM (the system night setting drives light/dark)"
            return 0
            ;;
        *)
            say "ERROR: the app's persisted theme mode is $mode, not SYSTEM."
            say "       'cmd uimode night' cannot change a fixed app theme, so every light and dark cell"
            say "       would be captured in the wrong palette. Nothing was captured."
            say "       Fix: adb -s $SERIAL shell pm clear $PKG   then re-run (RUNBOOK step 5)."
            exit 6
            ;;
    esac
}
check_app_theme_mode

# ---------------------------------------------------------------------------------------------
# Device state: read it, change it, put it back - always, including on Ctrl-C.
# ---------------------------------------------------------------------------------------------
ORIG_FONT=""
ORIG_NIGHT=""
ORIG_ACCEL=""
ORIG_ROT=""
ORIG_ANIM=""
ORIG_WM=""
STATE_TOUCHED=0
RESTORED=0

read_device_state() {
    ORIG_FONT="$(adb_ shell settings get system font_scale 2>/dev/null | tr -d '\r' || true)"
    ORIG_NIGHT="$(adb_ shell cmd uimode night 2>/dev/null | tr -d '\r' | sed -e 's/^[Nn]ight mode:[[:space:]]*//' || true)"
    ORIG_ACCEL="$(adb_ shell settings get system accelerometer_rotation 2>/dev/null | tr -d '\r' || true)"
    ORIG_ROT="$(adb_ shell settings get system user_rotation 2>/dev/null | tr -d '\r' || true)"
    ORIG_ANIM="$(adb_ shell settings get global animator_duration_scale 2>/dev/null | tr -d '\r' || true)"
    # A `wm size` override that was already in force belongs to whoever set it; `wm size reset` would
    # throw their override away, so remember it and put back exactly that.
    ORIG_WM="$(adb_ shell wm size 2>/dev/null | tr -d '\r' | sed -n 's/^Override size:[[:space:]]*//p' | tail -n 1 || true)"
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
    # Not changed by this script, but README section 3 asks for the readback: report, never "fix".
    say "restore readback:"
    say "  font_scale     = $(adb_ shell settings get system font_scale 2>/dev/null | tr -d '\r' || true)"
    say "  night mode     = $(adb_ shell cmd uimode night 2>/dev/null | tr -d '\r' || true)"
    say "  wm size        = $(adb_ shell wm size 2>/dev/null | tr -d '\r' | tr '\n' ' ' || true)"
    say "  wm density     = $(adb_ shell wm density 2>/dev/null | tr -d '\r' | tr '\n' ' ' || true)"
    say "  user_rotation  = $(adb_ shell settings get system user_rotation 2>/dev/null | tr -d '\r' || true) (accelerometer_rotation $(adb_ shell settings get system accelerometer_rotation 2>/dev/null | tr -d '\r' || true))"
    say "  animator scale = $(adb_ shell settings get global animator_duration_scale 2>/dev/null | tr -d '\r' || true) (unchanged)"
    return 0
}

on_exit() {
    local code=$?
    restore_device_state
    [ -n "$LOG" ] && say "run log: $LOG"
    [ -n "$MANIFEST" ] && say "manifest: $MANIFEST"
    exit "$code"
}
on_signal() {
    say ""
    say "interrupted - restoring device state before leaving"
    exit 130
}
trap on_exit EXIT
trap on_signal INT TERM HUP

read_device_state
say "before       : font_scale=${ORIG_FONT:-empty} night=${ORIG_NIGHT:-empty} accel=${ORIG_ACCEL:-empty} rotation=${ORIG_ROT:-empty} wm=${ORIG_WM:-none}"

# The manifest is created only once every refusal has been passed, so a run that never reached a cell
# leaves no empty .tsv behind in the evidence directory.
printf 'cid\tstatus\tfile\tsha256\tbytes\tfont\ttheme\twm\torient\n' >"$MANIFEST" 2>/dev/null || true

# ---------------------------------------------------------------------------------------------
# Fixtures. Verbatim from ai.trustshield.android.ui.result.ResultFixtures (both pure ASCII, so the
# remote shell keeps the text in one argv entry). They are hand-written fixtures, not model output.
# ---------------------------------------------------------------------------------------------
FIXTURE_HIGH="CBI officer bol raha hoon. Aapke naam par parcel mila hai jisme drugs hain. Aapko 2 ghante mein arrest hoga. Kisi ko mat batana, warna case kharab ho jayega. Abhi turant apna OTP batao aur 50,000 is account par transfer karo. Call cut mat karna."
FIXTURE_LOW="Rs 5,000 credited to a/c XX1234 on 25-10-26. Avl bal Rs 12,340. Never share your OTP with anyone, including bank staff."

# ---------------------------------------------------------------------------------------------
# Device helpers
# ---------------------------------------------------------------------------------------------
wait_for_window_size() { # want_w want_h
    local want_w="$1" want_h="$2" i=0 cur=""
    while [ "$i" -lt 16 ]; do
        cur="$(adb_ shell dumpsys window displays 2>/dev/null | tr -d '\r' | grep -m1 -o 'cur=[0-9]*x[0-9]*' || true)"
        [ "$cur" = "cur=${want_w}x${want_h}" ] && return 0
        sleep 0.5
        i=$((i + 1))
    done
    warn "window did not reach ${want_w}x${want_h} within 8s (last: ${cur:-unknown}); capturing anyway"
    return 1
}

apply_cell_config() { # font night wm orient
    local font="$1" night="$2" wm="$3" orient="$4"
    local pw="${wm%%x*}" ph="${wm##*x}"
    adb_ shell settings put system font_scale "$font" >/dev/null 2>&1 || return 1
    adb_ shell cmd uimode night "$night" >/dev/null 2>&1 || return 1
    # Pin the rotation: the sensor must not move the window between launch and screencap.
    adb_ shell settings put system accelerometer_rotation 0 >/dev/null 2>&1 || true
    adb_ shell settings put system user_rotation 0 >/dev/null 2>&1 || true
    sleep 1
    adb_ shell wm size "$wm" >/dev/null 2>&1 || return 1
    if [ "$orient" = "landscape" ]; then
        adb_ shell settings put system user_rotation 1 >/dev/null 2>&1 || true
        wait_for_window_size "$ph" "$pw" || true
    else
        wait_for_window_size "$pw" "$ph" || true
    fi
    note "font_scale=$(adb_ shell settings get system font_scale 2>/dev/null | tr -d '\r' || true)" \
         "night=$(adb_ shell cmd uimode night 2>/dev/null | tr -d '\r' || true)" \
         "$(adb_ shell wm size 2>/dev/null | tr -d '\r' | tail -n 1 || true)"
    return 0
}

am_start_checked() { # remote-command...
    # `am start` reports resolution failures on stdout and does not always set a nonzero exit code, so
    # the text is what decides. A launcher screenshot filed as a cell would be false evidence.
    local out
    out="$(adb_ shell "$@" 2>&1 || true)"
    case "$out" in
        *"Error:"*|*"Error type"*|*"does not exist"*|*Exception*)
            warn "am start refused: $(printf '%s' "$out" | tr '\n' ' ' | cut -c1-200)"
            return 3
            ;;
    esac
    return 0
}

start_route() { # wire name
    am_start_checked "am start -W -n $ACTIVITY --es $ROUTE_EXTRA $1"
}

start_share() { # text
    local text="$1"
    case "$text" in
        *"'"*) return 2 ;;
    esac
    # One quoted remote command: adb joins argv with spaces and the remote shell re-splits it, so an
    # unquoted sentence would arrive as many argv entries and only its first word would be the extra.
    am_start_checked "am start -W -a android.intent.action.SEND -t text/plain --es android.intent.extra.TEXT '$text' -n $ACTIVITY"
}

launch_screen() { # screen
    local screen="$1"
    adb_ shell am force-stop "$PKG" >/dev/null 2>&1 || true
    case "$screen" in
        home)                      start_route home ;;
        call-consent|call-critical) start_route call_shield ;;
        qr-setup|qr-mismatch)      start_route qr_guard ;;
        settings)                  start_route settings ;;
        result-high)               start_share "$FIXTURE_HIGH" ;;
        result-low)                start_share "$FIXTURE_LOW" ;;
        *)                         return 2 ;;
    esac
    local rc=$?
    [ "$rc" -eq 0 ] || return "$rc"
    sleep "$SETTLE"
    return 0
}

app_in_front() {
    local focus
    focus="$(adb_ shell dumpsys window 2>/dev/null | tr -d '\r' | grep -m1 'mCurrentFocus' || true)"
    case "$focus" in
        *"$PKG"*) return 0 ;;
        *) return 1 ;;
    esac
}

verify_png() { # file
    local file="$1" magic="" bytes=""
    [ -s "$file" ] || { warn "capture is empty"; return 1; }
    magic="$(head -c 4 "$file" 2>/dev/null | od -An -tx1 2>/dev/null | tr -d ' \n' || true)"
    if [ "$magic" != "89504e47" ]; then
        warn "no PNG header (got '${magic:-nothing}'): exec-out must be used, never 'adb shell screencap -p' (CRLF)"
        return 1
    fi
    bytes="$(wc -c <"$file" | tr -d ' ')"
    if [ "${bytes:-0}" -lt 20000 ]; then
        warn "implausibly small capture (${bytes} bytes)"
        return 1
    fi
    if ! tail -c 16 "$file" 2>/dev/null | grep -qa 'IEND'; then
        warn "PNG has no IEND chunk: the capture is truncated"
        return 1
    fi
    return 0
}

capture_png() { # file
    local file="$1"
    rm -f "$file" 2>/dev/null || true
    if ! adb_ exec-out screencap -p >"$file" 2>>"$LOG"; then
        warn "adb exec-out screencap failed"
        return 1
    fi
    verify_png "$file"
}

record() { # cid status file font theme wm orient
    local cid="$1" status="$2" file="$3" font="$4" theme="$5" wm="$6" orient="$7"
    local sha="-" bytes="-"
    if [ -n "$file" ] && [ -f "$file" ]; then
        bytes="$(wc -c <"$file" | tr -d ' ')"
        if command -v sha256sum >/dev/null 2>&1; then
            sha="$(sha256sum "$file" | awk '{print $1}')"
        fi
    fi
    printf '%s\t%s\t%s\t%s\t%s\tfont=%s\ttheme=%s\twm=%s\torient=%s\n' \
        "$cid" "$status" "${file:-}" "$sha" "${bytes:-}" "$font" "$theme" "$wm" "$orient" >>"$MANIFEST"
}

update_matrix_row() { # cid status-text
    local cid="$1" text="$2" file="$REPO_ROOT/docs/android/evidence/a11y/MATRIX.md"
    [ -f "$file" ] || return 0
    awk -v id="$cid" -v st="$text" '
        BEGIN { done = 0 }
        !done && index($0, "| " id " |") == 1 {
            sub("[|][^|]*[|]$", "| " st " |")
            done = 1
        }
        { print }
    ' "$file" >"$file.tmp.$$" 2>/dev/null && mv "$file.tmp.$$" "$file" 2>/dev/null
    return 0
}

# ---------------------------------------------------------------------------------------------
# Operator-assisted cells
#
# Two states are reachable only by tapping inside the app: Call Shield CRITICAL (staged demo) and a
# valid QR mismatch (Simulate scan -> sticker tamper). The script cannot verify those coordinates by
# inspection, so it prints what to do, offers an optional --tap-frac tap that it shows before
# performing, and captures only after the operator says the state is on screen.
# ---------------------------------------------------------------------------------------------
operator_steps() { # screen
    case "$1" in
        call-critical)
            cat <<'STEPS'
  1. Tap "Staged demo" (the button beside the mic panel; the code's label is CallShieldCopy.stagedDemo).
  2. Tap "Agli line" (next line) four times - the demo script has four lines and the last one is
     the CRITICAL step. The meter must read CRITICAL / "Zyada khatra" and the alert must be visible.
  3. Do not scroll after the fourth tap.
STEPS
            ;;
        qr-mismatch)
            cat <<'STEPS'
  1. Scroll to the "Simulate scan (demo)" section at the bottom of QR Guard.
  2. Tap "Demo: sticker tamper" (QrHostCopy.simulateMismatch).
  3. Wait for the mismatch banner and the count to settle; do not scroll after that.
STEPS
            ;;
        *) : ;;
    esac
}

display_px() { # orient -> echoes "W H" of the current window, honouring a landscape rotation
    local orient="${1:-portrait}" out line dims w h
    out="$(adb_ shell wm size 2>/dev/null | tr -d '\r' || true)"
    line="$(printf '%s\n' "$out" | grep -i '^Override size:' | tail -n 1)"
    [ -n "$line" ] || line="$(printf '%s\n' "$out" | grep -i 'Physical size:' | tail -n 1)"
    dims="${line##*: }"
    w="${dims%%x*}"
    h="${dims##*x}"
    [ -n "$w" ] && [ -n "$h" ] || return 1
    case "$w$h" in
        *[!0-9]*) return 1 ;;
    esac
    if [ "$orient" = "landscape" ]; then
        printf '%s %s\n' "$h" "$w"
    else
        printf '%s %s\n' "$w" "$h"
    fi
}

offer_tap() { # screen orient
    local screen="$1" orient="$2" tx ty dims w h x y answer=""
    [ -n "$TAP_FRAC" ] || return 0
    tx="${TAP_FRAC%%,*}"
    ty="${TAP_FRAC##*,}"
    dims="$(display_px "$orient" 2>/dev/null || true)"
    [ -n "$dims" ] || { warn "--tap-frac given but the display size could not be read; no tap"; return 0; }
    w="${dims% *}"
    h="${dims#* }"
    x="$(awk -v t="$tx" -v d="$w" 'BEGIN { printf "%d", t * d }')"
    y="$(awk -v t="$ty" -v d="$h" 'BEGIN { printf "%d", t * d }')"
    say "  planned tap: adb -s $SERIAL shell input tap $x $y   (${tx},${ty} of ${w}x${h})"
    say "  Confirm the coordinate lands on the control named above; wrong tap = wrong screenshot."
    printf '  Perform that tap? [y/N] '
    IFS= read -r answer || answer=""
    case "$answer" in
        y|Y|yes|YES)
            adb_ shell input tap "$x" "$y" >/dev/null 2>&1 || warn "input tap failed"
            sleep 2
            ;;
        *) say "  tap not performed" ;;
    esac
    return 0
}

operator_confirm() { # screen orient
    local screen="$1" orient="$2" answer=""
    operator_steps "$screen"
    if [ "$ASSUME_YES" -eq 1 ] || [ ! -t 0 ]; then
        say "  no operator available (--yes or no tty): recording skipped-manual, no file written"
        return 2
    fi
    offer_tap "$screen" "$orient"
    printf '  Is that state on screen now? [y/N] '
    IFS= read -r answer || answer=""
    case "$answer" in
        y|Y|yes|YES) return 0 ;;
        *) return 2 ;;
    esac
}

# ---------------------------------------------------------------------------------------------
# Per-cell work
# ---------------------------------------------------------------------------------------------
COUNT_CAPTURED=0
COUNT_FAILED=0
COUNT_SKIPPED=0
COUNT_TOTAL=0
FAILED_IDS=""

process_cell() { # cid screen font theme width orient wm mode
    local cid="$1" screen="$2" font="$3" theme="$4" width="$5" orient="$6" wm="$7" mode="$8"
    local night="no" file
    [ "$theme" = "dark" ] && night="yes"
    file="$OUT_DIR/a11y-$screen-$font-$theme-$width-$orient.png"

    COUNT_TOTAL=$((COUNT_TOTAL + 1))
    say ""
    say "[$cid] $screen / $font / $theme / $width / $orient / $mode"
    say "  file: $(basename "$file")"

    STATE_TOUCHED=1
    if ! apply_cell_config "$font" "$night" "$wm" "$orient"; then
        warn "$cid: could not apply font scale / night mode / wm size"
        record "$cid" "failed" "" "$font" "$theme" "$wm" "$orient"
        COUNT_FAILED=$((COUNT_FAILED + 1))
        FAILED_IDS="$FAILED_IDS $cid"
        return 0
    fi

    if ! launch_screen "$screen"; then
        warn "$cid: launch failed for screen '$screen'"
        record "$cid" "failed" "" "$font" "$theme" "$wm" "$orient"
        COUNT_FAILED=$((COUNT_FAILED + 1))
        FAILED_IDS="$FAILED_IDS $cid"
        return 0
    fi

    if [ "$mode" = "operator" ]; then
        if ! operator_confirm "$screen" "$orient"; then
            record "$cid" "skipped-manual" "" "$font" "$theme" "$wm" "$orient"
            COUNT_SKIPPED=$((COUNT_SKIPPED + 1))
            return 0
        fi
        sleep 1
    fi

    if ! app_in_front; then
        warn "$cid: $PKG does not hold window focus - the screenshot may be of something else"
    fi

    if capture_png "$file"; then
        record "$cid" "captured" "$file" "$font" "$theme" "$wm" "$orient"
        COUNT_CAPTURED=$((COUNT_CAPTURED + 1))
        [ "$QUIET" -eq 0 ] && say "  captured ($(wc -c <"$file" | tr -d ' ') bytes)"
        if [ "$UPDATE_MATRIX" -eq 1 ]; then
            update_matrix_row "$cid" "captured $(basename "$file")"
        fi
    else
        record "$cid" "failed" "" "$font" "$theme" "$wm" "$orient"
        COUNT_FAILED=$((COUNT_FAILED + 1))
        FAILED_IDS="$FAILED_IDS $cid"
        warn "$cid: capture did not verify, no usable file"
    fi
    return 0
}

# ---------------------------------------------------------------------------------------------
# Main loop
# ---------------------------------------------------------------------------------------------
while IFS='|' read -r cid screen font theme width orient wm mode phase; do
    [ -n "${cid:-}" ] || continue
    cells_selected "$cid" "$phase" "$screen" || continue
    process_cell "$cid" "$screen" "$font" "$theme" "$width" "$orient" "$wm" "$mode"

    # Leave the app closed between cells so the next launch is a cold start (README section 1:
    # a warm process hides stale state and makes a layout claim unrepeatable).
    adb_ shell am force-stop "$PKG" >/dev/null 2>&1 || true
done < <(cell_table)

if [ "$COUNT_TOTAL" -eq 0 ]; then
    say "ERROR: no cell matched --phase=$PHASE --only='${ONLY}' --screens='${ONLY_SCREENS}'"
    exit 6
fi

# Put the device back before printing the readbacks, so the session note shows the restored state.
restore_device_state

say ""
say "--- copy into docs/android/evidence/a11y/session-$(date +%Y%m%d)-laneC.md ---"
say "device         : $SERIAL"
say "avd            : $(adb_ shell getprop ro.boot.qemu.avd_name 2>/dev/null | tr -d '\r' || true)"
say "wm size        : $(adb_ shell wm size 2>/dev/null | tr -d '\r' | tr '\n' ' ' || true)"
say "wm density     : $(adb_ shell wm density 2>/dev/null | tr -d '\r' | tr '\n' ' ' || true)"
say "font_scale     : $(adb_ shell settings get system font_scale 2>/dev/null | tr -d '\r' || true)"
say "night mode     : $(adb_ shell cmd uimode night 2>/dev/null | tr -d '\r' || true)"
say "animator scale : $(adb_ shell settings get global animator_duration_scale 2>/dev/null | tr -d '\r' || true)"
say "talkback       : $(adb_ shell settings get secure enabled_accessibility_services 2>/dev/null | tr -d '\r' || true)"
if [ -f "$LOCK_PATH" ]; then
    say "lock file      : present ($LOCK_PATH)"
else
    say "lock file      : MISSING - re-create it before anything else touches the emulator"
fi
say "capture log    : $LOG"
say "manifest       : $MANIFEST"
if [ "$WITH_APK_SHA" -eq 1 ]; then
    apk_path="$(adb_ shell pm path "$PKG" 2>/dev/null | tr -d '\r' | sed -n 's/^package://p' | head -n 1 || true)"
    if [ -n "$apk_path" ]; then
        apk_sha="$(adb_ exec-out cat "$apk_path" 2>/dev/null | sha256sum | awk '{print $1}' || true)"
        say "apk            : $apk_path"
        say "apk sha256     : ${apk_sha:-unavailable}"
    else
        say "apk            : $PKG not installed on this device"
    fi
fi
say "counts         : captured=$COUNT_CAPTURED failed=$COUNT_FAILED skipped-manual=$COUNT_SKIPPED of $COUNT_TOTAL"
[ -n "$FAILED_IDS" ] && say "failed ids     :$FAILED_IDS"

say ""
say "captured is not PASS. Nothing here may be called a pass: judge each image against"
say "docs/android/A11Y_AUDIT.md section 4.6, then move the audit row in a commit that cites the"
say "filename (docs/android/evidence/a11y/README.md section 4). Any cell not captured stays not run."

if [ "$COUNT_FAILED" -gt 0 ]; then
    exit 1
fi
exit 0
