#!/bin/bash
# Bedienwege und Barrierefreiheit gegen die Demo auf dem Mac: [geteilt=1] [schirm="960x2142 480"] ./tests.sh handy|tablet [FlowsTest|AccessTest|FlowsTest#name …]. geteilt: dieselben Wege am Tablet in der rechten von zwei Hälften. schirm: Auflösung und dpi, sonst die des Geräts
cd "$(dirname "$0")/.." || exit 1
case $1 in handy) s=emulator-5580 ;; tablet) s=emulator-5582 ;; *) echo "handy oder tablet?"; exit 1 ;; esac; TASTATUR=1 ./pruefung/emu.sh "$1" || exit 1; shift
adb() { MSYS_NO_PATHCONV=1 "${ANDROID_HOME:-/opt/homebrew/share/android-commandlinetools}/platform-tools/adb" -s "$s" "$@"; }
app=at.ittrail.werkbank; what=""
for x in "${@:-FlowsTest AccessTest}"; do for y in $x; do what="$what${what:+,}$app.$y"; done; done
for a in debug/app-debug.apk androidTest/debug/app-debug-androidTest.apk; do adb install -r -t "app/build/outputs/apk/$a" >/dev/null || exit 1; done
# Von vorn: Eine Kopplung aus pruefung/echt.mjs stünde sonst dort, wo der erste Start geprüft wird
adb shell "pm clear $app >/dev/null; run-as $app sh -c 'mkdir -p shared_prefs; echo \"<map><boolean name=\\\"beispiel\\\" value=\\\"true\\\" /></map>\" > shared_prefs/einstellungen.xml'"
read -r size dpi <<<"${schirm:-reset reset}"; adb shell "wm size $size; wm density $dpi; wm user-rotation lock 0"
adb shell "settings put global animator_duration_scale 0; settings put global transition_animation_scale 0; settings put global window_animation_scale 0; settings put system font_scale 1.0; settings put secure show_ime_with_hard_keyboard 0; cmd locale set-app-locales $app --locales de; pm grant $app android.permission.CAMERA"
adb shell am instrument -w -r ${geteilt:+-e geteilt 1} -e class "$what" $app.test/androidx.test.runner.AndroidJUnitRunner | grep -vE "INSTRUMENTATION_STATUS: (class|current|id|numtests)|^$"
