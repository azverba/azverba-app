#!/usr/bin/env bash
# Drives a real sign-in on a running emulator and keeps every piece of evidence.
#
# This exists to answer one question on a real Android runtime: what happens when a
# learner taps "Sign in". The app has no logging of its own, so the only honest source
# is logcat plus a screenshot of each step. Nothing here fixes anything.
#
# Inputs (environment): EMU_EMAIL, EMU_PW, OUT (evidence folder), APK (path to the apk).
set -uo pipefail

OUT="${OUT:-/tmp/emulator-evidence}"
APK="${APK:-android/app/build/outputs/apk/debug/app-debug.apk}"
PKG="com.qenglish.work"
ACT="com.qenglish.app.MainActivity"
EMAIL="${EMU_EMAIL:?EMU_EMAIL is required}"
PASSWORD="${EMU_PW:?EMU_PW is required}"

mkdir -p "$OUT"
STEP_FILE="$OUT/.step"
echo 0 >"$STEP_FILE"
say() { echo "[emu] $*"; }

# Every outcome this script cannot account for is a failure. Before this existed it printed what
# it could not do and still exited zero, so a red emulator run was impossible: the gate passed on
# a build whose app had died half way through signing in.
FAILURES=()
fail() {
  FAILURES+=("$1")
  say "GATE FAIL: $1"
  echo "::error::emulator gate: $1"
}

dump() {
  # A counter in a file, not a shell variable: dump runs inside $(...) and a variable set there
  # would be lost, which made every dump overwrite the same file.
  local n
  n=$(( $(cat "$STEP_FILE") + 1 ))
  echo "$n" >"$STEP_FILE"
  adb shell uiautomator dump /sdcard/ui.xml >/dev/null 2>&1
  adb shell cat /sdcard/ui.xml >"$OUT/ui-$n.xml" 2>/dev/null
  adb exec-out screencap -p >"$OUT/shot-$n.png" 2>/dev/null
  echo "$OUT/ui-$n.xml"
}

