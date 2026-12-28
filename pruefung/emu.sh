#!/bin/bash
# Startet oder beendet die eigenen Emulatoren auf dem Mac: ./emu.sh handy|tablet [aus]
# Feste Ports und dazu der Name, damit adb nie das Gerät eines anderen Projekts trifft
export ANDROID_HOME=${ANDROID_HOME:-/opt/homebrew/share/android-commandlinetools} MSYS_NO_PATHCONV=1
adb=$ANDROID_HOME/platform-tools/adb
case "$1" in handy) port=5580 ;; tablet) port=5582 ;; *) echo "handy oder tablet?"; exit 1 ;; esac
s=emulator-$port
own() { [ "$("$adb" -s $s emu avd name 2>/dev/null | head -1 | tr -d '\r')" = "werkbank-$1" ] || { echo "Auf $s läuft nicht werkbank-$1"; exit 1; }; }
if "$adb" -s $s get-state >/dev/null 2>&1; then own "$1"; elif [ "$2" = aus ]; then exit; fi
if [ "$2" = aus ]; then "$adb" -s $s emu kill; for _ in $(seq 40); do "$adb" -s $s get-state >/dev/null 2>&1 || exit 0; sleep 1; done; exit 1; fi
# Für beide zugleich reicht der Speicher am Mac nicht; BEIDE=1, wo er reicht
if [ -n "${BEIDE:-}" ]; then :; elif [ "$1" = handy ]; then "$0" tablet aus; else "$0" handy aus; fi
if ! "$adb" -s $s get-state >/dev/null 2>&1; then
  nohup nice -n 5 "$ANDROID_HOME/emulator/emulator" -avd "werkbank-$1" -port $port -no-window -no-audio -no-boot-anim -no-snapshot -camera-back virtualscene -gpu auto >"/tmp/wb-emu-$1.log" 2>&1 &
fi
for _ in $(seq 180); do [ "$("$adb" -s $s shell getprop sys.boot_completed 2>/dev/null | tr -d '\r')" = 1 ] && break; sleep 1; done
[ "$("$adb" -s $s shell getprop sys.boot_completed 2>/dev/null | tr -d '\r')" = 1 ] || { echo "$s startet nicht, siehe /tmp/wb-emu-$1.log"; exit 1; }
own "$1"
# Auf Intel und AMD steckt in jedem Emulator eine PC-Tastatur, auch mit hw.keyboard=no. Am Handy gibt es die nicht, und die App verhält sich mit ihr absichtlich anders. TASTATUR=1 lässt sie dran.
if [ "$("$adb" -s $s shell getprop ro.product.cpu.abi | tr -d '\r')" = x86_64 ]; then
  how=unbind; [ -n "${TASTATUR:-}" ] && how=bind
  "$adb" -s $s root >/dev/null; "$adb" -s $s wait-for-device; "$adb" -s $s shell "echo -n serio0 > /sys/bus/serio/drivers/atkbd/$how" 2>/dev/null
fi
# Kurz nach dem Hochfahren stellt Android seine Startmeldung noch zu. Wird die App inzwischen neu installiert, trifft sie die alte, und das sieht aus wie ein Absturz.
"$adb" -s $s shell "timeout 120 am wait-for-broadcast-idle" >/dev/null 2>&1
echo "$s bereit"
