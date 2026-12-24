# `:terminal`

Das Terminal der Werkbank für Android: Emulator, Zeichnung, Eingabe und Bedienung in einem Modul. Es kennt weder den Rust-Kern noch die App.

## Schnittstelle

```kotlin
// Ein Zustand je Terminal. Er überlebt Drehen, Falten und Ansichtswechsel, also gehört er in ein ViewModel.
class TerminalState(port: TerminalPort, options: TerminalOptions = TerminalOptions()) : AutoCloseable {
    // Eingang, passend zu TermSink aus dem Kern. Von jedem Thread aus aufrufbar.
    fun reset()                                              // neuer Anfang: Bildschirm und Verlauf leeren
    fun resumed()                                            // Fortsetzung: Bildschirm behalten, es folgt nur das Verpasste
    fun caughtUp()                                           // alles Nachgereichte ist da, was jetzt kommt, geschieht gerade
    fun data(bytes: ByteArray)                               // UTF-8, Zeichen dürfen über zwei Aufrufe verteilt sein
    fun size(cols: Int, rows: Int, mine: Boolean)
    fun ended(code: Int)

    // Für die Oberfläche, von Compose beobachtbar
    val hasContent: Boolean                                  // schon etwas zu sehen? Bis dahin „Claude startet …“
    val sizedElsewhere: Boolean                              // ein anderes Gerät bestimmt die Größe
    val endCode: Int?
    val title: String
    var searching: Boolean                                   // Suchleiste offen, auch von außen zu setzen

    fun insert(text: String)                                 // etwa ein Pfad, landet in der Eingabe, ohne abzuschicken
    val asked: Asked?                                        // Eingefügtes, dessen Zeilen sofort liefen: Die App zeigt es und fragt …
    fun insertAsked()                                        // … und meldet, was der Mensch will
    fun dropAsked()
    override fun close()
}

data class TerminalOptions(val scrollback: Int = 12_000, val conpty: Boolean = true)   // conpty: Das Programm läuft unter Windows

interface TerminalPort {                                     // Ausgang, immer auf dem Hauptthread
    fun write(bytes: ByteArray)
    fun paste(text: String)
    suspend fun runsAtOnce(text: String): Int                // so viele Zeilen davon liefen beim Einfügen sofort los
    fun resize(cols: Int, rows: Int)
    fun takeSize()
}

@Composable fun TerminalScreen(
    state: TerminalState,
    modifier: Modifier = Modifier,
    look: TerminalLook = TerminalLook.day(),                 // Farben und Schriften, auch TerminalLook.night()
    fontSize: Float = 13f,                                   // in sp; die App merkt sie sich
    onFontSize: (Float) -> Unit = {},
    readOnly: Boolean = false,                               // das Recht reicht nur zum Ansehen
    awaiting: Boolean = false,                               // Claude wartet auf eine Freigabe: 1, 2, 3 und Enter groß
    announce: Boolean = false,                               // TalkBack liest neue Ausgabe vor
    onLink: (String) -> Unit = {},
    onImage: ((Uri) -> Unit)? = null,                        // Bild aus Zwischenablage oder Bildschirmtastatur; der Zugriff gilt nur kurz
    keyBar: Boolean = true,                                  // Tastenleiste. Die großen Antworttasten bleiben auch ohne sie
)
```

`TerminalScreen` nimmt sich den Platz für Bildschirmtastatur und Navigationsleiste selbst. Wer außen schon Ränder dafür setzt, meldet sie wie üblich als verbraucht.

Gut zu wissen für den, der es anschließt:

- `data` bremst den Aufrufer ab 4 MB Rückstand, nie aber den Hauptthread. Darum gehört es auf den Thread, auf dem der Kern liefert: So wartet am Ende der PC, und nichts läuft über.
- `resize` kommt nach jedem `reset` und jedem neuen Einpassen, auch mit gleichen Werten, weil der Empfänger nach einem neuen Anhängen nichts mehr weiß.
- Antworten an das Programm (Fragen nach Schreibmarke, Farben, Gerät) gehen nur hinaus, wenn dieses Gerät die Größe bestimmt und der bisherige Inhalt nachgeholt ist. Sonst antworteten mehrere Geräte auf dieselbe Frage. Nachgeholt ist er mit `caughtUp`.
- Bestimmt ein anderes Gerät die Größe, wird dessen Bild auf die eigene Breite verkleinert, aber nie unter 6 sp. Was dann nicht hineinpasst, lässt sich seitlich schieben, und beim Tippen kommt die Schreibmarke von selbst ins Bild.
- Das Fenster braucht `android:windowSoftInputMode="stateHidden|adjustResize"`, sonst öffnet Android die Bildschirmtastatur von selbst, sobald das Terminal beim Start den Fokus bekommt.
- Ein Verweis in `onLink` stammt aus der Ausgabe eines Programms, also von irgendwem. Vor dem Öffnen gehört die Adresse geprüft.

