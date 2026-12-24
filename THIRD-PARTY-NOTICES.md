# Third-party notices

The app itself is under the [MIT licence](LICENSE). All licence texts are in the app, in the settings under "Licences". The build
stops if one is missing.

| Part | Licence | Source |
|---|---|---|
| [werkbank-client-kern](https://github.com/ittrail/werkbank-client-kern) with its Rust packages | MIT; the packages mostly MIT, Apache-2.0, BSD and ISC, UniFFI MPL-2.0 | its [notices](https://github.com/ittrail/werkbank-client-kern/blob/main/THIRD-PARTY-NOTICES.md) |
| AndroidX: Compose, Core, Activity, Lifecycle, CameraX, Media3, WebKit | Apache-2.0; parts BSD-3-Clause (libyuv, Chromium) | <https://github.com/androidx/androidx> |
| Kotlin, kotlinx.coroutines | Apache-2.0 | <https://github.com/JetBrains/kotlin> |
| JNA with libffi | Apache-2.0 (or LGPL-2.1, not used); libffi MIT | <https://github.com/java-native-access/jna> |
| ZXing-C++ with libzueci | Apache-2.0; libzueci BSD-3-Clause and MIT | <https://github.com/zxing-cpp/zxing-cpp> |
| Guava | Apache-2.0 | <https://github.com/google/guava> |
| Dagger, javax.inject | Apache-2.0 | <https://github.com/google/dagger> |
| Terminal in `terminal/`, own code modelled on xterm.js | MIT, [text](terminal/LICENSES/xterm.js-MIT.txt) | <https://github.com/xtermjs/xterm.js> |
| D-DIN (Datto Inc.) | SIL Open Font License 1.1 | <https://github.com/amcchord/datto-d-din> |
| Cascadia Mono (Microsoft) | SIL Open Font License 1.1 | <https://github.com/microsoft/cascadia-code> |
| Noto Sans Symbols (Google), an extract | SIL Open Font License 1.1, [text](terminal/LICENSES/NotoSansSymbols-OFL.txt) | <https://github.com/notofonts/symbols> |

`app/lizenzen/pakete.tsv` assigns every Maven package of the finished app to an entry of this list. A new package without one stops the
build. The Gradle wrapper (Apache-2.0) is in `gradle/wrapper`.
