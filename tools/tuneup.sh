#!/usr/bin/env bash
# One-shot setup from a Mac or PC on the same Wi-Fi as the TV:
#   curl -fsSL https://raw.githubusercontent.com/gokulmuralidharan26/firetv-home/main/tools/tuneup.sh | bash -s <tv-ip>
# Installs the newest FireHome, makes it the Home screen, sets the screensaver, lets it see your
# recent apps, and disables Amazon's ad/promo/telemetry apps. Undo: "Undo Everything" in Setup.
set -uo pipefail
TV="${1:?Usage: tuneup.sh <tv-ip>   (Settings › My Fire TV › About › Network)}"
P=com.clauded.firehome
APK_URL=https://github.com/gokulmuralidharan26/firetv-home/raw/main/dist/FireHome.apk
command -v adb >/dev/null || { echo "adb not found. Mac: brew install android-platform-tools"; exit 1; }

echo "→ Connecting to $TV (accept 'Allow USB debugging?' on the TV if it asks)"
adb connect "$TV:5555" >/dev/null
for i in 1 2 3 4 5 6 7 8 9 10; do adb -s "$TV:5555" get-state 2>/dev/null | grep -q device && break; sleep 2; done
A="adb -s $TV:5555"
$A get-state 2>/dev/null | grep -q device || { echo "✗ Not connected. Turn on ADB Debugging in Developer Options and try again."; exit 1; }

echo "→ Installing the newest FireHome"
TMP=$(mktemp -d); curl -fsSL -o "$TMP/FireHome.apk" "$APK_URL" && $A install -r "$TMP/FireHome.apk" | tail -1

echo "→ Home button, screensaver, now playing, recent apps"
$A shell settings put secure enabled_accessibility_services "$P/$P.HomeGuardService"
$A shell settings put secure accessibility_enabled 1
$A shell cmd notification allow_listener "$P/$P.MediaWatcher"
$A shell settings put secure screensaver_components "$P/$P.AmbientDream"
$A shell settings put secure screensaver_enabled 1
$A shell appops set "$P" GET_USAGE_STATS allow

echo "→ Ad tracking off, snappier animations"
$A shell settings put secure limit_ad_tracking 1
$A shell settings put global limit_ad_tracking 1
for k in window_animation_scale transition_animation_scale animator_duration_scale; do $A shell settings put global $k 0.5; done

echo "→ Removing bloatware"
$A shell am start -n "$P/.MainActivity" >/dev/null; sleep 4
LIST=$(curl -fs --max-time 10 "http://$TV:8765/api/bloat.txt" || true)
if [ -z "$LIST" ]; then echo "  (couldn't get the list from FireHome; skipping)"; fi
for pkg in $LIST; do
  out=$($A shell pm disable-user --user 0 "$pkg" 2>&1); case "$out" in *disabled*) echo "  – $pkg";; esac
done
for t in com.clauded.hello com.clauded.testa com.clauded.testb com.clauded.testc com.clauded.testd com.clauded.teste; do
  $A uninstall "$t" >/dev/null 2>&1 && echo "  – removed test app $t"
done

$A shell am start -n "$P/.MainActivity" >/dev/null
echo "✓ Done. Press Home on the TV remote."