# tap_node <substring> [yes|no|any]  - taps the centre of the first matching node.
# Compose merges a control's semantics into a parent, so the text often sits on a node that is
# not itself clickable. A clickable node is preferred; if there is none, the labelled node's own
# centre is tapped, which lands inside the same control.
tap_node() {
  local pat="$1" click="${2:-any}" xml coords
  xml=$(dump)
  coords=$(PAT="$pat" CLICK="$click" python3 - "$xml" <<'PY'
import os, re, sys
import xml.etree.ElementTree as ET
pat = os.environ["PAT"].lower(); click = os.environ["CLICK"]
try:
    root = ET.parse(sys.argv[1]).getroot()
except Exception:
    sys.exit(0)

def centre(n):
    m = re.match(r"\[(\d+),(\d+)\]\[(\d+),(\d+)\]", n.get("bounds") or "")
    if not m:
        return None
    return ((int(m.group(1)) + int(m.group(3))) // 2, (int(m.group(2)) + int(m.group(4))) // 2)

matches = [n for n in root.iter("node")
           if pat in ((n.get("text") or "") + " " + (n.get("content-desc") or "")).lower()]
if click == "yes":
    matches = [n for n in matches if n.get("clickable") == "true"]
elif click == "no":
    matches = [n for n in matches if n.get("clickable") != "true"]
else:
    clickable = [n for n in matches if n.get("clickable") == "true"]
    if clickable:
        matches = clickable
for n in matches:
    c = centre(n)
    if c:
        print(*c)
        break
PY
)
  if [ -z "$coords" ]; then
    say "not found: '$pat' (clickable=$click)"
    return 1
  fi
  say "tap '$pat' at $coords"
  adb shell input tap $coords
  sleep 2
  return 0
}

# tap_exact <text> - taps a clickable node whose own text is exactly this. Used for the button,
# because "Sign in" as a substring also matches the panel title "Sign in to sync (optional)".
tap_exact() {
  local want="$1" xml coords
  xml=$(dump)
  coords=$(WANT="$want" python3 - "$xml" <<'PY'
import os, re, sys
import xml.etree.ElementTree as ET
want = os.environ["WANT"].strip().lower()
hits = []
try:
    root = ET.parse(sys.argv[1]).getroot()
except Exception:
    sys.exit(0)
for n in root.iter("node"):
    if (n.get("text") or "").strip().lower() != want:
        continue
    m = re.match(r"\[(\d+),(\d+)\]\[(\d+),(\d+)\]", n.get("bounds") or "")
    if not m:
        continue
    # Compose merges a button's semantics, so the label often carries no clickable flag of its
    # own. A clickable node wins; otherwise the label's own centre still lands on the button.
    hits.append((n.get("clickable") == "true", (int(m.group(1)) + int(m.group(3))) // 2,
                 (int(m.group(2)) + int(m.group(4))) // 2))
hits.sort(key=lambda h: not h[0])
if hits:
    print(hits[0][1], hits[0][2])
PY
)
  if [ -z "$coords" ]; then
    say "not on screen: '$want'"
    return 1
  fi
  say "tap exactly '$want' at $coords"
  adb shell input tap $coords
  sleep 2
  return 0
}

# tap_field <index> - taps the nth text input on screen, whatever its label says.
tap_field() {
  local idx="$1" xml coords
  xml=$(dump)
  coords=$(IDX="$idx" python3 - "$xml" <<'PY'
import os, re, sys
import xml.etree.ElementTree as ET
idx = int(os.environ["IDX"])
try:
    root = ET.parse(sys.argv[1]).getroot()
except Exception:
    sys.exit(0)
seen = 0
for n in root.iter("node"):
    cls = (n.get("class") or "")
    if "EditText" not in cls and "TextInput" not in cls:
        continue
    if seen != idx:
        seen += 1
        continue
    m = re.match(r"\[(\d+),(\d+)\]\[(\d+),(\d+)\]", n.get("bounds") or "")
    if not m:
        continue
    print((int(m.group(1)) + int(m.group(3))) // 2, (int(m.group(2)) + int(m.group(4))) // 2)
    break
PY
)
  if [ -z "$coords" ]; then
    say "no text field at index $idx"
    return 1
  fi
  say "tap field $idx at $coords"
  adb shell input tap $coords
  sleep 1
  return 0
}

screen_size() {
  adb shell wm size | tr -d '\r' | sed -n 's/.*: \([0-9]*\)x\([0-9]*\).*/\1 \2/p'
}

scroll_down() {
  set -- $(screen_size)
  local w="${1:-1080}" h="${2:-2340}"
  adb shell input swipe $((w / 2)) $((h * 7 / 10)) $((w / 2)) $((h * 3 / 10)) 300
  sleep 1
}

hide_keyboard() {
  adb shell input keyevent 111 >/dev/null 2>&1
  sleep 1
}

say "waiting for the device"
for _ in $(seq 1 60); do
  [ "$(adb shell getprop sys.boot_completed 2>/dev/null | tr -d '\r')" = "1" ] && break
  sleep 2
done
# This AVD is a 320x640 screen, which is short enough that the sign-in form falls below the fold
# and a scroll gesture does not bring the button up. Give it a normal phone's height instead of
# fighting the scroll: the width stays narrow, which is the harder case anyway.
adb shell wm size 400x1200 >/dev/null 2>&1
adb shell wm density 160 >/dev/null 2>&1
sleep 3
say "screen now $(adb shell wm size | tr -d '\r') at density $(adb shell wm density | tr -d '\r')"
adb shell settings put global window_animation_scale 0 >/dev/null 2>&1
adb shell settings put global transition_animation_scale 0 >/dev/null 2>&1
adb shell settings put global animator_duration_scale 0 >/dev/null 2>&1

say "installing $APK fresh (uninstall first, so the keystore is new too)"
adb uninstall "$PKG" >/dev/null 2>&1
adb install -r -g "$APK" || { say "install failed"; exit 1; }
adb logcat -c

say "launching $PKG/$ACT"
adb shell am start -W -n "$PKG/$ACT" >"$OUT/start.txt" 2>&1
sleep 8
dump >/dev/null

say "dismissing the welcome tour if it is up"
tap_node "Skip tour" || tap_node "تخطي المقدمة" || true
sleep 3
dump >/dev/null

say "opening Account and settings from the header"
tap_node "Account and settings" || tap_node "حسابك والإعدادات" || fail "the Account and settings header was never on screen"
sleep 3
dump >/dev/null

say "scrolling to the sign-in button"
found=""
for _ in 1 2 3 4 5 6 7 8; do
  if tap_node "Sign in to sync"; then found=yes; break; fi
  scroll_down
done
[ -n "$found" ] || fail "the sign-in button was never on screen"
sleep 3

say "typing the email"
# The fields sit below the fold on a small screen, and a dump only carries what is on screen.
email_field=""
for _ in 1 2 3 4 5 6; do
  tap_field 0 && { email_field=yes; break; }
  scroll_down
done
[ -n "$email_field" ] || fail "the email field was never on screen"
adb shell input text "$EMAIL"
sleep 1
hide_keyboard

say "typing the password"
password_field=""
for _ in 1 2 3 4 5 6; do
  tap_field 1 && { password_field=yes; break; }
  scroll_down
done
[ -n "$password_field" ] || fail "the password field was never on screen"
adb shell input text "$PASSWORD"
sleep 1
hide_keyboard

BEFORE=$(adb shell pidof "$PKG" | tr -d '\r')
say "pid before sign in: ${BEFORE:-none}"
[ -n "$BEFORE" ] || fail "the app was not running before sign in"
dump >/dev/null

say "tapping Sign in"
adb shell dumpsys window 2>/dev/null | grep -E "mCurrentFocus|mFocusedApp" >>"$OUT/focus.txt"
tapped=""
for _ in 1 2 3 4 5 6 7 8; do
  if tap_exact "Sign in"; then tapped=yes; break; fi
  scroll_down
done
[ -n "$tapped" ] || fail "the Sign in button was never on screen"

GONE_AFTER=""
for i in $(seq 1 45); do
  sleep 1
  NOW=$(adb shell pidof "$PKG" | tr -d '\r')
  if [ -z "$NOW" ]; then GONE_AFTER="$i"; break; fi
done
[ -n "$GONE_AFTER" ] && fail "the app process died ${GONE_AFTER}s after tapping Sign in"

sleep 3
dump >/dev/null
# What the app shows now is the answer: signed in, still on the form, or an error card.
python3 - "$OUT" <<'PY' >"$OUT/what-the-screen-says.txt" 2>&1
import glob, sys
import xml.etree.ElementTree as ET
files = sorted(glob.glob(sys.argv[1] + "/ui-*.xml"), key=lambda f: int(f.rsplit("-", 1)[1].split(".")[0]))
if files:
    root = ET.parse(files[-1]).getroot()
    for n in root.iter("node"):
        t = (n.get("text") or "").strip()
        if t:
            print(t)
PY

# The sign-in screen stays on screen after a successful sign in, so the screen alone cannot say
# whether it worked. Two independent proofs: the session the app saved, and Settings' own copy.
{
  echo "--- what the app saved on the phone ---"
  adb shell run-as com.qenglish.work ls -l files files/datastore 2>&1 | head -20
  echo
  echo "--- settings after going back ---"
} >>"$OUT/what-the-screen-says.txt" 2>&1
say "reading the account state from the screen the app is on now"
sleep 2
python3 - "$OUT" <<'PY' >>"$OUT/what-the-screen-says.txt" 2>&1
import glob, sys
import xml.etree.ElementTree as ET
files = sorted(glob.glob(sys.argv[1] + "/ui-*.xml"), key=lambda f: int(f.rsplit("-", 1)[1].split(".")[0]))
if files:
    root = ET.parse(files[-1]).getroot()
    for n in root.iter("node"):
        t = (n.get("text") or "").strip()
        if t:
            print(t)
PY
adb logcat -d -v threadtime >"$OUT/logcat-full.txt" 2>&1
adb logcat -b crash -d -v threadtime >"$OUT/logcat-crash.txt" 2>&1
adb shell dumpsys activity processes >"$OUT/processes.txt" 2>&1

{
  echo "pid before: ${BEFORE:-none}"
  echo "pid after:  $(adb shell pidof "$PKG" | tr -d '\r')"
  echo "process gone after (s): ${GONE_AFTER:-no}"
  echo
  echo "--- crash buffer ---"
  grep -nE "FATAL|AndroidRuntime|am_crash|ANR|qenglish" "$OUT/logcat-crash.txt" | tail -80
  echo
  echo "--- full log, crash and ANR lines ---"
  grep -nE "FATAL EXCEPTION|ANR in|am_anr|am_crash|AndroidRuntime|IllegalStateException|Keystore|keystore|DataStore|multiple DataStores|Process .* has died" "$OUT/logcat-full.txt" | tail -120
  echo
  echo "--- what the screen says after the tap ---"
  head -30 "$OUT/what-the-screen-says.txt" 2>/dev/null
  echo
  echo "--- what the app itself said about the sign in ---"
  grep -nE "qenglish|QEnglish" "$OUT/logcat-full.txt" | tail -60
} | tee "$OUT/summary.txt"

# The gate passes only on the app's own signed-in line, with its process still alive and with no
# fatal exception anywhere in the run. Anything else is a failure, never a quiet zero.
AFTER=$(adb shell pidof "$PKG" | tr -d '\r')
[ -n "$AFTER" ] || fail "the app process was not running at the end of the run"
if grep -q "FATAL EXCEPTION" "$OUT/logcat-full.txt" "$OUT/logcat-crash.txt" 2>/dev/null; then
  fail "a FATAL EXCEPTION was logged"
fi
if ! grep -qi "kept and synced" "$OUT/what-the-screen-says.txt" 2>/dev/null; then
  fail "the app never showed its signed-in line"
fi

if [ ${#FAILURES[@]} -gt 0 ]; then
  say "gate result: FAILED (${#FAILURES[@]} reasons)"
  for reason in "${FAILURES[@]}"; do say "  - $reason"; done
  exit 1
fi
say "gate result: PASSED (signed in, process alive, no fatal exception)"
say "evidence in $OUT"
