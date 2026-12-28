#!/usr/bin/env bash
# Prepares one emulator run: Android SDK, the debug APK, and a throwaway account to sign in with.
#
# Everything that is likely to change lives here rather than in the workflow file, so a fix to
# the build or to the account step is an ordinary commit and not a web-editor edit.
set -euo pipefail

SDK="${ANDROID_HOME:-${ANDROID_SDK_ROOT:-/usr/local/lib/android/sdk}}"
echo "ANDROID_HOME=$SDK" >>"$GITHUB_ENV"
if [ ! -d "$SDK/platforms/android-35" ]; then
  yes | "$SDK/cmdline-tools/latest/bin/sdkmanager" --licenses >/dev/null 2>&1 || true
  "$SDK/cmdline-tools/latest/bin/sdkmanager" "platforms;android-35" "build-tools;35.0.0"
fi
echo "platforms: $(ls "$SDK/platforms" | tr '\n' ' ')"

echo "building the debug APK"
(cd android && ./gradlew --no-daemon --stacktrace -Dorg.gradle.jvmargs=-Xmx3g :app:assembleDebug)
ls -l android/app/build/outputs/apk/debug/*.apk

# A throwaway account, made fresh on every run. It belongs to nobody, it holds no learner
# data, and it never touches the owner's account. The anon key below is the app's own public
# key, already in the source; no secret is used for this step.
ANON="sb_publishable_U8bUrvqpg6t4_8DvR1P7FA_9tuW81K8"
AUTH="https://xduwtuqoavzthltcodmw.supabase.co"
EMAIL="azverba.emulator.$(date +%s)@example.com"
PW="Emu-$(date +%s)-Az9"
echo "::add-mask::$PW"

echo "creating the throwaway account"
curl -sS --max-time 60 -X POST "$AUTH/auth/v1/signup" \
  -H "apikey: $ANON" -H "Content-Type: application/json" \
  -d "{\"email\":\"$EMAIL\",\"password\":\"$PW\"}" -o /tmp/emulator-signup.json
curl -sS --max-time 60 -X POST "$AUTH/auth/v1/token?grant_type=password" \
  -H "apikey: $ANON" -H "Content-Type: application/json" \
  -d "{\"email\":\"$EMAIL\",\"password\":\"$PW\"}" -o /tmp/emulator-grant.json

python3 - <<'PY'
import json
try:
    grant = json.load(open("/tmp/emulator-grant.json"))
except Exception as exc:
    raise SystemExit(f"the password grant did not answer: {exc}")
ok = bool(grant.get("access_token"))
print("password grant:", "session issued" if ok else "NO SESSION")
if not ok:
    print("answer:", json.dumps(grant)[:300])
    raise SystemExit("the throwaway account could not sign in, so running the app would be meaningless")
PY

echo "EMU_EMAIL=$EMAIL" >>"$GITHUB_ENV"
echo "EMU_PW=$PW" >>"$GITHUB_ENV"
echo "the app will sign in as the throwaway account created for this run"
