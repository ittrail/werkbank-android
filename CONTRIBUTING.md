# Contributing

Thank you for contributing. Issues and pull requests in English or German are welcome. For a
larger change, open an issue first, so that we can agree on the direction before you put work into it.

## Set up

You need a JDK 21, the Android SDK and [werkbank-client-kern](https://github.com/ittrail/werkbank-client-kern) next to this repository. The
core only builds on a Mac. The [README](README.md#building-from-source) has the commands.

## Checks

Run these before you open a pull request:

```sh
./bau.sh :app:testDebugUnitTest :app:lintDebug :terminal:testDebugUnitTest
./bau.sh :app:assembleDebug :app:assembleDebugAndroidTest
pruefung/tests.sh handy      # ways through the app and accessibility, on an emulator
```

The emulators have to be called `werkbank-handy` and `werkbank-tablet`. If you change how the app connects, pairs or sends, also run
`node pruefung/echt.mjs debug <folder>`: it tests the app against a real proxy and a real Werkbank on your Mac.

This repository has no build pipeline. The maintainers run the checks and build the releases on
their own machines.

## Rules

- Only `state/Store.kt` talks to the core.
- No Google services, no analytics, no crash reports, no other server than the proxy from the invitation.
- Sentences that both apps need belong in the [client core](https://github.com/ittrail/werkbank-client-kern), in `texte/`. Those that
  only this app needs are in `texte/` here. Every one exists in German (with "du") and English (British spelling), short and without
  advertising.
- Colours, symbols, sizes and fonts come from the client core and are not changed here.
- Links, digits, terminal content, paths and names never go into a log.
- Comments in the code and the design documents are in German; names in the code are mostly
  English. Keep to what the file around your change does. If you write no German, comment in English.
- No values of real installations: no names, addresses, paths, invitation links, access codes or
  keys in code, tests, documents or pictures. Examples are made up.
- A new dependency needs a licence that fits the MIT licence. Add it to
  [THIRD-PARTY-NOTICES.md](THIRD-PARTY-NOTICES.md) if it ships with the product.
- Commit messages start with a prefix such as `feat:`, `fix:`, `docs:` or `test:` and say what
  changes for the person using it.

## Security and licence

Report a suspected vulnerability privately, see [SECURITY.md](SECURITY.md).

By contributing, you agree that your contribution is under the project's [MIT licence](LICENSE).
