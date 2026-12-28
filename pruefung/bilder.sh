#!/bin/bash
# Bildschirmfotos aller Ansichten auf dem Mac: ./bilder.sh handy|tablet <name> [nur=<regex>] [b=1080 h=2424 dpi=420] [nacht] [en] [schrift=2.0] [tief]
# Liegt danach unter ../bilder/<name>. Die APKs müssen gebaut sein: ./bau.sh :app:assembleDebug :app:assembleDebugAndroidTest
cd "$(dirname "$0")/.." || exit 1
dev=$1 name=$2; shift 2
case $dev in handy) s=emulator-5580 ;; tablet) s=emulator-5582 ;; esac
./pruefung/emu.sh "$dev" || exit 1
adb() { MSYS_NO_PATHCONV=1 "${ANDROID_HOME:-/opt/homebrew/share/android-commandlinetools}/platform-tools/adb" -s "$s" "$@"; }
b= h= dpi= nur= schrift=1.0 nacht=no lang=de quer=0 tief=
for x in "$@"; do case $x in nacht) nacht=yes ;; en) lang=en ;; quer) quer=1 ;; tief) tief=1 ;; *=*) declare "$x" ;; esac; done
# Ein Handy steht von Natur aus hoch, das Tablet quer
[ $dev = tablet ] && dreh=$((1 - quer)) || dreh=$quer
app=at.ittrail.werkbank out=/sdcard/Android/data/$app/files/bilder/$name
for a in debug/app-debug.apk androidTest/debug/app-debug-androidTest.apk; do adb install -r -t "app/build/outputs/apk/$a" >/dev/null || exit 1; done
# Gleich mit der Demo anfangen: Ein Lauf soll weder Schlüssel anlegen noch einen Proxy suchen
adb shell "am force-stop $app; run-as $app sh -c 'mkdir -p shared_prefs; echo \"<map><boolean name=\\\"beispiel\\\" value=\\\"true\\\" /></map>\" > shared_prefs/einstellungen.xml'"
[ -n "$b" ] && adb shell wm size "${b}x$h" || adb shell wm size reset
[ -n "$dpi" ] && adb shell wm density "$dpi" || adb shell wm density reset
adb shell "settings put system font_scale $schrift; settings put global animator_duration_scale 0; settings put global transition_animation_scale 0; settings put global window_animation_scale 0; settings put system accelerometer_rotation 0; wm user-rotation lock $dreh; settings put secure show_ime_with_hard_keyboard 1; cmd uimode night $nacht; cmd locale set-app-locales $app --locales $lang; am broadcast -a com.android.systemui.demo -e command enter; pm grant $app android.permission.CAMERA; rm -rf $out" >/dev/null 2>&1
adb shell "settings put global sysui_demo_allowed 1; for x in 'enter' 'clock -e hhmm 0930' 'battery -e level 100 -e plugged false' 'network -e wifi show -e level 4' 'notifications -e visible false'; do am broadcast -a com.android.systemui.demo -e command \$x; done" >/dev/null 2>&1
sleep 2
adb shell am instrument -w -e class $app.PicturesTest -e bilder "$name" ${nur:+-e nur "'$nur'"} ${tief:+-e tief 1} -e dreh $dreh $app.test/androidx.test.runner.AndroidJUnitRunner | grep -vE '^$|^Time' | head -40
rm -rf ../bilder/"$name"; mkdir -p ../bilder; adb pull -q "$out" ../bilder/"$name" >/dev/null; ls ../bilder/"$name" | wc -l
