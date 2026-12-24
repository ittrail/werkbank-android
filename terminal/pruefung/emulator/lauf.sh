#!/bin/bash
# lauf.sh [erste Saat/1000=0] [Tausend=200]: Emulator am PC gegen xterm.js, Zelle für Zelle, ohne Android. Vorher in pruefung/ `npm ci`.
# Weicht etwas ab, stehen am Ende die Saaten; `node engen.mjs emu.jar <Saat …>` kürzt sie auf das Nötigste.
set -euo pipefail
cd "$(dirname "$0")"; d=faelle; rm -rf $d; export JAVA_HOME="${JAVA_HOME:?muss auf ein JDK ab 17 zeigen}"
./bau.sh "" "$PWD/emu.jar"
node erzeuge.mjs $d "${1:-0}" "${2:-200}"
"$JAVA_HOME/bin/java" -XX:-OmitStackTraceInFastThrow -Xss2m -cp "$(cygpath -w emu.jar);$(cat emu.jar.std)" at.ittrail.werkbank.terminal.emu.Lauf summen $d/*.fall > /dev/null
node vergleich.mjs $d kt; rm -rf $d
