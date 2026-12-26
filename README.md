# Werkbank for Android

Keep an eye on the [Claude Code](https://code.claude.com) sessions on your computers from your phone or tablet, answer them and use their
terminals. The app is a remote control for [Werkbank](https://github.com/ittrail/werkbank) on your PC or the
[service without a window](https://github.com/ittrail/werkbank-headless). Claude does not run on the phone itself.
The app also shows how much of your Claude plan is used and lets you schedule tasks.

It runs from Android 10 on phones, tablets, foldables and in desktop mode, in English and German. Connections are encrypted from device to device.

This is an independent project. It is not affiliated with or endorsed by Anthropic.

**Website:** <https://werkbank.ittrail.at> · **Deutsch:** [README.de.md](README.de.md) ·
[Security](SECURITY.md) · [Contributing](CONTRIBUTING.md) · [Changelog](CHANGELOG.md)

## What it looks like

<p>
  <img src="docs/bilder/board-en.webp" alt="The board: two sessions that need you, below them the ones that are working" width="24%">
  <img src="docs/bilder/history-en.webp" alt="The history of a session with a table, and a task being written" width="24%">
  <img src="docs/bilder/approval-en.webp" alt="The terminal of a session that waits for approval, with large keys for the answers" width="24%">
  <img src="docs/bilder/project-en.webp" alt="The files of a project: pictures and documents" width="24%">
</p>

All names, projects and texts in the pictures are made up. They come from the example inside the app, which runs without any connection.

## Connecting

1. In Werkbank on the PC, open "Connections" and click "Invite". On a computer without a screen, run `werkbank pair`.
2. In the app, tap "Connect a PC" and scan the QR code.
3. Compare the six digits and confirm on both sides.

On the PC you choose which projects the phone sees and whether it may only view or also work. **"Work" means full power:** whoever holds the
phone can do everything through agents and terminals that your account on the PC can. That is why the app locks itself with fingerprint, face or
device passcode as soon as a connection allows "Work". You can turn this off in the settings.

**The public proxy.** The default is the public proxy run by IT-Trail GmbH (`werkbank-proxy.ittrail.cloud`). It stays online until further
notice but can go offline at any time. There is no service guarantee. If you want to be independent, run your own with
[werkbank-proxy](https://github.com/ittrail/werkbank-proxy); the app gets its address with the invitation. The app brings the access code of the
public proxy along. The code belongs to this proxy and is not a secret.

## What the app does towards the outside

- It only talks to the proxy from the invitation. The core checks certificates with the means of Android, and only 127.0.0.1 is reached
  unencrypted. The one exception are the revocation lists of certificates: their issuers only offer them over HTTP, and they are signed.
- Web apps and HTML files run in a sealed-off WebView and only reach the tunnel to the PC. If a page wants to go elsewhere, the app asks and shows
  the whole address.
- No analytics, no crash reports, no Google services. ZXing-C++ reads QR codes on the device.
- Device key, access codes and pairings are encrypted with a key from the Android Keystore and left out of backups.

## Building from source

The repository `werkbank-client-kern` has to be next to this one: the core (`werkbank-kern.aar`), texts, colours, symbols and fonts come from
there. The core can only be compiled on a Mac;
[its README](https://github.com/ittrail/werkbank-client-kern#building) says what that takes. The app itself needs a JDK 21 and the Android SDK.

```sh
git clone https://github.com/ittrail/werkbank-client-kern.git
git clone https://github.com/ittrail/werkbank-android.git
cd werkbank-android
./bau.sh :app:assembleDebug      # the first time it also builds the core
```

The app is then in `app/build/outputs/apk/debug`. `./bau.sh` looks for JDK and SDK where Homebrew puts them; `JAVA_HOME` and `ANDROID_HOME` name
others, `WERKBANK_KERN` another place for the core.

`./bau.sh :app:assembleRelease` goes through R8 and is signed with the debug key. To publish it you need a key of your own.

| Command | What it does |
|---|---|
| `./bau.sh :app:testDebugUnitTest :app:lintDebug` | Units and Lint |
| `pruefung/tests.sh handy` | Ways through the app and accessibility, with the example, on the emulator `werkbank-handy` |
| `pruefung/bilder.sh handy <name> en` | Pictures of all views |
| `node pruefung/echt.mjs release <folder>` | The finished app against a real proxy and a real Werkbank on this Mac |

| Module | Content |
|---|---|
| `:app` | The app: views, state, key store, lock, service in the background, notifications |
| `:terminal` | Emulator and controls of the terminal, knows neither core nor app |
| `:terminal-probe` | A test app for the terminal alone |

[README.de.md](README.de.md) has more about checks and SDK versions. Comments in the code are in German.

## The repositories

| Repository | What it is |
|---|---|
| [werkbank](https://github.com/ittrail/werkbank) | The program with a window that the app connects to |
| [werkbank-headless](https://github.com/ittrail/werkbank-headless) | The service without a window for Windows, macOS and Linux |
| [werkbank-proxy](https://github.com/ittrail/werkbank-proxy) | The relay through which the devices find each other |
| [werkbank-client-kern](https://github.com/ittrail/werkbank-client-kern) | The shared Rust core of the two apps |
| [werkbank-ios](https://github.com/ittrail/werkbank-ios) | The app for iPhone and iPad |
| **werkbank-android** (this one) | The app for Android |

## Licence

[MIT](LICENSE). Libraries and fonts by others have their own licences: [THIRD-PARTY-NOTICES.md](THIRD-PARTY-NOTICES.md). The app shows all
texts under "Licences".
