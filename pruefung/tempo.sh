#!/bin/bash
# Misst Kaltstart und Ruckeln der Release-Ausgabe im Emulator, mit 3000 Sitzungen und einem Verlauf von 2000 Nachrichten.
# Vorher bauen: ./bau.sh :app:assembleRelease -Pwerkbank.szene=viele. Danach die gewöhnliche Ausgabe neu bauen, diese hier ist nur zum Messen.
cd "$(dirname "$0")/.." && ./pruefung/emu.sh handy || exit 1
adb() { MSYS_NO_PATHCONV=1 "${ANDROID_HOME:-/opt/homebrew/share/android-commandlinetools}/platform-tools/adb" -s emulator-5580 "$@"; }
app=at.ittrail.werkbank; data=/data/data/$app
adb root >/dev/null; sleep 2; adb uninstall $app >/dev/null; adb install -r app/build/outputs/apk/release/app-release.apk >/dev/null || exit 1
adb shell "settings put global animator_duration_scale 1; settings put system font_scale 1.0; wm size reset; wm density reset; mkdir -p $data/shared_prefs; echo '<map><boolean name=\"beispiel\" value=\"true\" /></map>' > $data/shared_prefs/einstellungen.xml; chown -R \$(stat -c %u:%g $data) $data/shared_prefs; restorecon -R $data"
adb shell cmd package compile -m speed-profile -f $app >/dev/null
for i in 1 2 3 4 5; do adb shell am force-stop $app; sleep 1; adb shell am start -W -n $app/.MainActivity | grep TotalTime; sleep 2; done
messen() { echo "== $1"; adb shell dumpsys gfxinfo $app | grep -E "Total frames|Janky frames:|50th|90th|95th|99th" | grep -v gpu; }
ziehen() { for i in $(seq 12); do adb shell input swipe 540 1900 540 500 90; sleep .5; done; for i in $(seq 6); do adb shell input swipe 540 600 540 1900 90; sleep .5; done; }
adb shell dumpsys gfxinfo $app reset >/dev/null; ziehen; messen "Tafel mit 3000 Sitzungen"
id=$(adb shell am start -W -a $app.OPEN -n $app/.MainActivity --es sitzung "@eeeeeeeeee~demo-1" | grep -c ok); sleep 3; echo "Sitzung geöffnet: $id"
adb shell dumpsys gfxinfo $app reset >/dev/null; for i in $(seq 14); do adb shell input swipe 540 800 540 1900 90; sleep .5; done; messen "Verlauf mit 2000 Nachrichten"
adb shell dumpsys meminfo $app | grep -E "TOTAL PSS|Java Heap:|Native Heap:"
