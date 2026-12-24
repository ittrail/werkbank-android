#!/bin/bash
# Gradle mit JDK und SDK. Aufruf: ./bau.sh <Gradle-Aufgaben …>
# JAVA_HOME und ANDROID_HOME gelten, wenn sie gesetzt sind, sonst die Ordner von Homebrew.
# Der Client-Kern liegt als Geschwisterordner daneben; fehlt seine AAR, wird sie zuerst gebaut (nur auf dem Mac).
# BAU_PLATZ nennt ein Programm, das schwere Läufe einreiht: Es bekommt den Befehl als Argumente und führt ihn aus, sobald Platz ist.
export JAVA_HOME=${JAVA_HOME:-/opt/homebrew/opt/openjdk@21} ANDROID_HOME=${ANDROID_HOME:-/opt/homebrew/share/android-commandlinetools}
cd "$(dirname "$0")" || exit 1
kern=${WERKBANK_KERN:-../werkbank-client-kern}
if [ ! -s "$kern/ausgabe/werkbank-kern.aar" ]; then
  [ -x "$kern/bau/android.sh" ] || { echo "Der Client-Kern fehlt unter $kern. Hol ihn daneben oder nenn seinen Ort mit WERKBANK_KERN."; exit 1; }
  ${BAU_PLATZ:+"$BAU_PLATZ"} "$kern/bau/android.sh" || exit 1
fi
exec ${BAU_PLATZ:+"$BAU_PLATZ"} ./gradlew --max-workers=4 --console=plain "-Pwerkbank.kern=$(cd "$kern" && pwd)" "$@"
