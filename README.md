# AUD → EUR

A small Android converter that floats over whatever app you are in: Australian dollars to euros, and back.

<img src="docs/screenshots/light.png" width="300" alt="The converter over the home screen, in light mode: 1234.5 Australian dollars are 752.19 euros"> <img src="docs/screenshots/dark.png" width="300" alt="The converter in dark mode">

You are looking at a price in another app and want to know what it is in euros. Tap
the button in Quick Settings, type the price, read the answer. The app underneath
stays where it was.

## Contents

- [Features](#features)
- [Install](#install)
- [Usage](#usage)
- [Architecture](#architecture)
- [Privacy](#privacy)
- [Contributing](#contributing)
- [License](#license)

## Features

- The keyboard is up when it opens, and the result changes as you type.
- It works in both directions. Turning it around makes the result the new amount,
  and turning it back returns exactly what you typed.
- It says which day the rate is from, warns when it is old, and works offline with
  the last one it got. With none yet it shows «—», never a made-up figure.
- You can type your own rate, such as your bank's. It stays until you go back to the
  central bank's.
- Tap the result to copy it.
- Close it with ×, a sideways swipe, Back, or the same Quick Settings button.
- Light and dark, upright and on its side, and with large text, following the phone.
- In Spanish, and in English if the phone is.

## Install

**[Download the latest version](https://github.com/KTJota/aud-to-eur/releases/latest/download/currency-converter.apk)** ·
[All versions](https://github.com/KTJota/aud-to-eur/releases)

It needs Android 8 or later.

1. Open `currency-converter.apk` on the phone and install it.
2. Open **AUD → EUR** and tap «Dar permiso» (Allow), so that it can show on top of
   other apps.
3. Tap «Añadir» (Add) to put its button in Quick Settings. Before Android 13 you drag
   it in yourself, from the pencil in that panel.

If Android 15 says the permission is restricted, open the app's *App info*, tap ⋮ and
choose *Allow restricted settings*.

A new version installs over the one you have. **The one time it won't** is over a copy
from before 2.0, or one you built yourself, because another key signed it: uninstall
that one first.

### Build it

Needs JDK 17 and the Android SDK (platform 35), with `JAVA_HOME` and `ANDROID_HOME`
pointing at them.

```bash
./gradlew assembleRelease
```

The APK is `app/build/outputs/apk/release/currency-converter.apk`.

### Signing

The published versions are signed with a key that is not in the repository. Without it,
`assembleRelease` signs with your computer's debug key: it installs, but not over a
published one. To use a key of your own, put a `keystore.properties` in the root with
`storeFile`, `storePassword`, `keyAlias` and `keyPassword`; Git ignores it.

### Publishing a version

Raise `versionCode` and `versionName` in `app/build.gradle.kts`, build with the key, and:

```bash
gh release create vX.Y app/build/outputs/apk/release/currency-converter.apk
```

The file has to keep that name: the download link points at it.

## Usage

```bash
./gradlew testDebugUnitTest                   # tests, no phone needed
./gradlew testDebugUnitTest -Pshots=/tmp/aud  # and pictures of the card at every size
./gradlew lintDebug                           # any warning is an error
scripts/check-on-device.sh app/build/outputs/apk/release/currency-converter.apk /tmp/device
```

The last one walks through the app on a connected emulator, with pictures. It clears
the app's data and changes the screen size, so don't point it at your phone. GitHub
Actions runs all of this on every push, on Android 10 and 15.

## Architecture

Plain Android views, with no libraries: the APK is about 110 kB.

| File | What it does |
| --- | --- |
| `Amounts` | what can be typed or pasted, and how figures are written |
| `Rates` | the conversion, and what there is to say about a rate |
| `Converter` | amount, direction and turning around |
| `RateBook` | gets the rate, remembers it and your own |
| `ConverterCard` | the card |
| `CardFrame` | the swipe and Back |
| `ConverterService` | the floating window |
| `StartActivity`, `SetupActivity`, `ConverterTile` | the ways in |

- **Money is never a `Double`.** Amounts and rates are `BigDecimal`, rounded to the
  cent with halves up. A rate typed as euros per dollar is kept that way, because
  inverting it to store it would lose cents.
- **The decimal key works either way.** Keyboards disagree on whether they show «.»
  or «,», so both mean the decimal separator.
- **A rate is old after five days.** The central bank publishes on working days, and
  Easter is its longest usual gap.
- **The tile opens an activity that shows nothing**, because that is what folds the
  Quick Settings panel. Without it the card opens underneath.

## Privacy

It asks [Frankfurter](https://frankfurter.dev) for the European Central Bank's rate
and sends nothing about you or what you convert. The last amount, the direction and
the rates stay on the phone, and in its backup if you have one.

The rate is the bank's daily reference. Your card or bank will apply its own.

## Contributing

Open an issue or a pull request. Tests come with the change, `./gradlew
testDebugUnitTest lintDebug` has to pass, and commit messages are in English with a
conventional prefix.

## License

[MIT](LICENSE), Jesús Muela.
