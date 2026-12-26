# Werkbank für Android

Damit behältst du die Sitzungen von [Claude Code](https://code.claude.com) auf deinen Rechnern vom Handy oder Tablet aus im Blick, gibst Antworten und bedienst ihre
Terminals. Die App ist eine Fernbedienung für [Werkbank](https://github.com/ittrail/werkbank) auf dem PC oder den
[Dienst ohne Fenster](https://github.com/ittrail/werkbank-headless). Auf dem Handy selbst läuft kein Claude.
Dazu zeigt die App, wie viel von deinem Claude-Abo verbraucht ist, und startet Aufträge nach Zeitplan.

Sie läuft ab Android 10 auf Handys, Tablets, Foldables und im Desktop-Modus. Verbindungen sind von Gerät zu Gerät verschlüsselt.

Das ist ein unabhängiges Projekt. Es gehört nicht zu Anthropic und wird von Anthropic nicht unterstützt.

**Website:** <https://werkbank.ittrail.at> · **English:** [README.md](README.md) · [Sicherheit](SECURITY.md) · [Mitarbeiten](CONTRIBUTING.md) ·
[Änderungen](CHANGELOG.md)

## So sieht es aus

<p>
  <img src="docs/bilder/board-de.webp" alt="Die Tafel: zwei Sitzungen, die dich brauchen, darunter die, die gerade arbeiten" width="24%">
  <img src="docs/bilder/history-de.webp" alt="Der Verlauf einer Sitzung mit einer Tabelle und einem angefangenen Auftrag" width="24%">
  <img src="docs/bilder/approval-de.webp" alt="Das Terminal einer Sitzung, die auf Freigabe wartet, mit großen Tasten für die Antworten" width="24%">
  <img src="docs/bilder/project-de.webp" alt="Die Dateien eines Projekts: Bilder und Dokumente" width="24%">
</p>

Alle Namen, Projekte und Texte auf den Bildern sind erfunden. Sie stammen aus dem Beispiel, das in der App steckt und ohne Verbindung läuft.

## Verbinden

1. Klick in Werkbank am PC unter „Verbindungen“ auf „Einladen“, oder ruf am Rechner ohne Bildschirm `werkbank pair` auf.
2. Tipp in der App auf „PC verbinden“ und scanne den QR-Code.
3. Vergleiche die sechs Ziffern und bestätige auf beiden Seiten.

Am PC legst du fest, welche Projekte das Handy sieht und ob es nur ansehen oder auch arbeiten darf. **„Arbeiten“ heißt volle Macht:** Wer das Handy in der Hand hat,
kann über Agents und Terminals alles, was dein Konto am PC kann. Sobald eine Verbindung „Arbeiten“ erlaubt, sperrt sich die App darum mit Fingerabdruck, Gesicht oder Gerätecode; ausschalten lässt sich das in den Einstellungen.

**Der öffentliche Proxy.** Voreingestellt ist der öffentliche Proxy, den die IT-Trail GmbH betreibt (`werkbank-proxy.ittrail.cloud`). Er bleibt bis auf Weiteres online, kann aber
jederzeit offline gehen. Eine Garantie für den Betrieb gibt es nicht. Wer unabhängig sein will, betreibt einen eigenen mit
[werkbank-proxy](https://github.com/ittrail/werkbank-proxy); die App bekommt seine Adresse mit der Einladung. Den Zugangscode des öffentlichen Proxys bringt die App
mit. Er gehört zu diesem Proxy und ist kein Geheimnis.

## Aus dem Quelltext bauen

Das Repo `werkbank-client-kern` liegt daneben. Von dort kommen der Kern (`werkbank-kern.aar`), die Texte, Farben, Zeichen und Schriften. Der Kern lässt sich nur auf einem Mac
übersetzen; was es dafür braucht, steht in [seiner README](https://github.com/ittrail/werkbank-client-kern/blob/main/README.de.md#bauen-auf-dem-mac). Die App selbst braucht ein
JDK 21 und das Android-SDK.

```sh
git clone https://github.com/ittrail/werkbank-client-kern.git
git clone https://github.com/ittrail/werkbank-android.git
cd werkbank-android
./bau.sh :app:assembleDebug      # baut beim ersten Mal auch den Kern
```

Die App liegt danach in `app/build/outputs/apk/debug`. `./bau.sh` sucht JDK und SDK in den Ordnern von Homebrew; `JAVA_HOME` und `ANDROID_HOME` nennen andere, `WERKBANK_KERN` einen
anderen Ort für den Kern.

`./bau.sh :app:assembleRelease` läuft durch R8 und ist mit dem Debug-Schlüssel signiert. Vor einer Veröffentlichung braucht es einen eigenen Schlüssel; den legt der Mensch an, nicht der Bau.

| | | Warum |
|---|---|---|
| `minSdk` | 29 | Android 10, so steht es in der Gestaltung |
| `targetSdk` | 36 | Verhalten von Android 16 |
| `compileSdk` | 37.2 | Compose 1.13 verlangt mindestens 37.1, `androidx.core` 1.20 mindestens 37.0. Am Verhalten auf dem Gerät ändert das nichts, dafür zählt `targetSdk` |

## Module
| Modul | Inhalt |
|---|---|
| `:app` | die App: Ansichten, Zustand, Schlüsselspeicher, Sperre, Dienst im Hintergrund, Meldungen |
| `:terminal` | Emulator und Bedienung des Terminals, kennt weder Kern noch App |
| `:terminal-probe` | Probe-App für das Terminal allein, mit Bedienproben und Messungen |

In `:app` spricht nur `state/Store.kt` mit dem Kern. Ansichten lesen über `live(Part.…) { … }` und werden neu gezeichnet, wenn der Kern diesen Teil als geändert meldet.

## Was die App nach außen tut
- Sie spricht nur mit dem Proxy aus der Einladung. Der Kern prüft Zertifikate mit den Mitteln von Android; unverschlüsselt geht es nur zu 127.0.0.1. Einzige Ausnahme sind die Sperrlisten der Zertifikate: Ihre Aussteller geben sie nur über HTTP heraus, und sie sind unterschrieben. Die Liste dieser Aussteller bringt der Kern mit.
- Web-Apps und HTML-Dateien laufen in einer abgeschotteten WebView und erreichen nur den Tunnel zum PC. Will eine Seite hinaus, fragt die App und zeigt die ganze Adresse.
- Keine Analyse, keine Absturzmeldungen, keine Google-Dienste. QR-Codes liest ZXing-C++ auf dem Gerät.
- Geräteschlüssel, Zugangscodes und Kopplungen sind mit einem Schlüssel aus dem Android Keystore verschlüsselt und von Sicherungen ausgenommen.

## Prüfen
Auf einem Mac, mit zwei Emulatoren, die `werkbank-handy` und `werkbank-tablet` heißen müssen (`avdmanager create avd`). Vorher `./bau.sh :app:assembleDebug :app:assembleDebugAndroidTest :app:assembleRelease`.

| Aufruf | Was |
|---|---|
| `./bau.sh :app:testDebugUnitTest :app:lintDebug` | Einheiten und Lint |
| `pruefung/emu.sh handy` | Emulator starten, mit `aus` beenden |
| `pruefung/tests.sh handy` | Bedienwege und Barrierefreiheit (ATF, beide Themen) gegen die Beispieldaten des Kerns; `geteilt=1 pruefung/tests.sh tablet` geht dieselben Wege in der rechten von zwei Hälften |
| `pruefung/bilder.sh handy <Name> [nacht] [en] [quer] [b= h= dpi=] [schrift=2.0] [tief]` | Bilder aller Ansichten, mit `tief` auch alles unter dem Rand |
| `node pruefung/echt.mjs release <Ordner>` | die fertige App gegen einen echten Proxy und echte Werkbänke auf dem Mac: koppeln, scannen, Terminal, eine Frage, die aufgeht, während ein Auftrag unterwegs ist, Dateien, Web-App, Hintergrund, Sperre, neuer Zugangscode, Zertifikate; mit `GERAET=tablet` davor zwei Sitzungen nebeneinander |
| `pruefung/tempo.sh` | Kaltstart, Bilder je Sekunde und Speicher mit 3000 Sitzungen und einem Verlauf von 2000 Nachrichten; braucht `-Pwerkbank.szene=viele` |

## Die Repos

| Repo | Inhalt |
|---|---|
| [werkbank](https://github.com/ittrail/werkbank) | Das Programm mit Fenster, mit dem sich die App verbindet |
| [werkbank-headless](https://github.com/ittrail/werkbank-headless) | Der Dienst ohne Fenster für Windows, macOS und Linux |
| [werkbank-proxy](https://github.com/ittrail/werkbank-proxy) | Der Vermittler, über den die Geräte einander finden |
| [werkbank-client-kern](https://github.com/ittrail/werkbank-client-kern) | Der gemeinsame Rust-Kern der beiden Apps |
| [werkbank-ios](https://github.com/ittrail/werkbank-ios) | Die App für iPhone und iPad |
| **werkbank-android** (dieses) | Die App für Android |

## Lizenz

[MIT](LICENSE). Bibliotheken und Schriften anderer haben ihre eigenen Lizenzen: [THIRD-PARTY-NOTICES.md](THIRD-PARTY-NOTICES.md). In der App stehen alle Texte unter „Lizenzen“.