## Grundlage

Der Emulator ist selbst geschrieben, in Kotlin ohne Android (`emu/`), und hält sich Zeile für Zeile an **xterm.js 6** (MIT). Der Grund: Der Desktop zeigt dieselben Bytes mit xterm.js, und die Handys sollen dasselbe Bild haben, mit denselben Zeichenbreiten (Unicode 11) und demselben Umbruch, denn am Programm hängt nur eine Größe. Jede andere Bibliothek hätte eigene Regeln.

| Erwogen | Warum nicht |
|---|---|
| Termux `terminal-emulator` | Diese beiden Bibliotheken sind Apache-2.0, Termux ringsum ist GPL-3.0. Eigene Regeln für Breiten und Umbruch, keine synchrone Ausgabe (DEC 2026), gebaut für eine Shell auf dem Gerät |
| ConnectBot `termlib` (libvterm), `alacritty_terminal`, `vt100` | Umbruch und Breiten anders als xterm.js, und jedes Bild ginge durch die Brücke zwischen nativem Code und Kotlin |
| xterm.js in einer WebView | Gleiches Bild, aber Tastatur, Auswahl, TalkBack und Rollen fühlen sich fremd an, und jede Ausgabe ginge durch eine Brücke |

Gezeichnet wird auf die Canvas einer `View`, die Compose einbettet. Jede Zeile ist ein `RenderNode` und wird nur neu aufgezeichnet, wenn sich an ihr etwas geändert hat; Rollen verschiebt fertige Zeilen. Linien, Blöcke, Blindenschrift und Powerline zeichnet das Modul selbst, damit sie bei jeder Schriftgröße lückenlos aneinanderstoßen.

### Bewusst anders als xterm.js

- Drei Fehler von xterm.js 6.0 sind nicht nachgemacht, sie stehen in `pruefung/xterm.mjs` bei `repair`: verbundene Emoji beim Umbrechen, der Umbruch nach `CSI 1 J` und die Höhe der leeren alternativen Ansicht.
- `SGR 59` setzt die Farbe der Unterstreichung wirklich zurück.
- `REP` wiederholt höchstens einen Schirm voll, eine Zelle nimmt höchstens 64 Beizeichen, eine Steuerfolge höchstens 100 000 Zeichen: Ein Programm darf das Handy nicht lahmlegen.
- Halbe Bilder bleiben verborgen, nicht nur zwischen den Marken der synchronen Ausgabe, sondern auch bis zu 300 ms nach einem Größenwechsel.

## Prüfen

`./bau.sh` liegt im Ordner darüber und stellt JDK und SDK ein.

```bash
./bau.sh :terminal:testDebugUnitTest                # Emulator Zelle für Zelle gegen aufgezeichnetes xterm.js, Tasten, Auswahl, Tempo
./bau.sh :terminal:connectedDebugAndroidTest        # am Gerät: Bildschirmtastaturen, echte Tastatur, Bildvergleich, TalkBack
./bau.sh :terminal-probe:connectedDebugAndroidTest  # Bedienung in der Probe-App: Finger, Maus, Tastenleiste, Drehen
./bau.sh :terminal-probe:connectedReleaseAndroidTest -Pprobe=release -Pandroid.testInstrumentationRunnerArguments.class=at.ittrail.werkbank.terminal.probe.SpeedTest
```

Neue Vergleichsströme gegen xterm.js: in `pruefung/` `npm ci`, dann `node xterm.mjs <Ordner> <Saat> <Anzahl>` und der Einheitentest mit `-Pstroeme=<Ordner>`. Die festen Ströme liegen in `src/test/resources/stroeme`, alle Inhalte sind erfunden.

Die Probe-App `:terminal-probe` zeigt nur das Terminal. Ihre Szenen und Schalter stehen in `ProbeActivity.kt`.

## Schriften und Lizenzen

- **Cascadia Mono** 2407.24, unverändert, SIL OFL 1.1 (`LICENSES/CascadiaMono-OFL.txt`).
- **terminal_symbols.ttf**: ein Ausschnitt aus Noto Sans Symbols 2, Noto Sans Symbols und Noto Sans Math für Zeichen, die Cascadia Mono fehlen, etwa ✳ ⏺ ⎿ ⏵. Android würde manche davon bunt malen. Erzeugt mit `schriften/symbole.py`, SIL OFL 1.1 (`LICENSES/NotoSansSymbols-OFL.txt`).
- **xterm.js**, MIT (`LICENSES/xterm.js-MIT.txt`): Vorlage für das Verhalten, einzelne Tabellen sind übernommen.

Diese drei gehören in die Lizenzansicht der App.
