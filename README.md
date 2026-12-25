# Currency Converter

A tiny Android currency converter: open it, type, read. 56 kB, no libraries, no permissions to grant.

<img src="docs/screenshots/light.png" width="240" alt="The converter in light mode: 100 Australian dollars are 2,212.00 Thai baht, with its keypad below"> <img src="docs/screenshots/dark.png" width="240" alt="The same in dark mode"> <img src="docs/screenshots/widget.png" width="240" alt="The widget on the home screen: 1 AUD = 22.120 THB">

It opens with your last pair and its keypad on screen, so converting a price takes as
long as typing it. A widget keeps the rate on the home screen.

## Contents

- [Features](#features)
- [Install](#install)
- [Usage](#usage)
- [Architecture](#architecture)
- [Privacy](#privacy)
- [Contributing](#contributing)
- [License](#license)

## Features

- 150 currencies, from the euro, the dollar and the yen to the Thai baht and the
  Chinese yuan. Search them by code, name or country; the ones you use go first.
- Its own keypad is there from the first moment. The first key replaces what there was;
  holding ⌫ clears it.
- Both amounts can be edited: tap either and type, and the other is worked out.
- A home screen widget with what your pair is worth. Make it taller and it adds what
  10, 50 and 100 are. Tapping it opens the converter.
- It says which day the rate is from, warns when it is old, and works offline with
  the last ones it got. With none yet it shows «—», never a made-up figure.
- You can type your own rate for a pair, such as your bank's. It stays until you go
  back to the official one.
- One tap copies an amount. Hold it to paste a price: «A$ 1.234,56» works.
- Light and dark, upright and on its side, and with large text, following the phone.
- In Spanish, and in English if the phone is.

## Install

**[Download the latest version](https://github.com/KTJota/currency-converter/releases/latest/download/currency-converter.apk)** ·
[All versions](https://github.com/KTJota/currency-converter/releases)

It needs Android 8 or later.

1. Open `currency-converter.apk` on the phone and install it.
2. Open **Currency Converter**. The first few times it offers to add the widget; later
   on, hold the home screen, choose *Widgets* and look for it.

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
./gradlew testDebugUnitTest -Pshots=/tmp/card # and pictures of the app at every size
./gradlew lintDebug                           # any warning is an error
scripts/check-on-device.sh app/build/outputs/apk/release/currency-converter.apk /tmp/device
```

The last one walks through the app on a connected emulator, with pictures. It clears
the app's data and changes the screen size, so don't point it at your phone. GitHub
Actions runs all of this on every push, on Android 10 and 15.

## Architecture

One screen of plain Android views, with no libraries.

| File | What it does |
| --- | --- |
| `Currencies` | which there are, their names and decimals, and the search |
| `Amounts` | what can be typed or pasted, and how figures are written |
| `Rates` | the conversion, and what there is to say about a rate |
| `Converter` | the pair, the amount and which side it was typed on |
| `RateBook` | gets the rates, remembers them and your own |
| `Pair` | the pair and the latest currencies used |
| `MainActivity`, `ConverterScreen` | the screen and its keypad |
| `CurrencyPicker` | the list of currencies |
| `ConverterWidget` | the home screen widget |

- **The keypad is the app's own.** The phone's keyboard takes a while to come up and
  covers half the screen.
- **What isn't needed to open waits.** The list of currencies is not even created until
  it is asked for, new rates are fetched after the last ones are on screen, and the
  widget is redrawn on the way out.
- **Money is never a `Double`.** Amounts and rates are `BigDecimal`, rounded only to be
  shown, with halves up and each currency's own decimals: none for the yen, three for
  the Kuwaiti dinar.
- **One request brings every rate**, all against the euro, and any pair is crossed
  from there. That is why every pair works offline.
- **A rate is old after five days.** Central banks publish on working days, and Easter
  is the longest usual gap.
- **The package is still `com.example.audeur`**, from when it only did Australian
  dollars. Changing it would make the update a different app.

## Privacy

It asks [Frankfurter](https://frankfurter.dev), which gathers the rates published by
central banks, and sends nothing about you or what you convert. The pair, the last
amount and the rates stay on the phone, and in its backup if you have one.

They are daily reference rates. Your card or bank will apply its own.

## Contributing

Open an issue or a pull request. Tests come with the change, `./gradlew
testDebugUnitTest lintDebug` has to pass, and commit messages are in English with a
conventional prefix.

## License

[MIT](LICENSE), Jesús Muela.
