#!/bin/bash
# Startet oder beendet die eigenen Emulatoren auf dem Mac: ./emu.sh handy|tablet [aus]
# Feste Ports und dazu der Name, damit adb nie das Gerät eines anderen Projekts trifft
export ANDROID_HOME=${ANDROID_HOME:-/opt/homebrew/share/android-commandlinetools}
adb=$ANDROID_HOME/platform-tools/adb
case "$1" in handy) port=5580 ;; tablet) port=5582 ;; *) echo "handy oder tablet?"; exit 1 ;; esac
s=emulator-$port
own() { [ "$("$adb" -s $s emu avd name 2>/dev/null | head -1 | tr -d '\r')" = "werkbank-$1" ] || { echo "Auf $s läuft nicht werkbank-$1"; exit 1; }; }
if "$adb" -s $s get-state >/dev/null 2>&1; then own "$1"; elif [ "$2" = aus ]; then exit; fi
if [ "$2" = aus ]; then "$adb" -s $s emu kill; for _ in $(seq 40); do "$adb" -s $s get-state >/dev/null 2>&1 || exit 0; sleep 1; done; exit 1; fi
# Für beide zugleich reicht der Speicher nicht
if [ "$1" = handy ]; then "$0" tablet aus; else "$0" handy aus; fi
if ! "$adb" -s $s get-state >/dev/null 2>&1; then
  nohup nice -n 5 "$ANDROID_HOME/emulator/emulator" -avd "werkbank-$1" -port $port -no-window -no-audio -no-boot-anim -no-snapshot -camera-back virtualscene -gpu auto >"/tmp/wb-emu-$1.log" 2>&1 &
fi
for _ in $(seq 180); do [ "$("$adb" -s $s shell getprop sys.boot_completed 2>/dev/null | tr -d '\r')" = 1 ] && break; sleep 1; done
[ "$("$adb" -s $s shell getprop sys.boot_completed 2>/dev/null | tr -d '\r')" = 1 ] || { echo "$s startet nicht, siehe /tmp/wb-emu-$1.log"; exit 1; }
own "$1"
echo "$s bereit"
