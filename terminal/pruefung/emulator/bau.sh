#!/bin/bash
# Baut den Prüflauf am PC ohne Android: bau.sh <Ordner mit emu/*.kt> <Ziel.jar>. Nimmt den Kotlin-Übersetzer aus dem Gradle-Vorrat.
set -euo pipefail
here="$(cd "$(dirname "$0")" && pwd)"; src=${1:-$here/../../src/main/kotlin/at/ittrail/werkbank/terminal/emu}; out=${2:?Ziel fehlt}
g="$HOME/.gradle/caches/modules-2/files-2.1"; v=2.2.21
: "${JAVA_HOME:?muss auf ein JDK ab 17 zeigen}"
jar() { find "$g/$1" -name "$2" ! -name '*sources*' | head -1; }
std=$(jar org.jetbrains.kotlin/kotlin-stdlib/$v 'kotlin-stdlib*.jar')
cp=(); for j in "$(jar org.jetbrains.kotlin/kotlin-compiler-embeddable/$v '*.jar')" "$std" "$(jar org.jetbrains.kotlin/kotlin-script-runtime/$v '*.jar')" "$(jar org.jetbrains.kotlin/kotlin-reflect/2.2.10 '*.jar')" "$(jar org.jetbrains.kotlin/kotlin-daemon-embeddable/$v '*.jar')" "$(jar org.jetbrains.kotlinx/kotlinx-coroutines-core-jvm/1.8.0 '*.jar')" "$(jar org.jetbrains/annotations/13.0 '*.jar')"; do cp+=("$(cygpath -w "$j")"); done
IFS=';'; "$JAVA_HOME/bin/java" -cp "${cp[*]}" org.jetbrains.kotlin.cli.jvm.K2JVMCompiler -no-stdlib -no-reflect -nowarn -jvm-target 17 -cp "$(cygpath -w "$std")" -d "$(cygpath -w "$out")" $(for f in "$src"/*.kt "$here"/*.kt; do printf '%s;' "$(cygpath -w "$f")"; done)
cygpath -w "$std" > "$out.std"
